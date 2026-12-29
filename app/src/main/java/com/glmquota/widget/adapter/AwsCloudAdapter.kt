package com.glmquota.widget.adapter

import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import org.json.JSONObject
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.SortedMap
import java.util.TreeMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.ceil

/**
 * AWS 云账户适配器（Phase 2 · 云账户层）：纯 Kotlin SigV4 签名，零 AWS SDK 依赖。
 *
 * AWS 官方没有公开 REST API 查询 Credits 余额与到期日（Cost Explorer 按次收费且不返回赠金），
 * 因此本适配器实现「手动锚定赠金」模式：
 *  - expiry_main（DURATION · 天，resetAt = metaJson.expiryAt）——详情页可随时编辑；
 *  - credit_second（AMOUNT · USD，metaJson.creditBalance）——可选，用户自填初始赠金余额；
 *  - instances_second（STATUS，current = 运行中 EC2 数，total = 实例总数）——IAM 只读密钥可用时产出；
 *  - freetier_second（STATUS · h）——metaJson.freeTier = true 时可选调 GetFreeTierUsage。
 *
 * apiKey = "AccessKeyId:SecretAccessKey"（IAM 只读用户，密钥存 apiKeyEnc）；
 * 留空 apiKey 即「纯手动到期卡」模式：只展示手动锚定的到期倒计时与赠金余额，不联网。
 * metaJson 可选字段：region（默认从 host 或 expiry 主机推断）、expiryAt、creditBalance、freeTier。
 */
class AwsCloudAdapter : MonitorAdapter {

    override val sourceId = "aws_cloud"
    override fun displayName() = "AWS 账户"
    override fun summary() = "赠金到期倒计时（手动锚定）+ EC2 运行态 + Free Tier（可选，免 SDK）"
    override fun defaultHost() = "ec2.ap-northeast-1.amazonaws.com"
    override fun supportsCustomHost() = true

    override fun fetch(apiKey: String, host: String): AdapterResult = fetch(apiKey, host, metaJson = "")

    override fun fetch(apiKey: String, host: String, metaJson: String): AdapterResult {
        val meta = runCatching { JSONObject(metaJson.ifBlank { "{}" }) }.getOrNull() ?: JSONObject()
        val now = System.currentTimeMillis()
        val manualExpiryAt = meta.optLong("expiryAt", 0L)
        val creditBalance = meta.optDouble("creditBalance", Double.NaN)
        val manualDailyCost = meta.optDouble("dailyCost", Double.NaN).let { if (it.isNaN() || it <= 0.0) 0.0 else it }
        val creditAnchorAt = resolveAnchorTime(meta)
        val key = parseKey(apiKey)

        // 纯手动模式：不联网，只产出手动锚定的到期、赠金余额（按手动日费扣减）与日/月费。
        if (key == null) {
            if (manualExpiryAt <= 0L) {
                return AdapterResult.Failure(
                    "PARSE",
                    "请在详情页「编辑」锚定赠金到期时间，或补填 IAM 只读密钥",
                )
            }
            val metrics = ArrayList<MonitorMetric>()
            metrics += expiryMetric(manualExpiryAt, now)
            appendCreditAndCostMetrics(
                metrics = metrics,
                creditBalance = creditBalance,
                creditAnchorAt = creditAnchorAt,
                effectiveDailyCost = manualDailyCost,
                isManualDaily = manualDailyCost > 0.0,
                nowMs = now,
            )
            return AdapterResult.Success("AWS", metrics)
        }

        val ec2Host = host.ifBlank { defaultHost() }.removePrefix("https://").trim().trimEnd('/')
        val rawRegions = meta.optString("region").ifBlank {
            ec2Host.split(".").getOrNull(1)?.takeIf { it.isNotBlank() } ?: DEFAULT_REGION
        }
        val regions = rawRegions.split(",", "，", " ").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            .ifEmpty { listOf(DEFAULT_REGION) }

        val metrics = ArrayList<MonitorMetric>()
        if (manualExpiryAt > 0L) metrics += expiryMetric(manualExpiryAt, now)

        var totalRunning = 0
        var totalInstances = 0
        var anyEc2Ok = false
        var firstErr: InstancesResult.Err? = null
        val detailRows = ArrayList<InstanceDetail>()

        for (reg in regions) {
            val regHost = if (regions.size == 1 && ec2Host.contains(".$reg.")) ec2Host else endpointFor(reg)
            when (val ec2 = ec2DescribeInstances(regHost, reg, key)) {
                is InstancesResult.Ok -> {
                    anyEc2Ok = true
                    parseInstancesXml(ec2.xml, reg)?.let { parsed ->
                        totalRunning += parsed.running
                        totalInstances += parsed.total
                        detailRows.addAll(parsed.details)
                    }
                }
                is InstancesResult.Err -> if (firstErr == null) firstErr = ec2
            }
        }

        val autoDailyCost = if (anyEc2Ok) estimateDailyCostUsd(detailRows) else 0.0
        val effectiveDailyCost = if (manualDailyCost > 0.0) manualDailyCost else autoDailyCost
        appendCreditAndCostMetrics(
            metrics = metrics,
            creditBalance = creditBalance,
            creditAnchorAt = creditAnchorAt,
            effectiveDailyCost = effectiveDailyCost,
            isManualDaily = manualDailyCost > 0.0,
            nowMs = now,
        )

        if (anyEc2Ok) {
            metrics += MonitorMetric(
                id = "instances_second", label = "EC2 实例", type = MetricType.STATUS,
                currentValue = totalRunning.toDouble(),
                totalValue = totalInstances.coerceAtLeast(totalRunning).toDouble(), unit = "台运行",
                resetAt = 0, remainingPercent = null,
            )
            detailRows.take(6).forEachIndexed { idx, d ->
                val stateLabel = when {
                    d.state.equals("running", true) -> "运行中"
                    d.state.equals("stopped", true) -> "已关机"
                    d.state.equals("terminated", true) -> "已释放"
                    else -> d.state.ifBlank { "未知" }
                }
                val title = buildString {
                    append(d.name.ifBlank { d.id.ifBlank { "EC2 #${idx + 1}" } })
                    if (d.type.isNotBlank()) append(" (${d.type})")
                }
                val sub = listOfNotNull(
                    stateLabel,
                    d.region.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                metrics += MonitorMetric(
                    id = "inst_${idx}_info",
                    label = title,
                    type = MetricType.STATUS,
                    currentValue = if (d.state.equals("running", true)) 1.0 else 0.0,
                    totalValue = 1.0,
                    unit = sub,
                    resetAt = 0,
                    remainingPercent = null,
                )
            }
        } else if (firstErr != null && metrics.none { it.isPrimary }) {
            return AdapterResult.Failure(firstErr.kind, "EC2 查询失败：${firstErr.message}；请在详情页锚定赠金到期日")
        }

        if (meta.optBoolean("freeTier", false)) {
            runCatching { freeTierUsage(key, region = FREE_TIER_REGION) }.getOrNull()
                ?.let { ft -> parseFreeTier(ft)?.let { u ->
                    metrics += MonitorMetric(
                        id = "freetier_second", label = "Free Tier 用量", type = MetricType.STATUS,
                        currentValue = u.used, totalValue = u.limit, unit = "h",
                        resetAt = 0, remainingPercent = null,
                    )
                } }
        }

        if (metrics.isEmpty()) {
            return AdapterResult.Failure(
                "PARSE",
                "缺少赠金到期时间：请在详情页「编辑」手动锚定（AWS 无公开 Credits API）",
            )
        }
        return AdapterResult.Success("AWS", metrics)
    }

    /** EC2 单次调用结果。 */
    sealed class InstancesResult {
        data class Ok(val xml: String) : InstancesResult()
        data class Err(val kind: String, val message: String) : InstancesResult()
    }

    data class InstanceDetail(
        val id: String,
        val name: String,
        val type: String,
        val state: String,
        val region: String = "",
        val hasPublicIp: Boolean = false,
    )

    data class InstancesXml(
        val running: Int,
        val total: Int,
        val types: List<String>,
        val details: List<InstanceDetail> = emptyList(),
    )
    data class FreeTierUsage(val used: Double, val limit: Double)

    companion object {
        const val EC2_VERSION = "2016-11-15"
        const val DEFAULT_REGION = "us-east-1"
        const val FREE_TIER_REGION = "us-east-1"

        /** 添加页 Host 预填：按 Region 派生 EC2 端点。 */
        fun endpointFor(region: String): String = "ec2.$region.amazonaws.com"

        private val EMPTY_BODY_SHA256 = sha256Hex(ByteArray(0))

        fun parseKey(raw: String): Pair<String, String>? {
            val parts = raw.split(":", limit = 2)
            if (parts.size != 2) return null
            val id = parts[0].trim()
            val secret = parts[1].trim()
            if (id.isBlank() || secret.isBlank()) return null
            return id to secret
        }

        private fun expiryMetric(expiryAt: Long, nowMs: Long): MonitorMetric {
            val daysLeft = ceil(((expiryAt - nowMs) / 86_400_000.0).coerceAtLeast(0.0))
            return MonitorMetric(
                id = "expiry_main", label = "赠金到期", type = MetricType.DURATION,
                currentValue = daysLeft, totalValue = 0.0, unit = "天",
                resetAt = expiryAt, remainingPercent = null,
            )
        }

        private fun creditMetric(balance: Double, anchorTotal: Double = balance, label: String = "赠金余额"): MonitorMetric = MonitorMetric(
            id = "credit_second", label = label, type = MetricType.AMOUNT,
            currentValue = balance, totalValue = anchorTotal, unit = "USD",
            resetAt = 0, remainingPercent = null,
        )

        /** 从 metaJson 读取赠金起算时间戳：优先 creditAnchorAt(ms)，其次 creditAnchorDate(yyyy-MM-dd)。 */
        fun resolveAnchorTime(meta: JSONObject): Long {
            val ms = meta.optLong("creditAnchorAt", 0L)
            if (ms > 0L) return ms
            val dateStr = meta.optString("creditAnchorDate").trim()
            if (dateStr.isBlank()) return 0L
            return runCatching {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
                    .parse(dateStr)?.time ?: 0L
            }.getOrDefault(0L)
        }

        /**
         * 基于运行中 EC2 实例规格 + 区域 + 公网 IPv4（$0.005/h）估算每日按量费用（USD/天），免 Cost Explorer API 费用。
         * 已关机 / 已释放实例不计入计算时费。
         */
        fun estimateDailyCostUsd(details: List<InstanceDetail>): Double {
            var daily = 0.0
            for (d in details) {
                if (!d.state.equals("running", ignoreCase = true)) continue
                val baseHr = EC2_US_EAST_1_HOURLY[d.type.lowercase(Locale.US)] ?: DEFAULT_EC2_HOURLY
                val mult = regionPriceMultiplier(d.region)
                val ipHr = if (d.hasPublicIp) PUBLIC_IPV4_HOURLY else 0.0
                daily += (baseHr * mult + ipHr) * 24.0
            }
            return daily
        }

        private fun regionPriceMultiplier(region: String): Double = when (region.lowercase(Locale.US)) {
            "us-east-1", "us-east-2", "us-west-2" -> 1.00
            "ap-south-1" -> 1.06
            "us-west-1", "ca-central-1", "eu-west-1", "eu-central-1", "eu-north-1" -> 1.14
            "ap-southeast-1", "ap-southeast-2", "ap-east-1" -> 1.24
            "ap-northeast-1", "ap-northeast-2" -> 1.28
            else -> 1.15
        }

        private const val PUBLIC_IPV4_HOURLY = 0.005
        private const val DEFAULT_EC2_HOURLY = 0.0104
        private val EC2_US_EAST_1_HOURLY = mapOf(
            "t4g.nano" to 0.0042,
            "t4g.micro" to 0.0084,
            "t4g.small" to 0.0168,
            "t4g.medium" to 0.0336,
            "t4g.large" to 0.0672,
            "t3.nano" to 0.0052,
            "t3.micro" to 0.0104,
            "t3.small" to 0.0208,
            "t3.medium" to 0.0416,
            "t3.large" to 0.0832,
            "t3a.nano" to 0.0047,
            "t3a.micro" to 0.0094,
            "t3a.small" to 0.0188,
            "t3a.medium" to 0.0376,
            "t3a.large" to 0.0752,
            "t2.nano" to 0.0058,
            "t2.micro" to 0.0116,
            "t2.small" to 0.0230,
            "t2.medium" to 0.0464,
            "c6g.medium" to 0.0340,
            "c7g.medium" to 0.0361,
            "m6g.medium" to 0.0385,
            "m7g.medium" to 0.0408,
        )

        /** 产出赠金余额（按日费自动扣减）+ 日费 + 预计月费，与阿里云复用 METRIC_DAILY_SPEND / METRIC_MONTH_SPEND。 */
        fun appendCreditAndCostMetrics(
            metrics: MutableList<MonitorMetric>,
            creditBalance: Double,
            creditAnchorAt: Long,
            effectiveDailyCost: Double,
            isManualDaily: Boolean,
            nowMs: Long,
        ) {
            if (!creditBalance.isNaN() && creditBalance >= 0.0) {
                val deducted = if (effectiveDailyCost > 0.0 && creditAnchorAt > 0L && nowMs > creditAnchorAt) {
                    ((nowMs - creditAnchorAt) / 86_400_000.0) * effectiveDailyCost
                } else {
                    0.0
                }
                val remaining = (creditBalance - deducted).coerceAtLeast(0.0)
                val label = if (deducted > 0.005) "赠金余额（按日扣减）" else "赠金余额"
                metrics += creditMetric(balance = remaining, anchorTotal = creditBalance, label = label)
            }
            if (effectiveDailyCost > 0.0) {
                metrics += MonitorMetric(
                    id = AliyunCloudAdapter.METRIC_DAILY_SPEND,
                    label = if (isManualDaily) "每日计费（手动）" else "估算日费",
                    type = MetricType.AMOUNT,
                    currentValue = effectiveDailyCost,
                    totalValue = effectiveDailyCost,
                    unit = "USD",
                    resetAt = 0,
                    remainingPercent = null,
                )
                val monthly = effectiveDailyCost * 30.0
                metrics += MonitorMetric(
                    id = AliyunCloudAdapter.METRIC_MONTH_SPEND,
                    label = "预计月费",
                    type = MetricType.AMOUNT,
                    currentValue = monthly,
                    totalValue = monthly,
                    unit = "USD",
                    resetAt = 0,
                    remainingPercent = null,
                )
            }
        }

        // ── SigV4 原语（纯函数，可单测） ──────────────────────────────

        fun percentEncode(s: String): String =
            URLEncoder.encode(s, "UTF-8")
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~")

        fun sha256Hex(data: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(data)
                .joinToString("") { "%02x".format(it) }

        fun hmacSha256(key: ByteArray, data: String): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key, "HmacSHA256"))
            return mac.doFinal(data.toByteArray(Charsets.UTF_8))
        }

        fun hmacSha256Hex(key: ByteArray, data: String): String =
            hmacSha256(key, data).joinToString("") { "%02x".format(it) }

        fun amzDates(nowMs: Long): Pair<String, String> {
            val fmt = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val amzDate = fmt.format(Date(nowMs))
            val dateStamp = amzDate.substring(0, 8)
            return amzDate to dateStamp
        }

        /**
         * SigV4 Authorization 头。signedHeaders 恒为 "host;x-amz-date"（GET，无 body）；
         * POST（FreeTier）额外带 content-type / x-amz-target，由 extraHeaders 传入。
         */
        fun sigV4Authorization(
            keyId: String,
            secret: String,
            region: String,
            service: String,
            host: String,
            nowMs: Long,
            method: String,
            canonicalQuery: String,
            payloadHash: String,
            extraHeaders: SortedMap<String, String> = TreeMap(),
        ): String {
            val (amzDate, dateStamp) = amzDates(nowMs)
            val headers = TreeMap<String, String>()
            headers["host"] = host
            headers["x-amz-date"] = amzDate
            headers.putAll(extraHeaders)
            val canonicalHeaders = headers.entries.joinToString("") { "${it.key}:${it.value.trim()}\n" }
            val signedHeaders = headers.keys.joinToString(";")
            val canonicalRequest = buildString {
                append(method).append('\n')
                append('/').append('\n')
                append(canonicalQuery).append('\n')
                append(canonicalHeaders).append('\n')
                append(signedHeaders).append('\n')
                append(payloadHash)
            }
            val scope = "$dateStamp/$region/$service/aws4_request"
            val stringToSign = buildString {
                append("AWS4-HMAC-SHA256\n")
                append(amzDate).append('\n')
                append(scope).append('\n')
                append(sha256Hex(canonicalRequest.toByteArray(Charsets.UTF_8)))
            }
            var signingKey = ("AWS4$secret").toByteArray(Charsets.UTF_8)
            signingKey = hmacSha256(signingKey, dateStamp)
            signingKey = hmacSha256(signingKey, region)
            signingKey = hmacSha256(signingKey, service)
            signingKey = hmacSha256(signingKey, "aws4_request")
            val signature = hmacSha256Hex(signingKey, stringToSign)
            return "AWS4-HMAC-SHA256 Credential=$keyId/$scope, SignedHeaders=$signedHeaders, Signature=$signature"
        }

        // ── 网络调用 ──────────────────────────────────────────────────

        fun ec2DescribeInstances(host: String, region: String, key: Pair<String, String>): InstancesResult {
            return try {
                val params = TreeMap<String, String>()
                params["Action"] = "DescribeInstances"
                params["Version"] = EC2_VERSION
                params["MaxResults"] = "10"
                val query = params.entries.joinToString("&") {
                    "${percentEncode(it.key)}=${percentEncode(it.value)}"
                }
                val (keyId, secret) = key
                val nowMs = System.currentTimeMillis()
                val (amzDate, _) = amzDates(nowMs)
                val auth = sigV4Authorization(
                    keyId = keyId, secret = secret, region = region, service = "ec2",
                    host = host, nowMs = nowMs,
                    method = "GET", canonicalQuery = query, payloadHash = EMPTY_BODY_SHA256,
                )
                val conn = (URL("https://$host/?$query").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("X-Amz-Date", amzDate)
                    setRequestProperty("Authorization", auth)
                    setRequestProperty("User-Agent", "quota-board/1.x")
                }
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                conn.disconnect()
                if (code !in 200..299) {
                    val msg = Regex("<Message>([^<]+)</Message>").find(body)?.groupValues?.get(1)
                        ?: "HTTP $code"
                    val kind = when {
                        code == 401 || code == 403 -> "AUTH"
                        code == 429 || code == 503 -> "RATE"
                        else -> "API"
                    }
                    InstancesResult.Err(kind, msg)
                } else InstancesResult.Ok(body)
            } catch (t: Throwable) {
                InstancesResult.Err("NETWORK", t.message ?: t.javaClass.simpleName)
            }
        }

        /** GetFreeTierUsage（可选接口，仅 us-east-1）；失败由调用方静默吞掉。 */
        fun freeTierUsage(key: Pair<String, String>, region: String = FREE_TIER_REGION): String? {
            return try {
                val host = "freetier.$region.amazonaws.com"
                val body = "{}"
                val (keyId, secret) = key
                val nowMs = System.currentTimeMillis()
                val (amzDate, _) = amzDates(nowMs)
                val extra = sortedMapOf(
                    "content-type" to "application/x-amz-json-1.1",
                    "x-amz-target" to "AWSFreeTierService.GetFreeTierUsage",
                )
                val auth = sigV4Authorization(
                    keyId = keyId, secret = secret, region = region, service = "freetier",
                    host = host, nowMs = nowMs,
                    method = "POST", canonicalQuery = "", payloadHash = sha256Hex(body.toByteArray(Charsets.UTF_8)),
                    extraHeaders = extra,
                )
                val conn = (URL("https://$host/").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    extra.forEach { (k, v) -> setRequestProperty(k, v) }
                    setRequestProperty("X-Amz-Date", amzDate)
                    setRequestProperty("Authorization", auth)
                    setRequestProperty("User-Agent", "quota-board/1.x")
                    doOutput = true
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                conn.disconnect()
                text.takeIf { code in 200..299 }
            } catch (_: Throwable) {
                null
            }
        }

        // ── 解析（纯函数，可单测） ────────────────────────────────────

        /** EC2 DescribeInstances XML → 运行数 / 总数 / 规格名列表 / 逐台实例明细；解析失败返回 null。 */
        fun parseInstancesXml(xml: String, region: String = ""): InstancesXml? {
            return try {
                val dbf = DocumentBuilderFactory.newInstance().apply {
                    isNamespaceAware = false
                    try {
                        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                    } catch (_: Throwable) {
                    }
                    try {
                        setFeature("http://xml.org/sax/features/external-general-entities", false)
                    } catch (_: Throwable) {
                    }
                    try {
                        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                    } catch (_: Throwable) {
                    }
                }
                val doc = dbf.newDocumentBuilder().parse(InputSource(StringReader(xml)))
                var running = 0
                val types = ArrayList<String>()
                val details = ArrayList<InstanceDetail>()

                val items = doc.getElementsByTagName("item")
                for (i in 0 until items.length) {
                    val el = items.item(i) as? Element ?: continue
                    val parentTag = (el.parentNode as? Element)?.tagName.orEmpty()
                    // 只处理 <instancesSet><item>，跳过外层 <reservationSet><item> 与内层 tagSet/groupSet
                    if (!parentTag.equals("instancesSet", ignoreCase = true)) continue
                    val stateEls = el.getElementsByTagName("instanceState")
                    if (stateEls.length == 0) continue
                    val idNode = el.getElementsByTagName("instanceId").item(0)
                    val stateEl = stateEls.item(0) as? Element ?: continue
                    val stateName = stateEl.getElementsByTagName("name").item(0)?.textContent.orEmpty().trim()
                    if (stateName.equals("running", ignoreCase = true)) running++
                    val instId = idNode?.textContent.orEmpty().trim()
                    val instType = el.getElementsByTagName("instanceType").item(0)?.textContent.orEmpty().trim()
                    if (instType.isNotBlank()) types += instType

                    var tagName = ""
                    val tagSets = el.getElementsByTagName("tagSet")
                    if (tagSets.length > 0) {
                        val tagItems = (tagSets.item(0) as? Element)?.getElementsByTagName("item")
                        if (tagItems != null) {
                            for (j in 0 until tagItems.length) {
                                val tEl = tagItems.item(j) as? Element ?: continue
                                val k = tEl.getElementsByTagName("key").item(0)?.textContent.orEmpty().trim()
                                if (k.equals("Name", ignoreCase = true)) {
                                    tagName = tEl.getElementsByTagName("value").item(0)?.textContent.orEmpty().trim()
                                    break
                                }
                            }
                        }
                    }
                    val publicIp = el.getElementsByTagName("ipAddress").item(0)?.textContent.orEmpty().trim()
                    details += InstanceDetail(
                        id = instId,
                        name = tagName,
                        type = instType,
                        state = stateName,
                        region = region,
                        hasPublicIp = publicIp.isNotBlank(),
                    )
                }

                // 兜底：若精简 XML 未包在 instancesSet/item 里，回退直接数 instanceState
                if (details.isEmpty()) {
                    val states = doc.getElementsByTagName("instanceState")
                    val total = states.length
                    for (i in 0 until total) {
                        val el = states.item(i) as? Element ?: continue
                        val name = el.getElementsByTagName("name").item(0)?.textContent.orEmpty()
                        if (name.equals("running", ignoreCase = true)) running++
                    }
                    val typeNodes = doc.getElementsByTagName("instanceType")
                    for (i in 0 until typeNodes.length) {
                        types += typeNodes.item(i).textContent
                    }
                    return if (total == 0 && types.isEmpty()) null
                    else InstancesXml(running = running, total = total, types = types)
                }

                InstancesXml(running = running, total = details.size, types = types, details = details)
            } catch (_: Throwable) {
                null
            }
        }

        /** GetFreeTierUsage JSON → EC2 用量（兼容真实 AWS actualUsageAmount/limit 与旧测试字段）。 */
        fun parseFreeTier(json: String): FreeTierUsage? {
            return runCatching {
                val root = JSONObject(json)
                val usages = root.optJSONArray("freeTierUsages") ?: return null
                for (i in 0 until usages.length()) {
                    val o = usages.optJSONObject(i) ?: continue
                    val service = o.optString("service").orEmpty()
                    if (service.contains("EC2", ignoreCase = true) || service.contains("Elastic Compute", true)) {
                        val used = if (o.has("actualUsageAmount")) o.optDouble("actualUsageAmount", 0.0)
                        else o.optDouble("freeTierAmount", 0.0)
                        val limit = if (o.has("limit")) o.optDouble("limit", 0.0)
                        else o.optDouble("monthlyLimit", 0.0)
                        if (limit > 0.0) return FreeTierUsage(used = used, limit = limit)
                    }
                }
                null
            }.getOrNull()
        }

        /** 手动到期 + 赠金余额 → 指标列表（纯手动模式；供单测与详情页编辑回显共用）。 */
        fun manualMetrics(expiryAt: Long, creditBalance: Double, nowMs: Long): List<MonitorMetric> {
            if (expiryAt <= 0L) return emptyList()
            val metrics = ArrayList<MonitorMetric>()
            metrics += expiryMetric(expiryAt, nowMs)
            if (!creditBalance.isNaN() && creditBalance > 0.0) metrics += creditMetric(creditBalance)
            return metrics
        }
    }
}

package com.glmquota.widget.adapter

import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import org.json.JSONObject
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
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.ceil
import kotlin.math.min

/**
 * 阿里云云账户适配器（Phase 2 · 云账户层）：纯 Kotlin ACS3-HMAC-SHA256 签名，零云 SDK 依赖。
 *
 * 拉取三个免费只读接口（任一失败仅降级对应指标，全部失败才整体失败）：
 *  - bssopenapi.aliyuncs.com → QueryCashCoupons（代金券/赠金余额 + 每张券 ExpiryTime）
 *  - bssopenapi.aliyuncs.com → QueryAccountBalance（账户现金余额）
 *  - ecs.<region>.aliyuncs.com → DescribeInstances（ECS 实例运行态 + ExpiredTime）
 *
 * 产出指标：
 *  - expiry_main   （DURATION · 天，resetAt = 最早到期时间戳；metaJson.expiryAt 可手动锚定参与取 min）
 *  - coupon_second （AMOUNT · CNY，代金券/赠金总额）
 *  - balance_second（AMOUNT · CNY，现金余额）
 *  - instances_second（STATUS，current = 运行中实例数，total = 实例总数，unit = "台运行"）
 *
 * apiKey = "AccessKeyId:AccessKeySecret"（RAM 只读子账号，密钥存 apiKeyEnc）；
 * metaJson 可选字段：region（默认 cn-hangzhou）、expiryAt（手动锚定到期时间戳 ms）。
 */
class AliyunCloudAdapter : MonitorAdapter {

    override val sourceId = "aliyun_cloud"
    override fun displayName() = "阿里云账户"
    override fun summary() = "代金券 / 赠金 + 到期倒计时 + ECS 运行态（RAM 只读，免 SDK）"
    override fun defaultHost() = "business.aliyuncs.com"
    override fun supportsCustomHost() = false

    override fun fetch(apiKey: String, host: String): AdapterResult = fetch(apiKey, host, metaJson = "")

    override fun fetch(apiKey: String, host: String, metaJson: String): AdapterResult {
        val key = parseKey(apiKey)
            ?: return AdapterResult.Failure(
                "AUTH",
                "请按 AccessKeyId:AccessKeySecret 格式填写 RAM 只读子账号密钥（冒号分隔）",
            )

        val meta = runCatching { JSONObject(metaJson.ifBlank { "{}" }) }.getOrNull() ?: JSONObject()
        val region = meta.optString("region").ifBlank { DEFAULT_REGION }
        val manualExpiryAt = meta.optLong("expiryAt", 0L)
        // 阿里云 BSS OpenAPI 官方外网域名为 business.aliyuncs.com（兼容旧版已落库的 bssopenapi.aliyuncs.com）
        val bssHost = if (host.isBlank() || host == "bssopenapi.aliyuncs.com") defaultHost() else host

        val coupons = rpcGet(bssHost, ACTION_COUPONS, BSS_VERSION, mapOf("EffectiveOrNot" to "true"), key)
        val balance = rpcGet(bssHost, ACTION_BALANCE, BSS_VERSION, emptyMap(), key)
        val ecs = rpcGet(
            "ecs.$region.aliyuncs.com", ACTION_INSTANCES, ECS_VERSION,
            mapOf("RegionId" to region, "PageSize" to "10", "PageNumber" to "1"), key,
        )

        val errors = listOf(coupons, balance, ecs).filterIsInstance<RpcResult.Err>()
        if (errors.size == 3) {
            val first = errors.first()
            return AdapterResult.Failure(first.kind, "阿里云接口全部失败：${first.message}")
        }

        val metrics = parseMetrics(
            couponJson = (coupons as? RpcResult.Ok)?.body,
            balanceJson = (balance as? RpcResult.Ok)?.body,
            ecsJson = (ecs as? RpcResult.Ok)?.body,
            manualExpiryAt = manualExpiryAt,
            nowMs = System.currentTimeMillis(),
        )
        if (metrics.isEmpty()) {
            return AdapterResult.Failure("API", "未获取到任何账户或实例信息（检查 RAM 只读权限或手动锚定到期日）")
        }
        return AdapterResult.Success("阿里云", metrics)
    }

    /** 单次 RPC 调用结果：Ok 成功体 / Err 分类失败（AUTH/RATE/API/NETWORK）。 */
    sealed class RpcResult {
        data class Ok(val body: String) : RpcResult()
        data class Err(val kind: String, val message: String) : RpcResult()
    }

    companion object {
        const val BSS_VERSION = "2017-12-14"
        const val ECS_VERSION = "2014-05-26"
        const val ACTION_COUPONS = "QueryCashCoupons"
        const val ACTION_BALANCE = "QueryAccountBalance"
        const val ACTION_INSTANCES = "DescribeInstances"
        const val DEFAULT_REGION = "cn-hangzhou"

        /** 添加页 Host 预填：BSS 端点与 Region 无关（ECS 子请求内部按 Region 派生）。 */
        @Suppress("UNUSED_PARAMETER")
        fun endpointFor(region: String): String = "business.aliyuncs.com"
        /** ECS 按量实例 ExpiredTime 为 2999-01-01（永久），视为无到期不参与倒计时。 */
        const val PERPETUAL_EXPIRY_YEAR = 2100

        private val EMPTY_BODY_SHA256 = sha256Hex(ByteArray(0))

        /** 拆 "Id:Secret"（secret 不含冒号；limit=2 保证安全）。 */
        fun parseKey(raw: String): Pair<String, String>? {
            val parts = raw.split(":", limit = 2)
            if (parts.size != 2) return null
            val id = parts[0].trim()
            val secret = parts[1].trim()
            if (id.isBlank() || secret.isBlank()) return null
            return id to secret
        }

        // ── 签名原语（纯函数，可单测） ────────────────────────────────

        /** RFC3986 percentEncode：不编码 A–Z a–z 0–9 - _ . ~；空格 → %20。 */
        fun percentEncode(s: String): String =
            URLEncoder.encode(s, "UTF-8")
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~")

        fun sha256Hex(data: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(data)
                .joinToString("") { "%02x".format(it) }

        fun hmacSha256Hex(secret: ByteArray, data: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(secret, "HmacSHA256"))
            return mac.doFinal(data.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }

        /**
         * ACS3 规范请求串：
         * HTTPMethod \n CanonicalURI \n CanonicalQueryString \n CanonicalHeaders \n SignedHeaders \n hashedPayload
         * CanonicalHeaders = 按小写名 ASCII 排序的 "name:value\n"。
         */
        fun canonicalRequest(
            method: String,
            uri: String,
            query: String,
            headers: SortedMap<String, String>,
            payloadHash: String,
        ): String = buildString {
            append(method).append('\n')
            append(uri).append('\n')
            append(query).append('\n')
            headers.forEach { (k, v) -> append(k).append(':').append(v.trim()).append('\n') }
            append('\n')
            append(headers.keys.joinToString(";")).append('\n')
            append(payloadHash)
        }

        /** Authorization 头：ACS3-HMAC-SHA256 Credential=…, SignedHeaders=…, Signature=…。 */
        fun acs3Authorization(
            keyId: String,
            keySecret: String,
            headers: SortedMap<String, String>,
            canonical: String,
        ): String {
            val stringToSign = "ACS3-HMAC-SHA256\n" + sha256Hex(canonical.toByteArray(Charsets.UTF_8))
            val signature = hmacSha256Hex(keySecret.toByteArray(Charsets.UTF_8), stringToSign)
            return "ACS3-HMAC-SHA256 Credential=$keyId, SignedHeaders=${headers.keys.joinToString(";")}, Signature=$signature"
        }

        /** ISO8601 GMT 时间戳（x-acs-date）。 */
        fun acsTimestamp(nowMs: Long): String =
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(Date(nowMs))

        /**
         * 阿里云时间解析：兼容 "2026-01-02T16:00:00Z"（UTC）、"2026-01-02T16:00Z"（ECS 常见无秒格式）与 "2026-01-02 16:00:00"（GMT+8）。
         * 解析失败返回 null（缺字段容错）。
         */
        fun parseAliyunTime(raw: String): Long? {
            if (raw.isBlank()) return null
            val formats = listOf(
                "yyyy-MM-dd'T'HH:mm:ss'Z'" to "UTC",
                "yyyy-MM-dd'T'HH:mm'Z'" to "UTC",
                "yyyy-MM-dd HH:mm:ss" to "GMT+8",
            )
            for ((fmt, tz) in formats) {
                try {
                    val sdf = SimpleDateFormat(fmt, Locale.US)
                    sdf.timeZone = TimeZone.getTimeZone(tz)
                    sdf.isLenient = false
                    val d = sdf.parse(raw) ?: continue
                    return d.time
                } catch (_: Exception) {
                    // 尝试下一种格式
                }
            }
            return null
        }

        // ── 网络调用（不可单测；签名部分已抽纯函数） ──────────────────

        fun rpcGet(
            endpoint: String,
            action: String,
            version: String,
            extraParams: Map<String, String>,
            key: Pair<String, String>,
        ): RpcResult {
            return try {
                val (keyId, keySecret) = key
                val params = TreeMap<String, String>()
                params["Action"] = action
                params["Version"] = version
                params["Format"] = "JSON"
                extraParams.forEach { (k, v) -> params[k] = v }
                val query = params.entries.joinToString("&") {
                    "${percentEncode(it.key)}=${percentEncode(it.value)}"
                }
                val headers = sortedMapOf(
                    "host" to endpoint,
                    "x-acs-action" to action,
                    "x-acs-content-sha256" to EMPTY_BODY_SHA256,
                    "x-acs-date" to acsTimestamp(System.currentTimeMillis()),
                    "x-acs-signature-nonce" to UUID.randomUUID().toString(),
                    "x-acs-version" to version,
                )
                val canonical = canonicalRequest("GET", "/", query, headers, EMPTY_BODY_SHA256)
                val auth = acs3Authorization(keyId, keySecret, headers, canonical)

                val conn = (URL("https://$endpoint/?$query").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    headers.forEach { (k, v) -> if (k != "host") setRequestProperty(k, v) }
                    setRequestProperty("Authorization", auth)
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "quota-board/1.x")
                }
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                conn.disconnect()

                if (code !in 200..299) {
                    val root = runCatching { JSONObject(body) }.getOrNull()
                    val apiCode = root?.optString("Code").orEmpty()
                    val apiMsg = root?.optString("Message").orEmpty()
                    return RpcResult.Err(kindOf(apiCode, code), apiMsg.ifBlank { "HTTP $code" })
                }
                // 业务错误：HTTP 200 但响应体带非 Success 的 Code 字段（无业务数据字段）。
                val root = runCatching { JSONObject(body) }.getOrNull()
                val apiCode = root?.optString("Code").orEmpty()
                if (root != null && apiCode.isNotBlank() && !apiCode.equals("Success", ignoreCase = true) &&
                    !body.contains("CashCoupon") && !body.contains("Instances") &&
                    !body.contains("AvailableAmount")
                ) {
                    return RpcResult.Err(
                        kindOf(apiCode, 200),
                        root.optString("Message").ifBlank { apiCode },
                    )
                }
                RpcResult.Ok(body)
            } catch (t: Throwable) {
                RpcResult.Err("NETWORK", t.message ?: t.javaClass.simpleName)
            }
        }

        private fun kindOf(apiCode: String, httpCode: Int): String = when {
            apiCode.contains("InvalidAccessKeyId", true) ||
                apiCode.contains("SignatureDoesNotMatch", true) ||
                apiCode.contains("Forbidden", true) ||
                apiCode.contains("AccessDenied", true) -> "AUTH"
            httpCode == 429 -> "RATE"
            else -> "API"
        }

        // ── 指标解析（纯函数，可单测） ────────────────────────────────

        /**
         * 三个接口响应 → 指标列表；任一响应为 null 仅跳过对应指标。
         * 主指标 expiry_main：各张券 ExpiryTime / ECS ExpiredTime（排除 2999 永久）/ 手动锚定 expiryAt 取最早。
         */
        fun parseMetrics(
            couponJson: String?,
            balanceJson: String?,
            ecsJson: String?,
            manualExpiryAt: Long,
            nowMs: Long,
        ): List<MonitorMetric> {
            val metrics = ArrayList<MonitorMetric>()

            var couponSum = 0.0
            var earliest = Long.MAX_VALUE
            if (couponJson != null) runCatching {
                val root = JSONObject(couponJson)
                // 真实 BSS QueryCashCoupons 在 Data.CashCoupon；兼容旧测试的 CashCoupons.CashCoupon
                val arr = root.optJSONObject("Data")?.optJSONArray("CashCoupon")
                    ?: root.optJSONObject("CashCoupons")?.optJSONArray("CashCoupon")
                    ?: return@runCatching
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val amount = o.optString("Balance")
                        .ifBlank { o.optString("ApplicableAmount") }
                        .replace(",", "")
                        .toDoubleOrNull() ?: 0.0
                    couponSum += amount
                    parseAliyunTime(o.optString("ExpiryTime"))?.let { t ->
                        if (t > nowMs) earliest = min(earliest, t)
                    }
                }
            }

            var cash = Double.NaN
            if (balanceJson != null) runCatching {
                val root = JSONObject(balanceJson)
                // 真实 BSS QueryAccountBalance 在 Data.AvailableAmount；兼容根级 AvailableAmount
                val rawAmt = root.optJSONObject("Data")?.optString("AvailableAmount")
                    ?.takeIf { it.isNotBlank() }
                    ?: root.optString("AvailableAmount")
                cash = rawAmt.replace(",", "").toDoubleOrNull() ?: Double.NaN
            }

            var running = -1
            var total = -1
            val ecsDetails = ArrayList<MonitorMetric>()
            if (ecsJson != null) runCatching {
                val root = JSONObject(ecsJson)
                total = root.optInt("TotalCount", -1)
                val arr = root.optJSONObject("Instances")?.optJSONArray("Instance") ?: return@runCatching
                if (running < 0) running = 0
                if (total < 0) total = arr.length()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val st = o.optString("Status")
                    val isRun = st.equals("Running", ignoreCase = true)
                    if (isRun) running++
                    parseAliyunTime(o.optString("ExpiredTime"))?.let { t ->
                        // 按量实例 ExpiredTime=2999-01-01（永久），2100 年后视为无到期
                        if (t > nowMs && t < earliestOf(PERPETUAL_EXPIRY_YEAR)) earliest = min(earliest, t)
                    }
                    if (ecsDetails.size < 6) {
                        val name = o.optString("InstanceName").ifBlank { o.optString("InstanceId") }
                        val spec = o.optString("InstanceType")
                        val reg = o.optString("RegionId")
                        if (name.isNotBlank() || spec.isNotBlank()) {
                            val title = buildString {
                                append(name.ifBlank { "ECS #${ecsDetails.size + 1}" })
                                if (spec.isNotBlank()) append(" ($spec)")
                            }
                            val stLabel = when {
                                isRun -> "运行中"
                                st.equals("Stopped", ignoreCase = true) -> "已停止"
                                else -> st.ifBlank { "未知" }
                            }
                            val sub = listOfNotNull(stLabel, reg.takeIf { it.isNotBlank() }).joinToString(" · ")
                            ecsDetails += MonitorMetric(
                                id = "inst_${ecsDetails.size}_info",
                                label = title,
                                type = MetricType.STATUS,
                                currentValue = if (isRun) 1.0 else 0.0,
                                totalValue = 1.0,
                                unit = sub,
                                resetAt = 0,
                                remainingPercent = null,
                            )
                        }
                    }
                }
            }

            if (manualExpiryAt > 0) earliest = min(earliest, manualExpiryAt)

            if (earliest != Long.MAX_VALUE) {
                val daysLeft = ceil(((earliest - nowMs) / 86_400_000.0).coerceAtLeast(0.0))
                metrics += MonitorMetric(
                    id = "expiry_main", label = "赠金到期", type = MetricType.DURATION,
                    currentValue = daysLeft, totalValue = 0.0, unit = "天",
                    resetAt = earliest, remainingPercent = null,
                )
            }
            if (couponSum > 0.0) {
                metrics += MonitorMetric(
                    id = "coupon_second", label = "代金券 / 赠金", type = MetricType.AMOUNT,
                    currentValue = couponSum, totalValue = couponSum, unit = "CNY",
                    resetAt = 0, remainingPercent = null,
                )
            }
            if (!cash.isNaN()) {
                metrics += MonitorMetric(
                    id = "balance_second", label = "现金余额", type = MetricType.AMOUNT,
                    currentValue = cash, totalValue = cash, unit = "CNY",
                    resetAt = 0, remainingPercent = null,
                )
            }
            if (running >= 0) {
                metrics += MonitorMetric(
                    id = "instances_second", label = "ECS 实例", type = MetricType.STATUS,
                    currentValue = running.toDouble(),
                    totalValue = total.coerceAtLeast(running).toDouble(), unit = "台运行",
                    resetAt = 0, remainingPercent = null,
                )
                metrics.addAll(ecsDetails)
            }
            return metrics
        }

        private fun earliestOf(year: Int): Long {
            val cal = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            cal.clear()
            cal.set(year, 0, 1, 0, 0, 0)
            return cal.timeInMillis
        }
    }
}

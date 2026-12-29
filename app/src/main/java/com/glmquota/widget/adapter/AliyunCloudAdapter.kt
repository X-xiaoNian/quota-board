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
        val rawRegion = meta.optString("region").trim()
        val manualExpiryAt = meta.optLong("expiryAt", 0L)
        val manualCreditBalance = meta.optDouble("creditBalance", Double.NaN)
        val creditBaselineMonth = meta.optString("creditBaselineMonth").trim()
        val creditBaselineSpent = meta.optDouble("creditBaselineSpent", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it }
        // 阿里云 BSS OpenAPI 官方外网域名为 business.aliyuncs.com（兼容旧版已落库的 bssopenapi.aliyuncs.com）
        val bssHost = if (host.isBlank() || host == "bssopenapi.aliyuncs.com") defaultHost() else host
        val nowMs = System.currentTimeMillis()

        val coupons = rpcGet(bssHost, ACTION_COUPONS, BSS_VERSION, mapOf("EffectiveOrNot" to "true"), key)
        val prepaid = rpcGet(bssHost, ACTION_PREPAID, BSS_VERSION, mapOf("EffectiveOrNot" to "true"), key)
        val redeem = rpcGet(bssHost, ACTION_REDEEM, BSS_VERSION, mapOf("EffectiveOrNot" to "true"), key)
        val balance = rpcGet(bssHost, ACTION_BALANCE, BSS_VERSION, emptyMap(), key)

        // 每日计费与月度账单（GMT+8 阿里云账期）：用于展示日消耗并从手动赠金余额自动扣减
        val (todayDate, yesterdayDate, currentMonth, yesterdayMonth) = billingDates(nowMs)
        val yesterdayBill = rpcGet(
            bssHost, ACTION_ACCOUNT_BILL, BSS_VERSION,
            mapOf(
                "BillingCycle" to yesterdayMonth,
                "Granularity" to "DAILY",
                "BillingDate" to yesterdayDate,
                "PageSize" to "100",
                "PageNum" to "1",
            ),
            key,
        )
        var dailyBillJson = (yesterdayBill as? RpcResult.Ok)?.body
        var dailyBillLabel = "昨日计费"
        val yesterdayAmt = parseBillTotal(dailyBillJson)
        if (yesterdayAmt == null || yesterdayAmt <= 0.0) {
            val todayBill = rpcGet(
                bssHost, ACTION_ACCOUNT_BILL, BSS_VERSION,
                mapOf(
                    "BillingCycle" to currentMonth,
                    "Granularity" to "DAILY",
                    "BillingDate" to todayDate,
                    "PageSize" to "100",
                    "PageNum" to "1",
                ),
                key,
            )
            val todayBody = (todayBill as? RpcResult.Ok)?.body
            val todayAmt = parseBillTotal(todayBody)
            if (todayAmt != null && (yesterdayAmt == null || todayAmt > 0.0)) {
                dailyBillJson = todayBody
                dailyBillLabel = "今日计费"
            }
        }

        val monthsToQuery = if (!manualCreditBalance.isNaN() && manualCreditBalance >= 0.0 && creditBaselineMonth.isNotBlank()) {
            billingMonthsBetween(creditBaselineMonth, currentMonth, maxMonths = 12)
        } else {
            listOf(currentMonth)
        }
        val monthBillJsons = monthsToQuery.mapNotNull { m ->
            (rpcGet(bssHost, ACTION_BILL_OVERVIEW, BSS_VERSION, mapOf("BillingCycle" to m), key) as? RpcResult.Ok)?.body
        }

        // ECS 查询：先查用户填的 Region（支持逗号多区）；若填错/为空/0台，自动扫常用地域找出真实 ECS
        val (ecsBodies, ecsErr) = fetchEcsSmart(rawRegion, key)

        val coreResults = listOf(coupons, prepaid, balance)
        val allBssFailed = coreResults.all { it is RpcResult.Err }
        if (allBssFailed && ecsBodies.isEmpty()) {
            val first = (coreResults.firstOrNull { it is RpcResult.Err } as? RpcResult.Err)
                ?: ecsErr
                ?: RpcResult.Err("API", "未知错误")
            return AdapterResult.Failure(first.kind, "阿里云接口全部失败：${first.message}")
        }

        val diagnostics = ArrayList<Pair<String, String>>()
        if (coupons is RpcResult.Err && prepaid is RpcResult.Err) {
            diagnostics += "卡券诊断" to coupons.message
        }
        if (ecsBodies.isEmpty() && ecsErr != null) {
            diagnostics += "ECS 诊断" to ecsErr.message
        }

        val metrics = parseMetrics(
            couponJson = (coupons as? RpcResult.Ok)?.body,
            balanceJson = (balance as? RpcResult.Ok)?.body,
            ecsJson = ecsBodies.firstOrNull(),
            manualExpiryAt = manualExpiryAt,
            nowMs = nowMs,
            prepaidJson = (prepaid as? RpcResult.Ok)?.body,
            redeemJson = (redeem as? RpcResult.Ok)?.body,
            extraEcsJsons = ecsBodies.drop(1),
            diagnostics = diagnostics,
            dailyBillJson = dailyBillJson,
            dailyBillLabel = dailyBillLabel,
            monthBillJsons = monthBillJsons,
            manualCreditBalance = manualCreditBalance,
            creditBaselineSpent = creditBaselineSpent,
        )
        if (metrics.isEmpty()) {
            return AdapterResult.Failure("API", "未获取到任何账户或实例信息（检查 RAM 只读权限或手动锚定到期日）")
        }
        return AdapterResult.Success("阿里云", metrics)
    }

    /** 智能查询 ECS：先查用户指定 Region；若失败或 0 台，自动并发扫描常用国内/海外地域找出真实实例。 */
    private fun fetchEcsSmart(rawRegion: String, key: Pair<String, String>): Pair<List<String>, RpcResult.Err?> {
        val userRegions = rawRegion.split(",", "，", " ")
            .map { it.trim() }
            .filter { it.matches(Regex("^[a-z]{2}-[a-z0-9-]+$")) }
            .distinct()

        val found = ArrayList<String>()
        var anyOk = false
        var firstErr: RpcResult.Err? = null

        fun queryRegion(reg: String): Pair<String?, RpcResult.Err?> {
            val res = rpcGet(
                "ecs.$reg.aliyuncs.com", ACTION_INSTANCES, ECS_VERSION,
                mapOf("RegionId" to reg, "PageSize" to "20", "PageNumber" to "1"), key,
            )
            return when (res) {
                is RpcResult.Ok -> res.body to null
                is RpcResult.Err -> null to res
            }
        }

        for (reg in userRegions) {
            val (body, err) = queryRegion(reg)
            if (body != null) {
                anyOk = true
                if (hasInstances(body)) found += body
            } else if (err != null && firstErr == null) {
                firstErr = err
            }
        }

        // 若已找到实例，直接返回；若是 AUTH 权限不足（如未授 AliyunECSReadOnlyAccess），没必要再扫其他区
        if (found.isNotEmpty() || firstErr?.kind == "AUTH") {
            return found to firstErr
        }

        // 自动扫描常用地域（并行提速，避免串行超时）
        val scanRegions = COMMON_ECS_REGIONS.filter { it !in userRegions }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        try {
            val futures = scanRegions.map { reg -> pool.submit<Pair<String?, RpcResult.Err?>> { queryRegion(reg) } }
            for (f in futures) {
                val (body, err) = runCatching { f.get() }.getOrElse { null to null }
                if (body != null) {
                    anyOk = true
                    if (hasInstances(body)) found += body
                } else if (err != null && firstErr == null) {
                    firstErr = err
                }
            }
        } finally {
            pool.shutdownNow()
        }

        // 若全部区域都成功且确实 0 台，塞一个空结果以展示 "0 台运行"（而非 "—"）
        if (found.isEmpty() && anyOk) {
            found += """{"TotalCount":0,"Instances":{"Instance":[]}}"""
        }
        return found to if (anyOk) null else firstErr
    }

    private fun hasInstances(ecsJson: String): Boolean = runCatching {
        val root = JSONObject(ecsJson)
        root.optInt("TotalCount", 0) > 0 ||
            (root.optJSONObject("Instances")?.optJSONArray("Instance")?.length() ?: 0) > 0
    }.getOrDefault(false)

    /** 单次 RPC 调用结果：Ok 成功体 / Err 分类失败（AUTH/RATE/API/NETWORK）。 */
    sealed class RpcResult {
        data class Ok(val body: String) : RpcResult()
        data class Err(val kind: String, val message: String) : RpcResult()
    }

    companion object {
        const val BSS_VERSION = "2017-12-14"
        const val ECS_VERSION = "2014-05-26"
        const val ACTION_COUPONS = "QueryCashCoupons"
        const val ACTION_PREPAID = "QueryPrepaidCards"
        const val ACTION_REDEEM = "QueryRedeem"
        const val ACTION_BALANCE = "QueryAccountBalance"
        const val ACTION_ACCOUNT_BILL = "QueryAccountBill"
        const val ACTION_BILL_OVERVIEW = "QueryBillOverview"
        const val ACTION_INSTANCES = "DescribeInstances"
        const val METRIC_DAILY_SPEND = "daily_spend_second"
        const val METRIC_MONTH_SPEND = "month_spend_second"
        const val DEFAULT_REGION = "cn-hangzhou"
        private val COMMON_ECS_REGIONS = listOf(
            "cn-hangzhou", "cn-shanghai", "cn-beijing", "cn-shenzhen",
            "cn-guangzhou", "cn-qingdao", "cn-chengdu", "cn-zhangjiakou",
            "cn-wulanchabu", "cn-hongkong", "ap-southeast-1", "ap-northeast-1",
        )

        /** 添加页 Host 预填：BSS 端点与 Region 无关（ECS 子请求内部按 Region 派生）。 */
        @Suppress("UNUSED_PARAMETER")
        fun endpointFor(region: String): String = "business.aliyuncs.com"
        /** ECS 按量实例 ExpiredTime 常为 2099-12-31 或 2999-01-01（永久），2090 年及以后视为无到期不参与倒计时。 */
        const val PERPETUAL_EXPIRY_YEAR = 2090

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
                    !body.contains("CashCoupon") && !body.contains("PrepaidCard") &&
                    !body.contains("Redeem") && !body.contains("Instances") &&
                    !body.contains("AvailableAmount") && !body.contains("\"Items\"")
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

        // ── 账单日期与费用解析（纯函数，可单测） ────────────────────────

        data class BillingDates(
            val todayDate: String,
            val yesterdayDate: String,
            val currentMonth: String,
            val yesterdayMonth: String,
        )

        /** 阿里云账期按 GMT+8（北京时间）划分：返回今日/昨日 yyyy-MM-dd 及对应 yyyy-MM。 */
        fun billingDates(nowMs: Long): BillingDates {
            val tz = TimeZone.getTimeZone("GMT+8")
            val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }
            val monthFmt = SimpleDateFormat("yyyy-MM", Locale.US).apply { timeZone = tz }
            val today = Date(nowMs)
            val yesterday = Date(nowMs - 86_400_000L)
            return BillingDates(
                todayDate = dayFmt.format(today),
                yesterdayDate = dayFmt.format(yesterday),
                currentMonth = monthFmt.format(today),
                yesterdayMonth = monthFmt.format(yesterday),
            )
        }

        /** 生成 startMonth..endMonth（含两端，格式 yyyy-MM）的账期列表；非法或跨度过大自动截断到最近 maxMonths 个月。 */
        fun billingMonthsBetween(startMonth: String, endMonth: String, maxMonths: Int = 12): List<String> {
            val rx = Regex("^(\\d{4})-(\\d{2})$")
            val em = rx.matchEntire(endMonth.trim()) ?: return listOf(endMonth)
            val endY = em.groupValues[1].toInt()
            val endM = em.groupValues[2].toInt().coerceIn(1, 12)
            val sm = rx.matchEntire(startMonth.trim()) ?: return listOf(endMonth)
            val startY = sm.groupValues[1].toInt()
            val startM = sm.groupValues[2].toInt().coerceIn(1, 12)

            val startIdx = startY * 12 + (startM - 1)
            val endIdx = endY * 12 + (endM - 1)
            if (startIdx >= endIdx) return listOf(String.format(Locale.US, "%04d-%02d", endY, endM))
            val clampedStart = (endIdx - maxMonths + 1).coerceAtLeast(startIdx)
            val out = ArrayList<String>(endIdx - clampedStart + 1)
            for (idx in clampedStart..endIdx) {
                val y = idx / 12
                val m = (idx % 12) + 1
                out += String.format(Locale.US, "%04d-%02d", y, m)
            }
            return out
        }

        /**
         * 解析 QueryAccountBill / QueryBillOverview 响应中的实际消费总额（含优惠券/赠金抵扣）：
         * 阿里云账单中 PretaxAmount = 原价 - 折扣 - 优惠券抵扣，故实际消耗（含赠金抵扣）= PretaxAmount + DeductedByCoupons。
         * 返回 null 表示非有效账单 JSON；空数组返回 0.0。
         */
        fun parseBillTotal(json: String?): Double? {
            if (json.isNullOrBlank()) return null
            return runCatching {
                val root = JSONObject(json)
                val data = root.optJSONObject("Data") ?: root
                val itemsObj = data.optJSONObject("Items")
                val arr = itemsObj?.optJSONArray("Item")
                    ?: data.optJSONArray("Items")
                    ?: return@runCatching null
                var sum = 0.0
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val pretax = o.optDouble("PretaxAmount", 0.0).let { if (it.isNaN()) 0.0 else it }
                    val couponDeduct = o.optDouble("DeductedByCoupons", 0.0).let { if (it.isNaN()) 0.0 else it }
                    val itemSpend = (pretax + couponDeduct).coerceAtLeast(0.0)
                    sum += itemSpend
                }
                sum
            }.getOrNull()
        }

        // ── 指标解析（纯函数，可单测） ────────────────────────────────

        /**
         * 阿里云 BSS（代金券 / 储值卡 / 兑换券 / 现金余额 / 每日与月度账单）+ 多地域 ECS 响应 → 指标列表。
         * 主指标 expiry_main：各张券/卡 ExpiryTime / ECS ExpiredTime（排除 2090+ 永久与 PostPaid）/ 手动锚定 expiryAt 取最早。
         * 赠金余额：优先展示 API 查到的真实卡券余额；若为空且用户手动锚定了赠金金额，则自动扣减起算以来的真实账单消费。
         */
        fun parseMetrics(
            couponJson: String?,
            balanceJson: String?,
            ecsJson: String?,
            manualExpiryAt: Long,
            nowMs: Long,
            prepaidJson: String? = null,
            redeemJson: String? = null,
            extraEcsJsons: List<String> = emptyList(),
            diagnostics: List<Pair<String, String>> = emptyList(),
            dailyBillJson: String? = null,
            dailyBillLabel: String = "昨日计费",
            monthBillJsons: List<String> = emptyList(),
            manualCreditBalance: Double = Double.NaN,
            creditBaselineSpent: Double = 0.0,
        ): List<MonitorMetric> {
            val metrics = ArrayList<MonitorMetric>()

            var couponSum = 0.0
            var earliest = Long.MAX_VALUE

            fun collectVoucherArray(json: String?, arrayKeys: List<String>, containerKeys: List<String>) {
                if (json == null) return
                runCatching {
                    val root = JSONObject(json)
                    val arr = run {
                        var found: org.json.JSONArray? = null
                        for (ck in containerKeys) {
                            val sub = root.optJSONObject(ck) ?: continue
                            for (ak in arrayKeys) {
                                found = sub.optJSONArray(ak)
                                if (found != null) break
                            }
                            if (found != null) break
                        }
                        if (found == null) {
                            for (ck in containerKeys) {
                                found = root.optJSONArray(ck)
                                if (found != null) break
                            }
                        }
                        found
                    } ?: return@runCatching
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val status = o.optString("Status")
                        if (status.isNotBlank() &&
                            !status.equals("Available", ignoreCase = true) &&
                            !status.equals("Effective", ignoreCase = true)
                        ) {
                            continue
                        }
                        val amount = o.optString("Balance")
                            .ifBlank { o.optString("ApplicableAmount") }
                            .ifBlank { o.optString("NominalValue") }
                            .replace(",", "")
                            .toDoubleOrNull() ?: 0.0
                        couponSum += amount
                        parseAliyunTime(o.optString("ExpiryTime"))?.let { t ->
                            if (t > nowMs) earliest = min(earliest, t)
                        }
                    }
                }
            }

            collectVoucherArray(couponJson, listOf("CashCoupon"), listOf("Data", "CashCoupons"))
            collectVoucherArray(prepaidJson, listOf("PrepaidCard"), listOf("Data", "PrepaidCards"))
            collectVoucherArray(redeemJson, listOf("Redeem"), listOf("Data", "Redeems"))

            var cash = Double.NaN
            if (balanceJson != null) runCatching {
                val root = JSONObject(balanceJson)
                val rawAmt = root.optJSONObject("Data")?.optString("AvailableAmount")
                    ?.takeIf { it.isNotBlank() }
                    ?: root.optString("AvailableAmount")
                cash = rawAmt.replace(",", "").toDoubleOrNull() ?: Double.NaN
            }

            val dailySpend = parseBillTotal(dailyBillJson)
            val monthTotals = monthBillJsons.mapNotNull { parseBillTotal(it) }
            val currentMonthSpend = monthTotals.lastOrNull()
            val spentSinceAnchor = if (monthTotals.isNotEmpty()) {
                (monthTotals.sum() - creditBaselineSpent.coerceAtLeast(0.0)).coerceAtLeast(0.0)
            } else {
                0.0
            }

            var running = -1
            var total = -1
            val ecsDetails = ArrayList<MonitorMetric>()
            val allEcs = listOfNotNull(ecsJson) + extraEcsJsons
            for (body in allEcs) {
                runCatching {
                    val root = JSONObject(body)
                    val pageTotal = root.optInt("TotalCount", -1)
                    val arr = root.optJSONObject("Instances")?.optJSONArray("Instance") ?: return@runCatching
                    if (running < 0) running = 0
                    if (total < 0) total = 0
                    total += if (pageTotal >= 0) pageTotal else arr.length()
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val st = o.optString("Status")
                        val isRun = st.equals("Running", ignoreCase = true)
                        if (isRun) running++
                        val chargeType = o.optString("InstanceChargeType")
                        if (!chargeType.equals("PostPaid", ignoreCase = true)) {
                            parseAliyunTime(o.optString("ExpiredTime"))?.let { t ->
                                if (t > nowMs && t < earliestOf(PERPETUAL_EXPIRY_YEAR)) earliest = min(earliest, t)
                            }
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
            } else if (!manualCreditBalance.isNaN() && manualCreditBalance >= 0.0) {
                val remaining = (manualCreditBalance - spentSinceAnchor).coerceAtLeast(0.0)
                val label = if (spentSinceAnchor > 0.0) "赠金余额（自动扣减）" else "赠金余额（锚定）"
                metrics += MonitorMetric(
                    id = "coupon_second", label = label, type = MetricType.AMOUNT,
                    currentValue = remaining, totalValue = manualCreditBalance, unit = "CNY",
                    resetAt = 0, remainingPercent = null,
                )
            }
            if (dailySpend != null) {
                metrics += MonitorMetric(
                    id = METRIC_DAILY_SPEND, label = dailyBillLabel, type = MetricType.AMOUNT,
                    currentValue = dailySpend, totalValue = dailySpend, unit = "CNY",
                    resetAt = 0, remainingPercent = null,
                )
            }
            if (currentMonthSpend != null) {
                metrics += MonitorMetric(
                    id = METRIC_MONTH_SPEND, label = "本月累计", type = MetricType.AMOUNT,
                    currentValue = currentMonthSpend, totalValue = currentMonthSpend, unit = "CNY",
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
            diagnostics.forEachIndexed { idx, (label, msg) ->
                metrics += MonitorMetric(
                    id = "diag_${idx}_info",
                    label = label,
                    type = MetricType.STATUS,
                    currentValue = 0.0,
                    totalValue = 0.0,
                    unit = msg.take(64),
                    resetAt = 0,
                    remainingPercent = null,
                )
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

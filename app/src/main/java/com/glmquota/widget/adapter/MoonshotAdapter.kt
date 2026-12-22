package com.glmquota.widget.adapter

import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * Moonshot (Kimi) Adapter（v1.23，ROADMAP §4.4 ③）。
 *
 * 接口：GET https://api.moonshot.cn/v1/users/me/balance（Bearer），业务包壳 {"code":0,"data":{...}}：
 *  - data.available_balance 可用余额（元，字符串数字）→ 主指标 balance_main；
 *  - data.voucher_balance   代金券余额（可缺省）→ 次指标 voucher_second；
 *  - data.total_balance     总余额（可用+代金券），available 缺省时回退。
 * 口径：余额型（AMOUNT，CNY，remainingPercent 恒 null），低量预警线解释为「元」。
 * 错误：root.error 对象（OpenAI 风格，HTTP 401 时 "Invalid API key"）→ AUTH；
 *      code!=0 且消息涉及令牌/无效 → AUTH，否则 API。
 * 注意：ROADMAP §4.4 备注「需确认公开可用」——真 Key 上线后校准字段（挂账不变）。
 */
class MoonshotAdapter : MonitorAdapter {

    override val sourceId: String = SourceRegistry.MOONSHOT.id

    override fun displayName(): String = SourceRegistry.MOONSHOT.displayName

    override fun summary(): String = SourceRegistry.MOONSHOT.metricSummary

    override fun defaultHost(): String = SourceRegistry.MOONSHOT.defaultHost

    override fun supportsCustomHost(): Boolean = SourceRegistry.MOONSHOT.supportsCustomHost

    override fun fetch(apiKey: String, host: String): AdapterResult {
        val key = apiKey.trim()
        if (key.isEmpty()) return AdapterResult.Failure("NO_KEY", "尚未配置 API Key")
        val url = "https://api.moonshot.cn/v1/users/me/balance"
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "GLMQuotaWidget/1.0 (Android)")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            when {
                code == 401 || code == 403 ->
                    AdapterResult.Failure("AUTH", "Key 失效：API Key 无效或已过期（HTTP $code）")
                code == 429 ->
                    AdapterResult.Failure("RATE", "请求过于频繁，请稍后再试（HTTP 429）")
                code !in 200..299 ->
                    AdapterResult.Failure("HTTP", "服务返回 HTTP $code")
                else -> parseBalance(body)
            }
        } catch (e: UnknownHostException) {
            AdapterResult.Failure("NETWORK", "网络不可用（无法连接服务器）")
        } catch (e: SocketTimeoutException) {
            AdapterResult.Failure("NETWORK", "网络超时，请稍后重试")
        } catch (e: Exception) {
            AdapterResult.Failure("NETWORK", "网络不可用：${e.message ?: e.javaClass.simpleName}")
        } finally {
            conn?.disconnect()
        }
    }

    /** 纯解析（internal：单测直测）；网络无关。兼容字符串与数字两种余额编码。 */
    internal fun parseBalance(body: String): AdapterResult {
        val root: JSONObject = try {
            JSONObject(body)
        } catch (e: Exception) {
            return AdapterResult.Failure("PARSE", "响应不是有效 JSON")
        }
        // OpenAI 风格错误对象：{"error":{"message":"Invalid API key",...}} → AUTH
        if (root.has("error") && !root.isNull("error")) {
            val msg = root.optJSONObject("error")?.optString("message", "").orEmpty()
            return AdapterResult.Failure("AUTH", "Key 失效：${msg.ifBlank { "API Key 无效或已过期" }}")
        }
        // 业务包壳：Moonshot 成功码是 0（不是 200）
        val bizCode = if (root.has("code") && !root.isNull("code")) root.optInt("code", 0) else 0
        val bizMsg = root.optString("message", "")
        if (bizCode == 401 || bizCode == 403) {
            return AdapterResult.Failure("AUTH", "Key 失效：${bizMsg.ifBlank { "API Key 无效或已过期" }}")
        }
        if (bizCode != 0 && bizCode !in 200..299) {
            val authy = bizMsg.contains("令牌", ignoreCase = true) ||
                bizMsg.contains("无效", ignoreCase = true) ||
                bizMsg.contains("unauthorized", ignoreCase = true) ||
                bizMsg.contains("invalid", ignoreCase = true)
            return if (authy) {
                AdapterResult.Failure("AUTH", "Key 失效：${bizMsg.ifBlank { "API Key 无效或已过期" }}")
            } else {
                AdapterResult.Failure("API", "接口错误：${bizMsg.ifBlank { "业务码 $bizCode" }}")
            }
        }

        val data = root.optJSONObject("data")
            ?: return AdapterResult.Failure("PARSE", "响应中缺少 data")
        val available = num(data, "available_balance")
        val total = num(data, "total_balance")
        if (available.isNaN() && total.isNaN()) {
            return AdapterResult.Failure("PARSE", "响应中缺少余额字段")
        }

        val metrics = ArrayList<MonitorMetric>(2)
        metrics.add(
            MonitorMetric(
                id = "balance_main", label = "可用余额", type = MetricType.AMOUNT,
                currentValue = if (available.isNaN()) total else available, totalValue = 0.0,
                unit = "CNY", resetAt = 0L, remainingPercent = null,
            )
        )
        val voucher = num(data, "voucher_balance")
        if (!voucher.isNaN()) {
            metrics.add(
                MonitorMetric(
                    id = "voucher_second", label = "代金券余额", type = MetricType.AMOUNT,
                    currentValue = voucher, totalValue = 0.0,
                    unit = "CNY", resetAt = 0L, remainingPercent = null,
                )
            )
        }
        return AdapterResult.Success("Moonshot", metrics)
    }

    /** 容错取数：平台把余额编码成字符串（"103.57"）或数字都接受。 */
    private fun num(o: JSONObject, key: String): Double {
        if (!o.has(key) || o.isNull(key)) return Double.NaN
        o.optString(key, "").toDoubleOrNull()?.let { return it }
        return o.optDouble(key, Double.NaN)
    }
}

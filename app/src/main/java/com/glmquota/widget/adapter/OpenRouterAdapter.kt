package com.glmquota.widget.adapter

import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * OpenRouter Adapter（v1.22，ROADMAP §4.4）。
 *
 * 接口：GET https://openrouter.ai/api/v1/auth/key（Bearer），返回额度单位为美元：
 *  - data.limit       可空：null / 缺省 = 无上限；
 *  - data.usage       已用金额；
 *  - data.limit_remaining  明确给出时优先采用（= limit - usage）。
 * 口径（§4.4）：limit 有值 → 剩余额度主指标（AMOUNT，USD，附真实百分比）；
 * limit 为空 → 只报「已用额度」，不硬造百分比。
 */
class OpenRouterAdapter : MonitorAdapter {

    override val sourceId: String = SourceRegistry.OPENROUTER.id

    override fun displayName(): String = SourceRegistry.OPENROUTER.displayName

    override fun summary(): String = SourceRegistry.OPENROUTER.metricSummary

    override fun defaultHost(): String = SourceRegistry.OPENROUTER.defaultHost

    override fun supportsCustomHost(): Boolean = SourceRegistry.OPENROUTER.supportsCustomHost

    override fun fetch(apiKey: String, host: String): AdapterResult {
        val key = apiKey.trim()
        if (key.isEmpty()) return AdapterResult.Failure("NO_KEY", "尚未配置 API Key")
        val url = "https://openrouter.ai/api/v1/auth/key"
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
                else -> parseAuthKey(body)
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

    /** 纯解析（internal：单测直测）；网络无关。 */
    internal fun parseAuthKey(body: String): AdapterResult {
        val root: JSONObject = try {
            JSONObject(body)
        } catch (e: Exception) {
            return AdapterResult.Failure("PARSE", "响应不是有效 JSON")
        }
        root.optJSONObject("error")?.let { err ->
            val msg = err.optString("message", "").ifBlank { "无效的 API Key" }
            return AdapterResult.Failure("AUTH", "Key 失效：$msg")
        }
        val data = root.optJSONObject("data")
            ?: return AdapterResult.Failure("PARSE", "响应中缺少 data")
        val label = data.optString("label", "").ifBlank { "OpenRouter" }
        val usage = data.optDouble("usage", 0.0).coerceAtLeast(0.0)

        // limit 可空（JSON null / 缺省 / 空串）：无上限额度不造百分比
        val limitRaw = data.optString("limit", "").trim().removePrefix("\"").removeSuffix("\"")
        val limit = if (limitRaw.isEmpty() || limitRaw == "null") null else limitRaw.toDoubleOrNull()

        val metrics = ArrayList<MonitorMetric>(1)
        if (limit != null && limit > 0.0) {
            val remaining = when {
                data.has("limit_remaining") && !data.isNull("limit_remaining") ->
                    data.optDouble("limit_remaining", (limit - usage)).coerceAtLeast(0.0)
                else -> (limit - usage).coerceAtLeast(0.0)
            }
            val pct = (remaining / limit * 100.0).coerceIn(0.0, 100.0)
            metrics.add(
                MonitorMetric(
                    id = "limit_main", label = "剩余额度", type = MetricType.AMOUNT,
                    currentValue = remaining, totalValue = limit, unit = "USD",
                    resetAt = 0L, remainingPercent = pct,
                )
            )
        } else {
            metrics.add(
                MonitorMetric(
                    id = "usage_main", label = "已用额度", type = MetricType.AMOUNT,
                    currentValue = usage, totalValue = 0.0, unit = "USD",
                    resetAt = 0L, remainingPercent = null,
                )
            )
        }
        return AdapterResult.Success(label, metrics)
    }
}

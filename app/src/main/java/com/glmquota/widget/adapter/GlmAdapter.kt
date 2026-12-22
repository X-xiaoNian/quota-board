package com.glmquota.widget.adapter

import com.glmquota.widget.QuotaError
import com.glmquota.widget.QuotaParser
import com.glmquota.widget.QuotaSnapshot
import com.glmquota.widget.QuotaWindow
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * 智谱 GLM Coding Plan Adapter（v15 §4.5：HTTP 与解析内置，不再经由旧 QuotaApi 分发）。
 *
 *  - GET https://{host}/api/monitor/usage/quota/limit：官方文档写 Bearer，社区实测也用
 *    裸 Key → 先 Bearer，AUTH 时裸 Key 重试一次；
 *  - QuotaParser 容错解析（camelCase/snake_case、秒/毫秒兼容）；
 *  - QuotaWindow → MonitorMetric 映射：
 *    unit 3 → 5 小时窗口（COUNT，主指标 id=5h_main）
 *    unit 6 → 每周窗口（COUNT，次指标 id=weekly_second）
 *    两者都取接口给出的真实「已用百分比」。
 */
class GlmAdapter : MonitorAdapter {

    override val sourceId: String = "glm"

    override fun displayName(): String = SourceRegistry.GLM.displayName

    override fun summary(): String = SourceRegistry.GLM.metricSummary

    override fun defaultHost(): String = "open.bigmodel.cn"

    override fun supportsCustomHost(): Boolean = true

    override fun fetch(apiKey: String, host: String): AdapterResult {
        val key = apiKey.trim()
        if (key.isEmpty()) return AdapterResult.Failure("NO_KEY", "尚未配置 API Key")
        val url = glmUrl(host)
        val first = request(url, "Bearer $key")
        val result = if (first is AdapterResult.Failure && first.kind == "AUTH") {
            request(url, key)
        } else {
            first
        }
        return result
    }

    /** 单次 HTTP 拉取 + 解析 + 指标映射（Bearer→裸 Key 重试在 fetch 里做）。 */
    private fun request(urlText: String, authorization: String): AdapterResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlText).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("Authorization", authorization)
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
                else -> try {
                    val snap = QuotaParser.parse(body)
                    val metrics = mapMetrics(snap)
                    if (metrics.isEmpty()) {
                        AdapterResult.Failure("PARSE", "响应中没有可用指标")
                    } else {
                        AdapterResult.Success(snap.level.ifBlank { "GLM" }, metrics)
                    }
                } catch (e: QuotaError) {
                    AdapterResult.Failure(e.kind, e.message ?: "响应解析失败")
                }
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

    private fun glmUrl(host: String): String {
        val base = host.trim().trimEnd('/').ifBlank { defaultHost() }
        return if (base.startsWith("http://") || base.startsWith("https://")) "$base$GLM_PATH"
        else "https://$base$GLM_PATH"
    }

    private fun mapMetrics(snap: QuotaSnapshot): List<MonitorMetric> {
        val out = ArrayList<MonitorMetric>(2)
        snap.hourly?.let { out.add(windowMetric("5h_main", it)) }
        snap.weekly?.let { out.add(windowMetric("weekly_second", it)) }
        // 兜底：非标准 unit（未来新窗口类型）也尽量展示
        if (out.isEmpty()) snap.primary?.let { out.add(windowMetric("5h_main", it)) }
        return out
    }

    private fun windowMetric(id: String, w: QuotaWindow): MonitorMetric = MonitorMetric(
        id = id,
        label = w.label,
        type = MetricType.COUNT,
        currentValue = w.remaining.toDouble(),
        totalValue = w.usage.toDouble(),
        unit = "",
        resetAt = w.resetAt,
        remainingPercent = w.remainingPercent.toDouble(),
    )

    private companion object {
        const val GLM_PATH = "/api/monitor/usage/quota/limit"
    }
}

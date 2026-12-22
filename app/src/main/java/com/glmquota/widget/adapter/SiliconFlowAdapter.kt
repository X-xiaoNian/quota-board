package com.glmquota.widget.adapter

import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * 硅基流动 Adapter（v1.22，ROADMAP §4.4）。
 *
 * 接口：GET https://api.siliconflow.cn/v1/user/info（Bearer），业务包壳 {"code":200,"data":{...}}：
 *  - data.balance       剩余额度（元）；
 *  - data.totalBalance  总额度（充值 + 赠送，元），缺省时回退 balance；
 *  - data.grantedBalance 赠送额度（含于总额，可缺省）。
 * 口径：与 DeepSeek 相同的余额型（AMOUNT，CNY，remainingPercent 恒 null），
 * 低量预警由实例 lowThreshold 解释为「元」。
 * 注意：totalBalance / balance 的语义以官方文档为准，真 Key 上线后需校准（ROADMAP 挂账）。
 */
class SiliconFlowAdapter : MonitorAdapter {

    override val sourceId: String = SourceRegistry.SILICONFLOW.id

    override fun displayName(): String = SourceRegistry.SILICONFLOW.displayName

    override fun summary(): String = SourceRegistry.SILICONFLOW.metricSummary

    override fun defaultHost(): String = SourceRegistry.SILICONFLOW.defaultHost

    override fun supportsCustomHost(): Boolean = SourceRegistry.SILICONFLOW.supportsCustomHost

    override fun fetch(apiKey: String, host: String): AdapterResult {
        val key = apiKey.trim()
        if (key.isEmpty()) return AdapterResult.Failure("NO_KEY", "尚未配置 API Key")
        val url = "https://api.siliconflow.cn/v1/user/info"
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
                else -> parseUserInfo(body)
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
    internal fun parseUserInfo(body: String): AdapterResult {
        val root: JSONObject = try {
            JSONObject(body)
        } catch (e: Exception) {
            return AdapterResult.Failure("PARSE", "响应不是有效 JSON")
        }
        // 业务包壳：HTTP 200 但 code/错误信息指向鉴权失败 → AUTH（与 GLM 解析器同思路）
        val bizCode = if (root.has("code") && !root.isNull("code")) root.optInt("code", 200) else 200
        val bizMsg = root.optString("message", "").ifBlank { root.optString("msg", "") }
        if (bizCode == 401 || bizCode == 403 ||
            bizMsg.contains("令牌", ignoreCase = true) ||
            bizMsg.contains("无效", ignoreCase = true) ||
            bizMsg.contains("unauthorized", ignoreCase = true)
        ) {
            return AdapterResult.Failure("AUTH", "Key 失效：${bizMsg.ifBlank { "API Key 无效或已过期" }}")
        }
        if (bizCode != 200 && bizCode !in 200..299) {
            return AdapterResult.Failure("API", "接口错误：${bizMsg.ifBlank { "HTTP 业务码 $bizCode" }}")
        }

        val data = root.optJSONObject("data")
            ?: return AdapterResult.Failure("PARSE", "响应中缺少 data")
        val balance = data.optDouble("balance", Double.NaN)
        val total = if (data.has("totalBalance") && !data.isNull("totalBalance")) {
            data.optDouble("totalBalance", balance)
        } else {
            balance
        }
        val granted = if (data.has("grantedBalance") && !data.isNull("grantedBalance")) {
            data.optDouble("grantedBalance", Double.NaN)
        } else {
            Double.NaN
        }
        if (balance.isNaN() && total.isNaN()) {
            return AdapterResult.Failure("PARSE", "响应中缺少余额字段")
        }

        val metrics = ArrayList<MonitorMetric>(2)
        metrics.add(
            MonitorMetric(
                id = "balance_main", label = "账户余额", type = MetricType.AMOUNT,
                currentValue = if (total.isNaN()) balance else total, totalValue = 0.0,
                unit = "CNY", resetAt = 0L, remainingPercent = null,
            )
        )
        if (!granted.isNaN()) {
            metrics.add(
                MonitorMetric(
                    id = "granted_second", label = "赠送余额（含于总额）", type = MetricType.AMOUNT,
                    currentValue = granted, totalValue = 0.0,
                    unit = "CNY", resetAt = 0L, remainingPercent = null,
                )
            )
        }
        val level = data.optString("name", "").ifBlank { "硅基流动" }
        return AdapterResult.Success(level, metrics)
    }
}

package com.glmquota.widget.adapter

import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * DeepSeek 开放平台 Adapter（v12）。
 *
 * v10 的「余额参考线 → 虚拟百分比」口径按任务书要求取消：余额就是真实金额，
 * 不再生成任何伪装的配额百分比（remainingPercent 恒为 null）。
 * 低量预警由实例的 lowThreshold 解释为「元」在渲染层判断。
 *
 * 指标：
 *  - balance_main   ：账户总余额（已充值 + 赠送），AMOUNT，元。
 *  - granted_second ：赠送余额 —— 它是总余额的组成部分，单独展示但不与总余额相加。
 */
class DeepSeekAdapter : MonitorAdapter {

    override val sourceId: String = "deepseek"

    override fun displayName(): String = "DeepSeek 开放平台"

    override fun summary(): String = "API 余额（真实金额） · 赠送余额"

    override fun defaultHost(): String = "api.deepseek.com"

    override fun supportsCustomHost(): Boolean = false

    override fun fetch(apiKey: String, host: String): AdapterResult {
        val key = apiKey.trim()
        if (key.isEmpty()) return AdapterResult.Failure("NO_KEY", "尚未配置 API Key")
        val url = "https://api.deepseek.com/user/balance"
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
                else -> parseBody(body)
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

    private fun parseBody(body: String): AdapterResult {
        val root: JSONObject = try {
            JSONObject(body)
        } catch (e: Exception) {
            return AdapterResult.Failure("PARSE", "响应不是有效 JSON")
        }
        root.optJSONObject("error")?.let { err ->
            val msg = err.optString("message", "").ifBlank { "无效的 API Key" }
            return AdapterResult.Failure("AUTH", "Key 失效：$msg")
        }
        val arr = root.optJSONArray("balance_infos")
            ?: return AdapterResult.Failure("PARSE", "响应中缺少 balance_infos")
        var info: JSONObject? = null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val cur = o.optString("currency", "")
            if (cur.equals("CNY", ignoreCase = true)) {
                info = o
                break
            }
            if (info == null) info = o
        }
        info ?: return AdapterResult.Failure("PARSE", "balance_infos 为空")

        val totalYuan = toYuan(info.optString("total_balance", "0"))
        val grantedYuan = toYuan(info.optString("granted_balance", "0"))
        val metrics = listOf(
            MonitorMetric(
                id = "balance_main",
                label = "账户余额",
                type = MetricType.AMOUNT,
                currentValue = totalYuan,
                totalValue = 0.0,
                unit = "¥",
                resetAt = 0L,
                remainingPercent = null,
            ),
            MonitorMetric(
                id = "granted_second",
                label = "赠送余额（含于总额）",
                type = MetricType.AMOUNT,
                currentValue = grantedYuan,
                totalValue = 0.0,
                unit = "¥",
                resetAt = 0L,
                remainingPercent = null,
            ),
        )
        val level = if (root.optBoolean("is_available", true)) "DeepSeek" else "DeepSeek·已停用"
        return AdapterResult.Success(level, metrics)
    }

    private fun toYuan(text: String): Double = text.trim().toDoubleOrNull() ?: 0.0
}

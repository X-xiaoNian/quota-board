package com.glmquota.widget.adapter

import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * DeepSeek 开放平台 Adapter（v16）。
 *
 * 口径：余额就是真实金额，不生成任何伪装的配额百分比（remainingPercent 恒为 null）；
 * 低量预警由实例的 lowThreshold 解释为「元」在渲染层判断。
 *
 * 指标（顺序 = 首页/详情展示顺序）：
 *  - balance_main   ：账户总余额（已充值 + 赠送），AMOUNT，主指标；
 *  - topped_third   ：充值余额 —— 接口明确给出的到账部分，单独展示；
 *  - granted_second ：赠送余额 —— 总余额的组成部分，单独展示但不与总余额相加。
 * 币种：优先 CNY，无 CNY 回退第一项；unit = 币种代码（¥ 符号仅在 CNY 时由 UI 映射）。
 */
class DeepSeekAdapter : MonitorAdapter {

    override val sourceId: String = "deepseek"

    override fun displayName(): String = SourceRegistry.DEEPSEEK.displayName

    override fun summary(): String = SourceRegistry.DEEPSEEK.metricSummary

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

    /** 纯解析（internal：单测直测）；网络无关。 */
    internal fun parseBalance(body: String): AdapterResult {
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

        val currency = info.optString("currency", "CNY").uppercase()
        val total = toYuan(info.optString("total_balance", "0"))
        val granted = toYuan(info.optString("granted_balance", "0"))
        val toppedRaw = info.optString("topped_up_balance", "").trim()
        val topped = toppedRaw.toDoubleOrNull()

        val metrics = ArrayList<MonitorMetric>(3)
        metrics.add(
            MonitorMetric(
                id = "balance_main", label = "账户余额", type = MetricType.AMOUNT,
                currentValue = total, totalValue = 0.0, unit = currency,
                resetAt = 0L, remainingPercent = null,
            )
        )
        if (topped != null) {
            metrics.add(
                MonitorMetric(
                    id = "topped_third", label = "充值余额", type = MetricType.AMOUNT,
                    currentValue = topped, totalValue = 0.0, unit = currency,
                    resetAt = 0L, remainingPercent = null,
                )
            )
        }
        metrics.add(
            MonitorMetric(
                id = "granted_second", label = "赠送余额（含于总额）", type = MetricType.AMOUNT,
                currentValue = granted, totalValue = 0.0, unit = currency,
                resetAt = 0L, remainingPercent = null,
            )
        )
        val level = if (root.optBoolean("is_available", true)) "DeepSeek" else "DeepSeek·已停用"
        return AdapterResult.Success(level, metrics)
    }

    private fun toYuan(text: String): Double = text.trim().toDoubleOrNull() ?: 0.0
}

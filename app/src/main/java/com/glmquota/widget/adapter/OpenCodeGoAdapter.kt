package com.glmquota.widget.adapter

import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.time.Instant
import java.time.OffsetDateTime

/**
 * OpenCode Go Adapter（v1.35）。
 *
 * 余量型（OpenCode Go 套餐，官方 /docs/console/go 的 usage 端点）：
 *   GET https://opencode.ai/zen/go/v1/usage（Bearer；可带 x-opencode-org-id）
 *   200: {"usage":{"rolling":{status,percent,resetsAt},"weekly":{...},"monthly":{...}}}
 *   percent = 已用百分比（0-100），status = ok | rate-limited，resetsAt = ISO 8601。
 *   401 无效 Key；403 EntitlementError = 未订阅 OpenCode Go。
 *
 * 余额型（OpenCode Console 预算，Console 内部 current-budgets）：
 *   GET https://opencode.ai/console/api/policies/current-budgets（Bearer + x-org-id）
 *   [{ruleID, limitDollars, spentDollars, resetsAt, ...}] → 汇总 剩余 = Σ(limit−spent)。
 *   orgId 来自 GET https://opencode.ai/console/api/v2/me 的 workspace.id。
 *
 * 口径：rolling 为主指标（余量百分比），weekly / monthly 顺列；预算余额为 AMOUNT（USD）。
 */
class OpenCodeGoAdapter : MonitorAdapter {

    override val sourceId: String = SourceRegistry.OPENCODE.id

    override fun displayName(): String = SourceRegistry.OPENCODE.displayName

    override fun summary(): String = SourceRegistry.OPENCODE.metricSummary

    override fun defaultHost(): String = SourceRegistry.OPENCODE.defaultHost

    override fun supportsCustomHost(): Boolean = SourceRegistry.OPENCODE.supportsCustomHost

    private data class Resp(val code: Int, val body: String)

    override fun fetch(apiKey: String, host: String): AdapterResult {
        val key = apiKey.trim()
        if (key.isEmpty()) return AdapterResult.Failure("NO_KEY", "尚未配置 API Key")
        return try {
            val me = get(ME_URL, key)
            if (me.code == 401) return AdapterResult.Failure("AUTH", "Key 失效：API Key 无效或已过期（HTTP 401）")
            if (me.code !in 200..299) return AdapterResult.Failure("HTTP", "服务返回 HTTP ${me.code}")
            val orgId = try {
                JSONObject(me.body).optJSONObject("workspace")?.optString("id").orEmpty()
            } catch (e: Exception) {
                ""
            }

            val goHeaders = if (orgId.isNotBlank()) mapOf("x-opencode-org-id" to orgId) else emptyMap()
            var usage = get(GO_USAGE_URL, key, goHeaders)
            if (usage.code == 404) usage = get(GO_USAGE_FALLBACK_URL, key, goHeaders)
            if (usage.code == 401) return AdapterResult.Failure("AUTH", "Key 失效：API Key 无效或已过期（HTTP 401）")
            if (usage.code == 403) return AdapterResult.Failure("AUTH", "未开通 OpenCode Go 套餐（HTTP 403）")
            if (usage.code !in 200..299) return AdapterResult.Failure("HTTP", "服务返回 HTTP ${usage.code}")

            val metrics = ArrayList<MonitorMetric>()
            metrics.addAll(parseGoUsage(usage.body))

            if (orgId.isNotBlank()) {
                val budgets = get(BUDGETS_URL, key, mapOf("x-org-id" to orgId))
                if (budgets.code in 200..299) metrics.addAll(parseBudgets(budgets.body))
            }
            if (metrics.isEmpty()) return AdapterResult.Failure("PARSE", "响应中缺少用量字段")
            AdapterResult.Success("OpenCode Go", metrics)
        } catch (e: UnknownHostException) {
            AdapterResult.Failure("NETWORK", "网络不可用（无法连接服务器）")
        } catch (e: SocketTimeoutException) {
            AdapterResult.Failure("NETWORK", "网络超时，请稍后重试")
        } catch (e: Exception) {
            AdapterResult.Failure("NETWORK", "网络不可用：${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun get(url: String, key: String, headers: Map<String, String> = emptyMap()): Resp {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "GLMQuotaWidget/1.0 (Android)")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return Resp(code, body)
        } finally {
            conn?.disconnect()
        }
    }

    /** Go 套餐三窗口（纯解析，单测直测）。 */
    internal fun parseGoUsage(body: String): List<MonitorMetric> {
        val root = try {
            JSONObject(body)
        } catch (e: Exception) {
            return emptyList()
        }
        val usage = root.optJSONObject("usage") ?: return emptyList()
        val out = ArrayList<MonitorMetric>(3)
        addMeter(out, usage, "rolling", "rolling_main", "5 小时窗口")
        addMeter(out, usage, "weekly", "weekly_second", "每周窗口")
        addMeter(out, usage, "monthly", "monthly_third", "月度窗口")
        return out
    }

    private fun addMeter(out: MutableList<MonitorMetric>, usage: JSONObject, key: String, id: String, label: String) {
        val m = usage.optJSONObject(key) ?: return
        if (m.isNull("percent")) return
        val used = m.optDouble("percent", Double.NaN)
        if (used.isNaN()) return
        val remaining = (100.0 - used).coerceIn(0.0, 100.0)
        out.add(
            MonitorMetric(
                id = id, label = label, type = MetricType.PERCENTAGE,
                currentValue = remaining, totalValue = 100.0, unit = "",
                resetAt = parseTime(m.optString("resetsAt", "")), remainingPercent = remaining,
            )
        )
    }

    /** Console 预算数组 → 一条「预算余额（USD）」AMOUNT 指标（纯解析，单测直测）。 */
    internal fun parseBudgets(body: String): List<MonitorMetric> {
        val arr: JSONArray = try {
            JSONArray(body)
        } catch (e: Exception) {
            return emptyList()
        }
        var limit = 0.0
        var spent = 0.0
        var reset = 0L
        for (i in 0 until arr.length()) {
            val b = arr.optJSONObject(i) ?: continue
            limit += b.optDouble("limitDollars", 0.0)
            spent += b.optDouble("spentDollars", 0.0)
            val r = parseTime(b.optString("resetsAt", ""))
            if (r > 0 && (reset == 0L || r < reset)) reset = r
        }
        if (limit <= 0.0) return emptyList()
        return listOf(
            MonitorMetric(
                id = "budget_balance", label = "预算余额（USD）", type = MetricType.AMOUNT,
                currentValue = (limit - spent).coerceAtLeast(0.0), totalValue = limit, unit = "USD",
                resetAt = reset, remainingPercent = null,
            )
        )
    }

    private fun parseTime(raw: String): Long {
        if (raw.isBlank()) return 0L
        return try {
            Instant.parse(raw).toEpochMilli()
        } catch (e: Exception) {
            try {
                OffsetDateTime.parse(raw).toInstant().toEpochMilli()
            } catch (e2: Exception) {
                0L
            }
        }
    }

    private companion object {
        const val ME_URL = "https://opencode.ai/console/api/v2/me"
        const val GO_USAGE_URL = "https://opencode.ai/zen/go/v1/usage"
        const val GO_USAGE_FALLBACK_URL = "https://opencode.ai/inference/go/v1/usage"
        const val BUDGETS_URL = "https://opencode.ai/console/api/policies/current-budgets"
    }
}

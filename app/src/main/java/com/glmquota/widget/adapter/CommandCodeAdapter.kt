package com.glmquota.widget.adapter

import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

/**
 * Command Code Adapter（v1.35）。
 *
 * 三个用量端点（与 Command Code CLI 的 /usage 同款，Bearer）：
 *   GET https://api.commandcode.ai/v1/whoami?limits=1            → org.id（orgId）
 *   GET https://api.commandcode.ai/v1/billing/credits?orgId=…    → credits.{monthlyCredits,purchasedCredits,freeCredits,planId}
 *                                                                   + windowLimits.{fiveHour,weekly}.{used,cap,resetAt}
 *   GET https://api.commandcode.ai/v1/billing/subscriptions?orgId=… → data.{planId,status,currentPeriodStart,currentPeriodEnd}
 *
 * 口径：窗口余量 = (cap − used) / cap（PERCENTAGE，fivehour_main 主指标，weekly_second 次）；
 *      积分余额 = monthlyCredits + purchasedCredits + freeCredits（AMOUNT，USD，credits_balance）。
 *      windowLimits 只对订阅套餐返回；windowLimits.limited = 是否已触顶。
 */
class CommandCodeAdapter : MonitorAdapter {

    override val sourceId: String = SourceRegistry.COMMANDCODE.id

    override fun displayName(): String = SourceRegistry.COMMANDCODE.displayName

    override fun summary(): String = SourceRegistry.COMMANDCODE.metricSummary

    override fun defaultHost(): String = SourceRegistry.COMMANDCODE.defaultHost

    override fun supportsCustomHost(): Boolean = SourceRegistry.COMMANDCODE.supportsCustomHost

    private data class Resp(val code: Int, val body: String)

    override fun fetch(apiKey: String, host: String): AdapterResult {
        val key = apiKey.trim()
        if (key.isEmpty()) return AdapterResult.Failure("NO_KEY", "尚未配置 API Key")
        return try {
            val who = get("$BASE/v1/whoami?limits=1", key)
            if (who.code == 401 || who.code == 403) {
                return AdapterResult.Failure("AUTH", "Key 失效：API Key 无效或已过期（HTTP ${who.code}）")
            }
            if (who.code !in 200..299) return AdapterResult.Failure("HTTP", "服务返回 HTTP ${who.code}")
            val orgId = try {
                JSONObject(who.body).optJSONObject("org")?.optString("id")?.takeIf { it.isNotBlank() }
            } catch (e: Exception) {
                null
            }
            val q = if (orgId != null) "?orgId=" + URLEncoder.encode(orgId, "UTF-8") else ""

            val credits = get("$BASE/v1/billing/credits$q", key)
            if (credits.code == 401 || credits.code == 403) {
                return AdapterResult.Failure("AUTH", "Key 失效：API Key 无效或已过期（HTTP ${credits.code}）")
            }
            if (credits.code !in 200..299) return AdapterResult.Failure("HTTP", "服务返回 HTTP ${credits.code}")

            val sub = get("$BASE/v1/billing/subscriptions$q", key)
            val periodEnd = if (sub.code in 200..299) parsePeriodEnd(sub.body) else 0L

            val metrics = parseCredits(credits.body, periodEnd)
            if (metrics.isEmpty()) return AdapterResult.Failure("PARSE", "响应中缺少积分字段")
            AdapterResult.Success("Command Code", metrics)
        } catch (e: UnknownHostException) {
            AdapterResult.Failure("NETWORK", "网络不可用（无法连接服务器）")
        } catch (e: SocketTimeoutException) {
            AdapterResult.Failure("NETWORK", "网络超时，请稍后重试")
        } catch (e: Exception) {
            AdapterResult.Failure("NETWORK", "网络不可用：${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun get(url: String, key: String): Resp {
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
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return Resp(code, body)
        } finally {
            conn?.disconnect()
        }
    }

    /** /v1/billing/credits 响应 → 指标列表（纯解析，单测直测）。 */
    internal fun parseCredits(body: String, periodEnd: Long = 0L): List<MonitorMetric> {
        val root = try {
            JSONObject(body)
        } catch (e: Exception) {
            return emptyList()
        }
        val out = ArrayList<MonitorMetric>(4)

        val wl = root.optJSONObject("windowLimits")
        if (wl != null) {
            addWindow(out, wl, "fiveHour", "fivehour_main", "5 小时窗口")
            addWindow(out, wl, "weekly", "weekly_second", "每周窗口")
        }

        val c = root.optJSONObject("credits")
        if (c != null) {
            val monthly = c.optDouble("monthlyCredits", 0.0)
            val purchased = c.optDouble("purchasedCredits", 0.0)
            val free = c.optDouble("freeCredits", 0.0)
            val total = monthly + purchased + free
            out.add(
                MonitorMetric(
                    id = "credits_balance", label = "积分余额", type = MetricType.AMOUNT,
                    currentValue = total, totalValue = 0.0, unit = "USD",
                    resetAt = periodEnd, remainingPercent = null,
                )
            )
        }
        return out
    }

    private fun addWindow(out: MutableList<MonitorMetric>, wl: JSONObject, key: String, id: String, label: String) {
        val x = wl.optJSONObject(key) ?: return
        val used = x.optDouble("used", Double.NaN)
        val cap = x.optDouble("cap", Double.NaN)
        if (used.isNaN() || cap.isNaN() || cap <= 0.0) return
        val remaining = (cap - used).coerceAtLeast(0.0)
        val pct = (remaining / cap * 100.0).coerceIn(0.0, 100.0)
        out.add(
            MonitorMetric(
                id = id, label = label, type = MetricType.PERCENTAGE,
                currentValue = remaining, totalValue = cap, unit = "",
                resetAt = x.optLong("resetAt", 0L), remainingPercent = pct,
            )
        )
    }

    private fun parsePeriodEnd(body: String): Long {
        return try {
            val d = JSONObject(body).optJSONObject("data") ?: return 0L
            val raw = d.optString("currentPeriodEnd", "")
            if (raw.isBlank()) return 0L
            raw.toLongOrNull() ?: try {
                java.time.Instant.parse(raw).toEpochMilli()
            } catch (e: Exception) {
                try {
                    java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli()
                } catch (e2: Exception) {
                    0L
                }
            }
        } catch (e: Exception) {
            0L
        }
    }

    private companion object {
        const val BASE = "https://api.commandcode.ai"
    }
}

package com.glmquota.widget

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class HistoryEntry(val time: Long, val source: String, val ok: Boolean, val message: String)
data class TrendPoint(val time: Long, val pct: Int)

/**
 * 全部持久化都只落在应用私有的 SharedPreferences（MODE_PRIVATE）里：
 *  - API Key 明文只在本机这个文件中，不写日志、不上传；
 *  - 最近一次成功快照（用于离线/断网时显示缓存）；
 *  - 最近一次的失败信息（用于卡片上的失败提示）；
 *  - 最近 20 条刷新记录（供详情页展示）。
 */
object QuotaStore {
    private const val FILE = "glm_quota_prefs"
    private const val KEY_API = "api_key"
    private const val KEY_SNAPSHOT = "snapshot_json"
    private const val KEY_LAST_ATTEMPT = "last_attempt_at"
    private const val KEY_LAST_ERROR = "last_error"
    private const val KEY_LAST_ERROR_AT = "last_error_at"
    private const val KEY_LAST_MANUAL = "last_manual_refresh_at"
    private const val KEY_HISTORY = "history"
    private const val KEY_HOST = "api_host"
    private const val MAX_HISTORY = 20
    private const val KEY_TREND = "trend_points"
    private const val MAX_TREND = 240
    private const val KEY_LOW_THRESHOLD = "low_threshold"
    private const val KEY_METRIC_MODE = "metric_mode"
    private const val KEY_REFRESH_PHASE = "refresh_phase"
    private const val KEY_REFRESH_PHASE_AT = "refresh_phase_at"
    private const val KEY_SOURCE = "quota_source"
    private const val KEY_BASELINE_CENTS = "balance_baseline_cents"

    const val DEFAULT_HOST = "open.bigmodel.cn"

    // ── v10 多来源存储：api_key/host/snapshot 按来源分键；首次访问自动迁移 v9 旧键 ──

    private fun sourceKey(base: String, id: String) = "${base}_$id"

    private fun migrateIfNeeded(context: Context) {
        val p = sp(context)
        if (p.getString(KEY_API, null).isNullOrBlank() &&
            p.getString(KEY_HOST, null).isNullOrBlank() &&
            p.getString(KEY_SNAPSHOT, null) == null
        ) return
        val e = p.edit()
        val oldKey = p.getString(KEY_API, null)
        if (!oldKey.isNullOrBlank() &&
            p.getString(sourceKey(KEY_API, QuotaSourceCatalog.GLM), null).isNullOrBlank()
        ) e.putString(sourceKey(KEY_API, QuotaSourceCatalog.GLM), oldKey)
        val oldHost = p.getString(KEY_HOST, null)
        if (!oldHost.isNullOrBlank() &&
            p.getString(sourceKey(KEY_HOST, QuotaSourceCatalog.GLM), null).isNullOrBlank()
        ) e.putString(sourceKey(KEY_HOST, QuotaSourceCatalog.GLM), oldHost)
        val oldSnap = p.getString(KEY_SNAPSHOT, null)
        if (oldSnap != null &&
            p.getString(sourceKey(KEY_SNAPSHOT, QuotaSourceCatalog.GLM), null) == null
        ) e.putString(sourceKey(KEY_SNAPSHOT, QuotaSourceCatalog.GLM), oldSnap)
        e.remove(KEY_API).remove(KEY_HOST).remove(KEY_SNAPSHOT).apply()
    }

    private fun sp(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun apiKey(context: Context): String = apiKeyFor(context, sourceId(context))

    fun apiKeyFor(context: Context, id: String): String {
        migrateIfNeeded(context)
        return sp(context).getString(sourceKey(KEY_API, id), "") ?: ""
    }

    fun saveApiKey(context: Context, key: String) = saveApiKeyFor(context, sourceId(context), key)

    fun saveApiKeyFor(context: Context, id: String, key: String) {
        sp(context).edit().putString(sourceKey(KEY_API, id), key.trim()).apply()
    }

    fun hasKey(context: Context): Boolean = apiKey(context).isNotBlank()

    fun host(context: Context): String = hostFor(context, sourceId(context))

    fun hostFor(context: Context, id: String): String {
        migrateIfNeeded(context)
        return sp(context).getString(sourceKey(KEY_HOST, id), null)?.takeIf { it.isNotBlank() }
            ?: QuotaSourceCatalog.defaultHost(id)
    }

    fun saveHost(context: Context, host: String) = saveHostFor(context, sourceId(context), host)

    fun saveHostFor(context: Context, id: String, host: String) {
        val h = host.trim().ifBlank { QuotaSourceCatalog.defaultHost(id) }
        sp(context).edit().putString(sourceKey(KEY_HOST, id), h).apply()
    }

    /** 低余量预警阈值（百分比，1..100），默认 20。 */
    fun lowThreshold(context: Context): Int =
        sp(context).getInt(KEY_LOW_THRESHOLD, 20).coerceIn(1, 100)

    fun saveLowThreshold(context: Context, value: Int) {
        sp(context).edit().putInt(KEY_LOW_THRESHOLD, value.coerceIn(1, 100)).apply()
    }

    /** DeepSeek 余额参考线（分，最小 ¥1，默认 ¥100）：余额窗口 usage / 百分比口径。 */
    fun balanceBaselineCents(context: Context): Long =
        sp(context).getLong(KEY_BASELINE_CENTS, 10_000L).coerceAtLeast(100L)

    fun saveBalanceBaselineYuan(context: Context, yuan: Double) {
        val cents = Math.round(yuan * 100.0).coerceAtLeast(100L)
        sp(context).edit().putLong(KEY_BASELINE_CENTS, cents).apply()
    }

    /** 当前用量来源 id（v9：为后续多来源预留，默认 glm）。 */
    fun sourceId(context: Context): String =
        sp(context).getString(KEY_SOURCE, QuotaSourceCatalog.GLM) ?: QuotaSourceCatalog.GLM

    fun saveSourceId(context: Context, id: String) {
        sp(context).edit().putString(KEY_SOURCE, id).apply()
    }

    /** 主指标模式：0=自动（原 primary），1=5 小时窗口，2=每周窗口。 */
    fun metricMode(context: Context): Int = sp(context).getInt(KEY_METRIC_MODE, 0).coerceIn(0, 2)

    fun setMetricMode(context: Context, mode: Int) {
        sp(context).edit().putInt(KEY_METRIC_MODE, mode.coerceIn(0, 2)).apply()
    }

    fun cycleMetricMode(context: Context): Int {
        val next = (metricMode(context) + 1) % 3
        setMetricMode(context, next)
        return next
    }

    fun metricModeLabel(context: Context): String = when (metricMode(context)) {
        1 -> "5h"
        2 -> "周"
        else -> "自动"
    }

    /** 刷新状态：0=空闲，1=刷新中，2=成功提示，3=失败提示。 */
    fun refreshPhase(context: Context): Int = sp(context).getInt(KEY_REFRESH_PHASE, 0)

    fun refreshPhaseAt(context: Context): Long = sp(context).getLong(KEY_REFRESH_PHASE_AT, 0L)

    fun setRefreshPhase(context: Context, phase: Int) {
        sp(context).edit()
            .putInt(KEY_REFRESH_PHASE, phase)
            .putLong(KEY_REFRESH_PHASE_AT, System.currentTimeMillis())
            .apply()
    }

    fun snapshot(context: Context): QuotaSnapshot? = snapshotFor(context, sourceId(context))

    fun snapshotFor(context: Context, id: String): QuotaSnapshot? {
        migrateIfNeeded(context)
        val s = sp(context).getString(sourceKey(KEY_SNAPSHOT, id), null) ?: return null
        return try {
            QuotaSnapshot.fromJson(JSONObject(s))
        } catch (e: Exception) {
            null
        }
    }

    fun saveSnapshot(context: Context, snapshot: QuotaSnapshot) =
        saveSnapshotFor(context, sourceId(context), snapshot)

    fun saveSnapshotFor(context: Context, id: String, snapshot: QuotaSnapshot) {
        sp(context).edit().putString(sourceKey(KEY_SNAPSHOT, id), snapshot.toJson().toString()).apply()
    }

    /** 成功快照的迷你趋势（仅存主指标剩余百分比，最多保留 24 小时内 240 点）。 */
    fun trendPoints(context: Context): List<TrendPoint> {
        val raw = sp(context).getString(KEY_TREND, "[]") ?: "[]"
        val arr = try { JSONArray(raw) } catch (e: Exception) { JSONArray() }
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        val out = ArrayList<TrendPoint>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val t = o.optLong("t", 0L)
            if (t >= cutoff) out.add(TrendPoint(t, o.optInt("p", 0).coerceIn(0, 100)))
        }
        return out
    }

    fun addTrendPoint(context: Context, pct: Int, time: Long = System.currentTimeMillis()) {
        val arr = try { JSONArray(sp(context).getString(KEY_TREND, "[]") ?: "[]") } catch (e: Exception) { JSONArray() }
        val cutoff = time - 24L * 60L * 60L * 1000L
        val kept = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optLong("t", 0L) >= cutoff) kept.put(o)
        }
        kept.put(JSONObject().put("t", time).put("p", pct.coerceIn(0, 100)))
        while (kept.length() > MAX_TREND) kept.remove(0)
        sp(context).edit().putString(KEY_TREND, kept.toString()).apply()
    }

    fun lastAttemptAt(context: Context): Long = sp(context).getLong(KEY_LAST_ATTEMPT, 0L)
    fun lastError(context: Context): String = sp(context).getString(KEY_LAST_ERROR, "") ?: ""
    fun lastErrorAt(context: Context): Long = sp(context).getLong(KEY_LAST_ERROR_AT, 0L)

    fun recordSuccess(context: Context) {
        sp(context).edit()
            .putLong(KEY_LAST_ATTEMPT, System.currentTimeMillis())
            .putString(KEY_LAST_ERROR, "")
            .putLong(KEY_LAST_ERROR_AT, 0L)
            .apply()
    }

    fun recordFailure(context: Context, message: String) {
        val now = System.currentTimeMillis()
        sp(context).edit()
            .putLong(KEY_LAST_ATTEMPT, now)
            .putString(KEY_LAST_ERROR, message)
            .putLong(KEY_LAST_ERROR_AT, now)
            .apply()
    }

    fun lastManualRefreshAt(context: Context): Long = sp(context).getLong(KEY_LAST_MANUAL, 0L)
    fun markManualRefresh(context: Context) {
        sp(context).edit().putLong(KEY_LAST_MANUAL, System.currentTimeMillis()).apply()
    }

    fun history(context: Context): List<HistoryEntry> {
        val raw = sp(context).getString(KEY_HISTORY, "[]") ?: "[]"
        val arr = try { JSONArray(raw) } catch (e: Exception) { JSONArray() }
        val out = ArrayList<HistoryEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                HistoryEntry(
                    time = o.optLong("time", 0L),
                    source = o.optString("source", ""),
                    ok = o.optBoolean("ok", false),
                    message = o.optString("message", ""),
                )
            )
        }
        return out
    }

    fun addHistory(context: Context, e: HistoryEntry) {
        val arr = try { JSONArray(sp(context).getString(KEY_HISTORY, "[]") ?: "[]") } catch (ex: Exception) { JSONArray() }
        arr.put(
            JSONObject()
                .put("time", e.time)
                .put("source", e.source)
                .put("ok", e.ok)
                .put("message", e.message)
        )
        while (arr.length() > MAX_HISTORY) arr.remove(0)
        sp(context).edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    // ── v13 桌面卡片分页：每个 widget 独立记住「当前页」，按页数夹紧 ──

    private fun pageKey(appWidgetId: Int) = "widget_page_$appWidgetId"

    fun pageIndex(context: Context, appWidgetId: Int): Int =
        sp(context).getInt(pageKey(appWidgetId), 0).coerceAtLeast(0)

    /** 设置并夹紧到 0..total-1，返回夹紧后的值。 */
    fun setPageIndex(context: Context, appWidgetId: Int, index: Int, total: Int): Int {
        val t = total.coerceAtLeast(1)
        val v = index.coerceIn(0, t - 1)
        sp(context).edit().putInt(pageKey(appWidgetId), v).apply()
        return v
    }

    /** 循环翻页（支持负 delta，环形回绕）。 */
    fun cyclePageIndex(context: Context, appWidgetId: Int, total: Int, delta: Int): Int =
        setPageIndex(context, appWidgetId, pageIndex(context, appWidgetId) + delta, total)

    // ── v14 自动轮播：每个 widget 独立开关（默认关闭），随周期刷新节拍翻页 ──

    private fun autoKey(appWidgetId: Int) = "widget_auto_$appWidgetId"

    fun autoRotate(context: Context, appWidgetId: Int): Boolean =
        sp(context).getBoolean(autoKey(appWidgetId), false)

    fun setAutoRotate(context: Context, appWidgetId: Int, on: Boolean) {
        sp(context).edit().putBoolean(autoKey(appWidgetId), on).apply()
    }

    /** 删除组件时清理它的分页与轮播状态。 */
    fun clearWidgetState(context: Context, appWidgetId: Int) {
        sp(context).edit().remove(pageKey(appWidgetId)).remove(autoKey(appWidgetId)).apply()
    }

    /** 「清除 Key」：清掉 Key、快照和错误状态，保留/清空都可以；这里一并清空。 */
    fun clearAll(context: Context) {
        sp(context).edit().clear().apply()
    }
}

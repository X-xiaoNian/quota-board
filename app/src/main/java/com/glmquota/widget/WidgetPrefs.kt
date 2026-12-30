package com.glmquota.widget

import android.content.Context
import android.content.SharedPreferences

/**
 * 小组组件偏好（v15 §4.5，原 QuotaStore 瘦身）：
 * 多监控主数据已全部落库（quota_board.db），这里只剩桌面小组件自己的 UI 状态：
 *  - 刷新动效相位（空闲/刷新中/成功/失败，RefreshFeedback 写、WidgetRenderer 读）；
 *  - 每个组件的当前分页页码（v13）与自动轮播开关（v14）。
 * 存储仍在旧的 glm_quota_prefs 文件，沿用既有键名，升级零迁移。
 */
object WidgetPrefs {
    private const val FILE = "glm_quota_prefs"
    private const val KEY_REFRESH_PHASE = "refresh_phase"
    private const val KEY_REFRESH_PHASE_AT = "refresh_phase_at"

    private fun sp(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // ── 刷新动效相位：0=空闲，1=刷新中，2=成功提示，3=失败提示 ──

    fun refreshPhase(context: Context): Int = sp(context).getInt(KEY_REFRESH_PHASE, 0)

    fun refreshPhaseAt(context: Context): Long = sp(context).getLong(KEY_REFRESH_PHASE_AT, 0L)

    fun setRefreshPhase(context: Context, phase: Int) {
        sp(context).edit()
            .putInt(KEY_REFRESH_PHASE, phase)
            .putLong(KEY_REFRESH_PHASE_AT, System.currentTimeMillis())
            .apply()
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

    // ── v1.38 同屏总览模式：多实例绑定时同屏展示最多 4 行主力实例 ──

    private fun overviewKey(appWidgetId: Int) = "widget_overview_$appWidgetId"

    fun overviewMode(context: Context, appWidgetId: Int): Boolean =
        sp(context).getBoolean(overviewKey(appWidgetId), false)

    fun setOverviewMode(context: Context, appWidgetId: Int, on: Boolean) {
        sp(context).edit().putBoolean(overviewKey(appWidgetId), on).apply()
    }

    // ── v1.38 后台周期刷新时间（供设置页健康诊断展示） ──

    private const val KEY_LAST_BG_REFRESH = "last_bg_refresh_at"

    fun lastBgRefreshAt(context: Context): Long =
        sp(context).getLong(KEY_LAST_BG_REFRESH, 0L)

    fun markBgRefreshNow(context: Context) {
        sp(context).edit().putLong(KEY_LAST_BG_REFRESH, System.currentTimeMillis()).apply()
    }

    // ── 通知与自动刷新策略偏好 ──

    private const val KEY_ALERTS_ENABLED = "alerts_enabled"
    private const val KEY_QUIET_HOURS_ENABLED = "quiet_hours_enabled"
    private const val KEY_REFRESH_INTERVAL_MIN = "refresh_interval_min"
    private const val KEY_WIFI_ONLY_AUTO_REFRESH = "wifi_only_auto_refresh"

    fun alertsEnabled(context: Context): Boolean =
        sp(context).getBoolean(KEY_ALERTS_ENABLED, true)

    fun setAlertsEnabled(context: Context, on: Boolean) {
        sp(context).edit().putBoolean(KEY_ALERTS_ENABLED, on).apply()
    }

    fun quietHoursEnabled(context: Context): Boolean =
        sp(context).getBoolean(KEY_QUIET_HOURS_ENABLED, true)

    fun setQuietHoursEnabled(context: Context, on: Boolean) {
        sp(context).edit().putBoolean(KEY_QUIET_HOURS_ENABLED, on).apply()
    }

    fun refreshIntervalMinutes(context: Context): Long {
        val v = sp(context).getLong(KEY_REFRESH_INTERVAL_MIN, 15L)
        return when (v) {
            15L, 30L, 60L -> v
            else -> 15L
        }
    }

    fun setRefreshIntervalMinutes(context: Context, minutes: Long) {
        val clamped = when (minutes) {
            15L, 30L, 60L -> minutes
            else -> 15L
        }
        sp(context).edit().putLong(KEY_REFRESH_INTERVAL_MIN, clamped).apply()
    }

    fun wifiOnlyAutoRefresh(context: Context): Boolean =
        sp(context).getBoolean(KEY_WIFI_ONLY_AUTO_REFRESH, false)

    fun setWifiOnlyAutoRefresh(context: Context, on: Boolean) {
        sp(context).edit().putBoolean(KEY_WIFI_ONLY_AUTO_REFRESH, on).apply()
    }

    private fun muteKey(monitorId: String) = "monitor_muted_$monitorId"

    fun isMonitorMuted(context: Context, monitorId: String): Boolean =
        sp(context).getBoolean(muteKey(monitorId), false)

    fun setMonitorMuted(context: Context, monitorId: String, muted: Boolean) {
        sp(context).edit().putBoolean(muteKey(monitorId), muted).apply()
    }

    /** 删除组件时清理它的分页、轮播与展示模式状态。 */
    fun clearWidgetState(context: Context, appWidgetId: Int) {
        sp(context).edit()
            .remove(pageKey(appWidgetId))
            .remove(autoKey(appWidgetId))
            .remove(overviewKey(appWidgetId))
            .apply()
    }
}

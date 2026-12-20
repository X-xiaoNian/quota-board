package com.glmquota.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews

/** 六种规格（2×1 详细 / 1×1 圆环 / 2×2 小尺寸 / 4×1 横条 / 4×2 中尺寸 / 4×3 大尺寸）的 RemoteViews 渲染。 */
object WidgetRenderer {

    private fun statusColor(context: Context, pct: Int): Int = when {
        pct <= 10 -> WidgetStyle.palette(context).error
        pct <= QuotaStore.lowThreshold(context) -> WidgetStyle.palette(context).warn
        pct >= 60 -> WidgetStyle.palette(context).good
        else -> WidgetStyle.palette(context).progress
    }

    private fun isLow(context: Context, pct: Int): Boolean = pct <= QuotaStore.lowThreshold(context)

    /** 「主指标」按 metricMode 选择：0=自动（primary），1=5h，2=周。余额型快照自动落到余额窗口。 */
    private fun mainWindow(context: Context, snap: QuotaSnapshot): QuotaWindow? =
        when (QuotaStore.metricMode(context)) {
            1 -> snap.hourly ?: snap.primary
            2 -> snap.weekly ?: snap.primary
            else -> snap.primary
        }

    /** 「次指标」：GLM=周窗口，DeepSeek=赠送余额。 */
    private fun secondWindow(snap: QuotaSnapshot): QuotaWindow? = snap.weekly ?: snap.granted

    private fun mainShortLabel(snap: QuotaSnapshot): String =
        if (snap.isBalanceSource) "余额" else "5h"

    private fun secondShortLabel(snap: QuotaSnapshot): String =
        if (snap.isBalanceSource) "赠送" else "周"

    /** 数额行：余额型显示金额，窗口型显示剩余/总量。 */
    private fun amountText(w: QuotaWindow): String =
        if (w.isBalance)
            "${QuotaFormat.money(w.remaining)} / 参考 ${QuotaFormat.money(w.usage)}"
        else
            "剩余 ${QuotaFormat.number(w.remaining)} / ${QuotaFormat.number(w.usage)}"

    fun buildDetailed(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_detail)
        val pal = WidgetStyle.palette(context)
        WidgetStyle.applyBackground(rv, context, R.id.widget_root)
        rv.setTextColor(R.id.tv_remaining, pal.text)
        rv.setTextColor(R.id.tv_reset, pal.accent)
        rv.setTextColor(R.id.tv_weekly, pal.muted)
        rv.setTextColor(R.id.tv_error, pal.error)
        val snap = QuotaStore.snapshot(context)
        val err = QuotaStore.lastError(context)
        val hasKey = QuotaStore.hasKey(context)
        val now = System.currentTimeMillis()

        rv.setOnClickPendingIntent(R.id.widget_root, configPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.btn_refresh, refreshPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.tv_percent, cyclePendingIntent(context, appWidgetId))

        if (snap != null) {
            val p = mainWindow(context, snap)
            if (p != null) {
                rv.setTextViewText(R.id.tv_percent, "${p.remainingPercent}%")
                rv.setTextColor(R.id.tv_percent, statusColor(context, p.remainingPercent))
                rv.setTextViewText(
                    R.id.tv_remaining,
                    amountText(p)
                )
                rv.setTextViewText(R.id.tv_reset, QuotaFormat.resetText(p.resetAt, now))
            }
            val w = secondWindow(snap)
            rv.setTextViewText(
                R.id.tv_weekly,
                if (w != null) "${secondShortLabel(snap)}窗口 ${w.remainingPercent}%"
                else "${secondShortLabel(snap)}窗口 —"
            )
        } else {
            rv.setTextViewText(R.id.tv_percent, "—%")
            rv.setTextViewText(
                R.id.tv_remaining,
                when {
                    !hasKey -> "点击设置 API Key"
                    err.contains("Key 失效") -> "Key 失效，点击进入配置页"
                    err.isNotEmpty() -> "获取失败，点击重试"
                    else -> "正在获取余量…"
                }
            )
            rv.setTextViewText(R.id.tv_reset, "")
            rv.setTextViewText(
                R.id.tv_weekly,
                if (!hasKey) "配置后显示余量" else ""
            )
        }

        var status = when {
            refreshing -> "刷新中…"
            notice != null -> notice
            snap != null && err.isNotEmpty() -> "缓存"
            snap != null -> "${QuotaFormat.clock(snap.fetchedAt)} 更新"
            !hasKey -> "未配置"
            else -> ""
        }
        val pick = snap?.let { mainWindow(context, it) }
        if (pick != null && isLow(context, pick.remainingPercent)) status = "⚠ 低余量 · $status"
        rv.setTextViewText(R.id.tv_status, status)
        rv.setTextViewText(R.id.tv_status_alt, status)
        rv.setTextColor(
            R.id.tv_status,
            if (pick != null && isLow(context, pick.remainingPercent)) pal.warn
            else pal.muted
        )
        rv.setTextColor(
            R.id.tv_status_alt,
            if (pick != null && isLow(context, pick.remainingPercent)) pal.warn
            else pal.accent
        )

        if (err.isNotEmpty()) {
            rv.setViewVisibility(R.id.tv_error, View.VISIBLE)
            rv.setTextViewText(
                R.id.tv_error,
                when {
                    err.contains("Key 失效") -> "⚠ Key 失效 · 点击进入配置页"
                    snap != null -> "⚠ $err · 显示上次数据"
                    else -> "⚠ $err"
                }
            )
        } else {
            rv.setViewVisibility(R.id.tv_error, View.GONE)
        }
        return rv
    }

    fun buildSmall(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_small)
        val pal = WidgetStyle.palette(context)
        WidgetStyle.applyBackground(rv, context, R.id.widget_small_root)
        rv.setTextColor(R.id.tv_small_percent, pal.text)
        rv.setTextColor(R.id.tv_small_label, pal.muted)
        val snap = QuotaStore.snapshot(context)
        val p = snap?.let { mainWindow(context, it) }
        val pct = p?.remainingPercent

        val density = context.resources.displayMetrics.density
        val px = (128 * density).toInt().coerceIn(128, 384)
        rv.setImageViewBitmap(R.id.small_ring, ringBitmap(context, pct, px))
        if (pct != null) rv.setTextColor(R.id.tv_small_percent, statusColor(context, pct))

        rv.setTextViewText(R.id.tv_small_percent, if (pct != null) "$pct%" else "—%")
        val label = when {
            refreshing -> "刷新中…"
            notice != null -> notice
            pct == null -> if (QuotaStore.hasKey(context)) "…" else "设置"
            QuotaStore.lastError(context).isNotEmpty() -> "缓存"
            p != null && p.isBalance -> "余额"
            p != null && p.isHourly -> "5h"
            p != null && p.isWeekly -> "每周"
            else -> p?.label ?: ""
        }
        rv.setTextViewText(R.id.tv_small_label, label)
        rv.setOnClickPendingIntent(R.id.widget_small_root, configPendingIntent(context, appWidgetId))
        return rv
    }

    /** 2×2 小尺寸（v6 设计稿）：GLM 标识 · 5 小时窗口百分比圆环 · 周余额 · 更新时间。 */
    fun buildDashboard(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_dashboard)
        val pal = WidgetStyle.palette(context)
        WidgetStyle.applyBackground(rv, context, R.id.dash_root)
        rv.setTextColor(R.id.tv_dash_title, pal.text)
        rv.setTextColor(R.id.tv_dash_period, pal.muted)
        rv.setTextColor(R.id.tv_dash_label, pal.muted)
        rv.setTextColor(R.id.tv_dash_window, pal.muted)
        rv.setTextColor(R.id.tv_dash_updated, pal.foot)
        rv.setTextColor(R.id.tv_dash_percent, pal.text)
        val snap = QuotaStore.snapshot(context)
        val h = snap?.let { mainWindow(context, it) }
        val w = snap?.let { secondWindow(it) }
        val wLabel = snap?.let { secondShortLabel(it) } ?: "次窗口"
        val err = QuotaStore.lastError(context)
        val hasKey = QuotaStore.hasKey(context)
        val density = context.resources.displayMetrics.density
        val ringPx = (86 * density).toInt().coerceIn(86, 520)

        rv.setOnClickPendingIntent(R.id.dash_root, configPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.tv_dash_period, refreshPendingIntent(context, appWidgetId))
        rv.setImageViewBitmap(R.id.dash_ring, ringBitmap(context, h?.remainingPercent, ringPx))

        if (h != null) {
            rv.setTextViewText(R.id.tv_dash_percent, "${h.remainingPercent}%")
            rv.setTextColor(R.id.tv_dash_percent, statusColor(context, h.remainingPercent))
            rv.setTextViewText(
                R.id.tv_dash_window,
                if (w != null) "${h.label} · $wLabel ${w.remainingPercent}%" else h.label
            )
            var st = when {
                refreshing -> "刷新中…"
                notice != null -> notice
                err.isNotEmpty() -> "缓存"
                else -> "${QuotaFormat.clock(snap.fetchedAt)} 更新"
            }
            if (isLow(context, h.remainingPercent)) st = "⚠ 低余量"
            rv.setTextViewText(R.id.tv_dash_updated, st)
        } else {
            rv.setTextViewText(R.id.tv_dash_percent, "—%")
            rv.setTextViewText(R.id.tv_dash_window, QuotaSourceCatalog.current(context).summary)
            rv.setTextViewText(
                R.id.tv_dash_updated,
                when {
                    refreshing -> "刷新中…"
                    notice != null -> notice
                    !hasKey -> "点击设置"
                    err.isNotEmpty() -> err.take(30)
                    else -> "正在获取…"
                }
            )
        }
        return rv
    }

    /** 4×1 横条：5 小时与每周窗口两条进度条 + 实时倒计时。 */
    fun buildWide(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_wide)
        val pal = WidgetStyle.palette(context)
        WidgetStyle.applyBackground(rv, context, R.id.wide_root)
        rv.setTextColor(R.id.tv_wide_percent, pal.text)
        rv.setTextColor(R.id.tv_wide_label, pal.muted)
        rv.setTextColor(R.id.tv_wide_hourly, pal.text)
        rv.setTextColor(R.id.tv_wide_weekly, pal.muted)
        rv.setTextColor(R.id.wide_countdown, pal.accent)
        rv.setTextColor(R.id.tv_wide_status, pal.muted)
        val snap = QuotaStore.snapshot(context)
        val err = QuotaStore.lastError(context)
        val hasKey = QuotaStore.hasKey(context)
        val now = System.currentTimeMillis()

        rv.setOnClickPendingIntent(R.id.wide_root, configPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.tv_wide_percent, cyclePendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.btn_wide_refresh, refreshPendingIntent(context, appWidgetId))

        if (snap != null) {
            val h = mainWindow(context, snap)
            val w = secondWindow(snap)
            val p = h
            if (p != null) {
                rv.setTextViewText(R.id.tv_wide_percent, "${p.remainingPercent}%")
                rv.setTextColor(R.id.tv_wide_percent, statusColor(context, p.remainingPercent))
                rv.setTextViewText(R.id.tv_wide_label, p.label)
                if (p.resetAt > 0L) {
                    val base = SystemClock.elapsedRealtime() + (p.resetAt - now).coerceAtLeast(0L)
                    rv.setChronometer(R.id.wide_countdown, base, "%s 后重置", true)
                    rv.setChronometerCountDown(R.id.wide_countdown, true)
                    rv.setViewVisibility(R.id.wide_countdown, View.VISIBLE)
                } else {
                    rv.setViewVisibility(R.id.wide_countdown, View.GONE)
                }
            }
            rv.setTextViewText(
                R.id.tv_wide_hourly,
                if (h != null) "${mainShortLabel(snap)} ${h.remainingPercent}%" else "${mainShortLabel(snap)} —"
            )
            rv.setTextViewText(
                R.id.tv_wide_weekly,
                if (w != null) "${secondShortLabel(snap)} ${w.remainingPercent}%" else "${secondShortLabel(snap)} —"
            )
            rv.setProgressBar(R.id.wide_bar_hourly, 100, h?.remainingPercent ?: 0, false)
            rv.setProgressBar(R.id.wide_bar_weekly, 100, w?.remainingPercent ?: 0, false)

            var st = when {
                refreshing -> "刷新中…"
                notice != null -> notice
                err.isNotEmpty() -> "缓存"
                else -> "${QuotaFormat.clock(snap.fetchedAt)} 更新"
            }
            if (p != null && isLow(context, p.remainingPercent)) st = "⚠ 低余量 · $st"
            rv.setTextViewText(R.id.tv_wide_status, st)
        } else {
            rv.setTextViewText(R.id.tv_wide_percent, "—%")
            rv.setTextViewText(R.id.tv_wide_label, if (hasKey) "…" else "设置")
            rv.setTextViewText(R.id.tv_wide_hourly, "余量 —")
            rv.setTextViewText(R.id.tv_wide_weekly, "")
            rv.setProgressBar(R.id.wide_bar_hourly, 100, 0, false)
            rv.setProgressBar(R.id.wide_bar_weekly, 100, 0, false)
            rv.setViewVisibility(R.id.wide_countdown, View.GONE)
            rv.setTextViewText(
                R.id.tv_wide_status,
                when {
                    refreshing -> "刷新中…"
                    notice != null -> notice
                    !hasKey -> "未配置"
                    err.isNotEmpty() -> err.take(30)
                    else -> ""
                }
            )
        }
        return rv
    }

    /** 4×2 中尺寸（v6 设计稿）：大百分比 + 5 小时主指标条 + 每周摘要 + 更新时间。 */
    fun buildMedium(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_medium)
        val pal = WidgetStyle.palette(context)
        WidgetStyle.applyBackground(rv, context, R.id.med_root)
        rv.setTextColor(R.id.tv_med_title, pal.text)
        rv.setTextColor(R.id.tv_med_period, pal.muted)
        rv.setTextColor(R.id.tv_med_hero_percent, pal.text)
        rv.setTextColor(R.id.tv_med_hero_label, pal.muted)
        rv.setTextColor(R.id.tv_med_subtitle, pal.sub)
        rv.setTextColor(R.id.tv_med_hourly_amount, pal.value)
        rv.setTextColor(R.id.tv_med_reset, pal.muted)
        rv.setTextColor(R.id.tv_med_weekly_inline, pal.muted)
        rv.setTextColor(R.id.tv_med_status, pal.foot)
        rv.setTextColor(R.id.tv_med_updated, pal.foot)
        rv.setTextColor(R.id.btn_med_refresh, pal.muted)
        rv.setTextColor(R.id.btn_med_refresh2, pal.muted)
        rv.setInt(R.id.btn_med_refresh, "setBackgroundResource", WidgetStyle.chipRes(context))
        rv.setInt(R.id.btn_med_refresh2, "setBackgroundResource", WidgetStyle.chipRes(context))
        rv.setInt(R.id.line_med, "setBackgroundColor", pal.line)
        val snap = QuotaStore.snapshot(context)
        val err = QuotaStore.lastError(context)
        val hasKey = QuotaStore.hasKey(context)
        val now = System.currentTimeMillis()

        rv.setOnClickPendingIntent(R.id.med_root, configPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.btn_med_refresh, refreshPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.btn_med_refresh2, refreshPendingIntent(context, appWidgetId))

        if (snap != null) {
            val h = mainWindow(context, snap)
            val w = secondWindow(snap)
            if (h != null) {
                rv.setTextViewText(R.id.tv_med_hero_percent, "${h.remainingPercent}%")
                rv.setTextColor(R.id.tv_med_hero_percent, statusColor(context, h.remainingPercent))
                rv.setProgressBar(R.id.bar_med_hourly, 100, h.remainingPercent, false)
                rv.setTextViewText(
                    R.id.tv_med_hourly_amount,
                    amountText(h)
                )
                rv.setTextViewText(R.id.tv_med_reset, QuotaFormat.resetText(h.resetAt, now))
            } else {
                rv.setTextViewText(R.id.tv_med_hero_percent, "—%")
                rv.setProgressBar(R.id.bar_med_hourly, 100, 0, false)
                rv.setTextViewText(R.id.tv_med_hourly_amount, "— / —")
                rv.setTextViewText(R.id.tv_med_reset, "")
            }
            if (w != null) {
                rv.setTextViewText(
                    R.id.tv_med_weekly_inline,
                    "${secondShortLabel(snap)} ${w.remainingPercent}%"
                )
            } else {
                rv.setTextViewText(R.id.tv_med_weekly_inline, "${secondShortLabel(snap)} —")
            }
            rv.setTextViewText(R.id.tv_med_updated, "更新于 ${QuotaFormat.clock(snap.fetchedAt)}")
            var st = when {
                refreshing -> "刷新中…"
                notice != null -> notice
                err.isNotEmpty() -> "缓存"
                else -> "连接正常"
            }
            if ((h != null && isLow(context, h.remainingPercent)) ||
                (w != null && isLow(context, w.remainingPercent))
            ) st = "⚠ 低余量 $st".trim()
            rv.setTextViewText(
                R.id.tv_med_status,
                "${snap.level.ifBlank { "—" }} · $st"
            )
        } else {
            rv.setTextViewText(R.id.tv_med_hero_percent, "—%")
            rv.setTextViewText(R.id.tv_med_hourly_amount, "— / —")
            rv.setTextViewText(R.id.tv_med_weekly_inline, "次窗口 —")
            rv.setProgressBar(R.id.bar_med_hourly, 100, 0, false)
            rv.setTextViewText(R.id.tv_med_reset, "")
            rv.setTextViewText(R.id.tv_med_updated, "")
            rv.setTextViewText(
                R.id.tv_med_status,
                when {
                    refreshing -> "刷新中…"
                    notice != null -> notice
                    !hasKey -> "未配置"
                    err.isNotEmpty() -> err.take(30)
                    else -> "正在获取…"
                }
            )
        }
        return rv
    }

    /** 4×3 大尺寸（v6 设计稿）：大百分比 + 双窗口条 + 状态带。 */
    fun buildLarge(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_large)
        val pal = WidgetStyle.palette(context)
        WidgetStyle.applyBackground(rv, context, R.id.lg_root)
        rv.setTextColor(R.id.tv_lg_title, pal.text)
        rv.setTextColor(R.id.tv_lg_period, pal.muted)
        rv.setTextColor(R.id.tv_lg_meta, pal.good)
        rv.setTextColor(R.id.tv_lg_total_percent, pal.text)
        rv.setTextColor(R.id.tv_lg_total_label, pal.muted)
        rv.setTextColor(R.id.tv_lg_hourly_title, pal.sub)
        rv.setTextColor(R.id.tv_lg_hourly_amount, pal.value)
        rv.setTextColor(R.id.tv_lg_hourly_reset, pal.muted)
        rv.setTextColor(R.id.tv_lg_weekly_title, pal.sub)
        rv.setTextColor(R.id.tv_lg_weekly_amount, pal.value)
        rv.setTextColor(R.id.tv_lg_weekly_reset, pal.muted)
        rv.setTextColor(R.id.btn_lg_refresh, pal.muted)
        rv.setInt(R.id.btn_lg_refresh, "setBackgroundResource", WidgetStyle.chipRes(context))
        rv.setInt(R.id.line_lg, "setBackgroundColor", pal.line)
        val brand = QuotaSourceCatalog.current(context).displayName
        val snap = QuotaStore.snapshot(context)
        val err = QuotaStore.lastError(context)
        val hasKey = QuotaStore.hasKey(context)
        val now = System.currentTimeMillis()

        rv.setOnClickPendingIntent(R.id.lg_root, configPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.btn_lg_refresh, refreshPendingIntent(context, appWidgetId))

        if (snap != null) {
            val h = mainWindow(context, snap)
            val w = secondWindow(snap)
            val main = h
            val mp = main?.remainingPercent
            if (mp != null) {
                rv.setTextViewText(R.id.tv_lg_total_percent, "$mp%")
                rv.setTextColor(R.id.tv_lg_total_percent, statusColor(context, mp))
            }
            rv.setTextViewText(
                R.id.tv_lg_total_label,
                when {
                    mp == null -> "等待刷新"
                    mp >= 60 -> "整体状态良好"
                    mp >= 20 -> "整体状态一般"
                    else -> "整体状态紧张"
                }
            )
            rv.setTextViewText(
                R.id.tv_lg_period,
                if (snap.level.isBlank()) brand else "$brand · ${snap.level}"
            )
            if (h != null) {
                rv.setTextViewText(R.id.tv_lg_hourly_percent, "${h.remainingPercent}%")
                rv.setTextColor(R.id.tv_lg_hourly_percent, statusColor(context, h.remainingPercent))
                rv.setProgressBar(R.id.bar_lg_hourly, 100, h.remainingPercent, false)
                rv.setTextViewText(
                    R.id.tv_lg_hourly_amount,
                    amountText(h)
                )
                rv.setTextViewText(R.id.tv_lg_hourly_reset, QuotaFormat.resetText(h.resetAt, now))
            } else {
                rv.setTextViewText(R.id.tv_lg_hourly_percent, "—%")
                rv.setProgressBar(R.id.bar_lg_hourly, 100, 0, false)
                rv.setTextViewText(R.id.tv_lg_hourly_amount, "— / —")
                rv.setTextViewText(R.id.tv_lg_hourly_reset, "")
            }
            if (w != null) {
                rv.setTextViewText(R.id.tv_lg_weekly_percent, "${w.remainingPercent}%")
                rv.setTextColor(R.id.tv_lg_weekly_percent, statusColor(context, w.remainingPercent))
                rv.setProgressBar(R.id.bar_lg_weekly, 100, w.remainingPercent, false)
                rv.setTextViewText(
                    R.id.tv_lg_weekly_amount,
                    amountText(w)
                )
                rv.setTextViewText(R.id.tv_lg_weekly_reset, QuotaFormat.resetText(w.resetAt, now))
            } else {
                rv.setTextViewText(R.id.tv_lg_weekly_percent, "—%")
                rv.setProgressBar(R.id.bar_lg_weekly, 100, 0, false)
                rv.setTextViewText(R.id.tv_lg_weekly_amount, "— / —")
                rv.setTextViewText(R.id.tv_lg_weekly_reset, "")
            }
            val st = when {
                refreshing -> "刷新中…"
                notice != null -> notice
                err.isNotEmpty() -> "缓存数据"
                else -> "本地连接正常"
            }
            rv.setTextViewText(R.id.tv_lg_meta, "● $st · ${QuotaFormat.clock(snap.fetchedAt)}")
            rv.setTextColor(
                R.id.tv_lg_meta,
                if (err.isNotEmpty()) pal.warn
                else pal.good
            )
        } else {
            rv.setTextViewText(R.id.tv_lg_total_percent, "—%")
            rv.setTextViewText(R.id.tv_lg_total_label, "等待刷新")
            rv.setTextViewText(R.id.tv_lg_period, brand)
            rv.setTextViewText(R.id.tv_lg_hourly_percent, "—%")
            rv.setTextViewText(R.id.tv_lg_weekly_percent, "—%")
            rv.setTextViewText(R.id.tv_lg_hourly_amount, "— / —")
            rv.setTextViewText(R.id.tv_lg_weekly_amount, "— / —")
            rv.setTextViewText(R.id.tv_lg_hourly_reset, "")
            rv.setTextViewText(R.id.tv_lg_weekly_reset, "")
            rv.setProgressBar(R.id.bar_lg_hourly, 100, 0, false)
            rv.setProgressBar(R.id.bar_lg_weekly, 100, 0, false)
            rv.setTextViewText(
                R.id.tv_lg_meta,
                when {
                    refreshing -> "● 刷新中…"
                    notice != null -> "● $notice"
                    !hasKey -> "● 点击设置 API Key"
                    err.isNotEmpty() -> "● ${err.take(30)}"
                    else -> "● 正在获取…"
                }
            )
        }
        return rv
    }

    private fun ringBitmap(context: Context, percent: Int?, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val stroke = size * 0.075f
        val pad = stroke / 2f + 1f
        drawRing(canvas, RectF(pad, pad, size - pad, size - pad), stroke, percent, context)
        return bmp
    }

    private fun drawRing(
        canvas: Canvas, rect: RectF, stroke: Float, percent: Int?, context: Context,
    ) {
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = WidgetStyle.palette(context).ringTrack
        }
        canvas.drawArc(rect, 0f, 360f, false, track)
        if (percent != null) {
            val p = percent.coerceIn(0, 100)
            val prog = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
                color = statusColor(context, p)
            }
            canvas.drawArc(rect, -90f, 360f * p / 100f, false, prog)
        }
    }

    /** 外环 5 小时、内环每周。 */
    private fun dualRingBitmap(
        context: Context, hourly: Int?, weekly: Int?, size: Int,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val outerStroke = size * 0.07f
        val op = outerStroke / 2f + 1f
        drawRing(canvas, RectF(op, op, size - op, size - op), outerStroke, hourly, context)

        val inset = size * 0.20f
        val innerStroke = size * 0.05f
        val ip = inset + innerStroke / 2f
        drawRing(canvas, RectF(ip, ip, size - ip, size - ip), innerStroke, weekly, context)
        return bmp
    }

    /** 24 小时趋势迷你折线（有 >=2 个点才画）。 */
    private fun sparklineBitmap(
        context: Context, points: List<TrendPoint>, width: Int, height: Int,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (points.size < 2) return bmp
        val stroke = maxOf(2f, height * 0.12f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = WidgetStyle.palette(context).accent
        }
        val pad = stroke
        val path = Path()
        var lastX = pad
        var lastY = height - pad
        for (i in points.indices) {
            val x = pad + (width - 2 * pad) * i / (points.size - 1).toFloat()
            val pct = points[i].pct.coerceIn(0, 100)
            val y = pad + (height - 2 * pad) * (100 - pct) / 100f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            lastX = x
            lastY = y
        }
        canvas.drawPath(path, paint)
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = WidgetStyle.palette(context).accent
        }
        canvas.drawCircle(lastX, lastY, stroke * 1.4f, dot)
        return bmp
    }

    private fun configPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val intent = Intent(context, QuotaConfigActivity::class.java).apply {
            action = "com.glmquota.widget.action.CONFIGURE"
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context, 1000 + appWidgetId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun refreshPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val intent = Intent(context, QuotaWidgetProvider::class.java).apply {
            action = QuotaWidgetProvider.ACTION_REFRESH
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        return PendingIntent.getBroadcast(
            context, 2000 + appWidgetId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun cyclePendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val intent = Intent(context, QuotaWidgetProvider::class.java).apply {
            action = QuotaWidgetProvider.ACTION_CYCLE_METRIC
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        return PendingIntent.getBroadcast(
            context, 3000 + appWidgetId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

object WidgetUpdater {
    fun updateAll(context: Context, refreshing: Boolean = false, notice: String? = null) {
        val phase = QuotaStore.refreshPhase(context)
        val showRefreshing = refreshing || phase == RefreshFeedback.PHASE_RUNNING
        val showNotice = notice ?: when (phase) {
            RefreshFeedback.PHASE_OK -> "✓ 已更新"
            RefreshFeedback.PHASE_FAIL -> "⚠ 更新失败"
            else -> null
        }
        val mgr = AppWidgetManager.getInstance(context)
        val detailed = mgr.getAppWidgetIds(ComponentName(context, QuotaWidgetProvider::class.java))
        for (id in detailed) {
            mgr.updateAppWidget(id, WidgetRenderer.buildDetailed(context, id, showRefreshing, showNotice))
        }
        val small = mgr.getAppWidgetIds(ComponentName(context, QuotaWidgetSmallProvider::class.java))
        for (id in small) {
            mgr.updateAppWidget(id, WidgetRenderer.buildSmall(context, id, showRefreshing, showNotice))
        }
        val dashboard = mgr.getAppWidgetIds(ComponentName(context, QuotaWidgetDashboardProvider::class.java))
        for (id in dashboard) {
            mgr.updateAppWidget(id, WidgetRenderer.buildDashboard(context, id, showRefreshing, showNotice))
        }
        val wide = mgr.getAppWidgetIds(ComponentName(context, QuotaWidgetWideProvider::class.java))
        for (id in wide) {
            mgr.updateAppWidget(id, WidgetRenderer.buildWide(context, id, showRefreshing, showNotice))
        }
        val medium = mgr.getAppWidgetIds(ComponentName(context, QuotaWidgetMediumProvider::class.java))
        for (id in medium) {
            mgr.updateAppWidget(id, WidgetRenderer.buildMedium(context, id, showRefreshing, showNotice))
        }
        val large = mgr.getAppWidgetIds(ComponentName(context, QuotaWidgetLargeProvider::class.java))
        for (id in large) {
            mgr.updateAppWidget(id, WidgetRenderer.buildLarge(context, id, showRefreshing, showNotice))
        }
    }
}

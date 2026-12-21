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
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorInstanceEntity
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorStatusEntity

/**
 * 六种规格（2×1 详细 / 1×1 圆环 / 2×2 仪表盘 / 4×1 横条 / 4×2 中尺寸 / 4×3 大尺寸）的 RemoteViews 渲染。
 *
 * v14 多实例轮播：所有规格一律复用单实例完整卡片逻辑，一个组件每页只展示
 * 一个监控实例，多实例按页循环切换（不缩小字号、不压缩卡片、不用汇总列表）。
 * 渲染入口按 appWidgetId 读取 WidgetBinding 的 monitorId 列表，逐页取本地
 * 快照渲染；不读全局 sourceId / 全局 snapshot，翻页不触发网络请求。
 */
object WidgetRenderer {

    // ------------------------------------------------------------------
    // 基础工具（沿用旧视觉系统）
    // ------------------------------------------------------------------

    private fun statusColor(context: Context, pct: Int): Int = when {
        pct <= 10 -> WidgetStyle.palette(context).error
        pct <= QuotaStore.lowThreshold(context) -> WidgetStyle.palette(context).warn
        pct >= 60 -> WidgetStyle.palette(context).good
        else -> WidgetStyle.palette(context).progress
    }

    private fun isLow(context: Context, pct: Int): Boolean = pct <= QuotaStore.lowThreshold(context)

    /** 单个指标的展示模型：窗口型显示百分比，余额型显示真实金额（不做伪百分比）。 */
    private data class MetricVM(
        val label: String,
        val short: String,
        val pct: Int?,
        val compact: String,
        val amount: String,
        val reset: String,
        val resetAt: Long,
        val isBalance: Boolean,
    )

    private fun metricVM(m: MonitorMetric?, now: Long): MetricVM? {
        if (m == null) return null
        val balance = m.type == MetricType.AMOUNT
        val pct = if (balance) null else m.remainingPercent?.toInt()
        val compact = if (balance) QuotaFormat.moneyCompact(m.currentValue) else "${m.remainingPercent ?: 0}%"
        val amount = when (m.type) {
            MetricType.AMOUNT -> QuotaFormat.moneyYuan(m.currentValue)
            else ->
                if (m.totalValue > 0)
                    "剩余 ${QuotaFormat.number(m.currentValue.toLong())} / ${QuotaFormat.number(m.totalValue.toLong())}"
                else QuotaFormat.number(m.currentValue.toLong())
        }
        val short = when {
            balance && m.label.contains("赠送") -> "赠送"
            balance -> "余额"
            m.label.contains("周") -> "周"
            else -> "5h"
        }
        return MetricVM(
            label = m.label, short = short, pct = pct, compact = compact,
            amount = amount, reset = QuotaFormat.resetText(m.resetAt.toLong(), now),
            resetAt = m.resetAt.toLong(), isBalance = balance,
        )
    }

    private fun vmColor(context: Context, vm: MetricVM?): Int = when {
        vm == null -> WidgetStyle.palette(context).muted
        vm.pct != null -> statusColor(context, vm.pct)
        else -> WidgetStyle.palette(context).text
    }

    // ------------------------------------------------------------------
    // 绑定解析：appWidgetId → WidgetBinding → 实例数据
    // ------------------------------------------------------------------

    private fun bindingOf(context: Context, appWidgetId: Int) =
        MonitorRepository.binding(context, appWidgetId)

    /** 绑定的实例 id 列表；无绑定时回退到第一个启用实例（保持旧体验）。 */
    private fun instanceIds(context: Context, appWidgetId: Int): List<String> =
        bindingOf(context, appWidgetId)?.ids()
            ?: MonitorRepository.enabledMonitors(context).firstOrNull()?.let { listOf(it.id) }
            ?: emptyList()

    /** 绑定（或回退）的实例列表，过滤已删除实例。 */
    private fun boundMonitors(context: Context, appWidgetId: Int): List<MonitorInstanceEntity> =
        instanceIds(context, appWidgetId).mapNotNull { MonitorRepository.monitor(context, it) }

    // ------------------------------------------------------------------
    // v14 多实例轮播：每种规格都逐页复用单实例完整卡片，一页一个实例，
    // 循环切换。翻页入口是卡片底部左右两块透明点击区（nav_prev /
    // nav_next）；底部状态行附「实例名 · i/N」轻量指示，不压缩原卡片。
    // 翻页只改本地页码并用缓存快照重渲染，不触发网络请求。
    // ------------------------------------------------------------------

    /** 页总数 = 绑定实例数；无绑定时回退为 1。 */
    internal fun pageCount(context: Context, appWidgetId: Int): Int =
        boundMonitors(context, appWidgetId).size.coerceAtLeast(1)

    private fun pageIndex(context: Context, appWidgetId: Int): Int =
        QuotaStore.pageIndex(context, appWidgetId).coerceIn(0, pageCount(context, appWidgetId) - 1)

    /**
     * 底部轻量指示：多实例时「实例名 · i/N · 状态」。
     * includeName=false 用于标题栏已显示实例名的规格（仪表盘 / 中 / 大），
     * 底部只补 i/N，避免名称重复。
     */
    private fun withIndicator(
        context: Context,
        appWidgetId: Int,
        inst: MonitorInstanceEntity?,
        status: String,
        includeName: Boolean,
    ): String {
        val n = pageCount(context, appWidgetId)
        if (n <= 1) return status
        val pos = pageIndex(context, appWidgetId)
        val name = if (includeName) "" else (inst?.name?.trim()?.take(10) ?: "")
        return listOf(name, "${pos + 1}/$n", status).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private fun applyNavPendingIntents(rv: RemoteViews, context: Context, appWidgetId: Int) {
        if (pageCount(context, appWidgetId) > 1) {
            rv.setOnClickPendingIntent(R.id.nav_prev, cyclePendingIntent(context, appWidgetId, -1))
            rv.setOnClickPendingIntent(R.id.nav_next, cyclePendingIntent(context, appWidgetId, 1))
        }
    }

    private class Single(
        val inst: MonitorInstanceEntity?,
        val primary: MetricVM?,
        val secondary: MetricVM?,
        val status: MonitorStatusEntity?,
        val err: String,
        val refreshing: Boolean,
        val notice: String?,
        val fetchedAt: Long,
        val platformName: String,
        val platformSummary: String,
    )

    private fun single(
        context: Context,
        appWidgetId: Int,
        showRefreshing: Boolean,
        showNotice: String?,
    ): Single {
        val inst = boundMonitors(context, appWidgetId).getOrNull(pageIndex(context, appWidgetId))
        val snap = inst?.let { MonitorRepository.snapshot(context, it.id) }
        val status = inst?.let { MonitorRepository.status(context, it.id) }
        val now = System.currentTimeMillis()
        val metrics = snap?.metrics() ?: emptyList()
        val source = inst?.let { MonitorAdapterRegistry.byId(it.sourceId) }
        return Single(
            inst = inst,
            primary = metricVM(metrics.getOrNull(0), now),
            secondary = metricVM(metrics.getOrNull(1), now),
            status = status,
            err = status?.lastError ?: "",
            refreshing = showRefreshing || status?.phase == MonitorStatusEntity.PHASE_RUNNING,
            notice = showNotice,
            fetchedAt = snap?.fetchedAt ?: 0L,
            platformName = source?.displayName() ?: "未配置",
            platformSummary = source?.summary() ?: "点击添加监控实例",
        )
    }

    // ------------------------------------------------------------------
    // 2×1 详细组件
    // ------------------------------------------------------------------

    fun buildDetailed(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val s = single(context, appWidgetId, refreshing, notice)
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_detail)
        WidgetStyle.applyBackground(rv, context, R.id.widget_root)
        rv.setTextColor(R.id.tv_remaining, pal.text)
        rv.setTextColor(R.id.tv_reset, pal.accent)
        rv.setTextColor(R.id.tv_weekly, pal.muted)
        rv.setTextColor(R.id.tv_error, pal.error)

        rv.setOnClickPendingIntent(R.id.widget_root, configPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.btn_refresh, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)

        val p = s.primary
        if (p != null) {
            rv.setTextViewText(R.id.tv_percent, p.compact)
            rv.setTextColor(R.id.tv_percent, vmColor(context, p))
            rv.setTextViewText(R.id.tv_remaining, p.amount)
            rv.setTextViewText(R.id.tv_reset, p.reset)
        } else {
            rv.setTextViewText(R.id.tv_percent, "—%")
            rv.setTextViewText(
                R.id.tv_remaining,
                when {
                    s.inst == null -> "点击添加监控实例"
                    s.err.contains("Key 失效") -> "Key 失效，点击进入配置页"
                    s.err.isNotEmpty() -> "获取失败，点击重试"
                    else -> "正在获取余量…"
                }
            )
            rv.setTextViewText(R.id.tv_reset, "")
            rv.setTextViewText(
                R.id.tv_weekly,
                if (s.inst == null) "添加后显示余量" else ""
            )
        }
        rv.setTextViewText(
            R.id.tv_weekly,
            s.secondary?.let { "${it.short} ${it.compact}" } ?: "次窗口 —"
        )

        val low = p != null && p.pct != null && isLow(context, p.pct)
        var status = when {
            s.refreshing -> "刷新中…"
            s.notice != null -> s.notice
            p != null && s.err.isNotEmpty() -> "缓存"
            p != null -> "${QuotaFormat.clock(s.fetchedAt)} 更新"
            s.inst == null -> "未配置"
            else -> ""
        }
        if (low) status = "⚠ 低余量 · $status"
        status = withIndicator(context, appWidgetId, s.inst, status, includeName = true)
        rv.setTextViewText(R.id.tv_status, status)
        rv.setTextViewText(R.id.tv_status_alt, status)
        rv.setTextColor(R.id.tv_status, if (low) pal.warn else pal.muted)
        rv.setTextColor(R.id.tv_status_alt, if (low) pal.warn else pal.accent)

        if (s.err.isNotEmpty()) {
            rv.setViewVisibility(R.id.tv_error, View.VISIBLE)
            rv.setTextViewText(
                R.id.tv_error,
                when {
                    s.err.contains("Key 失效") -> "⚠ Key 失效 · 点击进入配置页"
                    p != null -> "⚠ ${s.err} · 显示上次数据"
                    else -> "⚠ ${s.err}"
                }
            )
        } else {
            rv.setViewVisibility(R.id.tv_error, View.GONE)
        }
        return rv
    }

    // ------------------------------------------------------------------
    // 1×1 圆环组件
    // ------------------------------------------------------------------

    fun buildSmall(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val s = single(context, appWidgetId, refreshing, notice)
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_small)
        WidgetStyle.applyBackground(rv, context, R.id.widget_small_root)
        rv.setTextColor(R.id.tv_small_percent, pal.text)
        rv.setTextColor(R.id.tv_small_label, pal.muted)
        val pct = s.primary?.pct

        val density = context.resources.displayMetrics.density
        val px = (128 * density).toInt().coerceIn(128, 384)
        rv.setImageViewBitmap(R.id.small_ring, ringBitmap(context, pct, px))
        rv.setTextColor(R.id.tv_small_percent, vmColor(context, s.primary))
        rv.setTextViewText(R.id.tv_small_percent, s.primary?.compact ?: "—%")
        var label = when {
            s.refreshing -> "刷新中…"
            s.notice != null -> s.notice
            s.primary == null -> if (s.inst == null) "添加" else "…"
            s.err.isNotEmpty() -> "缓存"
            s.primary.isBalance -> "余额"
            else -> s.primary.short
        }
        rv.setTextViewText(R.id.tv_small_label, label)
        if (pageCount(context, appWidgetId) > 1) {
            label += "\n${s.inst?.name ?: ""}\n${pageIndex(context, appWidgetId) + 1}/${pageCount(context, appWidgetId)}"
            rv.setTextViewText(R.id.tv_small_label, label)
        }
        rv.setOnClickPendingIntent(R.id.widget_small_root, configPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)
        return rv
    }

    // ------------------------------------------------------------------
    // 2×2 仪表盘
    // ------------------------------------------------------------------

    fun buildDashboard(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val s = single(context, appWidgetId, refreshing, notice)
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_dashboard)
        WidgetStyle.applyBackground(rv, context, R.id.dash_root)
        rv.setTextColor(R.id.tv_dash_title, pal.text)
        rv.setTextColor(R.id.tv_dash_period, pal.muted)
        rv.setTextColor(R.id.tv_dash_label, pal.muted)
        rv.setTextColor(R.id.tv_dash_window, pal.muted)
        rv.setTextColor(R.id.tv_dash_updated, pal.foot)
        rv.setTextColor(R.id.tv_dash_percent, pal.text)
        val h = s.primary
        val w = s.secondary
        val density = context.resources.displayMetrics.density
        val ringPx = (86 * density).toInt().coerceIn(86, 520)

        rv.setOnClickPendingIntent(R.id.dash_root, configPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.tv_dash_period, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)
        rv.setImageViewBitmap(R.id.dash_ring, ringBitmap(context, h?.pct, ringPx))
        rv.setTextViewText(R.id.tv_dash_title, s.inst?.name ?: s.platformName)

        if (h != null) {
            rv.setTextViewText(R.id.tv_dash_percent, h.compact)
            rv.setTextColor(R.id.tv_dash_percent, vmColor(context, h))
            rv.setTextViewText(
                R.id.tv_dash_window,
                if (w != null) "${h.label} · ${w.short} ${w.compact}" else h.label
            )
            var st = when {
                s.refreshing -> "刷新中…"
                s.notice != null -> s.notice
                s.err.isNotEmpty() -> "缓存"
                else -> "${QuotaFormat.clock(s.fetchedAt)} 更新"
            }
            if (h.pct != null && isLow(context, h.pct)) st = "⚠ 低余量"
            rv.setTextViewText(
                R.id.tv_dash_updated,
                withIndicator(context, appWidgetId, s.inst, st, includeName = false),
            )
        } else {
            rv.setTextViewText(R.id.tv_dash_percent, "—%")
            rv.setTextViewText(R.id.tv_dash_window, s.platformSummary)
            rv.setTextViewText(
                R.id.tv_dash_updated,
                withIndicator(
                    context, appWidgetId, s.inst,
                    when {
                        s.refreshing -> "刷新中…"
                        s.notice != null -> s.notice
                        s.inst == null -> "点击添加"
                        s.err.isNotEmpty() -> s.err.take(30)
                        else -> "正在获取…"
                    },
                    includeName = false,
                ),
            )
        }
        return rv
    }

    // ------------------------------------------------------------------
    // 4×1 横条
    // ------------------------------------------------------------------

    fun buildWide(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val s = single(context, appWidgetId, refreshing, notice)
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_wide)
        WidgetStyle.applyBackground(rv, context, R.id.wide_root)
        rv.setTextColor(R.id.tv_wide_percent, pal.text)
        rv.setTextColor(R.id.tv_wide_label, pal.muted)
        rv.setTextColor(R.id.tv_wide_hourly, pal.text)
        rv.setTextColor(R.id.tv_wide_weekly, pal.muted)
        rv.setTextColor(R.id.wide_countdown, pal.accent)
        rv.setTextColor(R.id.tv_wide_status, pal.muted)
        val now = System.currentTimeMillis()

        rv.setOnClickPendingIntent(R.id.wide_root, configPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.btn_wide_refresh, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)

        val p = s.primary
        val w = s.secondary
        if (p != null) {
            rv.setTextViewText(R.id.tv_wide_percent, p.compact)
            rv.setTextColor(R.id.tv_wide_percent, vmColor(context, p))
            rv.setTextViewText(R.id.tv_wide_label, p.label)
            if (p.pct != null && p.resetAt > 0L) {
                val base = SystemClock.elapsedRealtime() + (p.resetAt - now).coerceAtLeast(0L)
                rv.setChronometer(R.id.wide_countdown, base, "%s 后重置", true)
                rv.setChronometerCountDown(R.id.wide_countdown, true)
                rv.setViewVisibility(R.id.wide_countdown, View.VISIBLE)
            } else {
                rv.setViewVisibility(R.id.wide_countdown, View.GONE)
            }
        } else {
            rv.setTextViewText(R.id.tv_wide_percent, "—%")
            rv.setTextViewText(R.id.tv_wide_label, if (s.inst == null) "添加" else "…")
            rv.setViewVisibility(R.id.wide_countdown, View.GONE)
        }
        rv.setTextViewText(
            R.id.tv_wide_hourly,
            p?.let { "${it.short} ${it.compact}" } ?: "余量 —"
        )
        rv.setTextViewText(
            R.id.tv_wide_weekly,
            w?.let { "${it.short} ${it.compact}" } ?: ""
        )
        rv.setProgressBar(R.id.wide_bar_hourly, 100, p?.pct ?: 0, false)
        rv.setProgressBar(R.id.wide_bar_weekly, 100, w?.pct ?: 0, false)

        val low = p != null && p.pct != null && isLow(context, p.pct)
        var st = when {
            s.refreshing -> "刷新中…"
            s.notice != null -> s.notice
            p != null && s.err.isNotEmpty() -> "缓存"
            p != null -> "${QuotaFormat.clock(s.fetchedAt)} 更新"
            s.inst == null -> "未配置"
            else -> ""
        }
        if (low) st = "⚠ 低余量 · $st"
        rv.setTextViewText(
            R.id.tv_wide_status,
            withIndicator(context, appWidgetId, s.inst, st, includeName = true),
        )
        return rv
    }

    // ------------------------------------------------------------------
    // 4×2 中尺寸
    // ------------------------------------------------------------------

    fun buildMedium(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val s = single(context, appWidgetId, refreshing, notice)
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_medium)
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
        val now = System.currentTimeMillis()

        rv.setOnClickPendingIntent(R.id.med_root, configPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.btn_med_refresh, refreshPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.btn_med_refresh2, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)
        rv.setTextViewText(R.id.tv_med_title, s.inst?.name ?: s.platformName)

        val h = s.primary
        val w = s.secondary
        if (h != null) {
            rv.setTextViewText(R.id.tv_med_hero_percent, h.compact)
            rv.setTextColor(R.id.tv_med_hero_percent, vmColor(context, h))
            rv.setProgressBar(R.id.bar_med_hourly, 100, h.pct ?: 0, false)
            rv.setTextViewText(R.id.tv_med_hourly_amount, h.amount)
            rv.setTextViewText(R.id.tv_med_reset, h.reset)
        } else {
            rv.setTextViewText(R.id.tv_med_hero_percent, "—%")
            rv.setProgressBar(R.id.bar_med_hourly, 100, 0, false)
            rv.setTextViewText(R.id.tv_med_hourly_amount, "— / —")
            rv.setTextViewText(R.id.tv_med_reset, "")
        }
        rv.setTextViewText(
            R.id.tv_med_weekly_inline,
            w?.let { "${it.short} ${it.compact}" } ?: "次窗口 —"
        )
        rv.setTextViewText(
            R.id.tv_med_updated,
            withIndicator(
                context, appWidgetId, s.inst,
                "更新于 ${QuotaFormat.clock(s.fetchedAt)}",
                includeName = false,
            ),
        )

        val low = (h != null && h.pct != null && isLow(context, h.pct)) ||
            (w != null && w.pct != null && isLow(context, w.pct))
        var st = when {
            s.refreshing -> "刷新中…"
            s.notice != null -> s.notice
            h != null && s.err.isNotEmpty() -> "缓存"
            h != null -> "连接正常"
            s.inst == null -> "未配置"
            else -> "正在获取…"
        }
        if (low) st = "⚠ 低余量 $st".trim()
        rv.setTextViewText(R.id.tv_med_status, "${s.platformName} · $st")
        return rv
    }

    // ------------------------------------------------------------------
    // 4×3 大尺寸
    // ------------------------------------------------------------------

    fun buildLarge(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val s = single(context, appWidgetId, refreshing, notice)
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_large)
        WidgetStyle.applyBackground(rv, context, R.id.lg_root)
        rv.setTextColor(R.id.tv_lg_title, pal.text)
        rv.setTextColor(R.id.tv_lg_period, pal.muted)
        rv.setTextColor(R.id.tv_lg_meta, pal.good)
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
        val now = System.currentTimeMillis()

        rv.setOnClickPendingIntent(R.id.lg_root, configPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.btn_lg_refresh, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)
        rv.setTextViewText(R.id.tv_lg_title, s.inst?.name ?: s.platformName)

        val h = s.primary
        val w = s.secondary
        val mp = h?.pct
        rv.setImageViewBitmap(
            R.id.iv_lg_ring,
            ringBitmapLabeled(
                context,
                mp,
                (60 * context.resources.displayMetrics.density).toInt(),
                if (mp != null) "$mp%" else "—%",
            ),
        )
        rv.setTextViewText(
            R.id.tv_lg_total_label,
            when {
                mp == null && h == null -> "等待刷新"
                mp == null -> "余额展示"
                mp >= 60 -> "整体状态良好"
                mp >= 20 -> "整体状态一般"
                else -> "整体状态紧张"
            }
        )
        rv.setTextViewText(R.id.tv_lg_period, s.platformName)
        if (h != null) {
            rv.setTextViewText(R.id.tv_lg_hourly_percent, h.compact)
            rv.setTextColor(R.id.tv_lg_hourly_percent, vmColor(context, h))
            rv.setProgressBar(R.id.bar_lg_hourly, 100, h.pct ?: 0, false)
            rv.setTextViewText(R.id.tv_lg_hourly_amount, h.amount)
            rv.setTextViewText(R.id.tv_lg_hourly_reset, h.reset)
        } else {
            rv.setTextViewText(R.id.tv_lg_hourly_percent, "—%")
            rv.setProgressBar(R.id.bar_lg_hourly, 100, 0, false)
            rv.setTextViewText(R.id.tv_lg_hourly_amount, "— / —")
            rv.setTextViewText(R.id.tv_lg_hourly_reset, "")
        }
        if (w != null) {
            rv.setTextViewText(R.id.tv_lg_weekly_percent, w.compact)
            rv.setTextColor(R.id.tv_lg_weekly_percent, vmColor(context, w))
            rv.setProgressBar(R.id.bar_lg_weekly, 100, w.pct ?: 0, false)
            rv.setTextViewText(R.id.tv_lg_weekly_amount, w.amount)
            rv.setTextViewText(R.id.tv_lg_weekly_reset, w.reset)
        } else {
            rv.setTextViewText(R.id.tv_lg_weekly_percent, "—%")
            rv.setProgressBar(R.id.bar_lg_weekly, 100, 0, false)
            rv.setTextViewText(R.id.tv_lg_weekly_amount, "— / —")
            rv.setTextViewText(R.id.tv_lg_weekly_reset, "")
        }
        val st = when {
            s.refreshing -> "刷新中…"
            s.notice != null -> s.notice
            h != null && s.err.isNotEmpty() -> "缓存数据"
            h != null -> "本地连接正常"
            s.inst == null -> "点击添加监控实例"
            else -> "正在获取…"
        }
        rv.setTextViewText(
            R.id.tv_lg_meta,
            withIndicator(
                context, appWidgetId, s.inst,
                "● $st · ${QuotaFormat.clock(s.fetchedAt)}",
                includeName = false,
            ),
        )
        rv.setTextColor(R.id.tv_lg_meta, if (s.err.isNotEmpty() && h != null) pal.warn else pal.good)
        return rv
    }

    // ------------------------------------------------------------------
    // 位图工具（沿用旧实现）
    // ------------------------------------------------------------------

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

    /** 大板左侧的简约圆环：环形进度 + 圆心数字。 */
    private fun ringBitmapLabeled(
        context: Context, percent: Int?, sizePx: Int, text: String,
    ): Bitmap {
        val bmp = ringBitmap(context, percent, sizePx)
        val canvas = Canvas(bmp)
        val pal = WidgetStyle.palette(context)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = sizePx * 0.26f
            isFakeBoldText = true
            color = if (percent == null) pal.muted else statusColor(context, percent.coerceIn(0, 100))
        }
        val baseline = sizePx / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(text, sizePx / 2f, baseline, paint)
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

    private fun cyclePendingIntent(context: Context, appWidgetId: Int, delta: Int): PendingIntent {
        val intent = Intent(context, QuotaWidgetProvider::class.java).apply {
            action = QuotaWidgetProvider.ACTION_CYCLE_PAGE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(QuotaWidgetProvider.EXTRA_DELTA, delta)
        }
        val code = 3000 + appWidgetId * 2 + if (delta > 0) 1 else 0
        return PendingIntent.getBroadcast(
            context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

object WidgetUpdater {
    /** 只刷新一个 widget，并按它的 provider 规格渲染（用于翻页后的定向更新）。 */
    fun updateOne(context: Context, appWidgetId: Int) {
        val mgr = AppWidgetManager.getInstance(context)
        val info = mgr.getAppWidgetInfo(appWidgetId) ?: return
        val rv = when (info.provider.className) {
            QuotaWidgetProvider::class.java.name -> WidgetRenderer.buildDetailed(context, appWidgetId)
            QuotaWidgetSmallProvider::class.java.name -> WidgetRenderer.buildSmall(context, appWidgetId)
            QuotaWidgetDashboardProvider::class.java.name -> WidgetRenderer.buildDashboard(context, appWidgetId)
            QuotaWidgetWideProvider::class.java.name -> WidgetRenderer.buildWide(context, appWidgetId)
            QuotaWidgetMediumProvider::class.java.name -> WidgetRenderer.buildMedium(context, appWidgetId)
            QuotaWidgetLargeProvider::class.java.name -> WidgetRenderer.buildLarge(context, appWidgetId)
            else -> return
        }
        mgr.updateAppWidget(appWidgetId, rv)
    }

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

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
import com.glmquota.widget.data.WidgetBindingEntity

/**
 * 六种规格（2×1 详细 / 1×1 圆环 / 2×2 仪表盘 / 4×1 横条 / 4×2 中尺寸 / 4×3 大尺寸）的 RemoteViews 渲染。
 *
 * v12 起所有渲染通过 appWidgetId 读取 WidgetBinding：
 * - SINGLE：渲染绑定的单个监控实例。
 * - OVERVIEW：按组件规格渲染汇总（大板纵向卡 / 横条迷你卡 / 小格单行紧凑条目）。
 * 不再通过全局 sourceId / 全局 snapshot 读取数据。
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

    private fun isOverview(context: Context, appWidgetId: Int): Boolean =
        bindingOf(context, appWidgetId)?.mode == WidgetBindingEntity.MODE_OVERVIEW

    /** SINGLE 实例 id 列表；无绑定时回退到第一个启用实例（保持旧体验）。 */
    private fun instanceIds(context: Context, appWidgetId: Int): List<String> =
        bindingOf(context, appWidgetId)?.ids()
            ?: MonitorRepository.enabledMonitors(context).firstOrNull()?.let { listOf(it.id) }
            ?: emptyList()

    /** 绑定（或回退）的实例列表，过滤已删除实例。 */
    private fun boundMonitors(context: Context, appWidgetId: Int): List<MonitorInstanceEntity> =
        instanceIds(context, appWidgetId).mapNotNull { MonitorRepository.monitor(context, it) }

    // ------------------------------------------------------------------
    // v13 卡片分页：单实例=逐实例翻页；总览=每页 4 张。翻页入口是卡片底部
    // 左右两块透明点击区（nav_prev / nav_next），可见提示只有状态行里的
    // 极淡页码点「● ○ ○」，不占用任何额外空间。
    // ------------------------------------------------------------------

    /** 页总数：单实例模式=绑定实例数；总览模式=按形态的每页张数分页。 */
    internal fun pageCount(context: Context, appWidgetId: Int): Int =
        if (isOverview(context, appWidgetId)) {
            val per = overviewVariant(context, appWidgetId).pageSize
            ((boundMonitors(context, appWidgetId).size + per - 1) / per).coerceAtLeast(1)
        } else {
            boundMonitors(context, appWidgetId).size.coerceAtLeast(1)
        }

    internal fun pageIndex(context: Context, appWidgetId: Int): Int =
        QuotaStore.pageIndex(context, appWidgetId).coerceIn(0, pageCount(context, appWidgetId) - 1)

    /** 极淡页码点「● ○ ○」；仅多页时返回，超过 8 页退化为「2/10」。 */
    internal fun pagerText(context: Context, appWidgetId: Int): String {
        val n = pageCount(context, appWidgetId)
        if (n <= 1) return ""
        val i = pageIndex(context, appWidgetId)
        if (n > 8) return "${i + 1}/$n"
        val sb = StringBuilder()
        for (k in 0 until n) {
            sb.append(if (k == i) "●" else "○")
            if (k < n - 1) sb.append(" ")
        }
        return sb.toString()
    }

    private fun withPager(pager: String, status: String): String =
        if (pager.isEmpty()) status else "$pager · $status"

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
        val inst = boundMonitors(context, appWidgetId)
            .getOrNull(pageIndex(context, appWidgetId))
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
    // OVERVIEW：多实例汇总，按组件规格分三种形态
    //   STACKED      4×2 / 4×3：纵向大卡列表（每页 4）
    //   CHIPS        4×1：横向迷你卡（每页 4）
    //   COMPACT*     1×1 / 2×1 / 2×2：单行紧凑条目（每页 2/3，小格隐藏标题）
    // ------------------------------------------------------------------

    private enum class OverviewVariant(val pageSize: Int) {
        COMPACT_SMALL(2), COMPACT(2), COMPACT_TALL(3), CHIPS(4), STACKED(4)
    }

    private fun overviewVariant(context: Context, appWidgetId: Int): OverviewVariant = when (
        AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)?.provider?.className
    ) {
        QuotaWidgetSmallProvider::class.java.name -> OverviewVariant.COMPACT_SMALL
        QuotaWidgetProvider::class.java.name -> OverviewVariant.COMPACT
        QuotaWidgetDashboardProvider::class.java.name -> OverviewVariant.COMPACT_TALL
        QuotaWidgetWideProvider::class.java.name -> OverviewVariant.CHIPS
        else -> OverviewVariant.STACKED
    }

    private data class OverviewItem(
        val name: String,
        val ok: Boolean,
        val color: Int,
        val value: String,
        val sub: String,
    )

    private fun overviewItems(context: Context, appWidgetId: Int): List<OverviewItem> {
        val pal = WidgetStyle.palette(context)
        return instanceIds(context, appWidgetId)
            .mapNotNull { MonitorRepository.monitor(context, it) }
            .map { inst ->
                val status = MonitorRepository.status(context, inst.id)
                val running = status?.phase == MonitorStatusEntity.PHASE_RUNNING
                val failed = status?.phase == MonitorStatusEntity.PHASE_FAIL
                val snap = MonitorRepository.snapshot(context, inst.id)
                val primary = snap?.primary()
                val second = snap?.second()
                val pct = if (primary?.type == MetricType.AMOUNT) null else primary?.remainingPercent?.toInt()
                val low = pct != null && isLow(context, pct)
                val ok = inst.enabled && !running && !failed
                val color = when {
                    running -> pal.accent
                    failed -> pal.error
                    !inst.enabled -> pal.muted
                    low -> pal.warn
                    else -> pal.good
                }
                val value = when {
                    running -> "…"
                    !inst.enabled -> "—"
                    pct != null -> "$pct%"
                    primary != null -> QuotaFormat.moneyCompact(primary.currentValue)
                    else -> "—"
                }
                val sub = when {
                    running -> "刷新中…"
                    !inst.enabled -> "已停用"
                    failed -> (status?.lastError ?: "").ifBlank { "刷新失败" }.take(20)
                    second != null ->
                        if (second.type == MetricType.AMOUNT) QuotaFormat.moneyCompact(second.currentValue)
                        else second.label + " " + (second.remainingPercent?.toInt()?.toString() ?: "") + "%"
                    else -> ""
                }
                OverviewItem(inst.name, ok, color, value, sub)
            }
    }

    private fun placeholderItem(context: Context): OverviewItem {
        val pal = WidgetStyle.palette(context)
        return OverviewItem("点击添加监控实例", ok = false, color = pal.muted, value = "—", sub = "")
    }

    private fun buildOverview(
        context: Context,
        appWidgetId: Int,
        showRefreshing: Boolean,
        showNotice: String?,
    ): RemoteViews {
        val items = overviewItems(context, appWidgetId)
        val count = withPager(
            pagerText(context, appWidgetId),
            when {
                showRefreshing -> "刷新中…"
                showNotice != null -> showNotice
                items.isEmpty() -> "点击添加"
                else -> "${items.count { it.ok }}/${items.size} 正常"
            },
        )
        val variant = overviewVariant(context, appWidgetId)
        return when (variant) {
            OverviewVariant.CHIPS -> overviewChips(context, appWidgetId, items, count)
            OverviewVariant.STACKED -> overviewStacked(context, appWidgetId, items, count)
            else -> overviewCompact(context, appWidgetId, items, count, variant)
        }
    }

    /** 紧凑形态：一行一条（状态点 + 名称 + 主值，值按状态着色），小格隐藏标题行。 */
    private fun overviewCompact(
        context: Context,
        appWidgetId: Int,
        items: List<OverviewItem>,
        count: String,
        variant: OverviewVariant,
    ): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_overview_compact)
        WidgetStyle.applyBackground(rv, context, R.id.oc_root)
        rv.setOnClickPendingIntent(R.id.oc_root, configPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)
        rv.setTextColor(R.id.tv_oc_title, pal.muted)
        rv.setTextColor(R.id.tv_oc_count, pal.muted)
        if (variant == OverviewVariant.COMPACT_SMALL) {
            rv.setViewVisibility(R.id.tv_oc_title, View.GONE)
        } else {
            rv.setTextViewText(R.id.tv_oc_title, "监控概览")
        }
        rv.setTextViewText(R.id.tv_oc_count, count)
        rv.removeAllViews(R.id.oc_rows)
        val page = items.ifEmpty { listOf(placeholderItem(context)) }
            .chunked(variant.pageSize).getOrNull(pageIndex(context, appWidgetId))
            ?: items.take(variant.pageSize)
        for (item in page.ifEmpty { listOf(placeholderItem(context)) }) {
            val row = RemoteViews(context.packageName, R.layout.widget_overview_row)
            row.setInt(R.id.or_dot, "setBackgroundColor", item.color)
            row.setTextViewText(R.id.or_name, item.name)
            row.setTextColor(R.id.or_name, pal.text)
            row.setTextViewText(R.id.or_value, item.value)
            row.setTextColor(R.id.or_value, item.color)
            rv.addView(R.id.oc_rows, row)
        }
        return rv
    }

    /** 横条形态：一行最多 4 张迷你卡。 */
    private fun overviewChips(
        context: Context,
        appWidgetId: Int,
        items: List<OverviewItem>,
        count: String,
    ): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_overview_wide)
        WidgetStyle.applyBackground(rv, context, R.id.ow_root)
        rv.setOnClickPendingIntent(R.id.ow_root, configPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)
        rv.setTextColor(R.id.tv_ow_title, pal.muted)
        rv.setTextColor(R.id.tv_ow_count, pal.muted)
        rv.setTextViewText(R.id.tv_ow_title, "监控概览")
        rv.setTextViewText(R.id.tv_ow_count, count)
        rv.removeAllViews(R.id.ow_rows)
        val chipBg = if (WidgetStyle.isDark(context)) R.drawable.widget_card_bg_dark
        else R.drawable.widget_card_bg_light
        val page = items.ifEmpty { listOf(placeholderItem(context)) }
            .chunked(4).getOrNull(pageIndex(context, appWidgetId))
            ?: items.take(4)
        for (item in page.ifEmpty { listOf(placeholderItem(context)) }) {
            val chip = RemoteViews(context.packageName, R.layout.widget_overview_chip)
            chip.setInt(R.id.ow_chip, "setBackgroundResource", chipBg)
            chip.setInt(R.id.ow_dot, "setBackgroundColor", item.color)
            chip.setTextViewText(R.id.ow_name, item.name)
            chip.setTextColor(R.id.ow_name, pal.text)
            chip.setTextViewText(R.id.ow_value, item.value)
            chip.setTextColor(R.id.ow_value, pal.value)
            chip.setTextViewText(R.id.ow_sub, item.sub)
            chip.setTextColor(R.id.ow_sub, pal.foot)
            rv.addView(R.id.ow_rows, chip)
        }
        return rv
    }

    /** 纵向大卡形态（4×2 / 4×3，每页 4 张）。 */
    private fun overviewStacked(
        context: Context,
        appWidgetId: Int,
        items: List<OverviewItem>,
        count: String,
    ): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_overview_list)
        WidgetStyle.applyBackground(rv, context, R.id.overview_root)
        rv.setOnClickPendingIntent(R.id.overview_root, configPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)
        rv.setTextViewText(R.id.tv_overview_title, "监控概览")
        rv.setTextColor(R.id.tv_overview_title, pal.muted)
        rv.setTextColor(R.id.tv_overview_count, pal.muted)
        rv.setTextViewText(R.id.tv_overview_count, count)
        rv.removeAllViews(R.id.overview_rows)
        val cardBg = if (WidgetStyle.isDark(context)) R.drawable.widget_card_bg_dark
        else R.drawable.widget_card_bg_light
        val page = items.ifEmpty { listOf(placeholderItem(context)) }
            .chunked(4).getOrNull(pageIndex(context, appWidgetId))
            ?: items.take(4)
        for (item in page.ifEmpty { listOf(placeholderItem(context)) }) {
            val card = RemoteViews(context.packageName, R.layout.widget_overview_card)
            card.setInt(R.id.ov_card, "setBackgroundResource", cardBg)
            card.setInt(R.id.ov_dot, "setBackgroundColor", item.color)
            card.setTextViewText(R.id.ov_name, item.name)
            card.setTextColor(R.id.ov_name, pal.text)
            card.setTextViewText(R.id.ov_value, item.value)
            card.setTextColor(R.id.ov_value, pal.value)
            card.setTextViewText(R.id.ov_sub, item.sub)
            card.setTextColor(R.id.ov_sub, pal.foot)
            rv.addView(R.id.overview_rows, card)
        }
        return rv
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
        if (isOverview(context, appWidgetId)) {
            return buildOverview(context, appWidgetId, refreshing, notice)
        }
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
        status = withPager(pagerText(context, appWidgetId), status)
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
        if (isOverview(context, appWidgetId)) {
            return buildOverview(context, appWidgetId, refreshing, notice)
        }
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
        val pages = pageCount(context, appWidgetId)
        if (pages > 1) label += " ${pageIndex(context, appWidgetId) + 1}/$pages"
        rv.setTextViewText(R.id.tv_small_label, label)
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
        if (isOverview(context, appWidgetId)) {
            return buildOverview(context, appWidgetId, refreshing, notice)
        }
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
            rv.setTextViewText(R.id.tv_dash_updated, withPager(pagerText(context, appWidgetId), st))
        } else {
            rv.setTextViewText(R.id.tv_dash_percent, "—%")
            rv.setTextViewText(R.id.tv_dash_window, s.platformSummary)
            rv.setTextViewText(
                R.id.tv_dash_updated,
                withPager(
                    pagerText(context, appWidgetId),
                    when {
                        s.refreshing -> "刷新中…"
                        s.notice != null -> s.notice
                        s.inst == null -> "点击添加"
                        s.err.isNotEmpty() -> s.err.take(30)
                        else -> "正在获取…"
                    },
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
        if (isOverview(context, appWidgetId)) {
            return buildOverview(context, appWidgetId, refreshing, notice)
        }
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
        rv.setTextViewText(R.id.tv_wide_status, withPager(pagerText(context, appWidgetId), st))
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
        if (isOverview(context, appWidgetId)) {
            return buildOverview(context, appWidgetId, refreshing, notice)
        }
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
            withPager(pagerText(context, appWidgetId), "更新于 ${QuotaFormat.clock(s.fetchedAt)}"),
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
        if (isOverview(context, appWidgetId)) {
            return buildOverview(context, appWidgetId, refreshing, notice)
        }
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
            withPager(pagerText(context, appWidgetId), "● $st · ${QuotaFormat.clock(s.fetchedAt)}"),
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

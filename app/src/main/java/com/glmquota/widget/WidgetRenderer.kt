package com.glmquota.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorInstanceEntity
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.TrendMath

/**
 * 五种规格（2×1 详细 / 1×1 圆环 / 2×2 仪表盘 / 4×1 横条 / 4×2 大尺寸）的 RemoteViews 渲染。
 * 同一规格内按主指标类型自动选版式：窗口型（百分比）→ 余量模式；余额型（AMOUNT）→ 计费模式
 * （金额 / 今日消耗 / 约 N 天 / 预警线；不出现 %、圆环、进度条、倒计时）。
 *
 * v14 多实例轮播：所有规格一律复用单实例完整卡片逻辑，一个组件每页只展示
 * 一个监控实例，多实例按页循环切换（不缩小字号、不压缩卡片、不用汇总列表）。
 * 渲染入口按 appWidgetId 读取 WidgetBinding 的 monitorId 列表，逐页取本地
 * 快照渲染；不读全局 sourceId / 全局 snapshot，翻页不触发网络请求。
 */
object WidgetRenderer {

    /** 实例无 lowThreshold（旧数据缺省）时的兜底值；§4.5 全局阈值已删除。 */
    const val DEFAULT_LOW_THRESHOLD = 20

    // ------------------------------------------------------------------
    // 基础工具（沿用旧视觉系统）
    // ------------------------------------------------------------------

    /** 状态色按实例阈值（§5.2）；实例缺省阈值时兜底 20。 */
    private fun statusColor(context: Context, pct: Int, threshold: Int): Int = when {
        pct <= 10 -> WidgetStyle.palette(context).error
        pct <= threshold -> WidgetStyle.palette(context).warn
        pct >= 60 -> WidgetStyle.palette(context).good
        else -> WidgetStyle.palette(context).progress
    }

    private fun isLow(context: Context, pct: Int, threshold: Int): Boolean = pct <= threshold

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
        val amountValue: Double,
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
            resetAt = m.resetAt.toLong(), isBalance = balance, amountValue = m.currentValue,
        )
    }

    /** 指标色：百分比走 statusColor(pct, 实例阈值)；余额型按 金额 vs 阈值(元) 六态映射（低于阈值红、低于 1.5× 琥珀）。 */
    private fun vmColor(context: Context, vm: MetricVM?, threshold: Int): Int {
        val pal = WidgetStyle.palette(context)
        return when {
            vm == null -> pal.muted
            vm.pct != null -> statusColor(context, vm.pct, threshold)
            threshold <= 0 -> pal.text
            vm.amountValue <= threshold -> pal.error
            vm.amountValue <= threshold * 1.5 -> pal.warn
            else -> pal.text
        }
    }

    /** 低量判定：百分比 vs 阈值(%)，或余额 vs 阈值(元)。 */
    private fun vmLow(context: Context, vm: MetricVM?, threshold: Int): Boolean = when {
        vm == null -> false
        vm.pct != null -> isLow(context, vm.pct, threshold)
        threshold > 0 -> vm.amountValue <= threshold
        else -> false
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
        WidgetPrefs.pageIndex(context, appWidgetId).coerceIn(0, pageCount(context, appWidgetId) - 1)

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
        val threshold: Int,
        val primary: MetricVM?,
        val secondary: MetricVM?,
        val status: MonitorStatusEntity?,
        val err: String,
        val refreshing: Boolean,
        val notice: String?,
        val fetchedAt: Long,
        val platformName: String,
        val platformSummary: String,
        val burnLine: String?,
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
        val threshold = inst?.lowThreshold ?: DEFAULT_LOW_THRESHOLD
        val burnLine = burnLineOf(context, inst, threshold, now)
        return Single(
            inst = inst,
            threshold = threshold,
            primary = metricVM(metrics.getOrNull(0), now),
            secondary = metricVM(metrics.getOrNull(1), now),
            status = status,
            err = status?.lastError ?: "",
            refreshing = showRefreshing || status?.phase == MonitorStatusEntity.PHASE_RUNNING,
            notice = showNotice,
            fetchedAt = snap?.fetchedAt ?: 0L,
            platformName = source?.displayName() ?: "未配置",
            platformSummary = source?.summary() ?: "点击添加监控实例",
            burnLine = burnLine,
        )
    }

    /** 余额型燃尽行「今日 −¥x · 约 N 天」；无样本或非余额型 → null。 */
    private fun burnLineOf(
        context: Context,
        inst: MonitorInstanceEntity?,
        threshold: Int,
        now: Long,
    ): String? {
        val balance = balanceOf(context, inst) ?: return null
        val burn = balanceBurn(context, inst, now) ?: return null
        val left = burn.daysLeft(balance, threshold.toDouble())
        val today = burn.todaySpend?.let { "今日 −${QuotaFormat.moneyYuan(it)}" }
        return listOfNotNull(today, left?.let { TrendMath.daysLabel(it) })
            .joinToString(" · ").ifEmpty { null }
    }

    /** 余额型主指标当前值；非余额型 / 无快照 → null。 */
    private fun balanceOf(context: Context, inst: MonitorInstanceEntity?): Double? {
        val primary = MonitorRepository.snapshot(context, inst?.id ?: return null)
            ?.metrics()?.firstOrNull() ?: return null
        if (primary.type != MetricType.AMOUNT) return null
        return primary.currentValue
    }

    /** 余额型 7 天燃尽数学（Burn 内含 spark 序列）；样本 < 2 或非余额型 → null。 */
    private fun balanceBurn(context: Context, inst: MonitorInstanceEntity?, now: Long): TrendMath.Burn? {
        if (balanceOf(context, inst) == null) return null
        val samples = MonitorRepository.trendOf(context, inst!!.id, now - TrendMath.DAY_MS * 7)
            .mapNotNull { e -> e.value?.let { TrendMath.Sample(e.time, it) } }
        if (samples.size < 2) return null
        return TrendMath.burn(samples, now)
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
        if (s.primary?.isBalance == true) return buildBillingDetail(context, appWidgetId, s)
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_detail)
        WidgetStyle.applyBackground(rv, context, R.id.widget_root)
        rv.setTextColor(R.id.tv_remaining, pal.text)
        rv.setTextColor(R.id.tv_reset, pal.accent)
        rv.setTextColor(R.id.tv_weekly, pal.muted)
        rv.setTextColor(R.id.tv_error, pal.error)

        rv.setOnClickPendingIntent(R.id.widget_root, mainPendingIntent(context, appWidgetId, s.inst))
        rv.setOnClickPendingIntent(R.id.btn_refresh, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)

        val p = s.primary
        if (p != null) {
            rv.setTextViewText(R.id.tv_percent, p.compact)
            rv.setTextColor(R.id.tv_percent, vmColor(context, p, s.threshold))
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

        val low = vmLow(context, p, s.threshold)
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
        if (s.primary?.isBalance == true) return buildBillingSmall(context, appWidgetId, s)
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_small)
        WidgetStyle.applyBackground(rv, context, R.id.widget_small_root)
        rv.setTextColor(R.id.tv_small_percent, pal.text)
        rv.setTextColor(R.id.tv_small_label, pal.muted)
        val p = s.primary
        // 百分比型 / 无数据：圆环版式
        val density = context.resources.displayMetrics.density
        val px = (128 * density).toInt().coerceIn(128, 384)
        rv.setImageViewBitmap(R.id.small_ring, ringBitmap(context, p?.pct, px, s.threshold))
        rv.setTextViewText(R.id.tv_small_percent, p?.compact ?: "—%")
        rv.setTextViewTextSize(R.id.tv_small_percent, TypedValue.COMPLEX_UNIT_SP, 20f)
        rv.setTextColor(R.id.tv_small_percent, vmColor(context, s.primary, s.threshold))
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
        rv.setOnClickPendingIntent(R.id.widget_small_root, mainPendingIntent(context, appWidgetId, s.inst))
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
        // M5/R6：多实例（>1）切四格版式，每格一个实例，点击直达详情
        val all = boundMonitors(context, appWidgetId)
        if (all.size > 1) return buildDashboardGrid(context, appWidgetId, all, refreshing, notice)
        val s = single(context, appWidgetId, refreshing, notice)
        // M5/R7：单实例余额型切专用卡（大金额 + 面积图 + 四格指标带）
        if (s.primary?.isBalance == true) {
            return buildBalanceDash(context, appWidgetId, s)
        }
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

        rv.setOnClickPendingIntent(R.id.dash_root, mainPendingIntent(context, appWidgetId, s.inst))
        rv.setOnClickPendingIntent(R.id.tv_dash_period, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)
        rv.setImageViewBitmap(R.id.dash_ring, ringBitmap(context, h?.pct, ringPx, s.threshold))
        rv.setTextViewText(R.id.tv_dash_title, s.inst?.name ?: s.platformName)

        if (h != null) {
            rv.setTextViewText(R.id.tv_dash_percent, h.compact)
            rv.setTextColor(R.id.tv_dash_percent, vmColor(context, h, s.threshold))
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
            if (vmLow(context, h, s.threshold)) st = "⚠ 低余量"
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
        if (s.primary?.isBalance == true) return buildBillingWide(context, appWidgetId, s)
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

        rv.setOnClickPendingIntent(R.id.wide_root, mainPendingIntent(context, appWidgetId, s.inst))
        rv.setOnClickPendingIntent(R.id.btn_wide_refresh, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)

        val p = s.primary
        val w = s.secondary
        if (p != null) {
            rv.setTextViewText(R.id.tv_wide_percent, p.compact)
            rv.setTextColor(R.id.tv_wide_percent, vmColor(context, p, s.threshold))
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
            s.burnLine ?: w?.let { "${it.short} ${it.compact}" } ?: ""
        )
        // 余额型没有百分比语义：进度条隐藏（§5.1），第一行改画 7 天迷你 sparkline
        val balancePrimary = p != null && p.isBalance
        rv.setViewVisibility(
            R.id.wide_bar_hourly,
            if (!balancePrimary && p?.pct != null) View.VISIBLE else View.GONE
        )
        rv.setViewVisibility(R.id.wide_bar_weekly, if (w?.pct != null) View.VISIBLE else View.GONE)
        val wideSparkBmp =
            if (balancePrimary) sparkBitmap(context, balanceBurn(context, s.inst, now)?.spark ?: emptyList(), 120, 12, withFill = false)
            else null
        if (wideSparkBmp != null) {
            rv.setImageViewBitmap(R.id.wide_spark, wideSparkBmp)
            rv.setViewVisibility(R.id.wide_spark, View.VISIBLE)
        } else {
            rv.setViewVisibility(R.id.wide_spark, View.GONE)
        }

        val low = vmLow(context, p, s.threshold)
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
    // 4×3 大尺寸
    // ------------------------------------------------------------------

    fun buildLarge(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val s = single(context, appWidgetId, refreshing, notice)
        if (s.primary?.isBalance == true) return buildBillingLarge(context, appWidgetId, s)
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

        rv.setOnClickPendingIntent(R.id.lg_root, mainPendingIntent(context, appWidgetId, s.inst))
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
                s.threshold,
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
            rv.setTextColor(R.id.tv_lg_hourly_percent, vmColor(context, h, s.threshold))
            rv.setProgressBar(R.id.bar_lg_hourly, 100, h.pct ?: 0, false)
            rv.setViewVisibility(R.id.bar_lg_hourly, if (h.pct != null) View.VISIBLE else View.GONE)
            rv.setTextViewText(R.id.tv_lg_hourly_amount, h.amount)
            rv.setTextViewText(R.id.tv_lg_hourly_reset, h.reset)
        } else {
            rv.setTextViewText(R.id.tv_lg_hourly_percent, "—%")
            rv.setProgressBar(R.id.bar_lg_hourly, 100, 0, false)
            rv.setViewVisibility(R.id.bar_lg_hourly, View.GONE)
            rv.setTextViewText(R.id.tv_lg_hourly_amount, "— / —")
            rv.setTextViewText(R.id.tv_lg_hourly_reset, "")
        }
        if (w != null) {
            rv.setTextViewText(R.id.tv_lg_weekly_percent, w.compact)
            rv.setTextColor(R.id.tv_lg_weekly_percent, vmColor(context, w, s.threshold))
            rv.setProgressBar(R.id.bar_lg_weekly, 100, w.pct ?: 0, false)
            rv.setViewVisibility(R.id.bar_lg_weekly, if (w.pct != null) View.VISIBLE else View.GONE)
            rv.setTextViewText(R.id.tv_lg_weekly_amount, w.amount)
            rv.setTextViewText(R.id.tv_lg_weekly_reset, w.reset)
        } else {
            rv.setTextViewText(R.id.tv_lg_weekly_percent, "—%")
            rv.setProgressBar(R.id.bar_lg_weekly, 100, 0, false)
            rv.setViewVisibility(R.id.bar_lg_weekly, View.GONE)
            rv.setTextViewText(R.id.tv_lg_weekly_amount, "— / —")
            rv.setTextViewText(R.id.tv_lg_weekly_reset, "")
        }
        val burnSuffix = s.burnLine?.let { " · $it" } ?: ""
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
                "● $st$burnSuffix · ${QuotaFormat.clock(s.fetchedAt)}",
                includeName = false,
            ),
        )
        rv.setTextColor(R.id.tv_lg_meta, if (s.err.isNotEmpty() && h != null) pal.warn else pal.good)
        return rv
    }

    // ------------------------------------------------------------------
    // M5/R6：2×2 四格多实例版式
    // ------------------------------------------------------------------

    /** 每格一个实例（名称 / 数值 / 状态行），点击直达该实例详情；不足 4 个时余格为「空位」。 */
    private fun buildDashboardGrid(
        context: Context,
        appWidgetId: Int,
        insts: List<MonitorInstanceEntity>,
        refreshing: Boolean,
        notice: String?,
    ): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_dashboard_grid)
        WidgetStyle.applyBackground(rv, context, R.id.dg_root)
        val cells = intArrayOf(R.id.dg_cell1, R.id.dg_cell2, R.id.dg_cell3, R.id.dg_cell4)
        val names = intArrayOf(R.id.dg_name1, R.id.dg_name2, R.id.dg_name3, R.id.dg_name4)
        val values = intArrayOf(R.id.dg_value1, R.id.dg_value2, R.id.dg_value3, R.id.dg_value4)
        val statuses = intArrayOf(R.id.dg_status1, R.id.dg_status2, R.id.dg_status3, R.id.dg_status4)
        val now = System.currentTimeMillis()
        for (i in 0..3) {
            val inst = insts.getOrNull(i)
            if (inst == null) {
                rv.setTextViewText(names[i], "空位")
                rv.setTextViewText(values[i], "＋")
                rv.setTextColor(values[i], pal.muted)
                rv.setTextViewText(statuses[i], "点击添加实例")
                rv.setTextColor(statuses[i], pal.muted)
                rv.setOnClickPendingIntent(cells[i], configPendingIntent(context, appWidgetId))
                continue
            }
            val threshold = inst.lowThreshold
            val snap = MonitorRepository.snapshot(context, inst.id)
            val status = MonitorRepository.status(context, inst.id)
            val vm = metricVM(snap?.metrics()?.firstOrNull(), now)
            rv.setTextViewText(names[i], inst.name.ifBlank { "实例" })
            if (vm != null) {
                rv.setTextViewText(values[i], vm.compact)
                rv.setTextColor(values[i], vmColor(context, vm, threshold))
            } else {
                rv.setTextViewText(values[i], "—")
                rv.setTextColor(values[i], pal.muted)
            }
            val low = vmLow(context, vm, threshold)
            var st = when {
                refreshing || status?.phase == MonitorStatusEntity.PHASE_RUNNING -> "刷新中…"
                notice != null -> notice
                vm != null && !status?.lastError.isNullOrEmpty() -> "缓存"
                vm != null -> "● ${QuotaFormat.clock(snap?.fetchedAt ?: 0L)}"
                else -> "等待刷新"
            }
            if (low) st = "⚠ 低余量 · $st"
            rv.setTextViewText(statuses[i], st)
            rv.setTextColor(statuses[i], if (low) pal.warn else pal.foot)
            rv.setOnClickPendingIntent(cells[i], detailPendingIntent(context, appWidgetId, inst.id))
        }
        return rv
    }

    // ------------------------------------------------------------------
    // M5/R7：2×2 单实例余额型专用卡
    // ------------------------------------------------------------------

    /** 大金额 + 7 天面积图 + 四格指标带（预警线 / 距预警 / 今日 / 可用）。 */
    private fun buildBalanceDash(context: Context, appWidgetId: Int, s: Single): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_balance_dash)
        WidgetStyle.applyBackground(rv, context, R.id.bd_root)
        rv.setTextColor(R.id.tv_bd_name, pal.text)
        rv.setTextColor(R.id.tv_bd_period, pal.muted)
        val now = System.currentTimeMillis()
        val p = s.primary
        val threshold = s.threshold

        rv.setOnClickPendingIntent(R.id.bd_root, mainPendingIntent(context, appWidgetId, s.inst))
        rv.setOnClickPendingIntent(R.id.tv_bd_period, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)
        rv.setTextViewText(R.id.tv_bd_name, s.inst?.name ?: s.platformName)

        val burn = balanceBurn(context, s.inst, now)
        if (p != null) {
            rv.setTextViewText(R.id.tv_bd_amount, QuotaFormat.moneyCompact(p.amountValue))
            rv.setTextColor(R.id.tv_bd_amount, vmColor(context, p, threshold))
        } else {
            rv.setTextViewText(R.id.tv_bd_amount, "—")
            rv.setTextColor(R.id.tv_bd_amount, pal.muted)
        }
        val sparkBmp = burn?.let {
            sparkBitmap(context, it.spark, 240, 34, withFill = true, spanEnd = now)
        }
        if (sparkBmp != null) {
            rv.setImageViewBitmap(R.id.iv_bd_spark, sparkBmp)
            rv.setViewVisibility(R.id.iv_bd_spark, View.VISIBLE)
        } else {
            rv.setViewVisibility(R.id.iv_bd_spark, View.GONE)
        }

        val balance = p?.amountValue
        rv.setTextViewText(R.id.tv_bd_warn_v, QuotaFormat.moneyYuan(threshold.toDouble()))
        rv.setTextViewText(
            R.id.tv_bd_gap_v,
            balance?.let { QuotaFormat.moneyYuan((it - threshold).coerceAtLeast(0.0)) } ?: "—"
        )
        rv.setTextViewText(
            R.id.tv_bd_today_v,
            burn?.todaySpend?.let { "−" + QuotaFormat.moneyYuan(it) } ?: "—"
        )
        rv.setTextViewText(
            R.id.tv_bd_days_v,
            if (balance != null && burn != null) {
                burn.daysLeft(balance, threshold.toDouble())?.let { TrendMath.daysLabel(it) } ?: "—"
            } else "—"
        )

        val low = vmLow(context, p, threshold)
        val st = when {
            s.refreshing -> "刷新中…"
            s.notice != null -> s.notice
            p != null && s.err.isNotEmpty() -> "缓存"
            p != null -> "${QuotaFormat.clock(s.fetchedAt)} 更新"
            s.inst == null -> "未配置"
            else -> ""
        }
        rv.setTextViewText(
            R.id.tv_bd_status,
            withIndicator(context, appWidgetId, s.inst, if (low) "⚠ 低余量 · $st" else st, includeName = false)
        )
        rv.setTextColor(R.id.tv_bd_status, if (low) pal.warn else pal.foot)
        return rv
    }

    // ------------------------------------------------------------------
    // 计费模式（余额型）专用版式：1×1 / 2×1 / 4×1 / 4×2 大
    // 计费语义只谈钱：金额 / 今日消耗 / 约 N 天 / 预警线；
    // 不出现 %、圆环、进度条、倒计时。
    // ------------------------------------------------------------------

    /** 计费 1×1：大金额 + 约 N 天（无圆环、无百分比）。 */
    private fun buildBillingSmall(context: Context, appWidgetId: Int, s: Single): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_billing_small)
        WidgetStyle.applyBackground(rv, context, R.id.bill_small_root)
        rv.setTextColor(R.id.tv_bill_small_amount, vmColor(context, s.primary, s.threshold))
        rv.setTextColor(R.id.tv_bill_small_days, pal.muted)
        val p = s.primary
        val now = System.currentTimeMillis()
        val burn = balanceBurn(context, s.inst, now)
        val days = if (p != null) {
            burn?.daysLeft(p.amountValue, s.threshold.toDouble())?.let { TrendMath.daysLabel(it) }
        } else null
        rv.setTextViewText(
            R.id.tv_bill_small_amount,
            p?.let { QuotaFormat.moneyCompact(it.amountValue) } ?: "—"
        )
        var label = when {
            s.refreshing -> "刷新中…"
            s.notice != null -> s.notice
            p == null -> if (s.inst == null) "添加" else "…"
            s.err.isNotEmpty() -> "缓存"
            days != null -> days
            else -> "余额"
        }
        if (pageCount(context, appWidgetId) > 1) {
            label += "\n${s.inst?.name ?: ""}\n${pageIndex(context, appWidgetId) + 1}/${pageCount(context, appWidgetId)}"
        }
        rv.setTextViewText(R.id.tv_bill_small_days, label)
        rv.setOnClickPendingIntent(R.id.bill_small_root, mainPendingIntent(context, appWidgetId, s.inst))
        applyNavPendingIntents(rv, context, appWidgetId)
        return rv
    }

    /** 计费 2×1：大金额 + 今日消耗 / 约 N 天 / 预警线 + 状态。 */
    private fun buildBillingDetail(context: Context, appWidgetId: Int, s: Single): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_billing_detail)
        WidgetStyle.applyBackground(rv, context, R.id.bill_detail_root)
        rv.setTextColor(R.id.tv_bill_amount, vmColor(context, s.primary, s.threshold))
        rv.setTextColor(R.id.tv_bill_today, pal.text)
        rv.setTextColor(R.id.tv_bill_days, pal.accent)
        rv.setTextColor(R.id.tv_bill_warn, pal.muted)
        rv.setTextColor(R.id.tv_bill_error, pal.error)
        rv.setTextColor(R.id.tv_bill_status, pal.muted)
        rv.setTextColor(R.id.tv_bill_status_alt, pal.accent)

        rv.setOnClickPendingIntent(R.id.bill_detail_root, mainPendingIntent(context, appWidgetId, s.inst))
        rv.setOnClickPendingIntent(R.id.btn_bill_refresh, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)

        val p = s.primary
        val now = System.currentTimeMillis()
        val burn = balanceBurn(context, s.inst, now)
        rv.setTextViewText(R.id.tv_bill_amount, p?.let { QuotaFormat.moneyCompact(it.amountValue) } ?: "—")
        rv.setTextViewText(
            R.id.tv_bill_today,
            burn?.todaySpend?.let { "今日 −${QuotaFormat.moneyYuan(it)}" } ?: "今日 —"
        )
        val days = if (p != null) {
            burn?.daysLeft(p.amountValue, s.threshold.toDouble())?.let { TrendMath.daysLabel(it) }
        } else null
        rv.setTextViewText(
            R.id.tv_bill_days,
            days ?: when {
                p != null -> "—"
                s.inst == null -> "点击添加监控实例"
                else -> "正在获取余量…"
            }
        )
        rv.setTextViewText(R.id.tv_bill_warn, "预警 ${QuotaFormat.moneyYuan(s.threshold.toDouble())}")

        val low = vmLow(context, p, s.threshold)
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
        rv.setTextViewText(R.id.tv_bill_status, status)
        rv.setTextViewText(R.id.tv_bill_status_alt, status)
        rv.setTextColor(R.id.tv_bill_status, if (low) pal.warn else pal.muted)
        rv.setTextColor(R.id.tv_bill_status_alt, if (low) pal.warn else pal.accent)

        if (s.err.isNotEmpty()) {
            rv.setViewVisibility(R.id.tv_bill_error, View.VISIBLE)
            rv.setTextViewText(
                R.id.tv_bill_error,
                when {
                    s.err.contains("Key 失效") -> "⚠ Key 失效 · 点击进入配置页"
                    p != null -> "⚠ ${s.err} · 显示上次数据"
                    else -> "⚠ ${s.err}"
                }
            )
        } else {
            rv.setViewVisibility(R.id.tv_bill_error, View.GONE)
        }
        return rv
    }

    /** 计费 4×1：大金额 + 7 天 spark 面积 + 燃尽行。 */
    private fun buildBillingWide(context: Context, appWidgetId: Int, s: Single): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_billing_wide)
        WidgetStyle.applyBackground(rv, context, R.id.bw_root)
        rv.setTextColor(R.id.tv_bw_amount, vmColor(context, s.primary, s.threshold))
        rv.setTextColor(R.id.tv_bw_label, pal.muted)
        rv.setTextColor(R.id.tv_bw_burn, pal.value)
        rv.setTextColor(R.id.tv_bw_status, pal.muted)

        rv.setOnClickPendingIntent(R.id.bw_root, mainPendingIntent(context, appWidgetId, s.inst))
        rv.setOnClickPendingIntent(R.id.btn_bw_refresh, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)

        val p = s.primary
        val now = System.currentTimeMillis()
        val burn = balanceBurn(context, s.inst, now)
        rv.setTextViewText(R.id.tv_bw_amount, p?.let { QuotaFormat.moneyCompact(it.amountValue) } ?: "—")
        rv.setTextViewText(R.id.tv_bw_label, p?.label ?: "余额")
        val sparkBmp = burn?.let {
            sparkBitmap(
                context, it.spark, 120, 18,
                withFill = true, spanEnd = now, thresholdY = s.threshold.toDouble(),
            )
        }
        if (sparkBmp != null) {
            rv.setImageViewBitmap(R.id.iv_bw_spark, sparkBmp)
            rv.setViewVisibility(R.id.iv_bw_spark, View.VISIBLE)
        } else {
            rv.setViewVisibility(R.id.iv_bw_spark, View.GONE)
        }
        rv.setTextViewText(R.id.tv_bw_burn, s.burnLine ?: "暂无趋势")

        val low = vmLow(context, p, s.threshold)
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
            R.id.tv_bw_status,
            withIndicator(context, appWidgetId, s.inst, st, includeName = true),
        )
        return rv
    }

    /** 计费 4×2 大：大金额 + 约 N 天 + 7 天面积 + 指标行（今日 / 日均 / 今日充值 / 预警线）。 */
    private fun buildBillingLarge(context: Context, appWidgetId: Int, s: Single): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_billing_large)
        WidgetStyle.applyBackground(rv, context, R.id.bl_root)
        rv.setTextColor(R.id.tv_bl_title, pal.text)
        rv.setTextColor(R.id.tv_bl_period, pal.muted)
        rv.setTextColor(R.id.tv_bl_amount, vmColor(context, s.primary, s.threshold))
        rv.setTextColor(R.id.tv_bl_days, pal.accent)
        rv.setTextColor(R.id.tv_bl_today_v, pal.value)
        rv.setTextColor(R.id.tv_bl_avg_v, pal.value)
        rv.setTextColor(R.id.tv_bl_topup_v, pal.good)
        rv.setTextColor(R.id.tv_bl_warn_v, pal.value)
        rv.setTextColor(R.id.tv_bl_status, pal.foot)
        rv.setInt(R.id.btn_bl_refresh, "setBackgroundResource", WidgetStyle.chipRes(context))
        rv.setTextColor(R.id.btn_bl_refresh, pal.muted)

        rv.setOnClickPendingIntent(R.id.bl_root, mainPendingIntent(context, appWidgetId, s.inst))
        rv.setOnClickPendingIntent(R.id.btn_bl_refresh, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)

        val p = s.primary
        val now = System.currentTimeMillis()
        val burn = balanceBurn(context, s.inst, now)
        rv.setTextViewText(R.id.tv_bl_title, s.inst?.name ?: s.platformName)
        rv.setTextViewText(R.id.tv_bl_period, s.platformName)
        rv.setTextViewText(R.id.tv_bl_amount, p?.let { QuotaFormat.moneyCompact(it.amountValue) } ?: "—")
        val days = if (p != null) {
            burn?.daysLeft(p.amountValue, s.threshold.toDouble())?.let { TrendMath.daysLabel(it) }
        } else null
        rv.setTextViewText(
            R.id.tv_bl_days,
            days ?: when {
                p != null -> "—"
                s.inst == null -> "点击添加监控实例"
                else -> "正在获取余量…"
            }
        )
        val sparkBmp = burn?.let {
            sparkBitmap(
                context, it.spark, 240, 44,
                withFill = true, spanEnd = now, thresholdY = s.threshold.toDouble(),
            )
        }
        if (sparkBmp != null) {
            rv.setImageViewBitmap(R.id.iv_bl_spark, sparkBmp)
            rv.setViewVisibility(R.id.iv_bl_spark, View.VISIBLE)
        } else {
            rv.setViewVisibility(R.id.iv_bl_spark, View.GONE)
        }
        rv.setTextViewText(R.id.tv_bl_today_v, burn?.todaySpend?.let { "−" + QuotaFormat.moneyYuan(it) } ?: "—")
        rv.setTextViewText(R.id.tv_bl_avg_v, burn?.avgDailySpend?.let { "−" + QuotaFormat.moneyYuan(it) } ?: "—")
        rv.setTextViewText(R.id.tv_bl_topup_v, burn?.topupToday?.let { "+" + QuotaFormat.moneyYuan(it) } ?: "—")
        rv.setTextViewText(R.id.tv_bl_warn_v, QuotaFormat.moneyYuan(s.threshold.toDouble()))

        val low = vmLow(context, p, s.threshold)
        val st = when {
            s.refreshing -> "刷新中…"
            s.notice != null -> s.notice
            p != null && s.err.isNotEmpty() -> "缓存数据"
            p != null -> "本地连接正常"
            s.inst == null -> "点击添加监控实例"
            else -> "正在获取…"
        }
        rv.setTextViewText(
            R.id.tv_bl_status,
            withIndicator(
                context, appWidgetId, s.inst,
                "● $st · ${QuotaFormat.clock(s.fetchedAt)}",
                includeName = false,
            ),
        )
        rv.setTextColor(R.id.tv_bl_status, if (low) pal.warn else pal.foot)
        return rv
    }

    // ------------------------------------------------------------------
    // 位图工具（沿用旧实现）
    // ------------------------------------------------------------------

    private fun ringBitmap(context: Context, percent: Int?, size: Int, threshold: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val stroke = size * 0.075f
        val pad = stroke / 2f + 1f
        drawRing(canvas, RectF(pad, pad, size - pad, size - pad), stroke, percent, context, threshold)
        return bmp
    }

    private fun drawRing(
        canvas: Canvas, rect: RectF, stroke: Float, percent: Int?, context: Context, threshold: Int,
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
                color = statusColor(context, p, threshold)
            }
            canvas.drawArc(rect, -90f, 360f * p / 100f, false, prog)
        }
    }

    /** 大板左侧的简约圆环：环形进度 + 圆心数字。 */
    private fun ringBitmapLabeled(
        context: Context, percent: Int?, sizePx: Int, text: String, threshold: Int,
    ): Bitmap {
        val bmp = ringBitmap(context, percent, sizePx, threshold)
        val canvas = Canvas(bmp)
        val pal = WidgetStyle.palette(context)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = sizePx * 0.26f
            isFakeBoldText = true
            color = if (percent == null) pal.muted else statusColor(context, percent.coerceIn(0, 100), threshold)
        }
        val baseline = sizePx / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(text, sizePx / 2f, baseline, paint)
        return bmp
    }

    /**
     * 通用 sparkline 位图：accent 折线 + 可选底部半透明填充。
     * spanEnd 为 null 时曲线铺满全宽；样本 < 2 → null。
     */
    private fun sparkBitmap(
        context: Context,
        samples: List<TrendMath.Sample>,
        wDp: Int,
        hDp: Int,
        withFill: Boolean,
        fillAlpha: Int = 46,
        spanEnd: Long? = null,
        thresholdY: Double? = null,
    ): Bitmap? {
        if (samples.size < 2) return null
        val d = context.resources.displayMetrics.density
        val w = (wDp * d).toInt().coerceAtLeast(96)
        val h = (hDp * d).toInt().coerceAtLeast(24)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val pal = WidgetStyle.palette(context)
        val vMax = samples.maxOf { it.value }.coerceAtLeast(0.0) + 1e-9
        val t0 = samples.first().time
        val span = ((spanEnd ?: samples.last().time) - t0).coerceAtLeast(1L)
        val pad = 2f
        val path = Path()
        samples.forEachIndexed { i, s ->
            val x = pad + (w - 2 * pad) * ((s.time - t0).toFloat() / span)
            val y = pad + (h - 2 * pad) * (1f - (s.value / vMax).toFloat())
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * d
            strokeJoin = Paint.Join.ROUND
            color = pal.accent
        }
        canvas.drawPath(path, linePaint)
        if (thresholdY != null && thresholdY > 0.0 && thresholdY < vMax) {
            val ty = pad + (h - 2 * pad) * (1f - (thresholdY / vMax).toFloat())
            val warnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f * d
                color = pal.warn
                alpha = 140
                pathEffect = DashPathEffect(floatArrayOf(4f * d, 3f * d), 0f)
            }
            canvas.drawLine(pad, ty, w - pad, ty, warnPaint)
        }
        if (withFill) {
            val fill = Path(path)
            fill.lineTo(w - pad, h.toFloat())
            fill.lineTo(pad, h.toFloat())
            fill.close()
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = pal.accent
                alpha = fillAlpha
            }
            canvas.drawPath(fill, fillPaint)
        }
        return bmp
    }

    /** M5/R6：余额型 7 天面积图（折线 + 底部半透明填充）；样本 < 2 返回 null。 */
    private fun trendAreaBitmap(context: Context, inst: MonitorInstanceEntity?): Bitmap? {
        val now = System.currentTimeMillis()
        val burn = balanceBurn(context, inst, now) ?: return null
        return sparkBitmap(context, burn.spark, 320, 44, withFill = true, spanEnd = now)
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

    /** M5：点击直达实例详情（RequestCode 4000+id，与配置页 PendingIntent 区分）。 */
    private fun detailPendingIntent(context: Context, appWidgetId: Int, monitorId: String): PendingIntent {
        val intent = Intent(context, MonitorDetailActivity::class.java).apply {
            putExtra(MonitorDetailActivity.EXTRA_MONITOR_ID, monitorId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context, 4000 + appWidgetId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** 主点击选择：有绑定实例 → 详情页；无实例 → 配置页。 */
    private fun mainPendingIntent(context: Context, appWidgetId: Int, inst: MonitorInstanceEntity?): PendingIntent =
        if (inst != null) detailPendingIntent(context, appWidgetId, inst.id)
        else configPendingIntent(context, appWidgetId)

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
            QuotaWidgetLargeProvider::class.java.name -> WidgetRenderer.buildLarge(context, appWidgetId)
            else -> return
        }
        mgr.updateAppWidget(appWidgetId, rv)
    }

    fun updateAll(context: Context, refreshing: Boolean = false, notice: String? = null) {
        val phase = WidgetPrefs.refreshPhase(context)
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
        val large = mgr.getAppWidgetIds(ComponentName(context, QuotaWidgetLargeProvider::class.java))
        for (id in large) {
            mgr.updateAppWidget(id, WidgetRenderer.buildLarge(context, id, showRefreshing, showNotice))
        }
    }
}

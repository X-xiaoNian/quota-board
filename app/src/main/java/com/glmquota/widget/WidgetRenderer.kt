package com.glmquota.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import com.glmquota.widget.adapter.ServerAgentAdapter
import com.glmquota.widget.adapter.SourceCategory
import com.glmquota.widget.adapter.SourceRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorInstanceEntity
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.TrendMath

/**
 * 唯一的 4×2 大尺寸 RemoteViews 渲染（v1.36 · Design System v3 同源重绘）。
 * 同一规格内按主指标类型自动选版式：窗口型（百分比）→ 余量模式；余额型（AMOUNT）→ 计费模式。
 * 品牌标由 SourceRegistry 矢量图动态绘成高清圆形 Bitmap，圆环与面积图采用 Fluid Glass 渐变。
 */
object WidgetRenderer {

    const val DEFAULT_LOW_THRESHOLD = 20

    private fun statusColor(context: Context, pct: Int, threshold: Int): Int = when {
        pct <= 10 -> WidgetStyle.palette(context).error
        pct <= threshold -> WidgetStyle.palette(context).warn
        pct > 40 -> WidgetStyle.palette(context).good
        else -> WidgetStyle.palette(context).accent
    }

    private fun statusGradient(pct: Int, threshold: Int): Pair<Int, Int> = when {
        pct <= threshold -> Color.parseColor("#FB7185") to Color.parseColor("#EF4444")
        pct <= 40 -> Color.parseColor("#FBBF24") to Color.parseColor("#F59E0B")
        else -> Color.parseColor("#22D3EE") to Color.parseColor("#10B981")
    }

    private fun isLow(pct: Int, threshold: Int): Boolean = pct <= threshold

    private data class MetricVM(
        val label: String,
        val short: String,
        val pct: Int?,
        val compact: String,
        val amount: String,
        val unit: String?,
        val reset: String,
        val resetAt: Long,
        val isBalance: Boolean,
        val amountValue: Double,
    )

    private fun metricVM(m: MonitorMetric?, now: Long): MetricVM? {
        if (m == null) return null
        val balance = m.type == MetricType.AMOUNT
        val pct = if (balance) null else m.remainingPercent?.toInt()
        val compact = if (balance) QuotaFormat.moneyUnit(m.unit, m.currentValue) else "${m.remainingPercent?.toInt() ?: 0}%"
        val amount = when (m.type) {
            MetricType.AMOUNT -> QuotaFormat.moneyUnit(m.unit, m.currentValue)
            else ->
                if (m.totalValue > 0)
                    "${QuotaFormat.number(m.currentValue.toLong())} / ${QuotaFormat.number(m.totalValue.toLong())}"
                else QuotaFormat.number(m.currentValue.toLong())
        }
        val short = when {
            balance && m.label.contains("赠送") -> "赠送"
            balance -> "余额"
            m.label.contains("周") -> "周"
            else -> "5h"
        }
        return MetricVM(
            label = m.label,
            short = short,
            pct = pct,
            compact = compact,
            amount = amount,
            unit = m.unit,
            reset = QuotaFormat.resetText(m.resetAt, now),
            resetAt = m.resetAt,
            isBalance = balance,
            amountValue = m.currentValue,
        )
    }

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

    private fun vmLow(vm: MetricVM?, threshold: Int): Boolean = when {
        vm == null -> false
        vm.pct != null -> isLow(vm.pct, threshold)
        threshold > 0 -> vm.amountValue <= threshold
        else -> false
    }

    private fun bindingOf(context: Context, appWidgetId: Int) =
        MonitorRepository.binding(context, appWidgetId)

    private fun instanceIds(context: Context, appWidgetId: Int): List<String> =
        bindingOf(context, appWidgetId)?.ids()
            ?: MonitorRepository.enabledMonitors(context).firstOrNull()?.let { listOf(it.id) }
            ?: emptyList()

    private fun boundMonitors(context: Context, appWidgetId: Int): List<MonitorInstanceEntity> =
        instanceIds(context, appWidgetId).mapNotNull { MonitorRepository.monitor(context, it) }

    internal fun pageCount(context: Context, appWidgetId: Int): Int {
        val count = boundMonitors(context, appWidgetId).size.coerceAtLeast(1)
        return if (WidgetPrefs.overviewMode(context, appWidgetId) && count >= 2) {
            (count + 3) / 4
        } else {
            count
        }
    }

    private fun pageIndex(context: Context, appWidgetId: Int): Int =
        WidgetPrefs.pageIndex(context, appWidgetId).coerceIn(0, pageCount(context, appWidgetId) - 1)

    /** 桌面小组件点击「刷新」时的定向目标：总览页刷新当前页最多 4 个实例，单卡/轮播仅刷新当前可见实例。 */
    internal fun refreshTargetIds(context: Context, appWidgetId: Int): List<String> {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return emptyList()
        val bound = boundMonitors(context, appWidgetId)
        if (bound.isEmpty()) return emptyList()
        val idx = pageIndex(context, appWidgetId)
        return if (WidgetPrefs.overviewMode(context, appWidgetId) && bound.size >= 2) {
            bound.drop(idx * 4).take(4).map { it.id }
        } else {
            listOf(bound[idx].id)
        }
    }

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
        val primaryVm = metricVM(metrics.getOrNull(0), now)
        val burnLine = burnLineOf(context, inst, primaryVm?.unit, threshold, now)
        return Single(
            inst = inst,
            threshold = threshold,
            primary = primaryVm,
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

    private fun burnLineOf(
        context: Context,
        inst: MonitorInstanceEntity?,
        unit: String?,
        threshold: Int,
        now: Long,
    ): String? {
        val balance = balanceOf(context, inst) ?: return null
        val burn = balanceBurn(context, inst, now) ?: return null
        val left = burn.daysLeft(balance, threshold.toDouble())
        val today = burn.todaySpend?.let { "今日 −${QuotaFormat.moneyUnit(unit, it)}" }
        return listOfNotNull(today, left?.let { TrendMath.daysLabel(it) })
            .joinToString(" · ").ifEmpty { null }
    }

    private fun balanceOf(context: Context, inst: MonitorInstanceEntity?): Double? {
        val primary = MonitorRepository.snapshot(context, inst?.id ?: return null)
            ?.metrics()?.firstOrNull() ?: return null
        if (primary.type != MetricType.AMOUNT) return null
        return primary.currentValue
    }

    private fun balanceBurn(context: Context, inst: MonitorInstanceEntity?, now: Long): TrendMath.Burn? {
        if (balanceOf(context, inst) == null) return null
        val samples = MonitorRepository.trendOf(context, inst!!.id, now - TrendMath.DAY_MS * 7)
            .mapNotNull { e -> e.value?.let { TrendMath.Sample(e.time, it) } }
        if (samples.size < 2) return null
        return TrendMath.burn(samples, now)
    }

    // ------------------------------------------------------------------
    // 4×2 大尺寸（余量模式）
    // ------------------------------------------------------------------

    fun buildLarge(
        context: Context,
        appWidgetId: Int,
        refreshing: Boolean = false,
        notice: String? = null,
    ): RemoteViews {
        val bound = boundMonitors(context, appWidgetId)
        if (WidgetPrefs.overviewMode(context, appWidgetId) && bound.size >= 2) {
            // Phase 3：绑定全部为服务器 / 云账户时启用专用混合总览版式；含 AI 订阅则维持原总览（含混绑兜底）
            val allNonAi = bound.all {
                val cat = SourceRegistry.byId(it.sourceId)?.category
                cat == SourceCategory.SERVER_NODE || cat == SourceCategory.CLOUD_ACCOUNT
            }
            return if (allNonAi) {
                buildServerOverviewLarge(context, appWidgetId, bound, refreshing, notice)
            } else {
                buildOverviewLarge(context, appWidgetId, bound, refreshing, notice)
            }
        }
        val s = single(context, appWidgetId, refreshing, notice)
        val cat = s.inst?.let { SourceRegistry.byId(it.sourceId)?.category }
        if (cat == SourceCategory.SERVER_NODE) return buildServerLarge(context, appWidgetId, s)
        if (cat == SourceCategory.CLOUD_ACCOUNT) return buildCloudLarge(context, appWidgetId, s)
        if (s.primary?.isBalance == true) return buildBillingLarge(context, appWidgetId, s)
        val pal = WidgetStyle.palette(context)
        val density = context.resources.displayMetrics.density
        val rv = RemoteViews(context.packageName, R.layout.widget_quota_large)
        WidgetStyle.applyBackground(rv, context, R.id.lg_root)

        rv.setImageViewBitmap(
            R.id.iv_lg_mark,
            brandBadgeBitmap(context, s.inst?.sourceId, (24 * density).toInt()),
        )
        rv.setTextColor(R.id.tv_lg_title, pal.text)
        rv.setTextColor(R.id.tv_lg_period, pal.muted)
        rv.setTextColor(R.id.tv_lg_total_label, pal.muted)
        rv.setTextColor(R.id.tv_lg_hourly_title, pal.sub)
        rv.setTextColor(R.id.tv_lg_hourly_amount, pal.value)
        rv.setTextColor(R.id.tv_lg_hourly_reset, pal.muted)
        rv.setTextColor(R.id.tv_lg_weekly_title, pal.sub)
        rv.setTextColor(R.id.tv_lg_weekly_amount, pal.value)
        rv.setTextColor(R.id.tv_lg_weekly_reset, pal.muted)
        rv.setInt(R.id.btn_lg_refresh, "setBackgroundResource", WidgetStyle.chipRes(context))
        rv.setInt(R.id.line_lg, "setBackgroundColor", pal.line)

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
                (72 * density).toInt(),
                if (mp != null) "$mp%" else "—",
                s.threshold,
            ),
        )
        rv.setTextViewText(
            R.id.tv_lg_total_label,
            when {
                mp == null && h == null -> "等待刷新"
                mp == null -> "实时监控"
                mp > 40 -> "余量充裕"
                mp > s.threshold -> "余量偏低"
                else -> "触发预警"
            },
        )
        rv.setTextViewText(R.id.tv_lg_period, s.platformName)
        if (h != null) {
            rv.setTextViewText(R.id.tv_lg_hourly_title, h.label.ifBlank { "5 小时窗口" })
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
            rv.setTextViewText(R.id.tv_lg_weekly_title, w.label.ifBlank { "每周窗口" })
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
            h != null && s.err.isNotEmpty() -> "缓存快照"
            h != null -> "连接正常"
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
        rv.setTextColor(
            R.id.tv_lg_meta,
            when {
                s.err.isNotEmpty() && h != null -> pal.warn
                vmLow(h, s.threshold) -> pal.warn
                else -> pal.good
            },
        )
        return rv
    }

    // ------------------------------------------------------------------
    // 4×2 大尺寸（计费模式）
    // ------------------------------------------------------------------

    private fun buildBillingLarge(context: Context, appWidgetId: Int, s: Single): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val density = context.resources.displayMetrics.density
        val rv = RemoteViews(context.packageName, R.layout.widget_billing_large)
        WidgetStyle.applyBackground(rv, context, R.id.bl_root)

        rv.setImageViewBitmap(
            R.id.iv_bl_mark,
            brandBadgeBitmap(context, s.inst?.sourceId, (24 * density).toInt()),
        )
        rv.setTextColor(R.id.tv_bl_title, pal.text)
        rv.setTextColor(R.id.tv_bl_period, pal.muted)
        rv.setTextColor(R.id.tv_bl_amount, vmColor(context, s.primary, s.threshold))
        rv.setTextColor(R.id.tv_bl_days, pal.accent)
        rv.setTextColor(R.id.tv_bl_today_l, pal.muted)
        rv.setTextColor(R.id.tv_bl_avg_l, pal.muted)
        rv.setTextColor(R.id.tv_bl_topup_l, pal.muted)
        rv.setTextColor(R.id.tv_bl_warn_l, pal.muted)
        rv.setTextColor(R.id.tv_bl_today_v, pal.value)
        rv.setTextColor(R.id.tv_bl_avg_v, pal.value)
        rv.setTextColor(R.id.tv_bl_topup_v, pal.good)
        rv.setTextColor(R.id.tv_bl_warn_v, pal.value)
        rv.setTextColor(R.id.tv_bl_status, pal.foot)
        rv.setInt(R.id.btn_bl_refresh, "setBackgroundResource", WidgetStyle.chipRes(context))
        rv.setInt(R.id.line_bl, "setBackgroundColor", pal.line)

        rv.setOnClickPendingIntent(R.id.bl_root, mainPendingIntent(context, appWidgetId, s.inst))
        rv.setOnClickPendingIntent(R.id.btn_bl_refresh, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)

        val p = s.primary
        val unit = p?.unit
        val now = System.currentTimeMillis()
        val burn = balanceBurn(context, s.inst, now)
        rv.setTextViewText(R.id.tv_bl_title, s.inst?.name ?: s.platformName)
        rv.setTextViewText(R.id.tv_bl_period, s.platformName)
        rv.setTextViewText(R.id.tv_bl_amount, p?.let { QuotaFormat.moneyUnit(unit, it.amountValue) } ?: "—")
        val days = if (p != null) {
            burn?.daysLeft(p.amountValue, s.threshold.toDouble())?.let { TrendMath.daysLabel(it) }
        } else null
        rv.setTextViewText(
            R.id.tv_bl_days,
            days ?: when {
                p != null -> "实时余额"
                s.inst == null -> "点击添加监控实例"
                else -> "正在获取…"
            },
        )
        val sparkBmp = burn?.let {
            sparkBitmap(
                context, it.spark, 220, 48,
                withFill = true, spanEnd = now, thresholdY = s.threshold.toDouble(),
            )
        }
        if (sparkBmp != null) {
            rv.setImageViewBitmap(R.id.iv_bl_spark, sparkBmp)
            rv.setViewVisibility(R.id.iv_bl_spark, View.VISIBLE)
        } else {
            rv.setViewVisibility(R.id.iv_bl_spark, View.GONE)
        }
        rv.setTextViewText(R.id.tv_bl_today_v, burn?.todaySpend?.let { "−" + QuotaFormat.moneyUnit(unit, it) } ?: "—")
        rv.setTextViewText(R.id.tv_bl_avg_v, burn?.avgDailySpend?.let { "−" + QuotaFormat.moneyUnit(unit, it) } ?: "—")
        rv.setTextViewText(R.id.tv_bl_topup_v, burn?.topupToday?.let { "+" + QuotaFormat.moneyUnit(unit, it) } ?: "—")
        rv.setTextViewText(R.id.tv_bl_warn_v, QuotaFormat.moneyUnit(unit, s.threshold.toDouble()))

        val low = vmLow(p, s.threshold)
        val st = when {
            s.refreshing -> "刷新中…"
            s.notice != null -> s.notice
            p != null && s.err.isNotEmpty() -> "缓存快照"
            p != null -> "连接正常"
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
        rv.setTextColor(R.id.tv_bl_status, if (low || s.err.isNotEmpty()) pal.warn else pal.good)
        return rv
    }

    // ------------------------------------------------------------------
    // 4×2 大尺寸（多实例同屏总览：一屏最多 4 行，点击任意行直达详情）
    // ------------------------------------------------------------------

    private fun buildOverviewLarge(
        context: Context,
        appWidgetId: Int,
        monitors: List<MonitorInstanceEntity>,
        refreshing: Boolean,
        notice: String?,
    ): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val density = context.resources.displayMetrics.density
        val rv = RemoteViews(context.packageName, R.layout.widget_overview_large)
        WidgetStyle.applyBackground(rv, context, R.id.ov_root)

        rv.setTextColor(R.id.tv_ov_title, pal.text)
        rv.setInt(R.id.btn_ov_refresh, "setBackgroundResource", WidgetStyle.chipRes(context))
        rv.setOnClickPendingIntent(R.id.ov_root, configPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.btn_ov_refresh, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)

        val totalPages = pageCount(context, appWidgetId)
        val page = pageIndex(context, appWidgetId)
        val slice = monitors.drop(page * 4).take(4)
        val now = System.currentTimeMillis()

        val rowIds = intArrayOf(R.id.row_ov_0, R.id.row_ov_1, R.id.row_ov_2, R.id.row_ov_3)
        val lineIds = intArrayOf(0, R.id.line_ov_1, R.id.line_ov_2, R.id.line_ov_3)
        val markIds = intArrayOf(R.id.iv_ov_mark_0, R.id.iv_ov_mark_1, R.id.iv_ov_mark_2, R.id.iv_ov_mark_3)
        val nameIds = intArrayOf(R.id.tv_ov_name_0, R.id.tv_ov_name_1, R.id.tv_ov_name_2, R.id.tv_ov_name_3)
        val subIds = intArrayOf(R.id.tv_ov_sub_0, R.id.tv_ov_sub_1, R.id.tv_ov_sub_2, R.id.tv_ov_sub_3)
        val valIds = intArrayOf(R.id.tv_ov_val_0, R.id.tv_ov_val_1, R.id.tv_ov_val_2, R.id.tv_ov_val_3)

        var latestFetch = 0L
        var anyFail = false
        for (i in 0 until 4) {
            val inst = slice.getOrNull(i)
            if (inst == null) {
                rv.setViewVisibility(rowIds[i], View.GONE)
                if (lineIds[i] != 0) rv.setViewVisibility(lineIds[i], View.GONE)
                continue
            }
            rv.setViewVisibility(rowIds[i], View.VISIBLE)
            if (lineIds[i] != 0) {
                rv.setViewVisibility(lineIds[i], View.VISIBLE)
                rv.setInt(lineIds[i], "setBackgroundColor", pal.line)
            }
            val snap = MonitorRepository.snapshot(context, inst.id)
            val st = MonitorRepository.status(context, inst.id)
            if (snap != null && snap.fetchedAt > latestFetch) latestFetch = snap.fetchedAt
            if (st?.phase == MonitorStatusEntity.PHASE_FAIL) anyFail = true

            val primary = metricVM(snap?.primary(), now)
            val secondary = metricVM(snap?.second(), now)
            val threshold = inst.lowThreshold
            val isFail = st?.phase == MonitorStatusEntity.PHASE_FAIL
            val cat = SourceRegistry.byId(inst.sourceId)?.category
            // Phase 3 混绑兜底：服务器 / 云账户行专用文案与语义色，绝不按 AI 余量语义渲染成 0% 或乱加 ¥
            val subText: CharSequence
            val valText: CharSequence
            var valColor = vmColor(context, primary, threshold)
            when (cat) {
                SourceCategory.SERVER_NODE -> {
                    val metrics = snap?.metrics().orEmpty()
                    fun m(id: String) = metrics.firstOrNull { it.id == id }
                    val offline = isFail || metrics.isEmpty()
                    val mem = m(ServerAgentAdapter.METRIC_MEM)?.remainingPercent
                    val cpu = m(ServerAgentAdapter.METRIC_CPU)?.remainingPercent
                    val disk = m(ServerAgentAdapter.METRIC_DISK_ROOT)?.remainingPercent
                    val segs = WidgetServerFormat.serverMetricSegs(mem, cpu, disk, offline, includeDisk = false)
                    valText = toneSpan(context, segs.map { it.text to it.tone })
                    subText = when {
                        isFail -> "异常"
                        offline -> "待刷新"
                        else -> WidgetServerFormat.rttText(m(ServerAgentAdapter.METRIC_RTT)?.currentValue)
                    }
                    valColor = toneColor(context, WidgetServerFormat.worstTone(segs.map { it.tone }))
                }
                SourceCategory.CLOUD_ACCOUNT -> {
                    val days = snap?.metrics().orEmpty()
                        .firstOrNull { it.type == MetricType.DURATION && it.unit == "天" }?.currentValue
                    valText = WidgetServerFormat.countdownText(days)
                    subText = when {
                        isFail -> "异常"
                        days == null -> "待刷新"
                        else -> WidgetServerFormat.statusLabel(days)
                    }
                    valColor = toneColor(context, WidgetServerFormat.expiryTone(days))
                }
                else -> {
                    subText = when {
                        isFail -> "异常"
                        primary == null -> "待刷新"
                        primary.isBalance -> {
                            val burn = balanceBurn(context, inst, now)
                            burn?.daysLeft(primary.amountValue, threshold.toDouble())?.let { TrendMath.daysLabel(it) } ?: ""
                        }
                        else -> secondary?.pct?.let { "周 $it%" } ?: ""
                    }
                    valText = when {
                        primary == null -> "—"
                        primary.isBalance && primary.amountValue < 0 ->
                            "−" + QuotaFormat.moneyUnit(primary.unit, kotlin.math.abs(primary.amountValue))
                        else -> primary.compact
                    }
                }
            }

            rv.setImageViewBitmap(markIds[i], brandBadgeBitmap(context, inst.sourceId, (20 * density).toInt()))
            rv.setTextViewText(nameIds[i], inst.name)
            rv.setTextColor(nameIds[i], pal.text)
            rv.setTextViewText(subIds[i], subText)
            rv.setTextColor(subIds[i], if (isFail) pal.error else pal.muted)
            rv.setTextViewText(valIds[i], valText)
            rv.setTextColor(valIds[i], valColor)
            rv.setOnClickPendingIntent(rowIds[i], detailPendingIntent(context, appWidgetId * 10 + i, inst.id))
        }

        val pageTag = if (totalPages > 1) " · ${page + 1}/$totalPages" else ""
        val statusWord = when {
            refreshing -> "刷新中…"
            notice != null -> notice
            anyFail -> "部分异常"
            else -> "共 ${monitors.size} 项正常"
        }
        rv.setTextViewText(
            R.id.tv_ov_status,
            "● $statusWord$pageTag · ${QuotaFormat.clock(latestFetch)}",
        )
        rv.setTextColor(R.id.tv_ov_status, if (anyFail) pal.warn else pal.good)
        return rv
    }

    // ------------------------------------------------------------------
    // Phase 3：服务器节点 / 云账户 / 混合总览 4×2 版式
    // ------------------------------------------------------------------

    /** 单实例 4×2 · 服务器节点版式：顶栏状态+延迟与独立刷新键 / 三条负载行 / 底栏 Swap·Load·Uptime·更新时间。 */
    private fun buildServerLarge(context: Context, appWidgetId: Int, s: Single): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val density = context.resources.displayMetrics.density
        val rv = RemoteViews(context.packageName, R.layout.widget_server_large)
        WidgetStyle.applyBackground(rv, context, R.id.sv_root)

        val metrics = s.inst?.let { MonitorRepository.snapshot(context, it.id)?.metrics() } ?: emptyList()
        fun metric(id: String) = metrics.firstOrNull { it.id == id }
        val mem = metric(ServerAgentAdapter.METRIC_MEM)
        val cpu = metric(ServerAgentAdapter.METRIC_CPU)
        val disk = metric(ServerAgentAdapter.METRIC_DISK_ROOT)
        val swap = metric(ServerAgentAdapter.METRIC_SWAP)
        val load = metric(ServerAgentAdapter.METRIC_LOAD)
        val uptime = metric(ServerAgentAdapter.METRIC_UPTIME)
        val rtt = metric(ServerAgentAdapter.METRIC_RTT)
        val failed = s.status?.phase == MonitorStatusEntity.PHASE_FAIL
        val offline = failed || metrics.isEmpty()

        rv.setImageViewBitmap(R.id.iv_sv_mark, brandBadgeBitmap(context, s.inst?.sourceId, (24 * density).toInt()))
        rv.setTextViewText(R.id.tv_sv_title, s.inst?.name ?: "服务器节点")
        rv.setTextColor(R.id.tv_sv_title, pal.text)
        rv.setTextViewText(R.id.tv_sv_state, WidgetServerFormat.serverStateLine(!offline, rtt?.currentValue))
        rv.setTextColor(
            R.id.tv_sv_state,
            toneColor(context, if (offline) WidgetServerFormat.ToneKind.MUTED else WidgetServerFormat.ToneKind.GOOD),
        )
        rv.setInt(R.id.btn_sv_refresh, "setBackgroundResource", WidgetStyle.chipRes(context))
        rv.setInt(R.id.line_sv, "setBackgroundColor", pal.line)
        rv.setInt(R.id.line_sv2, "setBackgroundColor", pal.line)

        rv.setOnClickPendingIntent(R.id.sv_root, mainPendingIntent(context, appWidgetId, s.inst))
        rv.setOnClickPendingIntent(R.id.btn_sv_refresh, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)

        val labels = intArrayOf(R.id.tv_sv_mem_l, R.id.tv_sv_cpu_l, R.id.tv_sv_disk_l)
        val bars = intArrayOf(R.id.bar_sv_mem, R.id.bar_sv_cpu, R.id.bar_sv_disk)
        val vals = intArrayOf(R.id.tv_sv_mem_v, R.id.tv_sv_cpu_v, R.id.tv_sv_disk_v)
        val sources = listOf(mem, cpu, disk)
        for (i in 0 until 3) {
            rv.setTextColor(labels[i], pal.muted)
            val m = sources[i]
            val pct = if (offline) null else m?.remainingPercent
            val tone = WidgetServerFormat.loadTone(pct, offline)
            rv.setImageViewBitmap(bars[i], loadBarBitmap(context, pct, tone))
            rv.setTextViewText(
                vals[i],
                WidgetServerFormat.loadValueText(pct, m?.currentValue ?: 0.0, m?.totalValue ?: 0.0, m?.unit ?: ""),
            )
            rv.setTextColor(vals[i], toneColor(context, tone))
        }

        val prefix = when {
            s.refreshing -> "刷新中…"
            s.notice != null -> s.notice
            else -> null
        }
        rv.setTextViewText(
            R.id.tv_sv_foot,
            WidgetServerFormat.serverFootLine(
                swapPct = if (offline) null else swap?.remainingPercent,
                load1 = load?.currentValue,
                uptimeText = uptime?.let { QuotaFormat.durationText(it.currentValue) },
                clock = QuotaFormat.clock(s.fetchedAt),
                prefix = prefix,
            ),
        )
        rv.setTextColor(R.id.tv_sv_foot, pal.foot)
        return rv
    }

    /** 单实例 4×2 · 云账户到期版式：顶栏状态标签+刷新键 / 大字倒计时+精确日期 / 底栏赠金余额+运行实例+更新时间。 */
    private fun buildCloudLarge(context: Context, appWidgetId: Int, s: Single): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val density = context.resources.displayMetrics.density
        val rv = RemoteViews(context.packageName, R.layout.widget_cloud_large)
        WidgetStyle.applyBackground(rv, context, R.id.cl_root)

        val metrics = s.inst?.let { MonitorRepository.snapshot(context, it.id)?.metrics() } ?: emptyList()
        val daysMetric = metrics.firstOrNull { it.type == MetricType.DURATION && it.unit == "天" }
        val days = daysMetric?.currentValue
        val money = listOf("coupon_second", "credit_second", "balance_second").firstNotNullOfOrNull { id ->
            metrics.firstOrNull { it.id == id }
        }
        val instances = metrics.firstOrNull { it.id == "instances_second" }
        val tone = WidgetServerFormat.expiryTone(days)

        rv.setImageViewBitmap(R.id.iv_cl_mark, brandBadgeBitmap(context, s.inst?.sourceId, (24 * density).toInt()))
        rv.setTextViewText(R.id.tv_cl_title, s.inst?.name ?: "云账户")
        rv.setTextColor(R.id.tv_cl_title, pal.text)
        rv.setTextViewText(R.id.tv_cl_tag, WidgetServerFormat.statusLabel(days))
        rv.setTextColor(R.id.tv_cl_tag, toneColor(context, tone))
        rv.setInt(R.id.btn_cl_refresh, "setBackgroundResource", WidgetStyle.chipRes(context))
        rv.setInt(R.id.line_cl, "setBackgroundColor", pal.line)
        rv.setInt(R.id.line_cl2, "setBackgroundColor", pal.line)

        rv.setTextViewText(R.id.tv_cl_days, WidgetServerFormat.countdownText(days))
        rv.setTextColor(R.id.tv_cl_days, toneColor(context, tone))
        rv.setTextViewText(R.id.tv_cl_date, WidgetServerFormat.expiryDateText(daysMetric?.resetAt ?: 0L))
        rv.setTextColor(R.id.tv_cl_date, pal.muted)

        rv.setTextColor(R.id.tv_cl_money_l, pal.muted)
        rv.setTextViewText(R.id.tv_cl_money_v, money?.let { QuotaFormat.moneyUnit(it.unit, it.currentValue) } ?: "—")
        rv.setTextColor(R.id.tv_cl_money_v, if ((money?.currentValue ?: 0.0) < 0) pal.error else pal.text)

        rv.setTextViewText(
            R.id.tv_cl_inst,
            instances?.let { WidgetServerFormat.runningInstancesText(it.currentValue, it.totalValue) } ?: "● —",
        )
        rv.setTextColor(
            R.id.tv_cl_inst,
            toneColor(
                context,
                instances?.let { WidgetServerFormat.runningTone(it.currentValue, it.totalValue) }
                    ?: WidgetServerFormat.ToneKind.MUTED,
            ),
        )

        val timeText = when {
            s.refreshing -> "刷新中…"
            s.notice != null -> s.notice
            else -> QuotaFormat.clock(s.fetchedAt).ifBlank { "—" }
        }
        rv.setTextViewText(R.id.tv_cl_time, timeText)
        rv.setTextColor(R.id.tv_cl_time, pal.foot)

        rv.setOnClickPendingIntent(R.id.cl_root, mainPendingIntent(context, appWidgetId, s.inst))
        rv.setOnClickPendingIntent(R.id.btn_cl_refresh, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)
        return rv
    }

    /** 多实例 4×2 · 服务器+到期混合总览：顶栏标题+云到期摘要条+刷新键 / 最多 4 行服务器节点。 */
    private fun buildServerOverviewLarge(
        context: Context,
        appWidgetId: Int,
        monitors: List<MonitorInstanceEntity>,
        refreshing: Boolean,
        notice: String?,
    ): RemoteViews {
        val pal = WidgetStyle.palette(context)
        val rv = RemoteViews(context.packageName, R.layout.widget_server_overview_large)
        WidgetStyle.applyBackground(rv, context, R.id.so_root)

        rv.setOnClickPendingIntent(R.id.so_root, configPendingIntent(context, appWidgetId))
        rv.setOnClickPendingIntent(R.id.btn_so_refresh, refreshPendingIntent(context, appWidgetId))
        applyNavPendingIntents(rv, context, appWidgetId)

        val servers = monitors.filter {
            SourceRegistry.byId(it.sourceId)?.category == SourceCategory.SERVER_NODE
        }
        val clouds = monitors.filter {
            SourceRegistry.byId(it.sourceId)?.category == SourceCategory.CLOUD_ACCOUNT
        }
        rv.setTextViewText(
            R.id.tv_so_title,
            when {
                servers.isEmpty() -> "云账户到期"
                clouds.isEmpty() -> "服务器总览"
                else -> "服务器 · 到期总览"
            },
        )
        rv.setTextColor(R.id.tv_so_title, pal.text)
        rv.setInt(R.id.btn_so_refresh, "setBackgroundResource", WidgetStyle.chipRes(context))

        // 顶栏云账户到期摘要（最先到期在前；≤ 7 天红由逐段语义色完成）
        data class CloudChip(val name: String, val days: Double?)
        val chips = WidgetServerFormat.sortedByExpiry(
            clouds.map { c ->
                val days = MonitorRepository.snapshot(context, c.id)?.metrics().orEmpty()
                    .firstOrNull { it.type == MetricType.DURATION && it.unit == "天" }?.currentValue
                CloudChip(c.name, days)
            },
        ) { it.days }
        if (chips.isEmpty()) {
            rv.setViewVisibility(R.id.tv_so_chips, View.GONE)
        } else {
            rv.setViewVisibility(R.id.tv_so_chips, View.VISIBLE)
            rv.setTextViewText(
                R.id.tv_so_chips,
                toneSpan(context, chips.map { WidgetServerFormat.cloudChipText(it.name, it.days) to WidgetServerFormat.cloudChipTone(it.days) }),
            )
        }
        rv.setInt(R.id.line_so, "setBackgroundColor", pal.line)

        // 服务器行：异常 / 离线优先 → 负载最高优先；一页最多 4 行，超出走隐形翻页条
        data class ServerRow(
            val inst: MonitorInstanceEntity,
            val offline: Boolean,
            val failed: Boolean,
            val maxPct: Double,
            val fetchedAt: Long,
            val mem: Double?,
            val cpu: Double?,
            val disk: Double?,
            val rtt: Double?,
        )
        val rows = servers.map { inst ->
            val snap = MonitorRepository.snapshot(context, inst.id)
            val st = MonitorRepository.status(context, inst.id)
            val metrics = snap?.metrics().orEmpty()
            fun m(id: String) = metrics.firstOrNull { it.id == id }
            val failed = st?.phase == MonitorStatusEntity.PHASE_FAIL
            val offline = failed || metrics.isEmpty()
            val mem = m(ServerAgentAdapter.METRIC_MEM)?.remainingPercent
            val cpu = m(ServerAgentAdapter.METRIC_CPU)?.remainingPercent
            val disk = m(ServerAgentAdapter.METRIC_DISK_ROOT)?.remainingPercent
            ServerRow(
                inst = inst,
                offline = offline,
                failed = failed,
                maxPct = listOfNotNull(mem, cpu, disk).maxOrNull() ?: 0.0,
                fetchedAt = snap?.fetchedAt ?: 0L,
                mem = mem,
                cpu = cpu,
                disk = disk,
                rtt = m(ServerAgentAdapter.METRIC_RTT)?.currentValue,
            )
        }
        val ordered = WidgetServerFormat.prioritizeServerRows(rows) {
            WidgetServerFormat.RowRisk(it.offline, it.failed, it.maxPct)
        }
        val serverPages = ((ordered.size + 3) / 4).coerceAtLeast(1)
        val page = pageIndex(context, appWidgetId) % serverPages
        val slice = ordered.drop(page * 4).take(4)

        val rowIds = intArrayOf(R.id.row_so_0, R.id.row_so_1, R.id.row_so_2, R.id.row_so_3)
        val nameIds = intArrayOf(R.id.tv_so_name_0, R.id.tv_so_name_1, R.id.tv_so_name_2, R.id.tv_so_name_3)
        val metricsIds = intArrayOf(R.id.tv_so_metrics_0, R.id.tv_so_metrics_1, R.id.tv_so_metrics_2, R.id.tv_so_metrics_3)
        val rttIds = intArrayOf(R.id.tv_so_rtt_0, R.id.tv_so_rtt_1, R.id.tv_so_rtt_2, R.id.tv_so_rtt_3)
        val lineIds = intArrayOf(0, R.id.line_so_1, R.id.line_so_2, R.id.line_so_3)

        var latestFetch = clouds.maxOfOrNull { MonitorRepository.snapshot(context, it.id)?.fetchedAt ?: 0L } ?: 0L
        var anyBad = clouds.any { MonitorRepository.status(context, it.id)?.phase == MonitorStatusEntity.PHASE_FAIL }
        for (i in 0 until 4) {
            val row = slice.getOrNull(i)
            if (row == null) {
                rv.setViewVisibility(rowIds[i], View.GONE)
                if (lineIds[i] != 0) rv.setViewVisibility(lineIds[i], View.GONE)
                continue
            }
            rv.setViewVisibility(rowIds[i], View.VISIBLE)
            if (lineIds[i] != 0) {
                rv.setViewVisibility(lineIds[i], View.VISIBLE)
                rv.setInt(lineIds[i], "setBackgroundColor", pal.line)
            }
            val segs = WidgetServerFormat.serverMetricSegs(row.mem, row.cpu, row.disk, row.offline)
            rv.setTextViewText(nameIds[i], "● " + row.inst.name)
            rv.setTextColor(nameIds[i], if (row.offline) pal.muted else pal.text)
            rv.setTextViewText(metricsIds[i], toneSpan(context, segs.map { it.text to it.tone }))
            rv.setTextViewText(
                rttIds[i],
                when {
                    row.failed -> "异常"
                    row.offline -> "—"
                    else -> WidgetServerFormat.rttText(row.rtt)
                },
            )
            rv.setTextColor(rttIds[i], if (row.failed) pal.error else pal.muted)
            rv.setOnClickPendingIntent(rowIds[i], detailPendingIntent(context, appWidgetId * 10 + i, row.inst.id))
            if (row.fetchedAt > latestFetch) latestFetch = row.fetchedAt
            if (row.failed || row.offline) anyBad = true
        }

        val pageTag = if (serverPages > 1) " · ${page + 1}/$serverPages" else ""
        val statusWord = when {
            refreshing -> "刷新中…"
            notice != null -> notice
            ordered.isEmpty() -> if (anyBad) "部分云账户异常" else "云账户 ${clouds.size} 个正常"
            anyBad -> "部分节点异常"
            else -> "节点 ${ordered.size} 台正常"
        }
        val clk = QuotaFormat.clock(latestFetch)
        rv.setTextViewText(R.id.tv_so_status, "● $statusWord$pageTag" + if (clk.isNotBlank()) " · $clk" else "")
        rv.setTextColor(R.id.tv_so_status, if (anyBad) pal.warn else pal.good)
        return rv
    }

    // ------------------------------------------------------------------
    // Phase 3 语义色 / 位图辅助
    // ------------------------------------------------------------------

    /** 语义档位 → WidgetStyle.palette 具体色（全部走 palette，不硬编码明暗底色）。 */
    private fun toneColor(context: Context, tone: WidgetServerFormat.ToneKind): Int {
        val pal = WidgetStyle.palette(context)
        return when (tone) {
            WidgetServerFormat.ToneKind.GOOD -> pal.good
            WidgetServerFormat.ToneKind.WARN -> pal.warn
            WidgetServerFormat.ToneKind.ERR -> pal.error
            WidgetServerFormat.ToneKind.MUTED -> pal.muted
        }
    }

    /** 多段文案 + 逐段语义色（分隔符灰）。setTextViewText 接受 CharSequence，Spannable 着色在 RemoteViews 安全。 */
    private fun toneSpan(
        context: Context,
        parts: List<Pair<String, WidgetServerFormat.ToneKind>>,
    ): CharSequence {
        if (parts.isEmpty()) return ""
        val pal = WidgetStyle.palette(context)
        val sb = SpannableStringBuilder()
        parts.forEachIndexed { i, (text, tone) ->
            if (i > 0) {
                val start = sb.length
                sb.append(" · ")
                sb.setSpan(ForegroundColorSpan(pal.muted), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            val start = sb.length
            sb.append(text)
            sb.setSpan(ForegroundColorSpan(toneColor(context, tone)), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }

    /**
     * 负载条 Bitmap（RemoteViews 无法对 ProgressBar 逐态着色，也严禁对 ImageView 调 setTextColor；
     * 用 palette 轨道 + 语义色填充的位图替代，ImageView fitXY 轻微拉伸可接受）。
     */
    private fun loadBarBitmap(context: Context, pct: Double?, tone: WidgetServerFormat.ToneKind): Bitmap {
        val d = context.resources.displayMetrics.density
        val w = (140 * d).toInt().coerceAtLeast(56)
        val h = (5 * d).toInt().coerceAtLeast(8)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = h / 2f
        paint.color = WidgetStyle.palette(context).ringTrack
        canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, paint)
        val frac = ((pct ?: 0.0) / 100.0).coerceIn(0.0, 1.0)
        if (frac > 0.0) {
            paint.color = toneColor(context, tone)
            val fw = (w * frac).toFloat().coerceAtLeast(h.toFloat())
            canvas.drawRoundRect(RectF(0f, 0f, fw, h.toFloat()), r, r, paint)
        }
        return bmp
    }

    // ------------------------------------------------------------------
    // 高清位图绘制（与 App Compose Fluid Glass 同源）
    // ------------------------------------------------------------------

    /** 将 SourceRegistry 的平台矢量标 + 品牌圆底绘成高清抗锯齿 Bitmap。 */
    private fun brandBadgeBitmap(context: Context, sourceId: String?, sizePx: Int): Bitmap {
        val sz = sizePx.coerceAtLeast(36)
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val spec = sourceId?.let { SourceRegistry.byId(it) } ?: SourceRegistry.GLM
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = spec.brandColor.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawCircle(sz / 2f, sz / 2f, sz / 2f, bgPaint)
        val drawable = ContextCompat.getDrawable(context, spec.brandMark)?.mutate()
        if (drawable != null) {
            val inset = (sz * 0.21f).toInt()
            drawable.setBounds(inset, inset, sz - inset, sz - inset)
            drawable.draw(canvas)
        }
        return bmp
    }

    /** Fluid Glass 液态渐变圆环 + 居中大百分比。 */
    private fun ringBitmapLabeled(
        context: Context,
        percent: Int?,
        sizePx: Int,
        text: String,
        threshold: Int,
    ): Bitmap {
        val sz = sizePx.coerceAtLeast(96)
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val pal = WidgetStyle.palette(context)
        val stroke = sz * 0.105f
        val pad = stroke / 2f + 2f
        val rect = RectF(pad, pad, sz - pad, sz - pad)

        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = pal.ringTrack
        }
        canvas.drawArc(rect, 0f, 360f, false, track)

        if (percent != null) {
            val p = percent.coerceIn(0, 100)
            val (cStart, cEnd) = statusGradient(p, threshold)
            val prog = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
                shader = SweepGradient(sz / 2f, sz / 2f, intArrayOf(cStart, cEnd, cStart), null)
            }
            canvas.save()
            canvas.rotate(-90f, sz / 2f, sz / 2f)
            canvas.drawArc(rect, 0f, 360f * p / 100f, false, prog)
            canvas.restore()
        }

        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = sz * 0.27f
            isFakeBoldText = true
            color = if (percent == null) pal.muted else pal.text
        }
        val baseline = sz / 2f - (numPaint.descent() + numPaint.ascent()) / 2f
        canvas.drawText(text, sz / 2f, baseline, numPaint)
        return bmp
    }

    /** 7 天余额走势面积图：垂直渐变填充 + 预警水平虚线 + 末端光环锚点。 */
    private fun sparkBitmap(
        context: Context,
        samples: List<TrendMath.Sample>,
        wDp: Int,
        hDp: Int,
        withFill: Boolean,
        spanEnd: Long? = null,
        thresholdY: Double? = null,
    ): Bitmap? {
        if (samples.size < 2) return null
        val d = context.resources.displayMetrics.density
        val w = (wDp * d).toInt().coerceAtLeast(96)
        val h = (hDp * d).toInt().coerceAtLeast(32)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val pal = WidgetStyle.palette(context)
        val vMax = maxOf(samples.maxOf { it.value }, thresholdY ?: 0.0).coerceAtLeast(0.0) + 1e-9
        val t0 = samples.first().time
        val span = ((spanEnd ?: samples.last().time) - t0).coerceAtLeast(1L)
        val padX = 5f * d
        val padY = 5f * d
        val path = Path()
        var lastX = padX
        var lastY = h - padY
        samples.forEachIndexed { i, s ->
            val x = padX + (w - 2 * padX) * ((s.time - t0).toFloat() / span)
            val y = padY + (h - 2 * padY) * (1f - (s.value / vMax).toFloat())
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            lastX = x
            lastY = y
        }
        val strokeColor = Color.parseColor("#10B981")

        if (withFill) {
            val fill = Path(path)
            fill.lineTo(lastX, h.toFloat())
            fill.lineTo(padX, h.toFloat())
            fill.close()
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    Color.argb(72, 16, 185, 129),
                    Color.argb(0, 16, 185, 129),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawPath(fill, fillPaint)
        }

        if (thresholdY != null && thresholdY > 0.0 && thresholdY < vMax) {
            val ty = padY + (h - 2 * padY) * (1f - (thresholdY / vMax).toFloat())
            val warnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f * d
                color = pal.warn
                alpha = 165
                pathEffect = DashPathEffect(floatArrayOf(4f * d, 3f * d), 0f)
            }
            canvas.drawLine(padX, ty, w - padX, ty, warnPaint)
        }

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.1f * d
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = strokeColor
        }
        canvas.drawPath(path, linePaint)

        // 末端发光锚点
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(70, 16, 185, 129)
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = strokeColor
        }
        canvas.drawCircle(lastX, lastY, 4.5f * d, haloPaint)
        canvas.drawCircle(lastX, lastY, 2.4f * d, dotPaint)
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
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun detailPendingIntent(context: Context, appWidgetId: Int, monitorId: String): PendingIntent {
        val intent = Intent(context, MonitorDetailActivity::class.java).apply {
            putExtra(MonitorDetailActivity.EXTRA_MONITOR_ID, monitorId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context, 4000 + appWidgetId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun mainPendingIntent(context: Context, appWidgetId: Int, inst: MonitorInstanceEntity?): PendingIntent =
        if (inst != null) detailPendingIntent(context, appWidgetId, inst.id)
        else configPendingIntent(context, appWidgetId)

    private fun refreshPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val intent = Intent(context, QuotaWidgetLargeProvider::class.java).apply {
            action = QuotaWidgetLargeProvider.ACTION_REFRESH
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        return PendingIntent.getBroadcast(
            context, 2000 + appWidgetId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun cyclePendingIntent(context: Context, appWidgetId: Int, delta: Int): PendingIntent {
        val intent = Intent(context, QuotaWidgetLargeProvider::class.java).apply {
            action = QuotaWidgetLargeProvider.ACTION_CYCLE_PAGE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(QuotaWidgetLargeProvider.EXTRA_DELTA, delta)
        }
        val code = 3000 + appWidgetId * 2 + if (delta > 0) 1 else 0
        return PendingIntent.getBroadcast(
            context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

object WidgetUpdater {
    fun updateOne(context: Context, appWidgetId: Int) {
        val mgr = AppWidgetManager.getInstance(context)
        val info = mgr.getAppWidgetInfo(appWidgetId) ?: return
        if (info.provider.className != QuotaWidgetLargeProvider::class.java.name) return
        mgr.updateAppWidget(appWidgetId, WidgetRenderer.buildLarge(context, appWidgetId))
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
        val large = mgr.getAppWidgetIds(ComponentName(context, QuotaWidgetLargeProvider::class.java))
        for (id in large) {
            mgr.updateAppWidget(id, WidgetRenderer.buildLarge(context, id, showRefreshing, showNotice))
        }
    }
}

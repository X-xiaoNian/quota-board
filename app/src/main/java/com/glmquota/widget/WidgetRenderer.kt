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
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.glmquota.widget.adapter.MonitorAdapterRegistry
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
            return buildOverviewLarge(context, appWidgetId, bound, refreshing, notice)
        }
        val s = single(context, appWidgetId, refreshing, notice)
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
            val subText = when {
                st?.phase == MonitorStatusEntity.PHASE_FAIL -> "异常"
                primary == null -> "待刷新"
                primary.isBalance -> {
                    val burn = balanceBurn(context, inst, now)
                    burn?.daysLeft(primary.amountValue, threshold.toDouble())?.let { TrendMath.daysLabel(it) } ?: ""
                }
                else -> secondary?.pct?.let { "周 $it%" } ?: ""
            }
            val valText = when {
                primary == null -> "—"
                primary.isBalance && primary.amountValue < 0 ->
                    "−" + QuotaFormat.moneyUnit(primary.unit, kotlin.math.abs(primary.amountValue))
                else -> primary.compact
            }

            rv.setImageViewBitmap(markIds[i], brandBadgeBitmap(context, inst.sourceId, (20 * density).toInt()))
            rv.setTextViewText(nameIds[i], inst.name)
            rv.setTextColor(nameIds[i], pal.text)
            rv.setTextViewText(subIds[i], subText)
            rv.setTextColor(subIds[i], if (st?.phase == MonitorStatusEntity.PHASE_FAIL) pal.error else pal.muted)
            rv.setTextViewText(valIds[i], valText)
            rv.setTextColor(valIds[i], vmColor(context, primary, threshold))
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

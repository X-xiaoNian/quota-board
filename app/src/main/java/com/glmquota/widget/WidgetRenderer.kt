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
 * 唯一的 4×2 大尺寸 RemoteViews 渲染。
 * 同一规格内按主指标类型自动选版式：窗口型（百分比）→ 余量模式；余额型（AMOUNT）→ 计费模式
 * （金额 / 今日消耗 / 约 N 天 / 预警线；不出现 %、圆环、进度条、倒计时）。
 *
 * v14 多实例轮播：一个组件每页只展示一个监控实例，多实例按页循环切换
 * （不缩小字号、不压缩卡片、不用汇总列表）。渲染入口按 appWidgetId 读取
 * WidgetBinding 的 monitorId 列表，逐页取本地快照渲染；不读全局 sourceId /
 * 全局 snapshot，翻页不触发网络请求。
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
        val intent = Intent(context, QuotaWidgetLargeProvider::class.java).apply {
            action = QuotaWidgetLargeProvider.ACTION_REFRESH
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        return PendingIntent.getBroadcast(
            context, 2000 + appWidgetId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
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
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

object WidgetUpdater {
    /** 只刷新一个 widget，并按它的 provider 规格渲染（用于翻页后的定向更新）。 */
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

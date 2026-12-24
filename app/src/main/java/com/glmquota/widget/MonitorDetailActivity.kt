package com.glmquota.widget

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.RefreshEngine
import com.glmquota.widget.data.TrendMath
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.QBState
import com.glmquota.widget.ui.QBTheme
import com.glmquota.widget.ui.components.QBBrandBadge
import com.glmquota.widget.ui.components.QBDangerButton
import com.glmquota.widget.ui.components.QBFluidBar
import com.glmquota.widget.ui.components.QBFluidLevel
import com.glmquota.widget.ui.components.QBFluidRing
import com.glmquota.widget.ui.components.QBForecastSpark
import com.glmquota.widget.ui.components.QBHeatCalendar
import com.glmquota.widget.ui.components.QBMetricRow
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.QBSparkline
import com.glmquota.widget.ui.rememberReducedMotion
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 监控详情（v1.20 · 全量 Compose）：
 *  - 实例头（品牌标 + 名称 + 状态点）+ 主指标 Hero（金额条 / 百分比圆环）+ 指标明细
 *    + 24h 趋势 + 刷新历史；
 *  - 动作：刷新 / 重命名 / 启停 / 删除 / 预警线，全部 Compose 内联对话框，不再使用 Toast；
 *  - 返回上一页带页面切换动画。
 */
class MonitorDetailActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val monitorId = intent?.getStringExtra(EXTRA_MONITOR_ID)
        setContent {
            QBTheme {
                DetailScreen(
                    monitorId = monitorId,
                    onClose = {
                        finish()
                        QBMotion.closeWithTransition(this)
                    },
                )
            }
        }
    }

    companion object {
        const val EXTRA_MONITOR_ID = "extra_monitor_id"
    }
}

/** 页面单帧渲染所需数据（render() 一次取全，Compose 只做展示）。 */
private data class DetailState(
    val exists: Boolean,
    val instance: com.glmquota.widget.data.MonitorInstanceEntity? = null,
    val snapshot: com.glmquota.widget.data.MonitorSnapshotEntity? = null,
    val status: com.glmquota.widget.data.MonitorStatusEntity? = null,
    val burn: TrendMath.Burn? = null,
    val maxBalance: Double? = null,
    val trendStat: Triple<Int, Double, Double>? = null, // 24h：条数 / 均值 / 最低
    val trendSeries: List<Float> = emptyList(), // 24h pct 序列，供走势图
    val heat: List<TrendMath.HeatDay> = emptyList(), // v1.33 近 30 天热力日历
    val spike: TrendMath.Spike? = null, // v1.33 异常消耗提醒
    val forecast: TrendMath.Forecast? = null, // v1.33 线性回归预测线
    val history: List<com.glmquota.widget.data.MonitorHistoryEntity> = emptyList(),
)

@Composable
private fun DetailScreen(monitorId: String?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()

    var state by remember { mutableStateOf(DetailState(exists = monitorId != null)) }
    var refreshing by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showThreshold by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    fun render() {
        val id = monitorId ?: return
        val inst = MonitorRepository.monitor(ctx, id) ?: run {
            state = DetailState(exists = false)
            return
        }
        val snap = MonitorRepository.snapshot(ctx, id)
        val status = MonitorRepository.status(ctx, id)
        val now = System.currentTimeMillis()
        val primary = snap?.primary()
        val burn = if (primary?.type == MetricType.AMOUNT) {
            val samples = MonitorRepository.trendOf(ctx, id, now - TrendMath.DAY_MS * 7)
                .map { TrendMath.Sample(it.time, it.value ?: 0.0) }
            TrendMath.burn(samples, now)
        } else null
        val maxBalance = if (primary?.type == MetricType.AMOUNT) {
            MonitorRepository.trendOf(ctx, id, now - TrendMath.DAY_MS * 30)
                .mapNotNull { it.value }
                .maxOrNull()
        } else null
        val daySamples = MonitorRepository.trendOf(ctx, id, now - TrendMath.DAY_MS)
            .mapNotNull { it.pct }
        val trendStat = if (daySamples.isNotEmpty()) {
            Triple(daySamples.size, daySamples.average(), daySamples.min().toDouble())
        } else null
        val trendSeries = daySamples.map { it.toFloat() }
        val trend30 = MonitorRepository.trendOf(ctx, id, now - TrendMath.DAY_MS * 30)
        // v1.34：余量型（QUOTA）的日历热力用「周窗口剩余百分比」日差，不再用 5 小时窗口的 pct。
        val heatSamples = if (primary?.type == MetricType.AMOUNT) {
            trend30.map { TrendMath.Sample(it.time, it.value ?: 0.0) }
        } else {
            val weekly = trend30.mapNotNull { r -> r.weeklyPct?.let { w -> TrendMath.Sample(r.time, w.toDouble()) } }
            weekly.ifEmpty { trend30.map { TrendMath.Sample(it.time, it.pct?.toDouble() ?: 0.0) } }
        }
        val heat = TrendMath.heat(heatSamples, now, 30)
        val spike = TrendMath.spike(heatSamples, now)
        val forecast = TrendMath.forecast(heatSamples, now, inst.lowThreshold.toDouble())
        state = DetailState(
            exists = true,
            instance = inst,
            snapshot = snap,
            status = status,
            burn = burn,
            maxBalance = maxBalance,
            trendStat = trendStat,
            trendSeries = trendSeries,
            heat = heat,
            spike = spike,
            forecast = forecast,
            history = MonitorRepository.historyOf(ctx, id, 20),
        )
    }

    fun refresh() {
        val id = monitorId ?: return
        if (refreshing) return
        refreshing = true
        Thread {
            RefreshEngine.manualRefreshOne(ctx, id)
            (ctx as? Activity)?.runOnUiThread {
                refreshing = false
                render()
            }
        }.start()
    }

    LaunchedEffect(Unit) { render() }
    if (!state.exists) {
        LaunchedEffect(state.exists) { onClose() }
        Box(Modifier.fillMaxSize().background(qb.bg))
        return
    }
    val inst = state.instance ?: return
    val snap = state.snapshot
    val status = state.status
    val phase = status?.phase ?: MonitorStatusEntity.PHASE_IDLE
    val primary = snap?.primary()
    val low = inst.lowThreshold

    val dotColor = when {
        phase == MonitorStatusEntity.PHASE_FAIL -> qb.err
        snap == null -> qb.muted
        primaryRemainingPct(primary)?.let { it < low } == true -> qb.warn
        else -> qb.success
    }
    val statusLine = when (phase) {
        MonitorStatusEntity.PHASE_RUNNING -> stringResource(R.string.home_state_running)
        MonitorStatusEntity.PHASE_FAIL -> "异常：" + (status?.lastError?.ifBlank { null } ?: "刷新失败")
        MonitorStatusEntity.PHASE_OK -> "正常 · 上次刷新 " + QuotaFormat.clock(status?.lastAttemptAt ?: 0L)
        else -> stringResource(R.string.home_note_wait)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(qb.bg)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = QB.Space.s5),
    ) {
        Spacer(Modifier.height(QB.Space.s3 + QB.Space.s2))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(QB.Radius.small))
                    .background(qb.tile)
                    .clickable { onClose() }
                    .padding(horizontal = QB.Space.s3, vertical = QB.Space.s2),
            ) { Text(stringResource(R.string.action_back), color = qb.muted, fontSize = QB.Type.body) }
            Spacer(Modifier.width(QB.Space.s3))
            Text(
                stringResource(R.string.detail_title),
                color = qb.ink,
                fontSize = QB.Type.title,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 实例头 ────────────────────────────────────────────────
        QBSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QBBrandBadge(inst.sourceId, size = 40.dp)
                Spacer(Modifier.width(QB.Space.s3))
                Column(Modifier.weight(1f)) {
                    Text(inst.name, color = qb.ink, fontSize = QB.Type.section, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                        Spacer(Modifier.width(QB.Space.s1))
                        Text(statusLine, color = qb.muted, fontSize = QB.Type.caption)
                    }
                }
                Text(
                    if (snap == null || snap.fetchedAt <= 0) "" else "数据更新于 " + QuotaFormat.dateTime(snap.fetchedAt),
                    color = qb.caption,
                    fontSize = QB.Type.caption,
                )
            }
            Spacer(Modifier.height(QB.Space.s3))
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(QB.Space.s2)) {
                ActionPill(stringResource(R.string.action_refresh_now), qb.btn, qb.btnInk, Modifier.weight(1f), enabled = !refreshing) { refresh() }
                ActionPill(stringResource(R.string.action_edit), qb.tile, qb.ink, Modifier.weight(1f)) { showRename = true }
                ActionPill(
                    if (inst.enabled) "停用" else "启用",
                    qb.tile,
                    qb.ink,
                    Modifier.weight(1f),
                ) {
                    MonitorRepository.setEnabled(ctx, inst.id, !inst.enabled)
                    render()
                }
                ActionPill(stringResource(R.string.action_delete), qb.errSoft, qb.err, Modifier.weight(1f)) { showDelete = true }
            }
            Spacer(Modifier.height(QB.Space.s2))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.tile)
                    .clickable { showThreshold = true }
                    .padding(horizontal = QB.Space.s3, vertical = QB.Space.s2),
            ) {
                Text(thresholdLine(primary?.type, low), color = qb.muted, fontSize = QB.Type.caption)
                Spacer(Modifier.weight(1f))
                Text("›", color = qb.caption, fontSize = 16.sp)
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 主指标 Hero ───────────────────────────────────────────
        if (primary != null && primary.type == MetricType.AMOUNT) {
            AmountHero(state = state, cur = primary.currentValue, low = low, reduced = reduced)
        } else {
            PercentHero(
                primary = primary,
                second = snap?.second(),
                low = low,
                label = primary?.label,
                reduced = reduced,
            )
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 指标明细 ──────────────────────────────────────────────
        QBSectionCard(title = stringResource(R.string.detail_metrics_title)) {
            val metrics = snap?.metrics() ?: emptyList()
            if (metrics.isEmpty()) {
                Text("尚未获取到数据，点击上方「立即刷新」。", color = qb.muted, fontSize = QB.Type.caption)
            } else {
                metrics.forEach { m ->
                    val valueText = if (m.type == MetricType.AMOUNT) {
                        val unit = m.unit.uppercase(Locale.US)
                        if (unit == "CNY" || unit.isEmpty()) {
                            QuotaFormat.moneyYuan(m.currentValue)
                        } else {
                            QuotaFormat.moneyUnit(m.unit, m.currentValue) + "（${m.currentValue}）"
                        }
                    } else {
                        (m.remainingPercent?.roundToInt()?.toString() ?: "—") + "%" +
                            " · 剩余 " + QuotaFormat.number(m.currentValue.toLong()) +
                            " / " + QuotaFormat.number(m.totalValue.toLong())
                    }
                    QBMetricRow(
                        label = m.label.ifBlank { m.id.removeSuffix("_main") },
                        value = valueText,
                        valueTone = metricTone(qb, m, low),
                    )
                    if (m.resetAt > 0) {
                        Text(
                            QuotaFormat.resetText(m.resetAt),
                            color = qb.caption,
                            fontSize = QB.Type.caption,
                            modifier = Modifier.padding(start = QB.Space.s1),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 24h 趋势 ──────────────────────────────────────────────
        QBSectionCard(title = stringResource(R.string.detail_trend_title)) {
            val stat = state.trendStat
            val series = state.trendSeries
            if (stat == null || series.size < 2) {
                Text(stringResource(R.string.detail_trend_empty), color = qb.muted, fontSize = QB.Type.caption)
            } else {
                QBSparkline(
                    points = series,
                    stroke = qb.btn,
                    fill = true,
                    modifier = Modifier.height(56.dp),
                )
                Spacer(Modifier.height(QB.Space.s2))
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    QBTrendChip(String.format(Locale.US, "低 %.0f%%", stat.third), qb.warn)
                    QBTrendChip(String.format(Locale.US, "均 %.1f%%", stat.second), qb.ink)
                    QBTrendChip(String.format(Locale.US, "现 %.0f%%", series.last()), qb.btn)
                }
                Spacer(Modifier.height(QB.Space.s2))
                Text(
                    stringResource(
                        R.string.detail_trend_stat,
                        stat.first.toString(),
                        String.format(Locale.US, "%.1f", stat.second),
                        String.format(Locale.US, "%.1f", stat.third),
                    ),
                    color = qb.muted,
                    fontSize = QB.Type.caption,
                )
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 数据洞察（v1.33）──────────────────────────────────────
        InsightSection(state = state, isAmount = primary?.type == MetricType.AMOUNT, low = low)
        Spacer(Modifier.height(QB.Space.s4))

        // ── 刷新历史 ──────────────────────────────────────────────
        QBSectionCard(title = stringResource(R.string.detail_history_title)) {
            if (state.history.isEmpty()) {
                Text(stringResource(R.string.detail_history_empty), color = qb.muted, fontSize = QB.Type.caption)
            } else {
                state.history.forEach { h ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = QB.Space.s1)) {
                        Text(QuotaFormat.clock(h.time), color = qb.muted, fontSize = QB.Type.caption, modifier = Modifier.width(44.dp))
                        Text(h.source, color = qb.caption, fontSize = QB.Type.caption, modifier = Modifier.width(52.dp))
                        Text(
                            if (h.ok) "✓" else "✗",
                            color = if (h.ok) qb.success else qb.err,
                            fontSize = QB.Type.caption,
                            modifier = Modifier.width(20.dp),
                        )
                        Text(
                            h.message.ifBlank { if (h.ok) "成功" else "失败" },
                            color = qb.caption,
                            fontSize = QB.Type.caption,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(36.dp))
    }

    // ── 对话框 ────────────────────────────────────────────────────
    if (showRename) {
        QBInputDialog(
            title = stringResource(R.string.action_edit),
            initial = inst.name,
            onDismiss = { showRename = false },
        ) { newName ->
            MonitorRepository.setName(ctx, inst.id, newName.trim().ifBlank { inst.name })
            showRename = false
            render()
        }
    }
    if (showThreshold) {
        QBInputDialog(
            title = thresholdLine(primary?.type, low),
            initial = low.toString(),
            numeric = true,
            onDismiss = { showThreshold = false },
        ) { v ->
            v.trim().toIntOrNull()?.let { MonitorRepository.setLowThreshold(ctx, inst.id, it) }
            showThreshold = false
            render()
        }
    }
    if (showDelete) {
        QBConfirmDialog(
            title = stringResource(R.string.action_delete),
            body = stringResource(R.string.detail_delete_confirm, inst.name),
            onDismiss = { showDelete = false },
        ) {
            MonitorRepository.deleteMonitor(ctx, inst.id)
            showDelete = false
            onClose()
        }
    }
}

private fun primaryRemainingPct(primary: com.glmquota.widget.data.MonitorMetric?): Double? =
    primary?.takeIf { it.type != MetricType.AMOUNT }?.remainingPercent

private fun thresholdLine(type: MetricType?, low: Int): String = when (type) {
    MetricType.AMOUNT -> "余额预警线：" + QuotaFormat.moneyYuan(low.toDouble()) + "（低于此值黄色提醒）"
    else -> "低量阈值：$low%（低于此值黄色提醒）"
}

private fun metricTone(qb: com.glmquota.widget.ui.QBColors, m: com.glmquota.widget.data.MonitorMetric, low: Int): Color? =
    when {
        m.type == MetricType.AMOUNT && m.currentValue < 0 -> qb.err
        m.type == MetricType.AMOUNT && m.currentValue < low -> qb.warn
        m.remainingPercent != null && m.remainingPercent < low -> qb.warn
        else -> null
    }

// ── 数据洞察（v1.33）：异常消耗 / 热力日历 / 预测线 ──────────────────────────

@Composable
private fun InsightSection(state: DetailState, isAmount: Boolean, low: Int) {
    val qb = LocalQBColors.current
    val fmt: (Double) -> String =
        if (isAmount) { v -> QuotaFormat.moneyYuan(v) } else { v -> String.format(Locale.US, "%.1f%%", v) }
    QBSectionCard(title = stringResource(R.string.detail_insight_title)) {
        val sp = state.spike
        if (sp != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.warnSoft)
                    .padding(horizontal = QB.Space.s3, vertical = QB.Space.s2),
            ) {
                Text(
                    stringResource(
                        R.string.detail_spike_banner,
                        fmt(sp.todaySpend),
                        fmt(sp.baseline),
                        String.format(Locale.US, "%.1f", sp.ratio),
                    ),
                    color = qb.warn,
                    fontSize = QB.Type.caption,
                )
            }
            Spacer(Modifier.height(QB.Space.s3))
        }
        val top = state.heat.maxByOrNull { it.spend }?.spend ?: 0.0
        val total = state.heat.sumOf { it.spend }
        if (total > 0.0) {
            Text(
                stringResource(R.string.detail_heat_summary, fmt(total), fmt(top)),
                color = qb.muted,
                fontSize = QB.Type.caption,
            )
            Spacer(Modifier.height(QB.Space.s2))
        }
        QBHeatCalendar(days = state.heat, fmt = fmt)
        val f = state.forecast
        if (f != null) {
            Spacer(Modifier.height(QB.Space.s3))
            if (f.daysToThreshold <= 0.0) {
                Text(stringResource(R.string.detail_forecast_reached), color = qb.warn, fontSize = QB.Type.caption)
            } else {
                if (isAmount) {
                    val spark = state.burn?.spark?.map { it.value.toFloat() } ?: emptyList()
                    if (spark.size >= 2) {
                        QBForecastSpark(points = spark, threshold = low.toFloat())
                        Spacer(Modifier.height(QB.Space.s1))
                    }
                }
                Text(
                    stringResource(
                        R.string.detail_forecast_line,
                        TrendMath.daysLabel(f.daysToThreshold),
                        QuotaFormat.dateTime(f.atTime),
                    ),
                    color = qb.ink,
                    fontSize = QB.Type.caption,
                )
            }
        } else if (total > 0.0) {
            Spacer(Modifier.height(QB.Space.s2))
            Text(stringResource(R.string.detail_forecast_none), color = qb.muted, fontSize = QB.Type.caption)
        }
    }
}

// ── Hero：金额型 ────────────────────────────────────────────────────────────

@Composable
private fun AmountHero(state: DetailState, cur: Double, low: Int, reduced: Boolean) {
    val qb = LocalQBColors.current
    QBSectionCard(title = stringResource(R.string.home_cap_balance)) {
        Row(verticalAlignment = Alignment.Bottom) {
            if (cur < 0) {
                Text("−", color = qb.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(2.dp))
            }
            Text(
                QuotaFormat.moneyUnit("CNY", abs(cur)),
                style = QB.Type.numeric(QB.Type.title),
                color = qb.ink,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(QB.Space.s2))
        val maxBal = state.maxBalance
        Spacer(Modifier.height(QB.Space.s3))
        QBFluidLevel(
            level = QBFluid.amountLevel(cur, low.toDouble()),
            tone = QBFluid.toneFor(
                daysLeft = state.burn?.daysLeft(cur, low.toDouble()),
                threshold = low.toFloat(),
                negative = cur < 0,
            ),
            warningLine = QBFluid.warningLine(low.toDouble(), cur),
            height = 64.dp,
            reduced = reduced,
        )
        Spacer(Modifier.height(QB.Space.s2))
        Text(
            if (maxBal != null && maxBal > 0) {
                "峰值 " + QuotaFormat.moneyYuan(maxBal) + " · 预警线 " + QuotaFormat.moneyYuan(low.toDouble())
            } else {
                "预警线 " + QuotaFormat.moneyYuan(low.toDouble())
            },
            color = qb.caption,
            fontSize = QB.Type.caption,
        )
        val spark = state.burn?.spark?.map { it.value.toFloat() } ?: emptyList()
        if (spark.size >= 2) {
            Spacer(Modifier.height(QB.Space.s3))
            QBSparkline(points = spark, stroke = if (cur < low) qb.warn else qb.btn, fill = true)
            Spacer(Modifier.height(QB.Space.s2))
            state.burn?.todaySpend?.let {
                QBMetricRow(label = stringResource(R.string.home_burn_today, QuotaFormat.moneyYuan(it)), value = "")
            }
            state.burn?.avgDailySpend?.let {
                QBMetricRow(label = stringResource(R.string.home_burn_avg, QuotaFormat.moneyYuan(it)), value = "")
            }
            state.burn?.daysLeft(cur, low.toDouble())?.let {
                QBMetricRow(
                    label = stringResource(R.string.home_burn_left, TrendMath.daysLabel(it)),
                    value = "",
                    valueTone = if (it <= 7.0) qb.warn else qb.success,
                )
            }
        }
    }
}

// ── Hero：百分比型 ──────────────────────────────────────────────────────────

@Composable
private fun PercentHero(
    primary: com.glmquota.widget.data.MonitorMetric?,
    second: com.glmquota.widget.data.MonitorMetric?,
    low: Int,
    label: String?,
    reduced: Boolean,
) {
    val qb = LocalQBColors.current
    QBSectionCard(title = stringResource(R.string.home_cap_quota)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QBFluidRing(
                percent = primaryRemainingPct(primary)?.toFloat(),
                label = label?.ifBlank { null } ?: "剩余",
                tone = QBFluid.toneFor(
                    percent = primaryRemainingPct(primary)?.toFloat(),
                    threshold = low.toFloat(),
                ),
                size = 84.dp,
                stroke = 8.dp,
                reduced = reduced,
            )
            Spacer(Modifier.width(QB.Space.s4))
            Column(Modifier.weight(1f)) {
                QBFluidBar(
                    fraction = ((primaryRemainingPct(primary) ?: 0.0) / 100.0).toFloat(),
                    tone = QBFluid.toneFor(
                        percent = primaryRemainingPct(primary)?.toFloat(),
                        threshold = low.toFloat(),
                    ),
                    height = 8.dp,
                    reduced = reduced,
                )
                Spacer(Modifier.height(QB.Space.s2))
                Text(
                    primary?.let {
                        (it.remainingPercent?.roundToInt()?.toString() ?: "—") + "%" +
                            " · 剩余 " + QuotaFormat.number(it.currentValue.toLong()) +
                            " / " + QuotaFormat.number(it.totalValue.toLong())
                    } ?: stringResource(R.string.home_note_wait),
                    color = qb.muted,
                    fontSize = QB.Type.caption,
                )
                second?.let {
                    Spacer(Modifier.height(QB.Space.s3))
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                it.label.ifBlank { it.id.removeSuffix("_main") },
                                color = qb.ink,
                                fontSize = QB.Type.caption,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                (it.remainingPercent?.roundToInt()?.toString() ?: "—") + "%",
                                color = if ((it.remainingPercent ?: 100.0) < low) qb.warn else qb.ink,
                                fontSize = QB.Type.caption,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.height(QB.Space.s1))
                        QBFluidBar(
                            fraction = ((it.remainingPercent ?: 0.0) / 100.0).toFloat(),
                            tone = QBFluid.toneFor(
                                percent = it.remainingPercent?.toFloat(),
                                threshold = low.toFloat(),
                            ),
                            height = 7.dp,
                            reduced = reduced,
                        )
                    }
                }
            }
        }
    }
}

// ── 通用小件 ────────────────────────────────────────────────────────────────

@Composable
private fun ActionPill(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(QB.Radius.button))
            .background(bg)
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = QB.Space.s2),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) fg else fg.copy(alpha = 0.45f), fontSize = QB.Type.caption, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QBTrendChip(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(QB.Radius.small))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = QB.Space.s2, vertical = QB.Space.s1),
    ) {
        Text(text, color = color, fontSize = QB.Type.caption, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QBInputDialog(
    title: String,
    initial: String,
    numeric: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val qb = LocalQBColors.current
    var value by remember { mutableStateOf(initial) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(QB.Radius.card))
                .background(qb.surface)
                .padding(QB.Space.s4),
        ) {
            Text(title, color = qb.ink, fontSize = QB.Type.section, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(QB.Space.s3))
            BasicTextField(
                value = value,
                onValueChange = { if (!numeric || it.isEmpty() || it.matches(Regex("-?\\d*"))) value = it },
                singleLine = true,
                textStyle = TextStyle(color = qb.ink, fontSize = QB.Type.body),
                cursorBrush = SolidColor(qb.btn),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.inputBg)
                    .padding(horizontal = QB.Space.s3, vertical = QB.Space.s3),
            )
            Spacer(Modifier.height(QB.Space.s3))
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(QB.Space.s2)) {
                Box(Modifier.weight(1f)) {
                    QBSecondaryButtonPill(stringResource(R.string.action_cancel)) { onDismiss() }
                }
                Box(Modifier.weight(1f)) {
                    QBPrimaryButton(stringResource(R.string.action_verify_and_save)) { onConfirm(value) }
                }
            }
        }
    }
}

@Composable
private fun QBSecondaryButtonPill(text: String, onClick: () -> Unit) {
    val qb = LocalQBColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(QB.Radius.button))
            .background(qb.tile)
            .clickable { onClick() }
            .padding(vertical = QB.Space.s3),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = qb.ink, fontSize = QB.Type.section, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QBConfirmDialog(title: String, body: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val qb = LocalQBColors.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(QB.Radius.card))
                .background(qb.surface)
                .padding(QB.Space.s4),
        ) {
            Text(title, color = qb.ink, fontSize = QB.Type.section, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(QB.Space.s2))
            Text(body, color = qb.muted, fontSize = QB.Type.caption, lineHeight = 17.sp)
            Spacer(Modifier.height(QB.Space.s3))
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(QB.Space.s2)) {
                Box(Modifier.weight(1f)) {
                    QBSecondaryButtonPill(stringResource(R.string.action_cancel)) { onDismiss() }
                }
                Box(Modifier.weight(1f)) {
                    QBDangerButton(stringResource(R.string.action_confirm)) { onConfirm() }
                }
            }
        }
    }
}

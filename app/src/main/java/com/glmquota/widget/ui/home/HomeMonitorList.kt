package com.glmquota.widget.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.QuotaFormat
import com.glmquota.widget.R
import com.glmquota.widget.adapter.AliyunCloudAdapter
import com.glmquota.widget.adapter.ServerAgentAdapter
import com.glmquota.widget.adapter.SourceCategory
import com.glmquota.widget.adapter.SourceRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.TrendMath
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.components.QBBrandBadge
import com.glmquota.widget.ui.components.QBFluidBar
import com.glmquota.widget.ui.components.QBIcon
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.QBStatTile
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** 该行是否为服务器节点实例（SERVER_NODE）。 */
internal fun isServerRow(row: MonitorRepository.HomeRow): Boolean =
    SourceRegistry.byId(row.instance.sourceId)?.category == SourceCategory.SERVER_NODE

/** 该行是否为云账户实例（CLOUD_ACCOUNT）。 */
internal fun isCloudRow(row: MonitorRepository.HomeRow): Boolean =
    SourceRegistry.byId(row.instance.sourceId)?.category == SourceCategory.CLOUD_ACCOUNT

internal fun needsAttention(row: MonitorRepository.HomeRow): Boolean {
    if (!row.instance.enabled) return false
    val phase = row.status?.phase ?: MonitorStatusEntity.PHASE_IDLE
    if (phase == MonitorStatusEntity.PHASE_FAIL) return true
    val primary = row.snapshot?.primary() ?: return false
    return when {
        primary.type == MetricType.AMOUNT -> primary.currentValue < row.instance.lowThreshold
        isServerRow(row) -> {
            val ms = row.snapshot.metrics()
            val worst = ms.filter {
                it.type == MetricType.USAGE_PERCENT &&
                    (it.id == ServerAgentAdapter.METRIC_MEM || it.id.startsWith(ServerAgentAdapter.METRIC_DISK_PREFIX))
            }.mapNotNull { it.remainingPercent }.maxOrNull() ?: primary.remainingPercent
            worst != null && worst >= row.instance.lowThreshold
        }
        isCloudRow(row) -> {
            primary.type == MetricType.DURATION && primary.unit == "天" && primary.currentValue <= QBFluid.EXPIRY_ALERT_AT
        }
        else -> primary.remainingPercent != null && primary.remainingPercent < row.instance.lowThreshold
    }
}

// ── 全部监控一览分组卡片 ────────────────────────────────────────────────────

@Composable
internal fun InstanceGroupCard(
    rows: List<MonitorRepository.HomeRow>,
    burnMap: Map<String, TrendMath.Burn>,
    reduced: Boolean,
    onOpen: (String) -> Unit,
) {
    val qb = LocalQBColors.current
    val shape = RoundedCornerShape(QB.Radius.card)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(qb.surface)
            .border(1.dp, qb.stroke, shape),
    ) {
        rows.forEachIndexed { idx, row ->
            InstanceRow(
                row = row,
                burn = burnMap[row.instance.id],
                reduced = reduced,
                onOpen = { onOpen(row.instance.id) },
            )
            if (idx < rows.lastIndex) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 60.dp, end = QB.Space.s4)
                        .height(1.dp)
                        .background(qb.stroke),
                )
            }
        }
    }
}

@Composable
private fun InstanceRow(
    row: MonitorRepository.HomeRow,
    burn: TrendMath.Burn?,
    reduced: Boolean,
    onOpen: () -> Unit,
) {
    val qb = LocalQBColors.current
    val inst = row.instance
    val snap = row.snapshot
    val phase = row.status?.phase ?: MonitorStatusEntity.PHASE_IDLE
    val primary = snap?.primary()
    val isServer = isServerRow(row)
    val isCloud = isCloudRow(row)
    val isAmount = primary?.type == MetricType.AMOUNT && !isServer && !isCloud
    val pct = primary?.takeIf { !isAmount }?.remainingPercent
    val curAmt = primary?.takeIf { isAmount }?.currentValue
    val serverMetrics = if (isServer) snap?.metrics().orEmpty() else emptyList()
    val memPct = serverMetrics.firstOrNull { it.id == ServerAgentAdapter.METRIC_MEM }?.remainingPercent
    val cpuPct = serverMetrics.firstOrNull { it.id == ServerAgentAdapter.METRIC_CPU }?.remainingPercent
    val diskPct = serverMetrics.firstOrNull { it.id == ServerAgentAdapter.METRIC_DISK_ROOT }?.remainingPercent
    val rttVal = serverMetrics.firstOrNull { it.id == ServerAgentAdapter.METRIC_RTT }?.currentValue
    val worstServerPct = listOfNotNull(memPct, diskPct).maxOrNull() ?: cpuPct
    val serverLoad = worstServerPct?.let { QBFluid.loadStateOf(it) }

    val cloudMetrics = if (isCloud) snap?.metrics().orEmpty() else emptyList()
    val daysLeft = primary?.takeIf { it.type == MetricType.DURATION && it.unit == "天" }?.currentValue
    val cloudCoupon = if (isCloud) {
        cloudMetrics.firstOrNull { it.id == "coupon_second" || it.id == "credit_second" }
            ?: cloudMetrics.firstOrNull { it.type == MetricType.AMOUNT }
    } else null
    val cloudDailySpend = if (isCloud) {
        cloudMetrics.firstOrNull { it.id == AliyunCloudAdapter.METRIC_DAILY_SPEND }
    } else null
    val cloudEstDays = if (cloudCoupon != null && cloudCoupon.currentValue > 0.0 &&
        cloudDailySpend != null && cloudDailySpend.currentValue > 0.0
    ) {
        (cloudCoupon.currentValue / cloudDailySpend.currentValue).roundToInt().coerceAtLeast(0)
    } else null
    val effectiveCloudDays = daysLeft ?: cloudEstDays?.toDouble()

    val valueTone = when {
        !inst.enabled -> qb.muted
        phase == MonitorStatusEntity.PHASE_FAIL -> qb.err
        isServer -> when (serverLoad) {
            QBFluid.FluidState.ALERT -> qb.err
            QBFluid.FluidState.CAUTION -> qb.warn
            else -> qb.ink
        }
        isCloud -> when {
            effectiveCloudDays == null -> qb.ink
            effectiveCloudDays <= QBFluid.EXPIRY_ALERT_AT -> qb.err
            effectiveCloudDays <= QBFluid.EXPIRY_CAUTION_AT -> qb.warn
            else -> qb.ink
        }
        isAmount && curAmt != null && curAmt < 0 -> qb.err
        isAmount && curAmt != null && curAmt < inst.lowThreshold -> qb.warn
        !isAmount && pct != null && pct < inst.lowThreshold -> qb.warn
        else -> qb.ink
    }

    val subText = when {
        !inst.enabled -> stringResource(R.string.home_state_disabled)
        phase == MonitorStatusEntity.PHASE_RUNNING -> stringResource(R.string.home_state_running)
        phase == MonitorStatusEntity.PHASE_FAIL -> "异常 · " + (row.status?.lastError?.ifBlank { null } ?: "刷新失败")
        isServer && snap != null -> {
            val clk = if (snap.fetchedAt > 0) QuotaFormat.clock(snap.fetchedAt) else ""
            listOfNotNull(
                rttVal?.takeIf { it > 0 }?.let { "${it.roundToInt()} ms" },
                cpuPct?.let { "C ${it.roundToInt()}%" },
                diskPct?.let { "D ${it.roundToInt()}%" },
                clk.takeIf { it.isNotEmpty() },
            ).joinToString(" · ").ifEmpty { stringResource(R.string.home_note_wait) }
        }
        isCloud && snap != null -> {
            val clk = if (snap.fetchedAt > 0) QuotaFormat.clock(snap.fetchedAt) else ""
            val money = cloudCoupon?.let { QuotaFormat.moneyUnit(it.unit, it.currentValue) }
            val daysPart = when {
                daysLeft != null -> if (daysLeft <= 0.0) "已到期" else "剩 ${daysLeft.roundToInt()} 天"
                cloudEstDays != null -> "约剩 $cloudEstDays 天"
                else -> null
            }
            listOfNotNull(daysPart, money, clk.takeIf { it.isNotEmpty() })
                .joinToString(" · ").ifEmpty { stringResource(R.string.home_note_wait) }
        }
        isAmount && curAmt != null -> {
            val days = burn?.daysLeft(curAmt, inst.lowThreshold.toDouble())?.let { TrendMath.daysLabel(it) }
            val clk = if (snap.fetchedAt > 0) QuotaFormat.clock(snap.fetchedAt) else ""
            listOfNotNull(days, clk.takeIf { it.isNotEmpty() }).joinToString(" · ")
                .ifEmpty { "预警线 ${QuotaFormat.moneyUnit(primary?.unit, inst.lowThreshold.toDouble())}" }
        }
        !isAmount && snap != null -> {
            val weekly = MonitorMetric.weeklyOf(snap.metrics())?.remainingPercent?.roundToInt()
            val clk = if (snap.fetchedAt > 0) QuotaFormat.clock(snap.fetchedAt) else ""
            listOfNotNull(
                weekly?.let { "周余 $it%" },
                clk.takeIf { it.isNotEmpty() },
            ).joinToString(" · ").ifEmpty { stringResource(R.string.home_note_wait) }
        }
        else -> stringResource(R.string.home_note_wait)
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val rowBg by animateColorAsState(
        targetValue = if (pressed) qb.tile.copy(alpha = 0.6f) else Color.Transparent,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "rowPressBg",
    )
    val chevronDx by animateDpAsState(
        targetValue = if (pressed && !reduced) 3.dp else 0.dp,
        animationSpec = if (reduced) snap() else QBMotion.springSnappy(),
        label = "rowChevronDx",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(interactionSource = interaction, indication = null) { onOpen() }
            .padding(horizontal = QB.Space.s4, vertical = 14.dp)
            .alpha(if (inst.enabled) 1f else 0.55f),
    ) {
        QBBrandBadge(inst.sourceId, size = 36.dp)
        Spacer(Modifier.width(QB.Space.s3))
        Column(Modifier.weight(1f)) {
            Text(
                inst.name,
                color = qb.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                subText,
                color = if (phase == MonitorStatusEntity.PHASE_FAIL) qb.err else qb.muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(QB.Space.s3))
        Column(horizontalAlignment = Alignment.End) {
            if (isAmount && curAmt != null) {
                val formatted = if (curAmt < 0) {
                    "−" + QuotaFormat.moneyUnit(primary?.unit, abs(curAmt))
                } else {
                    QuotaFormat.moneyUnit(primary?.unit, curAmt)
                }
                Text(
                    formatted,
                    style = QB.Type.numeric(16.sp),
                    color = valueTone,
                    fontWeight = FontWeight.Bold,
                )
            } else if (isServer && snap != null) {
                val barPct = memPct ?: cpuPct
                Text(
                    when {
                        barPct != null -> "${barPct.roundToInt()}%"
                        rttVal != null && rttVal > 0 -> "${rttVal.roundToInt()} ms"
                        else -> "—"
                    },
                    style = QB.Type.numeric(16.sp),
                    color = valueTone,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                QBFluidBar(
                    fraction = ((barPct ?: 0.0) / 100.0).toFloat(),
                    tone = QBFluid.loadToneFor(barPct ?: 0.0, failed = phase == MonitorStatusEntity.PHASE_FAIL),
                    height = 4.dp,
                    reduced = reduced,
                    modifier = Modifier.width(48.dp),
                )
            } else if (isCloud && snap != null) {
                Text(
                    when {
                        daysLeft != null && daysLeft <= 0.0 -> "到期"
                        daysLeft != null -> "剩 ${daysLeft.roundToInt()}天"
                        cloudEstDays != null -> "约 ${cloudEstDays}天"
                        cloudCoupon != null -> QuotaFormat.moneyUnit(cloudCoupon.unit, cloudCoupon.currentValue)
                        else -> "—"
                    },
                    style = QB.Type.numeric(16.sp),
                    color = valueTone,
                    fontWeight = FontWeight.Bold,
                )
            } else if (pct != null) {
                Text(
                    "${pct.roundToInt()}%",
                    style = QB.Type.numeric(16.sp),
                    color = valueTone,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                QBFluidBar(
                    fraction = (pct / 100.0).toFloat(),
                    tone = QBFluid.toneFor(
                        percent = pct.toFloat(),
                        threshold = inst.lowThreshold.toFloat(),
                        failed = phase == MonitorStatusEntity.PHASE_FAIL,
                    ),
                    height = 4.dp,
                    reduced = reduced,
                    modifier = Modifier.width(48.dp),
                )
            } else {
                Text("—", color = qb.caption, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.width(6.dp))
        QBIcon(
            id = R.drawable.ic_qb_chevron_right,
            tint = if (pressed) qb.brand else qb.caption,
            size = 16.dp,
            modifier = Modifier.graphicsLayer { translationX = chevronDx.toPx() },
        )
    }
}

// ── 消耗洞察榜 & 花费汇总 ───────────────────────────────────────────────────

internal data class BurnRank(
    val id: String,
    val sourceId: String,
    val name: String,
    val amount: Double,
    val unit: String? = null,
    val percent: Boolean = false,
)

@Composable
internal fun BurnRankCard(items: List<BurnRank>, onOpen: (String) -> Unit) {
    val qb = LocalQBColors.current
    val amountItems = items.filter { !it.percent }.sortedByDescending { it.amount }.take(5)
    val quotaItems = items.filter { it.percent }.sortedByDescending { it.amount }.take(5)
    if (amountItems.isEmpty() && quotaItems.isEmpty()) return
    QBSectionCard(title = stringResource(R.string.home_burn_rank_title)) {
        Text(stringResource(R.string.home_burn_rank_note), color = qb.muted, fontSize = 11.sp)
        if (amountItems.isNotEmpty()) {
            Spacer(Modifier.height(QB.Space.s3))
            Text(
                stringResource(R.string.home_burn_rank_group_amount),
                color = qb.secondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(QB.Space.s1))
            BurnRankGroup(amountItems, onOpen)
        }
        if (quotaItems.isNotEmpty()) {
            Spacer(Modifier.height(QB.Space.s3))
            Text(
                stringResource(R.string.home_burn_rank_group_quota),
                color = qb.secondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(QB.Space.s1))
            BurnRankGroup(quotaItems, onOpen)
        }
    }
}

@Composable
private fun BurnRankGroup(items: List<BurnRank>, onOpen: (String) -> Unit) {
    val qb = LocalQBColors.current
    val max = items.maxOf { it.amount }.takeIf { it > 0.0 } ?: 1.0
    val barBrush = Brush.horizontalGradient(listOf(QBFluid.healthy.start, QBFluid.healthy.end))
    val topBrush = Brush.horizontalGradient(listOf(QBFluid.caution.start, QBFluid.caution.end))
    items.forEachIndexed { i, it ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(QB.Radius.small))
                .clickable { onOpen(it.id) }
                .padding(vertical = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (i == 0) qb.warnSoft else qb.tile),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "${i + 1}",
                    style = QB.Type.numeric(11.sp),
                    color = if (i == 0) qb.warn else qb.muted,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(QB.Space.s2))
            Column(Modifier.weight(1f)) {
                Text(it.name, color = qb.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(qb.tile),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth((it.amount / max).toFloat().coerceIn(0.06f, 1f))
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (i == 0) topBrush else barBrush),
                    )
                }
            }
            Spacer(Modifier.width(QB.Space.s3))
            Text(
                if (it.percent) String.format(Locale.US, "%.1f%%", it.amount)
                else QuotaFormat.moneyUnit(it.unit, it.amount),
                style = QB.Type.numeric(13.sp),
                color = qb.ink,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

internal data class AccountSpendSlice(
    val id: String,
    val sourceId: String,
    val name: String,
    val spend30: Double,
)

internal data class CurrencySpendSummary(
    val unit: String,
    val today: Double,
    val week: Double,
    val month: Double,
    val slices: List<AccountSpendSlice>,
)

@Composable
internal fun SpendSummaryCard(
    summaries: List<CurrencySpendSummary>,
    onOpen: (String) -> Unit,
) {
    val qb = LocalQBColors.current
    QBSectionCard(title = "多平台花费汇总") {
        summaries.forEachIndexed { idx, s ->
            if (idx > 0) {
                Spacer(Modifier.height(QB.Space.s4))
                Box(Modifier.fillMaxWidth().height(1.dp).background(qb.stroke))
                Spacer(Modifier.height(QB.Space.s3))
            }
            if (summaries.size > 1) {
                Text(
                    "币种 · ${s.unit}",
                    color = qb.muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(QB.Space.s2))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBStatTile(
                    label = "今日总计",
                    value = QuotaFormat.moneyUnit(s.unit, s.today),
                    modifier = Modifier.weight(1f),
                )
                QBStatTile(
                    label = "近 7 日",
                    value = QuotaFormat.moneyUnit(s.unit, s.week),
                    modifier = Modifier.weight(1f),
                )
                QBStatTile(
                    label = "近 30 日",
                    value = QuotaFormat.moneyUnit(s.unit, s.month),
                    valueTone = qb.brand,
                    modifier = Modifier.weight(1f),
                )
            }
            if (s.slices.isNotEmpty() && s.month > 0.0) {
                Spacer(Modifier.height(QB.Space.s3))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(qb.tile),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    s.slices.forEach { sl ->
                        val frac = (sl.spend30 / s.month).toFloat().coerceAtLeast(0.04f)
                        Box(
                            Modifier
                                .weight(frac)
                                .fillMaxHeight()
                                .background(QB.Brand.fg(sl.sourceId)),
                        )
                    }
                }
                Spacer(Modifier.height(QB.Space.s2))
                s.slices.take(5).forEach { sl ->
                    val pct = (sl.spend30 / s.month * 100.0).roundToInt()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onOpen(sl.id) }
                            .padding(vertical = 4.dp),
                    ) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(QB.Brand.fg(sl.sourceId)),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            sl.name,
                            color = qb.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${QuotaFormat.moneyUnit(s.unit, sl.spend30)} · $pct%",
                            style = QB.Type.numeric(12.sp),
                            color = qb.secondary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

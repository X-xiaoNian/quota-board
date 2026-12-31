package com.glmquota.widget.ui.detail

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.glmquota.widget.data.MonitorHistoryEntity
import com.glmquota.widget.data.MonitorInstanceEntity
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorSnapshotEntity
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.TrendMath
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBColors
import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBState
import com.glmquota.widget.ui.components.QBBrandBadge
import com.glmquota.widget.ui.components.QBElevatedCard
import com.glmquota.widget.ui.components.QBFluidBar
import com.glmquota.widget.ui.components.QBFluidLevel
import com.glmquota.widget.ui.components.QBFluidRing
import com.glmquota.widget.ui.components.QBForecastSpark
import com.glmquota.widget.ui.components.QBHeatCalendar
import com.glmquota.widget.ui.components.QBIcon
import com.glmquota.widget.ui.components.QBMoneyText
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSecondaryButton
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.QBSparkline
import com.glmquota.widget.ui.components.QBStatTile
import com.glmquota.widget.ui.components.QBStatusChip
import com.glmquota.widget.ui.components.qbPressable
import com.glmquota.widget.ui.home.ServerLoadBar
import com.glmquota.widget.ui.home.formatServerQuantity
import com.glmquota.widget.ui.home.serverTileValue
import com.glmquota.widget.ui.qbEnterReveal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class LinkedServerNode(
    val instance: MonitorInstanceEntity,
    val snapshot: MonitorSnapshotEntity?,
    val status: MonitorStatusEntity?,
    val trend24h: List<Float>,
)

internal data class DetailState(
    val exists: Boolean,
    val instance: MonitorInstanceEntity? = null,
    val snapshot: MonitorSnapshotEntity? = null,
    val status: MonitorStatusEntity? = null,
    val burn: TrendMath.Burn? = null,
    val maxBalance: Double? = null,
    val trendStat: Triple<Int, Double, Double>? = null,
    val trendSeries: List<Float> = emptyList(),
    val heat: List<TrendMath.HeatDay> = emptyList(),
    val spike: TrendMath.Spike? = null,
    val forecast: TrendMath.Forecast? = null,
    val history: List<MonitorHistoryEntity> = emptyList(),
    val isTopPinned: Boolean = false,
    val linkedNodes: List<LinkedServerNode> = emptyList(),
    val allServerNodes: List<MonitorInstanceEntity> = emptyList(),
)

@Composable
internal fun DetailActionTile(
    @DrawableRes icon: Int,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    bg: Color? = null,
    onClick: () -> Unit,
) {
    val qb = LocalQBColors.current
    val fg = tint ?: qb.ink
    val container = bg ?: qb.tile
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .qbPressable(haptic = true, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
    ) {
        QBIcon(id = icon, tint = fg, size = 17.dp)
        Spacer(Modifier.height(5.dp))
        Text(
            label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun primaryRemainingPct(primary: MonitorMetric?): Double? =
    primary?.takeIf { it.type != MetricType.AMOUNT }?.remainingPercent

internal fun isServerDetail(sourceId: String): Boolean =
    SourceRegistry.byId(sourceId)?.category == SourceCategory.SERVER_NODE

internal fun isCloudDetail(sourceId: String): Boolean =
    SourceRegistry.byId(sourceId)?.category == SourceCategory.CLOUD_ACCOUNT

internal fun thresholdLine(type: MetricType?, unit: String?, low: Int, isServer: Boolean = false): String = when {
    isServer -> "占用预警线：≥ $low%"
    type == MetricType.AMOUNT -> "余额预警线：" + QuotaFormat.moneyUnit(unit, low.toDouble())
    else -> "低量阈值：$low%"
}

internal fun metricTone(
    qb: QBColors,
    m: MonitorMetric,
    low: Int,
    isServer: Boolean = false,
    isCloud: Boolean = false,
): Color? =
    when {
        isCloud -> when {
            m.type == MetricType.DURATION && m.unit == "天" -> when {
                m.currentValue <= QBFluid.EXPIRY_ALERT_AT -> qb.err
                m.currentValue <= QBFluid.EXPIRY_CAUTION_AT -> qb.warn
                else -> null
            }
            m.type == MetricType.AMOUNT && m.currentValue < 0 -> qb.err
            else -> null
        }
        m.type == MetricType.AMOUNT && m.currentValue < 0 -> qb.err
        m.type == MetricType.AMOUNT && m.currentValue < low -> qb.warn
        isServer -> {
            val pct = m.remainingPercent
            val errLine = maxOf(low + 10, 90).coerceAtMost(95).toDouble()
            when {
                pct == null -> null
                pct >= errLine -> qb.err
                pct >= low.toDouble() -> qb.warn
                else -> null
            }
        }
        m.remainingPercent != null && m.remainingPercent < low -> qb.warn
        else -> null
    }

internal fun metricValueText(m: MonitorMetric): String = when {
    m.type == MetricType.AMOUNT -> QuotaFormat.moneyUnit(m.unit, m.currentValue)
    m.type == MetricType.USAGE_PERCENT ->
        buildString {
            append((m.remainingPercent ?: 0.0).roundToInt())
            append("%")
            if (m.totalValue > 0.0) {
                append(" · ")
                append(formatServerQuantity(m.currentValue, m.totalValue, m.unit))
            }
        }
    m.id == ServerAgentAdapter.METRIC_NET ->
        String.format(Locale.US, "↓%,.1f · ↑%,.1f KB/s", m.currentValue, m.totalValue)
    m.id == ServerAgentAdapter.METRIC_RTT -> "${m.currentValue.roundToInt()} ms"
    m.id == ServerAgentAdapter.METRIC_UPTIME -> QuotaFormat.durationText(m.currentValue)
    m.id == ServerAgentAdapter.METRIC_LOAD -> String.format(Locale.US, "%,.2f", m.currentValue)
    else -> "${m.remainingPercent?.roundToInt() ?: m.currentValue.roundToInt()}%"
}

internal fun cloudMetricText(m: MonitorMetric): String = when {
    m.id.startsWith("diag_") && m.id.endsWith("_info") -> m.unit.ifBlank { "异常" }
    m.id.startsWith("inst_") && m.id.endsWith("_info") ->
        (if (m.currentValue >= 1.0) "● " else "○ ") + m.unit.ifBlank { "未知" }
    m.type == MetricType.DURATION && m.unit == "天" ->
        if (m.currentValue <= 0.0) "已到期" else String.format(Locale.US, "剩 %,.0f 天", m.currentValue)
    m.type == MetricType.AMOUNT -> QuotaFormat.moneyUnit(m.unit, m.currentValue)
    m.type == MetricType.STATUS ->
        if (m.unit.isNotBlank()) String.format(Locale.US, "%,.0f ${m.unit}", m.currentValue)
        else String.format(Locale.US, "%,.0f", m.currentValue)
    else -> QuotaFormat.number(m.currentValue.toLong())
}

// ── 云账户 Hero & 关联节点 ──────────────────────────────────────────────────

@Composable
internal fun CloudHero(
    sourceId: String,
    primary: MonitorMetric?,
    snap: MonitorSnapshotEntity?,
    status: MonitorStatusEntity?,
    phase: Int,
    reduced: Boolean,
) {
    val qb = LocalQBColors.current
    val failed = phase == MonitorStatusEntity.PHASE_FAIL
    val metrics = snap?.metrics().orEmpty()
    fun metric(id: String): MonitorMetric? = metrics.firstOrNull { it.id == id }
    val days = primary?.takeIf { it.type == MetricType.DURATION && it.unit == "天" }?.currentValue
    val expired = days != null && days <= 0.0
    val coupon = metric("coupon_second") ?: metric("credit_second")
    val dailySpend = metric(AliyunCloudAdapter.METRIC_DAILY_SPEND)
    val monthSpend = metric(AliyunCloudAdapter.METRIC_MONTH_SPEND)
    val balance = metric("balance_second")
    val instances = metric("instances_second")
    val estDays = if (coupon != null && coupon.currentValue > 0.0 && dailySpend != null && dailySpend.currentValue > 0.0) {
        (coupon.currentValue / dailySpend.currentValue).roundToInt().coerceAtLeast(0)
    } else null
    val effectiveDays = days ?: estDays?.toDouble()
    val bigTone = when {
        failed -> qb.err
        expired || (effectiveDays ?: 999.0) <= QBFluid.EXPIRY_ALERT_AT -> qb.err
        (effectiveDays ?: 999.0) <= QBFluid.EXPIRY_CAUTION_AT -> qb.warn
        else -> qb.ink
    }
    val deductSummary = buildString {
        if (coupon != null && coupon.totalValue > coupon.currentValue + 0.005) {
            val deducted = (coupon.totalValue - coupon.currentValue).coerceAtLeast(0.0)
            append("锚定 ${QuotaFormat.moneyUnit(coupon.unit, coupon.totalValue)} − 已扣 ${QuotaFormat.moneyUnit(coupon.unit, deducted)}")
        }
        if (days != null && estDays != null) {
            if (isNotEmpty()) append(" · ")
            append("按日均约剩 $estDays 天")
        } else if (days == null && estDays != null) {
            if (isNotEmpty()) append(" · ")
            append("按日均估算 · 未设到期日")
        }
    }

    QBElevatedCard(
        glowColor = QB.Brand.fg(sourceId),
        refreshing = false,
        flashKey = 0,
        modifier = Modifier.qbEnterReveal(index = 1, reduced = reduced),
    ) {
        Column {
            Text("到期与赠金", color = qb.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(QB.Space.s3))
            Row(verticalAlignment = Alignment.Bottom) {
                val showUnitDays = (days != null && !expired) || (days == null && estDays != null)
                Text(
                    when {
                        days != null && expired -> "到期"
                        days != null -> "剩 ${days.roundToInt()}"
                        estDays != null -> "约剩 $estDays"
                        coupon != null -> QuotaFormat.moneyUnit(coupon.unit, coupon.currentValue)
                        else -> "—"
                    },
                    style = QB.Type.numeric(if (expired || (days == null && estDays == null)) 34.sp else 44.sp),
                    color = bigTone,
                    fontWeight = FontWeight.Bold,
                )
                if (showUnitDays) {
                    Spacer(Modifier.width(6.dp))
                    Text("天", color = qb.muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                }
            }
            primary?.resetAt?.takeIf { it > 0 }?.let { ts ->
                Spacer(Modifier.height(2.dp))
                Text(
                    "到期日 " + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ts)),
                    color = qb.muted,
                    fontSize = 12.sp,
                )
            }
            if (deductSummary.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(deductSummary, color = qb.secondary, fontSize = 11.sp)
            }
            Spacer(Modifier.height(QB.Space.s4))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBStatTile(
                    label = "赠金余额",
                    value = coupon?.let { QuotaFormat.moneyUnit(it.unit, it.currentValue) } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                if (balance != null) {
                    QBStatTile(
                        label = "现金余额",
                        value = QuotaFormat.moneyUnit(balance.unit, balance.currentValue),
                        modifier = Modifier.weight(1f),
                    )
                }
                QBStatTile(
                    label = "运行实例",
                    value = instances?.let {
                        if (it.unit.isNotBlank()) "${it.currentValue.roundToInt()} ${it.unit}"
                        else it.currentValue.roundToInt().toString()
                    } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                if (balance == null) {
                    QBStatTile(
                        label = "上次刷新",
                        value = QuotaFormat.clock(status?.lastAttemptAt ?: 0L).ifBlank { "—" },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (dailySpend != null || monthSpend != null) {
                Spacer(Modifier.height(QB.Space.s2))
                Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                    dailySpend?.let { ds ->
                        QBStatTile(
                            label = ds.label.ifBlank { "昨日计费" },
                            value = QuotaFormat.moneyUnit(ds.unit, ds.currentValue),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    monthSpend?.let { ms ->
                        QBStatTile(
                            label = ms.label.ifBlank { "本月累计" },
                            value = QuotaFormat.moneyUnit(ms.unit, ms.currentValue),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            if (balance != null) {
                Spacer(Modifier.height(QB.Space.s2))
                QBStatTile(
                    label = "上次刷新",
                    value = QuotaFormat.clock(status?.lastAttemptAt ?: 0L).ifBlank { "—" },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun CloudLinkedNodesSection(
    linkedNodes: List<LinkedServerNode>,
    hasAnyServerNode: Boolean,
    reduced: Boolean,
    onOpenNode: (String) -> Unit,
    onManageLinks: () -> Unit,
    onAddServerNode: () -> Unit,
) {
    val qb = LocalQBColors.current
    QBSectionCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                "实例监控（CPU / 内存 / 磁盘 / 网络）",
                color = qb.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (linkedNodes.isEmpty() && !hasAnyServerNode) "+ 部署探针" else "关联节点",
                color = qb.brand,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(qb.brandSoft)
                    .clickable {
                        if (linkedNodes.isEmpty() && !hasAnyServerNode) onAddServerNode() else onManageLinks()
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        Spacer(Modifier.height(QB.Space.s3))

        if (linkedNodes.isEmpty()) {
            Text(
                "关联服务器上的轻量 qb-agent 探针后，这里会直接展示每台实例的 CPU、内存、磁盘、实时网速与 24h 负载折线图。",
                color = qb.muted,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(QB.Space.s3))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                if (hasAnyServerNode) {
                    QBPrimaryButton(
                        text = "关联已有节点",
                        modifier = Modifier.weight(1f),
                        height = 40.dp,
                    ) { onManageLinks() }
                    QBSecondaryButton(
                        text = "新增节点",
                        modifier = Modifier.weight(1f),
                        height = 40.dp,
                    ) { onAddServerNode() }
                } else {
                    QBPrimaryButton(
                        text = "添加服务器节点（qb-agent）",
                        modifier = Modifier.fillMaxWidth(),
                        height = 42.dp,
                    ) { onAddServerNode() }
                }
            }
            return@QBSectionCard
        }

        linkedNodes.forEachIndexed { idx, node ->
            if (idx > 0) Spacer(Modifier.height(QB.Space.s3))
            val mList = node.snapshot?.metrics().orEmpty()
            fun sm(id: String) = mList.firstOrNull { it.id == id }
            val mem = sm(ServerAgentAdapter.METRIC_MEM)
            val cpu = sm(ServerAgentAdapter.METRIC_CPU)
            val disk = sm(ServerAgentAdapter.METRIC_DISK_ROOT)
            val net = sm(ServerAgentAdapter.METRIC_NET)
            val load = sm(ServerAgentAdapter.METRIC_LOAD)
            val rtt = sm(ServerAgentAdapter.METRIC_RTT)
            val failed = node.status?.phase == MonitorStatusEntity.PHASE_FAIL
            val memLoadState = mem?.remainingPercent?.let { QBFluid.loadStateOf(it) }
            val nodeChipState = when {
                !node.instance.enabled -> QBState.FAIL
                failed -> QBState.WARN
                memLoadState == QBFluid.FluidState.ALERT -> QBState.WARN
                memLoadState == QBFluid.FluidState.CAUTION -> QBState.LOW
                else -> QBState.OK
            }
            val nodeChipLabel = when {
                !node.instance.enabled -> "已停用"
                failed -> "离线"
                memLoadState == QBFluid.FluidState.ALERT -> "高负载"
                memLoadState == QBFluid.FluidState.CAUTION -> "偏高"
                node.snapshot != null -> rtt?.currentValue?.takeIf { it > 0 }?.let { "${it.roundToInt()} ms" } ?: "在线"
                else -> "待刷新"
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.tile)
                    .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                    .qbPressable(haptic = true) { onOpenNode(node.instance.id) }
                    .padding(QB.Space.s3),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QBBrandBadge(node.instance.sourceId, size = 28.dp)
                    Spacer(Modifier.width(QB.Space.s2))
                    Column(Modifier.weight(1f)) {
                        Text(
                            node.instance.name,
                            color = qb.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        node.snapshot?.level?.takeIf { it.isNotBlank() }?.let { lv ->
                            Text(lv, color = qb.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.width(QB.Space.s2))
                    QBStatusChip(state = nodeChipState, label = nodeChipLabel)
                    Spacer(Modifier.width(6.dp))
                    Text("›", color = qb.muted, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                }

                Spacer(Modifier.height(QB.Space.s3))
                ServerLoadBar("内存", mem, low = node.instance.lowThreshold, failed = failed, showQuantity = true, reduced = reduced)
                Spacer(Modifier.height(6.dp))
                ServerLoadBar("CPU", cpu, low = node.instance.lowThreshold, failed = failed, showQuantity = false, reduced = reduced)
                disk?.let {
                    Spacer(Modifier.height(6.dp))
                    ServerLoadBar("磁盘", it, low = node.instance.lowThreshold, failed = failed, showQuantity = true, reduced = reduced)
                }
                Spacer(Modifier.height(QB.Space.s2))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(QB.Space.s3),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Load ${serverTileValue(load)}", color = qb.secondary, fontSize = 11.sp)
                    Text(
                        "网速 ${serverTileValue(net)}",
                        color = qb.secondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (node.trend24h.size >= 2) {
                    Spacer(Modifier.height(QB.Space.s2))
                    val stroke = when (QBFluid.loadStateOf(node.trend24h.last().toDouble())) {
                        QBFluid.FluidState.ALERT -> qb.err
                        QBFluid.FluidState.CAUTION -> qb.warn
                        else -> QBFluid.healthy.end
                    }
                    QBSparkline(
                        points = node.trend24h,
                        stroke = stroke,
                        fill = true,
                        modifier = Modifier.height(38.dp),
                    )
                }
            }
        }
    }
}

// ── 服务器 Hero & 24h 趋势 ──────────────────────────────────────────────────

@Composable
internal fun ServerHero(
    metrics: List<MonitorMetric>,
    status: MonitorStatusEntity?,
    phase: Int,
    low: Int,
    reduced: Boolean,
) {
    val qb = LocalQBColors.current
    val failed = phase == MonitorStatusEntity.PHASE_FAIL
    fun metric(id: String): MonitorMetric? = metrics.firstOrNull { it.id == id }
    val mem = metric(ServerAgentAdapter.METRIC_MEM)
    val swap = metric(ServerAgentAdapter.METRIC_SWAP)
    val cpu = metric(ServerAgentAdapter.METRIC_CPU)
    val disk = metric(ServerAgentAdapter.METRIC_DISK_ROOT)

    QBElevatedCard(
        glowColor = QB.Brand.fg(ServerAgentAdapter.SOURCE_ID),
        refreshing = false,
        flashKey = 0,
        modifier = Modifier.qbEnterReveal(index = 1, reduced = reduced),
    ) {
        Column {
            Text("核心负载", color = qb.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(QB.Space.s3))
            ServerLoadBar("内存", mem, low = low, failed = failed, showQuantity = true, reduced = reduced)
            swap?.let {
                Spacer(Modifier.height(QB.Space.s2))
                ServerLoadBar("Swap", it, low = low, failed = failed, showQuantity = true, reduced = reduced)
            }
            Spacer(Modifier.height(QB.Space.s2))
            ServerLoadBar("CPU", cpu, low = low, failed = failed, showQuantity = false, reduced = reduced)
            disk?.let {
                Spacer(Modifier.height(QB.Space.s2))
                ServerLoadBar("磁盘", it, low = low, failed = failed, showQuantity = true, reduced = reduced)
            }
            Spacer(Modifier.height(QB.Space.s4))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBStatTile(label = "内存用量", value = serverQuantity(mem), modifier = Modifier.weight(1f))
                QBStatTile(label = "Swap", value = serverQuantity(swap), modifier = Modifier.weight(1f))
                QBStatTile(label = "磁盘", value = serverQuantity(disk), modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(QB.Space.s2))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBStatTile(label = "Load", value = serverTileValue(metric(ServerAgentAdapter.METRIC_LOAD)), modifier = Modifier.weight(1f))
                QBStatTile(label = "Uptime", value = serverTileValue(metric(ServerAgentAdapter.METRIC_UPTIME)), modifier = Modifier.weight(1f))
                QBStatTile(label = "RTT", value = serverTileValue(metric(ServerAgentAdapter.METRIC_RTT)), modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(QB.Space.s2))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBStatTile(label = "流量", value = serverTileValue(metric(ServerAgentAdapter.METRIC_NET)), modifier = Modifier.weight(1f))
                QBStatTile(label = "上次刷新", value = QuotaFormat.clock(status?.lastAttemptAt ?: 0L), modifier = Modifier.weight(1f))
            }
        }
    }
}

private fun serverQuantity(m: MonitorMetric?): String = when {
    m == null -> "—"
    m.totalValue > 0.0 -> formatServerQuantity(m.currentValue, m.totalValue, m.unit)
    m.currentValue > 0.0 -> QuotaFormat.number(m.currentValue.toLong()) + " " + m.unit
    else -> "—"
}

@Composable
internal fun ServerTrendCard(state: DetailState, reduced: Boolean) {
    val qb = LocalQBColors.current
    val stat = state.trendStat
    val series = state.trendSeries
    if (stat == null || series.size < 2) {
        Text(stringResource(R.string.detail_trend_empty), color = qb.muted, fontSize = QB.Type.caption)
        return
    }
    val stroke = when (QBFluid.loadStateOf(series.last().toDouble())) {
        QBFluid.FluidState.ALERT -> qb.err
        QBFluid.FluidState.CAUTION -> qb.warn
        else -> QBFluid.healthy.end
    }
    QBSparkline(points = series, stroke = stroke, fill = true, modifier = Modifier.height(64.dp))
    Spacer(Modifier.height(QB.Space.s3))
    Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
        QBStatTile(
            label = "24h 峰值",
            value = String.format(Locale.US, "%.0f%%", stat.third),
            valueTone = qb.err,
            modifier = Modifier.weight(1f),
        )
        QBStatTile(
            label = "24h 均值",
            value = String.format(Locale.US, "%.1f%%", stat.second),
            modifier = Modifier.weight(1f),
        )
        QBStatTile(
            label = "当前占用",
            value = String.format(Locale.US, "%.0f%%", series.last()),
            valueTone = if (series.last() >= 80.0) qb.err else qb.success,
            modifier = Modifier.weight(1f),
        )
    }
}

// ── 数据洞察 · 余额 Hero · 百分比 Hero ────────────────────────────────────────

@Composable
internal fun InsightSection(state: DetailState, isAmount: Boolean, unit: String?, low: Int) {
    val qb = LocalQBColors.current
    val fmt: (Double) -> String =
        if (isAmount) { v -> QuotaFormat.moneyUnit(unit, v) } else { v -> String.format(Locale.US, "%.1f%%", v) }
    QBSectionCard(title = stringResource(R.string.detail_insight_title)) {
        val sp = state.spike
        if (sp != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.warnSoft)
                    .border(1.dp, qb.warn.copy(alpha = 0.25f), RoundedCornerShape(QB.Radius.input))
                    .padding(horizontal = QB.Space.s3, vertical = 10.dp),
            ) {
                Text(
                    stringResource(
                        R.string.detail_spike_banner,
                        fmt(sp.todaySpend),
                        fmt(sp.baseline),
                        String.format(Locale.US, "%.1f", sp.ratio),
                    ),
                    color = qb.warn,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.height(QB.Space.s3))
        }
        val top = state.heat.maxByOrNull { it.spend }?.spend ?: 0.0
        val total = state.heat.sumOf { it.spend }
        if (total > 0.0) {
            Text(
                stringResource(R.string.detail_heat_summary, fmt(total), fmt(top)),
                color = qb.secondary,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(QB.Space.s2))
        }
        QBHeatCalendar(days = state.heat, fmt = fmt)
        val f = state.forecast
        if (f != null) {
            Spacer(Modifier.height(QB.Space.s3))
            if (f.daysToThreshold <= 0.0) {
                Text(
                    stringResource(R.string.detail_forecast_reached),
                    color = qb.warn,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                if (isAmount) {
                    val spark = state.burn?.spark?.map { it.value.toFloat() } ?: emptyList()
                    if (spark.size >= 2) {
                        QBForecastSpark(points = spark, threshold = low.toFloat())
                        Spacer(Modifier.height(QB.Space.s2))
                    }
                }
                Text(
                    stringResource(
                        R.string.detail_forecast_line,
                        TrendMath.daysLabel(f.daysToThreshold),
                        QuotaFormat.dateTime(f.atTime),
                    ),
                    color = qb.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        } else if (total > 0.0) {
            Spacer(Modifier.height(QB.Space.s2))
            Text(stringResource(R.string.detail_forecast_none), color = qb.muted, fontSize = 12.sp)
        }
    }
}

@Composable
internal fun AmountHero(
    state: DetailState,
    cur: Double,
    unit: String?,
    low: Int,
    reduced: Boolean,
    refreshing: Boolean,
) {
    val qb = LocalQBColors.current
    val sym = QuotaFormat.currencySymbol(unit)
    val leftDays = state.burn?.daysLeft(cur, low.toDouble())
    QBSectionCard(title = stringResource(R.string.home_cap_balance)) {
        QBMoneyText(
            symbol = sym,
            amount = abs(cur),
            negative = cur < 0,
            size = 34.sp,
            color = if (cur < 0) qb.err else qb.ink,
        )
        Spacer(Modifier.height(QB.Space.s3))
        QBFluidLevel(
            level = QBFluid.amountLevel(cur, low.toDouble()),
            tone = QBFluid.toneFor(
                daysLeft = leftDays,
                threshold = low.toFloat(),
                negative = cur < 0,
            ),
            warningLine = QBFluid.warningLine(low.toDouble(), cur),
            warningLabel = "预警线 ${QuotaFormat.moneyUnit(unit, low.toDouble())}",
            height = 68.dp,
            reduced = reduced,
            refreshing = refreshing,
        )
        val maxBal = state.maxBalance
        Spacer(Modifier.height(QB.Space.s2))
        Text(
            if (maxBal != null && maxBal > 0) {
                "30 日峰值 ${QuotaFormat.moneyUnit(unit, maxBal)} · 预警线 ${QuotaFormat.moneyUnit(unit, low.toDouble())}"
            } else {
                "预警线 ${QuotaFormat.moneyUnit(unit, low.toDouble())}"
            },
            color = qb.caption,
            fontSize = 11.sp,
        )
        Spacer(Modifier.height(QB.Space.s3))
        Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
            QBStatTile(
                label = "今日消耗",
                value = state.burn?.todaySpend?.let { "−${QuotaFormat.moneyUnit(unit, it)}" } ?: "—",
                modifier = Modifier.weight(1f),
            )
            QBStatTile(
                label = "7日日均",
                value = state.burn?.avgDailySpend?.let { "−${QuotaFormat.moneyUnit(unit, it)}" } ?: "—",
                modifier = Modifier.weight(1f),
            )
            QBStatTile(
                label = "预计可用",
                value = leftDays?.let { TrendMath.daysLabel(it) } ?: "—",
                valueTone = when {
                    leftDays == null -> qb.ink
                    leftDays <= 3.0 -> qb.err
                    leftDays <= 7.0 -> qb.warn
                    else -> qb.success
                },
                modifier = Modifier.weight(1f),
            )
        }
        val spark = state.burn?.spark?.map { it.value.toFloat() } ?: emptyList()
        if (spark.size >= 2) {
            Spacer(Modifier.height(QB.Space.s3))
            QBSparkline(
                points = spark,
                stroke = if (cur < low) qb.warn else QBFluid.healthy.end,
                fill = true,
                modifier = Modifier.height(52.dp),
            )
        }
    }
}

@Composable
internal fun PercentHero(
    primary: MonitorMetric?,
    second: MonitorMetric?,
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
                size = 96.dp,
                stroke = 9.dp,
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
                    color = qb.secondary,
                    fontSize = 12.sp,
                )
                second?.let {
                    Spacer(Modifier.height(QB.Space.s3))
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                it.label.ifBlank { it.id.removeSuffix("_main") },
                                color = qb.ink,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                (it.remainingPercent?.roundToInt()?.toString() ?: "—") + "%",
                                style = QB.Type.numeric(12.sp),
                                color = if ((it.remainingPercent ?: 100.0) < low) qb.warn else qb.ink,
                                fontWeight = FontWeight.Bold,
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

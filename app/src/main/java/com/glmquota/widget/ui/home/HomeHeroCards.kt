package com.glmquota.widget.ui.home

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import com.glmquota.widget.adapter.SourceRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.QuotaWasteAdvisor
import com.glmquota.widget.data.TrendMath
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.QBState
import com.glmquota.widget.ui.components.QBBrandBadge
import com.glmquota.widget.ui.components.QBElevatedCard
import com.glmquota.widget.ui.components.QBFluidBar
import com.glmquota.widget.ui.components.QBFluidLevel
import com.glmquota.widget.ui.components.QBFluidRing
import com.glmquota.widget.ui.components.QBMetricRow
import com.glmquota.widget.ui.components.QBMoneyText
import com.glmquota.widget.ui.components.QBStatTile
import com.glmquota.widget.ui.components.QBStatusChip
import com.glmquota.widget.ui.components.qbPressable
import com.glmquota.widget.ui.qbAnimatedFloat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class HeroState { GOOD, LOW, FAIL, WAIT, DISABLED, RUNNING, DEBT }

@Composable
private fun heroWord(state: HeroState): String = when (state) {
    HeroState.GOOD -> stringResource(R.string.home_state_good)
    HeroState.LOW -> stringResource(R.string.home_state_low)
    HeroState.FAIL -> stringResource(R.string.home_state_fail)
    HeroState.WAIT -> stringResource(R.string.home_state_wait)
    HeroState.DISABLED -> stringResource(R.string.home_state_disabled)
    HeroState.RUNNING -> stringResource(R.string.home_state_running)
    HeroState.DEBT -> stringResource(R.string.home_state_balance_debt)
}

private fun heroQBState(state: HeroState): QBState = when (state) {
    HeroState.GOOD -> QBState.OK
    HeroState.LOW -> QBState.LOW
    HeroState.FAIL -> QBState.WARN
    HeroState.DEBT -> QBState.DEBT
    HeroState.RUNNING -> QBState.RUNNING
    HeroState.WAIT, HeroState.DISABLED -> QBState.FAIL
}

// ── Hero：剩余额度（窗口型 · 含「趁早用」防浪费徽章） ────────────────────────

@Composable
internal fun HeroQuotaCard(
    row: MonitorRepository.HomeRow,
    reduced: Boolean,
    refreshing: Boolean,
    flashKey: Int,
    parallaxX: Float,
    onOpenDetail: () -> Unit,
) {
    val qb = LocalQBColors.current
    val inst = row.instance
    val snap = row.snapshot
    val phase = row.status?.phase ?: MonitorStatusEntity.PHASE_IDLE
    val pct = snap?.primary()?.takeIf { it.type != MetricType.AMOUNT }?.remainingPercent
    val low = inst.lowThreshold
    val platformName = SourceRegistry.byId(inst.sourceId)?.displayName ?: inst.sourceId

    val state = when {
        !inst.enabled -> HeroState.DISABLED
        phase == MonitorStatusEntity.PHASE_RUNNING -> HeroState.RUNNING
        phase == MonitorStatusEntity.PHASE_FAIL -> HeroState.FAIL
        snap == null -> HeroState.WAIT
        pct != null && pct < low -> HeroState.LOW
        else -> HeroState.GOOD
    }
    val showWindows = state != HeroState.WAIT && state != HeroState.DISABLED
    val windows = snap?.metrics()?.filter { it.type != MetricType.AMOUNT } ?: emptyList()
    val tone = QBFluid.toneFor(
        percent = pct?.toFloat(),
        threshold = low.toFloat(),
        failed = state == HeroState.FAIL,
    )

    QBElevatedCard(
        glowColor = QB.Brand.fg(inst.sourceId),
        refreshing = refreshing,
        flashKey = flashKey,
        parallaxX = parallaxX,
        modifier = Modifier.qbPressable { onOpenDetail() },
    ) {
        Column(modifier = Modifier.alpha(if (state == HeroState.DISABLED) 0.58f else 1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QBBrandBadge(inst.sourceId, size = 34.dp)
                Spacer(Modifier.width(QB.Space.s3))
                Column(Modifier.weight(1f)) {
                    Text(
                        inst.name,
                        color = qb.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        platformName + if (snap != null && snap.fetchedAt > 0) " · ${QuotaFormat.clock(snap.fetchedAt)}" else "",
                        color = qb.muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
                if (state != HeroState.WAIT && state != HeroState.DISABLED) {
                    QBStatusChip(state = heroQBState(state), label = heroWord(state))
                }
            }

            Spacer(Modifier.height(QB.Space.s4))

            Row(verticalAlignment = Alignment.CenterVertically) {
                QBFluidRing(
                    percent = pct?.toFloat(),
                    label = stringResource(R.string.home_gauge_caption),
                    tone = tone,
                    size = 122.dp,
                    stroke = 10.dp,
                    reduced = reduced,
                )
                Spacer(Modifier.width(QB.Space.s4))
                Column(Modifier.weight(1f)) {
                    val hint = when (state) {
                        HeroState.GOOD -> stringResource(R.string.home_quota_hint_good)
                        HeroState.LOW -> stringResource(R.string.home_quota_hint_low)
                        HeroState.FAIL -> row.status?.lastError?.ifBlank { null }
                            ?: stringResource(R.string.home_state_fail)
                        HeroState.WAIT -> stringResource(R.string.home_hint_wait)
                        HeroState.DISABLED -> stringResource(R.string.home_hint_disabled)
                        HeroState.RUNNING -> stringResource(R.string.home_state_running)
                        HeroState.DEBT -> ""
                    }
                    Text(
                        hint,
                        color = when (state) {
                            HeroState.GOOD -> qb.success
                            HeroState.LOW -> qb.warn
                            HeroState.FAIL -> qb.err
                            else -> qb.secondary
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 19.sp,
                    )
                    val earliest = windows.filter { it.resetAt > 0 }.minByOrNull { it.resetAt }
                    if (showWindows && earliest != null) {
                        Spacer(Modifier.height(QB.Space.s2))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(qb.tile)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                QuotaFormat.resetText(earliest.resetAt),
                                color = qb.secondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            if (showWindows && windows.isNotEmpty()) {
                val now = System.currentTimeMillis()
                Spacer(Modifier.height(QB.Space.s4))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(QB.Radius.card - 4.dp))
                        .background(qb.tile.copy(alpha = if (qb.isDark) 0.55f else 0.7f))
                        .padding(QB.Space.s3),
                    verticalArrangement = Arrangement.spacedBy(QB.Space.s3),
                ) {
                    windows.forEach { m ->
                        val winPct = m.remainingPercent
                        val expiring = QuotaWasteAdvisor.isWindowExpiring(m, now)
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    m.label.ifBlank { m.id.removeSuffix("_main") },
                                    color = qb.ink,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (expiring) {
                                    Spacer(Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(Color(0xFF8B5CF6).copy(alpha = if (qb.isDark) 0.25f else 0.14f))
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    ) {
                                        Text(
                                            "趁早用",
                                            color = if (qb.isDark) Color(0xFFC4B5FD) else Color(0xFF6D28D9),
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                if (winPct != null) {
                                    Text(
                                        "${winPct.roundToInt()}%",
                                        style = QB.Type.numeric(12.sp),
                                        color = if (winPct < low) qb.warn else qb.ink,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            QBFluidBar(
                                fraction = ((winPct ?: 0.0) / 100.0).toFloat(),
                                tone = QBFluid.toneFor(
                                    percent = winPct?.toFloat(),
                                    threshold = low.toFloat(),
                                ),
                                height = 7.dp,
                                reduced = reduced,
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    winPct?.let {
                                        stringResource(
                                            R.string.home_win_foot_used,
                                            (100 - it).roundToInt().toString(),
                                            it.roundToInt().toString(),
                                        )
                                    } ?: stringResource(R.string.home_win_foot_count, QuotaFormat.number(m.currentValue.toLong())),
                                    color = qb.muted,
                                    fontSize = 11.sp,
                                )
                                if (m.resetAt > 0) {
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        QuotaFormat.resetText(m.resetAt),
                                        color = if (expiring) Color(0xFF8B5CF6) else qb.caption,
                                        fontSize = 10.sp,
                                        fontWeight = if (expiring) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ── Hero：服务器节点（SERVER_NODE · 负载反向语义） ──────────────────────────

/** 服务器指标 tile 的紧凑数值（Load / Uptime / RTT / 流量 / 占用%）。 */
fun serverTileValue(m: MonitorMetric?): String = when {
    m == null -> "—"
    m.id == ServerAgentAdapter.METRIC_LOAD -> String.format(Locale.US, "%,.2f", m.currentValue)
    m.id == ServerAgentAdapter.METRIC_RTT -> "${m.currentValue.roundToInt()} ms"
    m.id == ServerAgentAdapter.METRIC_UPTIME -> QuotaFormat.durationText(m.currentValue)
    m.id == ServerAgentAdapter.METRIC_NET ->
        String.format(Locale.US, "↓%,.1f · ↑%,.1f KB/s", m.currentValue, m.totalValue)
    m.remainingPercent != null -> "${m.remainingPercent.roundToInt()}%"
    else -> "—"
}

/** 格式化服务器指标总量（GiB 保留 1 位小数，MiB 取整）。 */
fun formatServerQuantity(current: Double, total: Double, unit: String): String =
    if (unit.equals("GiB", ignoreCase = true) || unit.equals("GB", ignoreCase = true)) {
        String.format(Locale.US, "%.1f/%.1f %s", current, total, unit)
    } else {
        "${QuotaFormat.number(current.toLong())}/${QuotaFormat.number(total.toLong())} $unit"
    }

/** 服务器 Hero 的单条负载条（占用越高越危险）。 */
@Composable
fun ServerLoadBar(
    label: String,
    metric: MonitorMetric?,
    low: Int,
    failed: Boolean,
    showQuantity: Boolean,
    reduced: Boolean,
) {
    val qb = LocalQBColors.current
    val pct = metric?.remainingPercent
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            color = qb.muted,
            fontSize = 12.sp,
            modifier = Modifier.width(52.dp),
        )
        QBFluidBar(
            fraction = ((pct ?: 0.0) / 100.0).toFloat(),
            tone = QBFluid.loadToneFor(pct ?: 0.0, failed = failed),
            height = 6.dp,
            reduced = reduced,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(QB.Space.s3))
        Text(
            when {
                pct == null -> "—"
                showQuantity && metric.unit.isNotBlank() && metric.totalValue > 0.0 ->
                    "${pct.roundToInt()}% · ${formatServerQuantity(metric.currentValue, metric.totalValue, metric.unit)}"
                else -> "${pct.roundToInt()}%"
            },
            style = QB.Type.numeric(12.sp),
            color = if (failed || QBFluid.loadStateOf(pct ?: 0.0) == QBFluid.FluidState.ALERT) qb.err else qb.ink,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun HeroServerCard(
    row: MonitorRepository.HomeRow,
    reduced: Boolean,
    refreshing: Boolean,
    flashKey: Int,
    parallaxX: Float,
    onOpenDetail: () -> Unit,
) {
    val qb = LocalQBColors.current
    val inst = row.instance
    val snap = row.snapshot
    val phase = row.status?.phase ?: MonitorStatusEntity.PHASE_IDLE
    val fail = phase == MonitorStatusEntity.PHASE_FAIL
    val running = phase == MonitorStatusEntity.PHASE_RUNNING
    val ms = snap?.metrics().orEmpty()
    fun metric(id: String): MonitorMetric? = ms.firstOrNull { it.id == id }
    val memM = metric(ServerAgentAdapter.METRIC_MEM)
    val cpuM = metric(ServerAgentAdapter.METRIC_CPU)
    val diskM = metric(ServerAgentAdapter.METRIC_DISK_ROOT)
    val memPct = memM?.remainingPercent
    val loadState = memPct?.let { QBFluid.loadStateOf(it) } ?: QBFluid.FluidState.STALE
    val platformName = SourceRegistry.byId(inst.sourceId)?.displayName ?: inst.sourceId

    QBElevatedCard(
        glowColor = QB.Brand.fg(inst.sourceId),
        refreshing = refreshing,
        flashKey = flashKey,
        parallaxX = parallaxX,
        modifier = Modifier.qbPressable { onOpenDetail() },
    ) {
        Column(modifier = Modifier.alpha(if (!inst.enabled) 0.58f else 1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QBBrandBadge(inst.sourceId, size = 34.dp)
                Spacer(Modifier.width(QB.Space.s3))
                Column(Modifier.weight(1f)) {
                    Text(
                        inst.name,
                        color = qb.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            fail -> row.status?.lastError?.ifBlank { null }
                                ?: stringResource(R.string.home_state_fail)
                            running -> stringResource(R.string.home_state_running)
                            !inst.enabled -> stringResource(R.string.home_state_disabled)
                            snap == null -> stringResource(R.string.home_note_wait)
                            else -> listOfNotNull(
                                platformName,
                                metric(ServerAgentAdapter.METRIC_RTT)?.currentValue
                                    ?.takeIf { it > 0 }?.let { "${it.roundToInt()} ms" },
                                if (snap.fetchedAt > 0) QuotaFormat.clock(snap.fetchedAt) else null,
                            ).joinToString(" · ").ifEmpty { platformName }
                        },
                        color = if (fail) qb.err else qb.muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
                if (fail || running || snap != null) {
                    QBStatusChip(
                        state = when {
                            !inst.enabled -> QBState.FAIL
                            fail -> QBState.WARN
                            running -> QBState.RUNNING
                            loadState == QBFluid.FluidState.ALERT -> QBState.WARN
                            loadState == QBFluid.FluidState.CAUTION -> QBState.LOW
                            else -> QBState.OK
                        },
                        label = when {
                            !inst.enabled -> stringResource(R.string.home_state_disabled)
                            fail -> stringResource(R.string.home_state_fail)
                            running -> stringResource(R.string.home_state_running)
                            loadState == QBFluid.FluidState.ALERT -> "负载过高"
                            loadState == QBFluid.FluidState.CAUTION -> "负载偏高"
                            else -> "在线"
                        },
                    )
                }
            }

            Spacer(Modifier.height(QB.Space.s4))

            ServerLoadBar("内存", memM, inst.lowThreshold, fail, showQuantity = true, reduced = reduced)
            Spacer(Modifier.height(QB.Space.s2))
            ServerLoadBar("CPU", cpuM, inst.lowThreshold, fail, showQuantity = false, reduced = reduced)
            Spacer(Modifier.height(QB.Space.s2))
            ServerLoadBar("磁盘", diskM, inst.lowThreshold, fail, showQuantity = true, reduced = reduced)

            Spacer(Modifier.height(QB.Space.s3))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBStatTile(label = "Swap", value = serverTileValue(metric(ServerAgentAdapter.METRIC_SWAP)), modifier = Modifier.weight(1f))
                QBStatTile(label = "负载", value = serverTileValue(metric(ServerAgentAdapter.METRIC_LOAD)), modifier = Modifier.weight(1f))
                QBStatTile(label = "延迟", value = serverTileValue(metric(ServerAgentAdapter.METRIC_RTT)), modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(QB.Space.s2))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBStatTile(label = "运行时长", value = serverTileValue(metric(ServerAgentAdapter.METRIC_UPTIME)), modifier = Modifier.weight(1f))
                QBStatTile(label = "流量", value = serverTileValue(metric(ServerAgentAdapter.METRIC_NET)), modifier = Modifier.weight(1f))
                QBStatTile(
                    label = "更新",
                    value = if (snap != null && snap.fetchedAt > 0) QuotaFormat.clock(snap.fetchedAt) else "—",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

// ── Hero：云账户（CLOUD_ACCOUNT · 到期防反薅） ──────────────────────────────

@Composable
internal fun CloudHeroCard(
    row: MonitorRepository.HomeRow,
    reduced: Boolean,
    refreshing: Boolean,
    flashKey: Int,
    parallaxX: Float,
    onOpenDetail: () -> Unit,
) {
    val qb = LocalQBColors.current
    val inst = row.instance
    val snap = row.snapshot
    val phase = row.status?.phase ?: MonitorStatusEntity.PHASE_IDLE
    val fail = phase == MonitorStatusEntity.PHASE_FAIL
    val running = phase == MonitorStatusEntity.PHASE_RUNNING
    val ms = snap?.metrics().orEmpty()
    val primary = snap?.primary()
    val days = primary?.takeIf { it.type == MetricType.DURATION && it.unit == "天" }?.currentValue
    val expired = days != null && days <= 0.0
    val dateText = primary?.resetAt?.takeIf { it > 0 }
        ?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it)) }
    val platformName = SourceRegistry.byId(inst.sourceId)?.displayName ?: inst.sourceId
    val moneyMetric = ms.firstOrNull { it.id == "coupon_second" || it.id == "credit_second" }
        ?: ms.firstOrNull { it.type == MetricType.AMOUNT }
    val dailySpend = ms.firstOrNull { it.id == AliyunCloudAdapter.METRIC_DAILY_SPEND }
    val monthSpend = ms.firstOrNull { it.id == AliyunCloudAdapter.METRIC_MONTH_SPEND }
    val runningM = ms.firstOrNull { it.id == "instances_second" && it.type == MetricType.STATUS }
    val estDays = if (moneyMetric != null && moneyMetric.currentValue > 0.0 && dailySpend != null && dailySpend.currentValue > 0.0) {
        (moneyMetric.currentValue / dailySpend.currentValue).roundToInt().coerceAtLeast(0)
    } else null
    val effectiveDays = days ?: estDays?.toDouble()
    val expireState = effectiveDays?.let { if (fail) QBFluid.FluidState.ALERT else QBFluid.expiryStateOf(it) } ?: QBFluid.FluidState.STALE

    QBElevatedCard(
        glowColor = QB.Brand.fg(inst.sourceId),
        refreshing = refreshing,
        flashKey = flashKey,
        parallaxX = parallaxX,
        modifier = Modifier.qbPressable { onOpenDetail() },
    ) {
        Column(modifier = Modifier.alpha(if (!inst.enabled) 0.58f else 1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QBBrandBadge(inst.sourceId, size = 34.dp)
                Spacer(Modifier.width(QB.Space.s3))
                Column(Modifier.weight(1f)) {
                    Text(
                        inst.name,
                        color = qb.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            fail -> row.status?.lastError?.ifBlank { null }
                                ?: stringResource(R.string.home_state_fail)
                            running -> stringResource(R.string.home_state_running)
                            !inst.enabled -> stringResource(R.string.home_state_disabled)
                            snap == null -> stringResource(R.string.home_note_wait)
                            else -> listOfNotNull(
                                platformName,
                                dateText?.let { "到期 $it" } ?: if (estDays != null) "按日均估算" else null,
                                if (snap.fetchedAt > 0) QuotaFormat.clock(snap.fetchedAt) else null,
                            ).joinToString(" · ").ifEmpty { platformName }
                        },
                        color = if (fail) qb.err else qb.muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
                if (fail || running || snap != null) {
                    QBStatusChip(
                        state = when {
                            !inst.enabled -> QBState.FAIL
                            fail -> QBState.WARN
                            running -> QBState.RUNNING
                            expired || expireState == QBFluid.FluidState.ALERT -> QBState.WARN
                            expireState == QBFluid.FluidState.CAUTION -> QBState.LOW
                            else -> QBState.OK
                        },
                        label = when {
                            !inst.enabled -> stringResource(R.string.home_state_disabled)
                            fail -> stringResource(R.string.home_state_fail)
                            running -> stringResource(R.string.home_state_running)
                            expired -> "已到期"
                            expireState == QBFluid.FluidState.ALERT -> "即将到期"
                            expireState == QBFluid.FluidState.CAUTION -> "临近到期"
                            else -> "正常"
                        },
                    )
                }
            }

            Spacer(Modifier.height(QB.Space.s4))

            Row(verticalAlignment = Alignment.Bottom) {
                val showUnitDays = (days != null && !expired) || (days == null && estDays != null)
                Text(
                    when {
                        days != null && expired -> "到期"
                        days != null -> "剩 ${days.roundToInt()}"
                        estDays != null -> "约剩 $estDays"
                        moneyMetric != null -> QuotaFormat.moneyUnit(moneyMetric.unit, moneyMetric.currentValue)
                        else -> "—"
                    },
                    style = QB.Type.numeric(if (expired || (days == null && estDays == null)) 34.sp else 44.sp),
                    color = when {
                        fail -> qb.err
                        expired || expireState == QBFluid.FluidState.ALERT -> qb.err
                        expireState == QBFluid.FluidState.CAUTION -> qb.warn
                        else -> qb.ink
                    },
                    fontWeight = FontWeight.Bold,
                )
                if (showUnitDays) {
                    Spacer(Modifier.width(6.dp))
                    Text("天", color = qb.muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                }
            }

            Spacer(Modifier.height(QB.Space.s3))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBStatTile(
                    label = "赠金",
                    value = moneyMetric?.let { QuotaFormat.moneyUnit(it.unit, it.currentValue) } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                QBStatTile(
                    label = "运行实例",
                    value = runningM?.let { "${it.currentValue.roundToInt()} ${it.unit}" } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                QBStatTile(
                    label = "更新",
                    value = if (snap != null && snap.fetchedAt > 0) QuotaFormat.clock(snap.fetchedAt) else "—",
                    modifier = Modifier.weight(1f),
                )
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
                    monthSpend?.let { msItem ->
                        QBStatTile(
                            label = msItem.label.ifBlank { "本月累计" },
                            value = QuotaFormat.moneyUnit(msItem.unit, msItem.currentValue),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

// ── Hero：账户余额（余额型） ────────────────────────────────────────────────

@Composable
internal fun HeroBalanceCard(
    row: MonitorRepository.HomeRow,
    burn: TrendMath.Burn?,
    reduced: Boolean,
    refreshing: Boolean,
    flashKey: Int,
    parallaxX: Float,
    onOpenDetail: () -> Unit,
    onRefresh: () -> Unit,
) {
    val qb = LocalQBColors.current
    val inst = row.instance
    val snap = row.snapshot
    val phase = row.status?.phase ?: MonitorStatusEntity.PHASE_IDLE
    val metrics = snap?.metrics() ?: emptyList()
    val primary = snap?.primary()
    val cur = primary?.takeIf { it.type == MetricType.AMOUNT }?.currentValue
    val unit = primary?.unit
    val symbol = QuotaFormat.currencySymbol(unit)
    val low = inst.lowThreshold
    val platformName = SourceRegistry.byId(inst.sourceId)?.displayName ?: inst.sourceId

    val state = when {
        !inst.enabled -> HeroState.DISABLED
        phase == MonitorStatusEntity.PHASE_RUNNING -> HeroState.RUNNING
        phase == MonitorStatusEntity.PHASE_FAIL -> HeroState.FAIL
        snap == null || cur == null -> HeroState.WAIT
        cur < 0 -> HeroState.DEBT
        cur < low -> HeroState.LOW
        else -> HeroState.GOOD
    }
    val granted = metrics.firstOrNull { it !== primary && it.id == "granted_second" }
        ?: metrics.firstOrNull { it !== primary && it.type == MetricType.AMOUNT }
    val leftDays = if (cur != null) burn?.daysLeft(cur, low.toDouble()) else null

    QBElevatedCard(
        glowColor = QB.Brand.fg(inst.sourceId),
        refreshing = refreshing,
        flashKey = flashKey,
        parallaxX = parallaxX,
        modifier = Modifier.qbPressable { onOpenDetail() },
    ) {
        Column(modifier = Modifier.alpha(if (state == HeroState.DISABLED) 0.58f else 1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QBBrandBadge(inst.sourceId, size = 34.dp)
                Spacer(Modifier.width(QB.Space.s3))
                Column(Modifier.weight(1f)) {
                    Text(
                        inst.name,
                        color = qb.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        platformName + if (snap != null && snap.fetchedAt > 0) " · ${QuotaFormat.clock(snap.fetchedAt)}" else "",
                        color = qb.muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
                if (state != HeroState.WAIT && state != HeroState.DISABLED) {
                    QBStatusChip(state = heroQBState(state), label = heroWord(state))
                }
            }

            Spacer(Modifier.height(QB.Space.s4))
            Text(stringResource(R.string.home_amount_label), color = qb.muted, fontSize = 11.sp)
            Spacer(Modifier.height(4.dp))

            if (cur != null) {
                val animated = qbAnimatedFloat(abs(cur).toFloat(), reduced, QBMotion.NUMBER)
                QBMoneyText(
                    symbol = symbol,
                    amount = animated.value.toDouble(),
                    negative = cur < 0,
                    size = 36.sp,
                    color = if (cur < 0) qb.err else qb.ink,
                )
            } else {
                Text(stringResource(R.string.home_note_wait), color = qb.muted, fontSize = QB.Type.body)
            }

            if (cur != null && low > 0) {
                Spacer(Modifier.height(QB.Space.s3))
                QBFluidLevel(
                    level = QBFluid.amountLevel(cur, low.toDouble()),
                    tone = QBFluid.toneFor(
                        daysLeft = leftDays,
                        threshold = low.toFloat(),
                        negative = cur < 0,
                        failed = state == HeroState.FAIL,
                    ),
                    height = 68.dp,
                    reduced = reduced,
                    refreshing = refreshing,
                    warningLine = QBFluid.warningLine(low.toDouble(), cur),
                    warningLabel = "预警线 ${QuotaFormat.moneyUnit(unit, low.toDouble())}",
                )
            }

            if (cur != null) {
                Spacer(Modifier.height(QB.Space.s3))
                Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                    QBStatTile(
                        label = "今日消耗",
                        value = burn?.todaySpend?.let { "−${QuotaFormat.moneyUnit(unit, it)}" } ?: "—",
                        modifier = Modifier.weight(1f),
                    )
                    QBStatTile(
                        label = "7日日均",
                        value = burn?.avgDailySpend?.let { "−${QuotaFormat.moneyUnit(unit, it)}" } ?: "—",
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
            }

            granted?.let {
                Spacer(Modifier.height(QB.Space.s2))
                QBMetricRow(
                    label = stringResource(R.string.home_granted_label),
                    value = QuotaFormat.moneyUnit(it.unit, it.currentValue),
                )
            }

            if (primary?.type == MetricType.AMOUNT && (state == HeroState.FAIL || state == HeroState.DEBT || state == HeroState.LOW)) {
                val showBurnSuffix = state == HeroState.LOW && leftDays != null
                val title = when (state) {
                    HeroState.FAIL -> stringResource(R.string.home_alert_fail_title)
                    HeroState.DEBT -> stringResource(R.string.home_alert_error_title)
                    else -> stringResource(R.string.home_alert_warn_title)
                }
                val tag = when (state) {
                    HeroState.FAIL -> stringResource(R.string.home_alert_tag_fail)
                    HeroState.DEBT -> stringResource(R.string.home_alert_tag_error)
                    else -> stringResource(R.string.home_alert_tag_warn)
                }
                val bodyBase = when (state) {
                    HeroState.FAIL -> row.status?.lastError?.ifBlank { null } ?: ""
                    HeroState.DEBT -> stringResource(R.string.home_alert_error_body)
                    else -> stringResource(R.string.home_alert_warn_body, QuotaFormat.moneyUnit(unit, low.toDouble()))
                }
                val body = if (showBurnSuffix) {
                    bodyBase + stringResource(R.string.home_alert_burn_suffix, TrendMath.daysLabel(leftDays))
                } else {
                    bodyBase
                }
                Spacer(Modifier.height(QB.Space.s3))
                AlertStrip(
                    fail = state == HeroState.FAIL || state == HeroState.DEBT,
                    tag = tag,
                    title = title,
                    body = body,
                    retry = state == HeroState.FAIL,
                    onRetry = onRefresh,
                )
            }
        }
    }
}

@Composable
private fun AlertStrip(
    fail: Boolean,
    tag: String,
    title: String,
    body: String,
    retry: Boolean,
    onRetry: () -> Unit,
) {
    val qb = LocalQBColors.current
    val fg = if (fail) qb.err else qb.warn
    val bg = if (fail) qb.errSoft else qb.warnSoft
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
            .padding(QB.Space.s3),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(fg),
                contentAlignment = Alignment.Center,
            ) {
                Text("!", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(QB.Space.s2))
            Text(title, color = qb.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text(tag, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        if (body.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(body, color = qb.secondary, fontSize = 12.sp, lineHeight = 17.sp)
        }
        if (retry) {
            Spacer(Modifier.height(QB.Space.s2))
            Text(
                stringResource(R.string.home_alert_cta_retry),
                color = fg,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(QB.Radius.small))
                    .clickable { onRetry() }
                    .padding(vertical = 2.dp),
            )
        }
    }
}

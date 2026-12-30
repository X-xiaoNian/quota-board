package com.glmquota.widget

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.glmquota.widget.adapter.AdapterResult
import com.glmquota.widget.adapter.AliyunCloudAdapter
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import com.glmquota.widget.adapter.ServerAgentAdapter
import com.glmquota.widget.adapter.SourceCategory
import com.glmquota.widget.adapter.SourceRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorDatabase
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorSnapshotEntity
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.RefreshEngine
import com.glmquota.widget.data.TrendMath
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBColors
import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.QBState
import com.glmquota.widget.ui.QBTheme
import com.glmquota.widget.ui.components.QBBrandBadge
import com.glmquota.widget.ui.components.QBDangerButton
import com.glmquota.widget.ui.components.QBElevatedCard
import com.glmquota.widget.ui.components.QBFluidBar
import com.glmquota.widget.ui.components.QBFluidLevel
import com.glmquota.widget.ui.components.QBFluidRing
import com.glmquota.widget.ui.components.QBForecastSpark
import com.glmquota.widget.ui.components.QBHeatCalendar
import com.glmquota.widget.ui.components.QBIcon
import com.glmquota.widget.ui.components.QBIconButton
import com.glmquota.widget.ui.components.QBInlineNotice
import com.glmquota.widget.ui.components.QBMetricRow
import com.glmquota.widget.ui.components.QBMoneyText
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSecondaryButton
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.QBSparkline
import com.glmquota.widget.ui.components.QBStatTile
import com.glmquota.widget.ui.components.QBStatusChip
import com.glmquota.widget.ui.components.QBTopBar
import com.glmquota.widget.ui.components.qbErrorShake
import com.glmquota.widget.ui.components.qbPressable
import com.glmquota.widget.ui.qbEnterReveal
import com.glmquota.widget.ui.rememberReducedMotion
import java.util.Locale
import java.text.SimpleDateFormat
import java.util.Date
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 监控详情（v1.36 · Design System v3）：
 *  - 统一 QBTopBar（返回 + 刷新矢量按钮）；
 *  - 品牌微光浮层头卡 + 4 枚清晰图标操作砖（编辑 / 预警线 / 启停 / 删除）；
 *  - 主指标 Hero（余额型遵循实例真实币种 + 液面水位 + 3 格燃尽指标；额度型液态圆环 + 双窗口条）；
 *  - 指标明细 / 24h 走势 / 30天热力日历与预测 / 时间轴刷新历史。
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

private data class LinkedServerNode(
    val instance: com.glmquota.widget.data.MonitorInstanceEntity,
    val snapshot: MonitorSnapshotEntity?,
    val status: MonitorStatusEntity?,
    val trend24h: List<Float>,
)

private data class DetailState(
    val exists: Boolean,
    val instance: com.glmquota.widget.data.MonitorInstanceEntity? = null,
    val snapshot: com.glmquota.widget.data.MonitorSnapshotEntity? = null,
    val status: com.glmquota.widget.data.MonitorStatusEntity? = null,
    val burn: TrendMath.Burn? = null,
    val maxBalance: Double? = null,
    val trendStat: Triple<Int, Double, Double>? = null,
    val trendSeries: List<Float> = emptyList(),
    val heat: List<TrendMath.HeatDay> = emptyList(),
    val spike: TrendMath.Spike? = null,
    val forecast: TrendMath.Forecast? = null,
    val history: List<com.glmquota.widget.data.MonitorHistoryEntity> = emptyList(),
    val isTopPinned: Boolean = false,
    val linkedNodes: List<LinkedServerNode> = emptyList(),
    val allServerNodes: List<com.glmquota.widget.data.MonitorInstanceEntity> = emptyList(),
)

@Composable
private fun DetailScreen(monitorId: String?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()

    var state by remember { mutableStateOf(DetailState(exists = monitorId != null)) }
    var refreshing by remember { mutableStateOf(false) }
    var flashTick by remember { mutableStateOf(0) }
    var showRename by remember { mutableStateOf(false) }
    var showCloudAnchor by remember { mutableStateOf(false) }
    var showLinkNodes by remember { mutableStateOf(false) }
    var showThreshold by remember { mutableStateOf(false) }
    var showReplaceKey by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var actionNotice by remember { mutableStateOf<String?>(null) }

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
        // 云账户（Phase 2）：DURATION 主指标趋势记录的是剩天数（value），余量型记录 pct
        val isCloudInst = SourceRegistry.byId(inst.sourceId)?.category == SourceCategory.CLOUD_ACCOUNT
        val daySamples = MonitorRepository.trendOf(ctx, id, now - TrendMath.DAY_MS)
            .mapNotNull { if (isCloudInst) it.value?.toFloat() else it.pct?.toFloat() }
        val trendStat = if (daySamples.isNotEmpty()) {
            if (SourceRegistry.byId(inst.sourceId)?.category == SourceCategory.SERVER_NODE) {
                // 服务器占用语义：24h 峰值取最高占用；余量语义仍取最低
                Triple(daySamples.size, daySamples.average(), daySamples.max().toDouble())
            } else {
                Triple(daySamples.size, daySamples.average(), daySamples.min().toDouble())
            }
        } else null
        val trendSeries = daySamples.map { it.toFloat() }
        val trend30 = MonitorRepository.trendOf(ctx, id, now - TrendMath.DAY_MS * 30)
        val heatSamples = if (primary?.type == MetricType.AMOUNT) {
            trend30.map { TrendMath.Sample(it.time, it.value ?: 0.0) }
        } else {
            val weekly = trend30.mapNotNull { r -> r.weeklyPct?.let { w -> TrendMath.Sample(r.time, w.toDouble()) } }
            weekly.ifEmpty { trend30.map { TrendMath.Sample(it.time, it.pct?.toDouble() ?: 0.0) } }
        }
        val heat = TrendMath.heat(heatSamples, now, 30)
        val spike = TrendMath.spike(heatSamples, now)
        val forecast = TrendMath.forecast(heatSamples, now, inst.lowThreshold.toDouble())
        val allMonitors = MonitorRepository.monitors(ctx)
        val isTop = allMonitors.firstOrNull()?.id == id
        val allServerNodes = if (isCloudInst) {
            allMonitors.filter { SourceRegistry.byId(it.sourceId)?.category == SourceCategory.SERVER_NODE }
        } else emptyList()
        val linkedNodes = if (isCloudInst && allServerNodes.isNotEmpty()) {
            val meta = runCatching { JSONObject(inst.metaJson.ifBlank { "{}" }) }.getOrNull()
            val explicitIds = meta?.optJSONArray("linkedNodeIds")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
            }
            val matched = if (explicitIds != null) {
                explicitIds.mapNotNull { nid -> allServerNodes.firstOrNull { it.id == nid } }
            } else {
                val instLabels = snap?.metrics().orEmpty()
                    .filter { it.id.startsWith("inst_") && it.id.endsWith("_info") }
                    .map { it.label.lowercase(Locale.US) }
                allServerNodes.filter { srv ->
                    val srvSnap = MonitorRepository.snapshot(ctx, srv.id)
                    val hostToken = srvSnap?.level?.substringBefore("·")?.trim()?.lowercase(Locale.US).orEmpty()
                    val nameToken = srv.name.trim().lowercase(Locale.US)
                    instLabels.any { lbl ->
                        (hostToken.length >= 3 && lbl.contains(hostToken)) ||
                            (nameToken.length >= 3 && lbl.contains(nameToken))
                    }
                }
            }
            matched.map { srv ->
                LinkedServerNode(
                    instance = srv,
                    snapshot = MonitorRepository.snapshot(ctx, srv.id),
                    status = MonitorRepository.status(ctx, srv.id),
                    trend24h = MonitorRepository.trendOf(ctx, srv.id, now - TrendMath.DAY_MS)
                        .mapNotNull { it.pct?.toFloat() },
                )
            }
        } else emptyList()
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
            isTopPinned = isTop,
            linkedNodes = linkedNodes,
            allServerNodes = allServerNodes,
        )
    }

    fun refresh() {
        val id = monitorId ?: return
        if (refreshing) return
        refreshing = true
        val linkedIds = state.linkedNodes.map { it.instance.id }
        Thread {
            if (linkedIds.isEmpty()) {
                RefreshEngine.manualRefreshOne(ctx, id)
            } else {
                val allIds = listOf(id) + linkedIds
                val latch = java.util.concurrent.CountDownLatch(allIds.size)
                allIds.forEach { targetId ->
                    Thread {
                        try {
                            RefreshEngine.manualRefreshOne(ctx, targetId)
                        } finally {
                            latch.countDown()
                        }
                    }.start()
                }
                runCatching { latch.await(25, java.util.concurrent.TimeUnit.SECONDS) }
            }
            (ctx as? Activity)?.runOnUiThread {
                refreshing = false
                flashTick += 1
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
    val platformName = SourceRegistry.byId(inst.sourceId)?.displayName ?: inst.sourceId
    val isServer = isServerDetail(inst.sourceId)
    val isCloud = isCloudDetail(inst.sourceId)
    // 云账户锚定：主指标 DURATION · 天 → 剩余天数（防反薅核心信号）
    val cloudDays = primary?.takeIf { it.type == MetricType.DURATION && it.unit == "天" }?.currentValue
    val serverMetrics = snap?.metrics().orEmpty()
    fun serverMetric(id: String): com.glmquota.widget.data.MonitorMetric? =
        serverMetrics.firstOrNull { it.id == id }
    val serverLoadState = if (isServer) {
        serverMetric(ServerAgentAdapter.METRIC_MEM)?.remainingPercent?.let { QBFluid.loadStateOf(it) }
    } else {
        null
    }

    val chipState = when {
        !inst.enabled -> QBState.FAIL
        refreshing || phase == MonitorStatusEntity.PHASE_RUNNING -> QBState.RUNNING
        phase == MonitorStatusEntity.PHASE_FAIL -> QBState.WARN
        isServer && serverLoadState == QBFluid.FluidState.ALERT -> QBState.WARN
        isServer && serverLoadState == QBFluid.FluidState.CAUTION -> QBState.LOW
        isServer -> QBState.OK
        // 云账户：剩 ≤7 天红 / ≤30 天黄（绝不穿透 AI 的欠费 / 偏低分支）
        isCloud && cloudDays != null && cloudDays <= QBFluid.EXPIRY_ALERT_AT -> QBState.WARN
        isCloud && cloudDays != null && cloudDays <= QBFluid.EXPIRY_CAUTION_AT -> QBState.LOW
        isCloud && snap != null -> QBState.OK
        primary?.type == MetricType.AMOUNT && primary.currentValue < 0 -> QBState.DEBT
        primary?.type == MetricType.AMOUNT && primary.currentValue < low -> QBState.LOW
        primaryRemainingPct(primary)?.let { it < low } == true -> QBState.LOW
        else -> QBState.OK
    }
    val chipLabel = when {
        !inst.enabled -> "已停用"
        refreshing || phase == MonitorStatusEntity.PHASE_RUNNING -> "刷新中"
        phase == MonitorStatusEntity.PHASE_FAIL -> "异常"
        isServer && serverLoadState == QBFluid.FluidState.ALERT -> "负载过高"
        isServer && serverLoadState == QBFluid.FluidState.CAUTION -> "负载偏高"
        isServer && snap != null -> "在线"
        isCloud && cloudDays != null && cloudDays <= QBFluid.EXPIRY_ALERT_AT -> "即将到期"
        isCloud && cloudDays != null && cloudDays <= QBFluid.EXPIRY_CAUTION_AT -> "临近到期"
        isCloud && snap != null -> "正常"
        primary?.type == MetricType.AMOUNT && primary.currentValue < 0 -> "欠费"
        primary?.type == MetricType.AMOUNT && primary.currentValue < low -> "偏低"
        primaryRemainingPct(primary)?.let { it < low } == true -> "偏低"
        else -> "正常"
    }
    val statusLine = when (phase) {
        MonitorStatusEntity.PHASE_RUNNING -> stringResource(R.string.home_state_running)
        MonitorStatusEntity.PHASE_FAIL -> "异常：" + (status?.lastError?.ifBlank { null } ?: "刷新失败")
        MonitorStatusEntity.PHASE_OK ->
            if (isServer) {
                val rtt = serverMetric(ServerAgentAdapter.METRIC_RTT)?.currentValue
                listOfNotNull(
                    "在线",
                    rtt?.takeIf { it > 0 }?.let { "延迟 ${it.roundToInt()} ms" },
                    "上次刷新 " + QuotaFormat.clock(status?.lastAttemptAt ?: 0L),
                ).joinToString(" · ")
            } else {
                "上次刷新 " + QuotaFormat.clock(status?.lastAttemptAt ?: 0L)
            }
        else -> stringResource(R.string.home_note_wait)
    }

    val spin = remember { Animatable(0f) }
    LaunchedEffect(refreshing, reduced) {
        if (reduced) {
            spin.snapTo(0f)
        } else if (refreshing) {
            while (true) {
                spin.animateTo(
                    targetValue = spin.value + 360f,
                    animationSpec = tween(850, easing = LinearEasing),
                )
            }
        } else if (spin.value % 360f != 0f) {
            val nextFull = (kotlin.math.ceil((spin.value / 360f).toDouble()).toFloat()) * 360f
            spin.animateTo(
                targetValue = nextFull,
                animationSpec = tween(360, easing = QBMotion.EaseOutExpo),
            )
            spin.snapTo(0f)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(qb.bg)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = QB.Space.s5),
    ) {
        Spacer(Modifier.height(QB.Space.s4))
        QBTopBar(
            title = stringResource(R.string.detail_title),
            onBack = onClose,
            trailing = {
                QBIconButton(
                    icon = R.drawable.ic_qb_refresh,
                    onClick = { refresh() },
                    enabled = !refreshing,
                    tint = qb.chipSelectedInk,
                    containerColor = qb.chipSelectedBg,
                    borderColor = qb.chipSelectedBorder,
                    modifier = Modifier.rotate(spin.value % 360f),
                    contentDescription = stringResource(R.string.action_refresh_now),
                )
            },
        )
        Spacer(Modifier.height(QB.Space.s4))

        // ── 实例头卡（品牌微光 + 极光流光 + 快捷操作图标砖） ─────────
        QBElevatedCard(
            glowColor = QB.Brand.fg(inst.sourceId),
            refreshing = refreshing,
            flashKey = flashTick,
            modifier = Modifier.qbEnterReveal(index = 0, reduced = reduced),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QBBrandBadge(inst.sourceId, size = 44.dp)
                Spacer(Modifier.width(QB.Space.s3))
                Column(Modifier.weight(1f)) {
                    Text(
                        inst.name,
                        color = qb.ink,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "$platformName · $statusLine",
                        color = if (phase == MonitorStatusEntity.PHASE_FAIL) qb.err else qb.muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(QB.Space.s2))
                QBStatusChip(state = chipState, label = chipLabel)
            }

            Spacer(Modifier.height(QB.Space.s4))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                DetailActionTile(
                    icon = R.drawable.ic_qb_edit,
                    label = stringResource(R.string.action_edit),
                    modifier = Modifier.weight(1f),
                ) { if (isCloud) showCloudAnchor = true else showRename = true }
                DetailActionTile(
                    icon = R.drawable.ic_qb_bell,
                    label = when {
                        isServer -> "预警 $low%↑"
                        isCloud -> if (cloudDays != null) "剩 ${cloudDays.roundToInt()} 天" else "到期预警"
                        primary?.type == MetricType.AMOUNT ->
                            "预警 ${QuotaFormat.moneyUnit(primary.unit, low.toDouble())}"
                        else -> "预警 $low%"
                    },
                    modifier = Modifier.weight(1f),
                ) { showThreshold = true }
                DetailActionTile(
                    icon = R.drawable.ic_qb_key,
                    label = "换 Key",
                    modifier = Modifier.weight(1f),
                ) { showReplaceKey = true }
                DetailActionTile(
                    icon = R.drawable.ic_qb_trash,
                    label = stringResource(R.string.action_delete),
                    tint = qb.err,
                    bg = qb.errSoft,
                    modifier = Modifier.weight(1f),
                ) { showDelete = true }
            }
            Spacer(Modifier.height(QB.Space.s2))
            var muted by remember(inst.id) { mutableStateOf(WidgetPrefs.isMonitorMuted(ctx, inst.id)) }
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (state.isTopPinned) qb.brandSoft else qb.tile)
                        .qbPressable(enabled = !state.isTopPinned, haptic = true) {
                            MonitorRepository.pinMonitorToTop(ctx, inst.id)
                            WidgetUpdater.updateAll(ctx)
                            actionNotice = "已置顶为首位监控"
                            render()
                        }
                        .padding(vertical = 8.dp),
                ) {
                    QBIcon(
                        id = R.drawable.ic_qb_pin,
                        tint = if (state.isTopPinned) qb.brand else qb.secondary,
                        size = 14.dp,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (state.isTopPinned) "已置顶" else "置顶",
                        color = if (state.isTopPinned) qb.brand else qb.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (muted) qb.warnSoft else qb.tile)
                        .qbPressable(haptic = true) {
                            val next = !muted
                            muted = next
                            WidgetPrefs.setMonitorMuted(ctx, inst.id, next)
                            actionNotice = if (next) "已静音此监控的预警通知" else "已恢复此监控的预警通知"
                        }
                        .padding(vertical = 8.dp),
                ) {
                    QBIcon(
                        id = R.drawable.ic_qb_bell,
                        tint = if (muted) qb.warn else qb.secondary,
                        size = 14.dp,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (muted) "已静音" else "通知开",
                        color = if (muted) qb.warn else qb.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(qb.tile)
                        .qbPressable(haptic = true) {
                            MonitorRepository.setEnabled(ctx, inst.id, !inst.enabled)
                            WidgetUpdater.updateAll(ctx)
                            render()
                        }
                        .padding(vertical = 8.dp),
                ) {
                    QBIcon(
                        id = R.drawable.ic_qb_power,
                        tint = if (inst.enabled) qb.secondary else qb.success,
                        size = 14.dp,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (inst.enabled) "暂停监控" else "恢复监控",
                        color = if (inst.enabled) qb.ink else qb.success,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
            actionNotice?.let { msg ->
                Spacer(Modifier.height(QB.Space.s2))
                QBInlineNotice(msg)
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 主指标 Hero ───────────────────────────────────────────
        if (isServer) {
            ServerHero(metrics = serverMetrics, status = status, phase = phase, low = low, reduced = reduced)
            Spacer(Modifier.height(QB.Space.s4))
            com.glmquota.widget.ui.components.QBServerRadarSection(
                inst = inst,
                initialMetrics = serverMetrics,
            )
        } else if (isCloud) {
            CloudHero(
                sourceId = inst.sourceId,
                primary = primary,
                snap = snap,
                status = status,
                phase = phase,
                reduced = reduced,
            )
            Spacer(Modifier.height(QB.Space.s4))
            CloudLinkedNodesSection(
                linkedNodes = state.linkedNodes,
                hasAnyServerNode = state.allServerNodes.isNotEmpty(),
                reduced = reduced,
                onOpenNode = { nodeId ->
                    ctx.startActivity(
                        Intent(ctx, MonitorDetailActivity::class.java)
                            .putExtra(MonitorDetailActivity.EXTRA_MONITOR_ID, nodeId),
                    )
                },
                onManageLinks = { showLinkNodes = true },
                onAddServerNode = { ctx.startActivity(Intent(ctx, AddMonitorActivity::class.java)) },
            )
        } else if (primary != null && primary.type == MetricType.AMOUNT) {
            AmountHero(
                state = state,
                cur = primary.currentValue,
                unit = primary.unit,
                low = low,
                reduced = reduced,
                refreshing = refreshing,
            )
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
                Text("尚未获取到数据，点击右上角按钮立即刷新。", color = qb.muted, fontSize = QB.Type.caption)
            } else if (isCloud) {
                val summaryMetrics = metrics.filterNot {
                    (it.id.startsWith("inst_") || it.id.startsWith("diag_")) && it.id.endsWith("_info")
                }
                val instMetrics = metrics.filter { it.id.startsWith("inst_") && it.id.endsWith("_info") }
                val diagMetrics = metrics.filter { it.id.startsWith("diag_") && it.id.endsWith("_info") }

                summaryMetrics.forEachIndexed { idx, m ->
                    val secondaryText = if (m.resetAt > 0) {
                        val raw = QuotaFormat.resetText(m.resetAt)
                        if (m.type == MetricType.DURATION && m.unit == "天") {
                            raw.replace("后重置", "后到期")
                        } else raw
                    } else null
                    QBMetricRow(
                        label = m.label.ifBlank { m.id.removeSuffix("_main") },
                        value = cloudMetricText(m),
                        secondary = secondaryText,
                        valueTone = metricTone(qb, m, low, isServer = false, isCloud = true),
                    )
                    if (idx < summaryMetrics.lastIndex) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .height(1.dp)
                                .background(qb.stroke),
                        )
                    }
                }

                if (instMetrics.isNotEmpty()) {
                    if (summaryMetrics.isNotEmpty()) {
                        Spacer(Modifier.height(QB.Space.s3))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(qb.stroke))
                        Spacer(Modifier.height(QB.Space.s3))
                    }
                    Text(
                        "云端实例（${instMetrics.size}）",
                        color = qb.muted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(QB.Space.s2))
                    instMetrics.forEachIndexed { idx, m ->
                        if (idx > 0) Spacer(Modifier.height(6.dp))
                        val isRun = m.currentValue >= 1.0
                        // 解析 "instance-name (t4g.micro)" → name + spec；"运行中 · ap-southeast-2" → status + region
                        val rawLabel = m.label.trim()
                        val openIdx = rawLabel.lastIndexOf('(')
                        val hasSpec = openIdx > 0 && rawLabel.endsWith(")")
                        val instName = if (hasSpec) rawLabel.substring(0, openIdx).trim() else rawLabel
                        val instSpec = if (hasSpec) rawLabel.substring(openIdx + 1, rawLabel.length - 1).trim() else ""
                        val unitParts = m.unit.split("·").map { it.trim() }.filter { it.isNotEmpty() }
                        val statusText = unitParts.firstOrNull().orEmpty().ifBlank { if (isRun) "运行中" else "已停止" }
                        val regionText = unitParts.drop(1).joinToString(" · ")
                        val metaLine = listOfNotNull(
                            instSpec.takeIf { it.isNotBlank() },
                            regionText.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(qb.tile)
                                .padding(horizontal = QB.Space.s3, vertical = 9.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    instName.ifBlank { "实例 #${idx + 1}" },
                                    color = qb.ink,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(QB.Space.s2))
                                Text(
                                    (if (isRun) "● " else "○ ") + statusText,
                                    color = if (isRun) qb.success else qb.muted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                            if (metaLine.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    metaLine,
                                    color = qb.muted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                if (diagMetrics.isNotEmpty()) {
                    Spacer(Modifier.height(QB.Space.s3))
                    diagMetrics.forEach { d ->
                        Text(
                            "${d.label}：${d.unit}",
                            color = qb.warn,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                        )
                    }
                }
            } else {
                val displayMetrics = if (isServer) {
                    metrics.filterNot {
                        it.id.startsWith(ServerAgentAdapter.METRIC_PROC_PREFIX) ||
                            it.id.startsWith(ServerAgentAdapter.METRIC_DOCKER_PREFIX)
                    }
                } else {
                    metrics
                }
                displayMetrics.forEachIndexed { idx, m ->
                    val valueText = if (isServer) {
                        metricValueText(m)
                    } else if (m.type == MetricType.AMOUNT) {
                        QuotaFormat.moneyUnit(m.unit, m.currentValue)
                    } else {
                        (m.remainingPercent?.roundToInt()?.toString() ?: "—") + "%" +
                            " · " + QuotaFormat.number(m.currentValue.toLong()) +
                            " / " + QuotaFormat.number(m.totalValue.toLong())
                    }
                    val secondaryText = if (m.resetAt > 0) QuotaFormat.resetText(m.resetAt) else null
                    QBMetricRow(
                        label = m.label.ifBlank { m.id.removeSuffix("_main") },
                        value = valueText,
                        secondary = secondaryText,
                        valueTone = metricTone(qb, m, low, isServer, isCloud = false),
                    )
                    if (idx < displayMetrics.lastIndex) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .height(1.dp)
                                .background(qb.stroke),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 24h 趋势 ──────────────────────────────────────────────
        QBSectionCard(title = stringResource(R.string.detail_trend_title)) {
            if (isServer) {
                ServerTrendCard(state = state, reduced = reduced)
                return@QBSectionCard
            }
            val stat = state.trendStat
            val series = state.trendSeries
            if (stat == null || series.size < 2) {
                Text(stringResource(R.string.detail_trend_empty), color = qb.muted, fontSize = QB.Type.caption)
            } else {
                QBSparkline(
                    points = series,
                    stroke = when {
                        // 云账户：剩天数越少越险（≤7 红 / ≤30 黄）
                        isCloud && series.last() <= QBFluid.EXPIRY_ALERT_AT -> qb.err
                        isCloud && series.last() <= QBFluid.EXPIRY_CAUTION_AT -> qb.warn
                        else -> QBFluid.healthy.end
                    },
                    fill = true,
                    modifier = Modifier.height(64.dp),
                )
                Spacer(Modifier.height(QB.Space.s3))
                Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                    QBStatTile(
                        label = if (isCloud) "24h 最紧" else "24h 最低",
                        value = if (isCloud) String.format(Locale.US, "%.0f 天", stat.third)
                        else String.format(Locale.US, "%.0f%%", stat.third),
                        valueTone = qb.warn,
                        modifier = Modifier.weight(1f),
                    )
                    QBStatTile(
                        label = if (isCloud) "24h 均剩" else "24h 均值",
                        value = if (isCloud) String.format(Locale.US, "%.1f 天", stat.second)
                        else String.format(Locale.US, "%.1f%%", stat.second),
                        modifier = Modifier.weight(1f),
                    )
                    QBStatTile(
                        label = if (isCloud) "当前剩" else "当前余量",
                        value = if (isCloud) String.format(Locale.US, "%.0f 天", series.last())
                        else String.format(Locale.US, "%.0f%%", series.last()),
                        valueTone = if (isCloud && series.last() <= QBFluid.EXPIRY_ALERT_AT) qb.err else qb.success,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 数据洞察（异常消耗 / 30 天热力日历 / 预测线） ───────────
        // 服务器 / 云账户：消耗/热力/预测是额度语义，不展示，避免误导
        if (!isServer && !isCloud) {
            InsightSection(
                state = state,
                isAmount = primary?.type == MetricType.AMOUNT,
                unit = primary?.unit,
                low = low,
            )
            Spacer(Modifier.height(QB.Space.s4))
        }

        // ── 刷新历史时间轴 ────────────────────────────────────────
        QBSectionCard(title = stringResource(R.string.detail_history_title)) {
            if (state.history.isEmpty()) {
                Text(stringResource(R.string.detail_history_empty), color = qb.muted, fontSize = QB.Type.caption)
            } else {
                state.history.forEachIndexed { idx, h ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(16.dp),
                        ) {
                            Spacer(Modifier.height(5.dp))
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (h.ok) qb.success else qb.err),
                            )
                            if (idx < state.history.lastIndex) {
                                Box(
                                    Modifier
                                        .padding(vertical = 3.dp)
                                        .width(1.dp)
                                        .height(18.dp)
                                        .background(qb.stroke),
                                )
                            }
                        }
                        Spacer(Modifier.width(QB.Space.s2))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(bottom = if (idx < state.history.lastIndex) 10.dp else 0.dp),
                        ) {
                            Text(
                                QuotaFormat.clock(h.time),
                                style = QB.Type.numeric(12.sp),
                                color = qb.ink,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.width(46.dp),
                            )
                            Text(
                                h.source,
                                color = qb.muted,
                                fontSize = 11.sp,
                                modifier = Modifier.width(50.dp),
                                maxLines = 1,
                            )
                            Text(
                                h.message.ifBlank { if (h.ok) "刷新成功" else "刷新失败" },
                                color = if (h.ok) qb.secondary else qb.err,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(40.dp))
    }

    // ── 对话框 ────────────────────────────────────────────────────
    if (showCloudAnchor) {
        QBCloudAnchorDialog(
            sourceId = inst.sourceId,
            monitorId = inst.id,
            currentMeta = inst.metaJson,
            primary = primary,
            snap = snap,
            onDismiss = { showCloudAnchor = false },
            onSaved = {
                showCloudAnchor = false
                actionNotice = "锚定信息已更新，正在重新计算…"
                render()
                refresh()
            },
        )
    }
    if (showLinkNodes) {
        QBLinkServerNodesDialog(
            monitorId = inst.id,
            currentMeta = inst.metaJson,
            currentlyLinkedIds = state.linkedNodes.map { it.instance.id }.toSet(),
            allServerNodes = state.allServerNodes,
            onDismiss = { showLinkNodes = false },
            onSaved = {
                showLinkNodes = false
                actionNotice = "关联服务器节点已更新"
                render()
            },
        )
    }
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
            title = thresholdLine(primary?.type, primary?.unit, low, isServer),
            initial = low.toString(),
            numeric = true,
            onDismiss = { showThreshold = false },
        ) { v ->
            v.trim().toIntOrNull()?.let { MonitorRepository.setLowThreshold(ctx, inst.id, it) }
            showThreshold = false
            render()
        }
    }
    if (showReplaceKey) {
        QBReplaceKeyDialog(
            sourceId = inst.sourceId,
            currentHost = inst.host,
            metaJson = inst.metaJson,
            onDismiss = { showReplaceKey = false },
            onSaved = { newKey, newHost, succ ->
                MonitorRepository.updateCredentials(ctx, inst.id, newKey, newHost)
                try {
                    MonitorDatabase.dao(ctx).upsertSnapshot(
                        MonitorSnapshotEntity.of(inst.id, succ.level, succ.metrics, System.currentTimeMillis()),
                    )
                } catch (_: Throwable) {
                }
                WidgetUpdater.updateAll(ctx)
                showReplaceKey = false
                actionNotice = "API Key 已更新并验证通过，历史数据完整保留"
                render()
            },
        )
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

@Composable
private fun DetailActionTile(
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

private fun primaryRemainingPct(primary: com.glmquota.widget.data.MonitorMetric?): Double? =
    primary?.takeIf { it.type != MetricType.AMOUNT }?.remainingPercent

/** 该来源是否为服务器节点（SERVER_NODE · Phase 1）。 */
private fun isServerDetail(sourceId: String): Boolean =
    SourceRegistry.byId(sourceId)?.category == SourceCategory.SERVER_NODE

/** 该来源是否为云账户（CLOUD_ACCOUNT · Phase 2）。 */
private fun isCloudDetail(sourceId: String): Boolean =
    SourceRegistry.byId(sourceId)?.category == SourceCategory.CLOUD_ACCOUNT

private fun thresholdLine(type: MetricType?, unit: String?, low: Int, isServer: Boolean = false): String = when {
    isServer -> "占用预警线：≥ $low%"
    type == MetricType.AMOUNT -> "余额预警线：" + QuotaFormat.moneyUnit(unit, low.toDouble())
    else -> "低量阈值：$low%"
}

private fun metricTone(
    qb: QBColors,
    m: com.glmquota.widget.data.MonitorMetric,
    low: Int,
    isServer: Boolean = false,
    isCloud: Boolean = false,
): Color? =
    when {
        // 云账户：到期天数按 7 / 30 天分级；现金仅欠费（<0）标红，不把赠金账户 0 元现金误标黄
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
        // 服务器：占用反向语义 —— 达到高危线红、达到预警线黄、其余正常（绝不落入余量型 < low 分支）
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

/** 服务器节点的单条指标展示文案（qb-agent/v1 · Phase 1）。 */
private fun metricValueText(m: com.glmquota.widget.data.MonitorMetric): String = when {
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

/** 云账户单条指标展示（Phase 2 · 到期日 / 赠金 / 运行实例 / 逐台实例明细 / 子接口诊断）。 */
private fun cloudMetricText(m: com.glmquota.widget.data.MonitorMetric): String = when {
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

// ── 云账户 Hero（CLOUD_ACCOUNT · Phase 2 防反薅 + 每日计费自动扣减） ─────────

@Composable
private fun CloudHero(
    sourceId: String,
    primary: com.glmquota.widget.data.MonitorMetric?,
    snap: MonitorSnapshotEntity?,
    status: MonitorStatusEntity?,
    phase: Int,
    reduced: Boolean,
) {
    val qb = LocalQBColors.current
    val failed = phase == MonitorStatusEntity.PHASE_FAIL
    val metrics = snap?.metrics().orEmpty()
    fun metric(id: String): com.glmquota.widget.data.MonitorMetric? = metrics.firstOrNull { it.id == id }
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

/** 云账户关联的 qb-agent 服务器节点实时负载与 24h 趋势卡片（方案 A）。 */
@Composable
private fun CloudLinkedNodesSection(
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
                    Text(
                        "Load ${serverTileValue(load)}",
                        color = qb.secondary,
                        fontSize = 11.sp,
                    )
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

/** 关联服务器节点多选对话框：将已有 qb-agent 节点绑定到当前云账户。 */
@Composable
private fun QBLinkServerNodesDialog(
    monitorId: String,
    currentMeta: String,
    currentlyLinkedIds: Set<String>,
    allServerNodes: List<com.glmquota.widget.data.MonitorInstanceEntity>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    var selected by remember { mutableStateOf(currentlyLinkedIds) }

    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(QB.Radius.xl)
        Column(
            modifier = Modifier
                .clip(shape)
                .background(qb.surfaceElevated)
                .border(1.dp, qb.stroke, shape)
                .padding(QB.Space.s5),
        ) {
            Text("关联服务器节点", color = qb.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "勾选属于此云账户的 qb-agent 节点，详情页将直接嵌入实时指标与趋势图。",
                color = qb.muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(QB.Space.s3))
            if (allServerNodes.isEmpty()) {
                Text("暂无已添加的 qb-agent 服务器节点。", color = qb.muted, fontSize = 13.sp)
            } else {
                allServerNodes.forEach { node ->
                    val checked = node.id in selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(QB.Radius.input))
                            .background(if (checked) qb.brandSoft else qb.tile)
                            .border(1.dp, if (checked) qb.brand else qb.stroke, RoundedCornerShape(QB.Radius.input))
                            .clickable {
                                selected = if (checked) selected - node.id else selected + node.id
                            }
                            .padding(horizontal = QB.Space.s3, vertical = 10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(if (checked) qb.brand else qb.stroke),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (checked) QBIcon(id = R.drawable.ic_qb_check, tint = Color.White, size = 11.dp)
                        }
                        Spacer(Modifier.width(QB.Space.s2))
                        Column(Modifier.weight(1f)) {
                            Text(node.name, color = qb.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(node.host, color = qb.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Spacer(Modifier.height(QB.Space.s4))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onDismiss() }
                QBPrimaryButton(
                    text = "保存",
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) {
                    val json = JSONObject(if (currentMeta.isBlank()) "{}" else currentMeta)
                    val arr = JSONArray()
                    selected.forEach { arr.put(it) }
                    json.put("linkedNodeIds", arr)
                    MonitorRepository.setMetaJson(ctx, monitorId, json.toString())
                    onSaved()
                }
            }
        }
    }
}

/** 云账户锚定编辑（Phase 2 · 手动到期日 / 赠金余额 / 阿里云起算基线，写入 metaJson，密钥不动）。 */
@Composable
private fun QBCloudAnchorDialog(
    sourceId: String,
    monitorId: String,
    currentMeta: String,
    primary: com.glmquota.widget.data.MonitorMetric?,
    snap: MonitorSnapshotEntity?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    val spec = SourceRegistry.byId(sourceId)
    val isAliyun = sourceId == "aliyun_cloud"
    val isAws = sourceId == "aws_cloud"
    val base = JSONObject(if (currentMeta.isBlank()) "{}" else currentMeta)
    val initialCreditStr = base.optDouble("creditBalance", Double.NaN).let { if (it.isNaN()) "" else it.toString() }
    val initialAnchorDate = base.optString("creditAnchorDate", "")
    val initialDailyCost = base.optDouble("dailyCost", Double.NaN).let { if (it.isNaN() || it <= 0.0) "" else it.toString() }
    var expiry by remember {
        mutableStateOf(
            base.optLong("expiryAt", 0L).takeIf { it > 0 }
                ?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it)) }
                ?: "",
        )
    }
    var credit by remember { mutableStateOf(initialCreditStr) }
    var anchorDate by remember { mutableStateOf(initialAnchorDate) }
    var dailyCost by remember { mutableStateOf(initialDailyCost) }
    var error by remember { mutableStateOf<String?>(null) }
    val hint = primary?.resetAt?.takeIf { it > 0 }
        ?.let { "当前锚定到期日：" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it)) }
        ?: "未手动锚定，可自定义到期日与赠金余额"

    fun save() {
        val date = if (expiry.isBlank()) null else parseCloudDate(expiry.trim())
        if (expiry.isNotBlank() && date == null) {
            error = "到期日期格式应为 yyyy-MM-dd，例如 2027-06-30"
            return
        }
        val trimmedAnchor = anchorDate.trim()
        val parsedAnchorMs = if (trimmedAnchor.isBlank()) null else parseCloudDate(trimmedAnchor)
        if (trimmedAnchor.isNotBlank() && parsedAnchorMs == null) {
            error = "起算日期格式应为 yyyy-MM-dd，例如 2026-12-01"
            return
        }
        val json = JSONObject(if (currentMeta.isBlank()) "{}" else currentMeta)
        if (date != null && date > 0) json.put("expiryAt", date) else json.remove("expiryAt")
        val cb = credit.trim().toDoubleOrNull()
        if (cb != null && cb >= 0.0) {
            json.put("creditBalance", cb)
            val creditChanged = credit.trim() != initialCreditStr.trim()
            val anchorChanged = trimmedAnchor != initialAnchorDate.trim()
            if (isAliyun) {
                val dates = AliyunCloudAdapter.billingDates(System.currentTimeMillis())
                val hasBaseline = json.optString("creditBaselineMonth").isNotBlank()
                if (creditChanged || anchorChanged || !hasBaseline) {
                    val effectiveDate = trimmedAnchor.ifBlank { dates.todayDate }
                    val month = effectiveDate.take(7)
                    val curMonthSpend = snap?.metrics()
                        ?.firstOrNull { it.id == AliyunCloudAdapter.METRIC_MONTH_SPEND }
                        ?.currentValue ?: 0.0
                    json.put("creditAnchorDate", effectiveDate)
                    json.put("creditBaselineMonth", month)
                    // 若设为某月 1 号（或历史月份），基线消耗为 0，整月起扣；设为今天则以当前月已产生费用作基线，从此刻起扣
                    val baselineSpent = if (effectiveDate == dates.todayDate) curMonthSpend else 0.0
                    json.put("creditBaselineSpent", baselineSpent)
                }
            } else if (isAws) {
                val hasAnchor = json.optLong("creditAnchorAt", 0L) > 0L
                if (creditChanged || anchorChanged || !hasAnchor) {
                    val anchorMs = parsedAnchorMs ?: System.currentTimeMillis()
                    json.put("creditAnchorAt", anchorMs)
                    if (trimmedAnchor.isNotBlank()) json.put("creditAnchorDate", trimmedAnchor)
                    else json.remove("creditAnchorDate")
                }
            }
        } else {
            json.remove("creditBalance")
            json.remove("creditAnchorAt")
            json.remove("creditAnchorDate")
            json.remove("creditBaselineMonth")
            json.remove("creditBaselineSpent")
        }
        if (isAws) {
            val dc = dailyCost.trim().toDoubleOrNull()
            if (dc != null && dc > 0.0) json.put("dailyCost", dc) else json.remove("dailyCost")
        }
        MonitorRepository.setMetaJson(ctx, monitorId, json.toString())
        onSaved()
    }

    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(QB.Radius.xl)
        Column(
            modifier = Modifier
                .clip(shape)
                .background(qb.surfaceElevated)
                .border(1.dp, qb.stroke, shape)
                .padding(QB.Space.s5),
        ) {
            Text("编辑${spec?.displayName ?: "云账户"}锚定", color = qb.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(hint, color = qb.muted, fontSize = 12.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(QB.Space.s3))
            Text("到期日期（yyyy-MM-dd，留空 = 自动获取）", color = qb.muted, fontSize = 11.sp)
            Spacer(Modifier.height(4.dp))
            BasicTextField(
                value = expiry,
                onValueChange = { expiry = it; error = null },
                singleLine = true,
                textStyle = TextStyle(color = qb.ink, fontSize = 14.sp),
                cursorBrush = SolidColor(qb.brand),
                decorationBox = { inner ->
                    if (expiry.isEmpty()) Text("2027-06-30", color = qb.caption, fontSize = 13.sp)
                    inner()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.inputBg)
                    .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                    .padding(horizontal = QB.Space.s3, vertical = 10.dp),
            )
            Spacer(Modifier.height(QB.Space.s2))
            Text(
                if (isAliyun) "赠金余额（CNY · 将按阿里云账单自动扣减）" else "赠金余额（USD · 将按日费自动扣减）",
                color = qb.muted,
                fontSize = 11.sp,
            )
            Spacer(Modifier.height(4.dp))
            BasicTextField(
                value = credit,
                onValueChange = { credit = it.filter { ch -> ch.isDigit() || ch == '.' }; error = null },
                singleLine = true,
                textStyle = TextStyle(color = qb.ink, fontSize = 14.sp),
                cursorBrush = SolidColor(qb.brand),
                decorationBox = { inner ->
                    if (credit.isEmpty()) Text(if (isAliyun) "300.00" else "100.00", color = qb.caption, fontSize = 13.sp)
                    inner()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.inputBg)
                    .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                    .padding(horizontal = QB.Space.s3, vertical = 10.dp),
            )
            Spacer(Modifier.height(QB.Space.s2))
            Text("起算日期（yyyy-MM-dd，留空 = 今天当前余额起扣）", color = qb.muted, fontSize = 11.sp)
            Spacer(Modifier.height(4.dp))
            BasicTextField(
                value = anchorDate,
                onValueChange = { anchorDate = it; error = null },
                singleLine = true,
                textStyle = TextStyle(color = qb.ink, fontSize = 14.sp),
                cursorBrush = SolidColor(qb.brand),
                decorationBox = { inner ->
                    if (anchorDate.isEmpty()) Text("留空则从今天起按日扣减", color = qb.caption, fontSize = 12.sp)
                    inner()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.inputBg)
                    .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                    .padding(horizontal = QB.Space.s3, vertical = 10.dp),
            )
            if (isAws) {
                Spacer(Modifier.height(QB.Space.s2))
                Text("每日费用（USD/天，留空 = 按运行中 EC2 规格自动估算）", color = qb.muted, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                BasicTextField(
                    value = dailyCost,
                    onValueChange = { dailyCost = it.filter { ch -> ch.isDigit() || ch == '.' }; error = null },
                    singleLine = true,
                    textStyle = TextStyle(color = qb.ink, fontSize = 14.sp),
                    cursorBrush = SolidColor(qb.brand),
                    decorationBox = { inner ->
                        if (dailyCost.isEmpty()) Text("留空自动估算，如 0.76", color = qb.caption, fontSize = 12.sp)
                        inner()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(QB.Radius.input))
                        .background(qb.inputBg)
                        .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                        .padding(horizontal = QB.Space.s3, vertical = 10.dp),
                )
            }
            error?.let { msg ->
                Spacer(Modifier.height(QB.Space.s2))
                Text(msg, color = qb.err, fontSize = 12.sp, lineHeight = 17.sp)
            }
            Spacer(Modifier.height(QB.Space.s4))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    enabled = true,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onDismiss() }
                QBPrimaryButton(
                    text = "保存",
                    enabled = true,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { save() }
            }
        }
    }
}

/** 解析 yyyy-MM-dd 到毫秒；非法返回 null。 */
private fun parseCloudDate(text: String): Long? = runCatching {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    fmt.isLenient = false
    fmt.parse(text.trim())?.time
}.getOrNull()

// ── 服务器节点 Hero / 趋势（SERVER_NODE · Phase 1） ─────────────────────────

@Composable
private fun ServerHero(
    metrics: List<com.glmquota.widget.data.MonitorMetric>,
    status: MonitorStatusEntity?,
    phase: Int,
    low: Int,
    reduced: Boolean,
) {
    val qb = LocalQBColors.current
    val failed = phase == MonitorStatusEntity.PHASE_FAIL
    fun metric(id: String): com.glmquota.widget.data.MonitorMetric? = metrics.firstOrNull { it.id == id }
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

private fun serverQuantity(m: com.glmquota.widget.data.MonitorMetric?): String = when {
    m == null -> "—"
    m.totalValue > 0.0 -> formatServerQuantity(m.currentValue, m.totalValue, m.unit)
    m.currentValue > 0.0 -> QuotaFormat.number(m.currentValue.toLong()) + " " + m.unit
    else -> "—"
}

/** 服务器节点 24h 负载趋势（复用 QBSparkline，占用反向语义配色）。 */
@Composable
private fun ServerTrendCard(state: DetailState, reduced: Boolean) {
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

// ── 数据洞察 ────────────────────────────────────────────────────────────────

@Composable
private fun InsightSection(state: DetailState, isAmount: Boolean, unit: String?, low: Int) {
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

// ── Hero：金额型（修复币种硬编码） ──────────────────────────────────────────

@Composable
private fun AmountHero(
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

// ── 对话框 ──────────────────────────────────────────────────────────────────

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
        val shape = RoundedCornerShape(QB.Radius.xl)
        Column(
            modifier = Modifier
                .clip(shape)
                .background(qb.surfaceElevated)
                .border(1.dp, qb.stroke, shape)
                .padding(QB.Space.s5),
        ) {
            Text(title, color = qb.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(QB.Space.s3))
            BasicTextField(
                value = value,
                onValueChange = { if (!numeric || it.isEmpty() || it.matches(Regex("-?\\d*"))) value = it },
                singleLine = true,
                textStyle = TextStyle(color = qb.ink, fontSize = 15.sp, fontFeatureSettings = "tnum"),
                cursorBrush = SolidColor(qb.brand),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.inputBg)
                    .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                    .padding(horizontal = QB.Space.s3, vertical = 14.dp),
            )
            Spacer(Modifier.height(QB.Space.s4))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onDismiss() }
                QBPrimaryButton(
                    text = stringResource(R.string.action_verify_and_save),
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onConfirm(value) }
            }
        }
    }
}

@Composable
private fun QBReplaceKeyDialog(
    sourceId: String,
    currentHost: String,
    metaJson: String = "",
    onDismiss: () -> Unit,
    onSaved: (String, String?, AdapterResult.Success) -> Unit,
) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    val spec = SourceRegistry.byId(sourceId) ?: SourceRegistry.all.first()
    val adapter = MonitorAdapterRegistry.require(sourceId)
    var key by remember { mutableStateOf("") }
    var host by remember { mutableStateOf(currentHost) }
    var visible by remember { mutableStateOf(false) }
    var verifying by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = { if (!verifying) onDismiss() }) {
        val shape = RoundedCornerShape(QB.Radius.xl)
        Column(
            modifier = Modifier
                .clip(shape)
                .background(qb.surfaceElevated)
                .border(1.dp, qb.stroke, shape)
                .padding(QB.Space.s5),
        ) {
            Text("更换 ${spec.displayName} API Key", color = qb.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "验证通过后替换密钥，30 天趋势与热力日历完整保留。",
                color = qb.muted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(QB.Space.s3))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.inputBg)
                    .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                    .padding(horizontal = QB.Space.s3, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = key,
                    onValueChange = { key = it; error = null },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    textStyle = TextStyle(color = qb.ink, fontSize = 14.sp),
                    cursorBrush = SolidColor(qb.brand),
                    decorationBox = { inner ->
                        if (key.isEmpty()) Text(spec.keyHint, color = qb.caption, fontSize = 13.sp)
                        inner()
                    },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { visible = !visible }
                        .padding(4.dp),
                ) {
                    QBIcon(
                        id = if (visible) R.drawable.ic_qb_eye_off else R.drawable.ic_qb_eye,
                        tint = qb.muted,
                        size = 16.dp,
                    )
                }
            }
            Spacer(Modifier.height(QB.Space.s2))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(qb.brandSoft)
                        .clickable {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val raw = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                            val extracted = spec.keyPattern?.find(raw)?.value ?: raw.trim()
                            if (extracted.isNotBlank()) {
                                key = extracted
                                error = null
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    QBIcon(id = R.drawable.ic_qb_paste, tint = qb.brand, size = 13.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("从剪贴板粘贴", color = qb.brand, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (spec.supportsCustomHost) {
                Spacer(Modifier.height(QB.Space.s2))
                Text("API Host（可选）", color = qb.muted, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                BasicTextField(
                    value = host,
                    onValueChange = { host = it; error = null },
                    singleLine = true,
                    textStyle = TextStyle(color = qb.ink, fontSize = 13.sp),
                    cursorBrush = SolidColor(qb.brand),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(QB.Radius.input))
                        .background(qb.inputBg)
                        .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                        .padding(horizontal = QB.Space.s3, vertical = 10.dp),
                )
            }
            error?.let { msg ->
                Spacer(Modifier.height(QB.Space.s2))
                Text(
                    msg,
                    color = qb.err,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.qbErrorShake(msg, rememberReducedMotion()),
                )
            }
            Spacer(Modifier.height(QB.Space.s4))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    enabled = !verifying,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onDismiss() }
                QBPrimaryButton(
                    text = if (verifying) "验证中…" else "验证并保存",
                    enabled = key.isNotBlank() && !verifying,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) {
                    verifying = true
                    error = null
                    val k = key.trim()
                    val h = host.trim().ifBlank { adapter.defaultHost() }
                    Thread {
                        val res = adapter.fetch(k, h, metaJson)
                        (ctx as? Activity)?.runOnUiThread {
                            verifying = false
                            when (res) {
                                is AdapterResult.Success -> onSaved(k, if (spec.supportsCustomHost) h else null, res)
                                is AdapterResult.Failure -> error = when (res.kind) {
                                    "AUTH" -> "Key 无效，请确认已复制完整且未撤销。"
                                    "RATE" -> "请求过于频繁，请稍后再试。"
                                    "NETWORK" -> "无法连接 $h，请检查网络。"
                                    else -> res.message
                                }
                            }
                        }
                    }.start()
                }
            }
        }
    }
}

@Composable
private fun QBConfirmDialog(title: String, body: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val qb = LocalQBColors.current
    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(QB.Radius.xl)
        Column(
            modifier = Modifier
                .clip(shape)
                .background(qb.surfaceElevated)
                .border(1.dp, qb.stroke, shape)
                .padding(QB.Space.s5),
        ) {
            Text(title, color = qb.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(QB.Space.s2))
            Text(body, color = qb.secondary, fontSize = 13.sp, lineHeight = 19.sp)
            Spacer(Modifier.height(QB.Space.s4))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onDismiss() }
                QBDangerButton(
                    text = stringResource(R.string.action_confirm),
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onConfirm() }
            }
        }
    }
}

package com.glmquota.widget

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.adapter.ServerAgentAdapter
import com.glmquota.widget.adapter.SourceCategory
import com.glmquota.widget.adapter.SourceRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorDatabase
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorSnapshotEntity
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.QuotaWasteAdvisor
import com.glmquota.widget.data.RefreshEngine
import com.glmquota.widget.data.TrendMath
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.QBState
import com.glmquota.widget.ui.QBTheme
import com.glmquota.widget.ui.components.QBBrandBadge
import com.glmquota.widget.ui.components.QBElevatedCard
import com.glmquota.widget.ui.components.QBIcon
import com.glmquota.widget.ui.components.QBIconButton
import com.glmquota.widget.ui.components.QBInlineNotice
import com.glmquota.widget.ui.components.QBMetricRow
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.QBServerRadarSection
import com.glmquota.widget.ui.components.QBSparkline
import com.glmquota.widget.ui.components.QBStatTile
import com.glmquota.widget.ui.components.QBStatusChip
import com.glmquota.widget.ui.components.QBTopBar
import com.glmquota.widget.ui.components.qbPressable
import com.glmquota.widget.ui.detail.AmountHero
import com.glmquota.widget.ui.detail.CloudHero
import com.glmquota.widget.ui.detail.CloudLinkedNodesSection
import com.glmquota.widget.ui.detail.DetailActionTile
import com.glmquota.widget.ui.detail.DetailState
import com.glmquota.widget.ui.detail.InsightSection
import com.glmquota.widget.ui.detail.LinkedServerNode
import com.glmquota.widget.ui.detail.PercentHero
import com.glmquota.widget.ui.detail.QBCloudAnchorDialog
import com.glmquota.widget.ui.detail.QBConfirmDialog
import com.glmquota.widget.ui.detail.QBInputDialog
import com.glmquota.widget.ui.detail.QBLinkServerNodesDialog
import com.glmquota.widget.ui.detail.QBReplaceKeyDialog
import com.glmquota.widget.ui.detail.ServerHero
import com.glmquota.widget.ui.detail.ServerTrendCard
import com.glmquota.widget.ui.detail.cloudMetricText
import com.glmquota.widget.ui.detail.isCloudDetail
import com.glmquota.widget.ui.detail.isServerDetail
import com.glmquota.widget.ui.detail.metricTone
import com.glmquota.widget.ui.detail.metricValueText
import com.glmquota.widget.ui.detail.primaryRemainingPct
import com.glmquota.widget.ui.detail.thresholdLine
import com.glmquota.widget.ui.qbEnterReveal
import com.glmquota.widget.ui.rememberReducedMotion
import java.util.Locale
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * 监控详情（v1.50 模块化版）：
 *  - 主屏幕编排、数据加载、快捷操作与时间轴；
 *  - Hero / 洞察 / 关联节点见 [com.glmquota.widget.ui.detail.DetailSections]；
 *  - 全部编辑与锚定对话框见 [com.glmquota.widget.ui.detail.DetailDialogs]。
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
        val isCloudInst = SourceRegistry.byId(inst.sourceId)?.category == SourceCategory.CLOUD_ACCOUNT
        val daySamples = MonitorRepository.trendOf(ctx, id, now - TrendMath.DAY_MS)
            .mapNotNull { if (isCloudInst) it.value?.toFloat() else it.pct?.toFloat() }
        val trendStat = if (daySamples.isNotEmpty()) {
            if (SourceRegistry.byId(inst.sourceId)?.category == SourceCategory.SERVER_NODE) {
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
    val cloudDays = primary?.takeIf { it.type == MetricType.DURATION && it.unit == "天" }?.currentValue
    val serverMetrics = snap?.metrics().orEmpty()
    fun serverMetric(id: String): MonitorMetric? = serverMetrics.firstOrNull { it.id == id }
    val serverLoadState = if (isServer) {
        serverMetric(ServerAgentAdapter.METRIC_MEM)?.remainingPercent?.let { QBFluid.loadStateOf(it) }
    } else null

    val expiringQuota = remember(snap, isServer, isCloud) {
        if (isServer || isCloud || snap == null) null
        else QuotaWasteAdvisor.evaluateMetrics(inst.id, inst.sourceId, inst.name, snap.metrics())
    }

    val chipState = when {
        !inst.enabled -> QBState.FAIL
        refreshing || phase == MonitorStatusEntity.PHASE_RUNNING -> QBState.RUNNING
        phase == MonitorStatusEntity.PHASE_FAIL -> QBState.WARN
        isServer && serverLoadState == QBFluid.FluidState.ALERT -> QBState.WARN
        isServer && serverLoadState == QBFluid.FluidState.CAUTION -> QBState.LOW
        isServer -> QBState.OK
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

        expiringQuota?.let { alert ->
            QBInlineNotice("⚡ 别浪费：${QuotaWasteAdvisor.detailLine(alert)}")
            Spacer(Modifier.height(QB.Space.s3))
        }

        // ── 主指标 Hero ───────────────────────────────────────────
        if (isServer) {
            ServerHero(metrics = serverMetrics, status = status, phase = phase, low = low, reduced = reduced)
            Spacer(Modifier.height(QB.Space.s4))
            QBServerRadarSection(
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

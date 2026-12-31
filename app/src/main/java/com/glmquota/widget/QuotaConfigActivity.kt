package com.glmquota.widget

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.Canvas
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.glmquota.widget.adapter.ServerAgentAdapter
import com.glmquota.widget.data.AmbientSoundEngine
import com.glmquota.widget.data.BriefingStore
import com.glmquota.widget.data.FocusMath
import com.glmquota.widget.data.FocusPhase
import com.glmquota.widget.data.FocusStore
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.QuotaWasteAdvisor
import com.glmquota.widget.data.RefreshEngine
import com.glmquota.widget.data.TrendMath
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.QBTheme
import com.glmquota.widget.ui.ShakeRefreshEffect
import com.glmquota.widget.ui.components.MascotMood
import com.glmquota.widget.ui.components.QBInlineNotice
import com.glmquota.widget.ui.components.QBMascotBanner
import com.glmquota.widget.ui.home.AccountSpendSlice
import com.glmquota.widget.ui.home.BriefingTabContent
import com.glmquota.widget.ui.home.BurnRank
import com.glmquota.widget.ui.home.BurnRankCard
import com.glmquota.widget.ui.home.CloudHeroCard
import com.glmquota.widget.ui.home.CurrencySpendSummary
import com.glmquota.widget.ui.home.EmptyHomeCard
import com.glmquota.widget.ui.home.EmptyServerCard
import com.glmquota.widget.ui.home.FocusTabContent
import com.glmquota.widget.ui.home.FrostedBottomNavBar
import com.glmquota.widget.ui.home.HeroBalanceCard
import com.glmquota.widget.ui.home.HeroQuotaCard
import com.glmquota.widget.ui.home.HeroServerCard
import com.glmquota.widget.ui.home.HomeHeader
import com.glmquota.widget.ui.home.InstanceGroupCard
import com.glmquota.widget.ui.home.PagerDots
import com.glmquota.widget.ui.home.SectionTitle
import com.glmquota.widget.ui.home.SpendSummaryCard
import com.glmquota.widget.ui.home.SwitchChips
import com.glmquota.widget.ui.home.WasteAdvisorCard
import com.glmquota.widget.ui.home.WorkspaceModeSwitcher
import com.glmquota.widget.ui.home.isCloudRow
import com.glmquota.widget.ui.home.isServerRow
import com.glmquota.widget.ui.home.needsAttention
import com.glmquota.widget.ui.qbEnterReveal
import com.glmquota.widget.ui.rememberReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

/**
 * 首页（v1.50 · 模块化收口）：
 * 仅保留状态编排、异步刷新与路由；顶栏/底栏、Hero 卡片与列表洞察已拆至 `ui/home/`。
 */
class QuotaConfigActivity : ComponentActivity() {

    private var reloadHook: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        setContent {
            QBTheme {
                HomeScreen(registerReload = { reloadHook = it })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        reloadHook?.invoke()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7001)
        }
    }

    companion object {
        const val KEY_LAST_SELECTED = "home_selected_monitor"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(registerReload: (() -> Unit) -> Unit) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("glm_quota_prefs", Context.MODE_PRIVATE) }

    var rows by remember { mutableStateOf<List<MonitorRepository.HomeRow>>(emptyList()) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var categoryFilter by remember { mutableStateOf("all") }
    var burnMap by remember { mutableStateOf<Map<String, TrendMath.Burn>>(emptyMap()) }
    var burnRank by remember { mutableStateOf<List<BurnRank>>(emptyList()) }
    var spendSummaries by remember { mutableStateOf<List<CurrencySpendSummary>>(emptyList()) }
    var refreshingAll by remember { mutableStateOf(false) }
    var flashTick by remember { mutableIntStateOf(0) }
    var shakeTick by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    val syncingText = stringResource(R.string.home_sync_running)
    val haptics = LocalHapticFeedback.current

    // ── 专注陪跑与官方早报状态 ───────────────────────────────────
    val focusState by FocusStore.state.collectAsState()
    val briefingState by BriefingStore.state.collectAsState()
    var workspaceMode by remember { mutableIntStateOf(0) } // 0 = 官方早报, 1 = 专注陪跑
    var focusNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isResumed = true
                    focusNowMs = System.currentTimeMillis()
                    FocusStore.syncTick(ctx, focusNowMs)
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isResumed = false
                    AmbientSoundEngine.stop()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            AmbientSoundEngine.stop()
        }
    }
    LaunchedEffect(Unit) {
        FocusStore.ensureLoaded(ctx)
        BriefingStore.ensureLoaded(ctx)
    }
    LaunchedEffect(isResumed, focusState.running) {
        if (!isResumed || !focusState.running) return@LaunchedEffect
        while (true) {
            val t = System.currentTimeMillis()
            focusNowMs = t
            if (FocusStore.syncTick(ctx, t)) {
                AmbientSoundEngine.playDoneChime()
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            delay(1000L)
        }
    }
    LaunchedEffect(isResumed, focusState.running, focusState.phase, focusState.sound) {
        val shouldPlay = isResumed && focusState.running && focusState.phase == FocusPhase.FOCUS
        AmbientSoundEngine.setPlaying(focusState.sound, active = shouldPlay)
    }

    var loadJob by remember { mutableStateOf<Job?>(null) }
    var noticeJob by remember { mutableStateOf<Job?>(null) }

    fun showTransientNotice(msg: String) {
        notice = msg
        noticeJob?.cancel()
        noticeJob = scope.launch {
            delay(3600L)
            notice = null
        }
    }

    fun refreshBriefing(showFeedback: Boolean = true) {
        if (briefingState.refreshing) return
        scope.launch {
            val msg = withContext(Dispatchers.IO) { BriefingStore.refreshBlocking(ctx) }
            if (showFeedback) showTransientNotice(msg)
        }
    }

    fun computeBurnMap(list: List<MonitorRepository.HomeRow>): Map<String, TrendMath.Burn> {
        val now = System.currentTimeMillis()
        val since = now - TrendMath.DAY_MS * 7
        val map = LinkedHashMap<String, TrendMath.Burn>()
        list.forEach { row ->
            val primary = row.snapshot?.primary() ?: return@forEach
            if (primary.type != MetricType.AMOUNT) return@forEach
            val samples = MonitorRepository.trendOf(ctx, row.instance.id, since)
                .map { TrendMath.Sample(it.time, it.value ?: 0.0) }
            TrendMath.burn(samples, now).let { map[row.instance.id] = it }
        }
        return map
    }

    fun computeSpendSummaries(list: List<MonitorRepository.HomeRow>): List<CurrencySpendSummary> {
        val now = System.currentTimeMillis()
        val s1 = now - TrendMath.DAY_MS
        val s7 = now - TrendMath.DAY_MS * 7
        val s30 = now - TrendMath.DAY_MS * 30
        val byCurrency = LinkedHashMap<String, MutableList<AccountSpendSlice>>()
        val totals = LinkedHashMap<String, Triple<Double, Double, Double>>()

        list.forEach { row ->
            val primary = row.snapshot?.primary() ?: return@forEach
            if (primary.type != MetricType.AMOUNT) return@forEach
            val samples = MonitorRepository.trendOf(ctx, row.instance.id, s30)
                .mapNotNull { e -> e.value?.let { TrendMath.Sample(e.time, it) } }
            if (samples.size < 2) return@forEach
            val d1 = TrendMath.spentSince(samples, s1)
            val d7 = TrendMath.spentSince(samples, s7)
            val d30 = TrendMath.spentSince(samples, s30)
            if (d1 <= 0.0 && d7 <= 0.0 && d30 <= 0.0) return@forEach
            val curKey = primary.unit.uppercase(Locale.US).ifBlank { "CNY" }
            val prev = totals[curKey] ?: Triple(0.0, 0.0, 0.0)
            totals[curKey] = Triple(prev.first + d1, prev.second + d7, prev.third + d30)
            byCurrency.getOrPut(curKey) { ArrayList() }.add(
                AccountSpendSlice(
                    id = row.instance.id,
                    sourceId = row.instance.sourceId,
                    name = row.instance.name,
                    spend30 = d30,
                ),
            )
        }
        return totals.entries.mapNotNull { (unit, t) ->
            val slices = byCurrency[unit]?.filter { it.spend30 > 0.0 }?.sortedByDescending { it.spend30 }.orEmpty()
            if (t.third <= 0.0) null
            else CurrencySpendSummary(unit = unit, today = t.first, week = t.second, month = t.third, slices = slices)
        }
    }

    fun computeBurnRank(list: List<MonitorRepository.HomeRow>): List<BurnRank> {
        val now = System.currentTimeMillis()
        val since = now - TrendMath.DAY_MS
        val ranks = list.mapNotNull { row ->
            val snap = row.snapshot ?: return@mapNotNull null
            if (isServerRow(row) || isCloudRow(row)) return@mapNotNull null
            val primary = snap.primary() ?: return@mapNotNull null
            if (primary.type == MetricType.AMOUNT) {
                val samples = MonitorRepository.trendOf(ctx, row.instance.id, now - TrendMath.DAY_MS * 7)
                    .map { TrendMath.Sample(it.time, it.value ?: 0.0) }
                val spent = TrendMath.spentSince(samples, since)
                if (spent <= 0.0) null else BurnRank(
                    id = row.instance.id,
                    sourceId = row.instance.sourceId,
                    name = row.instance.name,
                    amount = spent,
                    unit = primary.unit,
                )
            } else {
                val weekly = MonitorMetric.weeklyOf(snap.metrics()) ?: return@mapNotNull null
                val used = 100.0 - (weekly.remainingPercent ?: return@mapNotNull null)
                if (used <= 0.0) null else BurnRank(
                    id = row.instance.id,
                    sourceId = row.instance.sourceId,
                    name = row.instance.name,
                    amount = used,
                    percent = true,
                )
            }
        }
        return ranks.sortedWith(compareBy<BurnRank> { it.percent }.thenByDescending { it.amount })
    }

    fun load() {
        loadJob?.cancel()
        val prevSelected = selectedId
        loadJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                val loaded = MonitorRepository.homeRows(ctx)
                val remembered = prefs.getString(QuotaConfigActivity.KEY_LAST_SELECTED, null)
                val sel = loaded.firstOrNull { it.instance.id == prevSelected }
                    ?: loaded.firstOrNull { it.instance.id == remembered && it.instance.enabled }
                    ?: loaded.firstOrNull { it.instance.enabled }
                    ?: loaded.firstOrNull()
                val burn = computeBurnMap(loaded)
                val rank = computeBurnRank(loaded)
                val spend = computeSpendSummaries(loaded)
                Triple(loaded to sel?.instance?.id, burn to rank, spend)
            }
            rows = result.first.first
            selectedId = result.first.second
            burnMap = result.second.first
            burnRank = result.second.second
            spendSummaries = result.third
        }
    }

    fun pick(id: String) {
        selectedId = id
        prefs.edit().putString(QuotaConfigActivity.KEY_LAST_SELECTED, id).apply()
    }

    fun postRefreshOutcome(outcome: RefreshEngine.Outcome) {
        refreshingAll = false
        notice = outcome.message
        flashTick += 1
        load()
        noticeJob?.cancel()
        noticeJob = scope.launch {
            delay(4000L)
            notice = null
        }
    }

    fun refreshAll() {
        if (refreshingAll) return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        refreshingAll = true
        notice = syncingText
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { RefreshEngine.manualRefreshAll(ctx) }
            postRefreshOutcome(outcome)
        }
    }

    fun refreshOne(id: String) {
        if (refreshingAll) return
        refreshingAll = true
        notice = syncingText
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { RefreshEngine.manualRefreshOne(ctx, id) }
            postRefreshOutcome(outcome)
        }
    }

    LaunchedEffect(Unit) { load() }
    registerReload { load() }

    val fails = rows.count { it.status?.phase == MonitorStatusEntity.PHASE_FAIL }
    val running = refreshingAll || rows.any { it.status?.phase == MonitorStatusEntity.PHASE_RUNNING }
    val aiRows = remember(rows) { rows.filterNot { isServerRow(it) || isCloudRow(it) } }
    val cloudRows = remember(rows) { rows.filter { isCloudRow(it) } }
    val serverNodeRows = remember(rows) { rows.filter { isServerRow(it) } }
    val linkedServerIds = remember(cloudRows, serverNodeRows) {
        val ids = HashSet<String>()
        for (cloud in cloudRows) {
            val meta = runCatching { JSONObject(cloud.instance.metaJson.ifBlank { "{}" }) }.getOrNull()
            val explicitArr = meta?.optJSONArray("linkedNodeIds")
            if (explicitArr != null) {
                for (i in 0 until explicitArr.length()) {
                    explicitArr.optString(i).takeIf(String::isNotBlank)?.let { ids += it }
                }
            } else {
                val instLabels = cloud.snapshot?.metrics().orEmpty()
                    .filter { it.id.startsWith("inst_") && it.id.endsWith("_info") }
                    .map { it.label.lowercase(Locale.US) }
                for (srv in serverNodeRows) {
                    val hostToken = srv.snapshot?.level?.substringBefore("·")?.trim()?.lowercase(Locale.US).orEmpty()
                    val nameToken = srv.instance.name.trim().lowercase(Locale.US)
                    if (instLabels.any { lbl ->
                            (hostToken.length >= 3 && lbl.contains(hostToken)) ||
                                (nameToken.length >= 3 && lbl.contains(nameToken))
                        }
                    ) {
                        ids += srv.instance.id
                    }
                }
            }
        }
        ids
    }
    val unlinkedServerRows = remember(serverNodeRows, linkedServerIds) {
        serverNodeRows.filterNot { it.instance.id in linkedServerIds }
    }
    val serverTabRows = remember(cloudRows, unlinkedServerRows) { cloudRows + unlinkedServerRows }

    val aiAttention = remember(aiRows) { aiRows.count { needsAttention(it) } }
    val serverAttention = remember(cloudRows, serverNodeRows) {
        (cloudRows + serverNodeRows).count { needsAttention(it) }
    }

    // 「别浪费」防过期额度检测
    val expiringQuotas = remember(aiRows, flashTick) {
        QuotaWasteAdvisor.evaluateRows(aiRows)
    }
    val topExpiring = expiringQuotas.firstOrNull()

    // 服务器稳态里程碑：有节点连续稳跑 ≥ 7 天且全站零异常 → 给小 Q 戴迷你皇冠彩蛋
    val steadyCrown = remember(rows, serverNodeRows, fails) {
        if (fails > 0 || rows.any { needsAttention(it) }) return@remember false
        serverNodeRows.any { srv ->
            val uptime = srv.snapshot?.metrics()
                ?.firstOrNull { it.id == ServerAgentAdapter.METRIC_UPTIME }
                ?.currentValue ?: 0.0
            uptime >= 7.0 * 86_400.0
        }
    }

    val activeTab = when (categoryFilter) {
        "server" -> 1
        "focus" -> 2
        else -> 0
    }
    val currentTabRows = if (activeTab == 1) serverTabRows else aiRows
    val currentAttention = if (activeTab == 1) serverAttention else aiAttention
    val isFocusRunning = focusState.running && focusState.phase != FocusPhase.IDLE
    val focusLiveClock = remember(focusState, focusNowMs) {
        if (focusState.running && focusState.phase != FocusPhase.IDLE) {
            FocusMath.formatClock(FocusMath.remainingMs(focusState, focusNowMs))
        } else null
    }

    // 算力小 Q 全局情绪态（融合专注陪跑与防浪费提醒）
    val mascotMood = remember(rows, running, fails, topExpiring, focusState.phase, focusState.running) {
        when {
            focusState.phase == FocusPhase.FOCUS && focusState.running -> MascotMood.FOCUS
            focusState.phase == FocusPhase.BREAK -> MascotMood.BREAK
            running -> MascotMood.SYNCING
            fails > 0 -> MascotMood.OFFLINE
            rows.any { needsAttention(it) } -> MascotMood.ALERT
            topExpiring != null -> MascotMood.NUDGE
            serverNodeRows.any { r ->
                val p = r.snapshot?.primary()
                p != null && (p.remainingPercent ?: p.currentValue) >= 65.0
            } -> MascotMood.TURBO
            else -> MascotMood.CHILL
        }
    }
    val mascotFocusQuip = when {
        focusState.phase == FocusPhase.FOCUS && focusState.running ->
            "正在陪跑「${focusState.taskTag}」· 还剩 ${focusLiveClock ?: ""}"
        focusState.phase == FocusPhase.BREAK ->
            "刚完成一轮专注，喝口水歇一会 🍵"
        else -> null
    }

    ShakeRefreshEffect(enabled = !reduced && rows.isNotEmpty() && activeTab != 2) {
        shakeTick += 1
        refreshAll()
    }

    // 切入官方早报且缓存为空或超过 15 分钟时，自动静默拉取
    LaunchedEffect(activeTab, workspaceMode) {
        if (activeTab == 2 && workspaceMode == 0 && BriefingStore.shouldAutoRefresh()) {
            refreshBriefing(showFeedback = false)
        }
    }

    val latestUnreadBriefing = remember(briefingState.items, briefingState.readIds) {
        briefingState.items.firstOrNull { it.id !in briefingState.readIds }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(qb.bg),
    ) {
        // 浅色模式柔雾天光底晕：让瓷白玻璃卡片与悬浮底栏在浅色画布上更有通透层次感
        if (!qb.isDark) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val topCenter = Offset(size.width * 0.85f, size.height * 0.04f)
                val topR = size.width * 0.92f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            qb.preset.swatchStart.copy(alpha = 0.14f),
                            Color.Transparent,
                        ),
                        center = topCenter,
                        radius = topR,
                    ),
                    radius = topR,
                    center = topCenter,
                )
                val midCenter = Offset(size.width * 0.10f, size.height * 0.34f)
                val midR = size.width * 0.82f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            qb.preset.swatchEnd.copy(alpha = 0.10f),
                            Color.Transparent,
                        ),
                        center = midCenter,
                        radius = midR,
                    ),
                    radius = midR,
                    center = midCenter,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding(),
        ) {
        val isBriefingView = activeTab == 2 && workspaceMode == 0
        PullToRefreshBox(
            isRefreshing = if (isBriefingView) briefingState.refreshing else refreshingAll,
            onRefresh = {
                if (isBriefingView) refreshBriefing(showFeedback = true)
                else refreshAll()
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                Column(modifier = Modifier.padding(horizontal = QB.Space.s5)) {
                    Spacer(Modifier.height(QB.Space.s4))
                    val focusHeaderSub = if (activeTab == 2) {
                        val todayDate = remember {
                            java.text.SimpleDateFormat("M月d日 · EEE", Locale.CHINESE).format(java.util.Date())
                        }
                        if (workspaceMode == 0) {
                            "$todayDate · 官方直连早报（未读 ${briefingState.unreadCount}）"
                        } else if (focusState.todayMinutes > 0) {
                            "$todayDate · 今日专注 ${focusState.todayMinutes} 分钟"
                        } else {
                            "$todayDate · 小 Q 专注陪跑"
                        }
                    } else null
                    HomeHeader(
                        total = currentTabRows.size,
                        attention = if (activeTab == 2) 0 else currentAttention,
                        running = if (isBriefingView) briefingState.refreshing else running,
                        fails = fails,
                        refreshing = if (isBriefingView) briefingState.refreshing else refreshingAll,
                        reduced = reduced,
                        onAdd = { openAdd(ctx) },
                        onRefresh = {
                            if (isBriefingView) refreshBriefing(showFeedback = true)
                            else refreshAll()
                        },
                        onSettings = { openSettings(ctx) },
                        customSubtitle = focusHeaderSub,
                    )
                    if (activeTab != 2) {
                        Spacer(Modifier.height(QB.Space.s3))
                        QBMascotBanner(
                            mood = mascotMood,
                            reduced = reduced,
                            nudgeQuip = topExpiring?.let { QuotaWasteAdvisor.mascotQuip(it) },
                            focusQuip = mascotFocusQuip,
                            crowned = steadyCrown,
                            shakeTick = shakeTick,
                            onOpenStandBy = {
                                ctx.startActivity(Intent(ctx, StandByActivity::class.java))
                            },
                        )
                    }
                    if (activeTab == 0 && expiringQuotas.isNotEmpty()) {
                        Spacer(Modifier.height(QB.Space.s2))
                        WasteAdvisorCard(
                            items = expiringQuotas,
                            onJumpToMonitor = { id ->
                                pick(id)
                                openDetail(ctx, id)
                            },
                        )
                    }
                    notice?.let {
                        Spacer(Modifier.height(QB.Space.s3))
                        QBInlineNotice(it)
                    }
                }

                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        if (reduced) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            val forward = targetState > initialState
                            (slideInHorizontally(
                                animationSpec = tween(280, easing = FastOutSlowInEasing),
                                initialOffsetX = { w -> if (forward) (w * 0.14f).toInt() else -(w * 0.14f).toInt() },
                            ) + fadeIn(tween(240, easing = FastOutSlowInEasing))) togetherWith
                                (slideOutHorizontally(
                                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                                    targetOffsetX = { w -> if (forward) -(w * 0.10f).toInt() else (w * 0.10f).toInt() },
                                ) + fadeOut(tween(170)))
                        }
                    },
                    label = "homeTabTransition",
                ) { tab ->
                    if (tab == 2) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(horizontal = QB.Space.s5)) {
                                Spacer(Modifier.height(QB.Space.s3))
                                WorkspaceModeSwitcher(
                                    mode = workspaceMode,
                                    focusRunning = isFocusRunning,
                                    unreadCount = briefingState.unreadCount,
                                    reduced = reduced,
                                    onSelect = { workspaceMode = it },
                                )
                            }
                            if (workspaceMode == 0) {
                                BriefingTabContent(
                                    state = briefingState,
                                    reduced = reduced,
                                    onRefresh = { refreshBriefing(showFeedback = true) },
                                    onOpenItem = { item ->
                                        BriefingStore.markRead(ctx, item.id)
                                        val activity = ctx as? ComponentActivity
                                        val opened = activity != null && BriefingReaderActivity.open(activity, item)
                                        if (!opened) {
                                            showTransientNotice("链接无效或暂不可访问")
                                        }
                                    },
                                    onToggleSave = { BriefingStore.toggleSaved(ctx, it) },
                                    onMarkAllRead = {
                                        BriefingStore.markAllRead(ctx)
                                        showTransientNotice("早报已全部标为已读")
                                    },
                                    onToggleSource = { sid, enabled ->
                                        BriefingStore.toggleSource(ctx, sid, enabled)
                                    },
                                    onAddCustomSource = { raw, name, cat ->
                                        val added = BriefingStore.addCustomSource(ctx, raw, name, cat)
                                        if (added != null) {
                                            showTransientNotice("已添加「${added.name}」")
                                        }
                                    },
                                    onRemoveCustomSource = { sid ->
                                        BriefingStore.removeCustomSource(ctx, sid)
                                    },
                                )
                            } else {
                                FocusTabContent(
                                    state = focusState,
                                    nowMs = focusNowMs,
                                    reduced = reduced,
                                    topExpiring = topExpiring,
                                    latestUnreadBriefing = latestUnreadBriefing,
                                    unreadBriefingCount = briefingState.unreadCount,
                                    onToggleStartPause = {
                                        focusNowMs = System.currentTimeMillis()
                                        FocusStore.toggleStartPause(ctx, focusNowMs)
                                    },
                                    onReset = { FocusStore.reset(ctx) },
                                    onExtend5Min = {
                                        focusNowMs = System.currentTimeMillis()
                                        FocusStore.extendMinutes(ctx, 5, focusNowMs)
                                    },
                                    onSkipPhase = { FocusStore.skipPhase(ctx) },
                                    onSelectFocusMin = { FocusStore.setFocusMinutes(ctx, it) },
                                    onSelectBreakMin = { FocusStore.setBreakMinutes(ctx, it) },
                                    onSelectTag = { FocusStore.setTaskTag(ctx, it) },
                                    onSelectSound = { FocusStore.setAmbientSound(ctx, it) },
                                    onOpenFocusStandBy = {
                                        ctx.startActivity(
                                            Intent(ctx, StandByActivity::class.java)
                                                .putExtra(StandByActivity.EXTRA_START_IN_FOCUS, true),
                                        )
                                    },
                                    onJumpToExpiring = { id ->
                                        pick(id)
                                        openDetail(ctx, id)
                                    },
                                    onOpenBriefing = { workspaceMode = 0 },
                                )
                            }
                            Spacer(Modifier.height(104.dp))
                        }
                        return@AnimatedContent
                    }
                    val tabRows = if (tab == 0) aiRows else serverTabRows
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (tabRows.isEmpty()) {
                            Column(modifier = Modifier.padding(horizontal = QB.Space.s5)) {
                                Spacer(Modifier.height(QB.Space.s5))
                                if (tab == 0) EmptyHomeCard(onAdd = { openAdd(ctx) })
                                else EmptyServerCard(onAdd = { openAdd(ctx) })
                            }
                        } else {
                            val tabChipListState = rememberLazyListState()
                            val tabSelectedId = tabRows.firstOrNull { it.instance.id == selectedId }?.instance?.id
                                ?: tabRows.first().instance.id
                            val pagerState = rememberPagerState(
                                initialPage = tabRows.indexOfFirst { it.instance.id == tabSelectedId }.coerceAtLeast(0),
                                pageCount = { tabRows.size },
                            )
                            LaunchedEffect(pagerState, tabRows) {
                                snapshotFlow { pagerState.settledPage }
                                    .distinctUntilChanged()
                                    .collect { page ->
                                        val row = tabRows.getOrNull(page) ?: return@collect
                                        if (row.instance.id != selectedId) pick(row.instance.id)
                                        if (tabRows.size > 1) tabChipListState.animateScrollToItem(page)
                                    }
                            }
                            LaunchedEffect(tabSelectedId, tabRows) {
                                val idx = tabRows.indexOfFirst { it.instance.id == tabSelectedId }
                                if (idx >= 0 && idx != pagerState.currentPage) {
                                    pagerState.scrollToPage(idx)
                                }
                            }

                            if (tabRows.size > 1) {
                                Spacer(Modifier.height(QB.Space.s3))
                                SwitchChips(
                                    rows = tabRows,
                                    selectedId = tabSelectedId,
                                    listState = tabChipListState,
                                    onPick = { id ->
                                        pick(id)
                                        val idx = tabRows.indexOfFirst { it.instance.id == id }
                                        if (idx >= 0) {
                                            scope.launch {
                                                if (reduced) pagerState.scrollToPage(idx)
                                                else pagerState.animateScrollToPage(idx)
                                            }
                                        }
                                    },
                                )
                            }

                            Spacer(Modifier.height(QB.Space.s3))

                            val parallaxMaxPx = with(LocalDensity.current) { 20.dp.toPx() }
                            HorizontalPager(
                                state = pagerState,
                                contentPadding = PaddingValues(horizontal = QB.Space.s5),
                                pageSpacing = QB.Space.s3,
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .qbEnterReveal(index = 0, reduced = reduced),
                            ) { page ->
                                val row = tabRows[page]
                                val isServer = isServerRow(row)
                                val isCloud = isCloudRow(row)
                                val isAmount = !isServer && !isCloud && row.snapshot?.primary()?.type == MetricType.AMOUNT
                                val isRefreshingRow = refreshingAll || row.status?.phase == MonitorStatusEntity.PHASE_RUNNING
                                val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                                val absOff = abs(pageOffset).coerceIn(0f, 1f)
                                val cardScale = if (reduced) 1f else 1f - absOff * 0.055f
                                val cardAlpha = if (reduced) 1f else 1f - absOff * 0.24f
                                val parallaxPx = if (reduced) 0f else pageOffset * parallaxMaxPx

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            scaleX = cardScale
                                            scaleY = cardScale
                                            alpha = cardAlpha
                                        },
                                ) {
                                    when {
                                        isServer -> HeroServerCard(
                                            row = row,
                                            reduced = reduced,
                                            refreshing = isRefreshingRow,
                                            flashKey = flashTick,
                                            parallaxX = parallaxPx,
                                            onOpenDetail = { openDetail(ctx, row.instance.id) },
                                        )
                                        isCloud -> CloudHeroCard(
                                            row = row,
                                            reduced = reduced,
                                            refreshing = isRefreshingRow,
                                            flashKey = flashTick,
                                            parallaxX = parallaxPx,
                                            onOpenDetail = { openDetail(ctx, row.instance.id) },
                                        )
                                        isAmount -> HeroBalanceCard(
                                            row = row,
                                            burn = burnMap[row.instance.id],
                                            reduced = reduced,
                                            refreshing = isRefreshingRow,
                                            flashKey = flashTick,
                                            parallaxX = parallaxPx,
                                            onOpenDetail = { openDetail(ctx, row.instance.id) },
                                            onRefresh = { refreshOne(row.instance.id) },
                                        )
                                        else -> HeroQuotaCard(
                                            row = row,
                                            reduced = reduced,
                                            refreshing = isRefreshingRow,
                                            flashKey = flashTick,
                                            parallaxX = parallaxPx,
                                            onOpenDetail = { openDetail(ctx, row.instance.id) },
                                        )
                                    }
                                }
                            }

                            if (tabRows.size > 1) {
                                Spacer(Modifier.height(10.dp))
                                PagerDots(count = tabRows.size, current = pagerState.currentPage, reduced = reduced)
                            }

                            Column(modifier = Modifier.padding(horizontal = QB.Space.s5)) {
                                if (tab == 0) {
                                    Spacer(Modifier.height(QB.Space.s4))
                                    Box(Modifier.qbEnterReveal(index = 1, reduced = reduced)) {
                                        SectionTitle(stringResource(R.string.home_section_main), aiRows.size)
                                    }
                                    Spacer(Modifier.height(QB.Space.s2))
                                    Box(Modifier.qbEnterReveal(index = 2, reduced = reduced)) {
                                        InstanceGroupCard(
                                            rows = aiRows,
                                            burnMap = burnMap,
                                            reduced = reduced,
                                            onOpen = { openDetail(ctx, it) },
                                        )
                                    }
                                    if (spendSummaries.isNotEmpty()) {
                                        Spacer(Modifier.height(QB.Space.s5))
                                        Box(Modifier.qbEnterReveal(index = 3, reduced = reduced)) {
                                            SpendSummaryCard(summaries = spendSummaries, onOpen = { openDetail(ctx, it) })
                                        }
                                    }
                                    if (burnRank.isNotEmpty()) {
                                        Spacer(Modifier.height(QB.Space.s5))
                                        Box(Modifier.qbEnterReveal(index = 4, reduced = reduced)) {
                                            BurnRankCard(items = burnRank, onOpen = { openDetail(ctx, it) })
                                        }
                                    }
                                } else {
                                    if (cloudRows.isNotEmpty()) {
                                        Spacer(Modifier.height(QB.Space.s4))
                                        Box(Modifier.qbEnterReveal(index = 1, reduced = reduced)) {
                                            SectionTitle("云账户与赠金", cloudRows.size)
                                        }
                                        Spacer(Modifier.height(QB.Space.s2))
                                        Box(Modifier.qbEnterReveal(index = 2, reduced = reduced)) {
                                            InstanceGroupCard(
                                                rows = cloudRows,
                                                burnMap = burnMap,
                                                reduced = reduced,
                                                onOpen = { openDetail(ctx, it) },
                                            )
                                        }
                                    }
                                    if (unlinkedServerRows.isNotEmpty()) {
                                        Spacer(Modifier.height(QB.Space.s4))
                                        Box(Modifier.qbEnterReveal(index = 3, reduced = reduced)) {
                                            SectionTitle("服务器节点", unlinkedServerRows.size)
                                        }
                                        Spacer(Modifier.height(QB.Space.s2))
                                        Box(Modifier.qbEnterReveal(index = 4, reduced = reduced)) {
                                            InstanceGroupCard(
                                                rows = unlinkedServerRows,
                                                burnMap = burnMap,
                                                reduced = reduced,
                                                onOpen = { openDetail(ctx, it) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(104.dp))
                    }
                }
            }
        }

        FrostedBottomNavBar(
            activeTab = activeTab,
            aiCount = aiRows.size,
            serverCount = serverTabRows.size,
            aiAlert = aiAttention > 0,
            serverAlert = serverAttention > 0,
            focusActive = isFocusRunning,
            focusBadge = if (activeTab != 2) focusLiveClock else null,
            briefingUnread = briefingState.unreadCount > 0,
            reduced = reduced,
            onSelect = { tab ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                categoryFilter = when (tab) {
                    1 -> "server"
                    2 -> "focus"
                    else -> "ai"
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 14.dp),
        )
        }
    }
}

private fun openDetail(ctx: Context, id: String) {
    val activity = ctx as? ComponentActivity ?: return
    activity.startActivity(
        Intent(activity, MonitorDetailActivity::class.java)
            .putExtra(MonitorDetailActivity.EXTRA_MONITOR_ID, id),
    )
    QBMotion.openWithTransition(activity)
}

private fun openSettings(ctx: Context) {
    val activity = ctx as? ComponentActivity
    ctx.startActivity(Intent(ctx, SettingsActivity::class.java))
    if (activity != null) QBMotion.openWithTransition(activity)
}

private fun openAdd(ctx: Context) {
    val activity = ctx as? ComponentActivity
    ctx.startActivity(Intent(ctx, AddMonitorActivity::class.java))
    if (activity != null) QBMotion.openWithTransition(activity)
}

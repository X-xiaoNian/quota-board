package com.glmquota.widget

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.adapter.AliyunCloudAdapter
import com.glmquota.widget.adapter.ServerAgentAdapter
import com.glmquota.widget.adapter.SourceCategory
import com.glmquota.widget.adapter.SourceRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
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
import com.glmquota.widget.ui.components.QBElevatedCard
import com.glmquota.widget.ui.components.QBFluidBar
import com.glmquota.widget.ui.components.QBFluidLevel
import com.glmquota.widget.ui.components.QBFluidRing
import com.glmquota.widget.ui.components.QBIcon
import com.glmquota.widget.ui.components.QBIconButton
import com.glmquota.widget.ui.components.QBInlineNotice
import com.glmquota.widget.ui.components.QBMetricRow
import com.glmquota.widget.ui.components.QBMoneyText
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.QBStatTile
import com.glmquota.widget.ui.components.QBStatusChip
import com.glmquota.widget.ui.components.qbPressable
import com.glmquota.widget.ui.qbAnimatedFloat
import com.glmquota.widget.ui.qbEnterReveal
import com.glmquota.widget.ui.rememberReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 首页（v1.36 · Design System v3 Porcelain & Obsidian）：
 *  - 极简顶栏（品牌标题 + 状态胶囊 + 添加/刷新/设置矢量图标键）；
 *  - 首屏聚焦 Hero 玻璃浮层主卡置顶（余额液面 / 额度圆环，支持横向平台胶囊切换 + 平滑过渡）；
 *  - 紧接「全部监控一览」分组卡（每行直出核心余量百分比/金额 + 迷你状态条，一屏扫全）；
 *  - 「消耗洞察」置于列表下方作为次级分析卡片。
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

/** 该行是否为服务器节点实例（SERVER_NODE · Phase 1）。 */
private fun isServerRow(row: MonitorRepository.HomeRow): Boolean =
    SourceRegistry.byId(row.instance.sourceId)?.category == SourceCategory.SERVER_NODE

/** 该行是否为云账户实例（CLOUD_ACCOUNT · Phase 2 到期监控）。 */
private fun isCloudRow(row: MonitorRepository.HomeRow): Boolean =
    SourceRegistry.byId(row.instance.sourceId)?.category == SourceCategory.CLOUD_ACCOUNT

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(registerReload: (() -> Unit) -> Unit) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val main = remember { Handler(Looper.getMainLooper()) }
    val prefs = remember { ctx.getSharedPreferences("glm_quota_prefs", Context.MODE_PRIVATE) }

    var rows by remember { mutableStateOf<List<MonitorRepository.HomeRow>>(emptyList()) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var categoryFilter by remember { mutableStateOf("all") }
    var burnMap by remember { mutableStateOf<Map<String, TrendMath.Burn>>(emptyMap()) }
    var burnRank by remember { mutableStateOf<List<BurnRank>>(emptyList()) }
    var spendSummaries by remember { mutableStateOf<List<CurrencySpendSummary>>(emptyList()) }
    var refreshingAll by remember { mutableStateOf(false) }
    var flashTick by remember { mutableStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    val syncingText = stringResource(R.string.home_sync_running)
    val haptics = LocalHapticFeedback.current

    fun computeBurnMap(list: List<MonitorRepository.HomeRow>): Map<String, TrendMath.Burn> {
        val now = System.currentTimeMillis()
        val since = now - TrendMath.DAY_MS * 7
        val map = LinkedHashMap<String, TrendMath.Burn>()
        list.forEach { row ->
            val primary = row.snapshot?.primary() ?: return@forEach
            if (primary.type != MetricType.AMOUNT) return@forEach
            val samples = MonitorRepository.trendOf(ctx, row.instance.id, since)
                .map { TrendMath.Sample(it.time, it.value ?: 0.0) }
            TrendMath.burn(samples, now)?.let { map[row.instance.id] = it }
        }
        return map
    }

    fun computeSpendSummaries(list: List<MonitorRepository.HomeRow>): List<CurrencySpendSummary> {
        val now = System.currentTimeMillis()
        val s1 = now - TrendMath.DAY_MS
        val s7 = now - TrendMath.DAY_MS * 7
        val s30 = now - TrendMath.DAY_MS * 30
        val byCurrency = LinkedHashMap<String, MutableList<AccountSpendSlice>>()
        val totals = LinkedHashMap<String, Triple<Double, Double, Double>>() // (today, d7, d30)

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
                )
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
            // 「近 24h 消耗榜」只统计 AI 订阅额度；服务器节点与云账户不参与榜单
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

    var loadJob by remember { mutableStateOf<Job?>(null) }
    var noticeJob by remember { mutableStateOf<Job?>(null) }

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

    // 底部导航 Tab：0 = 订阅（AI 订阅），1 = 服务器（云账户 + 服务器节点），彻底分离不混排
    val activeTab = if (categoryFilter == "server") 1 else 0
    val currentTabRows = if (activeTab == 0) aiRows else serverTabRows
    val currentAttention = if (activeTab == 0) aiAttention else serverAttention

    // 算力小精灵全局情绪态
    val mascotMood = remember(rows, running, fails) {
        when {
            running -> com.glmquota.widget.ui.components.MascotMood.SYNCING
            fails > 0 -> com.glmquota.widget.ui.components.MascotMood.OFFLINE
            rows.any { needsAttention(it) } -> com.glmquota.widget.ui.components.MascotMood.ALERT
            serverNodeRows.any { r ->
                val p = r.snapshot?.primary()
                p != null && (p.remainingPercent ?: p.currentValue) >= 65.0
            } -> com.glmquota.widget.ui.components.MascotMood.TURBO
            else -> com.glmquota.widget.ui.components.MascotMood.CHILL
        }
    }

    // 摇一摇刷新（非减少动效且有监控时生效）
    com.glmquota.widget.ui.ShakeRefreshEffect(enabled = !reduced && rows.isNotEmpty()) {
        refreshAll()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(qb.bg)
            .systemBarsPadding(),
    ) {
        PullToRefreshBox(
            isRefreshing = refreshingAll,
            onRefresh = { refreshAll() },
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                Column(modifier = Modifier.padding(horizontal = QB.Space.s5)) {
                    Spacer(Modifier.height(QB.Space.s4))
                    HomeHeader(
                        total = currentTabRows.size,
                        attention = currentAttention,
                        running = running,
                        fails = fails,
                        refreshing = refreshingAll,
                        reduced = reduced,
                        onAdd = { openAdd(ctx) },
                        onRefresh = { refreshAll() },
                        onSettings = { openSettings(ctx) },
                    )
                    Spacer(Modifier.height(QB.Space.s3))
                    com.glmquota.widget.ui.components.QBMascotBanner(
                        mood = mascotMood,
                        reduced = reduced,
                        onOpenStandBy = {
                            ctx.startActivity(Intent(ctx, StandByActivity::class.java))
                        },
                    )
                    notice?.let {
                        Spacer(Modifier.height(QB.Space.s3))
                        QBInlineNotice(it)
                    }
                }

                // 方向感知的滑动 + 淡入淡出过渡动画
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
                    val tabRows = if (tab == 0) aiRows else serverTabRows
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (tabRows.isEmpty()) {
                            Column(modifier = Modifier.padding(horizontal = QB.Space.s5)) {
                                Spacer(Modifier.height(QB.Space.s5))
                                if (tab == 0) {
                                    EmptyHomeCard(onAdd = { openAdd(ctx) })
                                } else {
                                    EmptyServerCard(onAdd = { openAdd(ctx) })
                                }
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
                                        if (row.instance.id != selectedId) {
                                            pick(row.instance.id)
                                        }
                                        if (tabRows.size > 1) {
                                            tabChipListState.animateScrollToItem(page)
                                        }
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
                                    if (isServer) {
                                        HeroServerCard(
                                            row = row,
                                            reduced = reduced,
                                            refreshing = isRefreshingRow,
                                            flashKey = flashTick,
                                            parallaxX = parallaxPx,
                                            onOpenDetail = { openDetail(ctx, row.instance.id) },
                                        )
                                    } else if (isCloud) {
                                        CloudHeroCard(
                                            row = row,
                                            reduced = reduced,
                                            refreshing = isRefreshingRow,
                                            flashKey = flashTick,
                                            parallaxX = parallaxPx,
                                            onOpenDetail = { openDetail(ctx, row.instance.id) },
                                        )
                                    } else if (isAmount) {
                                        HeroBalanceCard(
                                            row = row,
                                            burn = burnMap[row.instance.id],
                                            reduced = reduced,
                                            refreshing = isRefreshingRow,
                                            flashKey = flashTick,
                                            parallaxX = parallaxPx,
                                            onOpenDetail = { openDetail(ctx, row.instance.id) },
                                            onRefresh = { refreshOne(row.instance.id) },
                                        )
                                    } else {
                                        HeroQuotaCard(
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
                                    // ── 订阅 Tab：AI 订阅列表 + 账单汇总 + 24h 消耗榜 ──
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
                                    // ── 服务器 Tab：云账户与赠金 + 服务器节点分块展示 ──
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
                        // 为底部悬浮毛玻璃菜单留足呼吸空间
                        Spacer(Modifier.height(104.dp))
                    }
                }
            }
        }

        // 悬浮毛玻璃底部导航栏（订阅 / 服务器）
        FrostedBottomNavBar(
            activeTab = activeTab,
            aiCount = aiRows.size,
            serverCount = serverTabRows.size,
            aiAlert = aiAttention > 0,
            serverAlert = serverAttention > 0,
            reduced = reduced,
            onSelect = { tab ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                categoryFilter = if (tab == 1) "server" else "ai"
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 28.dp, vertical = 14.dp),
        )
    }
}

/** 悬浮毛玻璃底部导航栏：双层半透明玻璃底 + 顶边高光 + 弹性滑动选中胶囊。 */
@Composable
private fun FrostedBottomNavBar(
    activeTab: Int,
    aiCount: Int,
    serverCount: Int,
    aiAlert: Boolean,
    serverAlert: Boolean,
    reduced: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val qb = LocalQBColors.current
    val shape = CircleShape
    val glassBg = Brush.verticalGradient(
        listOf(
            qb.surfaceElevated.copy(alpha = if (qb.isDark) 0.80f else 0.86f),
            qb.surface.copy(alpha = if (qb.isDark) 0.68f else 0.76f),
        ),
    )
    val rimBrush = Brush.verticalGradient(listOf(qb.glassTop, qb.glassBottom))

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .shadow(
                elevation = if (qb.isDark) 18.dp else 14.dp,
                shape = shape,
                ambientColor = qb.glassShadow,
                spotColor = qb.glassShadow,
            )
            .clip(shape),
    ) {
        // 底层柔焦毛玻璃光晕层（不模糊前景文字与图标）
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(glassBg)
                .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(18.dp) else Modifier),
        )
        // 半透明顶层玻璃高光描边
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (qb.isDark) 0.08f else 0.42f),
                            Color.Transparent,
                        ),
                    ),
                )
                .border(1.dp, rimBrush, shape),
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp),
        ) {
            val tabWidth = maxWidth / 2
            val indicatorOffset by animateDpAsState(
                targetValue = if (activeTab == 0) 0.dp else tabWidth,
                animationSpec = if (reduced) snap() else QBMotion.springSnappy(),
                label = "navPillOffset",
            )

            // 弹性滑动选中胶囊
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(tabWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(qb.chipSelectedBg.copy(alpha = if (qb.isDark) 0.92f else 0.94f))
                    .border(1.dp, qb.chipSelectedBorder, CircleShape),
            )

            Row(modifier = Modifier.fillMaxSize()) {
                BottomNavItem(
                    label = if (aiCount > 0) "订阅 · $aiCount" else "订阅",
                    iconRes = R.drawable.ic_source_glm,
                    selected = activeTab == 0,
                    hasAlert = aiAlert,
                    reduced = reduced,
                    onClick = { onSelect(0) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                BottomNavItem(
                    label = if (serverCount > 0) "服务器 · $serverCount" else "服务器",
                    iconRes = R.drawable.ic_source_server,
                    selected = activeTab == 1,
                    hasAlert = serverAlert,
                    reduced = reduced,
                    onClick = { onSelect(1) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun BottomNavItem(
    label: String,
    iconRes: Int,
    selected: Boolean,
    hasAlert: Boolean,
    reduced: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val qb = LocalQBColors.current
    val tint by animateColorAsState(
        targetValue = if (selected) qb.chipSelectedInk else qb.muted,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "navTint",
    )
    val scale by animateFloatAsState(
        targetValue = if (selected && !reduced) 1.04f else 1f,
        animationSpec = if (reduced) snap() else QBMotion.springSnappy(),
        label = "navScale",
    )
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .scale(scale),
    ) {
        Box {
            QBIcon(id = iconRes, tint = tint, size = 17.dp)
            if (hasAlert) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-2).dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(qb.err),
                )
            }
        }
        Spacer(Modifier.width(7.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun EmptyServerCard(onAdd: () -> Unit) {
    val qb = LocalQBColors.current
    QBSectionCard {
        Text("暂无服务器或云账户", color = qb.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            "添加阿里云 / AWS 云账户查看赠金到期与实例状态，或部署极轻量纯 Python 探针实时监控内存、CPU 与磁盘。",
            color = qb.muted,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        Spacer(Modifier.height(QB.Space.s4))
        QBPrimaryButton(text = "+ 添加服务器 / 云账户", onClick = onAdd)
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

// ── 顶栏 ────────────────────────────────────────────────────────────────────

@Composable
private fun HomeHeader(
    total: Int,
    attention: Int,
    running: Boolean,
    fails: Int,
    refreshing: Boolean,
    reduced: Boolean,
    onAdd: () -> Unit,
    onRefresh: () -> Unit,
    onSettings: () -> Unit,
) {
    val qb = LocalQBColors.current
    val dateText = remember {
        SimpleDateFormat("M月d日 · EEE", Locale.CHINESE).format(Date())
    }
    val dotColor by animateColorAsState(
        targetValue = when {
            running -> qb.brand
            fails > 0 -> qb.err
            attention > 0 -> qb.warn
            else -> qb.success
        },
        animationSpec = if (reduced) snap() else tween(QBMotion.FAST),
        label = "syncDot",
    )
    val syncLabel = when {
        running -> stringResource(R.string.home_sync_running)
        fails > 0 -> stringResource(R.string.home_sync_fail, fails)
        else -> stringResource(R.string.home_sync_ok)
    }

    // 刷新图标：刷新中柔和连续旋转，结束时顺滑转完当前圈停稳，不闪回 0°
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

    Column(modifier = Modifier.fillMaxWidth()) {
        // 第一行：品牌大标题 + 右侧 3 枚图标按钮（干净水平居中，绝不挤压文案）
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.app_name),
                color = qb.ink,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBIconButton(
                    icon = R.drawable.ic_qb_add,
                    onClick = onAdd,
                    tint = qb.chipSelectedInk,
                    containerColor = qb.chipSelectedBg,
                    borderColor = qb.chipSelectedBorder,
                    contentDescription = stringResource(R.string.action_add_monitor),
                )
                QBIconButton(
                    icon = R.drawable.ic_qb_refresh,
                    onClick = onRefresh,
                    enabled = !refreshing,
                    modifier = Modifier.rotate(spin.value % 360f),
                    contentDescription = stringResource(R.string.action_refresh),
                )
                QBIconButton(
                    icon = R.drawable.ic_qb_settings,
                    onClick = onSettings,
                    contentDescription = stringResource(R.string.action_settings),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // 第二行（全宽）：左日期与数量 + 紧凑留意微胶囊 | 右同步状态胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (total > 0) "$dateText · $total 个监控" else dateText,
                color = qb.muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (attention > 0) {
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(qb.warnSoft)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        "$attention 项需留意",
                        color = qb.warn,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(qb.tile)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                Spacer(Modifier.width(5.dp))
                Text(
                    syncLabel,
                    color = qb.secondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

// ── 空态引导卡 ──────────────────────────────────────────────────────────────

@Composable
private fun EmptyHomeCard(onAdd: () -> Unit) {
    val qb = LocalQBColors.current
    QBElevatedCard(glowColor = qb.brand) {
        Text(
            "开始追踪你的 AI 平台余量",
            color = qb.ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(QB.Space.s2))
        Text(
            stringResource(R.string.home_empty),
            color = qb.muted,
            fontSize = QB.Type.body,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(QB.Space.s4))
        QBPrimaryButton(stringResource(R.string.action_add_monitor), onClick = onAdd)
    }
}

// ── 横向可滚动实例切换胶囊 ──────────────────────────────────────────────────

@Composable
private fun SwitchChips(
    rows: List<MonitorRepository.HomeRow>,
    selectedId: String,
    listState: LazyListState,
    onPick: (String) -> Unit,
) {
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = QB.Space.s5),
        horizontalArrangement = Arrangement.spacedBy(QB.Space.s2),
    ) {
        itemsIndexed(rows, key = { _, it -> it.instance.id }) { _, row ->
            val selected = row.instance.id == selectedId
            val shape = RoundedCornerShape(50)
            val bgColor by animateColorAsState(
                targetValue = if (selected) qb.chipSelectedBg else qb.surface,
                animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                label = "chipBg",
            )
            val borderColor by animateColorAsState(
                targetValue = if (selected) qb.chipSelectedBorder else qb.stroke,
                animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                label = "chipBorder",
            )
            val textColor by animateColorAsState(
                targetValue = if (selected) qb.chipSelectedInk else qb.secondary,
                animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                label = "chipText",
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(shape)
                    .background(bgColor)
                    .border(width = if (selected) 1.2.dp else 1.dp, color = borderColor, shape = shape)
                    .qbPressable(haptic = true) { onPick(row.instance.id) }
                    .padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            ) {
                QBBrandBadge(row.instance.sourceId, size = 20.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    row.instance.name,
                    color = textColor,
                    fontSize = QB.Type.caption,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, count: Int) {
    val qb = LocalQBColors.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text,
            color = qb.ink,
            fontSize = QB.Type.section,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp,
        )
        Spacer(Modifier.width(QB.Space.s2))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(qb.tile)
                .padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            Text(
                "$count",
                style = QB.Type.numeric(11.sp),
                color = qb.muted,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.weight(1f))
        Text("点击查看详情", color = qb.caption, fontSize = 11.sp)
    }
}

// ── Hero：剩余额度（窗口型） ────────────────────────────────────────────────

@Composable
private fun HeroQuotaCard(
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
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    m.label.ifBlank { m.id.removeSuffix("_main") },
                                    color = qb.ink,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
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
                                        color = qb.caption,
                                        fontSize = 10.sp,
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
internal fun serverTileValue(m: MonitorMetric?): String = when {
    m == null -> "—"
    m.id == ServerAgentAdapter.METRIC_LOAD -> String.format(Locale.US, "%,.2f", m.currentValue)
    m.id == ServerAgentAdapter.METRIC_RTT -> "${m.currentValue.roundToInt()} ms"
    m.id == ServerAgentAdapter.METRIC_UPTIME -> QuotaFormat.durationText(m.currentValue)
    m.id == ServerAgentAdapter.METRIC_NET ->
        String.format(Locale.US, "↓%,.1f · ↑%,.1f KB/s", m.currentValue, m.totalValue)
    m.remainingPercent != null -> "${m.remainingPercent.roundToInt()}%"
    else -> "—"
}

@Composable
private fun HeroServerCard(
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

            // 三条负载条：内存 / CPU / 磁盘根分区（占用越高越危险，反向液位语义）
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

/** 格式化服务器指标总量（GiB 保留 1 位小数，MiB 取整）。 */
internal fun formatServerQuantity(current: Double, total: Double, unit: String): String =
    if (unit.equals("GiB", ignoreCase = true) || unit.equals("GB", ignoreCase = true)) {
        String.format(Locale.US, "%.1f/%.1f %s", current, total, unit)
    } else {
        "${QuotaFormat.number(current.toLong())}/${QuotaFormat.number(total.toLong())} $unit"
    }

/** 服务器 Hero 的单条负载条（占用越高越危险）。 */
@Composable
internal fun ServerLoadBar(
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

// ── Hero：云账户（CLOUD_ACCOUNT · 到期防反薅） ──────────────────────────────

@Composable
private fun CloudHeroCard(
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

            // 大字：剩余天数（优先到期日，无到期日时回退日均估算天数或赠金余额）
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
                    monthSpend?.let { ms ->
                        QBStatTile(
                            label = ms.label.ifBlank { "本月累计" },
                            value = QuotaFormat.moneyUnit(ms.unit, ms.currentValue),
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
private fun HeroBalanceCard(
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

            // 余额型唯一可视化表达：液面高度 + 波纹 + 预警水位虚线（无 % / 圆环 / 进度条 / 倒计时）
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

            // 3 格对称燃尽指标砖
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

// ── 全部监控一览分组卡片 ────────────────────────────────────────────────────

@Composable
private fun InstanceGroupCard(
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
    // 云账户：主指标剩天数（DURATION · 天）；未设到期日时回退日均估算天数或赠金余额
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
            listOfNotNull(
                daysPart,
                money,
                clk.takeIf { it.isNotEmpty() },
            ).joinToString(" · ").ifEmpty { stringResource(R.string.home_note_wait) }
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
        // 右侧核心实时数据（一屏扫完所有平台余量）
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

private fun needsAttention(row: MonitorRepository.HomeRow): Boolean {
    if (!row.instance.enabled) return false
    val phase = row.status?.phase ?: MonitorStatusEntity.PHASE_IDLE
    if (phase == MonitorStatusEntity.PHASE_FAIL) return true
    val primary = row.snapshot?.primary() ?: return false
    return when {
        primary.type == MetricType.AMOUNT -> primary.currentValue < row.instance.lowThreshold
        // 服务器节点：负载反向语义 —— 内存或磁盘占用达到阈值即预警
        isServerRow(row) -> {
            val ms = row.snapshot.metrics()
            val worst = ms.filter {
                it.type == MetricType.USAGE_PERCENT &&
                    (it.id == ServerAgentAdapter.METRIC_MEM || it.id.startsWith(ServerAgentAdapter.METRIC_DISK_PREFIX))
            }.mapNotNull { it.remainingPercent }.maxOrNull() ?: primary.remainingPercent
            worst != null && worst >= row.instance.lowThreshold
        }
        // 云账户（Phase 2）：赠金剩 ≤ 7 天即预警
        isCloudRow(row) -> {
            val p = primary
            p.type == MetricType.DURATION && p.unit == "天" && p.currentValue <= QBFluid.EXPIRY_ALERT_AT
        }
        else -> primary.remainingPercent != null && primary.remainingPercent < row.instance.lowThreshold
    }
}

// ── 消耗洞察榜（置于全部监控列表下方） ──────────────────────────────────────

private data class BurnRank(
    val id: String,
    val sourceId: String,
    val name: String,
    val amount: Double,
    val unit: String? = null,
    val percent: Boolean = false,
)

@Composable
private fun BurnRankCard(items: List<BurnRank>, onOpen: (String) -> Unit) {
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

// ── Hero 页码胶囊指示点 ─────────────────────────────────────────────────────

@Composable
private fun PagerDots(count: Int, current: Int, reduced: Boolean) {
    val qb = LocalQBColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val active = i == current
            val w by animateDpAsState(
                targetValue = if (active) 16.dp else 5.dp,
                animationSpec = if (reduced) snap() else QBMotion.springSnappy(),
                label = "pagerDotW",
            )
            val color by animateColorAsState(
                targetValue = if (active) qb.btn else qb.caption.copy(alpha = 0.45f),
                animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                label = "pagerDotC",
            )
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .width(w)
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color),
            )
        }
    }
}

// ── 多平台总消耗账单汇总（v1.38） ───────────────────────────────────────────

private data class AccountSpendSlice(
    val id: String,
    val sourceId: String,
    val name: String,
    val spend30: Double,
)

private data class CurrencySpendSummary(
    val unit: String,
    val today: Double,
    val week: Double,
    val month: Double,
    val slices: List<AccountSpendSlice>,
)

@Composable
private fun SpendSummaryCard(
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
                // 30 日各账号占比彩条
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

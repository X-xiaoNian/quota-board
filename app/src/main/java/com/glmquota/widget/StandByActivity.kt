package com.glmquota.widget

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.glmquota.widget.adapter.ServerAgentAdapter
import com.glmquota.widget.adapter.SourceCategory
import com.glmquota.widget.adapter.SourceRegistry
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.collectAsState
import com.glmquota.widget.data.AmbientSoundEngine
import com.glmquota.widget.data.FocusMath
import com.glmquota.widget.data.FocusPhase
import com.glmquota.widget.data.FocusState
import com.glmquota.widget.data.FocusStore
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.RefreshEngine
import com.glmquota.widget.data.QuotaWasteAdvisor
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBTheme
import com.glmquota.widget.ui.components.MascotMood
import com.glmquota.widget.ui.components.QBBrandBadge
import com.glmquota.widget.ui.components.QBFluidBar
import com.glmquota.widget.ui.components.QBFluidRing
import com.glmquota.widget.ui.components.QBMascotAvatar
import com.glmquota.widget.ui.components.isLateNightHour
import com.glmquota.widget.ui.components.mascotAccentFor
import com.glmquota.widget.ui.components.qbPressable
import com.glmquota.widget.ui.rememberFluidSensorState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 横屏桌面「StandBy 赛博副屏」模式：
 *  - 纯黑 OLED 底 + 极克制极光微呼吸 + 防烧屏微位移 + 屏幕常亮；
 *  - 左侧：大号流光时钟、日期与算力小精灵状态；
 *  - 右侧：自动轮播全部启用监控的核心遥测（AI 余量/余额、服务器资源、云赠金到期）；
 *  - 点击屏幕唤醒控制栏（夜间护眼降亮 / 立即刷新 / 退出副屏）。
 */
class StandByActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        val startInFocus = intent?.getBooleanExtra(EXTRA_START_IN_FOCUS, false) == true
        setContent {
            QBTheme(forceDark = true) {
                StandByScreen(
                    startInFocus = startInFocus,
                    onExit = { finish() },
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    companion object {
        const val EXTRA_START_IN_FOCUS = "extra_start_in_focus"
    }
}

@Composable
private fun StandByScreen(
    startInFocus: Boolean,
    onExit: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val focusState by FocusStore.state.collectAsState()
    LaunchedEffect(Unit) { FocusStore.ensureLoaded(ctx) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var rows by remember { mutableStateOf<List<MonitorRepository.HomeRow>>(emptyList()) }
    var pageIdx by remember { mutableIntStateOf(0) }
    var focusPaneMode by remember {
        mutableStateOf(startInFocus || FocusStore.ensureLoaded(ctx).phase != FocusPhase.IDLE)
    }
    var dimMode by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var driftStep by remember { mutableIntStateOf(0) }

    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
    }

    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> isResumed = true
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    suspend fun reloadLocal() {
        val loaded = withContext(Dispatchers.IO) {
            MonitorRepository.homeRows(ctx).filter { it.instance.enabled }
        }
        rows = loaded
        if (loaded.isNotEmpty() && pageIdx >= loaded.size) pageIdx = 0
    }

    // 1 秒时钟滴答 + 专注倒计时结算（仅前台运行）
    LaunchedEffect(isResumed) {
        if (!isResumed) return@LaunchedEffect
        nowMs = System.currentTimeMillis()
        reloadLocal()
        while (true) {
            delay(1000L)
            val t = System.currentTimeMillis()
            nowMs = t
            if (FocusStore.syncTick(ctx, t)) {
                AmbientSoundEngine.playDoneChime()
            }
        }
    }

    // 副屏白噪音生命周期同步（退后台或退出副屏立即静音）
    LaunchedEffect(isResumed, focusState.running, focusState.phase, focusState.sound) {
        val shouldPlay = isResumed && focusState.running && focusState.phase == FocusPhase.FOCUS
        AmbientSoundEngine.setPlaying(focusState.sound, active = shouldPlay)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { AmbientSoundEngine.stop() }
    }

    // 每 8 秒自动切换展示的监控卡片（仅前台运行）
    LaunchedEffect(rows.size, isResumed) {
        if (!isResumed || rows.size <= 1) return@LaunchedEffect
        while (true) {
            delay(8000L)
            pageIdx = (pageIdx + 1) % rows.size
        }
    }

    // 每 60 秒做一次 ±5dp OLED 防烧屏微位移（仅前台运行）
    LaunchedEffect(isResumed) {
        if (!isResumed) return@LaunchedEffect
        while (true) {
            delay(60_000L)
            driftStep = (driftStep + 1) % 4
        }
    }

    // 副屏期间每 3 分钟自动静默刷新一次（切后台自动停止）
    LaunchedEffect(isResumed) {
        if (!isResumed) return@LaunchedEffect
        while (true) {
            delay(180_000L)
            withContext(Dispatchers.IO) {
                RefreshEngine.refreshAllBlocking(ctx, "副屏", respectMinInterval = true)
            }
            reloadLocal()
        }
    }

    // 控制栏 4 秒自动隐藏
    LaunchedEffect(showControls) {
        if (showControls) {
            delay(4000L)
            showControls = false
        }
    }

    val driftX = when (driftStep) {
        1 -> 5.dp
        2 -> 0.dp
        3 -> (-5).dp
        else -> 0.dp
    }
    val driftY = when (driftStep) {
        1 -> 3.dp
        2 -> (-4).dp
        3 -> 2.dp
        else -> 0.dp
    }

    val inf = rememberInfiniteTransition(label = "standbyGlow")
    val pulse by inf.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "colonPulse",
    )

    val expiringTop = remember(rows, nowMs / 60_000L) {
        QuotaWasteAdvisor.evaluateRows(rows, nowMs).firstOrNull()
    }
    val mood = remember(rows, refreshing, expiringTop, focusState.phase, focusState.running, nowMs / 60_000L) {
        when {
            focusState.phase == FocusPhase.FOCUS && focusState.running -> MascotMood.FOCUS
            focusState.phase == FocusPhase.BREAK -> MascotMood.BREAK
            refreshing -> MascotMood.SYNCING
            rows.any { it.status?.phase == MonitorStatusEntity.PHASE_FAIL } -> MascotMood.OFFLINE
            rows.any { r ->
                val p = r.snapshot?.primary() ?: return@any false
                when (p.type) {
                    MetricType.USAGE_PERCENT -> (p.remainingPercent ?: p.currentValue) >= r.instance.lowThreshold
                    MetricType.AMOUNT -> p.currentValue < r.instance.lowThreshold
                    MetricType.DURATION -> p.unit == "天" && p.currentValue <= 7.0
                    else -> (p.remainingPercent ?: 100.0) <= r.instance.lowThreshold
                }
            } -> MascotMood.ALERT
            expiringTop != null -> MascotMood.NUDGE
            isLateNightHour() -> MascotMood.SLEEPY
            else -> MascotMood.CHILL
        }
    }
    val accent = mascotAccentFor(mood)

    val contentAlpha = if (dimMode) 0.42f else 1f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { showControls = !showControls },
    ) {
        // 极克制的极光呼吸氛围背景
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (dimMode) 0.05f else 0.14f)
                .background(
                    Brush.radialGradient(
                        colors = listOf(accent, Color.Transparent),
                        radius = 900f,
                    ),
                ),
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .offset(x = driftX, y = driftY)
                .alpha(contentAlpha)
                .padding(horizontal = 32.dp, vertical = 22.dp),
        ) {
            val isLandscape = maxWidth > maxHeight
            val clockSubline = when {
                focusState.phase == FocusPhase.FOCUS && focusState.running ->
                    "陪你专注中 · ${focusState.taskTag}"
                focusState.phase == FocusPhase.BREAK ->
                    "短休充能中 · 起来喝口水"
                else -> "正在守护 ${rows.size} 个监控实例"
            }

            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    StandByClockPane(
                        nowMs = nowMs,
                        pulse = pulse,
                        mood = mood,
                        accent = accent,
                        subtitle = clockSubline,
                        modifier = Modifier.weight(1f),
                    )
                    if (focusPaneMode) {
                        StandByFocusPane(
                            focus = focusState,
                            nowMs = nowMs,
                            onToggle = { FocusStore.toggleStartPause(ctx) },
                            onExtend = { FocusStore.extendMinutes(ctx, 5) },
                            onSkip = { FocusStore.skipPhase(ctx) },
                            modifier = Modifier.weight(1.15f).fillMaxHeight(),
                        )
                    } else {
                        StandByTelemetryPane(
                            rows = rows,
                            pageIdx = pageIdx,
                            onNext = {
                                if (rows.size > 1) pageIdx = (pageIdx + 1) % rows.size
                            },
                            modifier = Modifier.weight(1.15f).fillMaxHeight(),
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    StandByClockPane(
                        nowMs = nowMs,
                        pulse = pulse,
                        mood = mood,
                        accent = accent,
                        subtitle = clockSubline,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (focusPaneMode) {
                        StandByFocusPane(
                            focus = focusState,
                            nowMs = nowMs,
                            onToggle = { FocusStore.toggleStartPause(ctx) },
                            onExtend = { FocusStore.extendMinutes(ctx, 5) },
                            onSkip = { FocusStore.skipPhase(ctx) },
                            modifier = Modifier.fillMaxWidth().height(270.dp),
                        )
                    } else {
                        StandByTelemetryPane(
                            rows = rows,
                            pageIdx = pageIdx,
                            onNext = {
                                if (rows.size > 1) pageIdx = (pageIdx + 1) % rows.size
                            },
                            modifier = Modifier.fillMaxWidth().height(260.dp),
                        )
                    }
                }
            }
        }

        // 顶部浮层控制条（点按呼出，4 秒自动淡出）
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(240)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 18.dp, end = 24.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StandByPillButton(
                    text = if (focusPaneMode) "切监控" else "切专注",
                    active = focusPaneMode,
                ) { focusPaneMode = !focusPaneMode }
                StandByPillButton(
                    text = if (dimMode) "恢复亮度" else "夜间护眼",
                    active = dimMode,
                ) { dimMode = !dimMode }
                StandByPillButton(
                    text = if (refreshing) "刷新中…" else "立即刷新",
                    active = refreshing,
                ) {
                    if (!refreshing) {
                        refreshing = true
                        scope.launch {
                            withContext(Dispatchers.IO) { RefreshEngine.manualRefreshAll(ctx) }
                            reloadLocal()
                            refreshing = false
                        }
                    }
                }
                StandByPillButton(text = "退出副屏", active = false, onClick = onExit)
            }
        }
    }
}

@Composable
private fun StandByClockPane(
    nowMs: Long,
    pulse: Float,
    mood: MascotMood,
    accent: Color,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val date = remember(nowMs / 1000L) { Date(nowMs) }
    val hh = remember(date) { SimpleDateFormat("HH", Locale.US).format(date) }
    val mm = remember(date) { SimpleDateFormat("mm", Locale.US).format(date) }
    val ss = remember(date) { SimpleDateFormat("ss", Locale.US).format(date) }
    val dayText = remember(nowMs / 60_000L) {
        SimpleDateFormat("M月d日 · EEEE", Locale.CHINA).format(Date(nowMs))
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = hh,
                style = QB.Type.numeric(78.sp),
                color = Color(0xFFF8FAFC),
                fontWeight = FontWeight.Bold,
                letterSpacing = (-2).sp,
            )
            Text(
                text = ":",
                style = QB.Type.numeric(72.sp),
                color = accent.copy(alpha = pulse),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
            )
            Text(
                text = mm,
                style = QB.Type.numeric(78.sp),
                color = Color(0xFFF8FAFC),
                fontWeight = FontWeight.Bold,
                letterSpacing = (-2).sp,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = ss,
                style = QB.Type.numeric(22.sp),
                color = Color(0xFF94A3B8),
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 14.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = dayText,
            color = Color(0xFF94A3B8),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(18.dp))
        val sensor = rememberFluidSensorState(enabled = true)
        val scope = rememberCoroutineScope()
        val bounce = remember { androidx.compose.animation.core.Animatable(0f) }
        var petHappy by remember { mutableStateOf(false) }
        val shownMood = if (petHappy) MascotMood.HAPPY else mood
        val shownAccent = mascotAccentFor(shownMood)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                petHappy = true
                scope.launch {
                    bounce.snapTo(1.2f)
                    bounce.animateTo(
                        0f,
                        androidx.compose.animation.core.spring(
                            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
                            stiffness = androidx.compose.animation.core.Spring.StiffnessMedium,
                        ),
                    )
                }
                scope.launch {
                    delay(2600L)
                    petHappy = false
                }
            },
        ) {
            QBMascotAvatar(
                mood = shownMood,
                accent = shownAccent,
                bounce = bounce.value,
                size = 38.dp,
                sensor = sensor,
            )
            Column {
                Text(
                    text = "算力小 Q · ${shownMood.badge}",
                    color = shownAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (petHappy) "嘿嘿，继续为你值守 ✨" else subtitle,
                    color = Color(0xFF64748B),
                    fontSize = 11.5.sp,
                )
            }
        }
    }
}

@Composable
private fun StandByFocusPane(
    focus: FocusState,
    nowMs: Long,
    onToggle: () -> Unit,
    onExtend: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(26.dp)
    val remainMs = FocusMath.remainingMs(focus, nowMs)
    val level = FocusMath.liquidLevel(focus, nowMs)
    val isBreak = focus.phase == FocusPhase.BREAK
    val accent = if (isBreak) Color(0xFF34D399) else Color(0xFF22D3EE)
    val tone = if (isBreak) QBFluid.healthy else QBFluid.Tone(
        start = Color(0xFF06B6D4),
        end = Color(0xFF38BDF8),
        glow = Color(0xFF06B6D4).copy(alpha = 0.28f),
    )
    val phaseBadge = when {
        focus.phase == FocusPhase.FOCUS && focus.running -> "专注陪跑中"
        focus.phase == FocusPhase.FOCUS -> "专注已暂停"
        focus.phase == FocusPhase.BREAK && focus.running -> "短休充能中"
        focus.phase == FocusPhase.BREAK -> "休息待开始"
        else -> "待机 · ${focus.focusMinutes} 分钟"
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF081018))
            .border(1.dp, accent.copy(alpha = 0.34f), shape)
            .padding(22.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = phaseBadge,
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = focus.taskTag,
                    color = Color(0xFFE2E8F0),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "今日 ${focus.todaySessions} 轮",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = FocusMath.formatClock(remainMs),
                    style = QB.Type.numeric(56.sp),
                    color = Color(0xFFF8FAFC),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.5).sp,
                )
                Spacer(Modifier.height(10.dp))
                QBFluidBar(
                    fraction = level,
                    tone = tone,
                    height = 9.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                StandByPillButton(
                    text = when {
                        focus.phase == FocusPhase.IDLE -> "开始专注"
                        focus.running -> "暂停"
                        else -> "继续"
                    },
                    active = focus.running,
                    onClick = onToggle,
                )
                if (focus.phase != FocusPhase.IDLE) {
                    StandByPillButton(
                        text = "+5 分钟",
                        active = false,
                        onClick = onExtend,
                    )
                    StandByPillButton(
                        text = if (isBreak) "结束休息" else "进入休息",
                        active = false,
                        onClick = onSkip,
                    )
                }
            }
        }
    }
}

@Composable
private fun StandByTelemetryPane(
    rows: List<MonitorRepository.HomeRow>,
    pageIdx: Int,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF0B1018))
            .border(1.dp, Color(0xFF1E293B), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onNext,
            )
            .padding(22.dp),
    ) {
        if (rows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无启用的监控实例", color = Color(0xFF64748B), fontSize = 14.sp)
            }
            return@Box
        }
        val row = rows[pageIdx.coerceIn(0, rows.lastIndex)]
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            AnimatedContent(
                targetState = row,
                transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) },
                label = "standbyCard",
                modifier = Modifier.weight(1f),
            ) { current ->
                StandByMonitorBody(current)
            }

            // 底部页码点
            if (rows.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    rows.forEachIndexed { idx, _ ->
                        val active = idx == pageIdx
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 3.dp)
                                .height(5.dp)
                                .width(if (active) 18.dp else 5.dp)
                                .clip(CircleShape)
                                .background(if (active) Color(0xFF38BDF8) else Color(0xFF334155)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StandByMonitorBody(row: MonitorRepository.HomeRow) {
    val inst = row.instance
    val snap = row.snapshot
    val metrics = snap?.metrics().orEmpty()
    val primary = snap?.primary()
    val spec = SourceRegistry.byId(inst.sourceId)
    val isServer = spec?.category == SourceCategory.SERVER_NODE
    val isCloud = spec?.category == SourceCategory.CLOUD_ACCOUNT

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QBBrandBadge(sourceId = inst.sourceId, size = 34.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = inst.name,
                    color = Color(0xFFF8FAFC),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = spec?.displayName ?: inst.sourceId,
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
            val updated = snap?.fetchedAt?.takeIf { it > 0L }?.let { QuotaFormat.clock(it) } ?: "—"
            Text(
                text = updated,
                style = QB.Type.numeric(12.sp),
                color = Color(0xFF64748B),
            )
        }

        when {
            primary == null -> {
                Text("等待首次同步数据…", color = Color(0xFF64748B), fontSize = 14.sp)
            }
            isServer -> {
                val mem = metrics.firstOrNull { it.id == ServerAgentAdapter.METRIC_MEM } ?: primary
                val cpu = metrics.firstOrNull { it.id == ServerAgentAdapter.METRIC_CPU }
                val disk = metrics.firstOrNull { it.id.startsWith(ServerAgentAdapter.METRIC_DISK_PREFIX) }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StandByLoadRow("内存", (mem.remainingPercent ?: mem.currentValue).toFloat(), inst.lowThreshold)
                    cpu?.let {
                        StandByLoadRow("CPU", (it.remainingPercent ?: it.currentValue).toFloat(), inst.lowThreshold)
                    }
                    disk?.let {
                        StandByLoadRow(it.label, (it.remainingPercent ?: it.currentValue).toFloat(), inst.lowThreshold)
                    }
                }
            }
            isCloud -> {
                val grant = metrics.firstOrNull { it.id == "grant_second" }
                val running = metrics.firstOrNull { it.id == "instances_second" }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val isDays = primary.type == MetricType.DURATION && primary.unit == "天"
                    val mainText = if (isDays) {
                        if (primary.currentValue <= 0.0) "已到期" else "剩 ${primary.currentValue.roundToInt()} 天"
                    } else {
                        QuotaFormat.moneyUnit(primary.unit, primary.currentValue)
                    }
                    val isUrgent = if (isDays) {
                        primary.currentValue <= 7.0
                    } else {
                        primary.currentValue < inst.lowThreshold
                    }
                    Text(
                        text = mainText,
                        style = QB.Type.numeric(42.sp),
                        color = if (isUrgent) Color(0xFFFB923C) else Color(0xFF34D399),
                        fontWeight = FontWeight.Bold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        grant?.let {
                            Text(
                                "赠金 ${QuotaFormat.moneyUnit(it.unit, it.currentValue)}",
                                color = Color(0xFFCBD5E1),
                                fontSize = 13.sp,
                            )
                        }
                        running?.let {
                            Text(
                                "运行 ${it.currentValue.roundToInt()} 台",
                                color = Color(0xFF94A3B8),
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
            primary.type == MetricType.AMOUNT -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = QuotaFormat.moneyUnit(primary.unit, primary.currentValue),
                        style = QB.Type.numeric(44.sp),
                        color = if (primary.currentValue < inst.lowThreshold) Color(0xFFFB7185) else Color(0xFF34D399),
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "预警线 ${QuotaFormat.moneyUnit(primary.unit, inst.lowThreshold.toDouble())}",
                        color = Color(0xFF94A3B8),
                        fontSize = 13.sp,
                    )
                }
            }
            else -> {
                val pct = (primary.remainingPercent ?: 0.0).toFloat()
                val ringTone = when {
                    pct <= inst.lowThreshold -> QBFluid.alert
                    pct <= 40f -> QBFluid.caution
                    else -> QBFluid.healthy
                }
                val weekly = MonitorMetric.weeklyOf(metrics)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    QBFluidRing(
                        percent = pct,
                        label = "剩余",
                        tone = ringTone,
                        size = 96.dp,
                        stroke = 9.dp,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(primary.label.ifBlank { "当前窗口" }, color = Color(0xFFCBD5E1), fontSize = 13.sp)
                        if (primary.resetAt > 0L) {
                            Text(
                                QuotaFormat.resetText(primary.resetAt),
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp,
                            )
                        }
                        weekly?.remainingPercent?.let { wp ->
                            Text(
                                "周额度剩余 ${wp.roundToInt()}%",
                                color = Color(0xFF38BDF8),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StandByLoadRow(label: String, pct: Float, threshold: Int) {
    val clamped = pct.coerceIn(0f, 100f)
    val tone = when {
        clamped >= threshold -> QBFluid.alert
        clamped >= 60f -> QBFluid.caution
        else -> QBFluid.healthy
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color(0xFFCBD5E1), fontSize = 12.5.sp)
            Text(
                "${clamped.roundToInt()}%",
                style = QB.Type.numeric(12.5.sp),
                color = tone.start,
                fontWeight = FontWeight.SemiBold,
            )
        }
        QBFluidBar(fraction = clamped / 100f, tone = tone, height = 7.dp)
    }
}

@Composable
private fun StandByPillButton(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(if (active) Color(0xFF0EA5E9).copy(alpha = 0.25f) else Color(0xFF1E293B).copy(alpha = 0.85f))
            .border(1.dp, if (active) Color(0xFF38BDF8) else Color(0xFF334155), shape)
            .qbPressable(haptic = true, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            color = if (active) Color(0xFF38BDF8) else Color(0xFFE2E8F0),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

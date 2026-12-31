package com.glmquota.widget.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.ui.FluidSensorState
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.rememberFluidSensorState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 算力小精灵的情绪态（由全站状态、时段、传感器与摸头互动共同派生）。 */
enum class MascotMood(
    val badge: String,
    val quips: List<String>,
) {
    CHILL(
        badge = "惬意",
        quips = listOf(
            "算力满格，随时待命 ✨",
            "余量充沛，放心写代码",
            "节点稳如泰山，岁月静好",
            "连戳我三下或长按有惊喜哦",
        ),
    ),
    TURBO(
        badge = "超频",
        quips = listOf(
            "火力全开，正在高频输出 🔥",
            "负载微热，注意散热与节奏",
            "算力拉满中，稳住别飘",
        ),
    ),
    NUDGE(
        badge = "别浪费",
        quips = listOf(
            "有窗口快重置还剩好多，赶紧刷 ⚡",
            "额度不用就要清零啦，先用这家",
        ),
    ),
    ALERT(
        badge = "留意",
        quips = listOf(
            "有账号快见底啦，瞅一眼 👀",
            "余量/赠金偏低，记得提前续杯",
            "预警线亮灯，建议检查主力账号",
        ),
    ),
    OFFLINE(
        badge = "失联",
        quips = listOf(
            "有节点或接口没回话 📡",
            "信号微弱，点我或摇一摇重试",
            "检测到连接异常，等待排查",
        ),
    ),
    SYNCING(
        badge = "同步",
        quips = listOf(
            "正在全速拉取最新状态…",
        ),
    ),
    SLEEPY(
        badge = "困困",
        quips = listOf(
            "夜深啦，写完这行早点睡 🌙",
            "呼呼…全站平安，我先眯一会 Zzz",
            "凌晨还在肝代码？记得喝口水 ☕",
        ),
    ),
    DIZZY(
        badge = "晃晕了",
        quips = listOf(
            "哎哟晃晕啦 😵‍💫 天旋地转中…",
            "轻点摇轻点摇，星星都在转圈圈 ✨",
        ),
    ),
    HAPPY(
        badge = "开心",
        quips = listOf(
            "嘿嘿，被摸头能量 +10% 💛",
            "好痒好痒，算力 buff 给你叠满 ✨",
            "收到投喂！今天代码零 Bug 🎯",
        ),
    ),
    FOCUS(
        badge = "专注",
        quips = listOf(
            "耳机已戴好，陪你进入心流 🎧",
            "嘘…正在全速陪跑，别分心",
            "稳住节奏，这一轮很快搞定 ✨",
        ),
    ),
    BREAK(
        badge = "歇一会",
        quips = listOf(
            "辛苦啦！起来喝口水、远眺一下 🍵",
            "这一轮干得漂亮，伸个懒腰充充能 ✨",
            "大脑降温中，休息完继续冲",
        ),
    ),
}

/** 根据情绪态映射小 Q 主色。 */
fun mascotAccentFor(mood: MascotMood): Color = when (mood) {
    MascotMood.CHILL -> Color(0xFF10B981)
    MascotMood.TURBO -> Color(0xFFF59E0B)
    MascotMood.NUDGE -> Color(0xFF8B5CF6)
    MascotMood.ALERT -> Color(0xFFFB923C)
    MascotMood.OFFLINE -> Color(0xFFEF4444)
    MascotMood.SYNCING -> Color(0xFF0EA5E9)
    MascotMood.SLEEPY -> Color(0xFF6366F1)
    MascotMood.DIZZY -> Color(0xFFEC4899)
    MascotMood.HAPPY -> Color(0xFF14B8A6)
    MascotMood.FOCUS -> Color(0xFF06B6D4)
    MascotMood.BREAK -> Color(0xFF34D399)
}

/** 判断当前本地时间是否处于深夜（00:00–05:59）。 */
fun isLateNightHour(): Boolean {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return h in 0..5
}

/**
 * 首页「算力小精灵」活物动态交互条：
 *  - 眼神随手机倾斜自然追踪，Q 形小尾巴会摇摆；
 *  - 单击弹跳换台词，连戳 3 下或长按触发「摸头开心暴击」（弯弯笑眼 + 腮红 + 飞星）；
 *  - 手机摇晃过猛触发短暂「晃晕」彩蛋（螺旋眼 + 绕头金星），倒扣或深夜平稳时进入「困困」态；
 *  - 命中「别浪费」防过期额度时主动弹出提醒语；服务器长期稳跑时解锁迷你小皇冠彩蛋。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QBMascotBanner(
    mood: MascotMood,
    reduced: Boolean,
    onOpenStandBy: () -> Unit,
    modifier: Modifier = Modifier,
    nudgeQuip: String? = null,
    focusQuip: String? = null,
    crowned: Boolean = false,
    shakeTick: Int = 0,
) {
    val qb = LocalQBColors.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val sensor = rememberFluidSensorState(enabled = !reduced)

    var quipIndex by remember(mood, nudgeQuip, focusQuip) { mutableIntStateOf(0) }
    var tapStreak by remember { mutableIntStateOf(0) }
    var lastTapMs by remember { mutableLongStateOf(0L) }
    var happyUntilMs by remember { mutableLongStateOf(0L) }
    var dizzyUntilMs by remember { mutableLongStateOf(0L) }
    var clockTick by remember { mutableIntStateOf(0) }
    val bounce = remember { Animatable(0f) }

    // 摇一摇刷新或传感器检测到剧烈晃动 → 短暂眩晕彩蛋（3.2 秒）
    LaunchedEffect(shakeTick) {
        if (shakeTick > 0 && !reduced) {
            dizzyUntilMs = System.currentTimeMillis() + 3200L
            clockTick++
            delay(3300L)
            clockTick++
        }
    }
    LaunchedEffect(sensor.shakenEnergy > 0.72f) {
        if (sensor.shakenEnergy > 0.72f && !reduced) {
            dizzyUntilMs = System.currentTimeMillis() + 2800L
            clockTick++
            delay(2900L)
            clockTick++
        }
    }

    val nowMs = remember(clockTick, happyUntilMs, dizzyUntilMs, sensor.faceDown) { System.currentTimeMillis() }
    val effectiveMood = when {
        mood == MascotMood.SYNCING -> MascotMood.SYNCING
        nowMs < dizzyUntilMs -> MascotMood.DIZZY
        nowMs < happyUntilMs -> MascotMood.HAPPY
        mood == MascotMood.FOCUS -> MascotMood.FOCUS
        mood == MascotMood.BREAK -> MascotMood.BREAK
        sensor.faceDown && mood != MascotMood.OFFLINE -> MascotMood.SLEEPY
        mood == MascotMood.CHILL && isLateNightHour() -> MascotMood.SLEEPY
        else -> mood
    }

    val accentColor by animateColorAsState(
        targetValue = mascotAccentFor(effectiveMood),
        animationSpec = tween(360),
        label = "mascotAccent",
    )

    fun triggerBounce(strength: Float = 1f) {
        if (reduced) return
        scope.launch {
            bounce.snapTo(strength)
            bounce.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            )
        }
    }

    fun triggerHappyBurst() {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        happyUntilMs = System.currentTimeMillis() + 3400L
        clockTick++
        triggerBounce(1.35f)
        scope.launch {
            delay(3500L)
            clockTick++
        }
    }

    val quipsPool = remember(effectiveMood, nudgeQuip, focusQuip) {
        when {
            (effectiveMood == MascotMood.FOCUS || effectiveMood == MascotMood.BREAK) && !focusQuip.isNullOrBlank() ->
                listOf(focusQuip) + effectiveMood.quips
            effectiveMood == MascotMood.NUDGE && !nudgeQuip.isNullOrBlank() ->
                listOf(nudgeQuip) + effectiveMood.quips
            else -> effectiveMood.quips
        }
    }

    val shape = RoundedCornerShape(18.dp)
    val shadowMod = if (!qb.isDark) {
        Modifier.shadow(
            elevation = 5.dp,
            shape = shape,
            ambientColor = qb.glassShadow,
            spotColor = qb.glassShadow,
        )
    } else {
        Modifier
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .then(shadowMod)
            .testTag("mascot_banner")
            .clip(shape)
            .background(qb.surface)
            .border(1.dp, accentColor.copy(alpha = if (qb.isDark) 0.30f else 0.32f), shape)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    val t = System.currentTimeMillis()
                    tapStreak = if (t - lastTapMs <= 1600L) tapStreak + 1 else 1
                    lastTapMs = t
                    if (tapStreak >= 3) {
                        tapStreak = 0
                        triggerHappyBurst()
                    } else {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        quipIndex = (quipIndex + 1) % quipsPool.size.coerceAtLeast(1)
                        triggerBounce(1f)
                    }
                },
                onLongClick = {
                    tapStreak = 0
                    triggerHappyBurst()
                },
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        QBMascotAvatar(
            mood = effectiveMood,
            accent = accentColor,
            bounce = bounce.value,
            reduced = reduced,
            size = 44.dp,
            sensor = sensor,
            crowned = crowned && effectiveMood != MascotMood.OFFLINE && effectiveMood != MascotMood.DIZZY,
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "算力小 Q",
                    color = qb.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(accentColor.copy(alpha = if (qb.isDark) 0.20f else 0.13f))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        effectiveMood.badge,
                        color = accentColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            val quip = quipsPool[quipIndex % quipsPool.size]
            AnimatedContent(
                targetState = quip,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "mascotQuip",
            ) { line ->
                Text(
                    text = line,
                    color = qb.secondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("standby_open_button")
                .clip(RoundedCornerShape(10.dp))
                .background(qb.brandSoft)
                .border(1.dp, qb.brand.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                .qbPressable(haptic = true, onClick = onOpenStandBy)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(
                "副屏",
                color = qb.brand,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * 纯 Canvas 绘成的活物 Q 形液态小精灵：
 *  - 呼吸浮动 + 周期眨眼 + 摇摆 Q 形小尾巴；
 *  - 眼球瞳孔与玻璃高光随手机重力倾斜实时追踪；
 *  - 9 种情绪微表情（惬意 / 超频 / 别浪费 / 留意 / 失联 / 同步 / 困困 Zzz / 晃晕金星 / 摸头开心飞星）；
 *  - 节点长期稳跑时佩戴低调迷你皇冠彩蛋。
 */
@Composable
fun QBMascotAvatar(
    mood: MascotMood,
    accent: Color,
    bounce: Float = 0f,
    reduced: Boolean = false,
    size: Dp = 40.dp,
    sensor: FluidSensorState = FluidSensorState(),
    crowned: Boolean = false,
) {
    val floatT = if (reduced) {
        0.5f
    } else {
        val inf = rememberInfiniteTransition(label = "mascotFloat")
        val speed = when (mood) {
            MascotMood.TURBO, MascotMood.SYNCING, MascotMood.HAPPY -> 780
            MascotMood.DIZZY -> 520
            MascotMood.FOCUS -> 1450
            MascotMood.ALERT, MascotMood.NUDGE -> 1250
            MascotMood.BREAK -> 2100
            MascotMood.SLEEPY -> 3200
            else -> 2300
        }
        val t by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(speed, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "mascotFloatY",
        )
        t
    }

    val cycleT = if (reduced) {
        0f
    } else {
        val inf = rememberInfiniteTransition(label = "mascotCycle")
        val t by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(3600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "mascotCycleT",
        )
        t
    }

    val isBlinking = !reduced &&
        mood != MascotMood.OFFLINE &&
        mood != MascotMood.SLEEPY &&
        mood != MascotMood.DIZZY &&
        mood != MascotMood.HAPPY &&
        cycleT > 0.93f

    val translateY = if (reduced) 0f else (floatT - 0.5f) * (if (mood == MascotMood.SLEEPY) 2.2f else 4.2f) - bounce * 8.5f
    val translateX = if (reduced) 0f else sensor.tilt * 2.2f
    val tiltDeg = if (reduced) 0f else sensor.tilt * 8f + (if (mood == MascotMood.DIZZY) sin(cycleT * 6 * PI).toFloat() * 10f else 0f)
    val scaleX = 1f + bounce * 0.16f - (floatT - 0.5f) * 0.045f
    val scaleY = 1f - bounce * 0.11f + (floatT - 0.5f) * 0.045f

    Canvas(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                translationX = translateX
                translationY = translateY
                rotationZ = tiltDeg
                this.scaleX = scaleX
                this.scaleY = scaleY
            },
    ) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.52f
        val r = w * 0.36f

        // 外圈极光光晕
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.34f), Color.Transparent),
                center = Offset(cx, cy),
                radius = w * 0.52f,
            ),
            radius = w * 0.52f,
            center = Offset(cx, cy),
        )

        // 会摇摆的 Q 形小尾巴（右下角呼应桌面图标）
        val tailWag = if (reduced) 0f else {
            val amp = when (mood) {
                MascotMood.HAPPY, MascotMood.TURBO -> 0.24f
                MascotMood.NUDGE -> 0.18f
                MascotMood.SLEEPY, MascotMood.OFFLINE -> 0.03f
                else -> 0.10f
            } + bounce * 0.22f
            sin(cycleT * 4.0 * PI).toFloat() * amp
        }
        val tailAngle = (PI / 4.0).toFloat() + tailWag
        val tailStart = Offset(cx + cos(tailAngle) * r * 0.72f, cy + sin(tailAngle) * r * 0.72f)
        val tailEnd = Offset(cx + cos(tailAngle) * r * 1.28f, cy + sin(tailAngle) * r * 1.28f)
        drawLine(
            color = accent,
            start = tailStart,
            end = tailEnd,
            strokeWidth = (w * 0.105f),
            cap = StrokeCap.Round,
        )

        // 主体液态球
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(accent.copy(alpha = 0.96f), accent.copy(alpha = 0.70f)),
                start = Offset(cx - r, cy - r),
                end = Offset(cx + r, cy + r),
            ),
            radius = r,
            center = Offset(cx, cy),
        )

        // 顶部玻璃高光月牙（随倾角轻微反向流动，增强液态通透感）
        val hlShiftX = -sensor.tilt * r * 0.12f
        val hlShiftY = -sensor.pitch * r * 0.08f
        drawCircle(
            color = Color.White.copy(alpha = 0.34f),
            radius = r * 0.25f,
            center = Offset(cx - r * 0.32f + hlShiftX, cy - r * 0.36f + hlShiftY),
        )

        // 专注模式：赛博头戴式降噪耳机（头梁 + 两侧发光耳罩）
        if (mood == MascotMood.FOCUS) {
            val bandPath = Path().apply {
                moveTo(cx - r * 1.04f, cy - r * 0.06f)
                cubicTo(
                    cx - r * 1.02f, cy - r * 1.32f,
                    cx + r * 1.02f, cy - r * 1.32f,
                    cx + r * 1.04f, cy - r * 0.06f,
                )
            }
            drawPath(
                path = bandPath,
                color = Color(0xFF0F172A).copy(alpha = 0.88f),
                style = Stroke(width = (w * 0.085f), cap = StrokeCap.Round),
            )
            drawPath(
                path = bandPath,
                color = Color(0xFF67E8F9).copy(alpha = 0.85f),
                style = Stroke(width = (w * 0.032f), cap = StrokeCap.Round),
            )
            val cupR = r * 0.25f
            listOf(cx - r * 1.02f, cx + r * 1.02f).forEach { ex ->
                drawCircle(
                    color = Color(0xFF0F172A),
                    radius = cupR,
                    center = Offset(ex, cy + r * 0.02f),
                )
                drawCircle(
                    color = Color(0xFF22D3EE),
                    radius = cupR * 0.56f,
                    center = Offset(ex, cy + r * 0.02f),
                )
            }
        } else if (crowned) {
            // 稳态小皇冠彩蛋（低调金饰）
            val crownY = cy - r * 1.02f
            val cw = r * 0.44f
            val ch = r * 0.28f
            val crownPath = Path().apply {
                moveTo(cx - cw * 0.5f, crownY + ch * 0.4f)
                lineTo(cx - cw * 0.45f, crownY - ch * 0.35f)
                lineTo(cx - cw * 0.16f, crownY + ch * 0.05f)
                lineTo(cx, crownY - ch * 0.55f)
                lineTo(cx + cw * 0.16f, crownY + ch * 0.05f)
                lineTo(cx + cw * 0.45f, crownY - ch * 0.35f)
                lineTo(cx + cw * 0.5f, crownY + ch * 0.4f)
                close()
            }
            drawPath(crownPath, color = Color(0xFFFBBF24))
            drawPath(
                crownPath,
                color = Color(0xFFFEF3C7).copy(alpha = 0.85f),
                style = Stroke(width = 1.dp.toPx(), join = StrokeJoin.Round),
            )
        }

        // 视线偏移（眼球随重力轻微追踪）
        val gazeX = (sensor.tilt * r * 0.14f).coerceIn(-r * 0.14f, r * 0.14f)
        val gazeY = (sensor.pitch * r * 0.10f).coerceIn(-r * 0.10f, r * 0.10f)

        val eyeY = cy - r * 0.08f
        val eyeDx = r * 0.34f
        val eyeColor = Color.White
        val pupilColor = Color(0xFF0F172A).copy(alpha = 0.72f)

        // 害羞 / 开心 / 休息腮红
        if (mood == MascotMood.HAPPY || mood == MascotMood.CHILL || mood == MascotMood.NUDGE || mood == MascotMood.BREAK) {
            val blushAlpha = if (mood == MascotMood.HAPPY || mood == MascotMood.BREAK) 0.38f else 0.18f
            val blushColor = Color(0xFFFDA4AF).copy(alpha = blushAlpha)
            drawCircle(blushColor, radius = r * 0.14f, center = Offset(cx - eyeDx * 1.18f, eyeY + r * 0.24f))
            drawCircle(blushColor, radius = r * 0.14f, center = Offset(cx + eyeDx * 1.18f, eyeY + r * 0.24f))
        }

        // 眼睛
        when {
            mood == MascotMood.OFFLINE -> {
                val s = r * 0.16f
                listOf(cx - eyeDx, cx + eyeDx).forEach { ex ->
                    drawLine(eyeColor, Offset(ex - s, eyeY - s), Offset(ex + s, eyeY + s), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(eyeColor, Offset(ex + s, eyeY - s), Offset(ex - s, eyeY + s), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                }
            }
            mood == MascotMood.DIZZY -> {
                // 螺旋圈圈眼 @_@ + 头顶绕圈转的小金星
                val spinAngle = cycleT * 4.0 * PI
                listOf(cx - eyeDx, cx + eyeDx).forEach { ex ->
                    drawCircle(
                        color = eyeColor,
                        radius = r * 0.18f,
                        center = Offset(ex, eyeY),
                        style = Stroke(width = 1.6.dp.toPx()),
                    )
                    drawCircle(
                        color = eyeColor,
                        radius = r * 0.07f,
                        center = Offset(
                            ex + cos(spinAngle).toFloat() * r * 0.06f,
                            eyeY + sin(spinAngle).toFloat() * r * 0.06f,
                        ),
                    )
                }
                if (!reduced) {
                    val starA1 = (cycleT * 2.0 * PI).toFloat()
                    val starA2 = starA1 + PI.toFloat()
                    listOf(starA1, starA2).forEach { a ->
                        val sx = cx + cos(a) * r * 0.78f
                        val sy = cy - r * 0.92f + sin(a) * r * 0.16f
                        drawCircle(Color(0xFFFDE047), radius = 2.1.dp.toPx(), center = Offset(sx, sy))
                    }
                }
            }
            mood == MascotMood.HAPPY || mood == MascotMood.BREAK -> {
                // 弯弯笑眼 ^ ^ + 飞出的星芒 / 休息气泡
                val s = r * 0.18f
                listOf(cx - eyeDx, cx + eyeDx).forEach { ex ->
                    val arc = Path().apply {
                        moveTo(ex - s, eyeY + s * 0.25f)
                        quadraticTo(ex, eyeY - s * 0.95f, ex + s, eyeY + s * 0.25f)
                    }
                    drawPath(arc, color = eyeColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                }
                if (!reduced) {
                    val sparkRise = floatT * r * 0.35f
                    drawCircle(
                        if (mood == MascotMood.BREAK) Color(0xFFA7F3D0) else Color(0xFFFDE68A),
                        radius = 2.2.dp.toPx(),
                        center = Offset(cx + r * 0.78f, cy - r * 0.78f - sparkRise),
                    )
                    drawCircle(
                        if (mood == MascotMood.BREAK) Color(0xFFBAE6FD) else Color(0xFFFDA4AF),
                        radius = 1.8.dp.toPx(),
                        center = Offset(cx - r * 0.80f, cy - r * 0.56f - sparkRise * 0.7f),
                    )
                }
            }
            mood == MascotMood.SLEEPY -> {
                // 困倦半眯弯眼 u u + 慢浮小泡泡 Zzz
                val s = r * 0.17f
                listOf(cx - eyeDx, cx + eyeDx).forEach { ex ->
                    val lid = Path().apply {
                        moveTo(ex - s, eyeY - s * 0.1f)
                        quadraticTo(ex, eyeY + s * 0.65f, ex + s, eyeY - s * 0.1f)
                    }
                    drawPath(lid, color = eyeColor, style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round))
                }
                if (!reduced) {
                    val rise = cycleT
                    val bx = cx + r * 0.68f + sin(rise * 2 * PI).toFloat() * 2.dp.toPx()
                    val by = cy - r * 0.55f - rise * r * 0.62f
                    val alpha = (1f - rise).coerceIn(0.15f, 0.85f)
                    drawCircle(
                        color = Color.White.copy(alpha = alpha),
                        radius = (1.6f + rise * 1.4f).dp.toPx(),
                        center = Offset(bx, by),
                        style = Stroke(width = 1.2.dp.toPx()),
                    )
                }
            }
            isBlinking -> {
                val s = r * 0.18f
                listOf(cx - eyeDx, cx + eyeDx).forEach { ex ->
                    drawLine(eyeColor, Offset(ex - s, eyeY), Offset(ex + s, eyeY), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                }
            }
            else -> {
                // 灵动追踪圆眼（眼白 + 跟随倾角的瞳孔 + 闪亮高光点）
                val eyeR = when (mood) {
                    MascotMood.ALERT, MascotMood.NUDGE -> r * 0.185f
                    MascotMood.TURBO -> r * 0.165f
                    else -> r * 0.155f
                }
                listOf(cx - eyeDx, cx + eyeDx).forEach { ex ->
                    val center = Offset(ex + gazeX * 0.55f, eyeY + gazeY * 0.55f)
                    drawCircle(eyeColor, radius = eyeR, center = center)
                    drawCircle(
                        color = pupilColor,
                        radius = eyeR * 0.50f,
                        center = Offset(center.x + gazeX * 0.45f, center.y + gazeY * 0.45f),
                    )
                    drawCircle(
                        color = Color.White,
                        radius = eyeR * 0.24f,
                        center = Offset(center.x - eyeR * 0.26f, center.y - eyeR * 0.26f),
                    )
                }
                if (mood == MascotMood.TURBO || mood == MascotMood.NUDGE) {
                    val sparkY = cy - r * 0.92f - (sin(floatT * PI).toFloat() * 3f)
                    val sparkColor = if (mood == MascotMood.NUDGE) Color(0xFFDDD6FE) else Color(0xFFFDE68A)
                    drawCircle(sparkColor, radius = 2.1.dp.toPx(), center = Offset(cx + r * 0.72f, sparkY))
                }
            }
        }

        // 嘴巴
        val mouthY = cy + r * 0.28f
        val mouthPath = Path()
        when (mood) {
            MascotMood.CHILL, MascotMood.SYNCING, MascotMood.NUDGE, MascotMood.FOCUS -> {
                mouthPath.moveTo(cx - r * 0.20f, mouthY - r * 0.03f)
                mouthPath.quadraticTo(cx, mouthY + r * 0.14f, cx + r * 0.20f, mouthY - r * 0.03f)
                drawPath(mouthPath, color = eyeColor, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round))
            }
            MascotMood.TURBO, MascotMood.HAPPY, MascotMood.BREAK -> {
                mouthPath.moveTo(cx - r * 0.25f, mouthY - r * 0.02f)
                mouthPath.quadraticTo(cx, mouthY + r * 0.24f, cx + r * 0.25f, mouthY - r * 0.02f)
                drawPath(mouthPath, color = eyeColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            }
            MascotMood.ALERT, MascotMood.SLEEPY -> {
                drawCircle(
                    color = eyeColor,
                    radius = if (mood == MascotMood.SLEEPY) r * 0.08f else r * 0.105f,
                    center = Offset(cx, mouthY + r * 0.02f),
                    style = Stroke(width = 1.6.dp.toPx()),
                )
            }
            MascotMood.DIZZY -> {
                // 波浪晕眩小嘴
                mouthPath.moveTo(cx - r * 0.22f, mouthY + r * 0.04f)
                mouthPath.quadraticTo(cx - r * 0.08f, mouthY - r * 0.10f, cx, mouthY + r * 0.04f)
                mouthPath.quadraticTo(cx + r * 0.08f, mouthY + r * 0.18f, cx + r * 0.22f, mouthY + r * 0.04f)
                drawPath(mouthPath, color = eyeColor, style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round))
            }
            MascotMood.OFFLINE -> {
                mouthPath.moveTo(cx - r * 0.20f, mouthY + r * 0.10f)
                mouthPath.quadraticTo(cx, mouthY - r * 0.06f, cx + r * 0.20f, mouthY + r * 0.10f)
                drawPath(mouthPath, color = eyeColor, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

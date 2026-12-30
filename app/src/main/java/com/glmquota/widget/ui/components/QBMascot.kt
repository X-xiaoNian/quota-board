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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/** 算力小精灵的情绪态（由全站监控状态实时派生）。 */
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
            "摇一摇手机也能顺手刷新哦",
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
}

/**
 * 首页「算力小精灵」动态交互条：
 *  - 左侧：呼应四色 Q 图标的液态小精灵（呼吸浮沉 + 眨眼 + 情绪变色 + 点击弹性跳跃）；
 *  - 中间：当前情绪徽章 + 可点换的俏皮状态语；
 *  - 右侧：一键进入横屏「赛博副屏」模式入口。
 */
@Composable
fun QBMascotBanner(
    mood: MascotMood,
    reduced: Boolean,
    onOpenStandBy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val qb = LocalQBColors.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var quipIndex by remember(mood) { mutableIntStateOf(0) }
    val bounce = remember { Animatable(0f) }

    val accentColor by animateColorAsState(
        targetValue = when (mood) {
            MascotMood.CHILL -> Color(0xFF10B981)
            MascotMood.TURBO -> Color(0xFFF59E0B)
            MascotMood.ALERT -> Color(0xFFFB923C)
            MascotMood.OFFLINE -> Color(0xFFEF4444)
            MascotMood.SYNCING -> Color(0xFF0EA5E9)
        },
        animationSpec = tween(360),
        label = "mascotAccent",
    )

    val shape = RoundedCornerShape(18.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(qb.surface)
            .border(1.dp, accentColor.copy(alpha = if (qb.isDark) 0.28f else 0.22f), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                quipIndex = (quipIndex + 1) % mood.quips.size.coerceAtLeast(1)
                if (!reduced) {
                    scope.launch {
                        bounce.snapTo(1f)
                        bounce.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        )
                    }
                }
            }
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        QBMascotAvatar(
            mood = mood,
            accent = accentColor,
            bounce = bounce.value,
            reduced = reduced,
            size = 40.dp,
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
                        mood.badge,
                        color = accentColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            val quip = mood.quips[quipIndex % mood.quips.size]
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
            modifier = Modifier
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
 * 纯 Canvas 绘成的 Q 形液态小精灵：自带呼吸浮动、周期眨眼、点击弹跳形变与情绪表情。
 */
@Composable
fun QBMascotAvatar(
    mood: MascotMood,
    accent: Color,
    bounce: Float = 0f,
    reduced: Boolean = false,
    size: Dp = 40.dp,
) {
    val floatT = if (reduced) {
        0f
    } else {
        val inf = rememberInfiniteTransition(label = "mascotFloat")
        val speed = when (mood) {
            MascotMood.TURBO, MascotMood.SYNCING -> 900
            MascotMood.ALERT -> 1400
            else -> 2400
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

    val blinkCycle = if (reduced) {
        0f
    } else {
        val inf = rememberInfiniteTransition(label = "mascotBlink")
        val t by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(3800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "mascotBlinkT",
        )
        t
    }

    val isBlinking = !reduced && mood != MascotMood.OFFLINE && blinkCycle > 0.93f
    val translateY = if (reduced) 0f else (floatT - 0.5f) * 4f - bounce * 8f
    val scaleX = 1f + bounce * 0.14f - (floatT - 0.5f) * 0.04f
    val scaleY = 1f - bounce * 0.10f + (floatT - 0.5f) * 0.04f

    Canvas(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                translationY = translateY
                this.scaleX = scaleX
                this.scaleY = scaleY
            },
    ) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = w * 0.38f

        // 外圈极光光晕
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.32f), Color.Transparent),
                center = Offset(cx, cy),
                radius = w * 0.52f,
            ),
            radius = w * 0.52f,
            center = Offset(cx, cy),
        )

        // 主体液态球
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(accent.copy(alpha = 0.95f), accent.copy(alpha = 0.72f)),
                start = Offset(cx - r, cy - r),
                end = Offset(cx + r, cy + r),
            ),
            radius = r,
            center = Offset(cx, cy),
        )

        // Q 形小尾巴（右下角呼应桌面图标）
        drawLine(
            color = accent,
            start = Offset(cx + r * 0.58f, cy + r * 0.58f),
            end = Offset(cx + r * 1.05f, cy + r * 1.02f),
            strokeWidth = (w * 0.11f),
            cap = StrokeCap.Round,
        )

        // 顶部玻璃高光月牙
        drawCircle(
            color = Color.White.copy(alpha = 0.34f),
            radius = r * 0.26f,
            center = Offset(cx - r * 0.32f, cy - r * 0.36f),
        )

        // 眼睛与嘴部表情
        val eyeY = cy - r * 0.08f
        val eyeDx = r * 0.34f
        val eyeColor = Color.White

        when {
            mood == MascotMood.OFFLINE -> {
                // X_X 失联眼
                val s = r * 0.16f
                listOf(cx - eyeDx, cx + eyeDx).forEach { ex ->
                    drawLine(eyeColor, Offset(ex - s, eyeY - s), Offset(ex + s, eyeY + s), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(eyeColor, Offset(ex + s, eyeY - s), Offset(ex - s, eyeY + s), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                }
            }
            isBlinking -> {
                // 眨眼横线
                val s = r * 0.18f
                listOf(cx - eyeDx, cx + eyeDx).forEach { ex ->
                    drawLine(eyeColor, Offset(ex - s, eyeY), Offset(ex + s, eyeY), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                }
            }
            mood == MascotMood.TURBO -> {
                // 斗志满满的小圆眼 + 能量微火花
                drawCircle(eyeColor, radius = r * 0.15f, center = Offset(cx - eyeDx, eyeY))
                drawCircle(eyeColor, radius = r * 0.15f, center = Offset(cx + eyeDx, eyeY))
                val sparkY = cy - r * 0.95f - (sin(floatT * PI).toFloat() * 3f)
                drawCircle(Color(0xFFFDE68A), radius = 2.dp.toPx(), center = Offset(cx + r * 0.72f, sparkY))
            }
            else -> {
                // 灵动圆眼
                val eyeR = if (mood == MascotMood.ALERT) r * 0.17f else r * 0.14f
                drawCircle(eyeColor, radius = eyeR, center = Offset(cx - eyeDx, eyeY))
                drawCircle(eyeColor, radius = eyeR, center = Offset(cx + eyeDx, eyeY))
            }
        }

        // 嘴巴
        val mouthY = cy + r * 0.28f
        val mouthPath = Path()
        when (mood) {
            MascotMood.CHILL, MascotMood.SYNCING -> {
                mouthPath.moveTo(cx - r * 0.22f, mouthY - r * 0.04f)
                mouthPath.quadraticTo(cx, mouthY + r * 0.18f, cx + r * 0.22f, mouthY - r * 0.04f)
                drawPath(mouthPath, color = eyeColor, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round))
            }
            MascotMood.TURBO -> {
                mouthPath.moveTo(cx - r * 0.24f, mouthY)
                mouthPath.quadraticTo(cx, mouthY + r * 0.20f, cx + r * 0.24f, mouthY)
                drawPath(mouthPath, color = eyeColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            }
            MascotMood.ALERT -> {
                drawCircle(
                    color = eyeColor,
                    radius = r * 0.10f,
                    center = Offset(cx, mouthY + r * 0.02f),
                    style = Stroke(width = 1.6.dp.toPx()),
                )
            }
            MascotMood.OFFLINE -> {
                mouthPath.moveTo(cx - r * 0.20f, mouthY + r * 0.10f)
                mouthPath.quadraticTo(cx, mouthY - r * 0.06f, cx + r * 0.20f, mouthY + r * 0.10f)
                drawPath(mouthPath, color = eyeColor, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

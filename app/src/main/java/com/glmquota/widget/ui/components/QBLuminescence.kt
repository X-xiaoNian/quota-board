package com.glmquota.widget.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QBMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 光影、流光与动能数据组件库（v1.40）：
 *  - qbAuroraBorder：1dp 液态极光流光边框（常态 8s 极慢流转，刷新 1.6s 充能扫描）
 *  - QBAuroraGlow：双核极光慢呼吸氛围光团（右上平台品牌色 + 左下当前主题色）
 *  - QBGlassFlashOverlay：刷新完成瞬间斜向玻璃高光脉冲扫过（750ms）
 *  - QBRollingText：逐位纵滑翻滚数字（Odometer / 滚轮跳动）
 *  - QBPulseDot：带 2.4s 扩散呼吸光圈的状态圆点
 *  - qbErrorShake：320ms 水平阻尼微震 + 触觉反馈
 */

/** 1dp 液态极光流光边框：全部绘制在 GPU 合成层，不触发 Compose 重排。 */
fun Modifier.qbAuroraBorder(
    radius: Dp,
    accentA: Color,
    accentB: Color,
    refreshing: Boolean = false,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled) return@composed this
    val qb = LocalQBColors.current
    val transition = rememberInfiniteTransition(label = "auroraBorder")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (refreshing) 1600 else 8200,
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "auroraAngle",
    )
    val peakAlpha = when {
        refreshing && qb.isDark -> 0.85f
        refreshing -> 0.84f
        qb.isDark -> 0.44f
        else -> 0.56f
    }
    val softAlpha = peakAlpha * (if (qb.isDark) 0.25f else 0.30f)

    this.drawWithContent {
        drawContent()
        val strokeW = (when {
            refreshing -> 1.6.dp
            qb.isDark -> 1.1.dp
            else -> 1.25.dp
        }).toPx()
        val inset = strokeW / 2f
        val r = radius.toPx()
        rotate(degrees = angle, pivot = center) {
            drawRoundRect(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        accentA.copy(alpha = softAlpha),
                        accentA.copy(alpha = peakAlpha),
                        accentB.copy(alpha = peakAlpha),
                        Color.Transparent,
                        Color.Transparent,
                    ),
                    center = center,
                ),
                topLeft = Offset(inset, inset),
                size = Size(size.width - strokeW, size.height - strokeW),
                cornerRadius = CornerRadius(r, r),
                style = Stroke(width = strokeW),
            )
        }
    }
}

/**
 * 双核缓慢漂移极光氛围光团：右上平台品牌色 + 左下主题预设色。
 * 关闭流光时回退为静态轻柔光晕。
 */
@Composable
fun QBAuroraGlow(
    brandColor: Color,
    themeColor: Color,
    modifier: Modifier = Modifier,
    refreshing: Boolean = false,
    enabled: Boolean = true,
    parallaxX: Float = 0f,
) {
    val qb = LocalQBColors.current
    val animBrand by animateColorAsState(
        targetValue = brandColor,
        animationSpec = QBMotion.easeStandard(),
        label = "auroraBrand",
    )
    val animTheme by animateColorAsState(
        targetValue = themeColor,
        animationSpec = QBMotion.easeStandard(),
        label = "auroraTheme",
    )
    val phase = if (enabled) {
        val t = rememberInfiniteTransition(label = "auroraDrift")
        val p by t.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(if (refreshing) 3200 else 7600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "auroraDriftPhase",
        )
        p
    } else {
        0f
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val driftX = if (enabled) sin(phase) * size.width * 0.045f else 0f
        val driftY = if (enabled) cos(phase) * size.height * 0.045f else 0f
        val boost = if (refreshing && enabled) 1.28f else 1f

        // 右上：平台品牌极光核
        val c1 = Offset(size.width * 0.88f + driftX + parallaxX, size.height * 0.10f + driftY)
        val r1 = size.width * (if (qb.isDark) 0.64f else 0.72f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    animBrand.copy(alpha = ((if (qb.isDark) 0.22f else 0.24f) * boost).coerceAtMost(0.42f)),
                    Color.Transparent,
                ),
                center = c1,
                radius = r1,
            ),
            radius = r1,
            center = c1,
        )

        // 左下：当前主题预设微光核
        if (enabled) {
            val c2 = Offset(size.width * 0.12f - driftX - parallaxX * 0.6f, size.height * 0.92f - driftY)
            val r2 = size.width * (if (qb.isDark) 0.52f else 0.60f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        animTheme.copy(alpha = ((if (qb.isDark) 0.16f else 0.17f) * boost).coerceAtMost(0.34f)),
                        Color.Transparent,
                    ),
                    center = c2,
                    radius = r2,
                ),
                radius = r2,
                center = c2,
            )
        }
    }
}

/** 刷新完成瞬间的 750ms 斜向玻璃高光脉冲扫过。 */
@Composable
fun QBGlassFlashOverlay(
    triggerKey: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (!enabled || triggerKey <= 0) return
    val qb = LocalQBColors.current
    val progress = remember { Animatable(-0.4f) }
    LaunchedEffect(triggerKey) {
        progress.snapTo(-0.4f)
        progress.animateTo(
            targetValue = 1.4f,
            animationSpec = tween(750, easing = QBMotion.EaseOutExpo),
        )
    }
    if (progress.value <= -0.35f || progress.value >= 1.35f) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val sx = size.width * progress.value
        val band = size.width * 0.30f
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = if (qb.isDark) 0.16f else 0.42f),
                    Color.Transparent,
                ),
                start = Offset(sx - band, 0f),
                end = Offset(sx + band, size.height),
            ),
        )
    }
}

/**
 * 滚轮式逐位纵滑数字（Odometer）：
 * 仅发生变化的字符位纵向平滑滚入，未变位稳固不动，支持小数点/逗号/%。
 */
@Composable
fun QBRollingText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Bold,
    letterSpacing: TextUnit = (-0.5).sp,
    reduced: Boolean = false,
) {
    if (reduced) {
        Text(
            text = text,
            style = style,
            color = color,
            fontWeight = fontWeight,
            letterSpacing = letterSpacing,
            modifier = modifier,
        )
        return
    }
    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        text.forEachIndexed { index, ch ->
            // 以右对齐位置为 key 锚点，保证百位/十位/个位在增减位数时对齐更自然
            val slotKey = text.length - index
            AnimatedContent(
                targetState = ch,
                transitionSpec = {
                    val up = targetState > initialState
                    val enter = slideInVertically(
                        animationSpec = tween(280, easing = QBMotion.EaseOutExpo),
                    ) { h -> if (up) h / 2 else -h / 2 } + fadeIn(tween(200))
                    val exit = slideOutVertically(
                        animationSpec = tween(220, easing = QBMotion.EaseSmooth),
                    ) { h -> if (up) -h / 2 else h / 2 } + fadeOut(tween(150))
                    enter togetherWith exit
                },
                label = "roll_$slotKey",
            ) { digit ->
                Text(
                    text = digit.toString(),
                    style = style,
                    color = color,
                    fontWeight = fontWeight,
                    letterSpacing = letterSpacing,
                )
            }
        }
    }
}

/** 带 2.4s 缓慢扩散呼吸光环的状态圆点（用于预警 / 偏低 / 欠费 / 刷新中状态聚焦）。 */
@Composable
fun QBPulseDot(
    color: Color,
    active: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 6.dp,
    reduced: Boolean = false,
) {
    val pulse = if (active && !reduced) {
        val t = rememberInfiniteTransition(label = "pulseDot")
        val p by t.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2200, easing = QBMotion.EaseOutExpo),
                repeatMode = RepeatMode.Restart,
            ),
            label = "pulseVal",
        )
        p
    } else {
        0f
    }

    Box(modifier = modifier.size(size * 2.2f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val baseR = size.toPx() / 2f
            if (active && !reduced) {
                val ringR = baseR * (1f + pulse * 1.45f)
                drawCircle(
                    color = color.copy(alpha = (1f - pulse) * 0.45f),
                    radius = ringR,
                )
            }
            drawCircle(color = color, radius = baseR)
        }
    }
}

/** 320ms 水平衰减阻尼微震（±5dp）+ 触觉反馈：用于 Key 验证失败或异常提醒。 */
fun Modifier.qbErrorShake(
    triggerKey: Any?,
    reduced: Boolean,
): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    val offsetX = remember { Animatable(0f) }
    val ampPx = with(LocalDensity.current) { 5.dp.toPx() }

    LaunchedEffect(triggerKey) {
        if (triggerKey == null) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (reduced) return@LaunchedEffect
        val steps = listOf(1f, -0.85f, 0.6f, -0.35f, 0.15f, 0f)
        for (s in steps) {
            offsetX.animateTo(
                targetValue = ampPx * s,
                animationSpec = tween(52, easing = LinearEasing),
            )
        }
    }
    this.graphicsLayer { translationX = offsetX.value }
}

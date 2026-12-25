package com.glmquota.widget.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.qbSpringFloat
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Fluid Glass 数据可视化（v1.37 物理弹簧与色彩流转版）：
 *  - 液位高度、圆环弧长、能量条宽度采用物理阻尼弹簧（qbSpringFloat），
 *    起止渐变色使用 animateColorAsState，切实例或刷新时原地顺滑变形，无重置闪跳。
 */

@Composable
private fun fluidWavePhase(reduced: Boolean, refreshing: Boolean): Float {
    if (reduced) return 0f
    val transition = rememberInfiniteTransition(label = "qbFluidWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (refreshing) QBFluid.Wave.PERIOD_REFRESH_MS else QBFluid.Wave.PERIOD_NORMAL_MS,
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "qbFluidPhase",
    )
    return phase
}

@Composable
private fun fluidShimmerProgress(reduced: Boolean, refreshing: Boolean): Float {
    if (reduced || !refreshing) return -1f
    val transition = rememberInfiniteTransition(label = "qbFluidShimmer")
    val progress by transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = QBMotion.LOADING_CYCLE, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "qbFluidShimmerPos",
    )
    return progress
}

private fun fluidWavePath(
    w: Float,
    h: Float,
    top: Float,
    amp: Float,
    wavelength: Float,
    phase: Float,
): Path {
    val path = Path()
    val steps = 48
    path.moveTo(0f, top + amp * sin(phase))
    for (i in 1..steps) {
        val x = w * i / steps
        val y = top + amp * sin(2f * PI.toFloat() * x / wavelength + phase)
        path.lineTo(x, y)
    }
    path.lineTo(w, h)
    path.lineTo(0f, h)
    path.close()
    return path
}

@Composable
fun QBFluidLevel(
    level: Float,
    tone: QBFluid.Tone,
    modifier: Modifier = Modifier,
    height: Dp = 68.dp,
    reduced: Boolean = false,
    refreshing: Boolean = false,
    warningLine: Float? = null,
    warningLabel: String? = null,
) {
    val qb = LocalQBColors.current
    val animated = qbSpringFloat(level.coerceIn(0f, 1f), reduced)
    val startColor by animateColorAsState(
        targetValue = tone.start,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "fluidStart",
    )
    val endColor by animateColorAsState(
        targetValue = tone.end,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "fluidEnd",
    )
    val phase = fluidWavePhase(reduced, refreshing)
    val shimmer = fluidShimmerProgress(reduced, refreshing)
    val shape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(qb.tile)
            .border(1.dp, qb.stroke, shape),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val lvl = animated.value

            if (lvl <= 0.002f) {
                drawLine(
                    color = startColor.copy(alpha = 0.9f),
                    start = Offset(0f, h - 1.5.dp.toPx()),
                    end = Offset(w, h - 1.5.dp.toPx()),
                    strokeWidth = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            } else {
                val top = h * (1f - lvl)
                val ampDp = if (refreshing) QBFluid.Wave.AMP_REFRESH_DP else QBFluid.Wave.AMP_NORMAL_DP
                val amp = ampDp.dp.toPx()
                val wavelength = w * QBFluid.Wave.WAVELENGTH_FACTOR

                drawPath(
                    path = fluidWavePath(w, h, top, amp * 0.72f, wavelength * 0.92f, phase + 1.5f),
                    color = startColor.copy(alpha = if (qb.isDark) 0.28f else 0.22f),
                )
                drawPath(
                    path = fluidWavePath(w, h, top, amp, wavelength, phase),
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            startColor.copy(alpha = if (qb.isDark) 0.70f else 0.58f),
                            endColor.copy(alpha = if (qb.isDark) 0.92f else 0.86f),
                        ),
                        startY = top,
                        endY = h,
                    ),
                )
            }

            warningLine?.let { wl ->
                val y = h * (1f - wl.coerceIn(0.06f, 0.94f))
                drawLine(
                    color = if (qb.isDark) Color.White.copy(alpha = 0.50f) else qb.ink.copy(alpha = 0.36f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                )
            }

            if (shimmer >= -0.3f) {
                val sx = w * shimmer
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = if (qb.isDark) 0.14f else 0.34f),
                            Color.Transparent,
                        ),
                        start = Offset(sx - w * 0.22f, 0f),
                        end = Offset(sx + w * 0.22f, h),
                    ),
                )
            }
        }

        if (warningLabel != null) {
            Text(
                text = warningLabel,
                color = if (qb.isDark) Color.White.copy(alpha = 0.72f) else qb.secondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
fun QBFluidBar(
    fraction: Float,
    tone: QBFluid.Tone,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    reduced: Boolean = false,
) {
    val qb = LocalQBColors.current
    val animated = qbSpringFloat(fraction.coerceIn(0f, 1f), reduced)
    val startColor by animateColorAsState(
        targetValue = tone.start,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "barStart",
    )
    val endColor by animateColorAsState(
        targetValue = tone.end,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "barEnd",
    )
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(qb.tile),
    ) {
        val w = if (animated.value <= 0.002f) 0.dp else (maxWidth * animated.value).coerceAtLeast(height)
        if (w > 0.dp) {
            Box(
                modifier = Modifier
                    .width(w)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(height / 2))
                    .background(Brush.horizontalGradient(listOf(startColor, endColor))),
            )
        }
    }
}

@Composable
fun QBFluidRing(
    percent: Float?,
    label: String,
    tone: QBFluid.Tone,
    modifier: Modifier = Modifier,
    size: Dp = 122.dp,
    stroke: Dp = 10.dp,
    reduced: Boolean = false,
) {
    val qb = LocalQBColors.current
    val target = (percent ?: 0f).coerceIn(0f, 100f)
    val animated = qbSpringFloat(target, reduced)
    val startColor by animateColorAsState(
        targetValue = tone.start,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "ringStart",
    )
    val endColor by animateColorAsState(
        targetValue = tone.end,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "ringEnd",
    )

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val inset = stroke.toPx() / 2f + 2f
            val diameter = this.size.minDimension - inset * 2f
            val topLeft = Offset(inset, inset)
            val arcSize = Size(diameter, diameter)
            val style = Stroke(width = stroke.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = qb.tile,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = style,
            )
            if (animated.value > 0.2f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(startColor, endColor, startColor),
                        center = this.center,
                    ),
                    startAngle = -90f,
                    sweepAngle = 360f * animated.value / 100f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = style,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val numSize = if (size >= 110.dp) 28.sp else 20.sp
            val pctSize = if (size >= 110.dp) 13.sp else 10.sp
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    if (percent == null) "—" else animated.value.roundToInt().toString(),
                    style = QB.Type.numeric(numSize),
                    color = qb.ink,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                )
                if (percent != null) {
                    Text(
                        "%",
                        color = qb.muted,
                        fontSize = pctSize,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 1.dp, bottom = 3.dp),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(label, color = qb.muted, fontSize = 11.sp, maxLines = 1)
        }
    }
}

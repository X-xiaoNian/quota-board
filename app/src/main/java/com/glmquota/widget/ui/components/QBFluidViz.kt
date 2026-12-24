package com.glmquota.widget.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.qbAnimatedFloat
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Fluid Glass 数据可视化（v1.30）：
 *  - QBFluidLevel：液面高度 + 柔和波纹线 —— 余额型（AMOUNT）唯一的消耗 / 燃尽表达；
 *  - QBFluidBar：能量条 —— 窗口型（QUOTA）的窗口条；
 *  - QBFluidRing：液态圆环 —— 窗口型（QUOTA）的圆环仪表。
 *
 * 波纹：正常态振幅 2.5dp、波长 1.25× 卡宽、周期 4200ms；刷新态振幅 4.5dp、周期 1800ms。
 * 「减少动效」开启（reduced）时跳过相位，只保留静态液面（无障碍降级）。
 */

/** 相位 0..2π；reduced 时不驱动动画（返回 0）。 */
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

/** 一条正弦水面 -> 底部闭合的填充路径。 */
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

/**
 * 液面：底部填充 + 顶部柔和波纹线。
 *
 * @param level 0..1（由 QBFluid.quotaLevel / amountLevel 得出）
 * @param warningLine 余额型「预警水位线」0..1（null = 不画）
 * @param refreshing 刷新态：振幅抬升、相位加速
 */
@Composable
fun QBFluidLevel(
    level: Float,
    tone: QBFluid.Tone,
    modifier: Modifier = Modifier,
    height: Dp = 64.dp,
    reduced: Boolean = false,
    refreshing: Boolean = false,
    warningLine: Float? = null,
) {
    val qb = LocalQBColors.current
    val animated = qbAnimatedFloat(level.coerceIn(0f, 1f), reduced, QBMotion.LIQUID)
    val phase = fluidWavePhase(reduced, refreshing)
    val shape = RoundedCornerShape(18.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(qb.tile),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val lvl = animated.value

            warningLine?.let { wl ->
                val y = h * (1f - wl.coerceIn(0f, 1f))
                drawLine(
                    color = tone.start.copy(alpha = 0.55f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f),
                )
            }

            if (lvl <= 0f) {
                // 空液位：只留 2dp 极细底座警示描边
                drawLine(
                    color = tone.start.copy(alpha = 0.9f),
                    start = Offset(0f, h - 1.dp.toPx()),
                    end = Offset(w, h - 1.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                return@Canvas
            }

            val top = h * (1f - lvl)
            val ampDp = if (refreshing) QBFluid.Wave.AMP_REFRESH_DP else QBFluid.Wave.AMP_NORMAL_DP
            val amp = ampDp.dp.toPx()
            val wavelength = w * QBFluid.Wave.WAVELENGTH_FACTOR

            // 后层水波（更淡、错相）增加层次
            drawPath(
                path = fluidWavePath(w, h, top, amp * 0.7f, wavelength * 0.9f, phase + 1.4f),
                color = tone.start.copy(alpha = 0.22f),
            )
            // 主液面
            drawPath(
                path = fluidWavePath(w, h, top, amp, wavelength, phase),
                brush = Brush.verticalGradient(
                    colors = listOf(tone.start.copy(alpha = 0.55f), tone.end.copy(alpha = 0.85f)),
                    startY = top,
                    endY = h,
                ),
            )
        }
    }
}

/** 能量条：窗口型（QUOTA）的横向液条，tone 渐变填充。 */
@Composable
fun QBFluidBar(
    fraction: Float,
    tone: QBFluid.Tone,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    reduced: Boolean = false,
) {
    val qb = LocalQBColors.current
    val animated = qbAnimatedFloat(fraction.coerceIn(0f, 1f), reduced, QBMotion.BAR)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(qb.stroke),
    ) {
        val w = (maxWidth * animated.value).coerceAtLeast(height)
        Box(
            modifier = Modifier
                .width(w)
                .fillMaxHeight()
                .clip(RoundedCornerShape(height / 2))
                .background(Brush.horizontalGradient(listOf(tone.start, tone.end))),
        )
    }
}

/** 液态圆环：窗口型（QUOTA）圆环，渐变进度弧 + 中心百分比。 */
@Composable
fun QBFluidRing(
    percent: Float?,
    label: String,
    tone: QBFluid.Tone,
    modifier: Modifier = Modifier,
    size: Dp = 118.dp,
    stroke: Dp = 9.dp,
    reduced: Boolean = false,
) {
    val qb = LocalQBColors.current
    val target = (percent ?: 0f).coerceIn(0f, 100f)
    val animated = qbAnimatedFloat(target, reduced, QBMotion.GAUGE)

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val inset = stroke.toPx() / 2f + 2f
            val diameter = this.size.minDimension - inset * 2f
            val topLeft = Offset(inset, inset)
            val arcSize = Size(diameter, diameter)
            val style = Stroke(width = stroke.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = qb.stroke,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = style,
            )
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(tone.start, tone.end, tone.start),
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
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "${animated.value.roundToInt()}%",
                style = com.glmquota.widget.ui.QB.Typography.metricCard,
                color = qb.ink,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(2.dp))
            Text(label, color = qb.muted, fontSize = 11.sp)
        }
    }
}

package com.glmquota.widget.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.R
import com.glmquota.widget.data.TrendMath
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.rememberReducedMotion

/**
 * 可视化洞察组件（v1.37 标准 7 列日历热力网格）：
 *  - QBHeatCalendar：标准月历排布（一~日 7 列 × ~5 行），小巧精致的 36dp 圆角日历格子，
 *    格子内居中展示日期数字（今天描边标记、1 号月标、充值日右上角微点），轻点平滑切换明细条；
 *  - QBForecastSpark：历史折线渐变填充 + 预警水平虚线 + 外推预测虚线 + 末端锚点光环。
 */

@Composable
fun QBHeatCalendar(
    days: List<TrendMath.HeatDay>,
    fmt: (Double) -> String,
    modifier: Modifier = Modifier,
) {
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()
    if (days.isEmpty()) {
        Text(stringResource(R.string.detail_heat_empty), color = qb.muted, fontSize = QB.Type.caption)
        return
    }
    var picked by remember(days) { mutableStateOf<TrendMath.HeatDay?>(null) }
    val max = days.maxOf { it.spend }
    val todayDay = days.last().day
    val firstDay = days.first().day

    // 按标准 7 列（周一=1 .. 周日=7）排成周行矩阵
    val leadEmpty = (days.first().weekday - 1).coerceIn(0, 6)
    val weekRows = remember(days) {
        val padded: List<TrendMath.HeatDay?> = List(leadEmpty) { null } + days
        val tailEmpty = (7 - padded.size % 7) % 7
        (padded + List(tailEmpty) { null }).chunked(7)
    }

    val accent = QBFluid.healthy.end
    fun levelColor(k: Float): Color = when {
        k <= 0.001f -> qb.tile
        k < 0.25f -> accent.copy(alpha = if (qb.isDark) 0.28f else 0.20f)
        k < 0.50f -> accent.copy(alpha = if (qb.isDark) 0.48f else 0.42f)
        k < 0.75f -> accent.copy(alpha = if (qb.isDark) 0.72f else 0.68f)
        else -> accent
    }

    val headers = listOf("一", "二", "三", "四", "五", "六", "日")

    Column(modifier = modifier.fillMaxWidth()) {
        // 顶部日期跨度 + 图例
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${dayShort(firstDay)} – ${dayShort(todayDay)}",
                style = QB.Type.numeric(11.sp),
                color = qb.muted,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("少", color = qb.caption, fontSize = 10.sp)
                listOf(0f, 0.2f, 0.45f, 0.7f, 1f).forEach { lvl ->
                    Box(
                        Modifier
                            .size(9.dp)
                            .clip(RoundedCornerShape(2.5.dp))
                            .background(levelColor(lvl)),
                    )
                }
                Text("多", color = qb.caption, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(10.dp))

        // 7 列星期表头（与下方日历格子严格同宽对齐）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            headers.forEach { w ->
                Text(
                    w,
                    color = qb.caption,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        // 7 列 × ~5 行紧凑日历格子（固定 36dp 高度，精致不臃肿）
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            weekRows.forEach { week ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    week.forEach { d ->
                        if (d == null) {
                            Spacer(Modifier.weight(1f).height(36.dp))
                        } else {
                            val k = if (max > 0) (d.spend / max).toFloat().coerceIn(0f, 1f) else 0f
                            val isSelected = picked?.day == d.day
                            val isToday = d.day == todayDay
                            val dom = d.day % 100
                            val month = (d.day / 100) % 100
                            val highIntensity = k >= 0.50f
                            val bg by animateColorAsState(
                                targetValue = levelColor(k),
                                animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                                label = "calCellBg",
                            )
                            val scale by animateFloatAsState(
                                targetValue = if (isSelected && !reduced) 1.06f else 1f,
                                animationSpec = if (reduced) snap() else QBMotion.springSnappy(),
                                label = "calCellScale",
                            )
                            val shape = RoundedCornerShape(9.dp)
                            val borderColor = when {
                                isSelected -> qb.ink
                                isToday -> qb.brand.copy(alpha = 0.75f)
                                else -> Color.Transparent
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    }
                                    .clip(shape)
                                    .background(bg)
                                    .border(
                                        width = if (isSelected) 1.6.dp else if (isToday) 1.2.dp else 0.dp,
                                        color = borderColor,
                                        shape = shape,
                                    )
                                    .clickable { picked = if (isSelected) null else d },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (dom == 1) "${month}月" else "$dom",
                                    style = QB.Type.numeric(if (dom == 1) 10.sp else 12.sp),
                                    color = when {
                                        highIntensity -> Color.White
                                        isToday -> qb.brand
                                        k > 0.001f -> qb.ink
                                        else -> qb.secondary
                                    },
                                    fontWeight = if (isToday || isSelected || highIntensity || dom == 1) {
                                        FontWeight.SemiBold
                                    } else {
                                        FontWeight.Normal
                                    },
                                )
                                // 充值 / 回升日右上微点
                                if (d.topup > 0.0) {
                                    Box(
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(4.dp)
                                            .clip(CircleShape)
                                            .background(if (highIntensity) Color.White else qb.brand),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // 选中明细条（平滑淡切）
        AnimatedContent(
            targetState = picked,
            transitionSpec = {
                if (reduced) fadeIn(snap()) togetherWith fadeOut(snap())
                else fadeIn(tween(180)) togetherWith fadeOut(tween(140))
            },
            label = "calDetailBar",
        ) { p ->
            val text = when {
                p == null -> stringResource(R.string.detail_heat_hint)
                p.topup > 0.0 -> stringResource(R.string.detail_heat_day_topup, dayText(p.day), fmt(p.spend), fmt(p.topup))
                else -> stringResource(R.string.detail_heat_day, dayText(p.day), fmt(p.spend))
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (p == null) Color.Transparent else qb.tile)
                    .padding(horizontal = if (p == null) 0.dp else 10.dp, vertical = if (p == null) 2.dp else 7.dp),
            ) {
                Text(
                    text,
                    color = if (p == null) qb.muted else qb.ink,
                    fontSize = 12.sp,
                    fontWeight = if (p == null) FontWeight.Normal else FontWeight.Medium,
                )
            }
        }
    }
}

private fun dayText(day: Int): String = "${(day / 100) % 100}月${day % 100}日"
private fun dayShort(day: Int): String = "${(day / 100) % 100}/${day % 100}"

@Composable
fun QBForecastSpark(
    points: List<Float>,
    threshold: Float,
    modifier: Modifier = Modifier,
    stroke: Color? = null,
) {
    val qb = LocalQBColors.current
    val color = stroke ?: QBFluid.healthy.end
    Canvas(modifier = modifier.fillMaxWidth().height(64.dp)) {
        if (points.size < 2) return@Canvas
        val mn = minOf(points.min(), threshold)
        val mx = maxOf(points.max(), threshold)
        val range = (mx - mn).takeIf { it > 1e-9f } ?: 1f
        val padX = 6.dp.toPx()
        val padY = 6.dp.toPx()
        val w = size.width - padX * 2
        val h = size.height - padY * 2
        val total = points.size + 4
        fun xOf(i: Int) = padX + w * i / (total - 1)
        fun yOf(v: Float) = padY + (1f - (v - mn) / range) * h

        val ty = yOf(threshold)
        drawLine(
            color = qb.warn.copy(alpha = 0.45f),
            start = Offset(padX, ty),
            end = Offset(padX + w, ty),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )

        val line = Path().apply {
            moveTo(xOf(0), yOf(points[0]))
            for (i in 1 until points.size) lineTo(xOf(i), yOf(points[i]))
        }
        val area = Path().apply {
            addPath(line)
            lineTo(xOf(points.size - 1), size.height)
            lineTo(xOf(0), size.height)
            close()
        }
        drawPath(
            area,
            Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), Color.Transparent)),
        )
        drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        val dash = Path().apply {
            moveTo(xOf(points.size - 1), yOf(points.last()))
            lineTo(xOf(total - 1), ty)
        }
        drawPath(
            dash,
            qb.warn.copy(alpha = 0.72f),
            style = Stroke(
                width = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
            ),
        )
        val curPt = Offset(xOf(points.size - 1), yOf(points.last()))
        drawCircle(color = color.copy(alpha = 0.25f), radius = 6.dp.toPx(), center = curPt)
        drawCircle(color = color, radius = 3.dp.toPx(), center = curPt)
    }
}

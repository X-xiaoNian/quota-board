package com.glmquota.widget.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.R
import com.glmquota.widget.data.TrendMath
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBFluid

/**
 * 可视化洞察组件（v1.36 视觉升级）：
 *  - QBHeatCalendar：近 30 天消耗热力日历（左侧星期提示 + 5 阶翡翠流体色阶 + 选中高亮描边 + 图例）
 *  - QBForecastSpark：历史折线渐变填充 + 预警水平虚线 + 外推预测虚线 + 当前锚点光环
 */

@Composable
fun QBHeatCalendar(
    days: List<TrendMath.HeatDay>,
    fmt: (Double) -> String,
    modifier: Modifier = Modifier,
) {
    val qb = LocalQBColors.current
    if (days.isEmpty()) {
        Text(stringResource(R.string.detail_heat_empty), color = qb.muted, fontSize = QB.Type.caption)
        return
    }
    var picked by remember(days) { mutableStateOf<TrendMath.HeatDay?>(null) }
    val max = days.maxOf { it.spend }
    val offset = days.first().weekday - 1
    val cells: List<TrendMath.HeatDay?> = remember(days) { List(offset) { null } + days }
    val cols = remember(cells) {
        val pad = (7 - cells.size % 7) % 7
        (cells + List(pad) { null }).chunked(7)
    }

    val accent = QBFluid.healthy.end
    fun levelColor(k: Float): Color = when {
        k <= 0.001f -> qb.tile
        k < 0.25f -> accent.copy(alpha = 0.24f)
        k < 0.50f -> accent.copy(alpha = 0.46f)
        k < 0.75f -> accent.copy(alpha = 0.70f)
        else -> accent
    }

    val weekLabels = listOf("一", "", "三", "", "五", "", "日")

    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(
                modifier = Modifier.width(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                weekLabels.forEach { w ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (w.isNotEmpty()) {
                            Text(w, color = qb.caption, fontSize = 9.sp)
                        }
                    }
                }
            }
            cols.forEach { col ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    col.forEach { d ->
                        if (d == null) {
                            Box(Modifier.fillMaxWidth().aspectRatio(1f))
                        } else {
                            val k = if (max > 0) (d.spend / max).toFloat().coerceIn(0f, 1f) else 0f
                            val isSelected = picked?.day == d.day
                            val shape = RoundedCornerShape(4.dp)
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(shape)
                                    .background(levelColor(k))
                                    .then(
                                        if (isSelected) Modifier.border(1.5.dp, qb.ink, shape)
                                        else Modifier,
                                    )
                                    .clickable { picked = if (isSelected) null else d },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(QB.Space.s2))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val p = picked
            val text = when {
                p == null -> stringResource(R.string.detail_heat_hint)
                p.topup > 0.0 -> stringResource(R.string.detail_heat_day_topup, dayText(p.day), fmt(p.spend), fmt(p.topup))
                else -> stringResource(R.string.detail_heat_day, dayText(p.day), fmt(p.spend))
            }
            Text(
                text,
                color = if (p == null) qb.muted else qb.ink,
                fontSize = 11.sp,
                fontWeight = if (p == null) FontWeight.Normal else FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(QB.Space.s2))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("少", color = qb.caption, fontSize = 10.sp)
                listOf(0f, 0.2f, 0.45f, 0.7f, 1f).forEach { lvl ->
                    Box(
                        Modifier
                            .size(9.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(levelColor(lvl)),
                    )
                }
                Text("多", color = qb.caption, fontSize = 10.sp)
            }
        }
    }
}

private fun dayText(day: Int): String = "${(day / 100) % 100}月${day % 100}日"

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

        // 水平预警参考虚线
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
        // 当前点光环
        val curPt = Offset(xOf(points.size - 1), yOf(points.last()))
        drawCircle(color = color.copy(alpha = 0.25f), radius = 6.dp.toPx(), center = curPt)
        drawCircle(color = color, radius = 3.dp.toPx(), center = curPt)
    }
}

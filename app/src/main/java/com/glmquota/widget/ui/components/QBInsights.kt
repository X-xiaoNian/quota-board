package com.glmquota.widget.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.glmquota.widget.R
import com.glmquota.widget.data.TrendMath
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB

/**
 * v1.33 可视化洞察组件：
 *  - QBHeatCalendar：近 N 天消耗热力日历（点色块看当天明细）
 *  - QBForecastSpark：历史折线 + 自末点外推到预警线的虚线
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
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        cols.forEach { col ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                col.forEach { d ->
                    if (d == null) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f))
                    } else {
                        val k = if (max > 0) (d.spend / max).toFloat().coerceIn(0f, 1f) else 0f
                        val bg = if (k <= 0.001f) qb.tile else qb.btn.copy(alpha = 0.16f + 0.84f * k)
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(3.dp))
                                .background(bg)
                                .clickable { picked = if (picked?.day == d.day) null else d },
                        )
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(QB.Space.s2))
    val p = picked
    val text = when {
        p == null -> stringResource(R.string.detail_heat_hint)
        p.topup > 0.0 -> stringResource(R.string.detail_heat_day_topup, dayText(p.day), fmt(p.spend), fmt(p.topup))
        else -> stringResource(R.string.detail_heat_day, dayText(p.day), fmt(p.spend))
    }
    Text(text, color = if (p == null) qb.muted else qb.ink, fontSize = QB.Type.caption)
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
    val color = stroke ?: qb.btn
    Canvas(modifier = modifier.fillMaxWidth().height(56.dp)) {
        if (points.size < 2) return@Canvas
        val mn = minOf(points.min(), threshold)
        val mx = maxOf(points.max(), threshold)
        val range = (mx - mn).takeIf { it > 1e-9f } ?: 1f
        val pad = 4.dp.toPx()
        val w = size.width
        val h = size.height
        val total = points.size + 4
        fun xOf(i: Int) = w * i / (total - 1)
        fun yOf(v: Float) = pad + (1f - (v - mn) / range) * (h - 2 * pad)
        val line = Path().apply {
            moveTo(xOf(0), yOf(points[0]))
            for (i in 1 until points.size) lineTo(xOf(i), yOf(points[i]))
        }
        drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val dash = Path().apply {
            moveTo(xOf(points.size - 1), yOf(points.last()))
            lineTo(xOf(total - 1), yOf(threshold))
        }
        drawPath(
            dash,
            color.copy(alpha = 0.55f),
            style = Stroke(
                width = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)),
            ),
        )
    }
}

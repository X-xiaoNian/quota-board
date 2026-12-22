package com.glmquota.widget.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.qbAnimatedFloat
import kotlin.math.roundToInt

/**
 * QB 数据可视化（v1.20）：
 * QBGauge（圆环仪表，移植旧 QuotaGaugeView 口径）/ QBSlimBar（窗口条，移植旧 SlimBarView）/
 * QBInlineNotice（内联结果通知，替代 Toast）。
 */

/** 圆环仪表：360° 轨道 + 进度弧（自顶部顺时针），中心大数字 + 说明词。 */
@Composable
fun QBGauge(
    percent: Float?,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 120.dp,
    stroke: Dp = 9.dp,
    ring: Color? = null,
    reduced: Boolean = false,
) {
    val qb = LocalQBColors.current
    val target = (percent ?: 0f).coerceIn(0f, 100f)
    val animated = qbAnimatedFloat(target, reduced, QBMotion.GAUGE)
    val ringColor = ring ?: qb.btn

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // 与旧 QuotaGaugeView 同口径：内缩 = 线宽一半 + 2px
            val inset = stroke.toPx() / 2f + 2f
            val diameter = size.toPx() - inset * 2f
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
                color = ringColor,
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
                style = QB.Type.numeric(26.sp),
                color = qb.ink,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(2.dp))
            Text(label, color = qb.muted, fontSize = 11.sp)
        }
    }
}

/**
 * 窗口条：轨道细条 + 圆角填充；fraction ∈ [0,1]，减少动效时瞬时落位。
 * 移植旧 SlimBarView：填充最小宽度 = 条高（避免 0 值出现细缝）。
 */
@Composable
fun QBSlimBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 7.dp,
    fill: Color? = null,
    reduced: Boolean = false,
) {
    val qb = LocalQBColors.current
    val f = fraction.coerceIn(0f, 1f)
    val animated = qbAnimatedFloat(f, reduced, QBMotion.BAR)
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
                .background(fill ?: qb.btn),
        )
    }
}

/** 内联结果通知：柔绿底提示条，替代全局 Toast（结果就地可见，不打断操作）。 */
@Composable
fun QBInlineNotice(text: String, modifier: Modifier = Modifier) {
    val qb = LocalQBColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(QB.Radius.input))
            .background(qb.runSoft)
            .padding(horizontal = QB.Space.s3, vertical = QB.Space.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = qb.btnInk, fontSize = QB.Type.caption)
    }
}

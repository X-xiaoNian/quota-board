package com.glmquota.widget.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glmquota.widget.QuotaSourceCatalog
import com.glmquota.widget.R
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBState
import com.glmquota.widget.ui.stateTone

/**
 * QB 组件库首批（M2 §2.4）：
 * QBSectionCard / QBStatTile / QBMetricRow / QBStatusChip / QBBrandBadge /
 * QBSparkline / QBPrimaryButton / QBSecondaryButton / QBDangerButton / QBSegmented。
 *
 * 约定：所有取值一律走 QB.* token 与 QBColors 主题；组件自身不持硬编码色值
 * （品牌标矢量图自带白色笔画 / 品牌色眼睛点除外）。
 */

// ── 承载面 ──────────────────────────────────────────────────────────────────

/** 区块卡：白承载面 + 1dp 描边 + radius_card，标题行可挂右侧动作位。 */
@Composable
fun QBSectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val qb = LocalQBColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(QB.Radius.card))
            .background(qb.surface)
            .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.card))
            .padding(QB.Space.s4),
    ) {
        if (title != null || action != null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                title?.let {
                    Text(it, color = qb.ink, fontSize = QB.Type.section, fontWeight = FontWeight.SemiBold)
                }
                if (action != null) {
                    Spacer(Modifier.weight(1f))
                    action()
                }
            }
            Spacer(Modifier.height(QB.Space.s3))
        }
        content()
    }
}

/** 小指标砖：灰砖底 + 标签 caption + 数值 14sp tabular-nums。 */
@Composable
fun QBStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueTone: Color? = null,
) {
    val qb = LocalQBColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(QB.Radius.input))
            .background(qb.tile)
            .padding(horizontal = QB.Space.s3, vertical = QB.Space.s2),
    ) {
        Text(label, color = qb.muted, fontSize = QB.Type.caption)
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            style = QB.Type.numeric(QB.Type.body),
            color = valueTone ?: qb.ink,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** 指标行：标签左 / 数值右（tabular-nums），可选次要说明。 */
@Composable
fun QBMetricRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    secondary: String? = null,
    valueTone: Color? = null,
) {
    val qb = LocalQBColors.current
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = QB.Space.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = qb.muted, fontSize = QB.Type.caption)
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                value,
                style = QB.Type.numeric(QB.Type.body),
                color = valueTone ?: qb.ink,
                fontWeight = FontWeight.SemiBold,
            )
            secondary?.let {
                Text(it, color = qb.caption, fontSize = QB.Type.caption)
            }
        }
    }
}

// ── 状态与品牌 ──────────────────────────────────────────────────────────────

/** 状态胶囊：六态语气软底 + 前景文字，可选右侧动作（如“重试”）。 */
@Composable
fun QBStatusChip(
    state: QBState,
    label: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val tone = LocalQBColors.current.stateTone(state)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(tone.soft)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = tone.fg, fontSize = QB.Type.caption, fontWeight = FontWeight.SemiBold)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(QB.Space.s2))
            Text(
                actionLabel,
                color = tone.fg,
                fontSize = QB.Type.caption,
                modifier = Modifier
                    .clip(RoundedCornerShape(QB.Radius.small))
                    .clickable { onAction() }
                    .padding(horizontal = 4.dp),
            )
        }
    }
}

/** 品牌徽标：品牌色圆底 + 来源矢量标（ic_source_glm / ic_source_deepseek）。 */
@Composable
fun QBBrandBadge(
    sourceId: String,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) {
    val painter = when (sourceId) {
        QuotaSourceCatalog.DEEPSEEK -> painterResource(R.drawable.ic_source_deepseek)
        else -> painterResource(R.drawable.ic_source_glm)
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(QB.Brand.fg(sourceId)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painter,
            contentDescription = null,
            modifier = Modifier.size(size * 0.62f),
        )
    }
}

/** 迷你趋势线：归一化折线，可选渐变面积填充；数据不足 2 点时留白。 */
@Composable
fun QBSparkline(
    points: List<Float>,
    modifier: Modifier = Modifier,
    stroke: Color? = null,
    fill: Boolean = false,
) {
    val qb = LocalQBColors.current
    val color = stroke ?: qb.btn
    Canvas(modifier = modifier.fillMaxWidth().height(36.dp)) {
        if (points.size < 2) return@Canvas
        val mn = points.min()
        val mx = points.max()
        val range = (mx - mn).takeIf { it > 1e-9f } ?: 1f
        val pad = 4.dp.toPx()
        val w = size.width
        val h = size.height
        fun pt(i: Int): Offset {
            val x = w * i / (points.size - 1)
            val y = pad + (1f - (points[i] - mn) / range) * (h - 2 * pad)
            return Offset(x, y)
        }
        val line = Path().apply {
            moveTo(pt(0).x, pt(0).y)
            for (i in 1 until points.size) lineTo(pt(i).x, pt(i).y)
        }
        if (fill) {
            val area = Path().apply {
                addPath(line)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                area,
                Brush.verticalGradient(
                    listOf(color.copy(alpha = 0.28f), Color.Transparent),
                ),
            )
        }
        drawPath(
            line,
            color,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

// ── 按钮组 ──────────────────────────────────────────────────────────────────

/** 主按钮：柔绿底 + 固定深字，禁用降为灰砖底。 */
@Composable
fun QBPrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    onClick: () -> Unit,
) {
    val qb = LocalQBColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(QB.Radius.button))
            .background(if (enabled) qb.btn else qb.tile)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) qb.btnInk else qb.muted,
            fontSize = QB.Type.section,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** 次按钮：灰砖底 + 主字色。 */
@Composable
fun QBSecondaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    onClick: () -> Unit,
) {
    val qb = LocalQBColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(QB.Radius.button))
            .background(qb.tile)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) qb.ink else qb.muted,
            fontSize = QB.Type.section,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** 危险按钮：红软底 + 红字。 */
@Composable
fun QBDangerButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    onClick: () -> Unit,
) {
    val qb = LocalQBColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(QB.Radius.button))
            .background(qb.errSoft)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) qb.err else qb.muted,
            fontSize = QB.Type.section,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

// ── 分段选择 ────────────────────────────────────────────────────────────────

/** 分段控制：等宽选项行，选中 = 柔绿底 + 深字，未选 = 灰砖底 + 弱字。 */
@Composable
fun QBSegmented(
    options: List<String>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    val qb = LocalQBColors.current
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
        options.forEachIndexed { i, label ->
            val selected = i == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) qb.btn else qb.tile)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (selected) qb.btnInk else qb.muted,
                    fontSize = QB.Type.caption,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        }
    }
}

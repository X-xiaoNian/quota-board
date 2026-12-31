package com.glmquota.widget.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.R
import com.glmquota.widget.adapter.SourceRegistry
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.QBState
import com.glmquota.widget.ui.rememberLuminescenceEnabled
import com.glmquota.widget.ui.rememberReducedMotion
import com.glmquota.widget.ui.stateTone
import java.util.Locale

/**
 * QB 组件库 v3（Porcelain & Obsidian）：
 * 承载面（QBSectionCard / QBElevatedCard）、顶栏与图标（QBTopBar / QBIcon / QBIconButton）、
 * 数据排版（QBMoneyText / QBStatTile / QBMetricRow / QBSparkline）、
 * 状态与品牌（QBStatusChip / QBBrandBadge）、
 * 交互控制（QBPrimaryButton / QBSecondaryButton / QBDangerButton / QBSegmented / QBToggle）。
 */

// ── 微交互扩展 ──────────────────────────────────────────────────────────────

/** 按压弹性微缩（scale 0.972f + 轻微压暗反馈）+ 轻触觉反馈；「减少动效」开启时跳过缩放。 */
fun Modifier.qbPressable(
    enabled: Boolean = true,
    haptic: Boolean = false,
    onClick: () -> Unit,
): Modifier = composed {
    val reduced = rememberReducedMotion()
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduced) 0.972f else 1f,
        animationSpec = if (reduced) snap() else QBMotion.springSnappy(),
        label = "qbPressScale",
    )
    val pressAlpha by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.88f else 1f,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "qbPressAlpha",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = pressAlpha
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = {
                if (haptic) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        )
}

// ── 矢量图标与顶栏 ──────────────────────────────────────────────────────────

/** 统一矢量图标：自动套用 tint，零外部大库依赖。 */
@Composable
fun QBIcon(
    @DrawableRes id: Int,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    contentDescription: String? = null,
) {
    Image(
        painter = painterResource(id),
        contentDescription = contentDescription,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier.size(size),
    )
}

/** 精致圆角图标按钮：用于顶栏（返回 / 添加 / 刷新 / 设置）与卡片动作位。 */
@Composable
fun QBIconButton(
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color? = null,
    containerColor: Color? = null,
    borderColor: Color? = null,
    size: Dp = 38.dp,
    iconSize: Dp = 18.dp,
    contentDescription: String? = null,
) {
    val qb = LocalQBColors.current
    val bg = containerColor ?: qb.surface
    val fg = tint ?: if (enabled) qb.ink else qb.caption
    val strokeColor = borderColor ?: qb.stroke
    val shape = RoundedCornerShape(12.dp)
    val shadowMod = if (!qb.isDark) {
        Modifier.shadow(
            elevation = 4.dp,
            shape = shape,
            ambientColor = qb.glassShadow,
            spotColor = qb.glassShadow,
        )
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .size(size)
            .then(shadowMod)
            .clip(shape)
            .background(bg)
            .border(1.dp, strokeColor, shape)
            .qbPressable(enabled = enabled, haptic = true, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        QBIcon(id = icon, tint = fg, size = iconSize, contentDescription = contentDescription)
    }
}

/** 统一二级页顶栏：左返回图标按钮 + 标题 + 可选右侧动作位。 */
@Composable
fun QBTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val qb = LocalQBColors.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (onBack != null) {
                QBIconButton(
                    icon = R.drawable.ic_qb_back,
                    onClick = onBack,
                    contentDescription = "返回",
                )
                Spacer(Modifier.width(QB.Space.s3))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = qb.ink,
                    fontSize = QB.Type.title,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(subtitle, color = qb.muted, fontSize = QB.Type.caption)
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(QB.Space.s2))
                trailing()
            }
        }
    }
}

// ── 承载面 ──────────────────────────────────────────────────────────────────

/** 标准区块卡（L1）：surface + 1dp stroke + radius.card，标题行右挂可选动作位。 */
@Composable
fun QBSectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val qb = LocalQBColors.current
    val shape = RoundedCornerShape(QB.Radius.card)
    val shadowMod = if (!qb.isDark) {
        Modifier.shadow(
            elevation = 6.dp,
            shape = shape,
            ambientColor = qb.glassShadow,
            spotColor = qb.glassShadow,
        )
    } else {
        Modifier
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(shadowMod)
            .clip(shape)
            .background(qb.surface)
            .border(
                width = 1.dp,
                brush = if (qb.isDark) {
                    Brush.verticalGradient(listOf(qb.stroke, qb.stroke))
                } else {
                    Brush.verticalGradient(listOf(qb.glassTop, qb.stroke))
                },
                shape = shape,
            )
            .padding(QB.Space.s4),
    ) {
        if (title != null || action != null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                title?.let {
                    Text(
                        it,
                        color = qb.ink,
                        fontSize = QB.Type.section,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                    )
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

/**
 * 玻璃浮层主卡（L2 · v1.40 极光流光版）：
 * 顶部 1dp 玻璃高光描边 + 可选 1dp 极光流光边框 + 双核极光氛围光 + 刷新完成斜向扫光脉冲。
 */
@Composable
fun QBElevatedCard(
    modifier: Modifier = Modifier,
    glowColor: Color? = null,
    radius: Dp = QB.Radius.hero,
    refreshing: Boolean = false,
    flashKey: Int = 0,
    parallaxX: Float = 0f,
    auroraEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val qb = LocalQBColors.current
    val luminescence = rememberLuminescenceEnabled() && auroraEnabled
    val shape = RoundedCornerShape(radius)
    val shadowMod = if (!qb.isDark) {
        Modifier.shadow(
            elevation = 12.dp,
            shape = shape,
            ambientColor = qb.glassShadow,
            spotColor = qb.glassShadow,
        )
    } else {
        Modifier
    }
    val cardBg = if (qb.isDark) {
        Brush.verticalGradient(listOf(qb.surfaceElevated, qb.surfaceElevated))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFFAFDFE)))
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(shadowMod)
            .clip(shape)
            .background(cardBg)
            .border(
                width = if (qb.isDark) 1.dp else 1.2.dp,
                brush = Brush.verticalGradient(listOf(qb.glassTop, qb.glassBottom)),
                shape = shape,
            )
            .qbAuroraBorder(
                radius = radius,
                accentA = glowColor ?: qb.preset.swatchStart,
                accentB = qb.preset.swatchEnd,
                refreshing = refreshing,
                enabled = luminescence,
            ),
    ) {
        if (glowColor != null) {
            QBAuroraGlow(
                brandColor = glowColor,
                themeColor = qb.preset.swatchStart,
                refreshing = refreshing,
                enabled = luminescence,
                parallaxX = parallaxX,
                modifier = Modifier.matchParentSize(),
            )
        }
        Column(modifier = Modifier.padding(QB.Space.s4), content = content)
        QBGlassFlashOverlay(
            triggerKey = flashKey,
            enabled = luminescence,
            modifier = Modifier.matchParentSize(),
        )
    }
}

// ── 数据排版 ────────────────────────────────────────────────────────────────

/**
 * 金融级金额排版（v1.40 滚轮数字版）：
 * 货币符号缩至主字号 ~60% 基线对齐，整数与小数位采用逐位纵滑滚轮（QBRollingText），全位 tabular-nums。
 */
@Composable
fun QBMoneyText(
    symbol: String,
    amount: Double,
    modifier: Modifier = Modifier,
    negative: Boolean = false,
    size: TextUnit = QB.Type.display,
    color: Color? = null,
) {
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()
    val fg = color ?: qb.ink
    val formatted = String.format(Locale.US, "%,.2f", kotlin.math.abs(amount))
    val dot = formatted.indexOf('.')
    val intPart = if (dot >= 0) formatted.substring(0, dot) else formatted
    val fracPart = if (dot >= 0) formatted.substring(dot) else ""

    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        if (negative) {
            Text(
                "−",
                color = fg,
                fontSize = size * 0.72f,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 2.dp),
            )
            Spacer(Modifier.width(2.dp))
        }
        Text(
            symbol,
            color = fg.copy(alpha = 0.62f),
            fontSize = size * 0.60f,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 3.dp),
        )
        Spacer(Modifier.width(3.dp))
        QBRollingText(
            text = intPart,
            style = QB.Type.numeric(size),
            color = fg,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp,
            reduced = reduced,
        )
        if (fracPart.isNotEmpty()) {
            QBRollingText(
                text = fracPart,
                style = QB.Type.numeric(size * 0.74f),
                color = fg.copy(alpha = 0.72f),
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
                reduced = reduced,
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }
    }
}

/** 小指标砖（L3 内嵌层）：surfaceInset + 标签 caption + 数值 14sp tabular-nums。 */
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
            .padding(horizontal = QB.Space.s3, vertical = 10.dp),
    ) {
        Text(label, color = qb.muted, fontSize = 11.sp, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(
            value,
            style = QB.Type.numeric(QB.Type.body),
            color = valueTone ?: qb.ink,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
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
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = qb.secondary,
            fontSize = QB.Type.body,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(QB.Space.s3))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                value,
                style = QB.Type.numeric(QB.Type.body),
                color = valueTone ?: qb.ink,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            secondary?.let {
                Text(it, color = qb.caption, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ── 状态与品牌 ──────────────────────────────────────────────────────────────

/** 状态胶囊：六态语气软底 + 脉冲呼吸状态点（偏低/预警/欠费/刷新中）+ 前景文字。 */
@Composable
fun QBStatusChip(
    state: QBState,
    label: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val tone = LocalQBColors.current.stateTone(state)
    val reduced = rememberReducedMotion()
    val pulse = state == QBState.LOW || state == QBState.WARN || state == QBState.DEBT || state == QBState.RUNNING
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(tone.soft)
            .border(0.75.dp, tone.ring, RoundedCornerShape(50))
            .padding(start = 6.dp, end = 9.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QBPulseDot(color = tone.fg, active = pulse, size = 6.dp, reduced = reduced)
        Spacer(Modifier.width(3.dp))
        Text(label, color = tone.fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(QB.Space.s2))
            Text(
                actionLabel,
                color = tone.fg,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(QB.Radius.small))
                    .clickable { onAction() }
                    .padding(horizontal = 4.dp),
            )
        }
    }
}

/** 品牌徽标：品牌色圆底 + 微亮描边 + 来源矢量标。 */
@Composable
fun QBBrandBadge(
    sourceId: String,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) {
    val qb = LocalQBColors.current
    val painter = painterResource(
        SourceRegistry.byId(sourceId)?.brandMark ?: SourceRegistry.GLM.brandMark,
    )
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(QB.Brand.fg(sourceId))
            .border(
                width = 0.75.dp,
                color = if (qb.isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.06f),
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painter,
            contentDescription = null,
            modifier = Modifier.size(size * 0.60f),
        )
    }
}

/** 迷你趋势线：平滑归一化折线 + 柔和渐变填充 + 末端发光锚点；数据不足 2 点时留白。 */
@Composable
fun QBSparkline(
    points: List<Float>,
    modifier: Modifier = Modifier,
    stroke: Color? = null,
    fill: Boolean = false,
) {
    val qb = LocalQBColors.current
    val color = stroke ?: qb.brand
    Canvas(modifier = modifier.fillMaxWidth().height(44.dp)) {
        if (points.size < 2) return@Canvas
        val mn = points.min()
        val mx = points.max()
        val range = (mx - mn).takeIf { it > 1e-9f } ?: 1f
        val padX = 5.dp.toPx()
        val padY = 6.dp.toPx()
        val w = size.width - padX * 2
        val h = size.height - padY * 2
        fun pt(i: Int): Offset {
            val x = padX + w * i / (points.size - 1)
            val y = padY + (1f - (points[i] - mn) / range) * h
            return Offset(x, y)
        }
        // 微弱参考中线
        drawLine(
            color = qb.stroke.copy(alpha = 0.7f),
            start = Offset(padX, padY + h * 0.5f),
            end = Offset(padX + w, padY + h * 0.5f),
            strokeWidth = 0.75.dp.toPx(),
        )
        val line = Path().apply {
            val p0 = pt(0)
            moveTo(p0.x, p0.y)
            for (i in 1 until points.size) {
                val p = pt(i)
                lineTo(p.x, p.y)
            }
        }
        if (fill) {
            val area = Path().apply {
                addPath(line)
                lineTo(pt(points.size - 1).x, size.height)
                lineTo(pt(0).x, size.height)
                close()
            }
            drawPath(
                area,
                Brush.verticalGradient(
                    listOf(color.copy(alpha = 0.24f), Color.Transparent),
                ),
            )
        }
        drawPath(
            line,
            color,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val last = pt(points.size - 1)
        drawCircle(color = color.copy(alpha = 0.24f), radius = 6.dp.toPx(), center = last)
        drawCircle(color = color, radius = 3.dp.toPx(), center = last)
    }
}

// ── 按钮与开关 ──────────────────────────────────────────────────────────────

/** 主按钮：浅色墨黑 / 深色冰青，带按压弹簧微缩与触觉反馈。 */
@Composable
fun QBPrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    onClick: () -> Unit,
) {
    val qb = LocalQBColors.current
    val shape = RoundedCornerShape(QB.Radius.button)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(if (enabled) qb.btn else qb.tile)
            .qbPressable(enabled = enabled, haptic = true, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) qb.btnInk else qb.muted,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** 次按钮：内嵌层底 + 细描边 + 主字色。 */
@Composable
fun QBSecondaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 46.dp,
    onClick: () -> Unit,
) {
    val qb = LocalQBColors.current
    val shape = RoundedCornerShape(QB.Radius.button)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(qb.tile)
            .border(1.dp, qb.stroke, shape)
            .qbPressable(enabled = enabled, haptic = true, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) qb.ink else qb.muted,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** 危险按钮：红软底 + 红描边 + 红字。 */
@Composable
fun QBDangerButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 46.dp,
    onClick: () -> Unit,
) {
    val qb = LocalQBColors.current
    val shape = RoundedCornerShape(QB.Radius.button)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(qb.errSoft)
            .border(1.dp, qb.err.copy(alpha = 0.25f), shape)
            .qbPressable(enabled = enabled, haptic = true, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) qb.err else qb.muted,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** 轨道分段控制：统一槽底 + 浮起选中滑块，贴合 iOS / 原生精密仪表质感。 */
@Composable
fun QBSegmented(
    options: List<String>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()
    val outerShape = RoundedCornerShape(13.dp)
    val itemShape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(qb.tile)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEachIndexed { i, label ->
            val selected = i == selectedIndex
            val bgColor by animateColorAsState(
                targetValue = when {
                    selected && qb.isDark -> qb.btn
                    selected -> qb.surface
                    else -> Color.Transparent
                },
                animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                label = "segBg",
            )
            val txtColor by animateColorAsState(
                targetValue = when {
                    selected && qb.isDark -> qb.btnInk
                    selected -> qb.ink
                    else -> qb.muted
                },
                animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                label = "segTxt",
            )
            val shadowMod = if (selected && !qb.isDark) {
                Modifier.shadow(2.dp, itemShape, ambientColor = qb.glassShadow, spotColor = qb.glassShadow)
            } else {
                Modifier
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .then(shadowMod)
                    .clip(itemShape)
                    .background(bgColor)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = txtColor,
                    fontSize = QB.Type.caption,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        }
    }
}

/** 通用滑动开关：用于设置页动效开关与小组件绑定页自动轮换。 */
@Composable
fun QBToggle(
    checked: Boolean,
    modifier: Modifier = Modifier,
    onChange: (Boolean) -> Unit,
) {
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()
    val knob by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = if (reduced) snap() else QBMotion.springSnappy(),
        label = "qbToggleKnob",
    )
    Box(
        modifier = modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (checked) qb.btn else qb.tile)
            .border(
                width = if (checked) 0.dp else 1.dp,
                color = if (checked) Color.Transparent else qb.stroke,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable { onChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset { IntOffset(knob.roundToPx(), 0) }
                .padding(2.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(if (checked && qb.isDark) qb.btnInk else Color.White),
        )
    }
}

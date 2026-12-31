package com.glmquota.widget.ui.home

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.R
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.QuotaWasteAdvisor
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.components.QBBrandBadge
import com.glmquota.widget.ui.components.QBElevatedCard
import com.glmquota.widget.ui.components.QBIcon
import com.glmquota.widget.ui.components.QBIconButton
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.qbPressable
import com.glmquota.widget.ui.rememberReducedMotion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ── 顶栏 ────────────────────────────────────────────────────────────────────

@Composable
internal fun HomeHeader(
    total: Int,
    attention: Int,
    running: Boolean,
    fails: Int,
    refreshing: Boolean,
    reduced: Boolean,
    onAdd: () -> Unit,
    onRefresh: () -> Unit,
    onSettings: () -> Unit,
    customSubtitle: String? = null,
) {
    val qb = LocalQBColors.current
    val dateText = remember {
        SimpleDateFormat("M月d日 · EEE", Locale.CHINESE).format(Date())
    }
    val dotColor by animateColorAsState(
        targetValue = when {
            running -> qb.brand
            fails > 0 -> qb.err
            attention > 0 -> qb.warn
            else -> qb.success
        },
        animationSpec = if (reduced) snap() else tween(QBMotion.FAST),
        label = "syncDot",
    )
    val syncLabel = when {
        running -> stringResource(R.string.home_sync_running)
        fails > 0 -> stringResource(R.string.home_sync_fail, fails)
        else -> stringResource(R.string.home_sync_ok)
    }

    val spin = remember { Animatable(0f) }
    LaunchedEffect(refreshing, reduced) {
        if (reduced) {
            spin.snapTo(0f)
        } else if (refreshing) {
            while (true) {
                spin.animateTo(
                    targetValue = spin.value + 360f,
                    animationSpec = tween(850, easing = LinearEasing),
                )
            }
        } else if (spin.value % 360f != 0f) {
            val nextFull = (kotlin.math.ceil((spin.value / 360f).toDouble()).toFloat()) * 360f
            spin.animateTo(
                targetValue = nextFull,
                animationSpec = tween(360, easing = QBMotion.EaseOutExpo),
            )
            spin.snapTo(0f)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.app_name),
                color = qb.ink,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBIconButton(
                    icon = R.drawable.ic_qb_add,
                    onClick = onAdd,
                    tint = qb.chipSelectedInk,
                    containerColor = qb.chipSelectedBg,
                    borderColor = qb.chipSelectedBorder,
                    contentDescription = stringResource(R.string.action_add_monitor),
                    modifier = Modifier.testTag("home_add_button"),
                )
                QBIconButton(
                    icon = R.drawable.ic_qb_refresh,
                    onClick = onRefresh,
                    enabled = !refreshing,
                    modifier = Modifier
                        .testTag("home_refresh_button")
                        .rotate(spin.value % 360f),
                    contentDescription = stringResource(R.string.action_refresh),
                )
                QBIconButton(
                    icon = R.drawable.ic_qb_settings,
                    onClick = onSettings,
                    contentDescription = stringResource(R.string.action_settings),
                    modifier = Modifier.testTag("home_settings_button"),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                customSubtitle ?: if (total > 0) "$dateText · $total 个监控" else dateText,
                color = qb.muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (attention > 0) {
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(qb.warnSoft)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        "$attention 项需留意",
                        color = qb.warn,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (qb.isDark) qb.tile else qb.surface)
                    .border(1.dp, qb.stroke, RoundedCornerShape(50))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                Spacer(Modifier.width(5.dp))
                Text(
                    syncLabel,
                    color = qb.secondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

// ── 「别浪费」防过期额度提示卡 ───────────────────────────────────────────────

@Composable
internal fun WasteAdvisorCard(
    items: List<QuotaWasteAdvisor.ExpiringQuota>,
    onJumpToMonitor: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val qb = LocalQBColors.current
    val accent = Color(0xFF8B5CF6)
    val bg = if (qb.isDark) Color(0xFF1D1833) else Color(0xFFFAF7FF)
    val border = accent.copy(alpha = if (qb.isDark) 0.36f else 0.34f)
    val shape = RoundedCornerShape(16.dp)
    val top = items.first()
    val shadowMod = if (!qb.isDark) {
        Modifier.shadow(
            elevation = 5.dp,
            shape = shape,
            ambientColor = accent.copy(alpha = 0.22f),
            spotColor = accent.copy(alpha = 0.22f),
        )
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(shadowMod)
            .testTag("waste_advisor_card")
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .qbPressable(haptic = true) { onJumpToMonitor(top.monitorId) }
            .padding(horizontal = 13.dp, vertical = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(accent.copy(alpha = if (qb.isDark) 0.28f else 0.14f))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    "别浪费 · 优先用",
                    color = if (qb.isDark) Color(0xFFC4B5FD) else Color(0xFF6D28D9),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(8.dp))
            QBBrandBadge(top.sourceId, size = 18.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                top.monitorName,
                color = qb.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                "剩 ${top.remainingPctInt}%",
                style = QB.Type.numeric(13.sp),
                color = if (qb.isDark) Color(0xFFC4B5FD) else Color(0xFF6D28D9),
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                QuotaWasteAdvisor.detailLine(top),
                color = qb.secondary,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (items.size > 1) {
                Spacer(Modifier.width(6.dp))
                Text(
                    "+${items.size - 1} 项",
                    color = qb.muted,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

// ── 悬浮毛玻璃底部导航栏 ────────────────────────────────────────────────────

@Composable
internal fun FrostedBottomNavBar(
    activeTab: Int,
    aiCount: Int,
    serverCount: Int,
    aiAlert: Boolean,
    serverAlert: Boolean,
    focusActive: Boolean,
    focusBadge: String?,
    briefingUnread: Boolean = false,
    reduced: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val qb = LocalQBColors.current
    val shape = CircleShape
    val glassBg = Brush.verticalGradient(
        listOf(
            qb.surfaceElevated.copy(alpha = if (qb.isDark) 0.80f else 0.95f),
            (if (qb.isDark) qb.surface else qb.tile).copy(alpha = if (qb.isDark) 0.68f else 0.90f),
        ),
    )
    val rimBrush = Brush.verticalGradient(listOf(qb.glassTop, qb.glassBottom))

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .shadow(
                elevation = if (qb.isDark) 18.dp else 18.dp,
                shape = shape,
                ambientColor = qb.glassShadow,
                spotColor = qb.glassShadow,
            )
            .clip(shape),
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(glassBg)
                .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(18.dp) else Modifier),
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (qb.isDark) 0.08f else 0.56f),
                            Color.Transparent,
                        ),
                    ),
                )
                .border(if (qb.isDark) 1.dp else 1.2.dp, rimBrush, shape),
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp),
        ) {
            val clampedTab = activeTab.coerceIn(0, 2)
            val tabWidth = maxWidth / 3
            val indicatorOffset by animateDpAsState(
                targetValue = tabWidth * clampedTab,
                animationSpec = if (reduced) snap() else QBMotion.springSnappy(),
                label = "navPillOffset",
            )

            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(tabWidth)
                    .fillMaxHeight()
                    .then(
                        if (!qb.isDark) {
                            Modifier.shadow(
                                elevation = 3.dp,
                                shape = CircleShape,
                                ambientColor = qb.brand.copy(alpha = 0.22f),
                                spotColor = qb.brand.copy(alpha = 0.22f),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clip(CircleShape)
                    .background(qb.chipSelectedBg.copy(alpha = if (qb.isDark) 0.92f else 0.98f))
                    .border(if (qb.isDark) 1.dp else 1.2.dp, qb.chipSelectedBorder, CircleShape),
            )

            Row(modifier = Modifier.fillMaxSize()) {
                BottomNavItem(
                    label = if (aiCount > 0) "订阅·$aiCount" else "订阅",
                    iconRes = R.drawable.ic_source_glm,
                    selected = clampedTab == 0,
                    dotColor = if (aiAlert) qb.err else null,
                    reduced = reduced,
                    onClick = { onSelect(0) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("nav_tab_ai"),
                )
                BottomNavItem(
                    label = if (serverCount > 0) "服务器·$serverCount" else "服务器",
                    iconRes = R.drawable.ic_source_server,
                    selected = clampedTab == 1,
                    dotColor = if (serverAlert) qb.err else null,
                    reduced = reduced,
                    onClick = { onSelect(1) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("nav_tab_server"),
                )
                BottomNavItem(
                    label = focusBadge ?: "日常",
                    iconRes = R.drawable.ic_qb_daily,
                    selected = clampedTab == 2,
                    dotColor = when {
                        focusActive -> Color(0xFF06B6D4)
                        briefingUnread -> Color(0xFF8B5CF6)
                        else -> null
                    },
                    reduced = reduced,
                    onClick = { onSelect(2) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("nav_tab_focus"),
                )
            }
        }
    }
}

@Composable
private fun BottomNavItem(
    label: String,
    iconRes: Int,
    selected: Boolean,
    dotColor: Color?,
    reduced: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val qb = LocalQBColors.current
    val tint by animateColorAsState(
        targetValue = if (selected) qb.chipSelectedInk else if (qb.isDark) qb.muted else qb.secondary,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "navTint",
    )
    val scale by animateFloatAsState(
        targetValue = if (selected && !reduced) 1.04f else 1f,
        animationSpec = if (reduced) snap() else QBMotion.springSnappy(),
        label = "navScale",
    )
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .scale(scale)
            .padding(horizontal = 4.dp),
    ) {
        Box {
            QBIcon(id = iconRes, tint = tint, size = 16.dp)
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-2).dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
        }
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ── 空态卡 · 胶囊切换 · 标题 · 指示点 ────────────────────────────────────────

@Composable
internal fun EmptyHomeCard(onAdd: () -> Unit) {
    val qb = LocalQBColors.current
    QBElevatedCard(glowColor = qb.brand) {
        Text(
            "开始追踪你的 AI 平台余量",
            color = qb.ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(QB.Space.s2))
        Text(
            stringResource(R.string.home_empty),
            color = qb.muted,
            fontSize = QB.Type.body,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(QB.Space.s4))
        QBPrimaryButton(stringResource(R.string.action_add_monitor), onClick = onAdd)
    }
}

@Composable
internal fun EmptyServerCard(onAdd: () -> Unit) {
    val qb = LocalQBColors.current
    QBSectionCard {
        Text("暂无服务器或云账户", color = qb.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            "添加阿里云 / AWS 云账户查看赠金到期与实例状态，或部署极轻量纯 Python 探针实时监控内存、CPU 与磁盘。",
            color = qb.muted,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        Spacer(Modifier.height(QB.Space.s4))
        QBPrimaryButton(text = "+ 添加服务器 / 云账户", onClick = onAdd)
    }
}

@Composable
internal fun SwitchChips(
    rows: List<MonitorRepository.HomeRow>,
    selectedId: String,
    listState: LazyListState,
    onPick: (String) -> Unit,
) {
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = QB.Space.s5),
        horizontalArrangement = Arrangement.spacedBy(QB.Space.s2),
    ) {
        itemsIndexed(rows, key = { _, it -> it.instance.id }) { _, row ->
            val selected = row.instance.id == selectedId
            val shape = RoundedCornerShape(50)
            val bgColor by animateColorAsState(
                targetValue = if (selected) qb.chipSelectedBg else qb.surface,
                animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                label = "chipBg",
            )
            val borderColor by animateColorAsState(
                targetValue = if (selected) qb.chipSelectedBorder else qb.stroke,
                animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                label = "chipBorder",
            )
            val textColor by animateColorAsState(
                targetValue = if (selected) qb.chipSelectedInk else qb.secondary,
                animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                label = "chipText",
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .then(
                        if (!qb.isDark) {
                            Modifier.shadow(
                                elevation = if (selected) 4.dp else 2.dp,
                                shape = shape,
                                ambientColor = qb.glassShadow,
                                spotColor = qb.glassShadow,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clip(shape)
                    .background(bgColor)
                    .border(width = if (selected) 1.2.dp else 1.dp, color = borderColor, shape = shape)
                    .qbPressable(haptic = true) { onPick(row.instance.id) }
                    .padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            ) {
                QBBrandBadge(row.instance.sourceId, size = 20.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    row.instance.name,
                    color = textColor,
                    fontSize = QB.Type.caption,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun SectionTitle(text: String, count: Int) {
    val qb = LocalQBColors.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text,
            color = qb.ink,
            fontSize = QB.Type.section,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp,
        )
        Spacer(Modifier.width(QB.Space.s2))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(qb.tile)
                .padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            Text(
                "$count",
                style = QB.Type.numeric(11.sp),
                color = qb.muted,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.weight(1f))
        Text("点击查看详情", color = qb.caption, fontSize = 11.sp)
    }
}

@Composable
internal fun PagerDots(count: Int, current: Int, reduced: Boolean) {
    val qb = LocalQBColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val active = i == current
            val w by animateDpAsState(
                targetValue = if (active) 16.dp else 5.dp,
                animationSpec = if (reduced) snap() else QBMotion.springSnappy(),
                label = "pagerDotW",
            )
            val color by animateColorAsState(
                targetValue = if (active) qb.btn else qb.caption.copy(alpha = 0.45f),
                animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                label = "pagerDotC",
            )
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .width(w)
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color),
            )
        }
    }
}

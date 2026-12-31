package com.glmquota.widget.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.glmquota.widget.QuotaFormat
import com.glmquota.widget.R
import com.glmquota.widget.data.BriefingItem
import com.glmquota.widget.data.BriefingState
import com.glmquota.widget.data.FeedCategory
import com.glmquota.widget.data.FeedParser
import com.glmquota.widget.data.FeedSource
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.components.QBElevatedCard
import com.glmquota.widget.ui.components.QBIcon
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSecondaryButton
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.qbPressable
import com.glmquota.widget.ui.qbEnterReveal

/** Tab 3「日常」顶部二段切换（官方早报 / 专注陪跑，早报默认置左）。 */
@Composable
internal fun WorkspaceModeSwitcher(
    mode: Int,
    focusRunning: Boolean,
    unreadCount: Int,
    reduced: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val qb = LocalQBColors.current
    val shape = RoundedCornerShape(16.dp)
    val shadowMod = if (!qb.isDark) {
        Modifier.shadow(
            elevation = 5.dp,
            shape = shape,
            ambientColor = qb.glassShadow,
            spotColor = qb.glassShadow,
        )
    } else {
        Modifier
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .then(shadowMod)
            .clip(shape)
            .background(qb.surface)
            .border(1.dp, qb.stroke, shape)
            .padding(4.dp),
    ) {
        WorkspaceModePill(
            label = "官方早报",
            selected = mode == 0,
            badgeText = if (unreadCount > 0) "$unreadCount" else null,
            badgeColor = Color(0xFF8B5CF6),
            reduced = reduced,
            onClick = { onSelect(0) },
            modifier = Modifier
                .weight(1f)
                .testTag("workspace_mode_briefing"),
        )
        WorkspaceModePill(
            label = if (focusRunning) "专注陪跑 · 进行中" else "专注陪跑",
            selected = mode == 1,
            badgeText = null,
            badgeColor = Color(0xFF06B6D4),
            reduced = reduced,
            onClick = { onSelect(1) },
            modifier = Modifier
                .weight(1f)
                .testTag("workspace_mode_focus"),
        )
    }
}

@Composable
private fun WorkspaceModePill(
    label: String,
    selected: Boolean,
    badgeText: String?,
    badgeColor: Color,
    reduced: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val qb = LocalQBColors.current
    val shape = RoundedCornerShape(12.dp)
    val bg by animateColorAsState(
        targetValue = if (selected) qb.chipSelectedBg else Color.Transparent,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "wsBg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) qb.chipSelectedBorder else Color.Transparent,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "wsBorder",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) qb.chipSelectedInk else qb.muted,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "wsFg",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .qbPressable(haptic = true, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
        if (badgeText != null) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(badgeColor.copy(alpha = if (qb.isDark) 0.28f else 0.16f))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                Text(
                    text = badgeText,
                    style = QB.Type.numeric(10.5.sp),
                    color = if (qb.isDark) Color(0xFFDDD6FE) else badgeColor,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

private enum class BriefingFilter(val label: String) {
    ALL("全部"),
    UNREAD("未读"),
    AI("AI 官方"),
    RELEASES("发版追更"),
    TECH("极客社区"),
    SAVED("收藏"),
}

/**
 * 官方直连早报页（RSS 2.0 / Atom / GitHub Releases）：
 * 零算法、零登录、单源容错缓存，支持按分类筛选、收藏与添加任意 RSS 或 `owner/repo`。
 */
@Composable
internal fun BriefingTabContent(
    state: BriefingState,
    reduced: Boolean,
    onRefresh: () -> Unit,
    onOpenItem: (BriefingItem) -> Unit,
    onToggleSave: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onToggleSource: (String, Boolean) -> Unit,
    onAddCustomSource: (urlOrRepo: String, name: String, category: FeedCategory) -> Unit,
    onRemoveCustomSource: (String) -> Unit,
) {
    val qb = LocalQBColors.current
    var filter by remember { mutableStateOf(BriefingFilter.ALL) }
    var showSourcesDialog by remember { mutableStateOf(false) }

    val enabledCount = remember(state.sources) { state.sources.count { it.enabled } }
    val filteredItems = remember(state.items, state.readIds, state.savedIds, filter) {
        when (filter) {
            BriefingFilter.ALL -> state.items
            BriefingFilter.UNREAD -> state.items.filter { it.id !in state.readIds }
            BriefingFilter.AI -> state.items.filter { it.category == FeedCategory.AI }
            BriefingFilter.RELEASES -> state.items.filter { it.category == FeedCategory.RELEASES }
            BriefingFilter.TECH -> state.items.filter { it.category == FeedCategory.TECH }
            BriefingFilter.SAVED -> state.items.filter { it.id in state.savedIds }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = QB.Space.s5),
    ) {
        Spacer(Modifier.height(QB.Space.s3))

        // ── 顶部控制条（状态 + 刷新 / 全部已读 / 订阅源管理） ───────
        QBElevatedCard(
            glowColor = Color(0xFF8B5CF6),
            refreshing = state.refreshing,
            flashKey = state.items.size,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "官方直连早报",
                        color = qb.ink,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    val sub = when {
                        state.refreshing -> "正在并发拉取 $enabledCount 个官方源…"
                        state.lastFetchedAt > 0L ->
                            "已启 $enabledCount 源 · 未读 ${state.unreadCount} 条 · ${QuotaFormat.clock(state.lastFetchedAt)}"
                        else -> "已启 $enabledCount 个官方 RSS / Releases 源"
                    }
                    Text(
                        text = sub,
                        color = qb.muted,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                BriefingActionPill(
                    label = "订阅源",
                    highlighted = true,
                    onClick = { showSourcesDialog = true },
                    modifier = Modifier.testTag("briefing_sources_button"),
                )
            }

            Spacer(Modifier.height(QB.Space.s3))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BriefingActionPill(
                    label = if (state.refreshing) "拉取中…" else "立即拉取",
                    highlighted = false,
                    enabled = !state.refreshing,
                    onClick = onRefresh,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("briefing_refresh_button"),
                )
                BriefingActionPill(
                    label = if (state.unreadCount > 0) "全部已读 (${state.unreadCount})" else "已全部阅读",
                    highlighted = false,
                    enabled = state.unreadCount > 0,
                    onClick = onMarkAllRead,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("briefing_mark_all_read"),
                )
            }
        }

        Spacer(Modifier.height(QB.Space.s3))

        // ── 分类筛选胶囊 ─────────────────────────────────────────
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 4.dp),
        ) {
            items(BriefingFilter.entries) { f ->
                val countSuffix = when (f) {
                    BriefingFilter.UNREAD -> if (state.unreadCount > 0) " ${state.unreadCount}" else ""
                    BriefingFilter.SAVED -> if (state.savedIds.isNotEmpty()) " ${state.savedIds.size}" else ""
                    else -> ""
                }
                val selected = filter == f
                val shape = RoundedCornerShape(50)
                val bg by animateColorAsState(
                    targetValue = if (selected) qb.chipSelectedBg else qb.surface,
                    animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                    label = "bfBg",
                )
                val border by animateColorAsState(
                    targetValue = if (selected) qb.chipSelectedBorder else qb.stroke,
                    animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                    label = "bfBorder",
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) qb.chipSelectedInk else qb.secondary,
                    animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                    label = "bfFg",
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(shape)
                        .background(bg)
                        .border(1.dp, border, shape)
                        .qbPressable(haptic = true) { filter = f }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = f.label + countSuffix,
                        color = fg,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(Modifier.height(QB.Space.s3))

        // ── 文章流或空态 ─────────────────────────────────────────
        if (filteredItems.isEmpty()) {
            QBSectionCard {
                Text(
                    text = when {
                        state.refreshing -> "正在拉取官方订阅源…"
                        state.items.isEmpty() -> "还没有早报缓存"
                        filter == BriefingFilter.UNREAD -> "太棒了，当前全部已读 ✨"
                        filter == BriefingFilter.SAVED -> "还没有收藏的文章"
                        else -> "该分类暂无最新动态"
                    },
                    color = qb.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (state.items.isEmpty()) {
                        "已预置 OpenAI、DeepMind、Hugging Face、Claude Code / Ollama 发版与阮一峰周刊等官方源，点击下方立即拉取。"
                    } else {
                        "可以点上方「订阅源」开启更多官方源，或粘贴任意 RSS / GitHub 仓库（如 owner/repo）。"
                    },
                    color = qb.muted,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                )
                if (state.items.isEmpty() && !state.refreshing) {
                    Spacer(Modifier.height(QB.Space.s3))
                    QBPrimaryButton(text = "立即拉取官方早报", onClick = onRefresh)
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                filteredItems.forEachIndexed { idx, item ->
                    val isRead = item.id in state.readIds
                    val isSaved = item.id in state.savedIds
                    Box(Modifier.qbEnterReveal(index = idx.coerceAtMost(5), reduced = reduced)) {
                        BriefingArticleCard(
                            item = item,
                            isRead = isRead,
                            isSaved = isSaved,
                            onOpen = { onOpenItem(item) },
                            onToggleSave = { onToggleSave(item.id) },
                        )
                    }
                }
            }
        }
    }

    if (showSourcesDialog) {
        BriefingSourcesDialog(
            sources = state.sources,
            errors = state.sourceErrors,
            onDismiss = { showSourcesDialog = false },
            onToggle = onToggleSource,
            onAdd = { raw, name, cat ->
                onAddCustomSource(raw, name, cat)
            },
            onRemove = onRemoveCustomSource,
            onRefreshNow = {
                showSourcesDialog = false
                onRefresh()
            },
        )
    }
}

@Composable
private fun BriefingActionPill(
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val qb = LocalQBColors.current
    val shape = RoundedCornerShape(11.dp)
    val bg = when {
        highlighted -> qb.brandSoft
        else -> qb.tile
    }
    val border = when {
        highlighted -> qb.brand.copy(alpha = 0.30f)
        else -> qb.stroke
    }
    val fg = when {
        !enabled -> qb.muted.copy(alpha = 0.6f)
        highlighted -> qb.brand
        else -> qb.ink
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .qbPressable(enabled = enabled, haptic = true, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

private fun categoryAccent(cat: FeedCategory): Color = when (cat) {
    FeedCategory.AI -> Color(0xFF8B5CF6)
    FeedCategory.RELEASES -> Color(0xFF06B6D4)
    FeedCategory.TECH -> Color(0xFF10B981)
}

@Composable
private fun BriefingArticleCard(
    item: BriefingItem,
    isRead: Boolean,
    isSaved: Boolean,
    onOpen: () -> Unit,
    onToggleSave: () -> Unit,
) {
    val qb = LocalQBColors.current
    val accent = categoryAccent(item.category)
    val shape = RoundedCornerShape(16.dp)
    val timeText = remember(item.publishedAt) { FeedParser.relativeTime(item.publishedAt) }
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(shadowMod)
            .clip(shape)
            .background(qb.surface)
            .border(
                width = 1.dp,
                color = if (!isRead) accent.copy(alpha = if (qb.isDark) 0.30f else 0.30f) else qb.stroke,
                shape = shape,
            )
            .qbPressable(haptic = true, onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (!isRead) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Spacer(Modifier.width(6.dp))
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(accent.copy(alpha = if (qb.isDark) 0.20f else 0.12f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = item.sourceName,
                    color = accent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = timeText,
                color = qb.muted,
                fontSize = 11.sp,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleSave,
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (isSaved) "★ 已藏" else "☆ 收藏",
                    color = if (isSaved) Color(0xFFF59E0B) else qb.muted,
                    fontSize = 11.sp,
                    fontWeight = if (isSaved) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = item.title,
            color = if (isRead) qb.secondary else qb.ink,
            fontSize = 14.5.sp,
            fontWeight = if (isRead) FontWeight.Medium else FontWeight.SemiBold,
            lineHeight = 20.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        if (item.summary.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = item.summary,
                color = qb.muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 专注休息时显示的紧凑早报入口条。 */
@Composable
internal fun BriefingRestTeaserCard(
    item: BriefingItem,
    unreadCount: Int,
    onJumpToBriefing: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val qb = LocalQBColors.current
    val accent = Color(0xFF8B5CF6)
    val shape = RoundedCornerShape(16.dp)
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
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .then(shadowMod)
            .clip(shape)
            .background(qb.surface)
            .border(1.dp, accent.copy(alpha = if (qb.isDark) 0.30f else 0.30f), shape)
            .qbPressable(haptic = true, onClick = onJumpToBriefing)
            .padding(horizontal = 13.dp, vertical = 11.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(accent.copy(alpha = if (qb.isDark) 0.22f else 0.13f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "休息刷早报 · $unreadCount 未读",
                        color = accent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = item.sourceName,
                    color = qb.muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(5.dp))
            Text(
                text = item.title,
                color = qb.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        QBIcon(id = R.drawable.ic_qb_chevron_right, tint = qb.muted, size = 16.dp)
    }
}

@Composable
private fun BriefingSourcesDialog(
    sources: List<FeedSource>,
    errors: Map<String, String>,
    onDismiss: () -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onAdd: (urlOrRepo: String, name: String, category: FeedCategory) -> Unit,
    onRemove: (String) -> Unit,
    onRefreshNow: () -> Unit,
) {
    val qb = LocalQBColors.current
    var urlInput by remember { mutableStateOf("") }
    var nameInput by remember { mutableStateOf("") }
    var selectedCat by remember { mutableStateOf(FeedCategory.AI) }
    val shape = RoundedCornerShape(22.dp)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(qb.surfaceElevated)
                .border(1.dp, qb.stroke, shape)
                .padding(18.dp),
        ) {
            Text("官方订阅源管理", color = qb.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "内置官方 RSS / Atom 与 GitHub Releases，支持粘贴任意 RSS 链接或输入 owner/repo 追更发版。",
                color = qb.muted,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(12.dp))

            // ── 添加自定义源 ────────────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(qb.tile)
                    .padding(10.dp),
            ) {
                DialogTextInput(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = "RSS/Atom URL 或 GitHub owner/repo",
                )
                Spacer(Modifier.height(8.dp))
                DialogTextInput(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    placeholder = "显示名称（可留空自动识别）",
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FeedCategory.entries.forEach { cat ->
                        val active = selectedCat == cat
                        val pillShape = RoundedCornerShape(10.dp)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(pillShape)
                                .background(if (active) qb.chipSelectedBg else qb.surface)
                                .border(1.dp, if (active) qb.chipSelectedBorder else qb.stroke, pillShape)
                                .qbPressable(haptic = true) { selectedCat = cat }
                                .padding(vertical = 6.dp),
                        ) {
                            Text(
                                text = cat.label,
                                color = if (active) qb.chipSelectedInk else qb.muted,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                QBSecondaryButton(
                    text = "+ 添加订阅源",
                    enabled = urlInput.isNotBlank(),
                    onClick = {
                        onAdd(urlInput, nameInput, selectedCat)
                        urlInput = ""
                        nameInput = ""
                    },
                )
            }

            Spacer(Modifier.height(12.dp))

            // ── 已有源列表 ──────────────────────────────────────
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                sources.forEach { src ->
                    val err = errors[src.id]
                    val accent = categoryAccent(src.category)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(qb.tile)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = src.name,
                                    color = qb.ink,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = src.category.label,
                                    color = accent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Text(
                                text = if (err != null) "上次拉取异常：$err" else src.url.removePrefix("https://"),
                                color = if (err != null) qb.warn else qb.muted,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!src.builtin) {
                            Spacer(Modifier.width(6.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .qbPressable(haptic = true) { onRemove(src.id) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            ) {
                                Text("删", color = qb.err, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (src.enabled) accent.copy(alpha = if (qb.isDark) 0.25f else 0.15f) else qb.surface)
                                .border(1.dp, if (src.enabled) accent.copy(alpha = 0.5f) else qb.stroke, RoundedCornerShape(10.dp))
                                .qbPressable(haptic = true) { onToggle(src.id, !src.enabled) }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = if (src.enabled) "已开" else "已关",
                                color = if (src.enabled) accent else qb.muted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QBSecondaryButton(text = "关闭", onClick = onDismiss, modifier = Modifier.weight(1f))
                QBPrimaryButton(text = "保存并拉取", onClick = onRefreshNow, modifier = Modifier.weight(1.2f))
            }
        }
    }
}

@Composable
private fun DialogTextInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    val qb = LocalQBColors.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(qb.surface)
            .border(1.dp, qb.stroke, shape)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = qb.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = qb.ink, fontSize = 12.5.sp),
            cursorBrush = SolidColor(qb.brand),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

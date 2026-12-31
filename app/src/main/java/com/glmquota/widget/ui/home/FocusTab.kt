package com.glmquota.widget.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.data.AmbientSound
import com.glmquota.widget.data.BriefingItem
import com.glmquota.widget.data.FocusMath
import com.glmquota.widget.data.FocusPhase
import com.glmquota.widget.data.FocusState
import com.glmquota.widget.data.QuotaWasteAdvisor
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.components.MascotMood
import com.glmquota.widget.ui.components.QBElevatedCard
import com.glmquota.widget.ui.components.QBFluidLevel
import com.glmquota.widget.ui.components.QBMascotAvatar
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSecondaryButton
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.QBStatTile
import com.glmquota.widget.ui.components.mascotAccentFor
import com.glmquota.widget.ui.components.qbPressable
import com.glmquota.widget.ui.qbEnterReveal
import com.glmquota.widget.ui.rememberFluidSensorState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 首页第 3 Tab「专注 · 小 Q 陪跑」：
 *  - 液态沙漏主卡：陀螺仪晃动液面随倒计时排空 + 戴耳机小 Q 互动陪跑 + 一键切横屏专注副屏；
 *  - 节奏与主题预设：写代码/调试/读文档等标签 + 15/25/45/60 分专注与 5/10/15 分短休；
 *  - 纯本地零联网白噪音（细雨 / 机房 / 溪流 / 静音）；
 *  - 今日统计与近 7 天专注节拍柱状图 + 休息时顺带提醒快过期额度。
 */
@Composable
internal fun FocusTabContent(
    state: FocusState,
    nowMs: Long,
    reduced: Boolean,
    topExpiring: QuotaWasteAdvisor.ExpiringQuota?,
    latestUnreadBriefing: BriefingItem? = null,
    unreadBriefingCount: Int = 0,
    onToggleStartPause: () -> Unit,
    onReset: () -> Unit,
    onExtend5Min: () -> Unit,
    onSkipPhase: () -> Unit,
    onSelectFocusMin: (Int) -> Unit,
    onSelectBreakMin: (Int) -> Unit,
    onSelectTag: (String) -> Unit,
    onSelectSound: (AmbientSound) -> Unit,
    onOpenFocusStandBy: () -> Unit,
    onJumpToExpiring: (String) -> Unit,
    onOpenBriefing: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = QB.Space.s5),
    ) {
        Spacer(Modifier.height(QB.Space.s3))

        // ── 1. 液态沙漏主卡 ──────────────────────────────────────
        Box(Modifier.qbEnterReveal(index = 0, reduced = reduced)) {
            FocusHeroCard(
                state = state,
                nowMs = nowMs,
                reduced = reduced,
                onToggleStartPause = onToggleStartPause,
                onReset = onReset,
                onExtend5Min = onExtend5Min,
                onSkipPhase = onSkipPhase,
                onOpenFocusStandBy = onOpenFocusStandBy,
            )
        }

        // 休息或待机时，顺手展示未读官方早报入口与快过期额度建议
        if (latestUnreadBriefing != null && unreadBriefingCount > 0 && state.phase != FocusPhase.FOCUS) {
            Spacer(Modifier.height(QB.Space.s3))
            BriefingRestTeaserCard(
                item = latestUnreadBriefing,
                unreadCount = unreadBriefingCount,
                onJumpToBriefing = onOpenBriefing,
            )
        }

        if (topExpiring != null && state.phase != FocusPhase.FOCUS) {
            Spacer(Modifier.height(QB.Space.s3))
            WasteAdvisorCard(
                items = listOf(topExpiring),
                onJumpToMonitor = onJumpToExpiring,
            )
        }

        Spacer(Modifier.height(QB.Space.s4))

        // ── 2. 专注主题与时长预设 ────────────────────────────────
        Box(Modifier.qbEnterReveal(index = 1, reduced = reduced)) {
            FocusPresetCard(
                state = state,
                reduced = reduced,
                onSelectTag = onSelectTag,
                onSelectFocusMin = onSelectFocusMin,
                onSelectBreakMin = onSelectBreakMin,
            )
        }

        Spacer(Modifier.height(QB.Space.s4))

        // ── 3. 纯本地氛围白噪音 ──────────────────────────────────
        Box(Modifier.qbEnterReveal(index = 2, reduced = reduced)) {
            FocusAmbientCard(
                selected = state.sound,
                runningFocus = state.running && state.phase == FocusPhase.FOCUS,
                reduced = reduced,
                onSelect = onSelectSound,
            )
        }

        Spacer(Modifier.height(QB.Space.s4))

        // ── 4. 今日专注与近 7 天节拍 ─────────────────────────────
        Box(Modifier.qbEnterReveal(index = 3, reduced = reduced)) {
            FocusStatsCard(state = state, reduced = reduced)
        }
    }
}

@Composable
private fun FocusHeroCard(
    state: FocusState,
    nowMs: Long,
    reduced: Boolean,
    onToggleStartPause: () -> Unit,
    onReset: () -> Unit,
    onExtend5Min: () -> Unit,
    onSkipPhase: () -> Unit,
    onOpenFocusStandBy: () -> Unit,
) {
    val qb = LocalQBColors.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val sensor = rememberFluidSensorState(enabled = !reduced)
    val bounce = remember { Animatable(0f) }
    var petHappy by remember { mutableStateOf(false) }

    val remainMs = FocusMath.remainingMs(state, nowMs)
    val liquid = FocusMath.liquidLevel(state, nowMs)
    val isBreak = state.phase == FocusPhase.BREAK
    val isRunningFocus = state.phase == FocusPhase.FOCUS && state.running

    val mascotMood = when {
        petHappy -> MascotMood.HAPPY
        isRunningFocus -> MascotMood.FOCUS
        isBreak -> MascotMood.BREAK
        else -> MascotMood.CHILL
    }
    val glowAccent = mascotAccentFor(mascotMood)
    val tankTone = when {
        isBreak -> QBFluid.healthy
        state.phase == FocusPhase.FOCUS -> QBFluid.Tone(
            start = Color(0xFF06B6D4),
            end = Color(0xFF38BDF8),
            glow = Color(0xFF06B6D4).copy(alpha = 0.28f),
        )
        else -> QBFluid.Tone(
            start = qb.brand,
            end = Color(0xFF38BDF8),
            glow = qb.brand.copy(alpha = 0.24f),
        )
    }

    val phaseText = when {
        isRunningFocus -> "专注陪跑中"
        state.phase == FocusPhase.FOCUS -> "已暂停"
        isBreak && state.running -> "短休充能中"
        isBreak -> "休息待开始"
        else -> "随时开工"
    }
    val subline = when {
        petHappy -> "嘿嘿，充满电继续陪你敲代码 ✨"
        isRunningFocus -> "小 Q 戴耳机陪跑「${state.taskTag}」· 倾斜手机可晃动液面"
        state.phase == FocusPhase.FOCUS -> "已暂停「${state.taskTag}」，点下方按钮继续"
        isBreak && state.running -> "起身喝口水、远眺窗外，稍后继续"
        isBreak -> "刚完成 ${state.lastCompletedFocusMinutes.coerceAtLeast(state.focusMinutes)} 分钟专注，开始休息吧"
        else -> "选个时长点击开始，手机横放桌面可秒变专注副屏"
    }

    QBElevatedCard(
        glowColor = glowAccent,
        refreshing = isRunningFocus,
        flashKey = state.todaySessions,
    ) {
        // 顶行：状态徽章 + 任务名 + 专注副屏入口
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(glowAccent.copy(alpha = if (qb.isDark) 0.22f else 0.14f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = phaseText,
                    color = glowAccent,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = state.taskTag,
                color = qb.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("focus_standby_button")
                    .clip(RoundedCornerShape(10.dp))
                    .background(qb.brandSoft)
                    .border(1.dp, qb.brand.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                    .qbPressable(haptic = true, onClick = onOpenFocusStandBy)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "专注副屏",
                    color = qb.brand,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Spacer(Modifier.height(QB.Space.s3))

        // 液态沙漏主视窗（真实陀螺仪晃动液面 + 戴耳机小 Q + 超大倒计时）
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp),
        ) {
            QBFluidLevel(
                level = liquid,
                tone = tankTone,
                height = 176.dp,
                reduced = reduced,
                refreshing = isRunningFocus,
                modifier = Modifier.fillMaxWidth(),
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            petHappy = true
                            scope.launch {
                                if (!reduced) {
                                    bounce.snapTo(1.25f)
                                    bounce.animateTo(
                                        0f,
                                        spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMedium,
                                        ),
                                    )
                                }
                            }
                            scope.launch {
                                delay(2400L)
                                petHappy = false
                            }
                        },
                ) {
                    QBMascotAvatar(
                        mood = mascotMood,
                        accent = glowAccent,
                        bounce = bounce.value,
                        reduced = reduced,
                        size = 54.dp,
                        sensor = sensor,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = FocusMath.formatClock(remainMs),
                    style = QB.Type.numeric(46.sp),
                    color = qb.ink,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.2).sp,
                )
                Text(
                    text = subline,
                    color = qb.secondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(QB.Space.s4))

        // 控制按钮区
        Row(
            horizontalArrangement = Arrangement.spacedBy(QB.Space.s2),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val primaryLabel = when {
                state.phase == FocusPhase.IDLE -> "开始专注 · ${state.focusMinutes}分"
                state.running -> "暂停"
                isBreak -> "开始休息 · ${state.breakMinutes}分"
                else -> "继续专注"
            }
            QBPrimaryButton(
                text = primaryLabel,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleStartPause()
                },
                modifier = Modifier
                    .weight(1.35f)
                    .testTag("focus_toggle_button"),
            )
            if (state.phase != FocusPhase.IDLE) {
                QBSecondaryButton(
                    text = "+5分",
                    onClick = onExtend5Min,
                    modifier = Modifier
                        .weight(0.65f)
                        .testTag("focus_extend_button"),
                )
            }
        }

        if (state.phase != FocusPhase.IDLE) {
            Spacer(Modifier.height(QB.Space.s2))
            Row(
                horizontalArrangement = Arrangement.spacedBy(QB.Space.s2),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FocusGhostPill(
                    label = if (isBreak) "跳过休息" else "提前休息",
                    onClick = onSkipPhase,
                    modifier = Modifier.weight(1f),
                )
                FocusGhostPill(
                    label = "重置时钟",
                    onClick = onReset,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FocusGhostPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val qb = LocalQBColors.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(qb.tile)
            .border(1.dp, qb.stroke, shape)
            .qbPressable(haptic = true, onClick = onClick)
            .padding(vertical = 10.dp),
    ) {
        Text(
            text = label,
            color = qb.secondary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun FocusPresetCard(
    state: FocusState,
    reduced: Boolean,
    onSelectTag: (String) -> Unit,
    onSelectFocusMin: (Int) -> Unit,
    onSelectBreakMin: (Int) -> Unit,
) {
    val qb = LocalQBColors.current
    QBSectionCard(title = "专注节奏与主题") {
        Text("正在做什么", color = qb.muted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(QB.Space.s2))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 4.dp),
        ) {
            items(FocusMath.DEFAULT_TAGS) { tag ->
                FocusSelectableChip(
                    label = tag,
                    selected = state.taskTag == tag,
                    reduced = reduced,
                    onClick = { onSelectTag(tag) },
                )
            }
        }

        Spacer(Modifier.height(QB.Space.s3))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("专注时长", color = qb.muted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text(
                if (state.phase == FocusPhase.IDLE) "点击即刻生效" else "下一轮生效",
                color = qb.caption,
                fontSize = 11.sp,
            )
        }
        Spacer(Modifier.height(QB.Space.s2))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            FocusMath.FOCUS_PRESETS.forEach { min ->
                FocusSelectableChip(
                    label = "${min}分",
                    selected = state.focusMinutes == min,
                    reduced = reduced,
                    onClick = { onSelectFocusMin(min) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(Modifier.height(QB.Space.s3))
        Text("短休时长", color = qb.muted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(QB.Space.s2))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            FocusMath.BREAK_PRESETS.forEach { min ->
                FocusSelectableChip(
                    label = "${min}分",
                    selected = state.breakMinutes == min,
                    reduced = reduced,
                    onClick = { onSelectBreakMin(min) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FocusSelectableChip(
    label: String,
    selected: Boolean,
    reduced: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val qb = LocalQBColors.current
    val shape = RoundedCornerShape(12.dp)
    val bg by animateColorAsState(
        targetValue = if (selected) qb.chipSelectedBg else qb.tile,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "focusChipBg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) qb.chipSelectedBorder else qb.stroke,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "focusChipBorder",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) qb.chipSelectedInk else qb.secondary,
        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
        label = "focusChipFg",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .qbPressable(haptic = true, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun FocusAmbientCard(
    selected: AmbientSound,
    runningFocus: Boolean,
    reduced: Boolean,
    onSelect: (AmbientSound) -> Unit,
) {
    val qb = LocalQBColors.current
    val accent = Color(0xFF06B6D4)
    QBSectionCard(title = "环境白噪音") {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            AmbientSound.entries.forEach { sound ->
                val active = sound == selected
                val shape = RoundedCornerShape(14.dp)
                val bg by animateColorAsState(
                    targetValue = if (active) accent.copy(alpha = if (qb.isDark) 0.22f else 0.13f) else qb.tile,
                    animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                    label = "ambientBg",
                )
                val border by animateColorAsState(
                    targetValue = if (active) accent.copy(alpha = 0.55f) else qb.stroke,
                    animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                    label = "ambientBorder",
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(shape)
                        .background(bg)
                        .border(1.dp, border, shape)
                        .qbPressable(haptic = true) { onSelect(sound) }
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                ) {
                    Text(
                        text = sound.label,
                        color = if (active) accent else qb.ink,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = sound.subtitle,
                        color = qb.muted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = when {
                selected == AmbientSound.OFF -> "已设为静音，纯视觉液面陪跑"
                runningFocus -> "正在本地实时合成「${selected.label}」· 切后台自动静音"
                else -> "已选「${selected.label}」，开始专注后自动响起（零联网、退后台自动停）"
            },
            color = qb.muted,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun FocusStatsCard(
    state: FocusState,
    reduced: Boolean,
) {
    val qb = LocalQBColors.current
    val accent = Color(0xFF06B6D4)
    QBSectionCard(title = "专注节拍 · 近 7 天") {
        Row(
            horizontalArrangement = Arrangement.spacedBy(QB.Space.s2),
            modifier = Modifier.fillMaxWidth(),
        ) {
            QBStatTile(
                label = "今日完成",
                value = "${state.todaySessions} 轮",
                valueTone = accent,
                modifier = Modifier.weight(1f),
            )
            QBStatTile(
                label = "今日专注",
                value = "${state.todayMinutes} 分",
                modifier = Modifier.weight(1f),
            )
            QBStatTile(
                label = "连续打卡",
                value = "${state.streakDays} 天",
                valueTone = if (state.streakDays > 0) qb.success else qb.ink,
                modifier = Modifier.weight(1f),
            )
        }

        if (state.history7d.isNotEmpty()) {
            Spacer(Modifier.height(QB.Space.s4))
            val maxMin = (state.history7d.maxOfOrNull { it.minutes } ?: 0).coerceAtLeast(25)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp),
            ) {
                state.history7d.forEachIndexed { idx, day ->
                    val isToday = idx == state.history7d.lastIndex
                    val targetFrac = if (day.minutes <= 0) 0.08f else (day.minutes.toFloat() / maxMin.toFloat()).coerceIn(0.16f, 1f)
                    val animFrac by animateFloatAsState(
                        targetValue = targetFrac,
                        animationSpec = if (reduced) snap() else QBMotion.easeStandard(),
                        label = "focusBar$idx",
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Text(
                            text = if (day.minutes > 0) "${day.minutes}" else "",
                            style = QB.Type.numeric(10.sp),
                            color = if (isToday) accent else qb.muted,
                        )
                        Spacer(Modifier.height(3.dp))
                        Box(
                            contentAlignment = Alignment.BottomCenter,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(16.dp)
                                    .fillMaxHeight(animFrac)
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                                    .background(
                                        when {
                                            day.minutes <= 0 -> qb.stroke
                                            isToday -> accent
                                            else -> accent.copy(alpha = 0.50f)
                                        },
                                    ),
                            )
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = day.label,
                            color = if (isToday) qb.ink else qb.muted,
                            fontSize = 11.sp,
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

package com.glmquota.widget

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.data.ConfigBackup
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.RefreshEngine
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.QBState
import com.glmquota.widget.ui.QBTheme
import com.glmquota.widget.ui.QBThemePreset
import com.glmquota.widget.ui.QBThemeState
import com.glmquota.widget.ui.components.QBDangerButton
import com.glmquota.widget.ui.components.QBIcon
import com.glmquota.widget.ui.components.QBInlineNotice
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSecondaryButton
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.QBSegmented
import com.glmquota.widget.ui.components.QBStatusChip
import com.glmquota.widget.ui.components.QBToggle
import com.glmquota.widget.ui.components.QBTopBar

/**
 * 全局设置（v1.36 · Design System v3）：
 *  - 外观主题三档（跟随系统 / 浅色 / 深色）同时联动 App 本体与桌面小组件；
 *  - 顶部内置动态迷你 4×2 玻璃预览卡，实时预览主题与背景不透明度效果；
 *  - 流畅动效滑动开关、JSON 配置导出/导入与历史清理、关于版本信息。
 */
class SettingsActivity : ComponentActivity() {

    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            QBTheme {
                SettingsScreen(
                    resumeTick = resumeTick,
                    onBack = {
                        finish()
                        QBMotion.closeWithTransition(this)
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick += 1
    }
}

@Composable
private fun SettingsScreen(resumeTick: Int, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    val main = remember { Handler(Looper.getMainLooper()) }

    val themeIdx = remember {
        mutableStateOf(
            when (WidgetStyle.theme(ctx)) {
                WidgetStyle.THEME_LIGHT -> 1
                WidgetStyle.THEME_DARK -> 2
                else -> 0
            },
        )
    }
    val opacityIdx = remember {
        mutableStateOf(
            when (WidgetStyle.opacity(ctx)) {
                WidgetStyle.OPACITY_STANDARD -> 1
                WidgetStyle.OPACITY_SOLID -> 2
                else -> 0
            },
        )
    }
    var selectedPreset by remember { mutableStateOf(QBThemePreset.byId(WidgetStyle.preset(ctx))) }
    var refreshing by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var smoothMotion by remember { mutableStateOf(!QBMotion.reduced(ctx)) }
    var luminescenceOn by remember { mutableStateOf(QBMotion.luminescence(ctx)) }
    var alertsEnabled by remember { mutableStateOf(WidgetPrefs.alertsEnabled(ctx)) }
    var quietHoursOn by remember { mutableStateOf(WidgetPrefs.quietHoursEnabled(ctx)) }
    var refreshIntervalIdx by remember {
        mutableIntStateOf(
            when (WidgetPrefs.refreshIntervalMinutes(ctx)) {
                30L -> 1
                60L -> 2
                else -> 0
            },
        )
    }
    var wifiOnlyAuto by remember { mutableStateOf(WidgetPrefs.wifiOnlyAutoRefresh(ctx)) }
    var dataNotice by remember { mutableStateOf<String?>(null) }
    var clearArmed by remember { mutableStateOf(false) }

    val versionName = remember {
        try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        } catch (_: Throwable) {
            ""
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        Thread {
            val msg = try {
                val json = MonitorRepository.exportConfig(ctx)
                val count = MonitorRepository.monitors(ctx).size
                val out = ctx.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("无法写入所选文件")
                out.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                ctx.getString(R.string.settings_data_export_ok, count)
            } catch (_: Throwable) {
                ctx.getString(R.string.settings_data_export_fail)
            }
            main.post { dataNotice = msg }
        }.start()
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        Thread {
            val msg = try {
                val text = ctx.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: throw IllegalArgumentException("无法读取所选文件")
                val outcome = MonitorRepository.importConfig(ctx, ConfigBackup.decode(text))
                ctx.getString(R.string.settings_data_import_ok, outcome.added, outcome.skipped)
            } catch (e: IllegalArgumentException) {
                ctx.getString(R.string.settings_data_import_bad, e.message ?: "")
            } catch (t: Throwable) {
                ctx.getString(R.string.settings_data_import_bad, t.message ?: "")
            }
            main.post { dataNotice = msg }
        }.start()
    }

    val themeOptions = listOf(
        stringResource(R.string.appearance_theme_auto),
        stringResource(R.string.appearance_theme_light),
        stringResource(R.string.appearance_theme_dark),
    )
    val opacityOptions = listOf(
        stringResource(R.string.appearance_opacity_80),
        stringResource(R.string.appearance_opacity_94),
        stringResource(R.string.appearance_opacity_100),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(qb.bg)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = QB.Space.s5),
    ) {
        Spacer(Modifier.height(QB.Space.s4))
        QBTopBar(
            title = stringResource(R.string.settings_title),
            subtitle = stringResource(R.string.settings_subtitle_v12),
            onBack = onBack,
        )
        Spacer(Modifier.height(QB.Space.s4))

        // ── 外观与小组件玻璃预览 ────────────────────────────────────
        QBSectionCard(title = "应用与小组件外观") {
            WidgetGlassPreview(
                themeIndex = themeIdx.value,
                opacityIndex = opacityIdx.value,
                preset = selectedPreset,
            )
            Spacer(Modifier.height(QB.Space.s4))
            Text("主题色系预设", color = qb.secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(QB.Space.s2))
            ThemePresetPicker(selected = selectedPreset) { next ->
                if (next != selectedPreset) {
                    selectedPreset = next
                    WidgetStyle.setPreset(ctx, next.id)
                    QBThemeState.notifyChanged()
                    WidgetUpdater.updateAll(ctx)
                }
            }
            Spacer(Modifier.height(QB.Space.s4))
            Text(stringResource(R.string.appearance_theme), color = qb.secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(QB.Space.s2))
            QBSegmented(themeOptions, themeIdx.value) { i ->
                if (i != themeIdx.value) {
                    themeIdx.value = i
                    setWidgetTheme(ctx, i)
                }
            }
            Spacer(Modifier.height(QB.Space.s4))
            Text(stringResource(R.string.appearance_opacity), color = qb.secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(QB.Space.s2))
            QBSegmented(opacityOptions, opacityIdx.value) { i ->
                if (i != opacityIdx.value) {
                    opacityIdx.value = i
                    setWidgetOpacity(ctx, i)
                }
            }
            Spacer(Modifier.height(QB.Space.s3))
            Text(
                "外观主题同时应用于 App 界面与桌面小组件；背景不透明度仅用于桌面玻璃卡片。",
                color = qb.caption,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 监控管理 ────────────────────────────────────────────────
        QBSectionCard(title = stringResource(R.string.settings_section_entry)) {
            Text(stringResource(R.string.settings_entry_hint), color = qb.muted, fontSize = 12.sp)
            Spacer(Modifier.height(QB.Space.s3))
            QBPrimaryButton(
                text = if (refreshing) stringResource(R.string.settings_refreshing)
                else stringResource(R.string.action_refresh_all),
                enabled = !refreshing,
            ) { refreshAll(ctx, main, refreshingKeeper = { refreshing = it }, noticeSetter = { notice = it }) }
            Spacer(Modifier.height(QB.Space.s2))
            QBSecondaryButton(stringResource(R.string.action_add_monitor)) {
                ctx.startActivity(Intent(ctx, AddMonitorActivity::class.java))
            }
            notice?.let {
                Spacer(Modifier.height(QB.Space.s3))
                QBInlineNotice(it)
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 后台保活与刷新健康检查（vivo / OriginOS 适配） ───────────
        BackgroundHealthCard(resumeTick = resumeTick)
        Spacer(Modifier.height(QB.Space.s4))

        // ── 预警通知与自动刷新策略 ──────────────────────────────────
        QBSectionCard(title = "预警与自动刷新") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "开启预警通知",
                        color = qb.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "余额/额度跨预警线、燃尽 ≤3 天、云赠金到期及节点离线提醒",
                        color = qb.muted,
                        fontSize = 12.sp,
                    )
                }
                Spacer(Modifier.width(QB.Space.s3))
                QBToggle(checked = alertsEnabled) { next ->
                    alertsEnabled = next
                    WidgetPrefs.setAlertsEnabled(ctx, next)
                }
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(qb.stroke))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "夜间免打扰（23:00–08:00）",
                        color = if (alertsEnabled) qb.ink else qb.muted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "免打扰时段内静默丢弃预警，次日刷新若仍异常再补发",
                        color = qb.muted,
                        fontSize = 12.sp,
                    )
                }
                Spacer(Modifier.width(QB.Space.s3))
                QBToggle(checked = alertsEnabled && quietHoursOn) { next ->
                    if (!alertsEnabled && next) {
                        alertsEnabled = true
                        WidgetPrefs.setAlertsEnabled(ctx, true)
                    }
                    quietHoursOn = next
                    WidgetPrefs.setQuietHoursEnabled(ctx, next)
                }
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(qb.stroke))
            Text("后台自动刷新频率", color = qb.secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(QB.Space.s2))
            QBSegmented(listOf("15 分钟", "30 分钟", "60 分钟"), refreshIntervalIdx) { i ->
                if (i != refreshIntervalIdx) {
                    refreshIntervalIdx = i
                    val mins = when (i) {
                        1 -> 30L
                        2 -> 60L
                        else -> 15L
                    }
                    WidgetPrefs.setRefreshIntervalMinutes(ctx, mins)
                    RefreshScheduler.ensureScheduled(ctx)
                }
            }
            Spacer(Modifier.height(QB.Space.s3))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "仅在 Wi-Fi 下自动刷新",
                        color = qb.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text("手动刷新不受限制，适合省流量场景", color = qb.muted, fontSize = 12.sp)
                }
                Spacer(Modifier.width(QB.Space.s3))
                QBToggle(checked = wifiOnlyAuto) { next ->
                    wifiOnlyAuto = next
                    WidgetPrefs.setWifiOnlyAutoRefresh(ctx, next)
                    RefreshScheduler.ensureScheduled(ctx)
                }
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 动效与光影 ─────────────────────────────────────────────
        QBSectionCard(title = "动效与光影") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.settings_motion_label),
                        color = qb.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text("数字滚轮、弹簧过渡、3D 视差与页面微浮现", color = qb.muted, fontSize = 12.sp)
                }
                Spacer(Modifier.width(QB.Space.s3))
                QBToggle(checked = smoothMotion) { next ->
                    smoothMotion = next
                    QBMotion.setReduced(ctx, !next)
                    if (!next) {
                        luminescenceOn = false
                    } else {
                        luminescenceOn = QBMotion.luminescence(ctx)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(qb.stroke))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "流光氛围",
                        color = if (smoothMotion) qb.ink else qb.muted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Hero 极光流光边框、双核光晕、液面反光与微气泡",
                        color = qb.muted,
                        fontSize = 12.sp,
                    )
                }
                Spacer(Modifier.width(QB.Space.s3))
                QBToggle(checked = smoothMotion && luminescenceOn) { next ->
                    if (!smoothMotion && next) {
                        smoothMotion = true
                        QBMotion.setReduced(ctx, false)
                    }
                    luminescenceOn = next
                    QBMotion.setLuminescence(ctx, next)
                }
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 数据管理 ───────────────────────────────────────────────
        QBSectionCard(title = stringResource(R.string.settings_section_data)) {
            Text(stringResource(R.string.settings_data_hint), color = qb.muted, fontSize = 12.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(QB.Space.s3))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBSecondaryButton(
                    stringResource(R.string.settings_data_export),
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { exportLauncher.launch("quota-board-config.json") }
                QBSecondaryButton(
                    stringResource(R.string.settings_data_import),
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
            }
            Spacer(Modifier.height(QB.Space.s2))
            QBDangerButton(
                if (clearArmed) stringResource(R.string.settings_data_clear_confirm)
                else stringResource(R.string.settings_data_clear),
                height = 44.dp,
            ) {
                if (!clearArmed) {
                    clearArmed = true
                    main.postDelayed({ clearArmed = false }, 3000L)
                } else {
                    clearArmed = false
                    MonitorRepository.clearHistory(ctx)
                    dataNotice = ctx.getString(R.string.settings_data_clear_done)
                }
            }
            dataNotice?.let {
                Spacer(Modifier.height(QB.Space.s3))
                QBInlineNotice(it)
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 关于 ───────────────────────────────────────────────────
        QBSectionCard(title = stringResource(R.string.settings_section_about)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.app_name),
                    color = qb.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(QB.Space.s2))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(qb.brandSoft)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        "v$versionName",
                        style = QB.Type.numeric(11.sp),
                        color = qb.brand,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.settings_about_hint), color = qb.secondary, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.settings_future_hint), color = qb.caption, fontSize = 11.sp)
        }
        Spacer(Modifier.height(40.dp))
    }
}

/** 5 套可视化主题色系预设选择器：渐变色球 + 名称 + 选中高亮描边。 */
@Composable
private fun ThemePresetPicker(
    selected: QBThemePreset,
    onSelect: (QBThemePreset) -> Unit,
) {
    val qb = LocalQBColors.current
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(QB.Space.s2),
        contentPadding = PaddingValues(vertical = 2.dp),
    ) {
        items(QBThemePreset.entries, key = { it.id }) { preset ->
            val isPicked = preset == selected
            val shape = RoundedCornerShape(14.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(74.dp)
                    .clip(shape)
                    .background(if (isPicked) qb.chipSelectedBg else qb.tile)
                    .border(
                        width = if (isPicked) 1.5.dp else 1.dp,
                        color = if (isPicked) qb.chipSelectedBorder else Color.Transparent,
                        shape = shape,
                    )
                    .clickable { onSelect(preset) }
                    .padding(vertical = 10.dp, horizontal = 6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(preset.swatchStart, preset.swatchEnd))),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isPicked) {
                        QBIcon(id = R.drawable.ic_qb_check, tint = Color.White, size = 14.dp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    preset.label,
                    color = if (isPicked) qb.chipSelectedInk else qb.secondary,
                    fontSize = 11.sp,
                    fontWeight = if (isPicked) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 桌面 4×2 小组件实时玻璃质感微缩预览。 */
@Composable
private fun WidgetGlassPreview(themeIndex: Int, opacityIndex: Int, preset: QBThemePreset) {
    val systemDark = isSystemInDarkTheme()
    val previewDark = when (themeIndex) {
        1 -> false
        2 -> true
        else -> systemDark
    }
    val cardAlpha = when (opacityIndex) {
        0 -> 0.78f
        2 -> 1.00f
        else -> 0.94f
    }
    val wallBrush = if (previewDark) {
        Brush.linearGradient(listOf(Color(0xFF0E172A), preset.swatchStart.copy(alpha = 0.35f), Color(0xFF0F172A)))
    } else {
        Brush.linearGradient(
            listOf(
                preset.swatchStart.copy(alpha = 0.24f),
                preset.swatchEnd.copy(alpha = 0.20f),
                Color(0xFFE0E7FF),
            )
        )
    }
    val cardBg = (if (previewDark) Color(0xFF121821) else Color(0xFFFFFFFF)).copy(alpha = cardAlpha)
    val cardStroke = if (previewDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.85f)
    val ink = if (previewDark) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val muted = if (previewDark) Color(0xFF94A3B8) else Color(0xFF64748B)
    val track = if (previewDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val barBrush = Brush.horizontalGradient(listOf(preset.swatchStart, preset.swatchEnd))

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(wallBrush)
            .padding(14.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(cardBg)
                .border(1.dp, cardStroke, RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(preset.swatchStart),
                )
                Spacer(Modifier.width(6.dp))
                Text("GLM Coding Plan", color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("● 正常", color = preset.swatchEnd, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "82%",
                    style = QB.Type.numeric(24.sp),
                    color = ink,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(track)) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.82f)
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(barBrush),
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(track)) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.64f)
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(barBrush),
                        )
                    }
                    Text("5h 82% · 周 64%", color = muted, fontSize = 10.sp)
                }
            }
        }
    }
}

private fun refreshAll(
    ctx: Context,
    main: Handler,
    refreshingKeeper: (Boolean) -> Unit,
    noticeSetter: (String?) -> Unit,
) {
    refreshingKeeper(true)
    noticeSetter(ctx.getString(R.string.settings_refreshing))
    Thread {
        val outcome = RefreshEngine.manualRefreshAll(ctx)
        main.post {
            refreshingKeeper(false)
            noticeSetter(outcome.message)
            main.postDelayed({ noticeSetter(null) }, 4500L)
        }
    }.start()
}

private fun setWidgetTheme(ctx: Context, index: Int) {
    val value = when (index) {
        1 -> WidgetStyle.THEME_LIGHT
        2 -> WidgetStyle.THEME_DARK
        else -> WidgetStyle.THEME_AUTO
    }
    if (WidgetStyle.theme(ctx) == value) return
    WidgetStyle.setTheme(ctx, value)
    QBThemeState.notifyChanged()
    WidgetUpdater.updateAll(ctx)
}

private fun setWidgetOpacity(ctx: Context, index: Int) {
    val value = when (index) {
        1 -> WidgetStyle.OPACITY_STANDARD
        2 -> WidgetStyle.OPACITY_SOLID
        else -> WidgetStyle.OPACITY_CLEAR
    }
    if (WidgetStyle.opacity(ctx) == value) return
    WidgetStyle.setOpacity(ctx, value)
    WidgetUpdater.updateAll(ctx)
}

/** 后台保活与刷新健康诊断卡：检测通知权限、电池优化白名单、最近后台周期触发时间。 */
@Composable
private fun BackgroundHealthCard(resumeTick: Int) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current

    val notifGranted = remember(resumeTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
    val batteryIgnored = remember(resumeTick) {
        try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: false
        } catch (_: Throwable) {
            false
        }
    }
    val lastBgAt = remember(resumeTick) { WidgetPrefs.lastBgRefreshAt(ctx) }
    val allHealthy = notifGranted && batteryIgnored

    QBSectionCard(
        title = "后台保活与刷新诊断",
        action = {
            QBStatusChip(
                state = if (allHealthy) QBState.OK else QBState.LOW,
                label = if (allHealthy) "配置良好" else "建议优化",
            )
        },
    ) {
        HealthCheckRow(
            title = "预警通知权限",
            detail = if (notifGranted) "已允许，低余量与异常将及时提醒" else "未授权，低余量无法弹出系统通知",
            ok = notifGranted,
            actionLabel = if (notifGranted) null else "去开启",
            onAction = { openNotificationSettings(ctx) },
        )
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(1.dp).background(qb.stroke))
        HealthCheckRow(
            title = "电池后台白名单",
            detail = if (batteryIgnored) "已忽略电池优化，小组件可按期自动刷新" else "建议设为不限制，避免 vivo 后台冻结小组件",
            ok = batteryIgnored,
            actionLabel = if (batteryIgnored) null else "去放行",
            onAction = { openBatterySettings(ctx) },
        )
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(1.dp).background(qb.stroke))
        HealthCheckRow(
            title = "后台周期任务（15 分钟）",
            detail = if (lastBgAt > 0L) "最近触发：${QuotaFormat.dateTime(lastBgAt)}" else "已注册 WorkManager，等待系统首次调度",
            ok = lastBgAt > 0L,
            actionLabel = null,
            onAction = {},
        )
    }
}

@Composable
private fun HealthCheckRow(
    title: String,
    detail: String,
    ok: Boolean,
    actionLabel: String?,
    onAction: () -> Unit,
) {
    val qb = LocalQBColors.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (ok) qb.success else qb.warn),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = qb.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(detail, color = qb.muted, fontSize = 11.sp, lineHeight = 15.sp)
        }
        if (actionLabel != null) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(qb.brandSoft)
                    .clickable { onAction() }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(actionLabel, color = qb.brand, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun openNotificationSettings(ctx: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
    }
    try {
        ctx.startActivity(intent)
    } catch (_: Throwable) {
        openAppDetails(ctx)
    }
}

private fun openBatterySettings(ctx: Context) {
    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    try {
        ctx.startActivity(intent)
    } catch (_: Throwable) {
        openAppDetails(ctx)
    }
}

private fun openAppDetails(ctx: Context) {
    try {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", ctx.packageName, null)
            }
        )
    } catch (_: Throwable) {
    }
}

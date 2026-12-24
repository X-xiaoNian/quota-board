package com.glmquota.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.data.ConfigBackup
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.RefreshEngine
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QBTheme
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.components.QBDangerButton
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.QBSegmented
import com.glmquota.widget.ui.components.QBSecondaryButton

/**
 * 全局设置（M2 §2.5 · Compose 首迁）：
 * 监控入口（全部刷新，结果走卡内内联通知，替代 Toast）+ 小组件外观（主题/透明度分段）+ 关于。
 * 单实例的 Key / Host / 阈值管理在首页与监控详情页，本页不承担连接配置。
 */
class SettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            QBTheme {
                SettingsScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
private fun SettingsScreen(onBack: () -> Unit) {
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
    var refreshing by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var smoothMotion by remember { mutableStateOf(!QBMotion.reduced(ctx)) }
    var dataNotice by remember { mutableStateOf<String?>(null) }
    var clearArmed by remember { mutableStateOf(false) }

    val versionName = remember {
        try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        } catch (_: Throwable) {
            ""
        }
    }

    // 数据管理（1.31）：SAF 文件选择器 —— 导出写 JSON，导入读 JSON（永不含 API Key）。
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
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
            } catch (t: Throwable) {
                ctx.getString(R.string.settings_data_export_fail)
            }
            main.post { dataNotice = msg }
        }.start()
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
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
        Spacer(Modifier.height(QB.Space.s3 + QB.Space.s2))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(QB.Radius.small))
                    .background(qb.tile)
                    .clickable { onBack() }
                    .padding(horizontal = QB.Space.s3, vertical = QB.Space.s2),
            ) { Text(stringResource(R.string.settings_back), color = qb.muted, fontSize = QB.Type.body) }
            Spacer(Modifier.width(QB.Space.s3 + QB.Space.s1))
            Text(
                stringResource(R.string.settings_title),
                color = qb.ink,
                fontSize = QB.Type.title,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.settings_subtitle_v12), color = qb.caption, fontSize = QB.Type.caption)
        Spacer(Modifier.height(QB.Space.s4))

        // ── 监控管理 ────────────────────────────────────────────────
        QBSectionCard(title = stringResource(R.string.settings_section_entry)) {
            Text(stringResource(R.string.settings_entry_hint), color = qb.muted, fontSize = QB.Type.caption)
            Spacer(Modifier.height(QB.Space.s3))
            QBPrimaryButton(
                if (refreshing) stringResource(R.string.settings_refreshing)
                else stringResource(R.string.action_refresh_all),
                enabled = !refreshing,
            ) { refreshAll(ctx, main, refreshingKeeper = { refreshing = it }, noticeSetter = { notice = it }) }
            Spacer(Modifier.height(QB.Space.s2))
            QBSecondaryButton(stringResource(R.string.action_add_monitor)) {
                ctx.startActivity(Intent(ctx, AddMonitorActivity::class.java))
            }
            notice?.let {
                Spacer(Modifier.height(QB.Space.s2))
                Text(it, color = qb.ink, fontSize = QB.Type.caption)
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 小组件外观 ─────────────────────────────────────────────
        QBSectionCard(title = stringResource(R.string.settings_section_appearance)) {
            Text(stringResource(R.string.appearance_theme), color = qb.muted, fontSize = QB.Type.caption)
            Spacer(Modifier.height(QB.Space.s2))
            QBSegmented(themeOptions, themeIdx.value) { i ->
                if (i != themeIdx.value) {
                    themeIdx.value = i
                    setWidgetTheme(ctx, i) { themeIdx.value = it }
                }
            }
            Spacer(Modifier.height(QB.Space.s4))
            Text(stringResource(R.string.appearance_opacity), color = qb.muted, fontSize = QB.Type.caption)
            Spacer(Modifier.height(QB.Space.s2))
            QBSegmented(opacityOptions, opacityIdx.value) { i ->
                if (i != opacityIdx.value) {
                    opacityIdx.value = i
                    setWidgetOpacity(ctx, i) { opacityIdx.value = it }
                }
            }
            Spacer(Modifier.height(QB.Space.s3))
            Text(stringResource(R.string.appearance_hint), color = qb.caption, fontSize = QB.Type.caption)
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 动效 ───────────────────────────────────────────────────
        QBSectionCard(title = stringResource(R.string.settings_section_motion)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .clickable {
                        val next = !smoothMotion
                        smoothMotion = next
                        QBMotion.setReduced(ctx, !next)
                    }
                    .padding(vertical = QB.Space.s1),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_motion_label), color = qb.ink, fontSize = QB.Type.body)
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(R.string.settings_motion_hint), color = qb.caption, fontSize = QB.Type.caption)
                }
                Text(
                    if (smoothMotion) stringResource(R.string.settings_motion_on)
                    else stringResource(R.string.settings_motion_off),
                    color = if (smoothMotion) qb.btn else qb.muted,
                    fontSize = QB.Type.caption,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // ── 数据 ───────────────────────────────────────────────────
        QBSectionCard(title = stringResource(R.string.settings_section_data)) {
            Text(stringResource(R.string.settings_data_hint), color = qb.muted, fontSize = QB.Type.caption)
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
                Spacer(Modifier.height(QB.Space.s2))
                Text(it, color = qb.ink, fontSize = QB.Type.caption)
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        // ── 关于 ───────────────────────────────────────────────────
        QBSectionCard(title = stringResource(R.string.settings_section_about)) {
            Text(
                ctx.getString(R.string.settings_about_desc, versionName),
                color = qb.ink,
                fontSize = QB.Type.body,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(QB.Space.s1))
            Text(stringResource(R.string.settings_about_hint), color = qb.muted, fontSize = QB.Type.caption)
            Spacer(Modifier.height(QB.Space.s1))
            Text(stringResource(R.string.settings_future_hint), color = qb.caption, fontSize = QB.Type.caption)
        }
        Spacer(Modifier.height(36.dp))
    }
}

// ── 动作（沿用原 View 版语义）──────────────────────────────────────────────

/** 全部刷新：防重入，开始/结果都写入卡内内联通知，4.5s 后自动清除。 */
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

/** 小组件主题：写偏好 + 重建渲染 + 全部小组件更新；失败回滚分段选中位。 */
private fun setWidgetTheme(ctx: Context, index: Int, rollback: (Int) -> Unit) {
    val value = when (index) {
        1 -> WidgetStyle.THEME_LIGHT
        2 -> WidgetStyle.THEME_DARK
        else -> WidgetStyle.THEME_AUTO
    }
    if (WidgetStyle.theme(ctx) == value) return
    WidgetStyle.setTheme(ctx, value)
    WidgetUpdater.updateAll(ctx)
    rollback(index)
}

/** 小组件背景不透明度：同主题逻辑。 */
private fun setWidgetOpacity(ctx: Context, index: Int, rollback: (Int) -> Unit) {
    val value = when (index) {
        1 -> WidgetStyle.OPACITY_STANDARD
        2 -> WidgetStyle.OPACITY_SOLID
        else -> WidgetStyle.OPACITY_CLEAR
    }
    if (WidgetStyle.opacity(ctx) == value) return
    WidgetStyle.setOpacity(ctx, value)
    WidgetUpdater.updateAll(ctx)
    rollback(index)
}

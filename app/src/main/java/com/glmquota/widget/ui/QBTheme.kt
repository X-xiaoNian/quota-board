package com.glmquota.widget.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * QB 设计 token（Compose 侧）。
 *
 * 取值与 v17 首页暖色系统一致（values/colors.xml 的 hb_* 与 UI 基色）：
 * 暖灰画布 · 白承载面 · 柔绿主按钮 · 固定深字，深色主题同构。
 * 小组件仍走 RemoteViews + res 颜色，不经过本主题。
 */
@Immutable
data class QBColors(
    val bg: Color,
    val surface: Color,
    val ink: Color,
    val muted: Color,
    val caption: Color,
    val stroke: Color,
    val tile: Color,
    val inputBg: Color,
    val btn: Color,
    val btnInk: Color,
    val brand: Color,
    val brandSoft: Color,
    val success: Color,
    val successSoft: Color,
    val warn: Color,
    val warnSoft: Color,
    val err: Color,
    val errSoft: Color,
    // 六态补全（QB.kt stateTone）：debt=深红、fail=灰红、runSoft=实时软底
    val debt: Color,
    val debtSoft: Color,
    val fail: Color,
    val failSoft: Color,
    val runSoft: Color,
    // 首页 Hero 角部装饰色块（额度 = 绿调 / 余额 = 蓝调）
    val deco: Color,
    val decoAlt: Color,
)

private val LightQB = QBColors(
    bg = Color(0xFFF3F4F0),
    surface = Color(0xFFFFFFFF),
    ink = Color(0xFF20251F),
    muted = Color(0xFF8A9184),
    caption = Color(0xFF9AA08F),
    stroke = Color(0xFFEDF0E9),
    tile = Color(0xFFE9ECE5),
    inputBg = Color(0xFFF8FAFC),
    btn = Color(0xFF8FC84C),
    btnInk = Color(0xFF1E2A15),
    brand = Color(0xFF4268F5),
    brandSoft = Color(0xFFEAEFFF),
    success = Color(0xFF139D76),
    successSoft = Color(0xFFE4F5EC),
    warn = Color(0xFFB26B1F),
    warnSoft = Color(0xFFFBF1E2),
    err = Color(0xFFC2503F),
    errSoft = Color(0xFFFAE9E5),
    debt = Color(0xFF9E3223),
    debtSoft = Color(0xFFF7E4E0),
    fail = Color(0xFFA08580),
    failSoft = Color(0xFFF2EAE8),
    runSoft = Color(0xFFE4EFD8),
    deco = Color(0xFFF0F7E8),
    decoAlt = Color(0xFFE9EFF8),
)

private val DarkQB = QBColors(
    bg = Color(0xFF13160F),
    surface = Color(0xFF1B1F17),
    ink = Color(0xFFEDEFE7),
    muted = Color(0xFF96A08C),
    caption = Color(0xFF7C8773),
    stroke = Color(0xFF282D22),
    tile = Color(0xFF20251B),
    inputBg = Color(0xFF20261C),
    btn = Color(0xFF8FC84C),
    btnInk = Color(0xFF1E2A15),
    brand = Color(0xFF6C8CFF),
    brandSoft = Color(0xFF223046),
    success = Color(0xFF139D76),
    successSoft = Color(0xFF22301C),
    warn = Color(0xFFE3A85C),
    warnSoft = Color(0xFF2E2517),
    err = Color(0xFFF09482),
    errSoft = Color(0xFF33231F),
    debt = Color(0xFFF0715C),
    debtSoft = Color(0xFF2B1D19),
    fail = Color(0xFFC4A9A3),
    failSoft = Color(0xFF2E2624),
    runSoft = Color(0xFF232B16),
    deco = Color(0xFF212A18),
    decoAlt = Color(0xFF1E2734),
)

val LocalQBColors = staticCompositionLocalOf { LightQB }

/** 用法：QBTheme { … }；组件内 MaterialTheme.colorScheme 亦被同步映射。 */
@Composable
fun QBTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val c = if (dark) DarkQB else LightQB
    val scheme = if (dark) {
        androidx.compose.material3.darkColorScheme(
            primary = c.brand,
            background = c.bg,
            surface = c.surface,
        )
    } else {
        androidx.compose.material3.lightColorScheme(
            primary = c.brand,
            background = c.bg,
            surface = c.surface,
        )
    }
    androidx.compose.material3.MaterialTheme(
        colorScheme = scheme,
        content = {
            CompositionLocalProvider(LocalQBColors provides c, content = content)
        },
    )
}

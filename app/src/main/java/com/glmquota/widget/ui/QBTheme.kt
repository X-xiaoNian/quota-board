package com.glmquota.widget.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.glmquota.widget.WidgetStyle

/**
 * QB 设计系统 v3（Porcelain & Obsidian · 精密流体仪表盘）。
 *
 * 彻底统一应用内 Compose、Fluid Glass 液态可视化与 4×2 桌面小组件三套视觉语言：
 *  - 浅色：冷瓷白画布 #F3F6FA · 纯白承载面 #FFFFFF · 极简墨黑主按钮 #0F172A；
 *  - 深色：深曜石画布 #0A0E14 · 靛灰玻璃面 #121821 · 冰青主按钮 #38BDF8；
 *  - 主题三档（跟随系统 / 浅色 / 深色）同时驱动 App 本体与桌面小组件，改设置立即生效。
 */
@Immutable
data class QBColors(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val ink: Color,
    val secondary: Color,
    val muted: Color,
    val caption: Color,
    val stroke: Color,
    val glassTop: Color,
    val glassBottom: Color,
    val glassShadow: Color,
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
    val debt: Color,
    val debtSoft: Color,
    val fail: Color,
    val failSoft: Color,
    val runSoft: Color,
    val deco: Color,
    val decoAlt: Color,
)

private val LightQB = QBColors(
    isDark = false,
    bg = Color(0xFFF3F6FA),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFFFFFFF),
    ink = Color(0xFF0F172A),
    secondary = Color(0xFF475569),
    muted = Color(0xFF64748B),
    caption = Color(0xFF8594A9),
    stroke = Color(0xFFE3E9F2),
    glassTop = Color(0xE6FFFFFF),
    glassBottom = Color(0x99D6E0EE),
    glassShadow = Color(0x140F2942),
    tile = Color(0xFFEDF1F7),
    inputBg = Color(0xFFEDF1F7),
    btn = Color(0xFF0F172A),
    btnInk = Color(0xFFFFFFFF),
    brand = Color(0xFF2563EB),
    brandSoft = Color(0xFFE8F0FE),
    success = Color(0xFF059669),
    successSoft = Color(0xFFE6F7F1),
    warn = Color(0xFFB45309),
    warnSoft = Color(0xFFFEF5E7),
    err = Color(0xFFDC2626),
    errSoft = Color(0xFFFEECEE),
    debt = Color(0xFF991B1B),
    debtSoft = Color(0xFFFDE2E2),
    fail = Color(0xFF64748B),
    failSoft = Color(0xFFF1F5F9),
    runSoft = Color(0xFFE0F2FE),
    deco = Color(0xFFE6F7F1),
    decoAlt = Color(0xFFE8F0FE),
)

private val DarkQB = QBColors(
    isDark = true,
    bg = Color(0xFF0A0E14),
    surface = Color(0xFF121821),
    surfaceElevated = Color(0xFF171F2B),
    ink = Color(0xFFF1F5F9),
    secondary = Color(0xFFCBD5E1),
    muted = Color(0xFF94A3B8),
    caption = Color(0xFF64748B),
    stroke = Color(0xFF232C3B),
    glassTop = Color(0x2EFFFFFF),
    glassBottom = Color(0x08FFFFFF),
    glassShadow = Color(0x73000000),
    tile = Color(0xFF1C2432),
    inputBg = Color(0xFF1C2432),
    btn = Color(0xFF38BDF8),
    btnInk = Color(0xFF082032),
    brand = Color(0xFF38BDF8),
    brandSoft = Color(0xFF12263A),
    success = Color(0xFF34D399),
    successSoft = Color(0xFF102924),
    warn = Color(0xFFFBBF24),
    warnSoft = Color(0xFF2D2312),
    err = Color(0xFFFB7185),
    errSoft = Color(0xFF30181D),
    debt = Color(0xFFF87171),
    debtSoft = Color(0xFF3B161C),
    fail = Color(0xFF94A3B8),
    failSoft = Color(0xFF1E2530),
    runSoft = Color(0xFF0E2838),
    deco = Color(0xFF102924),
    decoAlt = Color(0xFF12263A),
)

val LocalQBColors = staticCompositionLocalOf { LightQB }

/** 主题响应式触发器：设置页修改外观主题后调用 notifyChanged()，全站 Activity 即时重绘。 */
object QBThemeState {
    var version by mutableIntStateOf(0)
        private set

    fun notifyChanged() {
        version += 1
    }
}

/** 用法：QBTheme { … }；同步读取设置页主题偏好（跟随系统 / 浅色 / 深色）并适配系统栏图标亮暗。 */
@Composable
fun QBTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    // 订阅全局版本变化，确保从设置页切主题后各页面立即可见
    val ver = QBThemeState.version
    val pref = if (ver >= 0) WidgetStyle.theme(ctx) else WidgetStyle.THEME_AUTO
    val dark = when (pref) {
        WidgetStyle.THEME_DARK -> true
        WidgetStyle.THEME_LIGHT -> false
        else -> systemDark
    }
    val c = if (dark) DarkQB else LightQB

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val ctrl = WindowCompat.getInsetsController(window, view)
            ctrl.isAppearanceLightStatusBars = !dark
            ctrl.isAppearanceLightNavigationBars = !dark
        }
    }

    val scheme = if (dark) {
        androidx.compose.material3.darkColorScheme(
            primary = c.btn,
            onPrimary = c.btnInk,
            background = c.bg,
            surface = c.surface,
            onBackground = c.ink,
            onSurface = c.ink,
        )
    } else {
        androidx.compose.material3.lightColorScheme(
            primary = c.btn,
            onPrimary = c.btnInk,
            background = c.bg,
            surface = c.surface,
            onBackground = c.ink,
            onSurface = c.ink,
        )
    }
    androidx.compose.material3.MaterialTheme(
        colorScheme = scheme,
        content = {
            CompositionLocalProvider(LocalQBColors provides c, content = content)
        },
    )
}

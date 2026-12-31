package com.glmquota.widget.ui

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
 * 5 套和谐主题色系预设（v1.39）：
 * 浅色模式彻底告别突兀的深黑按钮与深黑选中块，全站采用通透明亮、同色系呼应的配色方案；
 * 深色模式自动降刺眼饱和度、提可读明度，与深色画布自然融合。
 */
enum class QBThemePreset(
    val id: String,
    val label: String,
    val swatchStart: Color,
    val swatchEnd: Color,
    val widgetAccentLightHex: String,
    val widgetAccentDarkHex: String,
) {
    OCEAN(
        id = "ocean",
        label = "晴海清青",
        swatchStart = Color(0xFF0EA5E9),
        swatchEnd = Color(0xFF10B981),
        widgetAccentLightHex = "#0EA5E9",
        widgetAccentDarkHex = "#38BDF8",
    ),
    EMERALD(
        id = "emerald",
        label = "青翠森语",
        swatchStart = Color(0xFF10B981),
        swatchEnd = Color(0xFF059669),
        widgetAccentLightHex = "#059669",
        widgetAccentDarkHex = "#34D399",
    ),
    COBALT(
        id = "cobalt",
        label = "星际钴蓝",
        swatchStart = Color(0xFF2563EB),
        swatchEnd = Color(0xFF3B82F6),
        widgetAccentLightHex = "#2563EB",
        widgetAccentDarkHex = "#60A5FA",
    ),
    IRIS(
        id = "iris",
        label = "暮光紫藤",
        swatchStart = Color(0xFF7C3AED),
        swatchEnd = Color(0xFFA855F7),
        widgetAccentLightHex = "#7C3AED",
        widgetAccentDarkHex = "#A78BFA",
    ),
    AMBER(
        id = "amber",
        label = "暖阳陶土",
        swatchStart = Color(0xFFD97706),
        swatchEnd = Color(0xFFF59E0B),
        widgetAccentLightHex = "#D97706",
        widgetAccentDarkHex = "#FBBF24",
    );

    companion object {
        fun byId(id: String?): QBThemePreset =
            entries.firstOrNull { it.id == id } ?: OCEAN
    }
}

@Immutable
data class QBColors(
    val isDark: Boolean,
    val preset: QBThemePreset,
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
    // 选中态柔和胶囊（浅色明亮通透不突兀，深色柔光清晰）
    val chipSelectedBg: Color,
    val chipSelectedBorder: Color,
    val chipSelectedInk: Color,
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

fun qbColorsOf(preset: QBThemePreset, dark: Boolean): QBColors =
    if (dark) darkPalette(preset) else lightPalette(preset)

private fun lightPalette(preset: QBThemePreset): QBColors {
    val bg: Color
    val stroke: Color
    val tile: Color
    val btn: Color
    val brand: Color
    val brandSoft: Color
    val chipBg: Color
    val chipBorder: Color
    val chipInk: Color
    val glassBottom: Color
    val glassShadow: Color

    when (preset) {
        QBThemePreset.OCEAN -> {
            bg = Color(0xFFE9F0F7)
            stroke = Color(0xFFCFDDE9)
            tile = Color(0xFFF0F5FA)
            btn = Color(0xFF0284C7)
            brand = Color(0xFF0284C7)
            brandSoft = Color(0xFFDDF1FE)
            chipBg = Color(0xFFD8EFFD)
            chipBorder = Color(0xFF56C2F9)
            chipInk = Color(0xFF0369A1)
            glassBottom = Color(0xCCBDD2E6)
            glassShadow = Color(0x2A0C2744)
        }
        QBThemePreset.EMERALD -> {
            bg = Color(0xFFE8F2ED)
            stroke = Color(0xFFC9DFD4)
            tile = Color(0xFFEFF7F3)
            btn = Color(0xFF059669)
            brand = Color(0xFF047857)
            brandSoft = Color(0xFFD0F6E5)
            chipBg = Color(0xFFCBF5E2)
            chipBorder = Color(0xFF43DCA1)
            chipInk = Color(0xFF046C4E)
            glassBottom = Color(0xCCB7D7C8)
            glassShadow = Color(0x280A2E20)
        }
        QBThemePreset.COBALT -> {
            bg = Color(0xFFEAEFF8)
            stroke = Color(0xFFCEDAEF)
            tile = Color(0xFFF0F4FB)
            btn = Color(0xFF2563EB)
            brand = Color(0xFF1D4ED8)
            brandSoft = Color(0xFFDCEAFE)
            chipBg = Color(0xFFD6E6FE)
            chipBorder = Color(0xFF72AEFC)
            chipInk = Color(0xFF1E40AF)
            glassBottom = Color(0xCCBCCEEB)
            glassShadow = Color(0x2A102348)
        }
        QBThemePreset.IRIS -> {
            bg = Color(0xFFEDEAF7)
            stroke = Color(0xFFD7CEEC)
            tile = Color(0xFFF3F0FA)
            btn = Color(0xFF7C3AED)
            brand = Color(0xFF6D28D9)
            brandSoft = Color(0xFFEBE4FE)
            chipBg = Color(0xFFE6DDFE)
            chipBorder = Color(0xFFAE96FB)
            chipInk = Color(0xFF5B21B6)
            glassBottom = Color(0xCCC9BCE8)
            glassShadow = Color(0x2A23124A)
        }
        QBThemePreset.AMBER -> {
            bg = Color(0xFFF2ECE2)
            stroke = Color(0xFFE1D4C2)
            tile = Color(0xFFF7F3EC)
            btn = Color(0xFFD97706)
            brand = Color(0xFFB45309)
            brandSoft = Color(0xFFFEF0C7)
            chipBg = Color(0xFFFDEDC0)
            chipBorder = Color(0xFFF5B731)
            chipInk = Color(0xFF92400E)
            glassBottom = Color(0xCCDECBB0)
            glassShadow = Color(0x283B2308)
        }
    }

    return QBColors(
        isDark = false,
        preset = preset,
        bg = bg,
        surface = Color(0xFFFFFFFF),
        surfaceElevated = Color(0xFFFFFFFF),
        ink = Color(0xFF0B1324),
        secondary = Color(0xFF334155),
        muted = Color(0xFF52637A),
        caption = Color(0xFF76879E),
        stroke = stroke,
        glassTop = Color(0xFFFFFFFF),
        glassBottom = glassBottom,
        glassShadow = glassShadow,
        tile = tile,
        inputBg = tile,
        btn = btn,
        btnInk = Color(0xFFFFFFFF),
        brand = brand,
        brandSoft = brandSoft,
        chipSelectedBg = chipBg,
        chipSelectedBorder = chipBorder,
        chipSelectedInk = chipInk,
        success = Color(0xFF059669),
        successSoft = Color(0xFFDDF5EA),
        warn = Color(0xFFB45309),
        warnSoft = Color(0xFFFEF1D6),
        err = Color(0xFFDC2626),
        errSoft = Color(0xFFFDE6E8),
        debt = Color(0xFF991B1B),
        debtSoft = Color(0xFFFCDADA),
        fail = Color(0xFF52637A),
        failSoft = Color(0xFFE9EFF5),
        runSoft = brandSoft,
        deco = Color(0xFFDDF5EA),
        decoAlt = brandSoft,
    )
}

private fun darkPalette(preset: QBThemePreset): QBColors {
    val bg: Color
    val surface: Color
    val elevated: Color
    val stroke: Color
    val tile: Color
    val btn: Color
    val btnInk: Color
    val brandSoft: Color
    val chipBorder: Color

    when (preset) {
        QBThemePreset.OCEAN -> {
            bg = Color(0xFF091018)
            surface = Color(0xFF111A24)
            elevated = Color(0xFF16212E)
            stroke = Color(0xFF213040)
            tile = Color(0xFF1A2634)
            btn = Color(0xFF38BDF8)
            btnInk = Color(0xFF062030)
            brandSoft = Color(0xFF0F2B3D)
            chipBorder = Color(0xFF38BDF8)
        }
        QBThemePreset.EMERALD -> {
            bg = Color(0xFF091310)
            surface = Color(0xFF111E19)
            elevated = Color(0xFF162721)
            stroke = Color(0xFF21362E)
            tile = Color(0xFF1A2C25)
            btn = Color(0xFF34D399)
            btnInk = Color(0xFF052B1E)
            brandSoft = Color(0xFF102E24)
            chipBorder = Color(0xFF34D399)
        }
        QBThemePreset.COBALT -> {
            bg = Color(0xFF0A0E17)
            surface = Color(0xFF121826)
            elevated = Color(0xFF172033)
            stroke = Color(0xFF232E45)
            tile = Color(0xFF1C2538)
            btn = Color(0xFF60A5FA)
            btnInk = Color(0xFF091B36)
            brandSoft = Color(0xFF142744)
            chipBorder = Color(0xFF60A5FA)
        }
        QBThemePreset.IRIS -> {
            bg = Color(0xFF0E0B16)
            surface = Color(0xFF171324)
            elevated = Color(0xFF1F1A30)
            stroke = Color(0xFF2D2642)
            tile = Color(0xFF241E36)
            btn = Color(0xFFA78BFA)
            btnInk = Color(0xFF1E1038)
            brandSoft = Color(0xFF251B42)
            chipBorder = Color(0xFFA78BFA)
        }
        QBThemePreset.AMBER -> {
            bg = Color(0xFF14110D)
            surface = Color(0xFF1D1812)
            elevated = Color(0xFF262018)
            stroke = Color(0xFF362D22)
            tile = Color(0xFF2B241B)
            btn = Color(0xFFFBBF24)
            btnInk = Color(0xFF2A1804)
            brandSoft = Color(0xFF332612)
            chipBorder = Color(0xFFFBBF24)
        }
    }

    return QBColors(
        isDark = true,
        preset = preset,
        bg = bg,
        surface = surface,
        surfaceElevated = elevated,
        ink = Color(0xFFF1F5F9),
        secondary = Color(0xFFCBD5E1),
        muted = Color(0xFF94A3B8),
        caption = Color(0xFF64748B),
        stroke = stroke,
        glassTop = Color(0x2EFFFFFF),
        glassBottom = Color(0x08FFFFFF),
        glassShadow = Color(0x73000000),
        tile = tile,
        inputBg = tile,
        btn = btn,
        btnInk = btnInk,
        brand = btn,
        brandSoft = brandSoft,
        chipSelectedBg = brandSoft,
        chipSelectedBorder = chipBorder.copy(alpha = 0.55f),
        chipSelectedInk = btn,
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
        runSoft = brandSoft,
        deco = Color(0xFF102924),
        decoAlt = brandSoft,
    )
}

val LocalQBColors = staticCompositionLocalOf { lightPalette(QBThemePreset.OCEAN) }

/** 主题响应式触发器：设置页修改深浅模式或主题预设后调用 notifyChanged()，全站即时重绘。 */
object QBThemeState {
    var version by mutableIntStateOf(0)
        private set

    fun notifyChanged() {
        version += 1
    }
}

@Composable
fun QBTheme(
    forceDark: Boolean = false,
    content: @Composable () -> Unit,
) {
    val ctx = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val ver = QBThemeState.version
    val pref = if (ver >= 0) WidgetStyle.theme(ctx) else WidgetStyle.THEME_AUTO
    val preset = if (ver >= 0) QBThemePreset.byId(WidgetStyle.preset(ctx)) else QBThemePreset.OCEAN
    val dark = if (forceDark) {
        true
    } else {
        when (pref) {
            WidgetStyle.THEME_DARK -> true
            WidgetStyle.THEME_LIGHT -> false
            else -> systemDark
        }
    }
    val target = qbColorsOf(preset, dark)
    val reduced = rememberReducedMotion()
    val animSpec = if (reduced) snap<Color>() else tween<Color>(340, easing = QBMotion.EaseSmooth)

    val c = target.copy(
        bg = animateColorAsState(target.bg, animSpec, label = "tBg").value,
        surface = animateColorAsState(target.surface, animSpec, label = "tSurface").value,
        surfaceElevated = animateColorAsState(target.surfaceElevated, animSpec, label = "tElev").value,
        ink = animateColorAsState(target.ink, animSpec, label = "tInk").value,
        secondary = animateColorAsState(target.secondary, animSpec, label = "tSec").value,
        muted = animateColorAsState(target.muted, animSpec, label = "tMuted").value,
        caption = animateColorAsState(target.caption, animSpec, label = "tCap").value,
        stroke = animateColorAsState(target.stroke, animSpec, label = "tStroke").value,
        glassTop = animateColorAsState(target.glassTop, animSpec, label = "tGlassTop").value,
        glassBottom = animateColorAsState(target.glassBottom, animSpec, label = "tGlassBot").value,
        glassShadow = animateColorAsState(target.glassShadow, animSpec, label = "tGlassShd").value,
        tile = animateColorAsState(target.tile, animSpec, label = "tTile").value,
        inputBg = animateColorAsState(target.inputBg, animSpec, label = "tInput").value,
        btn = animateColorAsState(target.btn, animSpec, label = "tBtn").value,
        btnInk = animateColorAsState(target.btnInk, animSpec, label = "tBtnInk").value,
        brand = animateColorAsState(target.brand, animSpec, label = "tBrand").value,
        brandSoft = animateColorAsState(target.brandSoft, animSpec, label = "tBrandSoft").value,
        chipSelectedBg = animateColorAsState(target.chipSelectedBg, animSpec, label = "tChipBg").value,
        chipSelectedBorder = animateColorAsState(target.chipSelectedBorder, animSpec, label = "tChipBd").value,
        chipSelectedInk = animateColorAsState(target.chipSelectedInk, animSpec, label = "tChipInk").value,
        runSoft = animateColorAsState(target.runSoft, animSpec, label = "tRunSoft").value,
    )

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

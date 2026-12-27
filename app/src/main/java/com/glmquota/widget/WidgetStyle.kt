package com.glmquota.widget

import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews

/**
 * 小组件与 App 外观设置（v1.36 · Design System v3 Porcelain & Obsidian）：
 * 主题三档（跟随系统 / 浅色 / 深色）同时作用于 App Compose 界面与桌面 4×2 玻璃卡，
 * 调色板与 QBTheme / QBFluid 完全同源。
 */
object WidgetStyle {
    const val THEME_AUTO = 0
    const val THEME_LIGHT = 1
    const val THEME_DARK = 2

    const val OPACITY_STANDARD = 94
    const val OPACITY_CLEAR = 80
    const val OPACITY_SOLID = 100

    private const val KEY_THEME = "widget_theme"
    private const val KEY_OPACITY = "widget_opacity"
    private const val KEY_PRESET = "app_theme_preset"

    private var wallpaperChecked = false
    private var wallpaperDarkValue = false
    private var wallpaperCheckedAt = 0L

    fun invalidateWallpaperCache() {
        wallpaperChecked = false
        wallpaperCheckedAt = 0L
    }

    fun theme(context: Context): Int =
        context.applicationContext
            .getSharedPreferences("glm_quota_prefs", Context.MODE_PRIVATE)
            .getInt(KEY_THEME, THEME_AUTO)
            .coerceIn(THEME_AUTO, THEME_DARK)

    fun setTheme(context: Context, value: Int) {
        context.applicationContext
            .getSharedPreferences("glm_quota_prefs", Context.MODE_PRIVATE)
            .edit().putInt(KEY_THEME, value.coerceIn(THEME_AUTO, THEME_DARK)).apply()
    }

    fun opacity(context: Context): Int =
        context.applicationContext
            .getSharedPreferences("glm_quota_prefs", Context.MODE_PRIVATE)
            .getInt(KEY_OPACITY, OPACITY_STANDARD)
            .coerceIn(60, 100)

    fun setOpacity(context: Context, value: Int) {
        context.applicationContext
            .getSharedPreferences("glm_quota_prefs", Context.MODE_PRIVATE)
            .edit().putInt(KEY_OPACITY, value.coerceIn(60, 100)).apply()
    }

    fun preset(context: Context): String =
        context.applicationContext
            .getSharedPreferences("glm_quota_prefs", Context.MODE_PRIVATE)
            .getString(KEY_PRESET, "ocean") ?: "ocean"

    fun setPreset(context: Context, presetId: String) {
        context.applicationContext
            .getSharedPreferences("glm_quota_prefs", Context.MODE_PRIVATE)
            .edit().putString(KEY_PRESET, presetId).apply()
    }

    fun isDark(context: Context): Boolean = when (theme(context)) {
        THEME_DARK -> true
        THEME_LIGHT -> false
        else -> systemNight(context) || wallpaperIsDark(context)
    }

    private fun systemNight(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun wallpaperIsDark(context: Context): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (wallpaperChecked && now - wallpaperCheckedAt < 60_000L) return wallpaperDarkValue
        wallpaperChecked = true
        wallpaperCheckedAt = now
        wallpaperDarkValue = try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
                false
            } else {
                val colors = WallpaperManager.getInstance(context.applicationContext)
                    .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                if (colors == null) {
                    false
                } else {
                    val c = colors.primaryColor.toArgb()
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    val weighted = 299 * r + 587 * g + 114 * b
                    weighted < 114_750
                }
            }
        } catch (_: Throwable) {
            false
        }
        return wallpaperDarkValue
    }

    data class Palette(
        val text: Int,
        val muted: Int,
        val accent: Int,
        val track: Int,
        val progress: Int,
        val good: Int,
        val warn: Int,
        val error: Int,
        val accent2: Int,
        val sub: Int,
        val value: Int,
        val caption: Int,
        val foot: Int,
        val chipBg: Int,
        val ringTrack: Int,
        val line: Int,
    )

    private fun c(hex: String): Int = Color.parseColor(hex)

    private val LIGHT = Palette(
        text = c("#0F172A"),
        muted = c("#64748B"),
        accent = c("#0EA5E9"),
        track = c("#E2E8F0"),
        progress = c("#10B981"),
        good = c("#059669"),
        warn = c("#D97706"),
        error = c("#DC2626"),
        accent2 = c("#2563EB"),
        sub = c("#334155"),
        value = c("#0F172A"),
        caption = c("#8594A9"),
        foot = c("#64748B"),
        chipBg = c("#EDF1F7"),
        ringTrack = c("#E6EEF5"),
        line = c("#E3E9F2"),
    )

    private val DARK = Palette(
        text = c("#F1F5F9"),
        muted = c("#94A3B8"),
        accent = c("#38BDF8"),
        track = c("#1E293B"),
        progress = c("#10B981"),
        good = c("#34D399"),
        warn = c("#FBBF24"),
        error = c("#FB7185"),
        accent2 = c("#38BDF8"),
        sub = c("#CBD5E1"),
        value = c("#F1F5F9"),
        caption = c("#64748B"),
        foot = c("#94A3B8"),
        chipBg = c("#1C2432"),
        ringTrack = c("#1C2432"),
        line = c("#232C3B"),
    )

    fun palette(context: Context): Palette {
        val dark = isDark(context)
        val base = if (dark) DARK else LIGHT
        val p = com.glmquota.widget.ui.QBThemePreset.byId(preset(context))
        val accentHex = if (dark) p.widgetAccentDarkHex else p.widgetAccentLightHex
        val ac = c(accentHex)
        return base.copy(accent = ac, accent2 = ac)
    }

    /** 主题 + 透明度对应的玻璃背景 drawable。 */
    fun backgroundRes(context: Context): Int {
        val dark = isDark(context)
        val op = opacity(context)
        return if (dark) {
            when {
                op >= 100 -> R.drawable.widget_glass_bg_dark_100
                op >= 90 -> R.drawable.widget_glass_bg_dark_94
                else -> R.drawable.widget_glass_bg_dark_80
            }
        } else {
            when {
                op >= 100 -> R.drawable.widget_glass_bg_light_100
                op >= 90 -> R.drawable.widget_glass_bg
                else -> R.drawable.widget_glass_bg_light_80
            }
        }
    }

    fun applyBackground(rv: RemoteViews, context: Context, rootId: Int) {
        rv.setInt(rootId, "setBackgroundResource", backgroundRes(context))
    }

    fun chipRes(context: Context): Int =
        if (isDark(context)) R.drawable.widget_chip_bg_dark else R.drawable.widget_chip_bg
}

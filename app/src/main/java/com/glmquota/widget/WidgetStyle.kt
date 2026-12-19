package com.glmquota.widget

import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews

/**
 * v7 小组件外观设置：主题（跟随系统 / 浅色 / 深色）与背景不透明度。
 * 只存在本机 SharedPreferences，所有 6 种规格的 build* 统一读这一套。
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

    fun isDark(context: Context): Boolean = when (theme(context)) {
        THEME_DARK -> true
        THEME_LIGHT -> false
        else -> systemNight(context) || wallpaperIsDark(context)
    }

    private fun systemNight(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    /**
     * 方向 2：壁纸自适应。自动主题在系统非深色时，用 WallpaperManager 的主色亮度判断
     * 壁纸是深色还是浅色；深色壁纸用深色玻璃主题。API 27+ 才提供 getWallpaperColors，
     * 失败 / 无权限一律回退浅色，不影响主流程。60 秒缓存，壁纸变化由 GlmQuotaApp 清缓存。
     */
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
        } catch (t: Throwable) {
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
        text = c("#1D2939"), muted = c("#7E8999"), accent = c("#426CF4"),
        track = c("#EDF0F5"), progress = c("#426CF4"), good = c("#139D76"),
        warn = c("#E6A23C"), error = c("#E05252"), accent2 = c("#6B61E8"),
        sub = c("#596579"), value = c("#354256"), caption = c("#929BAA"),
        foot = c("#8993A2"), chipBg = c("#F1F4F9"), ringTrack = c("#E8F1EE"),
        line = c("#E9EDF3"),
    )

    private val DARK = Palette(
        text = c("#ECF1FB"), muted = c("#93A0B8"), accent = c("#6C8CFF"),
        track = c("#2A354C"), progress = c("#6C8CFF"), good = c("#3DD69B"),
        warn = c("#F1B94C"), error = c("#FF7B7B"), accent2 = c("#8F7BFF"),
        sub = c("#B2BED5"), value = c("#C6D0E0"), caption = c("#8C99AD"),
        foot = c("#8F9BB0"), chipBg = c("#1A2440"), ringTrack = c("#233A36"),
        line = c("#2A354C"),
    )

    fun palette(context: Context): Palette = if (isDark(context)) DARK else LIGHT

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

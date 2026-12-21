package com.glmquota.widget

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsets
import android.widget.TextView
import android.widget.Toast
import com.glmquota.widget.data.RefreshEngine

/**
 * 全局设置（v12）：监控入口（全部刷新）+ 小组件外观（主题/透明度）。
 * 单实例的 Key / Host / 阈值管理已移至首页与监控详情页，本页不再承担连接配置。
 */
class SettingsActivity : Activity() {

    private lateinit var btnThemeAuto: TextView
    private lateinit var btnThemeLight: TextView
    private lateinit var btnThemeDark: TextView
    private lateinit var btnOpacity80: TextView
    private lateinit var btnOpacity94: TextView
    private lateinit var btnOpacity100: TextView
    private val main = Handler(Looper.getMainLooper())
    private var refreshing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        applyInsets()

        findViewById<View>(R.id.btn_settings_back).setOnClickListener { finish() }
        findViewById<View>(R.id.btn_settings_refresh_all).setOnClickListener { refreshAll() }

        btnThemeAuto = findViewById(R.id.btn_theme_auto)
        btnThemeLight = findViewById(R.id.btn_theme_light)
        btnThemeDark = findViewById(R.id.btn_theme_dark)
        btnOpacity80 = findViewById(R.id.btn_opacity_80)
        btnOpacity94 = findViewById(R.id.btn_opacity_94)
        btnOpacity100 = findViewById(R.id.btn_opacity_100)

        btnThemeAuto.setOnClickListener { setWidgetTheme(WidgetStyle.THEME_AUTO) }
        btnThemeLight.setOnClickListener { setWidgetTheme(WidgetStyle.THEME_LIGHT) }
        btnThemeDark.setOnClickListener { setWidgetTheme(WidgetStyle.THEME_DARK) }
        btnOpacity80.setOnClickListener { setWidgetOpacity(WidgetStyle.OPACITY_CLEAR) }
        btnOpacity94.setOnClickListener { setWidgetOpacity(WidgetStyle.OPACITY_STANDARD) }
        btnOpacity100.setOnClickListener { setWidgetOpacity(WidgetStyle.OPACITY_SOLID) }

        renderAppearance()
    }

    private fun refreshAll() {
        if (refreshing) return
        refreshing = true
        Toast.makeText(this, "正在刷新全部监控…", Toast.LENGTH_SHORT).show()
        Thread {
            val outcome = RefreshEngine.manualRefreshAll(this)
            main.post {
                refreshing = false
                Toast.makeText(applicationContext, outcome.message, Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    // ── 小组件外观（v7 保留）──────────────────────────────────────────
    private fun setWidgetTheme(value: Int) {
        if (WidgetStyle.theme(this) == value) return
        WidgetStyle.setTheme(this, value)
        renderAppearance()
        WidgetUpdater.updateAll(this)
    }

    private fun setWidgetOpacity(value: Int) {
        if (WidgetStyle.opacity(this) == value) return
        WidgetStyle.setOpacity(this, value)
        renderAppearance()
        WidgetUpdater.updateAll(this)
    }

    private fun renderAppearance() {
        val theme = WidgetStyle.theme(this)
        val opacity = WidgetStyle.opacity(this)
        val choices = listOf(
            btnThemeAuto to (theme == WidgetStyle.THEME_AUTO),
            btnThemeLight to (theme == WidgetStyle.THEME_LIGHT),
            btnThemeDark to (theme == WidgetStyle.THEME_DARK),
            btnOpacity80 to (opacity == WidgetStyle.OPACITY_CLEAR),
            btnOpacity94 to (opacity == WidgetStyle.OPACITY_STANDARD),
            btnOpacity100 to (opacity == WidgetStyle.OPACITY_SOLID),
        )
        for ((v, selected) in choices) {
            v.setBackgroundResource(if (selected) R.drawable.bg_hb_chip_sel else R.drawable.bg_hb_more)
            v.setTextColor(getColor(if (selected) R.color.hb_green_deep else R.color.hb_chip_off_text))
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun applyInsets() {
        if (Build.VERSION.SDK_INT >= 35) {
            val root = findViewById<View>(R.id.settings_root)
            root.setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(
                    dp(20) + bars.left,
                    dp(18) + bars.top,
                    dp(20) + bars.right,
                    dp(36) + bars.bottom,
                )
                WindowInsets.CONSUMED
            }
        }
        else {
            findViewById<View>(R.id.settings_root).setPadding(dp(20), dp(18), dp(20), dp(36))
        }
    }
}

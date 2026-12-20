package com.glmquota.widget

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast

/**
 * 独立设置页（v9）：
 * 返回 / 用量来源（可扩展清单） / 连接设置 / 小组件外观 / 关于。
 *
 * 设置从首页拆出后，首页只保留「余量概览」；本页承载 API Key 验证、Host、
 * 低余量阈值、手动刷新、清除 Key、主题与不透明度。
 */
class SettingsActivity : Activity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var busy = false
    private var keyVisible = false

    private lateinit var editKey: EditText
    private lateinit var editHost: EditText
    private lateinit var editBaseline: EditText
    private lateinit var editThreshold: EditText
    private lateinit var btnVerify: TextView
    private lateinit var btnRefresh: TextView
    private lateinit var btnClear: TextView
    private lateinit var tvStatusMessage: TextView
    private lateinit var btnToggleKey: TextView
    private lateinit var btnThemeAuto: TextView
    private lateinit var btnThemeLight: TextView
    private lateinit var btnThemeDark: TextView
    private lateinit var btnOpacity80: TextView
    private lateinit var btnOpacity94: TextView
    private lateinit var btnOpacity100: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        if (Build.VERSION.SDK_INT >= 35) {
            val root = findViewById<View>(R.id.settings_root)
            val baseTop = root.paddingTop
            val baseBottom = root.paddingBottom
            root.setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(
                    v.paddingLeft,
                    baseTop + insets.systemWindowInsetTop,
                    v.paddingRight,
                    baseBottom + insets.systemWindowInsetBottom
                )
                insets
            }
        }

        widgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) setResult(RESULT_CANCELED)

        editKey = findViewById(R.id.edit_key)
        editHost = findViewById(R.id.edit_host)
        editBaseline = findViewById(R.id.edit_baseline)
        editThreshold = findViewById(R.id.edit_threshold)
        btnVerify = findViewById(R.id.btn_verify)
        btnRefresh = findViewById(R.id.btn_refresh)
        btnClear = findViewById(R.id.btn_clear)
        tvStatusMessage = findViewById(R.id.tv_status_message)
        btnToggleKey = findViewById(R.id.btn_toggle_key)
        btnThemeAuto = findViewById(R.id.btn_theme_auto)
        btnThemeLight = findViewById(R.id.btn_theme_light)
        btnThemeDark = findViewById(R.id.btn_theme_dark)
        btnOpacity80 = findViewById(R.id.btn_opacity_80)
        btnOpacity94 = findViewById(R.id.btn_opacity_94)
        btnOpacity100 = findViewById(R.id.btn_opacity_100)

        editHost.setText(QuotaStore.host(this))
        editBaseline.setText(baselineText())
        editThreshold.setText(QuotaStore.lowThreshold(this).toString())
        editKey.setText(QuotaStore.apiKey(this))

        findViewById<View>(R.id.btn_settings_back).setOnClickListener { finish() }
        btnVerify.setOnClickListener { onVerifyClicked() }
        btnRefresh.setOnClickListener { onRefreshClicked() }
        btnClear.setOnClickListener { onClearClicked() }
        btnToggleKey.setOnClickListener { toggleKeyVisibility() }
        btnThemeAuto.setOnClickListener { setWidgetTheme(WidgetStyle.THEME_AUTO) }
        btnThemeLight.setOnClickListener { setWidgetTheme(WidgetStyle.THEME_LIGHT) }
        btnThemeDark.setOnClickListener { setWidgetTheme(WidgetStyle.THEME_DARK) }
        btnOpacity80.setOnClickListener { setWidgetOpacity(WidgetStyle.OPACITY_CLEAR) }
        btnOpacity94.setOnClickListener { setWidgetOpacity(WidgetStyle.OPACITY_STANDARD) }
        btnOpacity100.setOnClickListener { setWidgetOpacity(WidgetStyle.OPACITY_SOLID) }

        renderAppearance()
        renderSource()
    }

    override fun onResume() {
        super.onResume()
        renderAppearance()
        renderSource()
    }

    // ── 小组件外观（v7）────────────────────────────────────────────────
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
            v.setBackgroundResource(if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip_choice)
            v.setTextColor(getColor(if (selected) R.color.ui_brand else R.color.ui_ink_soft))
        }
    }

    private fun renderSource() {
        val source = QuotaSourceCatalog.current(this)
        findViewById<TextView>(R.id.tv_source_badge).text = source.badge
        findViewById<TextView>(R.id.tv_source_name).text = source.displayName
        findViewById<TextView>(R.id.tv_source_desc).text = source.summary
        findViewById<View>(R.id.row_source).setOnClickListener { showSourcePicker() }
    }

    /** 来源切换（v10）：每来源独立 Key/Host，切换后表单与小组件立刻跟随。 */
    private fun showSourcePicker() {
        val current = QuotaStore.sourceId(this)
        val names = QuotaSourceCatalog.all.map { it.displayName }.toTypedArray()
        val checked = QuotaSourceCatalog.all.indexOfFirst { it.id == current }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_sources_title)
            .setSingleChoiceItems(names, checked) { d, which ->
                d.dismiss()
                switchSource(QuotaSourceCatalog.all[which].id)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun switchSource(id: String) {
        if (QuotaStore.sourceId(this) == id) return
        QuotaStore.saveSourceId(this, id)
        editKey.setText(QuotaStore.apiKey(this))
        editHost.setText(QuotaStore.host(this))
        editBaseline.setText(baselineText())
        setStatus(getString(R.string.settings_source_switched))
        renderSource()
        WidgetUpdater.updateAll(this)
    }

    private fun baselineText(): String =
        String.format(java.util.Locale.US, "%.2f", QuotaStore.balanceBaselineCents(this) / 100.0)

    // ── 连接设置 ───────────────────────────────────────────────────────
    private fun toggleKeyVisibility() {
        keyVisible = !keyVisible
        editKey.transformationMethod =
            if (keyVisible) HideReturnsTransformationMethod.getInstance()
            else PasswordTransformationMethod.getInstance()
        btnToggleKey.text = getString(if (keyVisible) R.string.action_hide_key else R.string.action_show_key)
        editKey.setSelection(editKey.text.length)
    }

    private fun setStatus(msg: String, isError: Boolean = false) {
        tvStatusMessage.text = msg
        tvStatusMessage.setTextColor(getColor(if (isError) R.color.ui_error else R.color.ui_muted))
    }

    private fun onVerifyClicked() {
        if (busy) return
        val key = editKey.text.toString().trim()
        if (key.isEmpty()) {
            setStatus("请输入 API Key", true)
            return
        }
        val sid = QuotaStore.sourceId(this)
        val host = editHost.text.toString().trim().ifBlank { QuotaStore.hostFor(this, sid) }
        val threshold = editThreshold.text.toString().trim().toIntOrNull()
        if (threshold == null || threshold !in 1..100) {
            setStatus("低余量阈值需为 1–100 的整数", true)
            return
        }
        var baselineYuan: Double? = null
        if (sid == QuotaSourceCatalog.DEEPSEEK) {
            baselineYuan = editBaseline.text.toString().trim().toDoubleOrNull()
            if (baselineYuan == null || baselineYuan <= 0.0) {
                setStatus("余额参考线需为正数（元）", true)
                return
            }
        }
        val baselineCents = baselineYuan
            ?.let { Math.round(it * 100.0).coerceAtLeast(100L) }
            ?: QuotaStore.balanceBaselineCents(this)
        busy = true
        btnVerify.isEnabled = false
        setStatus("验证中…")
        Thread {
            val result = QuotaApi.fetch(sid, key, host, baselineCents)
            runOnUiThread {
                busy = false
                btnVerify.isEnabled = true
                when (result) {
                    is FetchResult.Success -> {
                        QuotaStore.saveHost(this, host)
                        QuotaStore.saveApiKey(this, key)
                        if (baselineYuan != null) QuotaStore.saveBalanceBaselineYuan(this, baselineYuan)
                        QuotaStore.saveLowThreshold(this, threshold)
                        val outcome = QuotaRepository.applyResult(this, result, "验证")
                        setStatus("${outcome.message} · 已保存")
                        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                            setResult(
                                RESULT_OK,
                                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                            )
                        }
                        Toast.makeText(this, "验证成功，已保存", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                    is FetchResult.Failure -> {
                        setStatus("验证失败：${result.message}", true)
                    }
                }
            }
        }.start()
    }

    private fun onRefreshClicked() {
        if (busy) return
        if (!QuotaStore.hasKey(this)) {
            setStatus("请先输入 API Key 并点击「验证并保存」", true)
            return
        }
        val remain = QuotaRefreshFlow.cooldownRemaining(this)
        if (remain > 0L) {
            val sec = (remain + 999L) / 1000L
            setStatus("刷新过于频繁，请 $sec 秒后再试", true)
            return
        }
        busy = true
        btnRefresh.isEnabled = false
        setStatus("刷新中…")
        Thread {
            val outcome = QuotaRefreshFlow.manualRefresh(this)
            runOnUiThread {
                busy = false
                btnRefresh.isEnabled = true
                setStatus(outcome.message)
                renderAppearance()
            }
        }.start()
    }

    private fun onClearClicked() {
        AlertDialog.Builder(this)
            .setTitle(R.string.clear_confirm_title)
            .setMessage(R.string.clear_confirm_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_confirm) { _, _ -> doClear() }
            .show()
    }

    private fun doClear() {
        QuotaStore.clearAll(this)
        editKey.setText("")
        editHost.setText(QuotaStore.host(this))
        editBaseline.setText(baselineText())
        editThreshold.setText(QuotaStore.lowThreshold(this).toString())
        setStatus("已清除 API Key 与缓存")
        renderSource()
        WidgetUpdater.updateAll(this)
    }
}

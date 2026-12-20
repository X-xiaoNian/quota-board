package com.glmquota.widget

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.RefreshEngine

/** 添加监控（v12）：选平台 → 填 Key（可选命名/Host）→ 验证 → 创建实例并拉取首次数据。 */
class AddMonitorActivity : Activity() {

    private var sourceId = QuotaSourceCatalog.GLM
    private var busy = false
    private var keyVisible = false
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_monitor)
        applyInsets()

        findViewById<View>(R.id.btn_add_back).setOnClickListener { finish() }
        findViewById<View>(R.id.btn_platform_glm).setOnClickListener {
            selectPlatform(QuotaSourceCatalog.GLM)
        }
        findViewById<View>(R.id.btn_platform_deepseek).setOnClickListener {
            selectPlatform(QuotaSourceCatalog.DEEPSEEK)
        }
        findViewById<View>(R.id.btn_toggle_add_key).setOnClickListener { toggleKey() }
        findViewById<View>(R.id.btn_add_save).setOnClickListener { save() }
        selectPlatform(sourceId)
    }

    private fun selectPlatform(id: String) {
        sourceId = id
        val adapter = MonitorAdapterRegistry.require(id)
        findViewById<TextView>(R.id.tv_platform_hint).text = adapter.summary()
        stylePlatform(R.id.btn_platform_glm, id == QuotaSourceCatalog.GLM)
        stylePlatform(R.id.btn_platform_deepseek, id == QuotaSourceCatalog.DEEPSEEK)
        findViewById<View>(R.id.add_host_section).visibility =
            if (adapter.supportsCustomHost()) View.VISIBLE else View.GONE
    }

    private fun stylePlatform(viewId: Int, selected: Boolean) {
        val v = findViewById<TextView>(viewId)
        v.alpha = if (selected) 1f else 0.45f
        v.setTextColor(getColor(if (selected) R.color.ui_brand else R.color.ui_muted))
    }

    private fun toggleKey() {
        keyVisible = !keyVisible
        val key = findViewById<EditText>(R.id.edit_add_key)
        key.transformationMethod =
            if (keyVisible) HideReturnsTransformationMethod.getInstance()
            else PasswordTransformationMethod.getInstance()
        key.setSelection(key.text?.length ?: 0)
    }

    private fun save() {
        if (busy) return
        val key = findViewById<EditText>(R.id.edit_add_key).text?.toString()?.trim().orEmpty()
        if (key.isBlank()) {
            findViewById<TextView>(R.id.tv_add_status).text = "请先填写 API Key"
            return
        }
        busy = true
        val adapter = MonitorAdapterRegistry.require(sourceId)
        val host = findViewById<EditText>(R.id.edit_add_host).text?.toString()?.trim()
            .orEmpty().ifBlank { adapter.defaultHost() }
        findViewById<TextView>(R.id.tv_add_status).text = "正在验证 Key…"
        Thread {
            val result = adapter.fetch(key, host)
            main.post {
                when (result) {
                    is com.glmquota.widget.adapter.AdapterResult.Success -> createAndLoad(key, host)
                    is com.glmquota.widget.adapter.AdapterResult.Failure -> {
                        busy = false
                        findViewById<TextView>(R.id.tv_add_status).text =
                            "验证失败：${result.message}"
                    }
                }
            }
        }.start()
    }

    private fun createAndLoad(key: String, host: String) {
        val name = findViewById<EditText>(R.id.edit_instance_name).text?.toString()?.trim().orEmpty()
        val entity = MonitorRepository.createMonitor(this, sourceId, name, key, host)
        findViewById<TextView>(R.id.tv_add_status).text = "已添加「${entity.name}」，正在拉取首次数据…"
        Thread {
            val outcome = RefreshEngine.manualRefreshOne(this, entity.id)
            main.post {
                Toast.makeText(applicationContext, outcome.message, Toast.LENGTH_SHORT).show()
                finish()
            }
        }.start()
    }

    private fun applyInsets() {
        if (Build.VERSION.SDK_INT >= 35) {
            val root = findViewById<View>(R.id.add_root)
            root.setOnApplyWindowInsetsListener { v, windowInsets ->
                val bars = windowInsets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsets.CONSUMED
            }
        }
    }
}

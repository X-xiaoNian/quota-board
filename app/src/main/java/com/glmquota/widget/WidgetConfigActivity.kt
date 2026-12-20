package com.glmquota.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.WidgetBindingEntity

/**
 * 桌面小组件配置（v12）：选择「单实例」或「总览」模式与监控实例。
 * 单实例：点击即保存并返回；总览：勾选多个实例后保存。
 */
class WidgetConfigActivity : Activity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var mode = WidgetBindingEntity.MODE_SINGLE
    private val selection = LinkedHashSet<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        setContentView(R.layout.activity_widget_config)
        applyInsets()

        val existing = MonitorRepository.binding(this, appWidgetId)
        mode = existing?.mode ?: WidgetBindingEntity.MODE_SINGLE
        val ids = existing?.ids().orEmpty().filter { MonitorRepository.monitor(this, it) != null }
        if (ids.isNotEmpty()) {
            selection.addAll(ids)
        } else {
            MonitorRepository.enabledMonitors(this).firstOrNull()?.let { selection.add(it.id) }
        }

        findViewById<View>(R.id.btn_config_back).setOnClickListener { finish() }
        findViewById<View>(R.id.btn_mode_single).setOnClickListener {
            mode = WidgetBindingEntity.MODE_SINGLE
            updateList()
        }
        findViewById<View>(R.id.btn_mode_overview).setOnClickListener {
            mode = WidgetBindingEntity.MODE_OVERVIEW
            updateList()
        }
        findViewById<View>(R.id.btn_config_save).setOnClickListener { save() }
        updateList()
    }

    private fun updateList() {
        styleMode(R.id.btn_mode_single, mode == WidgetBindingEntity.MODE_SINGLE)
        styleMode(R.id.btn_mode_overview, mode == WidgetBindingEntity.MODE_OVERVIEW)
        findViewById<TextView>(R.id.tv_config_hint).text =
            if (mode == WidgetBindingEntity.MODE_SINGLE) {
                "单实例模式：点击一个监控即可完成绑定"
            } else {
                "总览模式：勾选要汇总展示的监控（最多 8 个）"
            }

        val rows = MonitorRepository.enabledMonitors(this)
        val list = findViewById<LinearLayout>(R.id.config_list)
        list.removeAllViews()
        findViewById<View>(R.id.tv_config_empty).visibility =
            if (rows.isEmpty()) View.VISIBLE else View.GONE

        for (inst in rows) {
            val view = LayoutInflater.from(this).inflate(R.layout.widget_pick_item, list, false)
            val snap = MonitorRepository.snapshot(this, inst.id)
            val primary = snap?.primary()
            val pct = primary?.remainingPercent?.toInt()
            view.findViewById<View>(R.id.pick_dot).background?.setTint(
                when {
                    pct == null -> getColor(R.color.ui_muted)
                    pct < inst.lowThreshold -> getColor(R.color.ui_warning)
                    else -> getColor(R.color.ui_success)
                },
            )
            view.findViewById<TextView>(R.id.pick_name).text = inst.name
            view.findViewById<TextView>(R.id.pick_sub).text =
                MonitorAdapterRegistry.require(inst.sourceId).displayName() + " · " +
                    when {
                        primary == null -> "暂无数据"
                        primary.type == MetricType.AMOUNT ->
                            QuotaFormat.moneyCompact(primary.currentValue)
                        else -> "$pct%"
                    }
            val check = view.findViewById<TextView>(R.id.pick_check)
            check.visibility =
                if (selection.contains(inst.id)) View.VISIBLE else View.GONE
            view.findViewById<View>(R.id.pick_item).setOnClickListener {
                if (mode == WidgetBindingEntity.MODE_SINGLE) {
                    saveSingle(inst.id)
                } else {
                    if (!selection.add(inst.id)) selection.remove(inst.id)
                    updateList()
                }
            }
            list.addView(view)
        }
    }

    private fun styleMode(viewId: Int, selected: Boolean) {
        val v = findViewById<TextView>(viewId)
        v.alpha = if (selected) 1f else 0.45f
        v.setTextColor(getColor(if (selected) R.color.ui_brand else R.color.ui_muted))
    }

    private fun saveSingle(monitorId: String) {
        MonitorRepository.saveBinding(
            this,
            WidgetBindingEntity.single(appWidgetId, monitorId),
        )
        finishWithOk()
    }

    private fun save() {
        if (selection.isEmpty()) {
            Toast.makeText(this, "请至少选择一个监控实例", Toast.LENGTH_SHORT).show()
            return
        }
        if (mode == WidgetBindingEntity.MODE_SINGLE) {
            saveSingle(selection.first())
            return
        }
        MonitorRepository.saveBinding(
            this,
            WidgetBindingEntity.overview(appWidgetId, selection.toList()),
        )
        finishWithOk()
    }

    private fun finishWithOk() {
        RefreshScheduler.ensureScheduled(this)
        WidgetUpdater.updateAll(this)
        setResult(
            RESULT_OK,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
        )
        Toast.makeText(this, "小组件已绑定", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun applyInsets() {
        if (Build.VERSION.SDK_INT >= 35) {
            val root = findViewById<View>(R.id.config_root)
            root.setOnApplyWindowInsetsListener { v, windowInsets ->
                val bars = windowInsets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsets.CONSUMED
            }
        }
    }
}

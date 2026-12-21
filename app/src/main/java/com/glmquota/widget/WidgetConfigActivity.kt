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
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.WidgetBindingEntity

/**
 * 桌面小组件配置（v14 多实例轮播）：不再区分模式——始终多选。
 * 选 1 个 = 单实例完整展示；选多个 = 轮播（左右翻页循环切换）。
 * 顶部「自动轮播」开关决定随刷新节拍是否自动翻页。
 */
class WidgetConfigActivity : Activity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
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
        val ids = existing?.ids().orEmpty().filter { MonitorRepository.monitor(this, it) != null }
        if (ids.isNotEmpty()) {
            selection.addAll(ids)
        } else {
            MonitorRepository.enabledMonitors(this).firstOrNull()?.let { selection.add(it.id) }
        }
        findViewById<Switch>(R.id.sw_auto_rotate).isChecked = QuotaStore.autoRotate(this, appWidgetId)

        findViewById<View>(R.id.btn_config_back).setOnClickListener { finish() }
        findViewById<View>(R.id.btn_config_save).setOnClickListener { save() }
        updateList()
    }

    private fun updateList() {
        findViewById<TextView>(R.id.tv_config_hint).text = when (selection.size) {
            0 -> "勾选要展示到小组件的监控实例"
            1 -> "单实例模式：完整展示所选实例"
            else -> "轮播模式：左右翻页在 ${selection.size} 个实例间循环切换"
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
                if (!selection.add(inst.id)) selection.remove(inst.id)
                updateList()
            }
            list.addView(view)
        }
    }

    private fun save() {
        if (selection.isEmpty()) {
            Toast.makeText(this, "请至少选择一个监控实例", Toast.LENGTH_SHORT).show()
            return
        }
        val auto = findViewById<Switch>(R.id.sw_auto_rotate).isChecked
        QuotaStore.setAutoRotate(this, appWidgetId, auto)
        val entity = if (selection.size == 1) {
            WidgetBindingEntity.single(appWidgetId, selection.first())
        } else {
            WidgetBindingEntity.overview(appWidgetId, selection.toList())
        }
        MonitorRepository.saveBinding(this, entity)
        Toast.makeText(
            this,
            if (selection.size == 1) "小组件已绑定" else "小组件已绑定 ${selection.size} 个实例（轮播）",
            Toast.LENGTH_SHORT,
        ).show()
        finishWithOk()
    }

    private fun finishWithOk() {
        RefreshScheduler.ensureScheduled(this)
        WidgetUpdater.updateAll(this)
        setResult(
            RESULT_OK,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
        )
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

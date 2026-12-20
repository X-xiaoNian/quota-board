package com.glmquota.widget

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.RefreshEngine

/** 首页（v12）：全局统计 + 平台筛选 + 实例卡片列表；入口：添加监控 / 全部刷新 / 设置 / 单卡片刷新与详情。 */
class QuotaConfigActivity : Activity() {

    private var filter = FILTER_ALL
    private var refreshingAll = false
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_monitor_home)
        applyInsets()

        findViewById<View>(R.id.btn_settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<View>(R.id.btn_home_add).setOnClickListener {
            startActivity(Intent(this, AddMonitorActivity::class.java))
        }
        findViewById<View>(R.id.btn_home_refresh).setOnClickListener { refreshAll() }
        bindFilter(R.id.btn_filter_all, FILTER_ALL)
        bindFilter(R.id.btn_filter_glm, QuotaSourceCatalog.GLM)
        bindFilter(R.id.btn_filter_deepseek, QuotaSourceCatalog.DEEPSEEK)
    }

    override fun onResume() {
        super.onResume()
        renderHome()
    }

    private fun bindFilter(viewId: Int, value: String) {
        findViewById<View>(viewId).setOnClickListener {
            filter = value
            renderHome()
        }
    }

    private fun refreshAll() {
        if (refreshingAll) return
        refreshingAll = true
        renderHome()
        Thread {
            val outcome = RefreshEngine.manualRefreshAll(this)
            main.post {
                refreshingAll = false
                Toast.makeText(applicationContext, outcome.message, Toast.LENGTH_SHORT).show()
                renderHome()
            }
        }.start()
    }

    private fun renderHome() {
        val rows = MonitorRepository.homeRows(this)
        val ok = rows.count { it.status?.phase == MonitorStatusEntity.PHASE_OK }
        val bad = rows.count { it.status?.phase == MonitorStatusEntity.PHASE_FAIL }

        findViewById<TextView>(R.id.home_stat_total).text = rows.size.toString()
        findViewById<TextView>(R.id.home_stat_ok).text = ok.toString()
        findViewById<TextView>(R.id.home_stat_bad).text = bad.toString()

        findViewById<TextView>(R.id.tv_header_status).text = when {
            rows.isEmpty() -> ""
            refreshingAll -> "正在刷新…"
            bad > 0 -> "异常 $bad 个"
            else -> "全部正常"
        }

        val visible = rows.filter { filter == FILTER_ALL || it.instance.sourceId == filter }
        findViewById<View>(R.id.home_empty).visibility =
            if (visible.isEmpty()) View.VISIBLE else View.GONE
        val list = findViewById<LinearLayout>(R.id.home_list)
        list.removeAllViews()
        for (row in visible) list.addView(buildCard(list, row))
        updateFilterButtons()
    }

    private fun updateFilterButtons() {
        styleFilter(R.id.btn_filter_all, filter == FILTER_ALL)
        styleFilter(R.id.btn_filter_glm, filter == QuotaSourceCatalog.GLM)
        styleFilter(R.id.btn_filter_deepseek, filter == QuotaSourceCatalog.DEEPSEEK)
    }

    private fun styleFilter(viewId: Int, selected: Boolean) {
        val v = findViewById<TextView>(viewId)
        v.alpha = if (selected) 1f else 0.45f
        v.setTextColor(getColor(if (selected) R.color.ui_ink else R.color.ui_muted))
    }

    private fun buildCard(parent: LinearLayout, row: MonitorRepository.HomeRow): View {
        val view = LayoutInflater.from(this).inflate(R.layout.monitor_card_item, parent, false)
        val inst = row.instance
        val snap = row.snapshot
        val status = row.status
        val primary = snap?.primary()

        val dot = view.findViewById<View>(R.id.item_dot)
        dot.background?.setTint(colorFor(primary?.remainingPercent?.toInt(), inst.lowThreshold, status, snap))
        view.findViewById<TextView>(R.id.item_name).text = inst.name
        view.findViewById<TextView>(R.id.item_platform).text =
            MonitorAdapterRegistry.require(inst.sourceId).displayName()

        view.findViewById<TextView>(R.id.item_primary).text = displayValue(primary)
        view.findViewById<TextView>(R.id.item_secondary).text =
            snap?.second()?.let { displayValue(it) }.orEmpty()

        val statusText = view.findViewById<TextView>(R.id.item_status)
        statusText.text = when {
            !inst.enabled -> "已停用"
            status?.phase == MonitorStatusEntity.PHASE_RUNNING -> "刷新中…"
            status?.phase == MonitorStatusEntity.PHASE_FAIL ->
                status.lastError.ifBlank { "刷新失败" }
            status?.phase == MonitorStatusEntity.PHASE_OK ->
                "上次刷新 " + QuotaFormat.clock(status.lastAttemptAt)
            else -> "未刷新"
        }
        statusText.setTextColor(
            getColor(
                when {
                    !inst.enabled -> R.color.ui_muted
                    status?.phase == MonitorStatusEntity.PHASE_FAIL -> R.color.ui_error
                    else -> R.color.ui_muted
                },
            ),
        )
        view.findViewById<TextView>(R.id.item_time).text = QuotaFormat.clock(snap?.fetchedAt ?: 0L)
        if (!inst.enabled) view.alpha = 0.55f

        view.findViewById<View>(R.id.item_refresh).setOnClickListener {
            refreshOne(inst.id)
        }
        view.findViewById<View>(R.id.monitor_card).setOnClickListener {
            startActivity(
                Intent(this, MonitorDetailActivity::class.java)
                    .putExtra(MonitorDetailActivity.EXTRA_MONITOR_ID, inst.id),
            )
        }
        return view
    }

    private fun refreshOne(monitorId: String) {
        Thread {
            val outcome = RefreshEngine.manualRefreshOne(this, monitorId)
            main.post {
                Toast.makeText(applicationContext, outcome.message, Toast.LENGTH_SHORT).show()
                renderHome()
            }
        }.start()
    }

    private fun displayValue(metric: MonitorMetric?): String = when {
        metric == null -> "—"
        metric.type == MetricType.AMOUNT -> QuotaFormat.moneyCompact(metric.currentValue)
        else -> (metric.remainingPercent?.toInt()?.toString() ?: "—") + "%"
    }

    private fun colorFor(
        pct: Int?,
        lowThreshold: Int,
        status: MonitorStatusEntity?,
        snap: com.glmquota.widget.data.MonitorSnapshotEntity?,
    ): Int = when {
        status?.phase == MonitorStatusEntity.PHASE_FAIL -> getColor(R.color.ui_error)
        snap == null -> getColor(R.color.ui_muted)
        pct != null && pct < lowThreshold -> getColor(R.color.ui_warning)
        else -> getColor(R.color.ui_success)
    }

    private fun applyInsets() {
        if (Build.VERSION.SDK_INT >= 35) {
            val root = findViewById<View>(R.id.home_root)
            root.setOnApplyWindowInsetsListener { v, windowInsets ->
                val bars = windowInsets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsets.CONSUMED
            }
        }
    }

    private companion object {
        const val FILTER_ALL = "all"
    }
}

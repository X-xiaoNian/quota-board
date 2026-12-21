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

        val res = statusRes(primary?.remainingPercent?.toInt(), inst.lowThreshold, status, snap)

        view.findViewById<View>(R.id.item_dot).background?.setTint(getColor(res))
        view.findViewById<TextView>(R.id.item_name).text = inst.name
        view.findViewById<TextView>(R.id.item_platform).text =
            MonitorAdapterRegistry.require(inst.sourceId).displayName()

        val isAmount = primary?.type == MetricType.AMOUNT
        view.findViewById<View>(R.id.item_body_percent).visibility =
            if (isAmount) View.GONE else View.VISIBLE
        view.findViewById<View>(R.id.item_body_balance).visibility =
            if (isAmount) View.VISIBLE else View.GONE
        if (primary != null && isAmount) {
            bindBalance(view, primary, snap?.second(), inst, res)
        } else {
            bindPercent(view, primary, snap, inst.lowThreshold, res)
        }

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

    /** 余量卡：圆环仪表 + 主/次窗口细进度条。 */
    private fun bindPercent(
        view: View,
        primary: MonitorMetric?,
        snap: com.glmquota.widget.data.MonitorSnapshotEntity?,
        lowThreshold: Int,
        res: Int,
    ) {
        val gauge = view.findViewById<QuotaGaugeView>(R.id.item_gauge)
        gauge.setStyle(6.5f, 15f, 8f)
        gauge.setPercent(primary?.remainingPercent?.toInt() ?: 0)
        gauge.setLabel(primary?.label?.takeIf { it.isNotBlank() } ?: "剩余")
        if (res == R.color.ui_success) {
            gauge.resetBrand()
        } else {
            gauge.setColors(res, R.color.ui_track, R.color.ui_ink, R.color.ui_muted)
        }

        val pct = primary?.remainingPercent?.toInt()
        val big = view.findViewById<TextView>(R.id.item_primary)
        big.text = if (pct != null) "$pct%" else "—"
        big.setTextColor(getColor(if (res == R.color.ui_warning) R.color.ui_warning else R.color.ui_ink))
        view.findViewById<TextView>(R.id.item_secondary).text = fractionText(primary)

        bindBarRow(
            view, R.id.item_row_primary, R.id.item_label_primary,
            R.id.item_bar_primary, R.id.item_pct_primary,
            primary, lowThreshold, res,
        )
        bindBarRow(
            view, R.id.item_row_secondary, R.id.item_label_secondary,
            R.id.item_bar_secondary, R.id.item_pct_secondary,
            snap?.second(), lowThreshold,
            if (snap == null) R.color.ui_muted else R.color.ui_success,
        )
    }

    private fun bindBarRow(
        view: View,
        rowId: Int,
        labelId: Int,
        barId: Int,
        pctId: Int,
        metric: MonitorMetric?,
        lowThreshold: Int,
        baseRes: Int,
    ) {
        val row = view.findViewById<View>(rowId)
        if (metric == null) {
            row.visibility = View.GONE
            return
        }
        row.visibility = View.VISIBLE
        if (metric.label.isNotBlank()) view.findViewById<TextView>(labelId).text = metric.label
        val bar = view.findViewById<SlimBarView>(barId)
        val p = metric.remainingPercent
        bar.setFraction(((p?.toDouble() ?: 0.0) / 100.0).toFloat())
        val r = when {
            baseRes == R.color.ui_error -> R.color.ui_error
            baseRes == R.color.ui_muted -> R.color.ui_muted
            p != null && p.toInt() < lowThreshold -> R.color.ui_warning
            else -> 0
        }
        if (r == 0) bar.resetBrand() else bar.setColor(r)
        view.findViewById<TextView>(pctId).text = if (p != null) "${p.toInt()}%" else "—"
    }

    /** 余额卡：¥ 徽标 + 大字金额 + 充值/赠送分行 + 预警线。 */
    private fun bindBalance(
        view: View,
        primary: MonitorMetric,
        second: MonitorMetric?,
        inst: com.glmquota.widget.data.MonitorInstanceEntity,
        res: Int,
    ) {
        view.findViewById<TextView>(R.id.item_amount).text =
            QuotaFormat.moneyYuan(primary.currentValue)
        view.findViewById<TextView>(R.id.item_amount_sub).text =
            listOfNotNull(primary, second).joinToString(" · ") {
                "${it.label} ${QuotaFormat.moneyYuan(it.currentValue)}"
            }
        val bar = view.findViewById<SlimBarView>(R.id.item_bar_balance)
        bar.setFraction(((primary.remainingPercent?.toDouble() ?: 0.0) / 100.0).toFloat())
        when (res) {
            R.color.ui_error -> bar.setColor(R.color.ui_error)
            R.color.ui_warning -> bar.setColor(R.color.ui_warning)
            R.color.ui_muted -> bar.setColor(R.color.ui_muted)
            else -> bar.setColor(R.color.ui_teal)
        }
        view.findViewById<TextView>(R.id.item_balance_caption).text = "预警线 ¥${inst.lowThreshold}"
    }

    private fun fractionText(metric: MonitorMetric?): String {
        if (metric == null) return "等待首次刷新"
        val parts = mutableListOf<String>()
        if (metric.totalValue > 0.0) {
            parts += "剩余 " + QuotaFormat.number(metric.currentValue.toLong()) +
                " / " + QuotaFormat.number(metric.totalValue.toLong())
        }
        if (metric.resetAt > 0L) parts += QuotaFormat.resetText(metric.resetAt)
        return if (parts.isEmpty()) metric.label else parts.joinToString(" · ")
    }

    private fun statusRes(
        pct: Int?,
        lowThreshold: Int,
        status: MonitorStatusEntity?,
        snap: com.glmquota.widget.data.MonitorSnapshotEntity?,
    ): Int = when {
        status?.phase == MonitorStatusEntity.PHASE_FAIL -> R.color.ui_error
        snap == null -> R.color.ui_muted
        pct != null && pct < lowThreshold -> R.color.ui_warning
        else -> R.color.ui_success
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

package com.glmquota.widget

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.RefreshEngine
import com.glmquota.widget.data.TrendMath

/** 监控详情（v12）：指标总览、手动刷新、重命名/低量阈值/启停/删除、近 24 小时趋势与刷新历史。 */
class MonitorDetailActivity : Activity() {

    private var monitorId: String? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_monitor_detail)
        applyInsets()
        monitorId = intent?.getStringExtra(EXTRA_MONITOR_ID)
        if (monitorId.isNullOrBlank()) {
            finish()
            return
        }
        findViewById<View>(R.id.btn_detail_back).setOnClickListener { finish() }
        findViewById<View>(R.id.btn_detail_refresh).setOnClickListener { refreshOne() }
        findViewById<View>(R.id.btn_detail_edit).setOnClickListener { editName() }
        findViewById<View>(R.id.btn_detail_toggle).setOnClickListener { toggleEnabled() }
        findViewById<View>(R.id.btn_detail_delete).setOnClickListener { confirmDelete() }
        findViewById<View>(R.id.tv_detail_threshold).setOnClickListener { editThreshold() }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val id = monitorId ?: return
        val inst = MonitorRepository.monitor(this, id) ?: run { finish(); return }
        val snap = MonitorRepository.snapshot(this, id)
        val status = MonitorRepository.status(this, id)
        val adapter = MonitorAdapterRegistry.require(inst.sourceId)

        findViewById<TextView>(R.id.tv_detail_title).text = inst.name
        findViewById<TextView>(R.id.tv_detail_name).text = inst.name
        findViewById<TextView>(R.id.tv_detail_platform).text = adapter.displayName()

        val dot = findViewById<View>(R.id.detail_dot)
        val primary = snap?.primary()
        val pct = primary?.remainingPercent?.toInt()
        dot.background?.setTint(
            when {
                status?.phase == MonitorStatusEntity.PHASE_FAIL -> getColor(R.color.ui_error)
                snap == null -> getColor(R.color.ui_muted)
                pct != null && pct < inst.lowThreshold -> getColor(R.color.ui_warning)
                else -> getColor(R.color.ui_success)
            },
        )

        findViewById<TextView>(R.id.tv_detail_status).text = when (status?.phase) {
            MonitorStatusEntity.PHASE_RUNNING -> "刷新中…"
            MonitorStatusEntity.PHASE_FAIL -> "异常：" + status.lastError.ifBlank { "刷新失败" }
            MonitorStatusEntity.PHASE_OK ->
                "正常 · 上次刷新 " + QuotaFormat.clock(status.lastAttemptAt)
            else -> "等待首次刷新"
        }
        findViewById<TextView>(R.id.tv_detail_time).text =
            snap?.fetchedAt?.let { "数据更新于 " + QuotaFormat.dateTime(it) }.orEmpty()
        findViewById<TextView>(R.id.tv_detail_threshold).text =
            if (primary?.type == MetricType.AMOUNT) {
                "余额预警线：${QuotaFormat.moneyYuan(inst.lowThreshold.toDouble())}（低于此值黄色提醒）"
            } else {
                "低量阈值：${inst.lowThreshold}%（低于此值黄色提醒）"
            }

        bindHero(inst, snap, status, primary, pct ?: 0)

        val metricsBox = findViewById<LinearLayout>(R.id.detail_metrics)
        metricsBox.removeAllViews()
        val metrics = snap?.metrics().orEmpty()
        if (metrics.isEmpty()) {
            metricsBox.addView(
                line("尚未获取到数据，点击下方「立即刷新」。", R.color.ui_muted),
            )
        } else {
            for (m in metrics) metricsBox.addView(metricLine(m))
        }

        renderTrend(id)
        renderHistory(id)

        findViewById<TextView>(R.id.btn_detail_toggle).text =
            if (inst.enabled) "停用监控" else "启用监控"
    }

    /** 顶部可视化：余量类 = 大圆环 + 双窗口条；余额类 = 大金额 + 预警线。 */
    private fun bindHero(
        inst: com.glmquota.widget.data.MonitorInstanceEntity,
        snap: com.glmquota.widget.data.MonitorSnapshotEntity?,
        status: MonitorStatusEntity?,
        primary: MonitorMetric?,
        pct: Int,
    ) {
        val isAmount = primary?.type == MetricType.AMOUNT
        findViewById<View>(R.id.detail_hero_percent).visibility =
            if (primary == null || isAmount) View.GONE else View.VISIBLE
        findViewById<View>(R.id.detail_hero_balance).visibility =
            if (primary != null && isAmount) View.VISIBLE else View.GONE
        if (primary == null) return

        if (isAmount) {
            findViewById<TextView>(R.id.detail_money_value).text =
                QuotaFormat.moneyUnit(primary.unit, primary.currentValue)
            findViewById<TextView>(R.id.detail_money_sub).text =
                snap?.metrics().orEmpty().joinToString(" · ") {
                    "${it.label} ${QuotaFormat.moneyUnit(it.unit, it.currentValue)}"
                }
            val bar = findViewById<SlimBarView>(R.id.detail_bar_balance)
            // 余额类进度条口径（v16）：以近 30 天最大余额为满刻度；无历史时隐藏条，只留预警线文案
            val maxBal = MonitorRepository
                .trendOf(this, monitorId ?: "", System.currentTimeMillis() - 30L * 24 * 3600_000L)
                .mapNotNull { it.value }
                .maxOrNull()
            val frac = if (maxBal != null && maxBal > 0.0) {
                (primary.currentValue / maxBal).coerceIn(0.0, 1.0)
            } else {
                null
            }
            if (frac == null) {
                bar.visibility = View.GONE
            } else {
                bar.visibility = View.VISIBLE
                bar.setFraction(frac.toFloat())
                when {
                    status?.phase == MonitorStatusEntity.PHASE_FAIL -> bar.setColor(R.color.ui_error)
                    primary.currentValue < inst.lowThreshold -> bar.setColor(R.color.ui_warning)
                    else -> bar.setColor(R.color.ui_teal)
                }
            }
            findViewById<TextView>(R.id.detail_balance_caption).text =
                "预警线 ${QuotaFormat.moneyYuan(inst.lowThreshold.toDouble())}"
            renderDetailTrend(primary, inst.lowThreshold.toDouble())
        } else {
            val gauge = findViewById<QuotaGaugeView>(R.id.detail_gauge)
            gauge.setPercent(pct)
            gauge.setLabel(primary.label.ifBlank { "剩余" })
            when {
                status?.phase == MonitorStatusEntity.PHASE_FAIL ->
                    gauge.setColors(R.color.ui_error, R.color.ui_track, R.color.ui_ink, R.color.ui_muted)
                pct < inst.lowThreshold ->
                    gauge.setColors(R.color.ui_warning, R.color.ui_track, R.color.ui_ink, R.color.ui_muted)
                else -> gauge.resetBrand()
            }
            findViewById<TextView>(R.id.detail_label_primary).text =
                primary.label.ifBlank { "主" }
            bindDetailBar(R.id.detail_bar_primary, R.id.detail_pct_primary, primary, inst, status)
            val second = snap?.second()
            findViewById<View>(R.id.detail_row_second).visibility =
                if (second == null) View.GONE else View.VISIBLE
            if (second != null) {
                findViewById<TextView>(R.id.detail_label_secondary).text =
                    second.label.ifBlank { "次" }
                bindDetailBar(R.id.detail_bar_secondary, R.id.detail_pct_secondary, second, inst, status)
            }
        }
    }

    private fun bindDetailBar(
        barId: Int,
        pctId: Int,
        metric: MonitorMetric,
        inst: com.glmquota.widget.data.MonitorInstanceEntity,
        status: MonitorStatusEntity?,
    ) {
        val bar = findViewById<SlimBarView>(barId)
        val p = metric.remainingPercent
        bar.setFraction(((p?.toDouble() ?: 0.0) / 100.0).toFloat())
        when {
            status?.phase == MonitorStatusEntity.PHASE_FAIL -> bar.setColor(R.color.ui_error)
            p != null && p.toInt() < inst.lowThreshold -> bar.setColor(R.color.ui_warning)
            else -> bar.resetBrand()
        }
        findViewById<TextView>(pctId).text = if (p != null) "${p.toInt()}%" else "—"
    }

    private fun metricLine(m: MonitorMetric): TextView {
        val value = when (m.type) {
            MetricType.AMOUNT -> {
                val cur = m.unit.uppercase()
                val money = QuotaFormat.moneyYuan(m.currentValue)
                if (cur == "CNY" || cur.isEmpty()) money else "$money（$cur）"
            }
            else -> (m.remainingPercent?.toInt()?.toString() ?: "—") + "%"
        }
        val rest = when (m.type) {
            MetricType.AMOUNT -> ""
            else ->
                " · 剩余 " + QuotaFormat.number(m.currentValue.toLong()) +
                    " / " + QuotaFormat.number(m.totalValue.toLong())
        }
        val reset = if (m.resetAt > 0L) " · " + QuotaFormat.resetText(m.resetAt) else ""
        return line("${m.label}：$value$rest$reset", R.color.ui_ink)
    }

    private fun renderTrend(id: String) {
        val tv = findViewById<TextView>(R.id.tv_detail_trend)
        val trend = MonitorRepository.trendOf(this, id, System.currentTimeMillis() - 24 * 3600_000L)
        if (trend.isEmpty()) {
            tv.text = ""
            return
        }
        val pcts = trend.mapNotNull { it.pct }
        val avg = if (pcts.isEmpty()) null else pcts.sum() / pcts.size
        tv.text =
            "近 24 小时 ${trend.size} 条记录" +
                (avg?.let { "，均值 ${it.toInt()}%" } ?: "") +
                (pcts.minOrNull()?.let { "，最低 $it%" } ?: "")
    }

    /** 余额详情：7 天曲线 + 燃尽预估（与主页口径一致）。 */
    private fun renderDetailTrend(primary: MonitorMetric, thr: Double) {
        val spark = findViewById<SparklineView>(R.id.spark_detail)
        val row = findViewById<View>(R.id.detail_burn_row)
        val since = System.currentTimeMillis() - TrendMath.DAY_MS * 7
        val samples = MonitorRepository.trendOf(this, monitorId ?: "", since)
            .mapNotNull { e -> e.value?.let { TrendMath.Sample(e.time, it) } }
        val burn = TrendMath.burn(samples, System.currentTimeMillis())
        val points = burn.spark.map { it.value }
        spark.visibility = if (points.size >= 2) View.VISIBLE else View.GONE
        if (points.size >= 2) {
            spark.setData(points)
            spark.setTint(getColor(if (primary.currentValue < thr) R.color.ui_warning else R.color.ui_teal))
        }
        val left = burn.daysLeft(primary.currentValue, thr)
        row.visibility = if (left == null) View.GONE else View.VISIBLE
        if (left != null) {
            findViewById<TextView>(R.id.tv_detail_burn_today).text = getString(
                R.string.home_burn_today,
                burn.todaySpend?.let { QuotaFormat.moneyUnit(primary.unit, it) } ?: "—",
            )
            findViewById<TextView>(R.id.tv_detail_burn_avg).text = getString(
                R.string.home_burn_avg,
                burn.avgDailySpend?.let { QuotaFormat.moneyUnit(primary.unit, it) } ?: "—",
            )
            findViewById<TextView>(R.id.tv_detail_burn_left).apply {
                text = getString(R.string.home_burn_left, TrendMath.daysLabel(left))
                setTextColor(getColor(if (left <= 7.0) R.color.ui_warning else R.color.ui_muted))
            }
        }
    }

    private fun renderHistory(id: String) {
        val box = findViewById<LinearLayout>(R.id.detail_history_list)
        box.removeAllViews()
        val empty = findViewById<TextView>(R.id.tv_detail_history_empty)
        val history = MonitorRepository.historyOf(this, id, 20)
        if (history.isEmpty()) {
            empty.visibility = View.VISIBLE
            return
        }
        empty.visibility = View.GONE
        for (h in history) {
            val mark = if (h.ok) "✓" else "✗"
            val color = if (h.ok) R.color.ui_success else R.color.ui_error
            box.addView(line("${QuotaFormat.clock(h.time)}  ${h.source}  $mark ${h.message}", color))
        }
    }

    private fun line(text: String, colorRes: Int): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 13f
        tv.setTextColor(getColor(colorRes))
        tv.setPadding(0, dp(4), 0, dp(4))
        return tv
    }

    private fun refreshOne() {
        val id = monitorId ?: return
        Thread {
            val outcome = RefreshEngine.manualRefreshOne(this, id)
            main.post {
                Toast.makeText(applicationContext, outcome.message, Toast.LENGTH_SHORT).show()
                render()
            }
        }.start()
    }

    private fun editName() {
        val id = monitorId ?: return
        val inst = MonitorRepository.monitor(this, id) ?: return
        val input = EditText(this)
        input.setText(inst.name)
        input.setSelection(input.text?.length ?: 0)
        AlertDialog.Builder(this)
            .setTitle("重命名监控")
            .setView(wrapInput(input))
            .setPositiveButton("保存") { _, _ ->
                val name = input.text?.toString()?.trim().orEmpty()
                if (name.isNotBlank()) {
                    MonitorRepository.setName(this, id, name)
                    render()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun editThreshold() {
        val id = monitorId ?: return
        val inst = MonitorRepository.monitor(this, id) ?: return
        val input = EditText(this)
        input.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        input.setText(inst.lowThreshold.toString())
        input.setSelection(input.text?.length ?: 0)
        AlertDialog.Builder(this)
            .setTitle("低量阈值（%）")
            .setView(wrapInput(input))
            .setPositiveButton("保存") { _, _ ->
                val v = input.text?.toString()?.trim()?.toIntOrNull()
                if (v != null) {
                    MonitorRepository.setLowThreshold(this, id, v)
                    render()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun wrapInput(input: EditText): View {
        val box = android.widget.FrameLayout(this)
        val pad = dp(20)
        box.setPadding(pad, dp(8), pad, 0)
        box.addView(input)
        return box
    }

    private fun toggleEnabled() {
        val id = monitorId ?: return
        val inst = MonitorRepository.monitor(this, id) ?: return
        MonitorRepository.setEnabled(this, id, !inst.enabled)
        render()
    }

    private fun confirmDelete() {
        val id = monitorId ?: return
        AlertDialog.Builder(this)
            .setTitle("删除监控")
            .setMessage("将删除该实例及其快照、历史与桌面小组件绑定，确定删除？")
            .setPositiveButton("删除") { _, _ ->
                MonitorRepository.deleteMonitor(this, id)
                finish()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun applyInsets() {
        if (Build.VERSION.SDK_INT >= 35) {
            val root = findViewById<View>(R.id.detail_root)
            root.setOnApplyWindowInsetsListener { v, windowInsets ->
                val bars = windowInsets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsets.CONSUMED
            }
        }
    }

    companion object {
        const val EXTRA_MONITOR_ID = "extra_monitor_id"
    }
}

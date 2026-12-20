package com.glmquota.widget

import android.animation.ValueAnimator
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * 唯一的 Activity —— v5「设计规范」首页：
 * AppHeader → QuotaOverview（5h + 周）→ AccountStatus → SettingsSection（默认折叠）
 * → RefreshHistory（最近 5 条 + 展开全部）。
 *
 * 业务能力与重构前完全一致：API Key 验证、Host、低余量阈值、手动刷新、
 * 清除 Key、记录、自动刷新调度、小组件更新。
 */
class QuotaConfigActivity : Activity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var busy = false
    private var historyExpanded = false

    private lateinit var tvHeaderStatus: TextView
    private lateinit var tvOverviewTime: TextView
    private lateinit var tvHourlyPercent: TextView
    private lateinit var tvHourlyAmount: TextView
    private lateinit var tvHourlyUsed: TextView
    private lateinit var tvHourlyReset: TextView
    private lateinit var barHourly: ProgressBar
    private lateinit var tvWeeklyPercent: TextView
    private lateinit var tvWeeklyAmount: TextView
    private lateinit var tvWeeklyUsed: TextView
    private lateinit var tvWeeklyReset: TextView
    private lateinit var barWeekly: ProgressBar

    private lateinit var tvAccountStatus: TextView
    private lateinit var tvAccountLevel: TextView
    private lateinit var tvAccountDetail: TextView
    private lateinit var tvAccountUpdated: TextView

    private lateinit var tvHistory: TextView
    private lateinit var tvHistoryEmpty: TextView
    private lateinit var btnHistoryToggle: TextView

    private var lastHourlyPercent: Int? = null
    private var lastWeeklyPercent: Int? = null
    private val activeAnims = ArrayList<ValueAnimator>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 已配置过 API Key 时，往桌面添加新组件不再弹配置页：直接成功返回并刷新（v4 优化，保留）。
        val configureId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (intent?.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE &&
            configureId != AppWidgetManager.INVALID_APPWIDGET_ID &&
            QuotaStore.hasKey(this)
        ) {
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, configureId))
            WidgetUpdater.updateAll(this)
            RefreshScheduler.scheduleImmediate(this)
            finish()
            return
        }

        setContentView(R.layout.activity_quota_config)

        // Android 15 起 targetSdk 35 强制 edge-to-edge，给滚动内容让出状态栏/导航栏的位置。
        if (Build.VERSION.SDK_INT >= 35) {
            val root = findViewById<View>(R.id.config_root)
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

        tvHeaderStatus = findViewById(R.id.tv_header_status)
        tvOverviewTime = findViewById(R.id.tv_overview_time)
        tvHourlyPercent = findViewById(R.id.tv_hourly_percent)
        tvHourlyAmount = findViewById(R.id.tv_hourly_amount)
        tvHourlyUsed = findViewById(R.id.tv_hourly_used)
        tvHourlyReset = findViewById(R.id.tv_hourly_reset)
        barHourly = findViewById(R.id.bar_hourly)
        tvWeeklyPercent = findViewById(R.id.tv_weekly_percent)
        tvWeeklyAmount = findViewById(R.id.tv_weekly_amount)
        tvWeeklyUsed = findViewById(R.id.tv_weekly_used)
        tvWeeklyReset = findViewById(R.id.tv_weekly_reset)
        barWeekly = findViewById(R.id.bar_weekly)

        tvAccountStatus = findViewById(R.id.tv_account_status)
        tvAccountLevel = findViewById(R.id.tv_account_level)
        tvAccountDetail = findViewById(R.id.tv_account_detail)
        tvAccountUpdated = findViewById(R.id.tv_account_updated)

        tvHistory = findViewById(R.id.tv_history)
        tvHistoryEmpty = findViewById(R.id.tv_history_empty)
        btnHistoryToggle = findViewById(R.id.btn_history_toggle)

        findViewById<View>(R.id.btn_settings).setOnClickListener { openSettings() }
        btnHistoryToggle.setOnClickListener {
            historyExpanded = !historyExpanded
            renderHistory()
        }

        RefreshScheduler.ensureScheduled(this)
        playEnterAnimation()

        if (intent?.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE &&
            widgetId != AppWidgetManager.INVALID_APPWIDGET_ID
        ) {
            openSettings()
        }
    }

    override fun onResume() {
        super.onResume()
        renderUi()
    }

    // ── 动效：页面进入 ────────────────────────────────────────────────────
    private fun playEnterAnimation() {
        val views = listOf<View>(
            findViewById(R.id.app_header),
            findViewById(R.id.quota_overview),
            findViewById(R.id.account_status),
            findViewById(R.id.history_section)
        )
        val dy = 14f * resources.displayMetrics.density
        views.forEachIndexed { i, v ->
            v.alpha = 0f
            v.translationY = dy
            v.animate()
                .alpha(1f).translationY(0f)
                .setStartDelay(i * 45L)
                .setDuration(320)
                .start()
        }
    }

    private fun fadeIn(v: View) {
        v.alpha = 0f
        v.animate().alpha(1f).setDuration(260).start()
    }

    // ── 渲染 ──────────────────────────────────────────────────────────────
    private fun renderUi() {
        val snap = QuotaStore.snapshot(this)
        val key = QuotaStore.apiKey(this)
        val err = QuotaStore.lastError(this)
        val hasKey = key.isNotBlank()

        // Header 的状态徽标
        when {
            snap != null -> {
                tvHeaderStatus.text = getString(R.string.account_status_ok)
                tvHeaderStatus.setTextColor(getColor(R.color.ui_success))
            }
            hasKey -> {
                tvHeaderStatus.text = getString(R.string.account_status_fail)
                tvHeaderStatus.setTextColor(getColor(R.color.ui_error))
            }
            else -> {
                tvHeaderStatus.text = getString(R.string.status_unconnected)
                tvHeaderStatus.setTextColor(getColor(R.color.ui_muted))
            }
        }

        tvOverviewTime.text = if (snap != null)
            "更新于 ${QuotaFormat.dateTime(snap.fetchedAt)}"
        else getString(R.string.overview_updated_empty)

        activeAnims.forEach { it.cancel() }
        activeAnims.clear()
        val mainW = snap?.let { mainWindowOf(it) }
        val secondW = snap?.let { secondWindowOf(it) }
        findViewById<TextView>(R.id.tv_hourly_name).text =
            if (snap?.isBalanceSource == true) "账户余额" else "5 小时窗口"
        findViewById<TextView>(R.id.tv_weekly_name).text =
            if (snap?.isBalanceSource == true) "赠送余额" else "每周窗口"
        bindWindow(
            mainW, tvHourlyPercent, tvHourlyAmount, tvHourlyUsed, tvHourlyReset, barHourly,
            lastHourlyPercent
        )
        lastHourlyPercent = mainW?.remainingPercent
        bindWindow(
            secondW, tvWeeklyPercent, tvWeeklyAmount, tvWeeklyUsed, tvWeeklyReset, barWeekly,
            lastWeeklyPercent
        )
        lastWeeklyPercent = secondW?.remainingPercent

        // AccountStatus
        when {
            snap != null -> {
                tvAccountStatus.text = getString(R.string.account_status_ok)
                tvAccountStatus.setTextColor(getColor(R.color.ui_success))
                tvAccountLevel.text =
                    if (snap.isBalanceSource) snap.level.ifBlank { "DeepSeek" }
                    else "等级 ${snap.level.ifBlank { "—" }}"
                tvAccountDetail.text = QuotaRepository.summary(snap) +
                    if (err.isNotEmpty()) "  ⚠ $err（显示上次数据）" else ""
                tvAccountUpdated.text = "最近更新：${QuotaFormat.dateTime(snap.fetchedAt)}"
            }
            hasKey -> {
                tvAccountStatus.text = getString(R.string.account_status_fail)
                tvAccountStatus.setTextColor(getColor(R.color.ui_error))
                tvAccountLevel.text = getString(R.string.level_empty)
                tvAccountDetail.text = if (err.isNotEmpty()) "上次失败：$err" else "点击「立即刷新」获取余量。"
                tvAccountUpdated.text = "最近更新：—"
            }
            else -> {
                tvAccountStatus.text = getString(R.string.state_not_configured)
                tvAccountStatus.setTextColor(getColor(R.color.ui_ink))
                tvAccountLevel.text = getString(R.string.level_empty)
                tvAccountDetail.text = getString(R.string.account_detail_empty)
                tvAccountUpdated.text = "最近更新：—"
            }
        }

        // 状态颜色：余量低警示
        mainW?.let {
            val c = colorFor(it.remainingPercent)
            tvHourlyPercent.setTextColor(c)
            barHourly.progressTintList = ColorStateList.valueOf(c)
        }
            ?: tvHourlyPercent.setTextColor(getColor(R.color.ui_ink))
        secondW?.let {
            val c = colorFor(it.remainingPercent)
            tvWeeklyPercent.setTextColor(c)
            barWeekly.progressTintList = ColorStateList.valueOf(c)
        }
            ?: tvWeeklyPercent.setTextColor(getColor(R.color.ui_ink))

        renderHistory()
    }

    private fun bindWindow(
        w: QuotaWindow?,
        percent: TextView,
        amount: TextView,
        used: TextView,
        reset: TextView,
        bar: ProgressBar,
        lastPercent: Int?,
    ) {
        if (w == null) {
            percent.text = "—%"
            amount.text = "—"
            used.text = "—"
            reset.text = "—"
            bar.progress = 0
            return
        }
        val pct = w.remainingPercent
        animateWindow(percent, bar, lastPercent ?: 0, pct)
        amount.text = if (w.isBalance)
            "余额 ${QuotaFormat.money(w.remaining)} / 参考 ${QuotaFormat.money(w.usage)}"
        else
            "剩余 ${QuotaFormat.number(w.remaining)} / ${QuotaFormat.number(w.usage)}"
        used.text = "已用 ${
            if (w.isBalance) QuotaFormat.money(w.used) else QuotaFormat.number(w.used)
        } · ${w.percentage.roundToInt()}%"
        reset.text = QuotaFormat.resetText(w.resetAt)
    }

    /** 首页两张卡的主/次窗口：与小组件同口径（余额型自动落到余额窗口）。 */
    private fun mainWindowOf(snap: QuotaSnapshot): QuotaWindow? = when (QuotaStore.metricMode(this)) {
        1 -> snap.hourly ?: snap.primary
        2 -> snap.weekly ?: snap.primary
        else -> snap.primary
    }

    private fun secondWindowOf(snap: QuotaSnapshot): QuotaWindow? = snap.weekly ?: snap.granted

    /**
     * 方向 1：数字滚动与进度条联动。同一个 ValueAnimator（650ms 减速）同时换算
     * 百分比文本与 ProgressBar progress，避免数字先到、进度后到。
     */
    private fun animateWindow(percent: TextView, bar: ProgressBar, from: Int, to: Int) {
        if (from == to) {
            percent.text = "$to%"
            bar.progress = to
            return
        }
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = 650
        anim.interpolator = DecelerateInterpolator(1.6f)
        anim.addUpdateListener {
            val f = it.animatedValue as Float
            val v = (from + (to - from) * f).roundToInt().coerceIn(0, 100)
            percent.text = "$v%"
            bar.progress = v
        }
        activeAnims.add(anim)
        anim.start()
    }

    private fun colorFor(pct: Int): Int {
        val low = QuotaStore.lowThreshold(this)
        return getColor(
            when {
                pct <= 10 -> R.color.ui_error
                pct <= low -> R.color.ui_warning
                pct >= 60 -> R.color.ui_success
                else -> R.color.ui_brand
            }
        )
    }

    private fun renderHistory() {
        val all = QuotaStore.history(this).asReversed()
        val visible = if (historyExpanded) all else all.take(5)
        tvHistoryEmpty.visibility = if (all.isEmpty()) View.VISIBLE else View.GONE
        tvHistory.visibility = if (all.isEmpty()) View.GONE else View.VISIBLE

        if (all.isEmpty()) {
            tvHistory.text = ""
            btnHistoryToggle.visibility = View.GONE
            return
        }
        tvHistory.text = visible.joinToString("\n") { e ->
            val result = getString(if (e.ok) R.string.history_result_ok else R.string.history_result_fail)
            getString(
                R.string.history_line,
                QuotaFormat.clock(e.time),
                e.source,
                result,
                e.message
            )
        }
        btnHistoryToggle.visibility = if (all.size > 5) View.VISIBLE else View.GONE
        btnHistoryToggle.text = if (historyExpanded)
            getString(R.string.history_show_less)
        else
            getString(R.string.history_show_all) + "（${all.size}）"
    }

    private fun openSettings() {
        val i = Intent(this, SettingsActivity::class.java)
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            startActivityForResult(i, REQUEST_SETTINGS)
        } else {
            startActivity(i)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SETTINGS && resultCode == RESULT_OK &&
            widgetId != AppWidgetManager.INVALID_APPWIDGET_ID
        ) {
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            finish()
        }
    }

    companion object {
        private const val REQUEST_SETTINGS = 1001
    }
}

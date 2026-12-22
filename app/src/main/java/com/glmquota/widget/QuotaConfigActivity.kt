package com.glmquota.widget

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.RefreshEngine
import com.glmquota.widget.data.TrendMath
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 首页（v17 重构）：暖灰画布 + 主监控 hero（额度型圆环 / 余额型深色大额）+ 轻量其他实例列表。
 * 数据仍来自 [MonitorRepository.homeRows]；切换实例只改内存态选中，不触发网络请求；
 * 数据与状态签名未变化时不重建视图（回到页面、无关刷新不重播动画）。
 */
class QuotaConfigActivity : Activity() {

    private var selectedId: String? = null
    private var refreshingAll = false
    private var lastSignature: String? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_monitor_home)
        applyInsets()

        selectedId = prefs().getString(KEY_LAST_SELECTED, null)

        findViewById<View>(R.id.btn_settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<View>(R.id.btn_home_add).setOnClickListener {
            startActivity(Intent(this, AddMonitorActivity::class.java))
        }
        findViewById<View>(R.id.btn_home_empty_add).setOnClickListener {
            startActivity(Intent(this, AddMonitorActivity::class.java))
        }
        findViewById<View>(R.id.btn_home_refresh).setOnClickListener { refreshAll() }
        requestNotificationPermissionIfNeeded()
    }

    /** Android 13+ 通知权限：进首页时请求一次（预警通知依赖）。 */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7001)
        }
    }

    override fun onResume() {
        super.onResume()
        renderHome()
    }

    private fun prefs() = getSharedPreferences("glm_quota_prefs", MODE_PRIVATE)

    /** 系统「减少动效」或动画缩放为 0 时跳过自绘过渡。 */
    private fun animOk(): Boolean =
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun pad2(n: Int): String = String.format(Locale.US, "%02d", n)

    // ── 刷新（不改变既有请求逻辑，只接回原有引擎） ─────────────────────

    private fun refreshAll() {
        if (refreshingAll) return
        refreshingAll = true
        lastSignature = null // 强制重绘“正在刷新”状态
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

    private fun refreshOne(monitorId: String) {
        Thread {
            val outcome = RefreshEngine.manualRefreshOne(this, monitorId)
            main.post {
                Toast.makeText(applicationContext, outcome.message, Toast.LENGTH_SHORT).show()
                lastSignature = null
                renderHome()
            }
        }.start()
    }

    // ── 渲染 ─────────────────────────────────────────────────────────

    private fun renderHome() {
        val rows = MonitorRepository.homeRows(this)

        // 选中实例：记忆 → 仍存在则用；否则回落到第一个并持久化
        val sel = rows.firstOrNull { it.instance.id == selectedId } ?: rows.firstOrNull()
        if (sel?.instance?.id != selectedId) {
            selectedId = sel?.instance?.id
            prefs().edit().putString(KEY_LAST_SELECTED, selectedId).apply()
        }

        // 签名未变 → 不重建、不重播动画（onResume 空转直接返回）
        val sig = signature(rows, sel)
        if (sig == lastSignature) return
        lastSignature = sig

        var attention = 0
        for (row in rows) if (needsAttention(row)) attention++

        // 顶栏同步状态
        val fails = rows.count { it.status?.phase == MonitorStatusEntity.PHASE_FAIL }
        val running = refreshingAll ||
            rows.any { it.status?.phase == MonitorStatusEntity.PHASE_RUNNING }
        findViewById<TextView>(R.id.tv_header_status).text = when {
            rows.isEmpty() -> ""
            running -> getString(R.string.home_sync_running)
            fails > 0 -> getString(R.string.home_sync_fail, fails)
            else -> getString(R.string.home_sync_ok)
        }
        findViewById<View>(R.id.dot_header_sync).visibility =
            if (rows.isEmpty()) View.INVISIBLE else View.VISIBLE
        findViewById<View>(R.id.dot_header_sync).background?.setTint(
            getColor(
                when {
                    fails > 0 -> R.color.ui_error
                    running -> R.color.ui_warning
                    else -> R.color.hb_live
                },
            ),
        )

        // 欢迎区
        findViewById<TextView>(R.id.tv_home_date).text =
            SimpleDateFormat("M月d日 · EEE", Locale.CHINESE).format(Date())

        // 概览：轻量统计瓦
        findViewById<TextView>(R.id.home_stat_total).text = pad2(rows.size)
        findViewById<TextView>(R.id.home_stat_attention).apply {
            text = pad2(attention)
            setTextColor(getColor(if (attention > 0) R.color.ui_warning else R.color.hb_ink))
        }

        findViewById<View>(R.id.home_empty).visibility =
            if (rows.isEmpty()) View.VISIBLE else View.GONE

        renderSwitcher(rows, sel)
        renderHero(sel)
        renderOtherList(rows, sel)
    }

    /** 数据 + 选中 + 刷新态签名；不变则跳过重建。 */
    private fun signature(
        rows: List<MonitorRepository.HomeRow>,
        sel: MonitorRepository.HomeRow?,
    ): String = rows.joinToString("|") { r ->
        val p = r.snapshot?.primary()
        listOf(
            r.instance.id,
            r.instance.enabled.toString(),
            r.instance.lowThreshold.toString(),
            r.status?.phase.toString(),
            r.status?.lastAttemptAt.toString(),
            r.status?.lastError.toString(),
            r.snapshot?.fetchedAt.toString(),
            p?.remainingPercent.toString(),
            p?.currentValue.toString(),
        ).joinToString(":")
    } + "#" + (sel?.instance?.id ?: "-") + "#" + refreshingAll

    // ── 实例切换 chips ───────────────────────────────────────────────

    private fun renderSwitcher(rows: List<MonitorRepository.HomeRow>, sel: MonitorRepository.HomeRow?) {
        val scroll = findViewById<HorizontalScrollView>(R.id.switcher_scroll)
        val rowLl = findViewById<LinearLayout>(R.id.switcher_row)
        rowLl.removeAllViews()
        if (rows.size <= 1) {
            scroll.visibility = View.GONE
            return
        }
        scroll.visibility = View.VISIBLE
        rows.forEach { r ->
            val chip = TextView(this).apply {
                text = r.instance.name
                textSize = 12f
                includeFontPadding = false
                setPadding(dp(13), dp(9), dp(13), dp(9))
                if (sel != null && r.instance.id == sel.instance.id) {
                    setBackgroundResource(R.drawable.bg_hb_chip_sel)
                    setTextColor(getColor(R.color.hb_green_deep))
                } else {
                    setBackgroundResource(R.drawable.bg_hb_chip_off)
                    setTextColor(getColor(R.color.hb_chip_off_text))
                }
                setOnClickListener {
                    if (selectedId != r.instance.id) {
                        selectedId = r.instance.id
                        prefs().edit().putString(KEY_LAST_SELECTED, selectedId).apply()
                        lastSignature = null
                        renderHome()
                    }
                }
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = dp(7) }
            rowLl.addView(chip, lp)
        }
    }

    // ── 主监控 hero ─────────────────────────────────────────────────

    private fun renderHero(row: MonitorRepository.HomeRow?) {
        val hero = findViewById<View>(R.id.home_hero)
        findViewById<View>(R.id.balance_alert).visibility = View.GONE
        if (row == null) {
            hero.visibility = View.GONE
            return
        }
        hero.visibility = View.VISIBLE
        val inst = row.instance
        val isAmount = row.snapshot?.primary()?.type == MetricType.AMOUNT
        findViewById<View>(R.id.hero_quota).visibility = if (isAmount) View.GONE else View.VISIBLE
        findViewById<View>(R.id.hero_balance).visibility = if (isAmount) View.VISIBLE else View.GONE

        // 切换实例：整块轻淡入，不闪跳布局
        if (animOk()) {
            hero.alpha = 0f
            hero.animate().alpha(1f).setDuration(180L).start()
        } else {
            hero.alpha = 1f
        }
        bindHeroMenu(findViewById(R.id.btn_hero_more), inst.id)
        bindHeroMenu(findViewById(R.id.btn_hero_more_balance), inst.id)
        if (isAmount) renderBalanceHero(row) else renderQuotaHero(row)
        renderAlertStrip(row)
    }

    private fun bindHeroMenu(anchor: View, monitorId: String) {
        anchor.setOnClickListener {
            val menu = PopupMenu(this, anchor)
            menu.menu.add(getString(R.string.home_more_view)).setOnMenuItemClickListener {
                openDetail(monitorId)
                true
            }
            menu.menu.add(getString(R.string.home_more_refresh)).setOnMenuItemClickListener {
                refreshOne(monitorId)
                true
            }
            menu.show()
        }
    }

    private fun openDetail(monitorId: String) {
        startActivity(
            Intent(this, MonitorDetailActivity::class.java)
                .putExtra(MonitorDetailActivity.EXTRA_MONITOR_ID, monitorId),
        )
    }

    /** 额度型：圆环（沿用主指标口径）+ 状态大字 + 动态时间窗口 + 重置行。 */
    private fun renderQuotaHero(row: MonitorRepository.HomeRow) {
        val inst = row.instance
        val snap = row.snapshot
        val status = row.status
        val adapter = MonitorAdapterRegistry.require(inst.sourceId)
        val isGlm = inst.sourceId == QuotaSourceCatalog.GLM

        findViewById<View>(R.id.icon_quota_bg).background?.setTint(
            getColor(if (isGlm) R.color.hb_mint_on_ink else R.color.hb_ds_badge_bg),
        )
        findViewById<TextView>(R.id.icon_quota_letter).apply {
            text = platformShort(inst.sourceId)
            setTextColor(getColor(if (isGlm) R.color.hb_green_deep else R.color.hb_ds_badge_ink))
        }
        findViewById<TextView>(R.id.hero_name).text = inst.name
        findViewById<TextView>(R.id.hero_sub).text =
            adapter.displayName() + " · " + statusShort(row)

        val gauge = findViewById<QuotaGaugeView>(R.id.hero_gauge)
        gauge.setStyle(9f, 26f, 9.5f)
        gauge.setColors(
            R.color.hb_green_ring, R.color.hb_ring_track, R.color.hb_ink, R.color.hb_muted,
        )
        gauge.setLabel(getString(R.string.home_gauge_caption))

        val pct = snap?.primary()?.remainingPercent?.toInt()
        val state = when {
            !inst.enabled -> HeroState.DISABLED
            status?.phase == MonitorStatusEntity.PHASE_RUNNING -> HeroState.RUNNING
            status?.phase == MonitorStatusEntity.PHASE_FAIL -> HeroState.FAIL
            snap == null -> HeroState.WAIT
            pct != null && pct < inst.lowThreshold -> HeroState.LOW
            else -> HeroState.GOOD
        }
        findViewById<TextView>(R.id.tv_quota_state).apply {
            text = when (state) {
                HeroState.GOOD -> getString(R.string.home_state_good)
                HeroState.LOW -> getString(R.string.home_state_low)
                HeroState.FAIL -> getString(R.string.home_state_fail)
                HeroState.WAIT -> getString(R.string.home_state_wait)
                HeroState.DISABLED -> getString(R.string.home_state_disabled)
                HeroState.RUNNING -> getString(R.string.home_state_running)
            }
            setTextColor(
                getColor(
                    when (state) {
                        HeroState.GOOD -> R.color.hb_green_deep
                        HeroState.LOW -> R.color.ui_warning
                        HeroState.FAIL -> R.color.ui_error
                        else -> R.color.hb_muted
                    },
                ),
            )
        }
        findViewById<TextView>(R.id.tv_quota_hint).text = when (state) {
            HeroState.GOOD, HeroState.RUNNING -> getString(R.string.home_quota_hint_good)
            HeroState.LOW -> getString(R.string.home_quota_hint_low)
            HeroState.FAIL ->
                status?.lastError?.takeIf { it.isNotBlank() } ?: getString(R.string.home_state_fail)
            HeroState.WAIT -> getString(R.string.home_hint_wait)
            HeroState.DISABLED -> getString(R.string.home_hint_disabled)
        }
        findViewById<View>(R.id.hero_quota).alpha = if (state == HeroState.DISABLED) 0.6f else 1f
        gauge.setPercent(pct ?: 0)

        // 时间窗口：有几条渲染几条（不做固定两窗假设）
        val windows = findViewById<LinearLayout>(R.id.quota_windows)
        val resetRow = findViewById<View>(R.id.quota_reset_row)
        windows.removeAllViews()
        val metrics = snap?.metrics().orEmpty().filter { it.type != MetricType.AMOUNT }
        val showWindows =
            state != HeroState.WAIT && state != HeroState.DISABLED && metrics.isNotEmpty()
        windows.visibility = if (showWindows) View.VISIBLE else View.GONE
        resetRow.visibility = windows.visibility
        if (!showWindows) return

        val inflater = LayoutInflater.from(this)
        metrics.forEachIndexed { i, m ->
            val v = inflater.inflate(R.layout.item_quota_window, windows, false)
            v.findViewById<TextView>(R.id.win_label).text =
                m.label.ifBlank { adapter.displayName() }
            v.findViewById<TextView>(R.id.win_reset).text =
                if (m.resetAt > 0L) QuotaFormat.resetText(m.resetAt) else ""
            val bar = v.findViewById<SlimBarView>(R.id.win_bar)
            bar.setFraction(((m.remainingPercent ?: 0.0) / 100.0).toFloat())
            bar.setColor(
                if (m.remainingPercent != null && m.remainingPercent!! < inst.lowThreshold) {
                    R.color.ui_warning
                } else {
                    R.color.hb_green_ring
                },
            )
            v.findViewById<TextView>(R.id.win_foot).text = when {
                m.remainingPercent != null -> getString(
                    R.string.home_win_foot_used,
                    (100 - m.remainingPercent!!.toInt()).toString(),
                    m.remainingPercent!!.toInt().toString(),
                )
                else -> getString(
                    R.string.home_win_foot_count,
                    QuotaFormat.number(m.currentValue.toLong()),
                )
            }
            if (i > 0) {
                val lp = v.layoutParams as LinearLayout.LayoutParams
                lp.topMargin = dp(10)
                v.layoutParams = lp
            }
            windows.addView(v)
        }
        val earliest = metrics.map { it.resetAt }.filter { it > 0L }.minOrNull()
        findViewById<TextView>(R.id.tv_reset_value).text =
            earliest?.let { QuotaFormat.resetText(it) } ?: "—"
    }

    /** 余额型：深色主视觉，可用余额为最大数字；不做百分比伪装。 */
    private fun renderBalanceHero(row: MonitorRepository.HomeRow) {
        val inst = row.instance
        val snap = row.snapshot
        val status = row.status
        val adapter = MonitorAdapterRegistry.require(inst.sourceId)
        val isGlm = inst.sourceId == QuotaSourceCatalog.GLM
        val metrics = snap?.metrics().orEmpty()
        val primary = metrics.firstOrNull { it.isPrimary } ?: metrics.firstOrNull()
        // 赠送行：优先取 granted_second（DeepSeek 三指标），兜底取任一非主 AMOUNT（GLM）
        val granted = primary?.let { p ->
            metrics.firstOrNull { m -> m !== p && m.id == "granted_second" }
                ?: metrics.firstOrNull { m -> m !== p && m.type == MetricType.AMOUNT }
        }
        val thr = inst.lowThreshold.toDouble()

        findViewById<View>(R.id.icon_balance_bg).background?.setTint(
            getColor(if (isGlm) R.color.hb_mint_on_ink else R.color.hb_ds_badge_bg),
        )
        findViewById<TextView>(R.id.icon_balance_letter).apply {
            text = platformShort(inst.sourceId)
            setTextColor(getColor(if (isGlm) R.color.hb_green_deep else R.color.hb_ds_badge_ink))
        }
        findViewById<TextView>(R.id.balance_name).text = inst.name
        findViewById<TextView>(R.id.balance_sub).text =
            adapter.displayName() + " · " + statusShort(row)

        val state = when {
            !inst.enabled -> BalanceState.DISABLED
            status?.phase == MonitorStatusEntity.PHASE_RUNNING -> BalanceState.RUNNING
            status?.phase == MonitorStatusEntity.PHASE_FAIL -> BalanceState.FAIL
            snap == null -> BalanceState.WAIT
            primary != null && primary.currentValue < 0 -> BalanceState.DEBT
            primary != null && primary.currentValue < thr -> BalanceState.LOW
            else -> BalanceState.OK
        }

        // 状态胶囊：文字 + 颜色双通道（不只靠颜色）
        findViewById<TextView>(R.id.tv_balance_tag).apply {
            visibility = if (state == BalanceState.WAIT) View.GONE else View.VISIBLE
            text = "● " + when (state) {
                BalanceState.OK -> getString(R.string.home_state_balance_ok)
                BalanceState.LOW -> getString(R.string.home_state_balance_low)
                BalanceState.DEBT -> getString(R.string.home_state_balance_debt)
                BalanceState.FAIL -> getString(R.string.home_state_fail)
                BalanceState.DISABLED -> getString(R.string.home_state_disabled)
                BalanceState.RUNNING -> getString(R.string.home_state_running)
                BalanceState.WAIT -> ""
            }
            background?.setTint(
                getColor(
                    when (state) {
                        BalanceState.LOW -> R.color.hb_warn_soft
                        BalanceState.DEBT -> R.color.hb_err_soft
                        BalanceState.FAIL -> R.color.hb_err_soft
                        else -> R.color.hb_chip_off
                    },
                ),
            )
            setTextColor(
                getColor(
                    when (state) {
                        BalanceState.LOW -> R.color.hb_warn
                        BalanceState.DEBT -> R.color.hb_err
                        BalanceState.FAIL -> R.color.hb_err
                        else -> R.color.hb_chip_off_text
                    },
                ),
            )
        }
        findViewById<View>(R.id.hero_balance).alpha = if (state == BalanceState.DISABLED) 0.7f else 1f

        val value = primary?.currentValue
        val symbol = QuotaFormat.currencySymbol(primary?.unit)
        findViewById<TextView>(R.id.tv_balance_symbol).text =
            if (value != null && value < 0) "−$symbol" else symbol
        findViewById<TextView>(R.id.tv_balance_amount).text =
            if (value == null) "—" else String.format(Locale.US, "%,.2f", abs(value))
        findViewById<TextView>(R.id.tv_balance_note).text =
            snap?.let { getString(R.string.home_updated_note, QuotaFormat.clock(it.fetchedAt)) }
                ?: getString(R.string.home_note_wait)

        // 充值/赠送拆分：API 只给总额 + 赠送（含于总额）→ 只展示赠送行，不虚构充值余额
        findViewById<View>(R.id.balance_granted_row).visibility =
            if (granted != null) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.tv_granted_value).text =
            granted?.let { QuotaFormat.moneyUnit(it.unit, it.currentValue) } ?: ""

        // 预警线：底部信息行，明确表达距离
        findViewById<TextView>(R.id.tv_threshold_value).text = QuotaFormat.moneyYuan(thr)
        findViewById<TextView>(R.id.tv_threshold_gap).text = when {
            primary == null -> ""
            primary.currentValue < 0 -> getString(R.string.home_gap_debt)
            primary.currentValue < thr -> getString(R.string.home_gap_below)
            else -> getString(R.string.home_gap_prefix)
        }
        findViewById<TextView>(R.id.tv_threshold_gap_value).apply {
            when {
                primary == null -> text = ""
                primary.currentValue < 0 -> {
                    text = QuotaFormat.moneyYuan(-primary.currentValue)
                    setTextColor(getColor(R.color.hb_err))
                }
                primary.currentValue < thr -> {
                    text = QuotaFormat.moneyYuan(thr - primary.currentValue)
                    setTextColor(getColor(R.color.hb_warn))
                }
                else -> {
                    text = QuotaFormat.moneyYuan(primary.currentValue - thr)
                    setTextColor(getColor(R.color.hb_green_deep))
                }
            }
        }

        renderBalanceTrend(row, primary, thr)
    }

    /** 趋势 + 燃尽：曲线表达“花钱的速度”，文案表达“还能用多久”。 */
    private fun renderBalanceTrend(row: MonitorRepository.HomeRow, primary: MonitorMetric?, thr: Double) {
        val spark = findViewById<SparklineView>(R.id.spark_balance)
        val burnRow = findViewById<View>(R.id.burn_row)
        if (primary == null) {
            spark.visibility = View.GONE
            burnRow.visibility = View.GONE
            return
        }
        val since = System.currentTimeMillis() - TrendMath.DAY_MS * 7
        val samples = MonitorRepository.trendOf(this, row.instance.id, since)
            .mapNotNull { e -> e.value?.let { TrendMath.Sample(e.time, it) } }
        val burn = TrendMath.burn(samples, System.currentTimeMillis())
        val points = burn.spark.map { it.value }

        spark.visibility = if (points.size >= 2) View.VISIBLE else View.GONE
        if (points.size >= 2) {
            spark.setData(points)
            spark.setTint(getColor(if (primary.currentValue < thr) R.color.hb_warn else R.color.hb_green_deep))
        }

        val left = burn.daysLeft(primary.currentValue, thr)
        burnRow.visibility = if (left == null) View.GONE else View.VISIBLE
        if (left != null) {
            findViewById<TextView>(R.id.tv_burn_today).text = getString(
                R.string.home_burn_today,
                burn.todaySpend?.let { QuotaFormat.moneyUnit(primary.unit, it) } ?: "—",
            )
            findViewById<TextView>(R.id.tv_burn_avg).text = getString(
                R.string.home_burn_avg,
                burn.avgDailySpend?.let { QuotaFormat.moneyUnit(primary.unit, it) } ?: "—",
            )
            findViewById<TextView>(R.id.tv_burn_left).apply {
                text = getString(R.string.home_burn_left, TrendMath.daysLabel(left))
                setTextColor(getColor(if (left <= 7.0) R.color.hb_warn else R.color.hb_muted))
            }
        }
    }

    /** 余额状态提示条：只在余额型且有明确结论时出现。 */
    private fun renderAlertStrip(row: MonitorRepository.HomeRow) {
        val strip = findViewById<View>(R.id.balance_alert)
        val primary = row.snapshot?.primary()
        if (primary?.type != MetricType.AMOUNT) {
            strip.visibility = View.GONE
            return
        }
        val status = row.status
        val state = when {
            status?.phase == MonitorStatusEntity.PHASE_FAIL -> "fail"
            primary.currentValue < 0 -> "error"
            primary.currentValue < row.instance.lowThreshold.toDouble() -> "warn"
            else -> "ok"
        }
        strip.visibility = View.VISIBLE
        findViewById<TextView>(R.id.tv_alert_title).text = when (state) {
            "ok" -> getString(R.string.home_alert_ok_title)
            "warn" -> getString(R.string.home_alert_warn_title)
            "error" -> getString(R.string.home_alert_error_title)
            else -> getString(R.string.home_alert_fail_title)
        }
        findViewById<TextView>(R.id.tv_alert_body).text = when (state) {
            "ok" -> getString(R.string.home_alert_ok_body)
            "warn" -> getString(
                R.string.home_alert_warn_body,
                QuotaFormat.moneyUnit(primary?.unit, row.instance.lowThreshold.toDouble()),
            )
            "error" -> getString(R.string.home_alert_error_body)
            else ->
                status?.lastError?.takeIf { it.isNotBlank() } ?: getString(R.string.home_state_fail)
        }
        if (state == "ok") {
            strip.visibility = View.GONE
            return
        }
        // warn/error：正文追加燃尽预估；fail：右侧给重试入口
        if (state == "warn" || state == "error") {
            val since = System.currentTimeMillis() - TrendMath.DAY_MS * 7
            val samples = MonitorRepository.trendOf(this, row.instance.id, since)
                .mapNotNull { e -> e.value?.let { TrendMath.Sample(e.time, it) } }
            val left = TrendMath.burn(samples, System.currentTimeMillis())
                .daysLeft(primary?.currentValue ?: 0.0, row.instance.lowThreshold.toDouble())
            if (left != null) {
                findViewById<TextView>(R.id.tv_alert_body).append(
                    getString(R.string.home_alert_burn_suffix, TrendMath.daysLabel(left)),
                )
            }
        }
        findViewById<TextView>(R.id.tv_alert_cta).apply {
            if (state == "fail") {
                visibility = View.VISIBLE
                text = getString(R.string.home_alert_cta_retry)
                setOnClickListener { refreshOne(row.instance.id) }
            } else {
                visibility = View.GONE
                setOnClickListener(null)
            }
        }
        findViewById<TextView>(R.id.tv_alert_tag).text = when (state) {
            "ok" -> getString(R.string.home_alert_tag_ok)
            "warn" -> getString(R.string.home_alert_tag_warn)
            "error" -> getString(R.string.home_alert_tag_error)
            else -> getString(R.string.home_alert_tag_fail)
        }
        findViewById<TextView>(R.id.tv_alert_icon).apply {
            background?.setTint(getColor(R.color.hb_alert_icon_bg))
            setTextColor(
                getColor(if (state == "error" || state == "fail") R.color.ui_error else R.color.hb_alert_icon_ink),
            )
        }
    }

    // ── 其他监控：轻量列表 ───────────────────────────────────────────

    private fun renderOtherList(rows: List<MonitorRepository.HomeRow>, sel: MonitorRepository.HomeRow?) {
        val section = findViewById<View>(R.id.other_section)
        val others = rows.filter { sel == null || it.instance.id != sel.instance.id }
        section.visibility = if (others.isEmpty()) View.GONE else View.VISIBLE
        if (others.isEmpty()) return
        findViewById<TextView>(R.id.tv_other_count).text =
            getString(R.string.home_other_count, others.size)

        val list = findViewById<LinearLayout>(R.id.home_list)
        list.removeAllViews()
        val inflater = LayoutInflater.from(this)
        others.forEachIndexed { i, row ->
            val v = inflater.inflate(R.layout.item_home_other, list, false)
            val inst = row.instance
            val primary = row.snapshot?.primary()
            val isAmount = primary?.type == MetricType.AMOUNT
            val isGlm = inst.sourceId == QuotaSourceCatalog.GLM

            v.findViewById<View>(R.id.row_badge_bg).background?.setTint(
                getColor(if (isGlm) R.color.hb_badge_bg else R.color.hb_ds_badge_bg),
            )
            v.findViewById<TextView>(R.id.row_badge).apply {
                text = platformShort(inst.sourceId)
                setTextColor(getColor(if (isGlm) R.color.hb_badge_ink else R.color.hb_ds_badge_ink))
            }
            v.findViewById<TextView>(R.id.row_name).text = inst.name
            v.findViewById<TextView>(R.id.row_sub).text =
                getString(if (isAmount) R.string.home_sub_balance else R.string.home_sub_quota)

            v.findViewById<TextView>(R.id.row_value).text = when {
                !inst.enabled -> getString(R.string.home_state_disabled)
                primary == null -> "—"
                isAmount -> QuotaFormat.moneyCompact(primary.currentValue)
                primary.remainingPercent != null ->
                    primary.remainingPercent!!.toInt().toString() + "%"
                else -> "—"
            }

            val attention = needsAttention(row)
            v.findViewById<TextView>(R.id.row_caption).apply {
                when {
                    !inst.enabled -> {
                        text = getString(R.string.home_hint_disabled)
                        setTextColor(getColor(R.color.hb_caption))
                    }
                    attention -> {
                        val failed = row.status?.phase == MonitorStatusEntity.PHASE_FAIL
                        text = if (failed) {
                            getString(R.string.home_state_fail)
                        } else {
                            getString(
                                if (isAmount) {
                                    R.string.home_state_balance_low
                                } else {
                                    R.string.home_state_low
                                },
                            )
                        }
                        setTextColor(getColor(if (failed) R.color.ui_error else R.color.ui_warning))
                    }
                    else -> {
                        text = getString(
                            if (isAmount) R.string.home_cap_balance else R.string.home_cap_quota,
                        )
                        setTextColor(getColor(R.color.hb_caption))
                    }
                }
            }

            v.findViewById<View>(R.id.row_dot).background?.setTint(
                getColor(
                    when {
                        row.status?.phase == MonitorStatusEntity.PHASE_FAIL -> R.color.ui_error
                        attention -> R.color.ui_warning
                        row.snapshot != null -> R.color.hb_live
                        else -> R.color.hb_chevron
                    },
                ),
            )
            if (!inst.enabled) v.alpha = 0.55f
            v.setOnClickListener { openDetail(inst.id) }
            list.addView(v)
            if (i < others.size - 1) {
                val divider = View(this)
                divider.layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(1),
                )
                divider.setBackgroundColor(getColor(R.color.hb_list_divider))
                list.addView(divider)
            }
        }
    }

    // ── 判定与小工具 ─────────────────────────────────────────────────

    /** 需要留意：刷新失败，或主指标低于该实例自己的预警线（停用不计）。 */
    private fun needsAttention(row: MonitorRepository.HomeRow): Boolean {
        val inst = row.instance
        if (!inst.enabled) return false
        if (row.status?.phase == MonitorStatusEntity.PHASE_FAIL) return true
        val primary = row.snapshot?.primary() ?: return false
        return if (primary.type == MetricType.AMOUNT) {
            primary.currentValue < inst.lowThreshold.toDouble()
        } else {
            primary.remainingPercent != null && primary.remainingPercent!! < inst.lowThreshold
        }
    }

    private fun platformShort(sourceId: String): String = when (sourceId) {
        QuotaSourceCatalog.GLM -> "GL"
        QuotaSourceCatalog.DEEPSEEK -> "DS"
        else -> sourceId.take(2).uppercase(Locale.US)
    }

    private fun statusShort(row: MonitorRepository.HomeRow): String = when {
        !row.instance.enabled -> getString(R.string.home_state_disabled)
        row.status?.phase == MonitorStatusEntity.PHASE_RUNNING -> getString(R.string.home_state_running)
        row.status?.phase == MonitorStatusEntity.PHASE_FAIL -> getString(R.string.home_state_fail)
        row.status?.phase == MonitorStatusEntity.PHASE_OK ->
            "上次刷新 " + QuotaFormat.clock(row.status.lastAttemptAt)
        else -> "等待首次刷新"
    }

    private fun applyInsets() {
        if (Build.VERSION.SDK_INT >= 35) {
            findViewById<View>(R.id.home_root).setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(
                    dp(20) + bars.left,
                    dp(18) + bars.top,
                    dp(20) + bars.right,
                    dp(36) + bars.bottom,
                )
                WindowInsets.CONSUMED
            }
        } else {
            findViewById<View>(R.id.home_root).setPadding(dp(20), dp(18), dp(20), dp(36))
        }
    }

    private enum class HeroState { GOOD, LOW, FAIL, WAIT, DISABLED, RUNNING }

    private enum class BalanceState { OK, LOW, DEBT, FAIL, WAIT, DISABLED, RUNNING }

    private companion object {
        const val KEY_LAST_SELECTED = "home_selected_monitor"
    }
}

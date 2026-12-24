package com.glmquota.widget

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorStatusEntity
import com.glmquota.widget.data.RefreshEngine
import com.glmquota.widget.data.TrendMath
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.QBState
import com.glmquota.widget.ui.QBTheme
import com.glmquota.widget.ui.components.QBBrandBadge
import com.glmquota.widget.ui.components.QBFluidBar
import com.glmquota.widget.ui.components.QBFluidLevel
import com.glmquota.widget.ui.components.QBFluidRing
import com.glmquota.widget.ui.components.QBInlineNotice
import com.glmquota.widget.ui.components.QBMetricRow
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSecondaryButton
import com.glmquota.widget.ui.components.QBSparkline
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.QBStatusChip
import com.glmquota.widget.ui.qbAnimatedFloat
import com.glmquota.widget.ui.rememberReducedMotion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 首页（v1.20 · 全量 Compose）：
 *  - 双 Hero（剩余额度圆环 + 账户余额大数字）+ 实例切换 + 实例列表；
 *  - 数字滚动 / 圆环与条形动画由 QBMotion 统一驱动，设置页可开启「减少动效」；
 *  - 刷新结果走内联通知，不再使用 Toast。
 */
class QuotaConfigActivity : ComponentActivity() {

    /** Compose 侧注册的重载入口，onResume 时触发（返回页面 / 刷新后同步）。 */
    private var reloadHook: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        setContent {
            QBTheme {
                HomeScreen(registerReload = { reloadHook = it })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        reloadHook?.invoke()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7001)
        }
    }

    companion object {
        const val KEY_LAST_SELECTED = "home_selected_monitor"
    }
}

/** Hero 状态（额度卡 / 余额卡共用词表）。 */
private enum class HeroState { GOOD, LOW, FAIL, WAIT, DISABLED, RUNNING, DEBT }

@Composable
private fun heroWord(state: HeroState): String = when (state) {
    HeroState.GOOD -> stringResource(R.string.home_state_good)
    HeroState.LOW -> stringResource(R.string.home_state_low)
    HeroState.FAIL -> stringResource(R.string.home_state_fail)
    HeroState.WAIT -> stringResource(R.string.home_state_wait)
    HeroState.DISABLED -> stringResource(R.string.home_state_disabled)
    HeroState.RUNNING -> stringResource(R.string.home_state_running)
    HeroState.DEBT -> stringResource(R.string.home_state_balance_debt)
}

/** 六态语气映射：FAIL 用红（WARN 语气），DEBT 用深红。 */
private fun heroQBState(state: HeroState): QBState = when (state) {
    HeroState.GOOD -> QBState.OK
    HeroState.LOW -> QBState.LOW
    HeroState.FAIL -> QBState.WARN
    HeroState.DEBT -> QBState.DEBT
    HeroState.RUNNING -> QBState.RUNNING
    HeroState.WAIT, HeroState.DISABLED -> QBState.OK
}

@Composable
private fun HomeScreen(registerReload: (() -> Unit) -> Unit) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()
    val main = remember { Handler(Looper.getMainLooper()) }
    val prefs = remember { ctx.getSharedPreferences("glm_quota_prefs", Context.MODE_PRIVATE) }

    var rows by remember { mutableStateOf<List<MonitorRepository.HomeRow>>(emptyList()) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var burnState by remember { mutableStateOf<TrendMath.Burn?>(null) }
    var burnRank by remember { mutableStateOf<List<BurnRank>>(emptyList()) }
    var refreshingAll by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val syncingText = stringResource(R.string.home_sync_running)

    fun computeBurn(row: MonitorRepository.HomeRow?): TrendMath.Burn? {
        val snap = row?.snapshot ?: return null
        val primary = snap.primary() ?: return null
        if (primary.type != MetricType.AMOUNT) return null
        val since = System.currentTimeMillis() - TrendMath.DAY_MS * 7
        val samples = MonitorRepository.trendOf(ctx, row.instance.id, since)
            .map { TrendMath.Sample(it.time, it.value ?: 0.0) }
        return TrendMath.burn(samples, System.currentTimeMillis())
    }

    fun computeBurnRank(list: List<MonitorRepository.HomeRow>): List<BurnRank> {
        val now = System.currentTimeMillis()
        val since = now - TrendMath.DAY_MS
        val ranks = list.mapNotNull { row ->
            val snap = row.snapshot ?: return@mapNotNull null
            val primary = snap.primary() ?: return@mapNotNull null
            if (primary.type == MetricType.AMOUNT) {
                val samples = MonitorRepository.trendOf(ctx, row.instance.id, now - TrendMath.DAY_MS * 7)
                    .map { TrendMath.Sample(it.time, it.value ?: 0.0) }
                val spent = TrendMath.spentSince(samples, since)
                if (spent <= 0.0) null else BurnRank(row.instance.id, row.instance.name, spent)
            } else {
                // v1.34：余量型按「本周周额度已用 %」排行（100 − 周窗口剩余百分比）。
                val weekly = MonitorMetric.weeklyOf(snap.metrics()) ?: return@mapNotNull null
                val used = 100.0 - (weekly.remainingPercent ?: return@mapNotNull null)
                if (used <= 0.0) null else BurnRank(row.instance.id, row.instance.name, used, percent = true)
            }
        }
        return ranks.sortedWith(compareBy<BurnRank> { it.percent }.thenByDescending { it.amount })
    }

    fun load() {
        val loaded = MonitorRepository.homeRows(ctx)
        rows = loaded
        val remembered = prefs.getString(QuotaConfigActivity.KEY_LAST_SELECTED, null)
        val sel = loaded.firstOrNull { it.instance.id == remembered && it.instance.enabled }
            ?: loaded.firstOrNull { it.instance.enabled }
            ?: loaded.firstOrNull()
        if (sel != null && sel.instance.id != selectedId) selectedId = sel.instance.id
        burnState = computeBurn(loaded.firstOrNull { it.instance.id == selectedId } ?: sel)
        burnRank = computeBurnRank(loaded)
    }

    fun pick(id: String) {
        selectedId = id
        prefs.edit().putString(QuotaConfigActivity.KEY_LAST_SELECTED, id).apply()
        burnState = computeBurn(rows.firstOrNull { it.instance.id == id })
    }

    fun postRefreshOutcome(outcome: com.glmquota.widget.data.RefreshEngine.Outcome) {
        refreshingAll = false
        notice = outcome.message
        load()
        main.postDelayed({ notice = null }, 4000L)
    }

    fun refreshAll() {
        if (refreshingAll) return
        refreshingAll = true
        notice = syncingText
        Thread {
            val outcome = RefreshEngine.manualRefreshAll(ctx)
            main.post { postRefreshOutcome(outcome) }
        }.start()
    }

    fun refreshOne(id: String) {
        if (refreshingAll) return
        refreshingAll = true
        notice = syncingText
        Thread {
            val outcome = RefreshEngine.manualRefreshOne(ctx, id)
            main.post { postRefreshOutcome(outcome) }
        }.start()
    }

    LaunchedEffect(Unit) { load() }
    registerReload { load() }

    val selRow = rows.firstOrNull { it.instance.id == selectedId } ?: rows.firstOrNull()
    val fails = rows.count { it.status?.phase == MonitorStatusEntity.PHASE_FAIL }
    val running = refreshingAll || rows.any { it.status?.phase == MonitorStatusEntity.PHASE_RUNNING }
    val attention = rows.count { needsAttention(it) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(qb.bg)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = QB.Space.s5),
    ) {
        Spacer(Modifier.height(QB.Space.s3 + QB.Space.s2))
        HomeHeader(
            running = running,
            fails = fails,
            onSettings = { ctx.startActivity(Intent(ctx, SettingsActivity::class.java)) },
            onRefresh = { refreshAll() },
            refreshing = refreshingAll,
        )
        if (rows.isNotEmpty()) {
            Spacer(Modifier.height(QB.Space.s2))
            SummaryStrip(total = rows.size, attention = attention)
        }
        if (burnRank.isNotEmpty()) {
            Spacer(Modifier.height(QB.Space.s2))
            BurnRankCard(items = burnRank, onOpen = { openDetail(ctx, it) })
        }
        notice?.let {
            Spacer(Modifier.height(QB.Space.s2))
            QBInlineNotice(it)
        }
        if (rows.isEmpty()) {
            Spacer(Modifier.height(QB.Space.s5))
            Text(
                stringResource(R.string.home_empty),
                color = qb.muted,
                fontSize = QB.Type.body,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(QB.Space.s3))
            QBPrimaryButton(stringResource(R.string.action_add_monitor)) {
                ctx.startActivity(Intent(ctx, AddMonitorActivity::class.java))
            }
        } else {
            Spacer(Modifier.height(QB.Space.s3))
            if (rows.size > 1) {
                SwitchChips(rows = rows, selectedId = selectedId ?: "", onPick = { pick(it) })
                Spacer(Modifier.height(QB.Space.s3))
            }
            selRow?.let { row ->
                // 余额型只出余额 Hero，百分比型只出配额 Hero，不再两张叠着渲染。
                val isAmount = row.snapshot?.primary()?.type == MetricType.AMOUNT
                if (isAmount) {
                    HeroBalanceCard(
                        row = row,
                        burn = burnState,
                        reduced = reduced,
                        onRefresh = { refreshOne(row.instance.id) },
                    )
                } else {
                    HeroQuotaCard(row = row, reduced = reduced, onRefresh = { refreshOne(row.instance.id) })
                }
                Spacer(Modifier.height(QB.Space.s3))
            }
            Spacer(Modifier.height(QB.Space.s4))
            SectionTitle(stringResource(R.string.home_section_main), rows.size)
            Spacer(Modifier.height(QB.Space.s2))
            rows.forEach { row ->
                InstanceRow(row = row) { openDetail(ctx, row.instance.id) }
                Spacer(Modifier.height(QB.Space.s2))
            }
            Spacer(Modifier.height(QB.Space.s2))
            QBSecondaryButton(
                text = stringResource(R.string.action_add_monitor),
                height = 44.dp,
            ) { ctx.startActivity(Intent(ctx, AddMonitorActivity::class.java)) }
        }
        Spacer(Modifier.height(36.dp))
    }
}

private fun openDetail(ctx: Context, id: String) {
    val activity = ctx as? ComponentActivity ?: return
    activity.startActivity(
        Intent(activity, MonitorDetailActivity::class.java)
            .putExtra(MonitorDetailActivity.EXTRA_MONITOR_ID, id),
    )
    QBMotion.openWithTransition(activity)
}

// ── 头部 ────────────────────────────────────────────────────────────────────

@Composable
private fun HomeHeader(
    running: Boolean,
    fails: Int,
    onSettings: () -> Unit,
    onRefresh: () -> Unit,
    refreshing: Boolean,
) {
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()
    val dateText = remember {
        SimpleDateFormat("M月d日 · EEE", Locale.CHINESE).format(Date())
    }
    val syncText = when {
        running -> stringResource(R.string.home_sync_running)
        fails > 0 -> stringResource(R.string.home_sync_fail, fails)
        else -> stringResource(R.string.home_sync_ok)
    }
    val dotColor by animateColorAsState(
        targetValue = when {
            running -> qb.warn
            fails > 0 -> qb.err
            else -> qb.btn
        },
        animationSpec = if (reduced) snap() else tween(QBMotion.FAST),
        label = "syncDot",
    )

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(dateText, color = qb.caption, fontSize = QB.Type.caption)
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Spacer(Modifier.width(QB.Space.s1))
                Text(syncText, color = qb.muted, fontSize = QB.Type.caption)
            }
        }
        HeaderPill(stringResource(R.string.action_settings), onSettings)
        Spacer(Modifier.width(QB.Space.s2))
        HeaderPill(
            if (refreshing) stringResource(R.string.home_sync_running) else stringResource(R.string.action_refresh),
            onRefresh,
            enabled = !refreshing,
        )
    }
    Spacer(Modifier.height(QB.Space.s1))
    Text(stringResource(R.string.home_subtitle), color = qb.muted, fontSize = QB.Type.caption)
}

@Composable
private fun HeaderPill(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    val qb = LocalQBColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(QB.Radius.small))
            .background(qb.tile)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = QB.Space.s3, vertical = QB.Space.s2),
    ) {
        Text(text, color = if (enabled) qb.muted else qb.caption, fontSize = QB.Type.caption)
    }
}

@Composable
private fun SummaryStrip(total: Int, attention: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
        SummaryTile(
            label = stringResource(R.string.home_summary_total),
            unit = stringResource(R.string.home_summary_total_unit),
            target = total.toFloat(),
            tone = Color.Unspecified,
            modifier = Modifier.weight(1f),
        )
        SummaryTile(
            label = stringResource(R.string.home_summary_attention),
            unit = stringResource(R.string.home_summary_attention_unit),
            target = attention.toFloat(),
            tone = Color.Unspecified,
            attention = attention > 0,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SummaryTile(
    label: String,
    unit: String,
    target: Float,
    tone: Color,
    modifier: Modifier = Modifier,
    attention: Boolean = false,
) {
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()
    val animated = qbAnimatedFloat(target, reduced, QBMotion.NUMBER)
    val valueTone = when {
        tone != Color.Unspecified -> tone
        attention -> qb.warn
        else -> qb.ink
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(17.dp))
            .background(qb.tile)
            .padding(horizontal = QB.Space.s3, vertical = QB.Space.s2),
    ) {
        Text(label, color = qb.muted, fontSize = QB.Type.caption)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                animated.value.roundToInt().toString(),
                style = QB.Type.numeric(QB.Type.title),
                color = valueTone,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(4.dp))
            Text(unit, color = qb.caption, fontSize = QB.Type.caption)
        }
    }
}

// ── 实例切换 chips ──────────────────────────────────────────────────────────

@Composable
private fun SwitchChips(rows: List<MonitorRepository.HomeRow>, selectedId: String, onPick: (String) -> Unit) {
    val qb = LocalQBColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
        rows.forEach { row ->
            val selected = row.instance.id == selectedId
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(QB.Radius.button))
                    .background(if (selected) qb.runSoft else qb.tile)
                    .clickable { onPick(row.instance.id) }
                    .padding(horizontal = QB.Space.s3, vertical = QB.Space.s2),
            ) {
                Text(
                    row.instance.name,
                    color = if (selected) qb.btnInk else qb.muted,
                    fontSize = QB.Type.caption,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, count: Int) {
    val qb = LocalQBColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = qb.ink, fontSize = QB.Type.section, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(QB.Space.s2))
        Text("$count", color = qb.caption, fontSize = QB.Type.caption)
        Spacer(Modifier.weight(1f))
        Text(stringResource(R.string.home_section_switch_hint), color = qb.caption, fontSize = QB.Type.caption)
    }
}

// ── Hero：剩余额度 ──────────────────────────────────────────────────────────

@Composable
private fun HeroQuotaCard(row: MonitorRepository.HomeRow, reduced: Boolean, onRefresh: () -> Unit) {
    val qb = LocalQBColors.current
    val inst = row.instance
    val snap = row.snapshot
    val phase = row.status?.phase ?: MonitorStatusEntity.PHASE_IDLE
    val pct = snap?.primary()?.takeIf { it.type != MetricType.AMOUNT }?.remainingPercent
    val low = inst.lowThreshold

    val state = when {
        !inst.enabled -> HeroState.DISABLED
        phase == MonitorStatusEntity.PHASE_RUNNING -> HeroState.RUNNING
        phase == MonitorStatusEntity.PHASE_FAIL -> HeroState.FAIL
        snap == null -> HeroState.WAIT
        pct != null && pct < low -> HeroState.LOW
        else -> HeroState.GOOD
    }
    val showWindows = state != HeroState.WAIT && state != HeroState.DISABLED
    val windows = snap?.metrics()?.filter { it.type != MetricType.AMOUNT } ?: emptyList()

    HeroCardShell(decoTone = qb.deco, dimmed = state == HeroState.DISABLED) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.home_quota_kicker),
                color = qb.caption,
                fontSize = 10.sp,
                letterSpacing = 1.2.sp,
            )
            Spacer(Modifier.weight(1f))
            if (state != HeroState.WAIT && state != HeroState.DISABLED) {
                QBStatusChip(state = heroQBState(state), label = heroWord(state))
            }
        }
        Spacer(Modifier.height(QB.Space.s3))
        Row(verticalAlignment = Alignment.CenterVertically) {
            QBFluidRing(
                percent = pct?.toFloat(),
                label = stringResource(R.string.home_gauge_caption),
                tone = QBFluid.toneFor(
                    percent = pct?.toFloat(),
                    threshold = low.toFloat(),
                    failed = state == HeroState.FAIL,
                ),
                size = 118.dp,
                stroke = 9.dp,
                reduced = reduced,
                modifier = Modifier.alpha(if (pct == null) 0f else 1f),
            )
            Spacer(Modifier.width(QB.Space.s4))
            Column(Modifier.weight(1f)) {
                val hint = when (state) {
                    HeroState.GOOD -> stringResource(R.string.home_quota_hint_good)
                    HeroState.LOW -> stringResource(R.string.home_quota_hint_low)
                    HeroState.FAIL -> row.status?.lastError?.ifBlank { null }
                        ?: stringResource(R.string.home_state_fail)
                    HeroState.WAIT -> stringResource(R.string.home_hint_wait)
                    HeroState.DISABLED -> stringResource(R.string.home_hint_disabled)
                    HeroState.RUNNING -> stringResource(R.string.home_state_running)
                    HeroState.DEBT -> ""
                }
                Text(
                    hint,
                    color = when (state) {
                        HeroState.GOOD -> qb.success
                        HeroState.LOW -> qb.warn
                        HeroState.FAIL -> qb.err
                        else -> qb.muted
                    },
                    fontSize = QB.Type.caption,
                    lineHeight = 17.sp,
                )
            }
        }
        if (showWindows && windows.isNotEmpty()) {
            Spacer(Modifier.height(QB.Space.s3))
            windows.forEach { m ->
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            m.label.ifBlank { m.id.removeSuffix("_main") },
                            color = qb.ink,
                            fontSize = QB.Type.caption,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(QuotaFormat.resetText(m.resetAt), color = qb.caption, fontSize = QB.Type.caption)
                    }
                    Spacer(Modifier.height(4.dp))
                    QBFluidBar(
                        fraction = ((m.remainingPercent ?: 0.0) / 100.0).toFloat(),
                        tone = QBFluid.toneFor(
                            percent = m.remainingPercent?.toFloat(),
                            threshold = low.toFloat(),
                        ),
                        reduced = reduced,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        m.remainingPercent?.let {
                            stringResource(
                                R.string.home_win_foot_used,
                                (100 - it).roundToInt().toString(),
                                it.roundToInt().toString(),
                            )
                        } ?: stringResource(R.string.home_win_foot_count, QuotaFormat.number(m.currentValue.toLong())),
                        color = qb.muted,
                        fontSize = QB.Type.caption,
                    )
                    Spacer(Modifier.height(QB.Space.s2))
                }
            }
            val earliest = windows.filter { it.resetAt > 0 }.minByOrNull { it.resetAt }
            if (earliest != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.home_reset_label), color = qb.caption, fontSize = QB.Type.caption)
                    Spacer(Modifier.weight(1f))
                    Text(QuotaFormat.resetText(earliest.resetAt), color = qb.muted, fontSize = QB.Type.caption)
                }
            }
        }
    }
}

// ── Hero：账户余额 ──────────────────────────────────────────────────────────

@Composable
private fun HeroBalanceCard(
    row: MonitorRepository.HomeRow,
    burn: TrendMath.Burn?,
    reduced: Boolean,
    onRefresh: () -> Unit,
) {
    val qb = LocalQBColors.current
    val inst = row.instance
    val snap = row.snapshot
    val phase = row.status?.phase ?: MonitorStatusEntity.PHASE_IDLE
    val metrics = snap?.metrics() ?: emptyList()
    val primary = snap?.primary()
    val cur = primary?.takeIf { it.type == MetricType.AMOUNT }?.currentValue
    val low = inst.lowThreshold

    val state = when {
        !inst.enabled -> HeroState.DISABLED
        phase == MonitorStatusEntity.PHASE_RUNNING -> HeroState.RUNNING
        phase == MonitorStatusEntity.PHASE_FAIL -> HeroState.FAIL
        snap == null || cur == null -> HeroState.WAIT
        cur < 0 -> HeroState.DEBT
        cur < low -> HeroState.LOW
        else -> HeroState.GOOD
    }
    val granted = metrics.firstOrNull { it !== primary && it.id == "granted_second" }
        ?: metrics.firstOrNull { it !== primary && it.type == MetricType.AMOUNT }
    val sparkPoints = burn?.spark?.map { it.value.toFloat() } ?: emptyList()
    val leftDays = if (cur != null) burn?.daysLeft(cur, low.toDouble()) else null

    HeroCardShell(decoTone = qb.decoAlt, dimmed = state == HeroState.DISABLED) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.home_amount_label), color = qb.caption, fontSize = QB.Type.caption)
            Spacer(Modifier.weight(1f))
            if (state != HeroState.WAIT && state != HeroState.DISABLED) {
                QBStatusChip(state = heroQBState(state), label = heroWord(state))
            }
        }
        Spacer(Modifier.height(QB.Space.s2))
        if (cur != null) {
            val animated = qbAnimatedFloat(abs(cur).toFloat(), reduced, QBMotion.NUMBER)
            Row(verticalAlignment = Alignment.Bottom) {
                if (cur < 0) {
                    Text("−", color = qb.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(2.dp))
                }
                Text(
                    QuotaFormat.currencySymbol(primary?.unit),
                    color = qb.muted,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    String.format(Locale.US, "%,.2f", animated.value.toDouble()),
                    style = QB.Type.numeric(QB.Type.display),
                    color = qb.ink,
                    fontWeight = FontWeight.Bold,
                )
            }
        } else {
            Text(stringResource(R.string.home_note_wait), color = qb.muted, fontSize = QB.Type.body)
        }
        Spacer(Modifier.height(QB.Space.s2))
        Text(
            if (snap == null || snap.fetchedAt <= 0) {
                stringResource(R.string.home_note_wait)
            } else {
                stringResource(R.string.home_updated_note, QuotaFormat.clock(snap.fetchedAt))
            },
            color = qb.caption,
            fontSize = QB.Type.caption,
        )
        if (cur != null && low > 0) {
            // 余额型：不出现 % / 圆环 / 进度条 / 倒计时 —— 只用液面高度 + 预警水位线
            Spacer(Modifier.height(QB.Space.s3))
            QBFluidLevel(
                level = QBFluid.amountLevel(cur, low.toDouble()),
                tone = QBFluid.toneFor(
                    daysLeft = leftDays,
                    threshold = low.toFloat(),
                    negative = cur < 0,
                    failed = state == HeroState.FAIL,
                ),
                height = 56.dp,
                reduced = reduced,
                warningLine = QBFluid.warningLine(low.toDouble(), cur),
            )
        }
        granted?.let {
            Spacer(Modifier.height(QB.Space.s1))
            QBMetricRow(
                label = stringResource(R.string.home_granted_label),
                value = QuotaFormat.moneyUnit(it.unit, it.currentValue),
            )
        }
        if (cur != null) {
            Spacer(Modifier.height(QB.Space.s1))
            BalanceThresholdRow(cur = cur, low = low.toDouble())
        }
        if (sparkPoints.size >= 2) {
            Spacer(Modifier.height(QB.Space.s3))
            QBSparkline(
                points = sparkPoints,
                stroke = if (cur != null && cur < low) qb.warn else qb.btn,
                fill = true,
            )
            Spacer(Modifier.height(QB.Space.s2))
            burn?.todaySpend?.let {
                QBMetricRow(label = stringResource(R.string.home_burn_today, QuotaFormat.moneyYuan(it)), value = "")
            }
            burn?.avgDailySpend?.let {
                QBMetricRow(label = stringResource(R.string.home_burn_avg, QuotaFormat.moneyYuan(it)), value = "")
            }
            leftDays?.let {
                QBMetricRow(
                    label = stringResource(R.string.home_burn_left, TrendMath.daysLabel(it)),
                    value = "",
                    valueTone = if (it <= 7.0) qb.warn else qb.success,
                )
            }
        }
        if (primary?.type == MetricType.AMOUNT && (state == HeroState.FAIL || state == HeroState.DEBT || state == HeroState.LOW)) {
            val showBurnSuffix = state == HeroState.LOW && leftDays != null
            val title = when (state) {
                HeroState.FAIL -> stringResource(R.string.home_alert_fail_title)
                HeroState.DEBT -> stringResource(R.string.home_alert_error_title)
                else -> stringResource(R.string.home_alert_warn_title)
            }
            val tag = when (state) {
                HeroState.FAIL -> stringResource(R.string.home_alert_tag_fail)
                HeroState.DEBT -> stringResource(R.string.home_alert_tag_error)
                else -> stringResource(R.string.home_alert_tag_warn)
            }
            val bodyBase = when (state) {
                HeroState.FAIL -> row.status?.lastError?.ifBlank { null } ?: ""
                HeroState.DEBT -> stringResource(R.string.home_alert_error_body)
                else -> stringResource(R.string.home_alert_warn_body, QuotaFormat.moneyYuan(low.toDouble()))
            }
            val body = if (showBurnSuffix) {
                bodyBase + stringResource(R.string.home_alert_burn_suffix, TrendMath.daysLabel(leftDays))
            } else {
                bodyBase
            }
            Spacer(Modifier.height(QB.Space.s3))
            AlertStrip(
                fail = state == HeroState.FAIL,
                tag = tag,
                title = title,
                body = body,
                retry = state == HeroState.FAIL,
                onRetry = onRefresh,
            )
        }
    }
}

@Composable
private fun BalanceThresholdRow(cur: Double, low: Double) {
    val qb = LocalQBColors.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.home_threshold_label), color = qb.muted, fontSize = QB.Type.caption)
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                QuotaFormat.moneyYuan(low),
                style = QB.Type.numeric(QB.Type.body),
                color = qb.ink,
                fontWeight = FontWeight.SemiBold,
            )
            val gap = low - cur
            when {
                gap < 0 -> Text(
                    stringResource(R.string.home_gap_debt) + " " + QuotaFormat.moneyYuan(abs(gap)),
                    color = qb.err,
                    fontSize = QB.Type.caption,
                )
                cur < low -> Text(
                    stringResource(R.string.home_gap_below) + " " + QuotaFormat.moneyYuan(abs(gap)),
                    color = qb.warn,
                    fontSize = QB.Type.caption,
                )
                else -> Text(
                    stringResource(R.string.home_gap_prefix) + " " + QuotaFormat.moneyYuan(gap),
                    color = qb.success,
                    fontSize = QB.Type.caption,
                )
            }
        }
    }
}

// ── 卡片外壳 / 提醒条 / 实例行 ──────────────────────────────────────────────

@Composable
private fun HeroCardShell(decoTone: Color, dimmed: Boolean, content: @Composable () -> Unit) {
    val qb = LocalQBColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(QB.Radius.xl))
            .background(qb.surface)
            .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.xl)),
    ) {
        // 角部装饰色块（旧 bg_hb_hero_* 的 deco 圆）：右上溢出裁切
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 40.dp, y = (-46).dp)
                .size(130.dp)
                .clip(CircleShape)
                .background(decoTone),
        )
        Column(modifier = Modifier.padding(QB.Space.s4).alpha(if (dimmed) 0.6f else 1f)) {
            content()
        }
    }
}

@Composable
private fun AlertStrip(fail: Boolean, tag: String, title: String, body: String, retry: Boolean, onRetry: () -> Unit) {
    val qb = LocalQBColors.current
    val fg = if (fail) qb.err else qb.warn
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(qb.warnSoft)
            .padding(QB.Space.s3),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(qb.surface),
                contentAlignment = Alignment.Center,
            ) {
                Text("!", color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(QB.Space.s2))
            Text(title, color = qb.ink, fontSize = QB.Type.body, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text(tag, color = fg, fontSize = QB.Type.caption, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(QB.Space.s1))
        Text(body, color = qb.muted, fontSize = QB.Type.caption, lineHeight = 17.sp)
        if (retry) {
            Spacer(Modifier.height(QB.Space.s2))
            Text(
                stringResource(R.string.home_alert_cta_retry),
                color = fg,
                fontSize = QB.Type.caption,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(QB.Radius.small))
                    .clickable { onRetry() }
                    .padding(vertical = 4.dp, horizontal = QB.Space.s1),
            )
        }
    }
}

@Composable
private fun InstanceRow(row: MonitorRepository.HomeRow, onOpen: () -> Unit) {
    val qb = LocalQBColors.current
    val reduced = rememberReducedMotion()
    val inst = row.instance
    val snap = row.snapshot
    val phase = row.status?.phase ?: MonitorStatusEntity.PHASE_IDLE
    val primary = snap?.primary()
    val pct = primary?.takeIf { it.type != MetricType.AMOUNT }?.remainingPercent

    val dotColor by animateColorAsState(
        targetValue = when {
            phase == MonitorStatusEntity.PHASE_FAIL -> qb.err
            snap == null -> qb.muted
            pct != null && pct < inst.lowThreshold -> qb.warn
            else -> qb.success
        },
        animationSpec = if (reduced) snap() else tween(QBMotion.FAST),
        label = "rowDot",
    )
    val chipState: QBState? = when {
        !inst.enabled || phase == MonitorStatusEntity.PHASE_RUNNING -> null
        phase == MonitorStatusEntity.PHASE_FAIL -> QBState.WARN
        primary?.type == MetricType.AMOUNT && primary.currentValue < 0 -> QBState.DEBT
        primary?.type == MetricType.AMOUNT && primary.currentValue < inst.lowThreshold -> QBState.LOW
        primary?.type != MetricType.AMOUNT && pct != null && pct < inst.lowThreshold -> QBState.LOW
        else -> null
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(QB.Radius.card))
            .background(qb.surface)
            .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.card))
            .clickable { onOpen() }
            .padding(horizontal = QB.Space.s3, vertical = QB.Space.s3)
            .alpha(if (inst.enabled) 1f else 0.6f),
    ) {
        QBBrandBadge(inst.sourceId, size = 34.dp)
        Spacer(Modifier.width(QB.Space.s3))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(inst.name, color = qb.ink, fontSize = QB.Type.body, fontWeight = FontWeight.SemiBold)
                chipState?.let {
                    Spacer(Modifier.width(QB.Space.s2))
                    QBStatusChip(
                        state = it,
                        label = when (it) {
                            QBState.WARN -> stringResource(R.string.home_state_fail)
                            QBState.DEBT -> stringResource(R.string.home_state_balance_debt)
                            else -> stringResource(R.string.home_state_low)
                        },
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                statusShort(inst.enabled, phase, row.status),
                color = qb.muted,
                fontSize = QB.Type.caption,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(QB.Space.s2))
        Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
        Spacer(Modifier.width(QB.Space.s2))
        Text("›", color = qb.caption, fontSize = 16.sp)
    }
}

@Composable
private fun statusShort(enabled: Boolean, phase: Int, status: MonitorStatusEntity?): String = when {
    !enabled -> stringResource(R.string.home_state_disabled)
    phase == MonitorStatusEntity.PHASE_RUNNING -> stringResource(R.string.home_state_running)
    phase == MonitorStatusEntity.PHASE_FAIL -> "异常：" + (status?.lastError?.ifBlank { null } ?: "刷新失败")
    status != null && status.lastAttemptAt > 0 -> "上次刷新 " + QuotaFormat.clock(status.lastAttemptAt)
    else -> stringResource(R.string.home_note_wait)
}

/** 与旧口径一致：停用不参与提醒；失败或低于预警线算「需要留意」。 */
private fun needsAttention(row: MonitorRepository.HomeRow): Boolean {
    if (!row.instance.enabled) return false
    val phase = row.status?.phase ?: MonitorStatusEntity.PHASE_IDLE
    if (phase == MonitorStatusEntity.PHASE_FAIL) return true
    val primary = row.snapshot?.primary() ?: return false
    return if (primary.type == MetricType.AMOUNT) {
        primary.currentValue < row.instance.lowThreshold
    } else {
        primary.remainingPercent != null && primary.remainingPercent < row.instance.lowThreshold
    }
}

// ── 消耗榜（v1.33 建 · v1.34 余量型按周额度）────────────────────────────────

private data class BurnRank(val id: String, val name: String, val amount: Double, val percent: Boolean = false)

@Composable
private fun BurnRankCard(items: List<BurnRank>, onOpen: (String) -> Unit) {
    val qb = LocalQBColors.current
    val amountItems = items.filter { !it.percent }.sortedByDescending { it.amount }.take(5)
    val quotaItems = items.filter { it.percent }.sortedByDescending { it.amount }.take(5)
    if (amountItems.isEmpty() && quotaItems.isEmpty()) return
    QBSectionCard(title = stringResource(R.string.home_burn_rank_title)) {
        Text(stringResource(R.string.home_burn_rank_note), color = qb.muted, fontSize = QB.Type.caption)
        if (amountItems.isNotEmpty()) {
            Spacer(Modifier.height(QB.Space.s2))
            Text(stringResource(R.string.home_burn_rank_group_amount), color = qb.muted, fontSize = QB.Type.caption)
            BurnRankGroup(amountItems, onOpen)
        }
        if (quotaItems.isNotEmpty()) {
            Spacer(Modifier.height(QB.Space.s2))
            Text(stringResource(R.string.home_burn_rank_group_quota), color = qb.muted, fontSize = QB.Type.caption)
            BurnRankGroup(quotaItems, onOpen)
        }
    }
}

@Composable
private fun BurnRankGroup(items: List<BurnRank>, onOpen: (String) -> Unit) {
    val qb = LocalQBColors.current
    val max = items.maxOf { it.amount }.takeIf { it > 0.0 } ?: 1.0
    items.forEachIndexed { i, it ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(QB.Radius.small))
                .clickable { onOpen(it.id) }
                .padding(vertical = QB.Space.s1),
        ) {
            Text(
                "${i + 1}",
                color = if (i == 0) qb.warn else qb.caption,
                fontSize = QB.Type.caption,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(18.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(it.name, color = qb.ink, fontSize = QB.Type.body, maxLines = 1)
                Spacer(Modifier.height(3.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(qb.tile),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth((it.amount / max).toFloat())
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(qb.btn),
                    )
                }
            }
            Spacer(Modifier.width(QB.Space.s3))
            Text(
                if (it.percent) String.format(Locale.US, "%.1f%%", it.amount) else QuotaFormat.moneyYuan(it.amount),
                color = qb.ink,
                fontSize = QB.Type.body,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

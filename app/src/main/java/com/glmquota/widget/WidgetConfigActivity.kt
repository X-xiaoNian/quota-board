package com.glmquota.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.adapter.ServerAgentAdapter
import com.glmquota.widget.adapter.SourceCategory
import com.glmquota.widget.adapter.SourceRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.WidgetBindingEntity
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.QBTheme
import com.glmquota.widget.ui.components.QBBrandBadge
import com.glmquota.widget.ui.components.QBElevatedCard
import com.glmquota.widget.ui.components.QBIcon
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.QBSegmented
import com.glmquota.widget.ui.components.QBToggle
import com.glmquota.widget.ui.components.QBTopBar
import kotlin.math.roundToInt

/**
 * 小组件配置（v1.36 · Design System v3）：
 *  - 顶部实时预览所选实例在 4×2 桌面卡的呈现形态；
 *  - 勾选列表自动区分余额型与额度型预警线单位，使用统一矢量勾选标；
 *  - 自动轮换开关复用公共 QBToggle。
 */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setContent {
            QBTheme {
                ConfigScreen(
                    appWidgetId = appWidgetId,
                    onClose = {
                        val ok = appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID
                        if (ok) {
                            setResult(
                                RESULT_OK,
                                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                            )
                        }
                        finish()
                        QBMotion.closeWithTransition(this)
                    },
                )
            }
        }
    }
}

@Composable
private fun ConfigScreen(appWidgetId: Int, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    val invalid = appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID

    val rows = remember { MonitorRepository.homeRows(ctx).filter { it.instance.enabled } }
    var selected by rememberSaveable {
        mutableStateOf(
            MonitorRepository.binding(ctx, appWidgetId)?.ids()?.toSet().orEmpty(),
        )
    }
    var autoRotate by rememberSaveable { mutableStateOf(WidgetPrefs.autoRotate(ctx, appWidgetId)) }
    var overviewMode by rememberSaveable { mutableStateOf(WidgetPrefs.overviewMode(ctx, appWidgetId)) }

    LaunchedEffect(invalid) { if (invalid) onClose() }
    if (invalid) {
        Box(Modifier.fillMaxSize().background(qb.bg))
        return
    }

    fun save() {
        val ids = selected.toList()
        val binding = if (ids.size == 1) {
            WidgetBindingEntity.single(appWidgetId, ids[0])
        } else {
            WidgetBindingEntity.overview(appWidgetId, ids)
        }
        MonitorRepository.saveBinding(ctx, binding)
        WidgetPrefs.setAutoRotate(ctx, appWidgetId, autoRotate)
        WidgetPrefs.setOverviewMode(ctx, appWidgetId, overviewMode && ids.size >= 2)
        RefreshScheduler.ensureScheduled(ctx)
        WidgetUpdater.updateAll(ctx)
        onClose()
    }

    val pickedRows = rows.filter { it.instance.id in selected }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(qb.bg)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = QB.Space.s5),
    ) {
        Spacer(Modifier.height(QB.Space.s4))
        QBTopBar(
            title = "配置 4×2 桌面小组件",
            subtitle = bindingHint(selected.size),
            onBack = onClose,
        )
        Spacer(Modifier.height(QB.Space.s4))

        // 实时预览卡
        BindingPreviewCard(
            pickedRows = pickedRows,
            autoRotate = autoRotate,
            overviewMode = overviewMode && pickedRows.size >= 2,
        )
        Spacer(Modifier.height(QB.Space.s4))

        QBSectionCard(title = "选择要展示的监控") {
            if (rows.isEmpty()) {
                Text(
                    "还没有启用中的监控，先回到主界面添加一个。",
                    color = qb.muted,
                    fontSize = QB.Type.caption,
                )
            } else {
                rows.forEachIndexed { idx, row ->
                    val m = row.instance
                    val picked = m.id in selected
                    val primary = row.snapshot?.primary()
                    val threshText = when {
                        SourceRegistry.byId(m.sourceId)?.category == SourceCategory.CLOUD_ACCOUNT ->
                            "赠金到期 · " + (primary
                                ?.takeIf { it.type == MetricType.DURATION }
                                ?.let { WidgetServerFormat.countdownText(it.currentValue) }
                                ?: "待锚定")
                        SourceRegistry.byId(m.sourceId)?.category == SourceCategory.SERVER_NODE ->
                            "内存 / CPU / 磁盘 · 预警 ≥${WidgetServerFormat.LOAD_ALERT_AT.roundToInt()}%"
                        primary?.type == MetricType.AMOUNT ->
                            "预警线 ${QuotaFormat.moneyUnit(primary.unit, m.lowThreshold.toDouble())}"
                        else -> "低量阈值 ${m.lowThreshold}%"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(QB.Radius.input))
                            .clickable {
                                selected = if (picked) selected - m.id else selected + m.id
                            }
                            .padding(vertical = 10.dp),
                    ) {
                        QBBrandBadge(m.sourceId, size = 34.dp)
                        Spacer(Modifier.width(QB.Space.s3))
                        Column(Modifier.weight(1f)) {
                            Text(
                                m.name,
                                color = qb.ink,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${SourceRegistry.byId(m.sourceId)?.displayName ?: m.sourceId} · $threshText",
                                color = qb.muted,
                                fontSize = 11.sp,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (picked) qb.btn else Color.Transparent)
                                .border(
                                    width = 1.5.dp,
                                    color = if (picked) qb.btn else qb.stroke,
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (picked) {
                                QBIcon(id = R.drawable.ic_qb_check, tint = qb.btnInk, size = 13.dp)
                            }
                        }
                    }
                    if (idx < rows.lastIndex) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(qb.stroke))
                    }
                }
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        if (selected.size >= 2) {
            QBSectionCard(title = "多实例展示模式") {
                QBSegmented(
                    options = listOf("单页轮播", "同屏总览（4行）"),
                    selectedIndex = if (overviewMode) 1 else 0,
                ) { idx -> overviewMode = idx == 1 }
                Spacer(Modifier.height(QB.Space.s2))
                Text(
                    if (overviewMode) "一屏同显最多 4 个监控：AI 余量/余额、服务器负载、云账户到期，点击任意行直达详情。"
                    else "一页展示 1 个完整圆环/余额大卡，支持定时自动轮换或点击边缘翻页。",
                    color = qb.muted,
                    fontSize = 11.sp,
                )
                if (!overviewMode || selected.size > 4) {
                    Spacer(Modifier.height(QB.Space.s3))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("自动轮换", color = qb.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(2.dp))
                            Text("定时自动切换到下一页", color = qb.muted, fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(QB.Space.s3))
                        QBToggle(checked = autoRotate) { autoRotate = it }
                    }
                }
            }
        }
        Spacer(Modifier.height(QB.Space.s5))
        QBPrimaryButton("完成并应用", height = 50.dp) { save() }
        Spacer(Modifier.height(36.dp))
    }
}

@Composable
private fun BindingPreviewCard(
    pickedRows: List<MonitorRepository.HomeRow>,
    autoRotate: Boolean,
    overviewMode: Boolean,
) {
    val qb = LocalQBColors.current
    val first = pickedRows.firstOrNull()
    val primary = first?.snapshot?.primary()
    val isAmount = primary?.type == MetricType.AMOUNT
    val firstCat = first?.let { SourceRegistry.byId(it.instance.sourceId)?.category }

    QBElevatedCard(
        glowColor = first?.let { QB.Brand.fg(it.instance.sourceId) } ?: qb.brand,
        radius = QB.Radius.xl,
    ) {
        if (first == null) {
            Text("4×2 预览", color = qb.muted, fontSize = 11.sp)
            Spacer(Modifier.height(4.dp))
            Text("请至少勾选 1 个监控实例", color = qb.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        } else if (overviewMode) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("余量看板 · 同屏总览", color = qb.ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("${pickedRows.size} 项同屏", color = qb.brand, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(QB.Space.s2))
            pickedRows.take(4).forEachIndexed { idx, row ->
                val p = row.snapshot?.primary()
                var valText = "—"
                var valTone: WidgetServerFormat.ToneKind = WidgetServerFormat.ToneKind.MUTED
                when {
                    p == null -> {}
                    SourceRegistry.byId(row.instance.sourceId)?.category == SourceCategory.SERVER_NODE -> {
                        val metrics = row.snapshot?.metrics().orEmpty()
                        fun pct(id: String) = metrics.firstOrNull { it.id == id }?.remainingPercent
                        val segs = WidgetServerFormat.serverMetricSegs(
                            pct(ServerAgentAdapter.METRIC_MEM),
                            pct(ServerAgentAdapter.METRIC_CPU),
                            pct(ServerAgentAdapter.METRIC_DISK_ROOT),
                            offline = false,
                            includeDisk = false,
                        )
                        valText = segs.joinToString(" · ") { it.text }
                        valTone = WidgetServerFormat.worstTone(segs.map { it.tone })
                    }
                    SourceRegistry.byId(row.instance.sourceId)?.category == SourceCategory.CLOUD_ACCOUNT -> {
                        val days = p.takeIf { it.type == MetricType.DURATION }?.currentValue
                        valText = WidgetServerFormat.countdownText(days)
                        valTone = WidgetServerFormat.expiryTone(days)
                    }
                    p.type == MetricType.AMOUNT -> {
                        valText = QuotaFormat.moneyUnit(p.unit, p.currentValue)
                        valTone = if (p.currentValue < 0) WidgetServerFormat.ToneKind.ERR else WidgetServerFormat.ToneKind.GOOD
                    }
                    else -> {
                        valText = "${p.remainingPercent?.roundToInt() ?: 0}%"
                        valTone = WidgetServerFormat.ToneKind.GOOD
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                ) {
                    QBBrandBadge(row.instance.sourceId, size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        row.instance.name,
                        color = qb.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        valText,
                        style = QB.Type.numeric(12.sp),
                        color = when (valTone) {
                            WidgetServerFormat.ToneKind.ERR -> qb.err
                            WidgetServerFormat.ToneKind.WARN -> qb.warn
                            WidgetServerFormat.ToneKind.GOOD -> qb.success
                            else -> qb.muted
                        },
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (idx < pickedRows.take(4).lastIndex) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(qb.stroke))
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QBBrandBadge(first.instance.sourceId, size = 24.dp)
                Spacer(Modifier.width(QB.Space.s2))
                Text(
                    first.instance.name,
                    color = qb.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (pickedRows.size > 1) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(qb.tile)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            "1 / ${pickedRows.size}" + if (autoRotate) " · 自动" else "",
                            style = QB.Type.numeric(10.sp),
                            color = qb.secondary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            Spacer(Modifier.height(QB.Space.s3))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text(
                        when {
                            firstCat == SourceCategory.SERVER_NODE -> "服务器 · 负载三行"
                            firstCat == SourceCategory.CLOUD_ACCOUNT -> "云账户 · 到期倒计时"
                            isAmount -> "计费模式 · 余额大卡"
                            else -> "余量模式 · 圆环双窗口"
                        },
                        color = qb.muted,
                        fontSize = 11.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        when {
                            primary == null -> "等待首次刷新"
                            firstCat == SourceCategory.SERVER_NODE -> "${primary.remainingPercent?.roundToInt() ?: 0}%"
                            firstCat == SourceCategory.CLOUD_ACCOUNT ->
                                WidgetServerFormat.countdownText(primary.takeIf { it.type == MetricType.DURATION }?.currentValue)
                            isAmount -> QuotaFormat.moneyUnit(primary.unit, primary.currentValue)
                            else -> "${primary.remainingPercent?.roundToInt() ?: 0}%"
                        },
                        style = QB.Type.numeric(24.sp),
                        color = qb.ink,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text("4×2 玻璃卡", color = qb.caption, fontSize = 11.sp)
            }
        }
    }
}

private fun bindingHint(count: Int): String = when {
    count <= 0 -> "未选择监控：将使用默认启用实例或空态"
    count == 1 -> "单实例模式：卡片固定展示所选监控"
    else -> "已选 $count 个实例：一页一个完整视图，支持翻页与轮换"
}

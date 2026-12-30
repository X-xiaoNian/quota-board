package com.glmquota.widget.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.glmquota.widget.adapter.AdapterResult
import com.glmquota.widget.adapter.ServerAgentAdapter
import com.glmquota.widget.data.MonitorInstanceEntity
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

private data class HeartbeatPoint(
    val rttMs: Double,
    val rxKbps: Double,
    val txKbps: Double,
    val ok: Boolean,
)

/**
 * 服务器进阶雷达板块：
 *  - 实时心跳 ECG 波形：每 2.5 秒轻探针一次（可一键启停，切后台或离开页面自动停），实时滚屏展示 RTT 延迟与上下行网速；
 *  - Top 5 内存进程透视（纯 /proc 采集，兼容旧版探针自动隐藏）；
 *  - Docker 容器运行态透视（兼容无 Docker 主机自动隐藏）。
 */
@Composable
fun QBServerRadarSection(
    inst: MonitorInstanceEntity,
    initialMetrics: List<MonitorMetric>,
) {
    val qb = LocalQBColors.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var liveOn by remember(inst.id) { mutableStateOf(true) }
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var liveMetrics by remember(inst.id, initialMetrics) { mutableStateOf(initialMetrics) }
    val history = remember(inst.id) { mutableStateListOf<HeartbeatPoint>() }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // 预填初始快照作为第 1 个心跳点
    LaunchedEffect(inst.id) {
        if (history.isEmpty()) {
            val rtt = initialMetrics.firstOrNull { it.id == ServerAgentAdapter.METRIC_RTT }?.currentValue ?: 0.0
            val net = initialMetrics.firstOrNull { it.id == ServerAgentAdapter.METRIC_NET }
            if (rtt > 0.0 || net != null) {
                history.add(
                    HeartbeatPoint(
                        rttMs = rtt,
                        rxKbps = net?.currentValue ?: 0.0,
                        txKbps = net?.totalValue ?: 0.0,
                        ok = true,
                    ),
                )
            }
        }
    }

    // 实时 ECG 采样循环（每 2.5 秒拉取一次 /metrics，切后台或离开页面自动停止，不写库不扰乱历史表）
    LaunchedEffect(inst.id, liveOn, isResumed) {
        if (!liveOn || !isResumed) return@LaunchedEffect
        val adapter = ServerAgentAdapter()
        val host = inst.host
        if (host.isBlank()) return@LaunchedEffect
        val key = withContext(Dispatchers.IO) { inst.apiKey() }
        while (true) {
            val res = withContext(Dispatchers.IO) { adapter.fetch(key, host) }
            when (res) {
                is AdapterResult.Success -> {
                    liveMetrics = res.metrics
                    val rtt = res.metrics.firstOrNull { it.id == ServerAgentAdapter.METRIC_RTT }?.currentValue ?: 0.0
                    val net = res.metrics.firstOrNull { it.id == ServerAgentAdapter.METRIC_NET }
                    history.add(
                        HeartbeatPoint(
                            rttMs = rtt,
                            rxKbps = net?.currentValue ?: 0.0,
                            txKbps = net?.totalValue ?: 0.0,
                            ok = true,
                        ),
                    )
                }
                is AdapterResult.Failure -> {
                    history.add(HeartbeatPoint(rttMs = 0.0, rxKbps = 0.0, txKbps = 0.0, ok = false))
                }
            }
            while (history.size > 24) history.removeAt(0)
            delay(2500L)
        }
    }

    val latest = history.lastOrNull()
    val procs = remember(liveMetrics) {
        liveMetrics.filter { it.id.startsWith(ServerAgentAdapter.METRIC_PROC_PREFIX) }
    }
    val containers = remember(liveMetrics) {
        liveMetrics.filter { it.id.startsWith(ServerAgentAdapter.METRIC_DOCKER_PREFIX) }
    }
    val totalMemMb = remember(liveMetrics) {
        liveMetrics.firstOrNull { it.id == ServerAgentAdapter.METRIC_MEM }?.totalValue?.takeIf { it > 0.0 } ?: 1024.0
    }

    QBSectionCard(title = "实时雷达 · 心跳与进程") {
        // 顶部状态 + 实时开关
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val dotColor = when {
                    !liveOn -> qb.muted
                    latest?.ok == false -> qb.err
                    else -> qb.success
                }
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = when {
                        !liveOn -> "实时心跳已暂停"
                        latest == null -> "正在握手探针…"
                        !latest.ok -> "探针响应超时"
                        else -> String.format(
                            Locale.US,
                            "RTT %.0f ms · ↓ %.1f · ↑ %.1f KB/s",
                            latest.rttMs,
                            latest.rxKbps,
                            latest.txKbps,
                        )
                    },
                    style = QB.Type.numeric(12.sp),
                    color = if (latest?.ok == false) qb.err else qb.secondary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (liveOn) qb.brandSoft else qb.tile)
                    .qbPressable(haptic = true) { liveOn = !liveOn }
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    if (liveOn) "实时中" else "已暂停",
                    color = if (liveOn) qb.brand else qb.muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // ECG 实时心跳波形画布
        HeartbeatEcgCanvas(points = history.toList())

        // Top 5 内存进程
        if (procs.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text(
                "Top ${procs.size} 内存进程",
                color = qb.secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                procs.forEach { p ->
                    val frac = (p.currentValue / totalMemMb).toFloat().coerceIn(0.03f, 1f)
                    val pidText = if (p.totalValue > 0.0) "PID ${p.totalValue.roundToInt()}" else ""
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(qb.tile)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = p.label,
                                    color = qb.ink,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (pidText.isNotEmpty()) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = pidText,
                                        style = QB.Type.numeric(10.5.sp),
                                        color = qb.caption,
                                    )
                                }
                            }
                            Text(
                                text = String.format(Locale.US, "%.1f MiB", p.currentValue),
                                style = QB.Type.numeric(12.sp),
                                color = qb.brand,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.height(5.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.5.dp)
                                .clip(CircleShape)
                                .background(qb.stroke),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(frac)
                                    .height(3.5.dp)
                                    .clip(CircleShape)
                                    .background(qb.brand),
                            )
                        }
                    }
                }
            }
        }

        // Docker 容器运行态
        if (containers.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            val runningCount = containers.count { it.currentValue >= 0.5 }
            Text(
                "Docker 容器（$runningCount/${containers.size} 运行中）",
                color = qb.secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                containers.forEach { c ->
                    val isUp = c.currentValue >= 0.5
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(qb.tile)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isUp) qb.success else qb.muted),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = c.label,
                                color = qb.ink,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = c.unit.ifBlank { if (isUp) "running" else "stopped" },
                            color = if (isUp) qb.success else qb.muted,
                            fontSize = 11.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeartbeatEcgCanvas(points: List<HeartbeatPoint>) {
    val qb = LocalQBColors.current
    val shape = RoundedCornerShape(14.dp)
    val lineColor = if (points.lastOrNull()?.ok == false) qb.err else Color(0xFF10B981)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(74.dp)
            .clip(shape)
            .background(if (qb.isDark) Color(0xFF070C12) else qb.tile)
            .border(1.dp, qb.stroke, shape)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // 微妙横格线
        val gridColor = qb.stroke.copy(alpha = 0.55f)
        for (i in 1..2) {
            val y = h * i / 3f
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }

        if (points.isEmpty()) return@Canvas

        val maxRtt = (points.maxOfOrNull { it.rttMs } ?: 100.0).coerceAtLeast(40.0) * 1.25
        val slots = 24
        val stepX = w / (slots - 1).coerceAtLeast(1)
        val startSlot = (slots - points.size).coerceAtLeast(0)

        val linePath = Path()
        val fillPath = Path()
        var lastX = 0f
        var lastY = h * 0.5f

        points.forEachIndexed { idx, pt ->
            val x = (startSlot + idx) * stepX
            val norm = if (!pt.ok) 0.05f else (pt.rttMs / maxRtt).toFloat().coerceIn(0.08f, 0.92f)
            val y = h * (1f - norm)
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                val midX = (lastX + x) * 0.5f
                linePath.cubicTo(midX, lastY, midX, y, x, y)
                fillPath.cubicTo(midX, lastY, midX, y, x, y)
            }
            lastX = x
            lastY = y
        }
        fillPath.lineTo(lastX, h)
        fillPath.close()

        // 下方渐隐光晕
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
                startY = 0f,
                endY = h,
            ),
        )
        // 外发光主波
        drawPath(
            path = linePath,
            color = lineColor.copy(alpha = 0.30f),
            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // 锐利主心电线
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // 末端高亮脉冲点
        drawCircle(color = lineColor.copy(alpha = 0.32f), radius = 6.dp.toPx(), center = Offset(lastX, lastY))
        drawCircle(color = lineColor, radius = 3.dp.toPx(), center = Offset(lastX, lastY))
    }
}

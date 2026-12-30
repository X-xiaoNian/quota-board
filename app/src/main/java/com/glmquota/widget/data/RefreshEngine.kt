package com.glmquota.widget.data

import android.content.Context
import com.glmquota.widget.RefreshFeedback
import com.glmquota.widget.WidgetUpdater
import com.glmquota.widget.adapter.SourceRegistry
import com.glmquota.widget.adapter.AdapterResult
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * 多监控刷新引擎（v12，任务书 §5）：
 *
 *  - 全部操作以 monitorId 为单位；实例间状态/错误/历史/趋势完全隔离。
 *  - 自动与手动全部刷新：取全部启用实例，固定线程池并发上限 2。
 *  - 一个实例失败不影响其他实例；失败时保留上次成功快照（不写回）。
 *  - 手动刷新单个实例有 60s 冷却（按实例独立计算）。
 *  - 全局刷新动效沿用 RefreshFeedback（计数器：多实例并发时只在头尾切换一次）。
 */
object RefreshEngine {

    data class Outcome(val ok: Boolean, val message: String)

    private const val MANUAL_COOLDOWN_MS = 60_000L
    private const val HISTORY_KEEP = 20

    private val executor = Executors.newFixedThreadPool(4)
    private val running = AtomicInteger(0)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    fun isBusy(): Boolean = running.get() > 0

    /** 手动刷新冷却剩余毫秒（按实例独立）。 */
    fun cooldownRemaining(context: Context, monitorId: String): Long {
        val st = MonitorDatabase.dao(context).status(monitorId) ?: return 0L
        val passed = System.currentTimeMillis() - st.lastManualAt
        return (MANUAL_COOLDOWN_MS - passed).coerceAtLeast(0L)
    }

    /** 手动刷新单个实例（60s 冷却）。同步阻塞，调用方负责切线程。 */
    fun manualRefreshOne(context: Context, monitorId: String): Outcome {
        val remain = cooldownRemaining(context, monitorId)
        if (remain > 0L) {
            return Outcome(false, "刷新过于频繁，请 ${(remain + 999) / 1000} 秒后再试")
        }
        if (!inFlight.add(monitorId)) {
            return Outcome(false, "该实例正在刷新中")
        }
        enterGlobal(context)
        var ok = false
        return try {
            runOne(context, monitorId, "手动", markManual = true, deferPostWork = false).also { ok = it.ok }
        } catch (t: Throwable) {
            recordCrash(context, monitorId, t, "手动", deferPostWork = false).also { ok = it.ok }
        } finally {
            inFlight.remove(monitorId)
            exitGlobal(context, ok)
        }
    }

    /** 手动全部刷新：只刷启用实例（手动冷却只约束单实例刷新，不拦截全部刷新）。 */
    fun manualRefreshAll(context: Context): Outcome = refreshAllBlocking(context, "手动刷新")

    /** 定向手动刷新子集（供桌面 4×2 小组件使用）：单实例走 60s 冷却单刷，多实例仅刷新指定集合。 */
    fun manualRefreshSubset(context: Context, monitorIds: List<String>): Outcome {
        val distinct = monitorIds.distinct()
        if (distinct.isEmpty()) return manualRefreshAll(context)
        if (distinct.size == 1) return manualRefreshOne(context, distinct[0])
        return refreshAllBlocking(context, "小组件刷新", respectMinInterval = false, onlyIds = distinct.toSet())
    }

    /**
     * 自动刷新（Worker 调用）：全部启用实例，忽略手动冷却。
     * respectMinInterval = true 时按来源 minAutoRefreshMs 节流（Phase 2 云账户 2h 限频），
     * 距上次成功快照不足间隔的实例本轮跳过；手动刷新不受此限制。
     */
    fun refreshAllBlocking(
        context: Context,
        source: String,
        respectMinInterval: Boolean = false,
        onlyIds: Set<String>? = null,
    ): Outcome {
        val enabled = MonitorRepository.enabledMonitors(context)
        val all = if (onlyIds == null) enabled else enabled.filter { it.id in onlyIds }
        val targets = if (!respectMinInterval) all else {
            val dao = MonitorDatabase.dao(context)
            val now = System.currentTimeMillis()
            all.filter { m ->
                val minMs = SourceRegistry.byId(m.sourceId)?.minAutoRefreshMs ?: 0L
                if (minMs <= 0L) return@filter true
                val last = dao.snapshot(m.id)?.fetchedAt ?: 0L
                last == 0L || now - last >= minMs
            }
        }
        if (targets.isEmpty()) {
            return Outcome(true, if (all.isEmpty()) "暂无监控实例" else "全部实例均在刷新间隔内，本轮跳过")
        }
        enterGlobal(context)
        val results = ConcurrentHashMap<String, Outcome>()
        var okCount = 0
        try {
            val futures = targets.map { m ->
                executor.submit {
                    if (!inFlight.add(m.id)) {
                        results[m.id] = Outcome(true, "已在刷新中")
                        return@submit
                    }
                    results[m.id] = try {
                        runOne(context, m.id, source, markManual = false, deferPostWork = true)
                    } catch (t: Throwable) {
                        recordCrash(context, m.id, t, source, deferPostWork = true)
                    } finally {
                        inFlight.remove(m.id)
                    }
                }
            }
            futures.forEach { it.get() }
            okCount = results.values.count { it.ok }
            MonitorRepository.trimTrend(context)
            WidgetUpdater.updateAll(context)
        } finally {
            exitGlobal(context, okCount > 0)
        }
        val failCount = results.size - okCount
        val firstError = results.values.firstOrNull { !it.ok }?.message ?: ""
        val msg = when {
            failCount == 0 -> "✓ 全部更新成功（${results.size} 个实例）"
            okCount == 0 -> "✗ 全部失败：$firstError"
            else -> "成功 $okCount · 失败 $failCount（$firstError）"
        }
        return Outcome(okCount > 0, msg)
    }

    // ── 内部 ───────────────────────────────────────────────────────────

    private fun enterGlobal(context: Context) {
        if (running.incrementAndGet() == 1) RefreshFeedback.start(context)
    }

    private fun exitGlobal(context: Context, ok: Boolean) {
        if (running.decrementAndGet() == 0) RefreshFeedback.finish(context, ok)
    }

    /** 单实例刷新主体：失败抛出时由调用方 recordCrash 兜底。 */
    private fun runOne(
        context: Context,
        monitorId: String,
        source: String,
        markManual: Boolean,
        deferPostWork: Boolean,
    ): Outcome {
        val dao = MonitorDatabase.dao(context)
        val m = dao.monitor(monitorId) ?: return Outcome(false, "实例不存在")
        val now = System.currentTimeMillis()
        val prev = dao.status(monitorId) ?: MonitorStatusEntity.idle(monitorId)
        dao.upsertStatus(prev.copy(phase = MonitorStatusEntity.PHASE_RUNNING, lastAttemptAt = now, updatedAt = now))

        val adapter = MonitorAdapterRegistry.require(m.sourceId)
        val result = adapter.fetch(m.apiKey(), m.host, m.metaJson)
        val outcome: Outcome = when (result) {
            is AdapterResult.Success -> {
                val prevSnap = dao.snapshot(monitorId)
                dao.upsertSnapshot(MonitorSnapshotEntity.of(monitorId, result.level, result.metrics, now))
                dao.upsertStatus(
                    prev.copy(
                        phase = MonitorStatusEntity.PHASE_OK,
                        lastAttemptAt = now, lastError = "", lastErrorAt = 0L, updatedAt = now,
                    )
                )
                appendTrend(dao, monitorId, result.metrics, now)
                val msg = describe(result.metrics)
                dao.insertHistory(
                    MonitorHistoryEntity(monitorId = monitorId, time = now, source = source, ok = true, message = msg)
                )
                AlertNotifier.evaluate(context, m, prevSnap, result.metrics)
                Outcome(true, msg)
            }
            is AdapterResult.Failure -> {
                dao.upsertStatus(
                    prev.copy(
                        phase = MonitorStatusEntity.PHASE_FAIL,
                        lastAttemptAt = now, lastError = result.message, lastErrorAt = now, updatedAt = now,
                    )
                )
                dao.insertHistory(
                    MonitorHistoryEntity(
                        monitorId = monitorId, time = now, source = source,
                        ok = false, message = "${result.kind}：${result.message}",
                    )
                )
                AlertNotifier.evaluateFail(context, m, prev.phase, result.kind, result.message)
                Outcome(false, result.message)
            }
        }
        if (markManual) {
            dao.upsertStatus((dao.status(monitorId) ?: prev).copy(lastManualAt = now, updatedAt = now))
        }
        dao.trimHistory(monitorId, HISTORY_KEEP)
        if (!deferPostWork) {
            MonitorRepository.trimTrend(context)
            WidgetUpdater.updateAll(context)
        }
        return outcome
    }

    private fun recordCrash(
        context: Context,
        monitorId: String,
        t: Throwable,
        source: String,
        deferPostWork: Boolean,
    ): Outcome {
        val dao = MonitorDatabase.dao(context)
        val now = System.currentTimeMillis()
        val prev = dao.status(monitorId) ?: MonitorStatusEntity.idle(monitorId)
        val msg = t.message ?: t.javaClass.simpleName
        dao.upsertStatus(
            prev.copy(
                phase = MonitorStatusEntity.PHASE_FAIL,
                lastAttemptAt = now, lastError = msg, lastErrorAt = now, updatedAt = now,
            )
        )
        dao.insertHistory(MonitorHistoryEntity(monitorId = monitorId, time = now, source = source, ok = false, message = msg))
        dao.trimHistory(monitorId, HISTORY_KEEP)
        if (!deferPostWork) {
            WidgetUpdater.updateAll(context)
        }
        return Outcome(false, msg)
    }

    /** 主指标写趋势：COUNT 同时带百分比与数额，AMOUNT 只带金额，PERCENTAGE 只带百分比。 */
    private fun appendTrend(dao: MonitorDao, monitorId: String, metrics: List<MonitorMetric>, now: Long) {
        val main = MonitorMetric.primaryOf(metrics) ?: return
        val pct = main.remainingPercent?.toInt()
        val value = if (main.type == MetricType.PERCENTAGE) null else main.currentValue
        if (pct == null && value == null) return
        // v1.34：余量型同时记录周窗口剩余百分比（热力日历按周额度展示，不再用 5 小时窗口的 pct）。
        val weeklyPct = MonitorMetric.weeklyOf(metrics)?.remainingPercent?.toInt()
        dao.insertTrend(MonitorTrendEntity(monitorId = monitorId, time = now, pct = pct, value = value, weeklyPct = weeklyPct))
    }

    /** 历史摘要：最多两个指标，金额/数额按类型格式化。 */
    private fun describe(metrics: List<MonitorMetric>): String =
        metrics.take(2).joinToString(" · ") { m ->
            val v = when (m.type) {
                MetricType.AMOUNT -> com.glmquota.widget.QuotaFormat.moneyUnit(m.unit, m.currentValue)
                MetricType.COUNT ->
                    if (m.totalValue > 0) String.format(Locale.US, "%,.0f/%,.0f", m.currentValue, m.totalValue)
                    else String.format(Locale.US, "%,.0f", m.currentValue)
                MetricType.DURATION ->
                    // 到期型（Phase 2）：单位"天"展示倒计时；秒等其他量纲沿用数字格式
                    if (m.unit == "天") {
                        if (m.currentValue <= 0.0) "已到期"
                        else String.format(Locale.US, "剩 %,.0f 天", m.currentValue)
                    } else if (m.totalValue > 0) String.format(Locale.US, "%,.0f/%,.0f", m.currentValue, m.totalValue)
                    else String.format(Locale.US, "%,.0f", m.currentValue)
                MetricType.PERCENTAGE -> "${m.remainingPercent?.toInt() ?: 0}%"
                MetricType.USAGE_PERCENT -> {
                    // 负载型：直接展示占用百分比（数值越高越危险）
                    val pct = m.remainingPercent ?: m.currentValue.coerceIn(0.0, 100.0)
                    "${pct.toInt()}%"
                }
                MetricType.STATUS ->
                    if (m.currentValue == m.currentValue.toLong().toDouble()) {
                        if (m.unit.isNotBlank()) String.format(Locale.US, "%,.0f ${m.unit}", m.currentValue)
                        else String.format(Locale.US, "%,.0f", m.currentValue)
                    } else if (m.unit.isNotBlank()) String.format(Locale.US, "%,.1f ${m.unit}", m.currentValue)
                    else String.format(Locale.US, "%,.1f", m.currentValue)
            }
            if (m.label.isBlank()) v else "${m.label} $v"
        }
}

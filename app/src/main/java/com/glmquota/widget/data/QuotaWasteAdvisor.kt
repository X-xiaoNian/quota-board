package com.glmquota.widget.data

import com.glmquota.widget.adapter.SourceCategory
import com.glmquota.widget.adapter.SourceRegistry
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 「别浪费」防过期额度顾问（纯逻辑，零 Android 依赖，可全量单测）：
 * 扫描启用中的 AI 窗口型订阅（如 GLM / OpenCode Go / Command Code），
 * 当某个配额窗口即将重置且剩余比例依然可观时，按紧迫度排序并给出优先使用建议，
 * 避免高余量白白被窗口重置清零。
 */
object QuotaWasteAdvisor {

    private const val MIN_MS = 60_000L
    private const val HOUR_MS = 3_600_000L

    enum class WindowKind { SHORT, WEEKLY, MONTHLY }

    data class ExpiringQuota(
        val monitorId: String,
        val sourceId: String,
        val monitorName: String,
        val metricId: String,
        val windowLabel: String,
        val windowKind: WindowKind,
        val remainingPercent: Double,
        val resetAt: Long,
        val remainingMs: Long,
        val urgencyScore: Double,
    ) {
        val remainingPctInt: Int get() = remainingPercent.roundToInt().coerceIn(0, 100)
    }

    /** 判定指标所属的窗口周期类别。 */
    fun classifyWindow(metric: MonitorMetric): WindowKind = when {
        metric.id.contains("monthly", ignoreCase = true) || metric.label.contains("月") -> WindowKind.MONTHLY
        metric.id.contains("weekly", ignoreCase = true) || metric.label.contains("周") -> WindowKind.WEEKLY
        else -> WindowKind.SHORT
    }

    /** 判断单个窗口指标是否命中「即将重置且余量偏高」规则。 */
    fun isWindowExpiring(metric: MonitorMetric, now: Long = System.currentTimeMillis()): Boolean {
        if (metric.type == MetricType.AMOUNT || metric.type == MetricType.USAGE_PERCENT || metric.type == MetricType.DURATION) {
            return false
        }
        val pct = metric.remainingPercent ?: return false
        val remainMs = metric.resetAt - now
        if (metric.resetAt <= 0L || remainMs <= 0L) return false

        return when (classifyWindow(metric)) {
            WindowKind.SHORT ->
                (remainMs <= 90 * MIN_MS && pct >= 45.0) ||
                    (remainMs <= 45 * MIN_MS && pct >= 30.0)
            WindowKind.WEEKLY ->
                (remainMs <= 18 * HOUR_MS && pct >= 35.0) ||
                    (remainMs <= 6 * HOUR_MS && pct >= 20.0)
            WindowKind.MONTHLY ->
                remainMs <= 48 * HOUR_MS && pct >= 35.0
        }
    }

    /** 评估单个监控实例下最紧迫的防浪费窗口（同实例只取最急一条，避免重复刷屏）。 */
    fun evaluateMetrics(
        monitorId: String,
        sourceId: String,
        monitorName: String,
        metrics: List<MonitorMetric>,
        now: Long = System.currentTimeMillis(),
    ): ExpiringQuota? {
        val candidates = metrics.mapNotNull { m ->
            if (!isWindowExpiring(m, now)) return@mapNotNull null
            val pct = m.remainingPercent ?: return@mapNotNull null
            val remainMs = m.resetAt - now
            val hoursLeft = max(remainMs.toDouble() / HOUR_MS.toDouble(), 0.25)
            val kind = classifyWindow(m)
            // 短窗口同等时间更紧迫，略加权
            val weight = when (kind) {
                WindowKind.SHORT -> 1.25
                WindowKind.WEEKLY -> 1.0
                WindowKind.MONTHLY -> 0.85
            }
            ExpiringQuota(
                monitorId = monitorId,
                sourceId = sourceId,
                monitorName = monitorName,
                metricId = m.id,
                windowLabel = m.label.ifBlank {
                    when (kind) {
                        WindowKind.SHORT -> "短窗口"
                        WindowKind.WEEKLY -> "周窗口"
                        WindowKind.MONTHLY -> "月窗口"
                    }
                },
                windowKind = kind,
                remainingPercent = pct,
                resetAt = m.resetAt,
                remainingMs = remainMs,
                urgencyScore = (pct / hoursLeft) * weight,
            )
        }
        return candidates.maxByOrNull { it.urgencyScore }
    }

    /** 扫描首页全部监控行，输出按紧迫度降序排列的防浪费建议列表。 */
    fun evaluateRows(
        rows: List<MonitorRepository.HomeRow>,
        now: Long = System.currentTimeMillis(),
    ): List<ExpiringQuota> {
        return rows.mapNotNull { row ->
            if (!row.instance.enabled) return@mapNotNull null
            val cat = SourceRegistry.byId(row.instance.sourceId)?.category ?: SourceCategory.AI_QUOTA
            if (cat != SourceCategory.AI_QUOTA) return@mapNotNull null
            val snap = row.snapshot ?: return@mapNotNull null
            // 超过 2 小时未刷新的陈旧快照不给防浪费建议，避免误导
            if (snap.fetchedAt > 0L && now - snap.fetchedAt > 2 * HOUR_MS) return@mapNotNull null
            evaluateMetrics(
                monitorId = row.instance.id,
                sourceId = row.instance.sourceId,
                monitorName = row.instance.name,
                metrics = snap.metrics(),
                now = now,
            )
        }.sortedByDescending { it.urgencyScore }
    }

    /** 紧凑倒计时文案，如「42 分钟后重置」「3 小时 10 分后重置」。 */
    fun shortCountdown(remainingMs: Long): String {
        if (remainingMs <= MIN_MS) return "不足 1 分钟重置"
        val totalMin = remainingMs / MIN_MS
        if (totalMin < 60L) return "${totalMin} 分钟后重置"
        val h = totalMin / 60L
        val m = totalMin % 60L
        return if (m == 0L) "${h} 小时后重置" else "${h} 小时 ${m} 分后重置"
    }

    /** 首页提示卡摘要文案。 */
    fun detailLine(item: ExpiringQuota): String =
        "${item.windowLabel} ${shortCountdown(item.remainingMs)}，还剩 ${item.remainingPctInt}%，建议优先用它"

    /** 算力小 Q 俏皮防浪费提醒台词。 */
    fun mascotQuip(item: ExpiringQuota): String =
        "「${item.monitorName}」还剩 ${item.remainingPctInt}%（${shortCountdown(item.remainingMs)}），快先刷别浪费 ⚡"
}

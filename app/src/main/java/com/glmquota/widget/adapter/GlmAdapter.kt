package com.glmquota.widget.adapter

import com.glmquota.widget.FetchResult
import com.glmquota.widget.QuotaApi
import com.glmquota.widget.QuotaSnapshot
import com.glmquota.widget.QuotaWindow
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric

/**
 * 智谱 GLM Coding Plan Adapter。
 *
 * 请求与解析完全复用已验证的 QuotaApi（Bearer→裸 Key 自动重试 + QuotaParser 容错解析），
 * 这里只负责把 QuotaWindow 映射成通用 MonitorMetric：
 *  - unit 3 → 5 小时窗口（COUNT，主指标 id=5h_main）
 *  - unit 6 → 每周窗口（COUNT，次指标 id=weekly_second）
 *  - 两者都有接口给出的真实「已用百分比」，remainingPercent 取真实值。
 */
class GlmAdapter : MonitorAdapter {

    override val sourceId: String = "glm"

    override fun displayName(): String = SourceRegistry.GLM.displayName

    override fun summary(): String = SourceRegistry.GLM.metricSummary

    override fun defaultHost(): String = "open.bigmodel.cn"

    override fun supportsCustomHost(): Boolean = true

    override fun fetch(apiKey: String, host: String): AdapterResult {
        return when (val r = QuotaApi.fetch(sourceId, apiKey, host)) {
            is FetchResult.Success -> {
                val metrics = mapMetrics(r.snapshot)
                if (metrics.isEmpty()) {
                    AdapterResult.Failure("PARSE", "响应中没有可用指标")
                } else {
                    AdapterResult.Success(r.snapshot.level.ifBlank { "GLM" }, metrics)
                }
            }
            is FetchResult.Failure -> AdapterResult.Failure(r.kind, r.message)
        }
    }

    private fun mapMetrics(snap: QuotaSnapshot): List<MonitorMetric> {
        val out = ArrayList<MonitorMetric>(2)
        snap.hourly?.let { out.add(windowMetric("5h_main", it)) }
        snap.weekly?.let { out.add(windowMetric("weekly_second", it)) }
        // 兜底：非标准 unit（未来新窗口类型）也尽量展示
        if (out.isEmpty()) snap.primary?.let { out.add(windowMetric("5h_main", it)) }
        return out
    }

    private fun windowMetric(id: String, w: QuotaWindow): MonitorMetric = MonitorMetric(
        id = id,
        label = w.label,
        type = MetricType.COUNT,
        currentValue = w.remaining.toDouble(),
        totalValue = w.usage.toDouble(),
        unit = "",
        resetAt = w.resetAt,
        remainingPercent = w.remainingPercent.toDouble(),
    )
}

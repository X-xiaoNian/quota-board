package com.glmquota.widget

import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v1.34：余量型按周额度 —— 周窗口指标的识别。 */
class WeeklyQuotaTest {

    private fun metric(id: String, label: String, type: MetricType, remaining: Double?) = MonitorMetric(
        id = id,
        label = label,
        type = type,
        currentValue = 0.0,
        totalValue = 0.0,
        unit = "",
        resetAt = 0L,
        remainingPercent = remaining,
    )

    @Test
    fun `weeklyOf 优先命中周窗口指标`() {
        val metrics = listOf(
            metric("5h_main", "5 小时窗口", MetricType.COUNT, 80.0),
            metric("weekly_second", "每周窗口", MetricType.COUNT, 55.0),
        )
        val weekly = MonitorMetric.weeklyOf(metrics)!!
        assertEquals("weekly_second", weekly.id)
        assertEquals(55.0, weekly.remainingPercent!!, 1e-9)
        // 已用 % = 100 - 剩余 %
        assertEquals(45.0, 100.0 - weekly.remainingPercent!!, 1e-9)
    }

    @Test
    fun `weeklyOf 无周窗口时返回 null`() {
        val amountOnly = listOf(metric("balance_main", "账户余额", MetricType.AMOUNT, null))
        assertNull(MonitorMetric.weeklyOf(amountOnly))
        assertNull(MonitorMetric.weeklyOf(emptyList()))
    }
}

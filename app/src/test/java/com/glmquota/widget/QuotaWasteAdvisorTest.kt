package com.glmquota.widget

import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.QuotaWasteAdvisor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaWasteAdvisorTest {

    private val now = 1_767_000_000_000L
    private val minMs = 60_000L
    private val hourMs = 3_600_000L

    private fun metric(
        id: String,
        label: String,
        pct: Double?,
        resetInMs: Long,
        type: MetricType = MetricType.PERCENTAGE,
    ) = MonitorMetric(
        id = id,
        label = label,
        type = type,
        currentValue = pct ?: 0.0,
        totalValue = 100.0,
        unit = "%",
        resetAt = if (resetInMs == 0L) 0L else now + resetInMs,
        remainingPercent = pct,
    )

    @Test
    fun shortWindow_triggersWhenResetSoonAndHighRemaining() {
        val m = metric("5h_main", "5 小时窗口", pct = 68.0, resetInMs = 40 * minMs)
        assertTrue(QuotaWasteAdvisor.isWindowExpiring(m, now))
        val item = QuotaWasteAdvisor.evaluateMetrics("m1", "glm", "智谱 GLM", listOf(m), now)
        assertNotNull(item)
        assertEquals(QuotaWasteAdvisor.WindowKind.SHORT, item!!.windowKind)
        assertEquals(68, item.remainingPctInt)
    }

    @Test
    fun shortWindow_doesNotTriggerWhenPlentyOfTimeLeft() {
        val m = metric("5h_main", "5 小时窗口", pct = 90.0, resetInMs = 3 * hourMs)
        assertFalse(QuotaWasteAdvisor.isWindowExpiring(m, now))
        assertNull(QuotaWasteAdvisor.evaluateMetrics("m1", "glm", "智谱 GLM", listOf(m), now))
    }

    @Test
    fun shortWindow_doesNotTriggerWhenAlmostUsedUp() {
        val m = metric("5h_main", "5 小时窗口", pct = 15.0, resetInMs = 20 * minMs)
        assertFalse(QuotaWasteAdvisor.isWindowExpiring(m, now))
    }

    @Test
    fun weeklyWindow_triggersWithin18HoursWithHighRemaining() {
        val m = metric("weekly_second", "每周窗口", pct = 52.0, resetInMs = 10 * hourMs)
        assertTrue(QuotaWasteAdvisor.isWindowExpiring(m, now))
        val item = QuotaWasteAdvisor.evaluateMetrics("m2", "opencode", "OpenCode Go", listOf(m), now)
        assertNotNull(item)
        assertEquals(QuotaWasteAdvisor.WindowKind.WEEKLY, item!!.windowKind)
    }

    @Test
    fun amountAndUsagePercentMetrics_areIgnored() {
        val amt = metric("balance_main", "余额", pct = 80.0, resetInMs = 20 * minMs, type = MetricType.AMOUNT)
        val srv = metric("mem_main", "内存", pct = 80.0, resetInMs = 20 * minMs, type = MetricType.USAGE_PERCENT)
        assertFalse(QuotaWasteAdvisor.isWindowExpiring(amt, now))
        assertFalse(QuotaWasteAdvisor.isWindowExpiring(srv, now))
    }

    @Test
    fun picksMostUrgentWindowWithinSameMonitor() {
        val shortWin = metric("5h_main", "5 小时窗口", pct = 60.0, resetInMs = 30 * minMs)
        val weeklyWin = metric("weekly_second", "每周窗口", pct = 70.0, resetInMs = 12 * hourMs)
        val picked = QuotaWasteAdvisor.evaluateMetrics("m1", "glm", "智谱 GLM", listOf(weeklyWin, shortWin), now)
        assertNotNull(picked)
        assertEquals("5h_main", picked!!.metricId)
    }

    @Test
    fun countdownFormatting_isNaturalChinese() {
        assertEquals("42 分钟后重置", QuotaWasteAdvisor.shortCountdown(42 * minMs))
        assertEquals("2 小时后重置", QuotaWasteAdvisor.shortCountdown(2 * hourMs))
        assertEquals("2 小时 15 分后重置", QuotaWasteAdvisor.shortCountdown(2 * hourMs + 15 * minMs))
    }
}

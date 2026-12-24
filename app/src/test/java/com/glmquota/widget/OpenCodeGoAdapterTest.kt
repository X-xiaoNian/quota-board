package com.glmquota.widget

import com.glmquota.widget.adapter.OpenCodeGoAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** OpenCode Go 套餐 usage（rolling/weekly/monthly）与 Console 预算余额解析单测。 */
class OpenCodeGoAdapterTest {

    private val adapter = OpenCodeGoAdapter()

    @Test
    fun `go三窗口_remainingPercent等于100减percent_rolling为主指标`() {
        val body = """
        {"usage":{
          "rolling":{"status":"ok","percent":30,"resetsAt":"2026-11-21T15:00:00.000Z"},
          "weekly":{"status":"rate-limited","percent":100,"resetsAt":"2026-11-23T00:00:00.000Z"},
          "monthly":{"status":"ok","percent":50,"resetsAt":"2026-12-01T00:00:00.000Z"}}}
        """.trimIndent()
        val metrics = adapter.parseGoUsage(body)
        assertEquals(3, metrics.size)

        val rolling = metrics[0]
        assertEquals("rolling_main", rolling.id)
        assertEquals("5 小时窗口", rolling.label)
        assertEquals(70.0, rolling.remainingPercent!!, 1e-6)
        assertEquals(70.0, rolling.currentValue, 1e-6)
        assertEquals(100.0, rolling.totalValue, 1e-6)
        assertTrue(rolling.resetAt > 0)
        assertTrue(rolling.type == com.glmquota.widget.data.MetricType.PERCENTAGE)

        assertEquals("weekly_second", metrics[1].id)
        assertEquals(0.0, metrics[1].remainingPercent!!, 1e-6)
        assertEquals("monthly_third", metrics[2].id)
        assertEquals(50.0, metrics[2].remainingPercent!!, 1e-6)
    }

    @Test
    fun `缺percent的窗口跳过_没有usage报空`() {
        val body = """{"usage":{"rolling":{"status":"ok"},"weekly":{"status":"ok","percent":10,"resetsAt":"2026-11-23T00:00:00.000Z"}}}"""
        val metrics = adapter.parseGoUsage(body)
        assertEquals(1, metrics.size)
        assertEquals("weekly_second", metrics[0].id)
        assertTrue(adapter.parseGoUsage("""{"ok":true}""").isEmpty())
        assertTrue(adapter.parseGoUsage("not json").isEmpty())
    }

    @Test
    fun `budgets数组汇总_预算余额为limit减spent`() {
        val body = """
        [{"ruleID":"a","limitDollars":10,"spentDollars":3.5,"resetsAt":"2026-12-01T00:00:00.000Z"},
         {"ruleID":"b","limitDollars":20,"spentDollars":1.25,"resetsAt":"2026-12-05T00:00:00.000Z"}]
        """.trimIndent()
        val metrics = adapter.parseBudgets(body)
        assertEquals(1, metrics.size)
        val m = metrics[0]
        assertEquals("budget_balance", m.id)
        assertEquals("USD", m.unit)
        assertEquals(25.25, m.currentValue, 1e-6)
        assertEquals(30.0, m.totalValue, 1e-6)
        assertTrue(m.resetAt > 0)
        assertTrue(m.remainingPercent == null)
    }

    @Test
    fun `budgets空数组或坏JSON返回空`() {
        assertTrue(adapter.parseBudgets("[]").isEmpty())
        assertTrue(adapter.parseBudgets("not json").isEmpty())
        assertTrue(adapter.parseBudgets("""[{"limitDollars":0,"spentDollars":0}]""").isEmpty())
    }

    @Test
    fun `sourceSpec_能力含窗口与余额`() {
        assertEquals("opencode", adapter.sourceId)
        assertEquals("opencode.ai", adapter.defaultHost())
        val spec = com.glmquota.widget.adapter.SourceRegistry.byId("opencode")!!
        assertTrue(spec.capabilities.contains(com.glmquota.widget.adapter.Capability.WINDOW_QUOTA))
        assertTrue(spec.capabilities.contains(com.glmquota.widget.adapter.Capability.BALANCE))
    }
}

package com.glmquota.widget

import com.glmquota.widget.adapter.CommandCodeAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Command Code /v1/billing/credits 解析单测：fiveHour/weekly 窗口 + 积分余额。 */
class CommandCodeAdapterTest {

    private val adapter = CommandCodeAdapter()

    @Test
    fun `credits解析_两窗口加积分余额`() {
        val body = """
        {"credits":{"monthlyCredits":100,"purchasedCredits":20,"freeCredits":5,"planId":"pro"},
         "windowLimits":{"limited":false,
           "fiveHour":{"used":3,"cap":22,"resetAt":1766361600000},
           "weekly":{"used":20,"cap":55,"resetAt":1766534400000}}}
        """.trimIndent()
        val metrics = adapter.parseCredits(body, 1767225600000L)
        assertEquals(3, metrics.size)

        val five = metrics[0]
        assertEquals("fivehour_main", five.id)
        assertEquals("5 小时窗口", five.label)
        assertEquals(19.0, five.currentValue, 1e-6)
        assertEquals(22.0, five.totalValue, 1e-6)
        assertEquals((22.0 - 3.0) / 22.0 * 100.0, five.remainingPercent!!, 1e-6)
        assertEquals(1766361600000L, five.resetAt)

        val weekly = metrics[1]
        assertEquals("weekly_second", weekly.id)
        assertEquals(55.0 - 20.0, weekly.currentValue, 1e-6)

        val bal = metrics[2]
        assertEquals("credits_balance", bal.id)
        assertEquals(125.0, bal.currentValue, 1e-6)
        assertEquals("USD", bal.unit)
        assertEquals(1767225600000L, bal.resetAt)
        assertNull(bal.remainingPercent)
    }

    @Test
    fun `无windowLimits只出积分余额`() {
        val body = """{"credits":{"monthlyCredits":10,"purchasedCredits":0,"freeCredits":0}}"""
        val metrics = adapter.parseCredits(body)
        assertEquals(1, metrics.size)
        assertEquals("credits_balance", metrics[0].id)
        assertEquals(10.0, metrics[0].currentValue, 1e-6)
    }

    @Test
    fun `cap为0的窗口跳过_坏JSON返回空`() {
        val zero = """{"windowLimits":{"fiveHour":{"used":1,"cap":0}},"credits":{"monthlyCredits":1}}"""
        assertEquals(1, adapter.parseCredits(zero).size)
        assertTrue(adapter.parseCredits("not json").isEmpty())
    }

    @Test
    fun `sourceSpec_能力含窗口与余额`() {
        assertEquals("commandcode", adapter.sourceId)
        assertEquals("api.commandcode.ai", adapter.defaultHost())
        val spec = com.glmquota.widget.adapter.SourceRegistry.byId("commandcode")!!
        assertTrue(spec.capabilities.contains(com.glmquota.widget.adapter.Capability.WINDOW_QUOTA))
        assertTrue(spec.capabilities.contains(com.glmquota.widget.adapter.Capability.BALANCE))
    }
}

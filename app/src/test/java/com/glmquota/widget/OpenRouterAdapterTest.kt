package com.glmquota.widget

import com.glmquota.widget.adapter.AdapterResult
import com.glmquota.widget.adapter.OpenRouterAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** OpenRouter /auth/key 解析单测（fixtures：正常 / limit_remaining 优先 / 无上限 / AUTH / PARSE）。 */
class OpenRouterAdapterTest {

    private val adapter = OpenRouterAdapter()

    @Test
    fun `limit明确_剩余美元与真实百分比`() {
        val body = """{"data":{"label":"prod-key","usage":30.5,"limit":100.0}}"""
        val r = adapter.parseAuthKey(body)
        assertTrue(r is AdapterResult.Success)
        val succ = r as AdapterResult.Success
        assertEquals("prod-key", succ.level)
        val m = succ.metrics.single()
        assertEquals("limit_main", m.id)
        assertEquals(69.5, m.currentValue, 1e-9)
        assertEquals(100.0, m.totalValue, 1e-9)
        assertEquals("USD", m.unit)
        assertEquals(69.5, m.remainingPercent!!, 1e-9)
    }

    @Test
    fun `limit_remaining优先于limit减usage`() {
        val body = """{"data":{"label":"k","usage":10.0,"limit":50.0,"limit_remaining":42.25}}"""
        val m = (adapter.parseAuthKey(body) as AdapterResult.Success).metrics.single()
        assertEquals(42.25, m.currentValue, 1e-9)
        assertEquals(84.5, m.remainingPercent!!, 1e-9)
    }

    @Test
    fun `limit为空_无上限只报已用不造百分比`() {
        val body = """{"data":{"label":"free","usage":3.2,"limit":null}}"""
        val succ = adapter.parseAuthKey(body) as AdapterResult.Success
        val m = succ.metrics.single()
        assertEquals("usage_main", m.id)
        assertEquals(3.2, m.currentValue, 1e-9)
        assertEquals(0.0, m.totalValue, 1e-9)
        assertNull(m.remainingPercent)
    }

    @Test
    fun `error对象报AUTH`() {
        val r = adapter.parseAuthKey("""{"error":{"message":"No auth credentials found"}}""")
        assertTrue(r is AdapterResult.Failure)
        assertEquals("AUTH", (r as AdapterResult.Failure).kind)
    }

    @Test
    fun `缺data与非JSON报PARSE`() {
        assertEquals(
            "PARSE",
            (adapter.parseAuthKey("""{"foo":1}""") as AdapterResult.Failure).kind,
        )
        assertEquals("PARSE", (adapter.parseAuthKey("not json") as AdapterResult.Failure).kind)
    }
}

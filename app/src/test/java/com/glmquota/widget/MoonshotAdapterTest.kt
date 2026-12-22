package com.glmquota.widget

import com.glmquota.widget.adapter.AdapterResult
import com.glmquota.widget.adapter.MoonshotAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Moonshot /v1/users/me/balance 解析单测（fixtures：正常 / 缺代金券 / AUTH 两形态 / PARSE）。 */
class MoonshotAdapterTest {

    private val adapter = MoonshotAdapter()

    @Test
    fun `正常响应_字符串数字_可用余额主指标_代金券次指标`() {
        val body = """
        {"code":0,"data":{"available_balance":"103.570896","voucher_balance":"3.000000",
          "total_balance":"106.570896"},"s":"2025-10-15T10:00:00+08:00"}
        """.trimIndent()
        val r = adapter.parseBalance(body)
        assertTrue(r is AdapterResult.Success)
        val succ = r as AdapterResult.Success
        assertEquals("Moonshot", succ.level)
        assertEquals(2, succ.metrics.size)
        assertEquals("balance_main", succ.metrics[0].id)
        assertEquals(103.570896, succ.metrics[0].currentValue, 1e-9)
        assertEquals("CNY", succ.metrics[0].unit)
        assertNull(succ.metrics[0].remainingPercent)
        assertEquals("voucher_second", succ.metrics[1].id)
        assertEquals(3.0, succ.metrics[1].currentValue, 1e-9)
    }

    @Test
    fun `数字编码余额_缺代金券只出主指标`() {
        val body = """{"code":0,"data":{"available_balance":66.5,"total_balance":66.5}}"""
        val succ = adapter.parseBalance(body) as AdapterResult.Success
        assertEquals(1, succ.metrics.size)
        assertEquals(66.5, succ.metrics[0].currentValue, 1e-9)
    }

    @Test
    fun `available缺省回退total`() {
        val body = """{"code":0,"data":{"total_balance":"88.8"}}"""
        val succ = adapter.parseBalance(body) as AdapterResult.Success
        assertEquals(88.8, succ.metrics[0].currentValue, 1e-9)
    }

    @Test
    fun `error对象报AUTH_OpenAI风格`() {
        val r = adapter.parseBalance(
            """{"error":{"message":"Invalid API key","type":"invalid_request_error","code":"invalid_api_key"}}""",
        )
        assertTrue(r is AdapterResult.Failure)
        assertEquals("AUTH", (r as AdapterResult.Failure).kind)
    }

    @Test
    fun `业务码非0且消息涉令牌报AUTH_否则API`() {
        val auth = adapter.parseBalance("""{"code":401,"message":"无效的令牌"}""")
        assertEquals("AUTH", (auth as AdapterResult.Failure).kind)
        val api = adapter.parseBalance("""{"code":500,"message":"服务器内部错误"}""")
        assertEquals("API", (api as AdapterResult.Failure).kind)
    }

    @Test
    fun `缺data缺余额与非JSON报PARSE`() {
        assertEquals(
            "PARSE",
            (adapter.parseBalance("""{"code":0}""") as AdapterResult.Failure).kind,
        )
        assertEquals(
            "PARSE",
            (adapter.parseBalance("""{"code":0,"data":{"name":"x"}}""") as AdapterResult.Failure).kind,
        )
        assertEquals("PARSE", (adapter.parseBalance("not json") as AdapterResult.Failure).kind)
    }
}

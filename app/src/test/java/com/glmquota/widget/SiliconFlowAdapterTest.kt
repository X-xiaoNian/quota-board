package com.glmquota.widget

import com.glmquota.widget.adapter.AdapterResult
import com.glmquota.widget.adapter.SiliconFlowAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 硅基流动 /user/info 解析单测（fixtures：正常 / 字段回退 / AUTH / PARSE）。 */
class SiliconFlowAdapterTest {

    private val adapter = SiliconFlowAdapter()

    @Test
    fun `标准响应_totalBalance优先_CNY双指标`() {
        val body = """
        {"code":200,"message":"OK","data":{"name":"team-a","balance":90.5,
          "totalBalance":110.03,"grantedBalance":10.03}}
        """.trimIndent()
        val r = adapter.parseUserInfo(body)
        assertTrue(r is AdapterResult.Success)
        val succ = r as AdapterResult.Success
        assertEquals("team-a", succ.level)
        assertEquals(2, succ.metrics.size)
        assertEquals("balance_main", succ.metrics[0].id)
        assertEquals(110.03, succ.metrics[0].currentValue, 1e-9)
        assertEquals("CNY", succ.metrics[0].unit)
        assertNull(succ.metrics[0].remainingPercent)
        assertEquals("granted_second", succ.metrics[1].id)
        assertEquals(10.03, succ.metrics[1].currentValue, 1e-9)
    }

    @Test
    fun `缺totalBalance回退balance_缺granted省略赠送行`() {
        val body = """{"code":200,"data":{"balance":66.0}}"""
        val metrics = (adapter.parseUserInfo(body) as AdapterResult.Success).metrics
        assertEquals(1, metrics.size)
        assertEquals(66.0, metrics[0].currentValue, 1e-9)
        assertNull(metrics[0].remainingPercent)
    }

    @Test
    fun `业务code401报AUTH`() {
        val r = adapter.parseUserInfo("""{"code":401,"message":"无效的令牌","data":null}""")
        assertTrue(r is AdapterResult.Failure)
        assertEquals("AUTH", (r as AdapterResult.Failure).kind)
    }

    @Test
    fun `缺余额字段与非JSON报PARSE`() {
        assertEquals(
            "PARSE",
            (adapter.parseUserInfo("""{"code":200,"data":{"name":"x"}}""") as AdapterResult.Failure).kind,
        )
        assertEquals("PARSE", (adapter.parseUserInfo("not json") as AdapterResult.Failure).kind)
    }
}

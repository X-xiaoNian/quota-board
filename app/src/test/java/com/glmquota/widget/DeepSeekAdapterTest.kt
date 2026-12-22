package com.glmquota.widget

import com.glmquota.widget.adapter.DeepSeekAdapter
import com.glmquota.widget.adapter.AdapterResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** DeepSeek 余额解析单测（v16 口径：真实金额 + topped_up_balance，无参考线伪百分比）。 */
class DeepSeekAdapterTest {

    private val adapter = DeepSeekAdapter()

    @Test
    fun `标准响应_三字段齐全_CNY优先`() {
        val body = """
        {"is_available":true,"balance_infos":[
          {"currency":"USD","total_balance":"5.00","granted_balance":"1.00","topped_up_balance":"4.00"},
          {"currency":"CNY","total_balance":"110.03","granted_balance":"10.03","topped_up_balance":"100.00"}
        ]}
        """.trimIndent()
        val r = adapter.parseBalance(body)
        assertTrue(r is AdapterResult.Success)
        val metrics = (r as AdapterResult.Success).metrics
        assertEquals(3, metrics.size)
        assertEquals("账户余额", metrics[0].label)
        assertEquals(110.03, metrics[0].currentValue, 1e-9)
        assertEquals("CNY", metrics[0].unit)
        assertNull(metrics[0].remainingPercent)
        assertEquals("充值余额", metrics[1].label)
        assertEquals(100.00, metrics[1].currentValue, 1e-9)
        assertEquals(10.03, metrics[2].currentValue, 1e-9)
        assertTrue((r as AdapterResult.Success).level == "DeepSeek")
    }

    @Test
    fun `只有USD时回退第一项并标注币种`() {
        val body = """
        {"is_available":true,"balance_infos":[
          {"currency":"USD","total_balance":"12.50","granted_balance":"2.50","topped_up_balance":"10.00"}
        ]}
        """.trimIndent()
        val r = adapter.parseBalance(body)
        assertTrue(r is AdapterResult.Success)
        val metrics = (r as AdapterResult.Success).metrics
        assertEquals("USD", metrics[0].unit)
        assertEquals(12.50, metrics[0].currentValue, 1e-9)
    }

    @Test
    fun `缺少topped_up时省略充值行`() {
        val body = """
        {"is_available":true,"balance_infos":[
          {"currency":"CNY","total_balance":"66.00","granted_balance":"6.00"}
        ]}
        """.trimIndent()
        val r = adapter.parseBalance(body)
        val metrics = (r as AdapterResult.Success).metrics
        assertEquals(2, metrics.size)
    }

    @Test
    fun `is_available_false_等级标记已停用`() {
        val body = """
        {"is_available":false,"balance_infos":[
          {"currency":"CNY","total_balance":"1.00","granted_balance":"0.00","topped_up_balance":"1.00"}
        ]}
        """.trimIndent()
        val r = adapter.parseBalance(body)
        assertEquals("DeepSeek·已停用", (r as AdapterResult.Success).level)
    }

    @Test
    fun `error对象报AUTH_缺balance_infos报PARSE`() {
        val e1 = adapter.parseBalance("""{"error":{"message":"Not authenticated"}}""")
        assertTrue(e1 is AdapterResult.Failure)
        assertEquals("AUTH", (e1 as AdapterResult.Failure).kind)
        val e2 = adapter.parseBalance("""{"is_available":true}""")
        assertTrue(e2 is AdapterResult.Failure)
        assertEquals("PARSE", (e2 as AdapterResult.Failure).kind)
    }
}

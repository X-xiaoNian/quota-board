package com.glmquota.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** GLM 配额解析器单测（真实接口形状 + 容错分支）。 */
class QuotaParserTest {

    @Test
    fun `标准响应_code包裹_双窗口排序`() {
        val body = """
        {"code":200,"success":true,"msg":"","data":{"level":"GLM-4.6",
          "limits":[
            {"type":"CREDIT_LIMIT","unit":6,"number":1,"usage":1000,"currentValue":400,"remaining":600,"percentage":40.0,"nextResetTime":1766900000000},
            {"type":"CREDIT_LIMIT","unit":3,"number":5,"usage":200,"currentValue":50,"remaining":150,"percentage":25.0,"nextResetTime":1766400000000}
          ]}}
        """.trimIndent()
        val snap = QuotaParser.parse(body, now = 1_766_366_400_000L)
        assertEquals("GLM-4.6", snap.level)
        assertEquals(2, snap.windows.size)
        // unit=3（5 小时窗）排前
        assertEquals(3, snap.windows[0].unit)
        assertEquals(150L, snap.windows[0].remaining)
        assertEquals(75, snap.windows[0].remainingPercent) // 100-25
        assertEquals(6, snap.windows[1].unit)
    }

    @Test
    fun `snake_case与秒级时间戳容错`() {
        val body = """
        {"data":{"level":"","limits":[
            {"type":"CREDIT_LIMIT","unit_type":3,"count":5,"total":300,"used":30,"left":270,"used_percentage":10.0,"next_reset_time":1766360000}
          ]}}
        """.trimIndent()
        val snap = QuotaParser.parse(body)
        val w = snap.windows.single()
        assertEquals(300L, w.usage)
        assertEquals(270L, w.remaining)
        // used 10% → 剩余 90%
        assertEquals(90, w.remainingPercent)
        // 秒 → 毫秒
        assertEquals(1_766_360_000_000L, w.resetAt)
    }

    @Test
    fun `鉴权失败抛AUTH`() {
        val e = try {
            QuotaParser.parse("""{"code":401,"msg":"令牌无效"}""")
            null
        } catch (err: QuotaError) {
            err
        }
        assertEquals("AUTH", e?.kind)
        assertTrue(e?.message?.contains("Key 失效") == true)
    }

    @Test
    fun `非CREDIT类型忽略_全空则报PARSE`() {
        val e = try {
            QuotaParser.parse("""{"data":{"limits":[{"type":"OTHER","unit":3}]}}""")
            null
        } catch (err: QuotaError) {
            err
        }
        assertEquals("PARSE", e?.kind)
    }

    @Test
    fun `非法JSON报PARSE`() {
        val e = try {
            QuotaParser.parse("not json")
            null
        } catch (err: QuotaError) {
            err
        }
        assertEquals("PARSE", e?.kind)
    }
}

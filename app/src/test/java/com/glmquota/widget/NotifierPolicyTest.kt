package com.glmquota.widget

import com.glmquota.widget.data.NotifierPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/** 通知节流/免打扰/跨级判定（纯逻辑）。 */
class NotifierPolicyTest {

    private val zone: TimeZone = TimeZone.getTimeZone("GMT+8")
    // 2026-12-22T12:00+08:00（白天）
    // 1_766_361_600_000 = 2026-12-22T00:00Z；+4h = 12:00+08:00（旧常量实为 09:20，已修正）
    private val noon: Long = 1_766_361_600_000L + 4 * 3_600_000L

    @Test
    fun `免打扰时段判定`() {
        val late = noon + 11 * 3_600_000L // 23:00
        val early = noon - 4 * 3_600_000L // 08:00（白天端点，不静默）
        assertTrue(NotifierPolicy.isQuietHour(late, zone))
        assertTrue(NotifierPolicy.isQuietHour(late + 3_600_000L, zone)) // 00:00
        assertFalse(NotifierPolicy.isQuietHour(early, zone)) // 08:00 整点放行
        assertFalse(NotifierPolicy.isQuietHour(noon, zone))
    }

    @Test
    fun `冷却判定`() {
        assertTrue(NotifierPolicy.cooledDown(0L, noon, NotifierPolicy.COOL_LEVEL_MS))
        assertFalse(NotifierPolicy.cooledDown(noon - 1_000L, noon, NotifierPolicy.COOL_LEVEL_MS))
        assertTrue(NotifierPolicy.cooledDown(noon - NotifierPolicy.COOL_LEVEL_MS, noon, NotifierPolicy.COOL_LEVEL_MS))
    }

    @Test
    fun `余额告警态`() {
        assertEquals("error", NotifierPolicy.balanceState(-1.0, 10.0))
        assertEquals("warn", NotifierPolicy.balanceState(9.99, 10.0))
        assertEquals("warn", NotifierPolicy.balanceState(0.0, 10.0))
        assertEquals("ok", NotifierPolicy.balanceState(10.0, 10.0))
        assertEquals("ok", NotifierPolicy.balanceState(88.0, 10.0))
    }

    @Test
    fun `跨级才通知`() {
        assertTrue(NotifierPolicy.worsened("ok", "warn"))
        assertTrue(NotifierPolicy.worsened("ok", "error"))
        assertTrue(NotifierPolicy.worsened("warn", "error"))
        assertFalse(NotifierPolicy.worsened("warn", "warn"))
        assertFalse(NotifierPolicy.worsened("error", "warn")) // 恢复不打扰
        assertFalse(NotifierPolicy.worsened(null, "error")) // 无旧态不视为跨越
    }

    @Test
    fun `到期分级档位（Phase 2 防反薅）`() {
        assertEquals("d1", NotifierPolicy.expiryTier(1.0))
        assertEquals("d1", NotifierPolicy.expiryTier(0.5))
        assertEquals("d1", NotifierPolicy.expiryTier(-2.0)) // 已到期也归最紧档
        assertEquals("d3", NotifierPolicy.expiryTier(1.1))
        assertEquals("d3", NotifierPolicy.expiryTier(3.0))
        assertEquals("d7", NotifierPolicy.expiryTier(3.1))
        assertEquals("d7", NotifierPolicy.expiryTier(7.0))
        assertEquals("d30", NotifierPolicy.expiryTier(7.1))
        assertEquals("d30", NotifierPolicy.expiryTier(30.0))
        assertEquals("ok", NotifierPolicy.expiryTier(30.1))
        assertEquals("ok", NotifierPolicy.expiryTier(365.0))
    }

    @Test
    fun `网络失败静默不通知`() {
        assertFalse(NotifierPolicy.shouldNotifyFailure("NETWORK"))
        assertFalse(NotifierPolicy.shouldNotifyFailure("network"))
        assertTrue(NotifierPolicy.shouldNotifyFailure("AUTH"))
        assertTrue(NotifierPolicy.shouldNotifyFailure("HTTP"))
        assertTrue(NotifierPolicy.shouldNotifyFailure("API"))
        assertTrue(NotifierPolicy.shouldNotifyFailure("PARSE"))
    }

    @Test
    fun `额度百分比告警态`() {
        assertEquals("error", NotifierPolicy.quotaState(0.0, 20.0))
        assertEquals("error", NotifierPolicy.quotaState(-5.0, 20.0))
        assertEquals("warn", NotifierPolicy.quotaState(19.9, 20.0))
        assertEquals("warn", NotifierPolicy.quotaState(1.0, 20.0))
        assertEquals("ok", NotifierPolicy.quotaState(20.0, 20.0))
        assertEquals("ok", NotifierPolicy.quotaState(85.0, 20.0))
    }

    @Test
    fun `自定义免打扰时段判定`() {
        assertFalse(NotifierPolicy.isQuietHour(noon, zone, fromHour = 0, toHour = 0))
        assertTrue(NotifierPolicy.isQuietHour(noon, zone, fromHour = 10, toHour = 14))
        assertFalse(NotifierPolicy.isQuietHour(noon, zone, fromHour = 14, toHour = 18))
    }
}

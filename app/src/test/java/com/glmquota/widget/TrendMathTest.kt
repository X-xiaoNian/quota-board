package com.glmquota.widget

import com.glmquota.widget.data.TrendMath
import com.glmquota.widget.data.TrendMath.Sample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/** 燃尽数学单测：固定 GMT+8 时区，全部用合成的余额序列。 */
class TrendMathTest {

    private val zone: TimeZone = TimeZone.getTimeZone("GMT+8")

    // 固定「今天」= 2026-12-22 12:00 GMT+8
    private val now: Long = 1_766_361_600_000L + 4 * 3_600_000L  // 2026-12-22T12:00+08:00（=2026-12-22T04:00Z）
    private val todayStart = now - 12 * 3600_000L // 当天 00:00 GMT+8
    private val h: Long = 3600_000L
    private val d: Long = TrendMath.DAY_MS

    @Test
    fun `连续消耗_今日与日均与剩余天数`() {
        // 前天 100 → 昨天 90 → 今天上午 80：每天稳定花 10
        val samples = listOf(
            Sample(now - 2 * d, 100.0),
            Sample(now - d, 90.0),
            Sample(now - 2 * h, 80.0),
        )
        val burn = TrendMath.burn(samples, now, zone)
        assertEquals(10.0, burn.todaySpend!!, 1e-6)
        assertEquals(10.0, burn.avgDailySpend!!, 1e-6)
        assertNull(burn.topupToday)
        assertEquals(7.0, burn.daysLeft(balance = 80.0, threshold = 10.0)!!, 1e-6)
    }

    @Test
    fun `充值不计入消耗且今日只花一半`() {
        // 昨天 100 → 昨晚 60（花40）→ 今早充值到 200 → 1 小时前 195（花5）
        val samples = listOf(
            Sample(now - d, 100.0),
            Sample(now - 20 * h, 60.0),
            Sample(now - 4 * h, 200.0),
            Sample(now - h, 195.0),
        )
        val burn = TrendMath.burn(samples, now, zone)
        assertEquals(5.0, burn.todaySpend!!, 1e-6)
        // 今早充值到 200：60 → 200 实际到账 140
        assertEquals(140.0, burn.topupToday!!, 1e-6)
        // 窗口内两天有样本：昨天花40，今天花5 → 日均 22.5
        assertEquals(22.5, burn.avgDailySpend!!, 1e-6)
    }

    @Test
    fun `噪声级差分被忽略`() {
        val samples = listOf(
            Sample(now - d, 50.0),
            Sample(now - 10 * h, 50.004),   // < 0.005 视为噪声
            Sample(now - h, 49.99),         // 今日消耗 0.014
        )
        val burn = TrendMath.burn(samples, now, zone)
        assertEquals(0.014, burn.todaySpend!!, 1e-9)
    }

    @Test
    fun `样本不足两条_全部为null`() {
        val burn = TrendMath.burn(listOf(Sample(now, 30.0)), now, zone)
        assertNull(burn.todaySpend)
        assertNull(burn.avgDailySpend)
        assertEquals(1, burn.spark.size)
    }

    @Test
    fun `余额已低于预警线_剩余天数为0`() {
        val samples = listOf(Sample(now - d, 20.0), Sample(now, 5.0))
        val burn = TrendMath.burn(samples, now, zone)
        assertEquals(0.0, burn.daysLeft(balance = 5.0, threshold = 10.0)!!, 1e-6)
    }

    @Test
    fun `无消耗样本_剩余天数为null_显示为不可估算`() {
        // 只有充值没有消耗：日均=0 → daysLeft null（UI 显示 —）
        val samples = listOf(Sample(now - d, 10.0), Sample(now - h, 110.0))
        val burn = TrendMath.burn(samples, now, zone)
        assertEquals(100.0, burn.topupToday!!, 1e-6)
        assertEquals(0.0, burn.avgDailySpend!!, 1e-6)
        assertNull(burn.daysLeft(balance = 110.0, threshold = 10.0))
    }

    @Test
    fun `spark按窗口截取且带锚点升序`() {
        val samples = (0..30).map { i ->
            Sample(now - (30 - i) * d / 2, 100.0 - i * 2.0)  // 每 0.5 天一个点
        }
        val burn = TrendMath.burn(samples, now, zone)
        assertTrue(burn.spark.size <= 120)
        assertTrue(burn.spark.size >= 2)
        for (i in 1 until burn.spark.size) {
            assertTrue(burn.spark[i].time >= burn.spark[i - 1].time)
        }
        assertTrue(burn.spark.last().time >= now - 7 * d)
    }

    @Test
    fun `天数文案分级`() {
        assertEquals("不足 1 天", TrendMath.daysLabel(0.0))
        assertEquals("不足 1 天", TrendMath.daysLabel(0.9))
        assertEquals("约 3 天", TrendMath.daysLabel(2.6))
        assertEquals("约 30 天", TrendMath.daysLabel(29.7))
        assertEquals("约 2 个月", TrendMath.daysLabel(65.0))
        assertEquals("一年以上", TrendMath.daysLabel(400.0))
    }
}

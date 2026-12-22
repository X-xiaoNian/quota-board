package com.glmquota.widget

import org.junit.Assert.assertEquals
import org.junit.Test

/** 格式化工具单测（固定 now 的相对文案）。 */
class QuotaFormatTest {

    @Test
    fun `金额格式`() {
        assertEquals("¥0.00", QuotaFormat.moneyYuan(0.0))
        assertEquals("¥1,234.57", QuotaFormat.moneyYuan(1234.567))
        assertEquals("¥-3.20", QuotaFormat.moneyYuan(-3.2))
    }

    @Test
    fun `紧凑金额_百元以上省小数`() {
        assertEquals("¥99.99", QuotaFormat.moneyCompact(99.99))
        assertEquals("¥100", QuotaFormat.moneyCompact(100.0))
        assertEquals("¥1,234", QuotaFormat.moneyCompact(1234.4))
    }

    @Test
    fun `重置倒计时分级`() {
        val now = 1_766_366_400_000L
        assertEquals("", QuotaFormat.resetText(0L, now))
        assertEquals("即将重置", QuotaFormat.resetText(now - 1, now))
        assertEquals("30 分钟后重置", QuotaFormat.resetText(now + 30 * 60_000L, now))
        assertEquals("2 小时 5 分钟后重置", QuotaFormat.resetText(now + 125 * 60_000L, now))
        assertEquals("1 天 3 小时后重置", QuotaFormat.resetText(now + 27 * 3600_000L, now))
    }

    @Test
    fun `数字千分位`() {
        assertEquals("1,234,567", QuotaFormat.number(1_234_567L))
    }
}

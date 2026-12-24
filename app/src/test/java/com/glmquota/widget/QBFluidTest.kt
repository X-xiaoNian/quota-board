package com.glmquota.widget

import com.glmquota.widget.ui.QBFluid
import com.glmquota.widget.ui.QBFluid.FluidState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fluid Glass 液位数学单测（v1.30）：窗口型 / 余额型映射、语义状态、不透明度档位。 */
class QBFluidTest {

    // ── 窗口型 quotaLevel：clamp(pct/100, 0, 1) + 最小可见 8% ──────────────

    @Test
    fun `quota_level_常规比例`() {
        assertEquals(0.40f, QBFluid.quotaLevel(40f), 1e-6f)
        assertEquals(1.00f, QBFluid.quotaLevel(100f), 1e-6f)
        assertEquals(0.55f, QBFluid.quotaLevel(55f), 1e-6f)
    }

    @Test
    fun `quota_level_零与负值为空液位`() {
        assertEquals(0f, QBFluid.quotaLevel(0f), 0f)
        assertEquals(0f, QBFluid.quotaLevel(-3f), 0f)
    }

    @Test
    fun `quota_level_低于最小可见高度抬到8百分点`() {
        assertEquals(0.08f, QBFluid.quotaLevel(1f), 1e-6f)
        assertEquals(0.08f, QBFluid.quotaLevel(7.9f), 1e-6f)
        assertEquals(0.08f, QBFluid.quotaLevel(8f), 1e-6f)
        assertEquals(0.09f, QBFluid.quotaLevel(9f), 1e-6f)
        assertEquals(1f, QBFluid.quotaLevel(140f), 1e-6f)
    }

    // ── 余额型 amountLevel：safeCeiling = max(threshold*5, balance) ────────

    @Test
    fun `safe_ceiling_取5倍阈值与余额的大者`() {
        assertEquals(100.0, QBFluid.safeCeiling(20.0, 50.0), 1e-9)
        assertEquals(500.0, QBFluid.safeCeiling(20.0, 500.0), 1e-9)
        assertEquals(100.0, QBFluid.safeCeiling(20.0, 0.0), 1e-9)
    }

    @Test
    fun `amount_level_按安全满格线性映射`() {
        // threshold 20 -> safeCeiling 100
        assertEquals(0.5f, QBFluid.amountLevel(50.0, 20.0), 1e-6f)
        assertEquals(1.0f, QBFluid.amountLevel(100.0, 20.0), 1e-6f)
        // 余额超过 5 倍阈值 -> safeCeiling 跟到余额 -> 正好 1.0
        assertEquals(1.0f, QBFluid.amountLevel(500.0, 20.0), 1e-6f)
        // 10 / 100 = 0.1 正常
        assertEquals(0.1f, QBFluid.amountLevel(10.0, 20.0), 1e-6f)
    }

    @Test
    fun `amount_level_过低抬到最小可见_转负为零`() {
        assertEquals(0.08f, QBFluid.amountLevel(5.0, 20.0), 1e-6f)
        assertEquals(0f, QBFluid.amountLevel(0.0, 20.0), 0f)
        assertEquals(0f, QBFluid.amountLevel(-12.0, 20.0), 0f)
    }

    @Test
    fun `warning_line_是阈值占安全满格的比例`() {
        assertEquals(0.2f, QBFluid.warningLine(20.0, 50.0), 1e-6f)
        assertEquals(0.04f, QBFluid.warningLine(20.0, 500.0), 1e-6f)
        // threshold 100 → safeCeiling = max(500, 0) = 500 → 100/500 = 0.2
        assertEquals(0.2f, QBFluid.warningLine(100.0, 0.0), 1e-6f)
    }

    // ── 语义状态 ─────────────────────────────────────────────────────────

    @Test
    fun `状态_额度充裕观察预警阈值`() {
        assertEquals(FluidState.HEALTHY, QBFluid.stateOf(percent = 41f))
        assertEquals(FluidState.CAUTION, QBFluid.stateOf(percent = 40f))
        assertEquals(FluidState.CAUTION, QBFluid.stateOf(percent = 21f))
        assertEquals(FluidState.ALERT, QBFluid.stateOf(percent = 20f))
        assertEquals(FluidState.ALERT, QBFluid.stateOf(percent = 5f))
    }

    @Test
    fun `状态_燃尽天数`() {
        assertEquals(FluidState.HEALTHY, QBFluid.stateOf(daysLeft = 7.5))
        assertEquals(FluidState.CAUTION, QBFluid.stateOf(daysLeft = 7.0))
        assertEquals(FluidState.CAUTION, QBFluid.stateOf(daysLeft = 4.0))
        assertEquals(FluidState.ALERT, QBFluid.stateOf(daysLeft = 3.0))
    }

    @Test
    fun `状态_最坏信号优先_转负与失败`() {
        assertEquals(FluidState.ALERT, QBFluid.stateOf(percent = 90f, negative = true))
        assertEquals(FluidState.STALE, QBFluid.stateOf(percent = 90f, failed = true))
        // 额度充裕但燃尽 2 天 -> 预警
        assertEquals(FluidState.ALERT, QBFluid.stateOf(percent = 80f, daysLeft = 2.0))
        // 阈值可配
        assertEquals(FluidState.ALERT, QBFluid.stateOf(percent = 25f, threshold = 30f))
    }

    @Test
    fun `状态_无信号时不报错`() {
        assertEquals(FluidState.HEALTHY, QBFluid.stateOf())
    }

    @Test
    fun `toneFor_随状态切换色板`() {
        assertEquals(QBFluid.healthy, QBFluid.toneFor(percent = 60f))
        assertEquals(QBFluid.caution, QBFluid.toneFor(percent = 30f))
        assertEquals(QBFluid.alert, QBFluid.toneFor(percent = 10f))
        assertEquals(QBFluid.stale, QBFluid.toneFor(percent = 60f, failed = true))
        assertNotEquals(QBFluid.healthy, QBFluid.tone(FluidState.ALERT))
    }

    // ── 不透明度档位与波形常量 ─────────────────────────────────────────────

    @Test
    fun `不透明度三档`() {
        assertEquals(0.80f, QBFluid.alpha(80), 0f)
        assertEquals(0.94f, QBFluid.alpha(94), 0f)
        assertEquals(1.00f, QBFluid.alpha(100), 0f)
        assertEquals(0.94f, QBFluid.alpha(77), 0f)
    }

    @Test
    fun `wave_静态五档与参数`() {
        assertEquals(listOf(0, 20, 45, 75, 100), QBFluid.Wave.STATIC_LEVELS)
        assertTrue(QBFluid.Wave.AMP_NORMAL_DP in 2f..3f)
        assertTrue(QBFluid.Wave.AMP_REFRESH_DP in 4f..5f)
        assertEquals(4200, QBFluid.Wave.PERIOD_NORMAL_MS)
        assertEquals(1800, QBFluid.Wave.PERIOD_REFRESH_MS)
        assertEquals(1.25f, QBFluid.Wave.WAVELENGTH_FACTOR, 0f)
    }
}

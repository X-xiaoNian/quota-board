package com.glmquota.widget.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import kotlin.math.max

/**
 * Fluid Glass（动能液态玻璃）token 与液位数学 —— v1.30。
 *
 * 与 docs/DESIGN.md §8 一一对应：色板（8.1）、不透明度档位（8.2）、语义状态（8.3）、
 * 液位映射（8.4）、波纹参数（8.5）。本文件是纯逻辑（无 Compose 绘制），
 * 可单测；绘制组件见 ui/components/QBFluidViz.kt。
 *
 * 核心原则：余额型（AMOUNT）保持克制 —— 不出现 %、圆环、进度条、倒计时，
 * 只用「液面高度 + 柔和波纹线」表达消耗与燃尽节奏；窗口型（QUOTA）可用液态圆环与能量条。
 */
object QBFluid {

    // ── 8.1 画布与玻璃材质 ────────────────────────────────────────────────

    @Immutable
    data class Palette(
        val surfaceCanvas: Color,
        val glassBase: Color,
        val glassStrokeTop: Color,
        val glassStrokeBottom: Color,
        val glassShadow: Color,
        val textPrimary: Color,
        val textSecondary: Color,
        val textMuted: Color,
    )

    val light = Palette(
        surfaceCanvas = Color(0xFFF3F6FA),
        glassBase = Color(0xFFFFFFFF),
        glassStrokeTop = Color(0xD9FFFFFF),   // #FFFFFF @85%
        glassStrokeBottom = Color(0x99D7E2EE), // #D7E2EE @60%
        glassShadow = Color(0x140F2942),       // #0F2942 @8%
        textPrimary = Color(0xFF0E1726),
        textSecondary = Color(0xFF526075),
        textMuted = Color(0xFF7C8B9E),
    )

    val dark = Palette(
        surfaceCanvas = Color(0xFF0B0F14),
        glassBase = Color(0xFF121821),
        glassStrokeTop = Color(0x38FFFFFF),    // #FFFFFF @22%
        glassStrokeBottom = Color(0x0AFFFFFF), // #FFFFFF @4%
        glassShadow = Color(0x73000000),       // #000000 @45%
        textPrimary = Color(0xFFEEF3F8),
        textSecondary = Color(0xFF94A3B8),
        textMuted = Color(0xFF64748B),
    )

    fun palette(isDark: Boolean): Palette = if (isDark) dark else light

    // ── 8.2 不透明度档位（沿用现有设置 80 / 94 / 100） ────────────────────

    const val OPACITY_TRANSLUCENT = 80
    const val OPACITY_STANDARD = 94
    const val OPACITY_OPAQUE = 100

    /** 档位百分数 → alpha（80 → 0.80f · 94 → 0.94f · 100 → 1.00f）；未知档位按标准 0.94f。 */
    fun alpha(opacityPercent: Int): Float = when (opacityPercent) {
        OPACITY_TRANSLUCENT -> 0.80f
        OPACITY_OPAQUE -> 1.00f
        else -> 0.94f
    }

    // ── 8.3 语义色（状态辉光与液面渐变） ─────────────────────────────────

    enum class FluidState { HEALTHY, CAUTION, ALERT, STALE }

    @Immutable
    data class Tone(val start: Color, val end: Color, val glow: Color)

    val healthy = Tone(Color(0xFF22D3EE), Color(0xFF10B981), Color(0x4722D3EE)) // glow #22D3EE @28%
    val caution = Tone(Color(0xFFFBBF24), Color(0xFFF59E0B), Color(0x42F59E0B)) // glow #F59E0B @26%
    val alert = Tone(Color(0xFFFB7185), Color(0xFFEF4444), Color(0x5CF43F5E))   // glow #F43F5E @36%
    val stale = Tone(Color(0xFF94A3B8), Color(0xFF64748B), Color(0x00000000))    // 无辉光

    fun tone(state: FluidState): Tone = when (state) {
        FluidState.HEALTHY -> healthy
        FluidState.CAUTION -> caution
        FluidState.ALERT -> alert
        FluidState.STALE -> stale
    }

    const val DEFAULT_THRESHOLD = 20f

    /**
     * 语义状态判定（§8.3 触发条件）：
     *  - 充裕：额度 > 40% 或 燃尽 > 7 天
     *  - 观察：额度 21%–40% 或 燃尽 4–7 天
     *  - 预警：额度 ≤ 阈值（默认 20%）或 余额跨预警线 / 转负 / 燃尽 ≤ 3 天
     *  - 离线/失败：刷新失败保留上次快照（STALE）
     * 「或」按最坏情况取：任一信号为预警即预警，其次观察，否则充裕。
     */
    fun stateOf(
        percent: Float? = null,
        daysLeft: Double? = null,
        threshold: Float = DEFAULT_THRESHOLD,
        negative: Boolean = false,
        failed: Boolean = false,
    ): FluidState {
        if (failed) return FluidState.STALE
        if (negative) return FluidState.ALERT
        var state = FluidState.HEALTHY
        if (percent != null) {
            when {
                percent <= threshold -> return FluidState.ALERT
                percent <= 40f -> state = FluidState.CAUTION
            }
        }
        if (daysLeft != null) {
            when {
                daysLeft <= 3.0 -> return FluidState.ALERT
                daysLeft <= 7.0 && state == FluidState.HEALTHY -> state = FluidState.CAUTION
            }
        }
        return state
    }

    /** stateOf + tone 一步到位。 */
    fun toneFor(
        percent: Float? = null,
        daysLeft: Double? = null,
        threshold: Float = DEFAULT_THRESHOLD,
        negative: Boolean = false,
        failed: Boolean = false,
    ): Tone = tone(stateOf(percent, daysLeft, threshold, negative, failed))

    // ── 8.3b 负载型状态（Phase 1 服务器监控） ────────────────────────────

    /** 负载型分档阈值：占用 < 60% 充裕；60%–79% 观察；≥ 80% 预警。 */
    const val LOAD_CAUTION_AT = 60f
    const val LOAD_ALERT_AT = 80f

    /** 到期型分档阈值（天）：> 30 充裕；8–30 观察；≤ 7 预警。 */
    const val EXPIRY_CAUTION_AT = 30.0
    const val EXPIRY_ALERT_AT = 7.0

    /**
     * 负载型（USAGE_PERCENT）状态判定：方向与余量型相反 —— 百分比越高越危险。
     * 独立于 [stateOf]：余量型 / 余额型逻辑不受影响；离线态由调用方用 failed → STALE 处理。
     */
    fun loadStateOf(usage: Double): FluidState = when {
        usage >= LOAD_ALERT_AT.toDouble() -> FluidState.ALERT
        usage >= LOAD_CAUTION_AT.toDouble() -> FluidState.CAUTION
        else -> FluidState.HEALTHY
    }

    /** loadStateOf + tone 一步到位。 */
    fun loadToneFor(usage: Double, failed: Boolean = false): Tone =
        if (failed) tone(FluidState.STALE) else tone(loadStateOf(usage))

    // ── 8.3c 到期倒计时状态（Phase 2 云账户） ───────────────────────────

    /**
     * 到期型（DURATION · 单位"天"）状态判定：剩余越多越健康。
     * > 30 天 HEALTHY / 8–30 天 CAUTION / ≤ 7 天（含已过期）ALERT。
     * 独立于余量型 [stateOf] 与负载型 [loadStateOf]，互不影响。
     */
    fun expiryStateOf(daysLeft: Double): FluidState = when {
        daysLeft <= EXPIRY_ALERT_AT -> FluidState.ALERT
        daysLeft <= EXPIRY_CAUTION_AT -> FluidState.CAUTION
        else -> FluidState.HEALTHY
    }

    /** expiryStateOf + tone 一步到位。 */
    fun expiryToneFor(daysLeft: Double, failed: Boolean = false): Tone =
        if (failed) tone(FluidState.STALE) else tone(expiryStateOf(daysLeft))

    // ── 8.4 液位映射 ─────────────────────────────────────────────────────

    /** 最小可见液位：0 < level < 0.08 时抬到 8%，避免细条不可见。 */
    const val MIN_VISIBLE_LEVEL = 0.08f

    /**
     * 窗口型（QUOTA）：level = clamp(remainingPercent / 100, 0, 1)。
     * level == 0 → 0（空液位 · 底座 2dp 警示描边）；0 < level < 0.08 → 8%；其余按真实比例。
     */
    fun quotaLevel(remainingPercent: Float): Float {
        if (remainingPercent <= 0f) return 0f
        val raw = (remainingPercent / 100f).coerceIn(0f, 1f)
        return if (raw < MIN_VISIBLE_LEVEL) MIN_VISIBLE_LEVEL else raw
    }

    /**
     * 余额型（AMOUNT）参考基准：safeCeiling = max(alertThreshold × 5, currentBalance)。
     * 默认预警线 20% 时，安全满格 = 5 倍预警线。余额无天然上限，禁止伪造百分比。
     */
    fun safeCeiling(alertThreshold: Double, currentBalance: Double): Double =
        max(alertThreshold * 5.0, currentBalance)

    /**
     * 余额型液位：currentBalance <= 0 → 0（转负触发珊瑚红微弱边缘辉光）；
     * 否则 clamp(currentBalance / safeCeiling, 0.08, 1)。
     */
    fun amountLevel(currentBalance: Double, alertThreshold: Double): Float {
        if (currentBalance <= 0.0) return 0f
        val ceiling = safeCeiling(alertThreshold, currentBalance)
        if (ceiling <= 0.0) return MIN_VISIBLE_LEVEL
        return (currentBalance / ceiling).coerceIn(MIN_VISIBLE_LEVEL.toDouble(), 1.0).toFloat()
    }

    /** 余额型「预警水位线」：alertThreshold / safeCeiling，卡片背景上 1dp 虚线。 */
    fun warningLine(alertThreshold: Double, currentBalance: Double): Float {
        val ceiling = safeCeiling(alertThreshold, currentBalance)
        if (ceiling <= 0.0) return 0f
        return (alertThreshold / ceiling).coerceIn(0.0, 1.0).toFloat()
    }

    // ── 8.5 液面波纹参数（Wave） ─────────────────────────────────────────

    object Wave {
        /** 正常态振幅 2–3dp。 */
        const val AMP_NORMAL_DP = 2.5f

        /** 刷新态振幅 4–5dp。 */
        const val AMP_REFRESH_DP = 4.5f

        /** 波长 = 卡片宽度 × 1.25。 */
        const val WAVELENGTH_FACTOR = 1.25f

        /** 正常态相位周期 4200ms。 */
        const val PERIOD_NORMAL_MS = 4200

        /** 刷新态相位周期 1800ms（叠加斜向高光 Shimmer）。 */
        const val PERIOD_REFRESH_MS = 1800

        /** 小组件静态档位：预渲染 5 档高度，不在后台推进动画帧。 */
        val STATIC_LEVELS = listOf(0, 20, 45, 75, 100)
    }
}

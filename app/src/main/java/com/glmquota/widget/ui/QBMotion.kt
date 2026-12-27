package com.glmquota.widget.ui

import android.app.Activity
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.glmquota.widget.R
import kotlinx.coroutines.delay

/**
 * QB 动效基座（v1.37 精调）：
 *  - 统一采用 EaseOutExpo（快启慢落）与物理阻尼 Spring，消除匀速迟钝与卡片乱飞感；
 *  - 全局「减少动效」开关 || 系统动画时长=0 时一律瞬时落位（snap）。
 */
object QBMotion {

    const val FAST = 160
    const val NORMAL = 260
    const val NUMBER = 480
    const val BAR = 440
    const val GAUGE = 520

    // ── Fluid Glass 动效时长 ────────────────────────────────────────────────

    const val LIQUID = 560
    const val CARD_ENTER = 340
    const val CARD_STAGGER = 40
    const val LOADING_CYCLE = 1400
    const val SUCCESS = 900
    const val ERROR_SHAKE = 320
    const val COOLDOWN_SECONDS = 60

    /** 苹果 / OriginOS 级「快启慢落」精密缓动曲线：瞬间响应、落位细腻克制。 */
    val EaseOutExpo: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    /** 柔顺过渡曲线：用于颜色、透明度与尺寸衔接。 */
    val EaseSmooth: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    private const val PREFS = "glm_quota_prefs"
    private const val KEY = "motion_reduce"
    private const val KEY_LUMINESCENCE = "motion_luminescence"

    var motionStateVersion by mutableIntStateOf(0)
        private set

    fun reduced(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY, false)) return true
        val scale = try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        } catch (_: Throwable) {
            1f
        }
        return scale <= 0f
    }

    fun setReduced(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY, value).apply()
        motionStateVersion += 1
    }

    /** 流光氛围开关（默认开启；关闭流畅动效时自动禁用）。 */
    fun luminescence(context: Context): Boolean {
        if (reduced(context)) return false
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_LUMINESCENCE, true)
    }

    fun setLuminescence(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_LUMINESCENCE, value).apply()
        motionStateVersion += 1
    }

    fun openWithTransition(activity: Activity) {
        if (reduced(activity)) return
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(R.anim.qb_enter, R.anim.qb_exit)
    }

    fun closeWithTransition(activity: Activity) {
        if (reduced(activity)) return
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(R.anim.qb_pop_enter, R.anim.qb_pop_exit)
    }

    // ── 物理阻尼弹簧曲线 ────────────────────────────────────────────────────

    /** 按钮按压、胶囊切换、勾选微弹：利落跟手、不过度回弹。 */
    fun <T> springSnappy(): SpringSpec<T> = spring(dampingRatio = 0.80f, stiffness = 620f)

    /** 液位、圆环、高度伸缩：有液体阻尼感、顺滑无抖动。 */
    fun <T> springFluid(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = 260f)

    /** 颜色与透明度平滑过渡。 */
    fun <T> easeStandard(): TweenSpec<T> = tween(260, easing = EaseSmooth)

    fun <T> easeExit(): TweenSpec<T> = tween(180, easing = FastOutLinearInEasing)
}

@Composable
fun rememberReducedMotion(): Boolean {
    val ctx = LocalContext.current
    val v = QBMotion.motionStateVersion
    return remember(v) { QBMotion.reduced(ctx) }
}

/** 响应式读取「流光氛围」是否开启（减少动效开启时恒为 false）。 */
@Composable
fun rememberLuminescenceEnabled(): Boolean {
    val ctx = LocalContext.current
    val v = QBMotion.motionStateVersion
    return remember(v) { QBMotion.luminescence(ctx) }
}

/** 精密缓动浮点插值：减少动效时瞬时落位，否则采用 EaseOutExpo。 */
@Composable
fun qbAnimatedFloat(
    target: Float,
    reduced: Boolean,
    durationMs: Int = QBMotion.NORMAL,
): State<Float> = animateFloatAsState(
    targetValue = target,
    animationSpec = if (reduced) snap() else tween(durationMs, easing = QBMotion.EaseOutExpo),
    label = "qbFloat",
)

/** 物理弹簧浮点插值：用于圆环、能量条、液位原地丝滑变形。 */
@Composable
fun qbSpringFloat(
    target: Float,
    reduced: Boolean,
): State<Float> = animateFloatAsState(
    targetValue = target,
    animationSpec = if (reduced) snap() else QBMotion.springFluid(),
    label = "qbSpringFloat",
)

@Composable
fun qbAnimatedInt(
    target: Int,
    reduced: Boolean,
    durationMs: Int = QBMotion.NUMBER,
): State<Int> = animateIntAsState(
    targetValue = target,
    animationSpec = if (reduced) snap() else tween(durationMs, easing = QBMotion.EaseOutExpo),
    label = "qbInt",
)

/** 页面首次进入的克制微浮现（仅播放一次，上浮 10dp + 柔和淡入）。 */
fun Modifier.qbEnterReveal(
    index: Int,
    reduced: Boolean,
): Modifier = composed {
    if (reduced) return@composed this
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (index > 0) delay((index * QBMotion.CARD_STAGGER).toLong().coerceAtMost(200L))
        shown = true
    }
    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(QBMotion.CARD_ENTER, easing = QBMotion.EaseOutExpo),
        label = "qbReveal",
    )
    val dy = with(LocalDensity.current) { 10.dp.toPx() }
    this.graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * dy
    }
}

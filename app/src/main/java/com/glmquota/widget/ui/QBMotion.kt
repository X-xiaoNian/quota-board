package com.glmquota.widget.ui

import android.app.Activity
import android.content.Context
import android.provider.Settings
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
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.glmquota.widget.R

/**
 * QB 动效基座（v1.20）：
 *  - 全局「减少动效」开关（设置页可切换），关闭后所有动画退化为瞬时（snap）；
 *  - 系统级动画时长缩放为 0 时同样视为减少动效（尊重无障碍设置）；
 *  - 页面切换动画走 anim 资源 + overridePendingTransition。
 */
object QBMotion {

    /** 状态点 / 小元素过渡。 */
    const val FAST = 150

    /** 常规过渡（chip / 卡片 / 页面元素）。 */
    const val NORMAL = 240

    /** 数字滚动（余额、百分比大数字）。 */
    const val NUMBER = 600

    /** 条形进度（窗口条）。 */
    const val BAR = 500

    /** 仪表盘（圆环）。 */
    const val GAUGE = 650

    // ── Fluid Glass 动效时长（v1.30 · §4.2） ───────────────────────────────

    /** 数字与液位联动（沿用 650ms 的同一时长）。 */
    const val LIQUID = 650

    /** 卡片入场（单卡 320ms，间隔 45ms，底部上浮 12dp + alpha 0→1）。 */
    const val CARD_ENTER = 320
    const val CARD_STAGGER = 45

    /** 刷新中循环高光带。 */
    const val LOADING_CYCLE = 1400

    /** 刷新成功（液面轻回弹 + 顶部高光闪亮 1 次）。 */
    const val SUCCESS = 900

    /** 刷新失败（横向阻尼微震 ±4dp × 2）。 */
    const val ERROR_SHAKE = 320

    /** 刷新冷却秒数（按钮描边按剩余比例逆时针收缩）。 */
    const val COOLDOWN_SECONDS = 60

    private const val PREFS = "glm_quota_prefs"
    private const val KEY = "motion_reduce"

    /** 是否减少动效：本地开关 || 系统「动画时长缩放 = 关闭」。 */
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
    }

    /** 打开新页面：新页右滑入 + 旧页轻微淡出（共享 X 轴）。 */
    fun openWithTransition(activity: Activity) {
        if (reduced(activity)) return
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(R.anim.qb_enter, R.anim.qb_exit)
    }

    /** 关闭页面：旧页淡入归位 + 当前页右滑出。 */
    fun closeWithTransition(activity: Activity) {
        if (reduced(activity)) return
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(R.anim.qb_pop_enter, R.anim.qb_pop_exit)
    }

    // ── Fluid Glass 物理曲线（v1.30 · §4.1） ───────────────────────────────

    /** 筛选胶囊滑动、按钮按压回弹：spring(dampingRatio = 0.72, stiffness = 420)。 */
    fun <T> springSnappy(): SpringSpec<T> = spring(dampingRatio = 0.72f, stiffness = 420f)

    /** 液位高度变化、数字滚动、卡片展开：spring(dampingRatio = 0.80, stiffness = 220)。 */
    fun <T> springFluid(): SpringSpec<T> = spring(dampingRatio = 0.80f, stiffness = 220f)

    /** 颜色状态切换 / 透明度渐变：tween(280, FastOutSlowInEasing)。 */
    fun <T> easeStandard(): TweenSpec<T> = tween(280, easing = FastOutSlowInEasing)

    /** 错误胶囊收起 / 旧快照淡出：tween(180, FastOutLinearInEasing)。 */
    fun <T> easeExit(): TweenSpec<T> = tween(180, easing = FastOutLinearInEasing)
}

/** 组合内读取减少动效开关（每次进入组合读取一次）。 */
@Composable
fun rememberReducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember { QBMotion.reduced(ctx) }
}

/** 减少动效时瞬时落位，否则按时长补间。 */
@Composable
fun qbAnimatedFloat(
    target: Float,
    reduced: Boolean,
    durationMs: Int = QBMotion.NORMAL,
): State<Float> = animateFloatAsState(
    targetValue = target,
    animationSpec = if (reduced) snap() else tween(durationMs),
    label = "qbFloat",
)

/** 整数版（百分比数字滚动）。 */
@Composable
fun qbAnimatedInt(
    target: Int,
    reduced: Boolean,
    durationMs: Int = QBMotion.NUMBER,
): State<Int> = animateIntAsState(
    targetValue = target,
    animationSpec = if (reduced) snap() else tween(durationMs),
    label = "qbInt",
)

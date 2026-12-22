package com.glmquota.widget.ui

import android.app.Activity
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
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

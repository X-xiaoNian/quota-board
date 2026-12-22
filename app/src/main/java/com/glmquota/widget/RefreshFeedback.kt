package com.glmquota.widget

import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * v7 刷新状态完整动效：空闲 → 刷新中 → 成功 / 失败 → 2.2 秒后回到空闲。
 * 状态落盘在 WidgetPrefs 里，所以任何 widget provider 重建时读到的都是同一份状态。
 */
object RefreshFeedback {
    const val PHASE_IDLE = 0
    const val PHASE_RUNNING = 1
    const val PHASE_OK = 2
    const val PHASE_FAIL = 3

    private val mainHandler = Handler(Looper.getMainLooper())

    fun start(context: Context) {
        val app = context.applicationContext
        WidgetPrefs.setRefreshPhase(app, PHASE_RUNNING)
        WidgetUpdater.updateAll(app)
    }

    fun finish(context: Context, ok: Boolean) {
        val app = context.applicationContext
        WidgetPrefs.setRefreshPhase(app, if (ok) PHASE_OK else PHASE_FAIL)
        val stamp = WidgetPrefs.refreshPhaseAt(app)
        WidgetUpdater.updateAll(app)
        mainHandler.postDelayed({
            if (WidgetPrefs.refreshPhaseAt(app) == stamp &&
                (WidgetPrefs.refreshPhase(app) == PHASE_OK || WidgetPrefs.refreshPhase(app) == PHASE_FAIL)
            ) {
                WidgetPrefs.setRefreshPhase(app, PHASE_IDLE)
                WidgetUpdater.updateAll(app)
            }
        }, 2200L)
    }
}

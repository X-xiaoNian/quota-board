package com.glmquota.widget

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.glmquota.widget.data.RefreshEngine

class QuotaRefreshWorker(appContext: Context, params: WorkerParameters) : Worker(appContext, params) {
    override fun doWork(): Result {
        val manual = inputData.getBoolean(KEY_MANUAL, false)
        return try {
            if (manual) {
                val ids = inputData.getStringArray(KEY_MONITOR_IDS)?.toList().orEmpty()
                val outcome = if (ids.isEmpty()) {
                    RefreshEngine.manualRefreshAll(applicationContext)
                } else {
                    RefreshEngine.manualRefreshSubset(applicationContext, ids)
                }
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(applicationContext, outcome.message, Toast.LENGTH_SHORT).show()
                }
            } else {
                // 自动轮播节拍：刷新前先推进开启自动轮播组件的页码，复用本次刷新
                // 完成后的统一重渲染展示新页；不建高频任务、不发额外请求。
                QuotaWidgetLargeProvider.advanceAutoCarousel(applicationContext)
                WidgetPrefs.markBgRefreshNow(applicationContext)
                RefreshEngine.refreshAllBlocking(applicationContext, "自动", respectMinInterval = true)
            }
            Result.success()
        } catch (t: Throwable) {
            if (manual) Result.failure() else Result.retry()
        }
    }

    companion object {
        const val KEY_MANUAL = "manual"
        const val KEY_MONITOR_IDS = "monitor_ids"
    }
}

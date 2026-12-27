package com.glmquota.widget

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.glmquota.widget.data.RefreshEngine

class QuotaRefreshWorker(appContext: Context, params: WorkerParameters) : Worker(appContext, params) {
    override fun doWork(): Result {
        return try {
            // 自动轮播节拍：刷新前先推进开启自动轮播组件的页码，复用本次刷新
            // 完成后的统一重渲染展示新页；不建高频任务、不发额外请求。
            QuotaWidgetLargeProvider.advanceAutoCarousel(applicationContext)
            WidgetPrefs.markBgRefreshNow(applicationContext)
            RefreshEngine.refreshAllBlocking(applicationContext, "自动")
            Result.success()
        } catch (t: Throwable) {
            Result.retry()
        }
    }
}

package com.glmquota.widget

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.glmquota.widget.data.RefreshEngine

class QuotaRefreshWorker(appContext: Context, params: WorkerParameters) : Worker(appContext, params) {
    override fun doWork(): Result {
        return try {
            RefreshEngine.refreshAllBlocking(applicationContext, "自动")
            Result.success()
        } catch (t: Throwable) {
            Result.retry()
        }
    }
}

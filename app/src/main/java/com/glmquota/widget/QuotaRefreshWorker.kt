package com.glmquota.widget

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

class QuotaRefreshWorker(appContext: Context, params: WorkerParameters) : Worker(appContext, params) {
    override fun doWork(): Result {
        return try {
            if (QuotaStore.apiKey(applicationContext).isBlank()) return Result.success()
            QuotaRepository.refreshBlocking(applicationContext, "自动")
            Result.success()
        } catch (t: Throwable) {
            Result.retry()
        }
    }
}

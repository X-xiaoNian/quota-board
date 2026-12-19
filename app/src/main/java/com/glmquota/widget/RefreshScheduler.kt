package com.glmquota.widget

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/** WorkManager 周期任务：每 15 分钟自动刷新一次（与系统 30 分钟 updatePeriodMillis 互补）。 */
object RefreshScheduler {
    const val PERIODIC_NAME = "glm_quota_periodic"
    const val IMMEDIATE_NAME = "glm_quota_immediate"

    fun ensureScheduled(context: Context) {
        val request = PeriodicWorkRequestBuilder<QuotaRefreshWorker>(15, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun scheduleImmediate(context: Context) {
        val request = OneTimeWorkRequestBuilder<QuotaRefreshWorker>().build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(IMMEDIATE_NAME, ExistingWorkPolicy.REPLACE, request)
    }
}

package com.glmquota.widget

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/** WorkManager 周期任务：每 15 分钟在联网状态下自动刷新一次（与系统 30 分钟 updatePeriodMillis 互补）。 */
object RefreshScheduler {
    const val PERIODIC_NAME = "glm_quota_periodic"
    const val IMMEDIATE_NAME = "glm_quota_immediate"
    const val MANUAL_NAME = "glm_quota_manual"

    private val networkConstraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun ensureScheduled(context: Context) {
        val request = PeriodicWorkRequestBuilder<QuotaRefreshWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun scheduleImmediate(context: Context) {
        val request = OneTimeWorkRequestBuilder<QuotaRefreshWorker>()
            .setConstraints(networkConstraints)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(IMMEDIATE_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    /** 桌面小组件点击手动刷新：交由 WorkManager 异步执行，避免 BroadcastReceiver goAsync 10s 超时风险。 */
    fun scheduleManualRefresh(context: Context) {
        val request = OneTimeWorkRequestBuilder<QuotaRefreshWorker>()
            .setInputData(workDataOf(QuotaRefreshWorker.KEY_MANUAL to true))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(MANUAL_NAME, ExistingWorkPolicy.KEEP, request)
    }
}

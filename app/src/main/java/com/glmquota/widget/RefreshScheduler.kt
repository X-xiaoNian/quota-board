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

/** WorkManager 周期任务：按用户配置的间隔（默认 15 分钟）与网络约束自动刷新。 */
object RefreshScheduler {
    const val PERIODIC_NAME = "glm_quota_periodic"
    const val IMMEDIATE_NAME = "glm_quota_immediate"
    const val MANUAL_NAME = "glm_quota_manual"

    private fun autoConstraints(context: Context): Constraints {
        val netType = if (WidgetPrefs.wifiOnlyAutoRefresh(context)) {
            NetworkType.UNMETERED
        } else {
            NetworkType.CONNECTED
        }
        return Constraints.Builder()
            .setRequiredNetworkType(netType)
            .build()
    }

    private val connectedConstraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun ensureScheduled(context: Context) {
        val intervalMin = WidgetPrefs.refreshIntervalMinutes(context)
        val request = PeriodicWorkRequestBuilder<QuotaRefreshWorker>(intervalMin, TimeUnit.MINUTES)
            .setConstraints(autoConstraints(context))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun scheduleImmediate(context: Context) {
        val request = OneTimeWorkRequestBuilder<QuotaRefreshWorker>()
            .setConstraints(connectedConstraints)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(IMMEDIATE_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    /**
     * 桌面小组件点击手动刷新：交由 WorkManager 异步执行，避免 BroadcastReceiver goAsync 10s 超时风险。
     * 传入非空 monitorIds 时仅定向刷新对应实例；为空则刷新全部启用实例。
     */
    fun scheduleManualRefresh(context: Context, monitorIds: List<String> = emptyList()) {
        val builder = OneTimeWorkRequestBuilder<QuotaRefreshWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        val data = if (monitorIds.isEmpty()) {
            workDataOf(QuotaRefreshWorker.KEY_MANUAL to true)
        } else {
            workDataOf(
                QuotaRefreshWorker.KEY_MANUAL to true,
                QuotaRefreshWorker.KEY_MONITOR_IDS to monitorIds.toTypedArray(),
            )
        }
        builder.setInputData(data)
        WorkManager.getInstance(context)
            .enqueueUniqueWork(MANUAL_NAME, ExistingWorkPolicy.KEEP, builder.build())
    }
}

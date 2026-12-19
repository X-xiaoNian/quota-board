package com.glmquota.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/** 2×1 详细卡片：5 小时主指标 + 剩余数值 + 重置倒计时 + 周窗口小字 + 刷新按钮。 */
class QuotaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        RefreshScheduler.ensureScheduled(context)
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, WidgetRenderer.buildDetailed(context, id))
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        appWidgetManager.updateAppWidget(appWidgetId, WidgetRenderer.buildDetailed(context, appWidgetId))
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshScheduler.ensureScheduled(context)
        if (QuotaStore.hasKey(context)) RefreshScheduler.scheduleImmediate(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_CYCLE_METRIC) {
            val mode = QuotaStore.cycleMetricMode(context)
            val label = when (mode) {
                1 -> "5 小时窗口"
                2 -> "每周窗口"
                else -> "自动（主窗口）"
            }
            WidgetUpdater.updateAll(context)
            Toast.makeText(context.applicationContext, "主指标：$label", Toast.LENGTH_SHORT).show()
            return
        }
        if (intent.action == ACTION_REFRESH) {
            val pending = goAsync()
            Thread {
                try {
                    val outcome = QuotaRefreshFlow.manualRefresh(context)
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(context.applicationContext, outcome.message, Toast.LENGTH_SHORT).show()
                    }
                } catch (_: Throwable) {
                } finally {
                    pending.finish()
                }
            }.start()
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.glmquota.widget.action.REFRESH"
        const val ACTION_CYCLE_METRIC = "com.glmquota.widget.action.CYCLE_METRIC"
    }
}

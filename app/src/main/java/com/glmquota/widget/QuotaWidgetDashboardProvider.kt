package com.glmquota.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import com.glmquota.widget.data.MonitorRepository

/** 2×2 双环仪表盘：外环 5 小时、内环每周，中间主指标 + 倒计时 + 24h 折线。 */
class QuotaWidgetDashboardProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        RefreshScheduler.ensureScheduled(context)
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, WidgetRenderer.buildDashboard(context, id))
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        appWidgetManager.updateAppWidget(appWidgetId, WidgetRenderer.buildDashboard(context, appWidgetId))
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshScheduler.ensureScheduled(context)
        if (MonitorRepository.enabledMonitors(context).isNotEmpty()) RefreshScheduler.scheduleImmediate(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (id in appWidgetIds) MonitorRepository.deleteBinding(context, id)
    }
}

package com.glmquota.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.RefreshEngine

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
        if (MonitorRepository.enabledMonitors(context).isNotEmpty()) RefreshScheduler.scheduleImmediate(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (id in appWidgetIds) {
            MonitorRepository.deleteBinding(context, id)
            WidgetPrefs.clearWidgetState(context, id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH -> {
                val pending = goAsync()
                Thread {
                    try {
                        val outcome = RefreshEngine.manualRefreshAll(context)
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(context.applicationContext, outcome.message, Toast.LENGTH_SHORT).show()
                        }
                    } catch (_: Throwable) {
                    } finally {
                        pending.finish()
                    }
                }.start()
            }

            // v13 卡片分页：底部隐形点击区触发，按 delta 循环翻页后只重渲染这一个 widget。
            ACTION_CYCLE_PAGE -> {
                val id = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID,
                )
                if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    val delta = intent.getIntExtra(EXTRA_DELTA, 1)
                    val total = WidgetRenderer.pageCount(context, id)
                    WidgetPrefs.cyclePageIndex(context, id, total, delta)
                    WidgetUpdater.updateOne(context, id)
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.glmquota.widget.action.REFRESH"
        const val ACTION_CYCLE_PAGE = "com.glmquota.widget.action.CYCLE_PAGE"
        const val EXTRA_DELTA = "extra_delta"

        /**
         * 自动轮播节拍：随周期刷新 tick 对开启自动轮播的组件翻到下一页（循环）。
         * 只推进本地页码，不发网络请求；异常被吞掉，不影响手动翻页。
         */
        fun advanceAutoCarousel(context: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(context)
                val providers = listOf(
                    QuotaWidgetProvider::class.java,
                    QuotaWidgetSmallProvider::class.java,
                    QuotaWidgetDashboardProvider::class.java,
                    QuotaWidgetWideProvider::class.java,
                    QuotaWidgetMediumProvider::class.java,
                    QuotaWidgetLargeProvider::class.java,
                )
                for (cls in providers) {
                    for (id in mgr.getAppWidgetIds(ComponentName(context, cls))) {
                        val total = WidgetRenderer.pageCount(context, id)
                        if (total > 1 && WidgetPrefs.autoRotate(context, id)) {
                            WidgetPrefs.cyclePageIndex(context, id, total, 1)
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }
}

package com.glmquota.widget

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.glmquota.widget.data.MonitorRepository

/**
 * 动态注册系统主题 / 壁纸变化广播：清掉 WallpaperManager 亮度缓存并重绘全部小组件，
 * 让「自动（系统/壁纸）」主题能及时跟随壁纸变化（Application.onCreate 每个进程只跑一次）。
 */
class GlmQuotaApp : Application() {

    private val appearanceReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            WidgetStyle.invalidateWallpaperCache()
            WidgetUpdater.updateAll(this@GlmQuotaApp)
        }
    }

    override fun onCreate() {
        super.onCreate()
        // v12：后台线程完成旧数据迁移（幂等），避免 UI 首次访问时在主线程建库。
        Thread {
            try {
                MonitorRepository.ensureMigrated(this@GlmQuotaApp)
            } catch (_: Throwable) {
            }
        }.start()
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_CONFIGURATION_CHANGED)
                addAction(Intent.ACTION_WALLPAPER_CHANGED)
            }
            ContextCompat.registerReceiver(
                this,
                appearanceReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (t: Throwable) {
            // 注册失败不影响核心功能：WidgetStyle 的 60s 缓存会在下轮刷新时重新取壁纸色。
        }
    }
}

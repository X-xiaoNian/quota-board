package com.glmquota.widget.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * 多监控数据库（v12）：实例、快照、状态、历史、趋势、组件绑定。
 *
 * allowMainThreadQueries：桌面小组件 onUpdate 在主线程构建 RemoteViews，
 * 必须同步拿到绑定与快照；数据量小（单表几十行）可接受。
 */
@Database(
    entities = [
        MonitorInstanceEntity::class,
        MonitorSnapshotEntity::class,
        MonitorStatusEntity::class,
        MonitorHistoryEntity::class,
        MonitorTrendEntity::class,
        WidgetBindingEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class MonitorDatabase : RoomDatabase() {

    abstract fun dao(): MonitorDao

    companion object {
        private const val DB_NAME = "quota_board.db"

        @Volatile
        private var instance: MonitorDatabase? = null

        fun get(context: Context): MonitorDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MonitorDatabase::class.java,
                    DB_NAME,
                )
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .allowMainThreadQueries()
                    .build()
                    .also { instance = it }
            }

        fun dao(context: Context): MonitorDao = get(context).dao()
    }
}

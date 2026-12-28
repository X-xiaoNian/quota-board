package com.glmquota.widget.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
    version = 3,
    exportSchema = false,
)
abstract class MonitorDatabase : RoomDatabase() {

    abstract fun dao(): MonitorDao

    companion object {
        private const val DB_NAME = "quota_board.db"

        /** v1.34：monitor_trend 增加 weeklyPct 列（周窗口剩余百分比）。 */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE monitor_trend ADD COLUMN weeklyPct INTEGER")
            }
        }

        /** Phase 1 服务器监控：monitors 增加 metaJson 扩展配置列（非密钥元数据，默认空串）。 */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE monitors ADD COLUMN metaJson TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile
        private var instance: MonitorDatabase? = null

        fun get(context: Context): MonitorDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MonitorDatabase::class.java,
                    DB_NAME,
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .allowMainThreadQueries()
                    .build()
                    .also { instance = it }
            }

        fun dao(context: Context): MonitorDao = get(context).dao()
    }
}

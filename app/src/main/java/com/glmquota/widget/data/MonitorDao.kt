package com.glmquota.widget.data

import androidx.room.Delete
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert

/** 全部为同步 DAO：调用方负责线程（后台 / widget 的主线程短查询已在 DB 上放开）。 */
@Dao
interface MonitorDao {

    // ── monitors ───────────────────────────────────────────────────────
    @Query("SELECT * FROM monitors ORDER BY sortOrder ASC, createdAt ASC")
    fun listMonitors(): List<MonitorInstanceEntity>

    @Query("SELECT * FROM monitors WHERE enabled = 1 ORDER BY sortOrder ASC, createdAt ASC")
    fun listEnabledMonitors(): List<MonitorInstanceEntity>

    @Query("SELECT * FROM monitors WHERE id = :id")
    fun monitor(id: String): MonitorInstanceEntity?

    @Query("SELECT COUNT(*) FROM monitors WHERE sourceId = :sourceId AND name = :name")
    fun countBySourceName(sourceId: String, name: String): Int

    @Query("SELECT MAX(sortOrder) FROM monitors")
    fun maxSortOrder(): Int?

    @Query("SELECT COUNT(*) FROM monitors")
    fun countMonitors(): Int

    @Upsert
    fun upsertMonitor(e: MonitorInstanceEntity)

    @Delete
    fun deleteMonitor(e: MonitorInstanceEntity)

    @Query("DELETE FROM monitors WHERE id = :id")
    fun deleteMonitorById(id: String)

    // ── snapshots ──────────────────────────────────────────────────────
    @Upsert
    fun upsertSnapshot(e: MonitorSnapshotEntity)

    @Query("SELECT * FROM monitor_snapshots WHERE monitorId = :id")
    fun snapshot(id: String): MonitorSnapshotEntity?

    @Query("SELECT * FROM monitor_snapshots")
    fun allSnapshots(): List<MonitorSnapshotEntity>

    @Query("DELETE FROM monitor_snapshots WHERE monitorId = :id")
    fun deleteSnapshot(id: String)

    // ── status ─────────────────────────────────────────────────────────
    @Upsert
    fun upsertStatus(e: MonitorStatusEntity)

    @Query("SELECT * FROM monitor_status WHERE monitorId = :id")
    fun status(id: String): MonitorStatusEntity?

    @Query("SELECT * FROM monitor_status")
    fun allStatuses(): List<MonitorStatusEntity>

    @Query("DELETE FROM monitor_status WHERE monitorId = :id")
    fun deleteStatus(id: String)

    // ── history ────────────────────────────────────────────────────────
    @Insert
    fun insertHistory(e: MonitorHistoryEntity)

    @Query("SELECT * FROM monitor_history WHERE monitorId = :id ORDER BY time DESC LIMIT :limit")
    fun historyOf(id: String, limit: Int): List<MonitorHistoryEntity>

    @Query("SELECT * FROM monitor_history ORDER BY time DESC LIMIT :limit")
    fun historyAll(limit: Int): List<MonitorHistoryEntity>

    @Query("DELETE FROM monitor_history WHERE monitorId = :id")
    fun deleteHistoryByMonitor(id: String)

    /** 每实例历史裁剪：只保留最近 keep 条。 */
    @Query(
        "DELETE FROM monitor_history WHERE monitorId = :id AND rowId NOT IN " +
            "(SELECT rowId FROM monitor_history WHERE monitorId = :id ORDER BY time DESC LIMIT :keep)"
    )
    fun trimHistory(id: String, keep: Int)

    /** 数据管理 · 清空全部刷新历史。 */
    @Query("DELETE FROM monitor_history")
    fun clearHistory()

    // ── trend ──────────────────────────────────────────────────────────
    @Insert
    fun insertTrend(e: MonitorTrendEntity)

    @Query("SELECT * FROM monitor_trend WHERE monitorId = :id AND time >= :since ORDER BY time ASC")
    fun trendOf(id: String, since: Long): List<MonitorTrendEntity>

    @Query("DELETE FROM monitor_trend WHERE monitorId = :id")
    fun deleteTrendByMonitor(id: String)

    @Query("DELETE FROM monitor_trend WHERE time < :cutoff")
    fun trimTrend(cutoff: Long)

    /** 数据管理 · 清空全部趋势样本。 */
    @Query("DELETE FROM monitor_trend")
    fun clearTrend()

    // ── widget bindings ────────────────────────────────────────────────
    @Upsert
    fun upsertBinding(e: WidgetBindingEntity)

    @Query("SELECT * FROM widget_bindings WHERE appWidgetId = :widgetId")
    fun binding(widgetId: Int): WidgetBindingEntity?

    @Query("SELECT * FROM widget_bindings")
    fun allBindings(): List<WidgetBindingEntity>

    @Query("DELETE FROM widget_bindings WHERE appWidgetId = :widgetId")
    fun deleteBinding(widgetId: Int)

    /** 绑定列表 JSON 里包含该实例的绑定（删除实例时清理）。 */
    @Query("SELECT * FROM widget_bindings WHERE monitorIds LIKE :pattern")
    fun bindingsContaining(pattern: String): List<WidgetBindingEntity>
}

package com.glmquota.widget.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject

/**
 * 指标类型（v12）：
 *  - PERCENTAGE：真实百分比指标（GLM 窗口的剩余百分比，接口直接给出）。
 *  - AMOUNT    ：金额指标（DeepSeek 余额，展示真实金额，不做百分比伪装）。
 *  - COUNT     ：配额点数（GLM 窗口的 remaining/usage，同时有真实百分比）。
 *  - DURATION  ：预留。
 *  - USAGE_PERCENT（Phase 1 服务器）：负载型占用百分比 —— 数值越高越危险，与余量型语义相反。
 *  - STATUS     （Phase 1 服务器）：在线 / 运行状态型指标（如 uptime、在线标记）。
 */
enum class MetricType { PERCENTAGE, AMOUNT, COUNT, DURATION, USAGE_PERCENT, STATUS;

    companion object {
        fun from(raw: String): MetricType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PERCENTAGE
    }
}

/**
 * 单个监控指标（平台 Adapter 产出，JSON 存进 [MonitorSnapshotEntity]）。
 *
 *  - currentValue / totalValue：AMOUNT 单位为「元」；COUNT 为配额点；PERCENTAGE 为百分比数值。
 *    USAGE_PERCENT：currentValue = 占用百分比（0–100），totalValue 恒为 100；附带量纲（MiB/GiB）
 *    时由 Adapter 直接把它写进 unit，折算说明走展示层。
 *  - remainingPercent：仅 PERCENTAGE / COUNT 有真实值；AMOUNT 恒为 null —— 不把估算伪装成官方配额百分比。
 *    USAGE_PERCENT 不写 remainingPercent（其语义是「已用百分比」而非「剩余百分比」）。
 *  - AMOUNT 的低量预警用实例的 lowThreshold 解释为「元」；其余类型解释为「百分比」。
 */
data class MonitorMetric(
    val id: String,
    val label: String,
    val type: MetricType,
    val currentValue: Double,
    val totalValue: Double,
    val unit: String,
    val resetAt: Long,
    val remainingPercent: Double?,
) {
    val isPrimary: Boolean get() = id.endsWith(MONITOR_MAIN_SUFFIX)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("label", label)
        .put("type", type.name)
        .put("currentValue", currentValue)
        .put("totalValue", totalValue)
        .put("unit", unit)
        .put("resetAt", resetAt)
        .put("remainingPercent", remainingPercent ?: JSONObject.NULL)

    companion object {
        /** 主指标约定后缀（Adapter 产出的第一个主指标 id 以此结尾）。 */
        const val MONITOR_MAIN_SUFFIX = "_main"
        const val MONITOR_SECOND_SUFFIX = "_second"

        fun fromJson(o: JSONObject): MonitorMetric = MonitorMetric(
            id = o.optString("id", "metric"),
            label = o.optString("label", ""),
            type = MetricType.from(o.optString("type", "PERCENTAGE")),
            currentValue = o.optDouble("currentValue", 0.0),
            totalValue = o.optDouble("totalValue", 0.0),
            unit = o.optString("unit", ""),
            resetAt = o.optLong("resetAt", 0L),
            remainingPercent = if (o.isNull("remainingPercent")) null else o.optDouble("remainingPercent", 0.0),
        )

        fun listToJson(metrics: List<MonitorMetric>): JSONArray {
            val arr = JSONArray()
            metrics.forEach { arr.put(it.toJson()) }
            return arr
        }

        fun listFromJson(raw: String): List<MonitorMetric> {
            if (raw.isBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { fromJson(it) }
                }
            } catch (t: Throwable) {
                emptyList()
            }
        }

        /** 主指标：id 以 _main 结尾的优先，否则第一个。 */
        fun primaryOf(metrics: List<MonitorMetric>): MonitorMetric? =
            metrics.firstOrNull { it.id.endsWith(MONITOR_MAIN_SUFFIX) } ?: metrics.firstOrNull()

        /** 次指标：非主指标的第一个（无则 null）。 */
        fun secondOf(metrics: List<MonitorMetric>): MonitorMetric? =
            metrics.firstOrNull { !it.id.endsWith(MONITOR_MAIN_SUFFIX) }

        /** v1.34：周窗口指标（id 含 weekly 或 label 含「周」），余量型按周展示时使用。 */
        fun weeklyOf(metrics: List<MonitorMetric>): MonitorMetric? =
            metrics.firstOrNull { it.id.contains("weekly", ignoreCase = true) || it.label.contains("周") }
    }
}

/** 监控实例（数据隔离主体；id 是全系统主键）。 */
@Entity(tableName = "monitors")
data class MonitorInstanceEntity(
    @PrimaryKey val id: String,
    val sourceId: String,
    val name: String,
    val apiKeyEnc: String,
    val host: String,
    val enabled: Boolean,
    val sortOrder: Int,
    val lowThreshold: Int,
    val createdAt: Long,
    val updatedAt: Long,
    /** 非密钥扩展配置 JSON（自定义内存/磁盘阈值、厂商标签等）；密钥永远只进 apiKeyEnc。 */
    val metaJson: String = "",
) {
    fun apiKey(): String = KeyCrypto.decrypt(apiKeyEnc)
}

/** 每实例最近一次成功快照（失败时保留旧行 —— 不写回）。 */
@Entity(tableName = "monitor_snapshots")
data class MonitorSnapshotEntity(
    @PrimaryKey val monitorId: String,
    val level: String,
    val metricsJson: String,
    val fetchedAt: Long,
) {
    fun metrics(): List<MonitorMetric> = MonitorMetric.listFromJson(metricsJson)
    fun primary(): MonitorMetric? = MonitorMetric.primaryOf(metrics())
    fun second(): MonitorMetric? = MonitorMetric.secondOf(metrics())

    companion object {
        fun of(
            monitorId: String,
            level: String,
            metrics: List<MonitorMetric>,
            fetchedAt: Long,
        ): MonitorSnapshotEntity = MonitorSnapshotEntity(
            monitorId = monitorId,
            level = level,
            metricsJson = MonitorMetric.listToJson(metrics).toString(),
            fetchedAt = fetchedAt,
        )
    }
}

/** 每实例刷新状态（phase 语义与旧全局一致：0 空闲 / 1 刷新中 / 2 成功 / 3 失败）。 */
@Entity(tableName = "monitor_status")
data class MonitorStatusEntity(
    @PrimaryKey val monitorId: String,
    val phase: Int,
    val lastAttemptAt: Long,
    val lastError: String,
    val lastErrorAt: Long,
    val lastManualAt: Long,
    val updatedAt: Long,
) {
    companion object {
        const val PHASE_IDLE = 0
        const val PHASE_RUNNING = 1
        const val PHASE_OK = 2
        const val PHASE_FAIL = 3

        fun idle(monitorId: String, now: Long = System.currentTimeMillis()) =
            MonitorStatusEntity(monitorId, PHASE_IDLE, 0L, "", 0L, 0L, now)
    }
}

/** 每实例刷新历史（上限在写入侧裁剪）。 */
@Entity(tableName = "monitor_history")
data class MonitorHistoryEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val monitorId: String,
    val time: Long,
    val source: String,
    val ok: Boolean,
    val message: String,
)

/** 每实例趋势点：pct 有值为百分比类指标；value 有值为金额（元）；weeklyPct 为周窗口剩余百分比（v1.34 余量型）。 */
@Entity(tableName = "monitor_trend")
data class MonitorTrendEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val monitorId: String,
    val time: Long,
    val pct: Int?,
    val value: Double?,
    val weeklyPct: Int? = null,
)

/** 小组件绑定：SINGLE=单实例，OVERVIEW=多实例汇总。 */
@Entity(tableName = "widget_bindings")
data class WidgetBindingEntity(
    @PrimaryKey val appWidgetId: Int,
    val mode: String,
    val monitorIds: String,
    val updatedAt: Long,
) {
    fun ids(): List<String> = parseIds(monitorIds)

    companion object {
        const val MODE_SINGLE = "SINGLE"
        const val MODE_OVERVIEW = "OVERVIEW"

        fun parseIds(raw: String): List<String> = try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
        } catch (t: Throwable) {
            emptyList()
        }

        fun encodeIds(ids: List<String>): String {
            val arr = JSONArray()
            ids.forEach { arr.put(it) }
            return arr.toString()
        }

        fun single(appWidgetId: Int, monitorId: String, now: Long = System.currentTimeMillis()) =
            WidgetBindingEntity(appWidgetId, MODE_SINGLE, encodeIds(listOf(monitorId)), now)

        fun overview(appWidgetId: Int, ids: List<String>, now: Long = System.currentTimeMillis()) =
            WidgetBindingEntity(appWidgetId, MODE_OVERVIEW, encodeIds(ids), now)
    }
}

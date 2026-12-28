package com.glmquota.widget.data

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import com.glmquota.widget.QuotaSnapshot
import com.glmquota.widget.QuotaWidgetLargeProvider
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import java.util.UUID

/**
 * 多监控仓库（v12）：实例 CRUD、旧 SharedPreferences 数据迁移、组件绑定辅助。
 *
 * 迁移（幂等）：
 *  - v9→v10 分键迁移：裸 api_key/api_host/snapshot_json → *_glm（先于 v12，保证 v9 直升用户不丢 Key）；
 *  - 标记键 legacy_migrated_v12（保留旧 prefs，不清空任何旧键）；
 *  - api_key_glm / api_key_deepseek → 各自的「主账号」实例（Key 经 Keystore 加密入库）；
 *  - 快照迁移时按平台语义重建指标：GLM=COUNT，DeepSeek=AMOUNT 真实金额（丢弃旧参考线口径）；
 *  - 全局 trend_points / history 若只有一个配置过的来源则归属该主实例，
 *    无法确定归属时归入 monitorId="_legacy"（保留展示、标记「旧版」，不随意归属）；
 *  - 现存桌面小组件若无绑定 → 生成默认 SINGLE 绑定指向旧 quota_source 对应主实例。
 */
object MonitorRepository {

    private const val LEGACY_MONITOR_ID = "_legacy"

    /** 旧快照迷你趋势点 / 刷新历史（迁移读取用，与旧 prefs JSON 字段一一对应）。 */
    private data class LegacyTrend(val time: Long, val pct: Int)

    private data class LegacyHistory(
        val time: Long,
        val source: String,
        val ok: Boolean,
        val message: String,
    )

    /** 首页列表行：实例 + 最近快照 + 刷新状态。 */
    data class HomeRow(
        val instance: MonitorInstanceEntity,
        val snapshot: MonitorSnapshotEntity?,
        val status: MonitorStatusEntity?,
    )

    // ── 迁移 ───────────────────────────────────────────────────────────

    @Synchronized
    fun ensureMigrated(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("glm_quota_prefs", Context.MODE_PRIVATE)
        migrateV9Keys(prefs)
        if (prefs.getBoolean("legacy_migrated_v12", false)) return

        val dao = MonitorDatabase.dao(app)
        val glmKey = prefs.getString("api_key_glm", null).orEmpty().trim()
        val dsKey = prefs.getString("api_key_deepseek", null).orEmpty().trim()
        val now = System.currentTimeMillis()

        var glmId: String? = null
        var dsId: String? = null
        if (glmKey.isNotBlank()) glmId = migrateOne(app, dao, prefs, "glm", glmKey, now)
        if (dsKey.isNotBlank()) dsId = migrateOne(app, dao, prefs, "deepseek", dsKey, now)

        // 全局趋势 / 历史：唯一配置来源 → 归属其主实例；多来源 → 标记 _legacy 保留
        val owner = when {
            glmKey.isNotBlank() && dsKey.isBlank() -> glmId
            dsKey.isNotBlank() && glmKey.isBlank() -> dsId
            else -> null
        }
        migrateTrend(app, dao, owner)
        migrateHistory(app, dao, owner)

        // 现存组件：无绑定则默认绑定旧来源主实例（旧全局 quota_source，缺省 glm）
        bindLegacyWidgets(app, dao, when (prefs.getString("quota_source", "glm") ?: "glm") {
            "deepseek" -> dsId
            else -> glmId
        } ?: glmId ?: dsId)

        prefs.edit().putBoolean("legacy_migrated_v12", true).apply()
    }

    /**
     * v9→v10 分键迁移（幂等）：早期版本只有单一 api_key/api_host/snapshot_json，
     * v10 起按来源分键。原实现挂在旧 QuotaStore 的读取路径上，v15 §4.5 收敛到这里，
     * 确保「v9 直升最新版」用户先分键、再走 v12 入库。
     */
    private fun migrateV9Keys(prefs: android.content.SharedPreferences) {
        if (prefs.getString("api_key", null).isNullOrBlank() &&
            prefs.getString("api_host", null).isNullOrBlank() &&
            prefs.getString("snapshot_json", null) == null
        ) return
        val e = prefs.edit()
        val oldKey = prefs.getString("api_key", null)
        if (!oldKey.isNullOrBlank() &&
            prefs.getString("api_key_glm", null).isNullOrBlank()
        ) e.putString("api_key_glm", oldKey)
        val oldHost = prefs.getString("api_host", null)
        if (!oldHost.isNullOrBlank() &&
            prefs.getString("api_host_glm", null).isNullOrBlank()
        ) e.putString("api_host_glm", oldHost)
        val oldSnap = prefs.getString("snapshot_json", null)
        if (oldSnap != null &&
            prefs.getString("snapshot_json_glm", null) == null
        ) e.putString("snapshot_json_glm", oldSnap)
        e.remove("api_key").remove("api_host").remove("snapshot_json").apply()
    }

    /** 迁移单个平台主实例（含快照/状态），返回实例 id；已存在则直接返回既有 id（幂等）。 */
    private fun migrateOne(
        context: Context,
        dao: MonitorDao,
        prefs: android.content.SharedPreferences,
        sourceId: String,
        apiKey: String,
        now: Long,
    ): String? {
        val name = when (sourceId) {
            "deepseek" -> "DeepSeek 主账号"
            else -> "GLM 主账号"
        }
        dao.monitor(id = "$sourceId-legacy-main")?.let { return it.id }
        dao.listMonitors().firstOrNull { it.sourceId == sourceId && it.name == name }?.let { return it.id }

        val adapter = MonitorAdapterRegistry.require(sourceId)
        val host = prefs.getString("api_host_$sourceId", null)?.takeIf { it.isNotBlank() }
            ?: adapter.defaultHost()
        val entity = MonitorInstanceEntity(
            id = "$sourceId-legacy-main",
            sourceId = sourceId,
            name = name,
            apiKeyEnc = KeyCrypto.encrypt(apiKey),
            host = host,
            enabled = true,
            sortOrder = dao.maxSortOrder()?.plus(1) ?: 0,
            lowThreshold = prefs.getInt("low_threshold", 20).coerceIn(1, 100),
            createdAt = now,
            updatedAt = now,
        )
        dao.upsertMonitor(entity)

        // 快照：按平台语义重建指标（DeepSeek 丢弃参考线伪百分比）
        val raw = prefs.getString("snapshot_json_$sourceId", null)
        if (!raw.isNullOrBlank()) {
            try {
                val snap = QuotaSnapshot.fromJson(org.json.JSONObject(raw))
                mapLegacySnapshot(sourceId, snap)?.let {
                    dao.upsertSnapshot(MonitorSnapshotEntity.of(entity.id, snap.level, it, snap.fetchedAt))
                }
            } catch (_: Throwable) {
            }
        }
        // 状态：迁移为空闲（下次刷新会写入真实状态）
        val err = prefs.getString("last_error", null).orEmpty()
        val status = if (err.isNotBlank() &&
            (prefs.getString("quota_source", "glm") ?: "glm") == sourceId
        )
            MonitorStatusEntity(entity.id, MonitorStatusEntity.PHASE_FAIL, now, err, now, 0L, now)
        else MonitorStatusEntity.idle(entity.id, now)
        dao.upsertStatus(status)
        return entity.id
    }

    /** 旧 QuotaSnapshot → 通用指标列表。 */
    private fun mapLegacySnapshot(sourceId: String, snap: QuotaSnapshot): List<MonitorMetric>? {
        return if (sourceId == "deepseek") {
            val out = ArrayList<MonitorMetric>(2)
            snap.balance?.let { w ->
                out.add(
                    MonitorMetric(
                        "balance_main", "账户余额", MetricType.AMOUNT,
                        w.remaining / 100.0, 0.0, "¥", 0L, null,
                    )
                )
            }
            snap.granted?.let { w ->
                out.add(
                    MonitorMetric(
                        "granted_second", "赠送余额（含于总额）", MetricType.AMOUNT,
                        w.remaining / 100.0, 0.0, "¥", 0L, null,
                    )
                )
            }
            out.ifEmpty { null }
        } else {
            val out = ArrayList<MonitorMetric>(2)
            snap.hourly?.let {
                out.add(
                    MonitorMetric(
                        "5h_main", it.label, MetricType.COUNT,
                        it.remaining.toDouble(), it.usage.toDouble(), "",
                        it.resetAt, it.remainingPercent.toDouble(),
                    )
                )
            }
            snap.weekly?.let {
                out.add(
                    MonitorMetric(
                        "weekly_second", it.label, MetricType.COUNT,
                        it.remaining.toDouble(), it.usage.toDouble(), "",
                        it.resetAt, it.remainingPercent.toDouble(),
                    )
                )
            }
            out.ifEmpty { null }
        }
    }

    private fun migrateTrend(context: Context, dao: MonitorDao, owner: String?) {
        val points = legacyTrendPoints(context)
        if (points.isEmpty()) return
        val target = owner ?: LEGACY_MONITOR_ID
        // 幂等：该目标已有趋势点则视为已迁移
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        if (dao.trendOf(target, cutoff).isNotEmpty()) return
        points.forEach { dao.insertTrend(MonitorTrendEntity(monitorId = target, time = it.time, pct = it.pct, value = null)) }
    }

    private fun migrateHistory(context: Context, dao: MonitorDao, owner: String?) {
        val entries = legacyHistory(context)
        if (entries.isEmpty()) return
        val target = owner ?: LEGACY_MONITOR_ID
        if (dao.historyOf(target, 1).isNotEmpty()) return
        val tag = if (owner == null) "旧版/" else ""
        entries.forEach {
            dao.insertHistory(
                MonitorHistoryEntity(
                    monitorId = target,
                    time = it.time,
                    source = tag + it.source,
                    ok = it.ok,
                    message = it.message,
                )
            )
        }
    }

    /** 旧 prefs trend_points → 迷你趋势（24h 内，最多 240 点），解析容错。 */
    private fun legacyTrendPoints(context: Context): List<LegacyTrend> {
        val prefs = context.getSharedPreferences("glm_quota_prefs", Context.MODE_PRIVATE)
        val arr = try {
            org.json.JSONArray(prefs.getString("trend_points", "[]") ?: "[]")
        } catch (_: Exception) {
            org.json.JSONArray()
        }
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        val out = ArrayList<LegacyTrend>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val t = o.optLong("t", 0L)
            if (t >= cutoff) out.add(LegacyTrend(t, o.optInt("p", 0).coerceIn(0, 100)))
        }
        return out
    }

    /** 旧 prefs history → 刷新历史（最近 20 条），解析容错。 */
    private fun legacyHistory(context: Context): List<LegacyHistory> {
        val prefs = context.getSharedPreferences("glm_quota_prefs", Context.MODE_PRIVATE)
        val arr = try {
            org.json.JSONArray(prefs.getString("history", "[]") ?: "[]")
        } catch (_: Exception) {
            org.json.JSONArray()
        }
        val out = ArrayList<LegacyHistory>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                LegacyHistory(
                    time = o.optLong("time", 0L),
                    source = o.optString("source", ""),
                    ok = o.optBoolean("ok", false),
                    message = o.optString("message", ""),
                )
            )
        }
        return out
    }

    private fun bindLegacyWidgets(context: Context, dao: MonitorDao, defaultMonitorId: String?) {
        if (defaultMonitorId == null) return
        val mgr = AppWidgetManager.getInstance(context)
        val providers = listOf(
            QuotaWidgetLargeProvider::class.java,
        )
        val now = System.currentTimeMillis()
        providers.forEach { cls ->
            mgr.getAppWidgetIds(ComponentName(context, cls)).forEach { wid ->
                if (dao.binding(wid) == null) {
                    dao.upsertBinding(WidgetBindingEntity.single(wid, defaultMonitorId, now))
                }
            }
        }
    }

    // ── 实例管理 ───────────────────────────────────────────────────────

    fun monitors(context: Context): List<MonitorInstanceEntity> {
        ensureMigrated(context)
        return MonitorDatabase.dao(context).listMonitors()
    }

    fun enabledMonitors(context: Context): List<MonitorInstanceEntity> {
        ensureMigrated(context)
        return MonitorDatabase.dao(context).listEnabledMonitors()
    }

    fun monitor(context: Context, id: String): MonitorInstanceEntity? =
        MonitorDatabase.dao(context).monitor(id)

    fun snapshot(context: Context, id: String): MonitorSnapshotEntity? =
        MonitorDatabase.dao(context).snapshot(id)

    fun status(context: Context, id: String): MonitorStatusEntity? =
        MonitorDatabase.dao(context).status(id)

    fun homeRows(context: Context): List<HomeRow> {
        ensureMigrated(context)
        val dao = MonitorDatabase.dao(context)
        val list = dao.listMonitors()
        return list.map { HomeRow(it, dao.snapshot(it.id), dao.status(it.id)) }
    }

    fun createMonitor(
        context: Context,
        sourceId: String,
        name: String,
        apiKey: String,
        host: String,
        lowThreshold: Int = 20,
        metaJson: String = "",
    ): MonitorInstanceEntity {
        ensureMigrated(context)
        val dao = MonitorDatabase.dao(context)
        val now = System.currentTimeMillis()
        val entity = MonitorInstanceEntity(
            id = UUID.randomUUID().toString(),
            sourceId = sourceId,
            name = name.trim().ifBlank { defaultName(context, sourceId) },
            apiKeyEnc = KeyCrypto.encrypt(apiKey.trim()),
            host = host.trim().ifBlank { MonitorAdapterRegistry.require(sourceId).defaultHost() },
            enabled = true,
            sortOrder = dao.maxSortOrder()?.plus(1) ?: 0,
            lowThreshold = lowThreshold.coerceIn(1, 10000),
            createdAt = now,
            updatedAt = now,
            metaJson = metaJson,
        )
        dao.upsertMonitor(entity)
        dao.upsertStatus(MonitorStatusEntity.idle(entity.id, now))
        return entity
    }

    fun defaultName(context: Context, sourceId: String): String {
        ensureMigrated(context)
        val dao = MonitorDatabase.dao(context)
        val base = MonitorAdapterRegistry.require(sourceId).displayName()
        val same = dao.listMonitors().filter { it.sourceId == sourceId }
        if (same.isEmpty()) return base
        var n = same.size + 1
        while (same.any { it.name == "$base $n" }) n++
        return "$base $n"
    }

    fun updateMonitor(context: Context, e: MonitorInstanceEntity) {
        MonitorDatabase.dao(context).upsertMonitor(e.copy(updatedAt = System.currentTimeMillis()))
    }

    fun setEnabled(context: Context, id: String, enabled: Boolean) {
        val dao = MonitorDatabase.dao(context)
        val e = dao.monitor(id) ?: return
        dao.upsertMonitor(e.copy(enabled = enabled, updatedAt = System.currentTimeMillis()))
    }

    fun setLowThreshold(context: Context, id: String, threshold: Int) {
        val dao = MonitorDatabase.dao(context)
        val e = dao.monitor(id) ?: return
        dao.upsertMonitor(e.copy(lowThreshold = threshold.coerceIn(1, 10000), updatedAt = System.currentTimeMillis()))
    }

    fun setApiKey(context: Context, id: String, apiKey: String) {
        val dao = MonitorDatabase.dao(context)
        val e = dao.monitor(id) ?: return
        dao.upsertMonitor(e.copy(apiKeyEnc = KeyCrypto.encrypt(apiKey.trim()), updatedAt = System.currentTimeMillis()))
    }

    /** 更新非密钥扩展配置 JSON（metaJson：自定义内存/磁盘阈值、厂商标签等）。 */
    fun setMetaJson(context: Context, id: String, metaJson: String) {
        val dao = MonitorDatabase.dao(context)
        val e = dao.monitor(id) ?: return
        dao.upsertMonitor(e.copy(metaJson = metaJson, updatedAt = System.currentTimeMillis()))
    }

    /** 原地更新 API Key 与可选 Host，完整保留 30 天趋势、刷新历史与小组件绑定。 */
    fun updateCredentials(context: Context, id: String, apiKey: String, host: String? = null) {
        val dao = MonitorDatabase.dao(context)
        val e = dao.monitor(id) ?: return
        val fallback = MonitorAdapterRegistry.require(e.sourceId).defaultHost()
        val resolvedHost = if (host != null) host.trim().ifBlank { fallback } else e.host
        dao.upsertMonitor(
            e.copy(
                apiKeyEnc = KeyCrypto.encrypt(apiKey.trim()),
                host = resolvedHost,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    /** 置顶实例：将其 sortOrder 置为最前并规整其余实例顺序。 */
    fun pinMonitorToTop(context: Context, id: String) {
        val dao = MonitorDatabase.dao(context)
        val list = dao.listMonitors()
        val target = list.firstOrNull { it.id == id } ?: return
        val ordered = listOf(target) + list.filter { it.id != id }
        val now = System.currentTimeMillis()
        ordered.forEachIndexed { idx, item ->
            if (item.sortOrder != idx) {
                dao.upsertMonitor(item.copy(sortOrder = idx, updatedAt = now))
            }
        }
    }

    fun setHost(context: Context, id: String, host: String) {
        val dao = MonitorDatabase.dao(context)
        val e = dao.monitor(id) ?: return
        val fallback = MonitorAdapterRegistry.require(e.sourceId).defaultHost()
        dao.upsertMonitor(e.copy(host = host.trim().ifBlank { fallback }, updatedAt = System.currentTimeMillis()))
    }

    fun setName(context: Context, id: String, name: String) {
        val dao = MonitorDatabase.dao(context)
        val e = dao.monitor(id) ?: return
        dao.upsertMonitor(e.copy(name = name.trim(), updatedAt = System.currentTimeMillis()))
    }

    /** 上移/下移：与相邻实例交换 sortOrder。 */
    fun moveMonitor(context: Context, id: String, up: Boolean) {
        val dao = MonitorDatabase.dao(context)
        val list = dao.listMonitors()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return
        val swapIdx = if (up) idx - 1 else idx + 1
        if (swapIdx !in list.indices) return
        val a = list[idx]
        val b = list[swapIdx]
        dao.upsertMonitor(a.copy(sortOrder = b.sortOrder, updatedAt = System.currentTimeMillis()))
        dao.upsertMonitor(b.copy(sortOrder = a.sortOrder, updatedAt = System.currentTimeMillis()))
    }

    /** 删除实例并级联清理快照/状态/历史/趋势/失效绑定。 */
    fun deleteMonitor(context: Context, id: String) {
        val dao = MonitorDatabase.dao(context)
        val e = dao.monitor(id) ?: return
        dao.deleteMonitor(e)
        dao.deleteSnapshot(id)
        dao.deleteStatus(id)
        dao.deleteHistoryByMonitor(id)
        dao.deleteTrendByMonitor(id)
        dao.bindingsContaining("%\"$id\"%").forEach { binding ->
            val remain = binding.ids() - id
            if (remain.isEmpty()) dao.deleteBinding(binding.appWidgetId)
            else dao.upsertBinding(
                binding.copy(
                    monitorIds = WidgetBindingEntity.encodeIds(remain),
                    updatedAt = System.currentTimeMillis(),
                )
            )
        }
    }

    // ── 组件绑定 ───────────────────────────────────────────────────────

    fun binding(context: Context, appWidgetId: Int): WidgetBindingEntity? {
        ensureMigrated(context)
        return MonitorDatabase.dao(context).binding(appWidgetId)
    }

    fun saveBinding(context: Context, binding: WidgetBindingEntity) {
        ensureMigrated(context)
        MonitorDatabase.dao(context).upsertBinding(binding)
    }

    fun deleteBinding(context: Context, appWidgetId: Int) {
        MonitorDatabase.dao(context).deleteBinding(appWidgetId)
    }

    // ── 历史与趋势 ─────────────────────────────────────────────────────

    fun historyOf(context: Context, monitorId: String, limit: Int = 20): List<MonitorHistoryEntity> =
        MonitorDatabase.dao(context).historyOf(monitorId, limit)

    fun historyAll(context: Context, limit: Int = 30): List<MonitorHistoryEntity> =
        MonitorDatabase.dao(context).historyAll(limit)

    fun trendOf(context: Context, monitorId: String, since: Long): List<MonitorTrendEntity> =
        MonitorDatabase.dao(context).trendOf(monitorId, since)

    /** 写入侧趋势裁剪：保留 30 天（§3.4：余额型燃尽需要 ≥7 天样本）。 */
    fun trimTrend(context: Context) {
        MonitorDatabase.dao(context).trimTrend(System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L)
    }

    // ── 配置备份（1.31 · 数据管理）─────────────────────────────────────

    /** 导出配置：只写白名单字段，永不包含 API Key。 */
    fun exportConfig(context: Context): String {
        val drafts = monitors(context).map {
            ConfigBackup.Draft(it.sourceId, it.name, it.host, it.lowThreshold, it.enabled, it.metaJson)
        }
        return ConfigBackup.encode(drafts, System.currentTimeMillis())
    }

    /**
     * 导入配置：逐条重建实例（Key 留空，等用户补填）。
     * 未知来源 / 同来源同名已存在 → 跳过，不重复造实例。
     */
    fun importConfig(context: Context, drafts: List<ConfigBackup.Draft>): ConfigBackup.ImportOutcome {
        val dao = MonitorDatabase.dao(context)
        var added = 0
        var skipped = 0
        for (d in drafts) {
            if (MonitorAdapterRegistry.byId(d.sourceId) == null) { skipped++; continue }
            if (d.name.isNotEmpty() && dao.countBySourceName(d.sourceId, d.name) > 0) { skipped++; continue }
            val e = createMonitor(context, d.sourceId, d.name, "", d.host, d.lowThreshold, d.metaJson)
            if (!d.enabled) setEnabled(context, e.id, false)
            added++
        }
        return ConfigBackup.ImportOutcome(added, skipped)
    }

    /** 清空全部历史与趋势（实例、快照、绑定不动）。 */
    fun clearHistory(context: Context) {
        val dao = MonitorDatabase.dao(context)
        dao.clearHistory()
        dao.clearTrend()
    }
}

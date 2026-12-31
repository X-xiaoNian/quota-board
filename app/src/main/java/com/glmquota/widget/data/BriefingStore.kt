package com.glmquota.widget.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

data class BriefingState(
    val sources: List<FeedSource> = FeedParser.BUILTIN_SOURCES,
    val items: List<BriefingItem> = emptyList(),
    val readIds: Set<String> = emptySet(),
    val savedIds: Set<String> = emptySet(),
    val sourceErrors: Map<String, String> = emptyMap(),
    val lastFetchedAt: Long = 0L,
    val refreshing: Boolean = false,
) {
    val unreadCount: Int
        get() = items.count { it.id !in readIds }
}

/**
 * 官方早报本地仓库与并发拉取器：
 *  - 全部订阅源、文章缓存（最多 90 条）、已读与收藏状态持久化在本地 SharedPreferences；
 *  - 并发上限 4 线程拉取官方 RSS / Atom，单源超时或失败不影响其他源并保留上次成功缓存；
 *  - 支持内置官方源一键开关与任意自定义 RSS/Atom / GitHub `owner/repo` 添加。
 */
object BriefingStore {

    private const val PREFS_NAME = "qb_briefing_prefs"
    private const val KEY_SOURCES = "sources_json"
    private const val KEY_ITEMS = "items_json"
    private const val KEY_READ_IDS = "read_ids_json"
    private const val KEY_SAVED_IDS = "saved_ids_json"
    private const val KEY_LAST_FETCH = "last_fetch_ms"

    private const val MAX_ITEMS = 90
    private const val MAX_PER_SOURCE = 10
    private const val MAX_RESPONSE_BYTES = 512 * 1024
    private const val AUTO_REFRESH_MIN_GAP_MS = 15 * 60_000L

    private val _state = MutableStateFlow(BriefingState())
    val state: StateFlow<BriefingState> = _state.asStateFlow()

    @Volatile
    private var loaded = false

    @Synchronized
    fun ensureLoaded(context: Context): BriefingState {
        if (!loaded) {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val sources = loadSources(sp.getString(KEY_SOURCES, null))
            val items = loadItems(sp.getString(KEY_ITEMS, null))
            val readIds = loadStringSet(sp.getString(KEY_READ_IDS, null))
            val savedIds = loadStringSet(sp.getString(KEY_SAVED_IDS, null))
            val lastFetch = sp.getLong(KEY_LAST_FETCH, 0L)
            _state.value = BriefingState(
                sources = sources,
                items = items,
                readIds = readIds,
                savedIds = savedIds,
                lastFetchedAt = lastFetch,
            )
            loaded = true
        }
        return _state.value
    }

    /** 若缓存为空或超过 15 分钟未刷新，则静默拉取一次。 */
    fun shouldAutoRefresh(nowMs: Long = System.currentTimeMillis()): Boolean {
        val cur = _state.value
        if (cur.refreshing) return false
        if (cur.sources.none { it.enabled }) return false
        return cur.items.isEmpty() || (nowMs - cur.lastFetchedAt >= AUTO_REFRESH_MIN_GAP_MS)
    }

    /** 在 IO 线程并发拉取全部已启用订阅源，返回简短结果提示。 */
    fun refreshBlocking(context: Context): String {
        val cur = ensureLoaded(context)
        val enabled = cur.sources.filter { it.enabled }
        if (enabled.isEmpty()) {
            return "请先在「订阅源」里开启至少一个官方源"
        }
        if (cur.refreshing) return "早报正在刷新中…"
        _state.value = cur.copy(refreshing = true)

        val pool = Executors.newFixedThreadPool(minOf(4, enabled.size))
        val results = LinkedHashMap<String, Pair<List<BriefingItem>?, String?>>()
        try {
            val tasks = enabled.map { src ->
                src to pool.submit(Callable { fetchOneSource(src) })
            }
            for ((src, future) in tasks) {
                results[src.id] = runCatching { future.get() }
                    .getOrElse { null to (it.message ?: "网络异常") }
            }
        } finally {
            pool.shutdownNow()
        }

        val now = System.currentTimeMillis()
        val prevItemsBySource = cur.items.groupBy { it.sourceId }
        val merged = ArrayList<BriefingItem>()
        val errors = LinkedHashMap<String, String>()
        var okSources = 0

        for (src in enabled) {
            val (fetched, err) = results[src.id] ?: (null to "未知异常")
            if (fetched != null) {
                okSources++
                merged.addAll(fetched)
            } else {
                errors[src.id] = err ?: "拉取失败"
                // 单源失败时保留该源上次缓存，避免页面变空
                prevItemsBySource[src.id]?.let { merged.addAll(it) }
            }
        }

        // 保留已收藏但所属源已关闭的文章，防止收藏丢失
        val enabledIds = enabled.map { it.id }.toSet()
        cur.items.filter { it.id in cur.savedIds && it.sourceId !in enabledIds }.forEach {
            merged.add(it)
        }

        val deduped = merged
            .distinctBy { it.id }
            .sortedByDescending { it.publishedAt }
            .take(MAX_ITEMS)

        val keepIds = deduped.map { it.id }.toSet()
        val trimmedRead = cur.readIds.filterTo(LinkedHashSet()) { it in keepIds }

        val updated = _state.value.copy(
            items = deduped,
            readIds = trimmedRead,
            sourceErrors = errors,
            lastFetchedAt = now,
            refreshing = false,
        )
        persist(context, updated)

        return when {
            okSources == enabled.size -> "已更新 $okSources 个官方源 · 共 ${deduped.size} 条"
            okSources > 0 -> "已更新 $okSources/${enabled.size} 个源（${errors.size} 个网络超时）"
            else -> "官方源暂时无法连接，请检查网络后重试"
        }
    }

    @Synchronized
    fun markRead(context: Context, itemId: String) {
        val cur = ensureLoaded(context)
        if (itemId in cur.readIds) return
        persist(context, cur.copy(readIds = cur.readIds + itemId))
    }

    @Synchronized
    fun markAllRead(context: Context) {
        val cur = ensureLoaded(context)
        val allIds = cur.items.mapTo(LinkedHashSet()) { it.id }
        persist(context, cur.copy(readIds = cur.readIds + allIds))
    }

    @Synchronized
    fun toggleSaved(context: Context, itemId: String) {
        val cur = ensureLoaded(context)
        val next = if (itemId in cur.savedIds) cur.savedIds - itemId else cur.savedIds + itemId
        persist(context, cur.copy(savedIds = next))
    }

    @Synchronized
    fun toggleSource(context: Context, sourceId: String, enabled: Boolean) {
        val cur = ensureLoaded(context)
        val nextSources = cur.sources.map { if (it.id == sourceId) it.copy(enabled = enabled) else it }
        val nextItems = if (!enabled) {
            cur.items.filter { it.sourceId != sourceId || it.id in cur.savedIds }
        } else {
            cur.items
        }
        persist(context, cur.copy(sources = nextSources, items = nextItems))
    }

    @Synchronized
    fun addCustomSource(
        context: Context,
        rawUrlOrRepo: String,
        customName: String,
        category: FeedCategory,
    ): FeedSource? {
        val normalized = FeedParser.normalizeFeedUrl(rawUrlOrRepo)
        if (normalized.isBlank()) return null
        val cur = ensureLoaded(context)
        if (cur.sources.any { it.url.equals(normalized, ignoreCase = true) }) {
            // 已存在则直接启用
            val updated = cur.sources.map {
                if (it.url.equals(normalized, ignoreCase = true)) it.copy(enabled = true) else it
            }
            persist(context, cur.copy(sources = updated))
            return updated.first { it.url.equals(normalized, ignoreCase = true) }
        }
        val inferredCat = if (normalized.contains("github.com/", ignoreCase = true) &&
            normalized.endsWith("/releases.atom", ignoreCase = true)
        ) {
            FeedCategory.RELEASES
        } else {
            category
        }
        val source = FeedSource(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = customName.trim().ifBlank { FeedParser.inferSourceName(rawUrlOrRepo, normalized) },
            url = normalized,
            category = inferredCat,
            enabled = true,
            builtin = false,
        )
        persist(context, cur.copy(sources = cur.sources + source))
        return source
    }

    @Synchronized
    fun removeCustomSource(context: Context, sourceId: String) {
        val cur = ensureLoaded(context)
        val target = cur.sources.firstOrNull { it.id == sourceId } ?: return
        if (target.builtin) return
        val nextSources = cur.sources.filterNot { it.id == sourceId }
        val nextItems = cur.items.filter { it.sourceId != sourceId || it.id in cur.savedIds }
        persist(context, cur.copy(sources = nextSources, items = nextItems))
    }

    private fun fetchOneSource(source: FeedSource): Pair<List<BriefingItem>?, String?> {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(source.url)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "quota-board/1.52 (Android; RSS Reader)")
                setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return null to "HTTP $code"
            }
            val body = readBounded(conn)
            val parsed = FeedParser.parse(body, source, limit = MAX_PER_SOURCE)
            if (parsed.isEmpty()) {
                null to "未解析到条目"
            } else {
                parsed to null
            }
        } catch (e: Throwable) {
            null to (e.javaClass.simpleName.takeIf { it.isNotBlank() } ?: "连接失败")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun readBounded(conn: HttpURLConnection): String {
        val sb = StringBuilder()
        BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
            val buf = CharArray(4096)
            var total = 0
            while (total < MAX_RESPONSE_BYTES) {
                val n = reader.read(buf)
                if (n <= 0) break
                sb.append(buf, 0, n)
                total += n
            }
        }
        return sb.toString()
    }

    private fun persist(context: Context, state: BriefingState) {
        _state.value = state
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        sp.edit()
            .putString(KEY_SOURCES, serializeSources(state.sources))
            .putString(KEY_ITEMS, serializeItems(state.items))
            .putString(KEY_READ_IDS, JSONArray(state.readIds.toList()).toString())
            .putString(KEY_SAVED_IDS, JSONArray(state.savedIds.toList()).toString())
            .putLong(KEY_LAST_FETCH, state.lastFetchedAt)
            .apply()
    }

    private fun loadSources(raw: String?): List<FeedSource> {
        if (raw.isNullOrBlank()) return FeedParser.BUILTIN_SOURCES
        val saved = ArrayList<FeedSource>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val url = o.optString("url")
                if (id.isBlank() || url.isBlank()) continue
                saved += FeedSource(
                    id = id,
                    name = o.optString("name", id),
                    url = url,
                    category = FeedCategory.fromId(o.optString("category")),
                    enabled = o.optBoolean("enabled", true),
                    builtin = o.optBoolean("builtin", false),
                )
            }
        }
        if (saved.isEmpty()) return FeedParser.BUILTIN_SOURCES
        // 补齐未来版本新增的内置官方源
        val existingIds = saved.map { it.id }.toSet()
        val missingBuiltins = FeedParser.BUILTIN_SOURCES.filter { it.id !in existingIds }
        return saved + missingBuiltins
    }

    private fun serializeSources(list: List<FeedSource>): String {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("url", s.url)
                    .put("category", s.category.id)
                    .put("enabled", s.enabled)
                    .put("builtin", s.builtin),
            )
        }
        return arr.toString()
    }

    private fun loadItems(raw: String?): List<BriefingItem> {
        if (raw.isNullOrBlank()) return emptyList()
        val list = ArrayList<BriefingItem>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val title = o.optString("title")
                val link = o.optString("link")
                if (id.isBlank() || title.isBlank() || link.isBlank()) continue
                list += BriefingItem(
                    id = id,
                    sourceId = o.optString("sourceId"),
                    sourceName = o.optString("sourceName"),
                    category = FeedCategory.fromId(o.optString("category")),
                    title = title,
                    summary = o.optString("summary"),
                    link = link,
                    publishedAt = o.optLong("publishedAt", 0L),
                )
            }
        }
        return list
    }

    private fun serializeItems(list: List<BriefingItem>): String {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("sourceId", item.sourceId)
                    .put("sourceName", item.sourceName)
                    .put("category", item.category.id)
                    .put("title", item.title)
                    .put("summary", item.summary)
                    .put("link", item.link)
                    .put("publishedAt", item.publishedAt),
            )
        }
        return arr.toString()
    }

    private fun loadStringSet(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        val set = LinkedHashSet<String>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { set += it }
            }
        }
        return set
    }
}

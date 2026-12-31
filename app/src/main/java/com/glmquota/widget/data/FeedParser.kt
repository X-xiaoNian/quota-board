package com.glmquota.widget.data

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

enum class FeedCategory(val id: String, val label: String) {
    AI("ai", "AI 官方"),
    RELEASES("releases", "发版追更"),
    TECH("tech", "极客社区");

    companion object {
        fun fromId(id: String?): FeedCategory = entries.firstOrNull { it.id == id } ?: TECH
    }
}

data class FeedSource(
    val id: String,
    val name: String,
    val url: String,
    val category: FeedCategory,
    val enabled: Boolean = true,
    val builtin: Boolean = false,
)

data class BriefingItem(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val category: FeedCategory,
    val title: String,
    val summary: String,
    val link: String,
    val publishedAt: Long,
)

/**
 * 零依赖纯 Kotlin RSS 2.0 / Atom / GitHub Releases 解析器（JVM 单测与 Android 运行时行为完全一致）。
 */
object FeedParser {

    /** 内置高质量官方订阅源（均为免登录公开官方 RSS / Atom / GitHub Releases）。 */
    val BUILTIN_SOURCES: List<FeedSource> = listOf(
        FeedSource(
            id = "openai_news",
            name = "OpenAI News",
            url = "https://openai.com/news/rss.xml",
            category = FeedCategory.AI,
            enabled = true,
            builtin = true,
        ),
        FeedSource(
            id = "deepmind_blog",
            name = "Google DeepMind",
            url = "https://deepmind.google/blog/rss.xml",
            category = FeedCategory.AI,
            enabled = true,
            builtin = true,
        ),
        FeedSource(
            id = "hf_blog",
            name = "Hugging Face",
            url = "https://huggingface.co/blog/feed.xml",
            category = FeedCategory.AI,
            enabled = true,
            builtin = true,
        ),
        FeedSource(
            id = "simon_willison",
            name = "Simon Willison",
            url = "https://simonwillison.net/atom/everything/",
            category = FeedCategory.AI,
            enabled = false,
            builtin = true,
        ),
        FeedSource(
            id = "gh_claude_code",
            name = "Claude Code 发版",
            url = "https://github.com/anthropics/claude-code/releases.atom",
            category = FeedCategory.RELEASES,
            enabled = true,
            builtin = true,
        ),
        FeedSource(
            id = "gh_ollama",
            name = "Ollama 发版",
            url = "https://github.com/ollama/ollama/releases.atom",
            category = FeedCategory.RELEASES,
            enabled = true,
            builtin = true,
        ),
        FeedSource(
            id = "gh_llama_cpp",
            name = "llama.cpp 发版",
            url = "https://github.com/ggml-org/llama.cpp/releases.atom",
            category = FeedCategory.RELEASES,
            enabled = false,
            builtin = true,
        ),
        FeedSource(
            id = "ruanyifeng",
            name = "阮一峰周刊",
            url = "https://www.ruanyifeng.com/blog/atom.xml",
            category = FeedCategory.TECH,
            enabled = true,
            builtin = true,
        ),
        FeedSource(
            id = "sspai",
            name = "少数派",
            url = "https://sspai.com/feed",
            category = FeedCategory.TECH,
            enabled = true,
            builtin = true,
        ),
        FeedSource(
            id = "hacker_news",
            name = "Hacker News",
            url = "https://hnrss.org/frontpage?count=15",
            category = FeedCategory.TECH,
            enabled = false,
            builtin = true,
        ),
    )

    private val ITEM_REGEX = Regex("<item\\b[^>]*>([\\s\\S]*?)</item>", RegexOption.IGNORE_CASE)
    private val ENTRY_REGEX = Regex("<entry\\b[^>]*>([\\s\\S]*?)</entry>", RegexOption.IGNORE_CASE)
    private val LINK_HREF_REGEX = Regex("<link\\b[^>]*?href=[\"']([^\"']+)[\"'][^>]*>", RegexOption.IGNORE_CASE)
    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val GH_SHORTHAND_REGEX = Regex("^[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?/[A-Za-z0-9_.-]+$")

    /**
     * 将用户输入归一化为标准订阅 URL：
     *  - 支持 `owner/repo` 简写（如 `vllm-project/vllm` → GitHub Releases Atom）；
     *  - 支持直接粘贴 GitHub 仓库页 `https://github.com/owner/repo`；
     *  - 自动补全缺失的 `https://`。
     */
    fun normalizeFeedUrl(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""
        if (GH_SHORTHAND_REGEX.matches(trimmed)) {
            return "https://github.com/$trimmed/releases.atom"
        }
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val ghRepoMatch = Regex("^https?://github\\.com/([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)/?$", RegexOption.IGNORE_CASE)
            .matchEntire(withScheme)
        if (ghRepoMatch != null) {
            return "https://github.com/${ghRepoMatch.groupValues[1]}/releases.atom"
        }
        return withScheme
    }

    /** 根据输入自动推导友好的订阅源显示名称。 */
    fun inferSourceName(rawInput: String, normalizedUrl: String): String {
        val trimmed = rawInput.trim()
        if (GH_SHORTHAND_REGEX.matches(trimmed)) {
            return "${trimmed.substringAfter('/')} 发版"
        }
        val ghRel = Regex("github\\.com/[^/]+/([^/]+)/releases\\.atom", RegexOption.IGNORE_CASE)
            .find(normalizedUrl)
        if (ghRel != null) {
            return "${ghRel.groupValues[1]} 发版"
        }
        return normalizedUrl
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .substringBefore('/')
            .ifBlank { "自定义源" }
    }

    /** 解析 RSS 2.0 或 Atom XML 为最多 [limit] 条 [BriefingItem]。 */
    fun parse(
        xml: String,
        source: FeedSource,
        limit: Int = 12,
        fallbackNowMs: Long = System.currentTimeMillis(),
    ): List<BriefingItem> {
        if (xml.isBlank()) return emptyList()
        val rssMatches = ITEM_REGEX.findAll(xml).take(limit).toList()
        if (rssMatches.isNotEmpty()) {
            return rssMatches.mapNotNull { m ->
                parseBlock(m.groupValues[1], isAtom = false, source = source, fallbackNowMs = fallbackNowMs)
            }
        }
        val atomMatches = ENTRY_REGEX.findAll(xml).take(limit).toList()
        return atomMatches.mapNotNull { m ->
            parseBlock(m.groupValues[1], isAtom = true, source = source, fallbackNowMs = fallbackNowMs)
        }
    }

    private fun parseBlock(
        block: String,
        isAtom: Boolean,
        source: FeedSource,
        fallbackNowMs: Long,
    ): BriefingItem? {
        val rawTitle = extractTag(block, "title")
        val title = cleanText(rawTitle)
        if (title.isBlank()) return null

        val link = if (isAtom) {
            extractAtomLink(block).ifBlank { cleanText(extractTag(block, "id")) }
        } else {
            cleanText(extractTag(block, "link")).ifBlank { extractAtomLink(block) }
        }
        if (!link.startsWith("http://", ignoreCase = true) && !link.startsWith("https://", ignoreCase = true)) {
            return null
        }

        val rawDesc = if (isAtom) {
            extractTag(block, "summary").ifBlank { extractTag(block, "content") }
        } else {
            extractTag(block, "description").ifBlank { extractTag(block, "content:encoded") }
        }
        val summary = cleanText(rawDesc).let { s ->
            if (s.length > 140) s.take(139).trimEnd() + "…" else s
        }

        val rawDate = if (isAtom) {
            extractTag(block, "updated").ifBlank { extractTag(block, "published") }
        } else {
            extractTag(block, "pubDate").ifBlank {
                extractTag(block, "dc:date").ifBlank { extractTag(block, "updated") }
            }
        }
        val publishedAt = parseDate(rawDate) ?: fallbackNowMs
        val rawGuid = cleanText(extractTag(block, if (isAtom) "id" else "guid"))
        val stableKey = (rawGuid.ifBlank { link }).lowercase(Locale.US)
        val itemId = "${source.id}_${stableKey.hashCode().toUInt().toString(16)}"

        return BriefingItem(
            id = itemId,
            sourceId = source.id,
            sourceName = source.name,
            category = source.category,
            title = title,
            summary = summary,
            link = link,
            publishedAt = publishedAt,
        )
    }

    private fun extractTag(block: String, tag: String): String {
        val escaped = Regex.escape(tag)
        val regex = Regex("<$escaped(?:\\s[^>]*)?>([\\s\\S]*?)</$escaped>", RegexOption.IGNORE_CASE)
        return regex.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    private fun extractAtomLink(block: String): String {
        val matches = LINK_HREF_REGEX.findAll(block).toList()
        if (matches.isEmpty()) return ""
        val alternate = matches.firstOrNull { m ->
            val tag = m.value.lowercase(Locale.US)
            !tag.contains("rel=\"self\"") && !tag.contains("rel='self'")
        } ?: matches.first()
        return decodeEntities(alternate.groupValues[1]).trim()
    }

    internal fun cleanText(raw: String): String {
        if (raw.isBlank()) return ""
        var text = raw.trim()
        if (text.startsWith("<![CDATA[") && text.endsWith("]]>")) {
            text = text.removePrefix("<![CDATA[").removeSuffix("]]>")
        } else {
            text = text.replace("<![CDATA[", "").replace("]]>", "")
        }
        // 先解码一次（应对 Atom/RSS 中被转义的 HTML 标签，如 &lt;p&gt;）
        text = decodeEntities(text)
        text = HTML_TAG_REGEX.replace(text, " ")
        text = decodeEntities(text)
        return WHITESPACE_REGEX.replace(text, " ").trim()
    }

    private fun decodeEntities(input: String): String {
        if (!input.contains('&')) return input
        var s = input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
        s = Regex("&#x([0-9a-fA-F]+);").replace(s) { m ->
            m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
        }
        s = Regex("&#([0-9]+);").replace(s) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
        }
        return s
    }

    /** 兼容 RFC 822/1123 与 ISO 8601/RFC 3339 常见时间格式。 */
    fun parseDate(raw: String): Long? {
        val clean = cleanText(raw)
        if (clean.isBlank()) return null

        // 归一化末尾 Z 或 +08:00 为 +0800，兼容所有 Android/JVM 版本 SimpleDateFormat
        val normalizedIso = clean
            .replace(Regex("\\.\\d+(?=[Z+-])"), "")
            .replace(Regex("Z$"), "+0000")
            .replace(Regex("([+-]\\d\\d):(\\d\\d)$"), "$1$2")

        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd HH:mm:ssZ",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "dd MMM yyyy HH:mm:ss Z",
        )
        for (p in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(p, Locale.US).apply {
                    isLenient = true
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(if (p.startsWith("yyyy")) normalizedIso else clean)?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return null
    }

    /** 相对时间短文案（如「12 分钟前」「3 小时前」「2 天前」）。 */
    fun relativeTime(publishedAt: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (publishedAt <= 0L) return ""
        val diff = (nowMs - publishedAt).coerceAtLeast(0L)
        val min = diff / 60_000L
        return when {
            min < 1L -> "刚刚"
            min < 60L -> "${min} 分钟前"
            min < 60L * 24 -> "${min / 60L} 小时前"
            min < 60L * 24 * 7 -> "${min / (60L * 24)} 天前"
            else -> SimpleDateFormat("M/d", Locale.US).format(java.util.Date(publishedAt))
        }
    }
}

package com.glmquota.widget

import com.glmquota.widget.data.FeedCategory
import com.glmquota.widget.data.FeedParser
import com.glmquota.widget.data.FeedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedParserTest {

    private val aiSource = FeedSource(
        id = "openai_news",
        name = "OpenAI News",
        url = "https://openai.com/news/rss.xml",
        category = FeedCategory.AI,
    )

    private val ghSource = FeedSource(
        id = "gh_ollama",
        name = "Ollama 发版",
        url = "https://github.com/ollama/ollama/releases.atom",
        category = FeedCategory.RELEASES,
    )

    @Test
    fun parseRss20_handlesCdataHtmlAndRfc822Date() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0">
              <channel>
                <title>OpenAI News</title>
                <item>
                  <title><![CDATA[Introducing Next-Gen Reasoning &amp; Tools]]></title>
                  <link>https://openai.com/index/next-gen/</link>
                  <guid>openai-post-1</guid>
                  <description><![CDATA[<p>Faster <b>tool use</b> &amp; lower latency for developers.</p>]]></description>
                  <pubDate>Wed, 31 Dec 2026 08:00:00 +0000</pubDate>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val items = FeedParser.parse(xml, aiSource)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("Introducing Next-Gen Reasoning & Tools", item.title)
        assertEquals("https://openai.com/index/next-gen/", item.link)
        assertEquals("Faster tool use & lower latency for developers.", item.summary)
        assertTrue(item.publishedAt > 1_700_000_000_000L)
    }

    @Test
    fun parseAtom_handlesGitHubReleasesAndIsoDate() {
        val atom = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Release notes from ollama</title>
              <entry>
                <id>tag:github.com,2008:Repository/658928958/v0.6.5</id>
                <updated>2026-12-30T14:25:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/ollama/ollama/releases/tag/v0.6.5"/>
                <title>v0.6.5</title>
                <content type="html">&lt;ul&gt;&lt;li&gt;Added new quantized model support&lt;/li&gt;&lt;/ul&gt;</content>
              </entry>
            </feed>
        """.trimIndent()

        val items = FeedParser.parse(atom, ghSource)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("v0.6.5", item.title)
        assertEquals("https://github.com/ollama/ollama/releases/tag/v0.6.5", item.link)
        assertEquals("Added new quantized model support", item.summary)
        assertEquals(FeedCategory.RELEASES, item.category)
        assertNotNull(FeedParser.parseDate("2026-12-30T14:25:00Z"))
    }

    @Test
    fun normalizeFeedUrl_expandsGitHubRepoShorthandAndRepoUrl() {
        assertEquals(
            "https://github.com/vllm-project/vllm/releases.atom",
            FeedParser.normalizeFeedUrl("vllm-project/vllm"),
        )
        assertEquals(
            "https://github.com/anthropics/claude-code/releases.atom",
            FeedParser.normalizeFeedUrl("https://github.com/anthropics/claude-code/"),
        )
        assertEquals(
            "https://example.com/feed.xml",
            FeedParser.normalizeFeedUrl("example.com/feed.xml"),
        )
    }

    @Test
    fun inferSourceName_derivesCleanReadableNames() {
        assertEquals(
            "vllm 发版",
            FeedParser.inferSourceName("vllm-project/vllm", "https://github.com/vllm-project/vllm/releases.atom"),
        )
        assertEquals(
            "simonwillison.net",
            FeedParser.inferSourceName("https://simonwillison.net/atom/everything/", "https://simonwillison.net/atom/everything/"),
        )
    }

    @Test
    fun relativeTime_formatsFriendlyChineseStrings() {
        val now = 1_767_225_600_000L
        assertEquals("刚刚", FeedParser.relativeTime(now - 20_000L, now))
        assertEquals("15 分钟前", FeedParser.relativeTime(now - 15 * 60_000L, now))
        assertEquals("4 小时前", FeedParser.relativeTime(now - 4 * 3_600_000L, now))
        assertEquals("3 天前", FeedParser.relativeTime(now - 3 * 86_400_000L, now))
    }

    @Test
    fun builtinSources_allHaveHttpsUrlsAndUniqueIds() {
        val ids = FeedParser.BUILTIN_SOURCES.map { it.id }.toSet()
        assertEquals(FeedParser.BUILTIN_SOURCES.size, ids.size)
        assertTrue(FeedParser.BUILTIN_SOURCES.all { it.url.startsWith("https://") })
    }
}

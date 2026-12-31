package com.glmquota.widget

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.glmquota.widget.data.BriefingItem
import com.glmquota.widget.data.BriefingStore
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.QBTheme
import com.glmquota.widget.ui.components.QBIcon
import com.glmquota.widget.ui.components.QBIconButton
import com.glmquota.widget.ui.components.QBInlineNotice
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSecondaryButton
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.qbPressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * 应用内早报阅读页（安全沙箱 WebView + 原生精简阅读双模式）：
 *  - 仅放行安全公开 http/https 链接，禁用文件/内容协议与 JS 原生桥接；
 *  - 完整处理 WebView 生命周期释放与 `onRenderProcessGone` 渲染进程异常恢复（自动软渲染重试，
 *    连续失败自动无缝降级为原生精简正文阅读，杜绝渲染进程崩溃导致整应用闪退）；
 *  - 支持手动在「原网页 / 精简正文」之间切换、同步收藏、复制链接与外部浏览器兜底。
 */
class BriefingReaderActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialUrl = intent.getStringExtra(EXTRA_URL).orEmpty().trim()
        val initialTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty().trim()
        val sourceName = intent.getStringExtra(EXTRA_SOURCE).orEmpty().trim()
        val itemId = intent.getStringExtra(EXTRA_ITEM_ID).orEmpty().trim()
        val summary = intent.getStringExtra(EXTRA_SUMMARY).orEmpty().trim()

        if (!isSafeWebUrl(initialUrl)) {
            finish()
            return
        }

        BriefingStore.ensureLoaded(this)

        setContent {
            QBTheme {
                BriefingReaderScreen(
                    itemId = itemId,
                    initialUrl = initialUrl,
                    initialTitle = initialTitle,
                    sourceName = sourceName,
                    summary = summary,
                    onClose = {
                        finish()
                        QBMotion.closeWithTransition(this@BriefingReaderActivity)
                    },
                )
            }
        }
    }

    companion object {
        const val EXTRA_ITEM_ID = "briefing_item_id"
        const val EXTRA_URL = "briefing_url"
        const val EXTRA_TITLE = "briefing_title"
        const val EXTRA_SOURCE = "briefing_source"
        const val EXTRA_SUMMARY = "briefing_summary"

        private val BLOCKED_HOSTS = setOf("localhost", "127.0.0.1", "0.0.0.0", "::1", "169.254.169.254")

        fun isSafeWebUrl(raw: String?): Boolean {
            if (raw.isNullOrBlank()) return false
            val uri = runCatching { Uri.parse(raw.trim()) }.getOrNull() ?: return false
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
            val host = uri.host?.lowercase(Locale.US)?.trim()?.trim('[', ']') ?: return false
            if (scheme != "https" && scheme != "http") return false
            if (host.isBlank() || host in BLOCKED_HOSTS) return false
            if (host.startsWith("10.") || host.startsWith("192.168.") || host.startsWith("169.254.") ||
                host.startsWith("127.") || host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd")
            ) return false
            if (host.startsWith("172.")) {
                val second = host.removePrefix("172.").substringBefore('.').toIntOrNull()
                if (second != null && second in 16..31) return false
            }
            return true
        }

        fun hostOf(raw: String): String =
            runCatching { Uri.parse(raw).host.orEmpty().removePrefix("www.") }
                .getOrDefault("")

        fun open(activity: ComponentActivity, item: BriefingItem): Boolean {
            if (!isSafeWebUrl(item.link)) return false
            activity.startActivity(
                Intent(activity, BriefingReaderActivity::class.java)
                    .putExtra(EXTRA_ITEM_ID, item.id)
                    .putExtra(EXTRA_URL, item.link)
                    .putExtra(EXTRA_TITLE, item.title)
                    .putExtra(EXTRA_SOURCE, item.sourceName)
                    .putExtra(EXTRA_SUMMARY, item.summary),
            )
            QBMotion.openWithTransition(activity)
            return true
        }
    }
}

private fun safeDestroyWebView(wv: WebView?) {
    if (wv == null) return
    if (wv.tag == "qb_wv_destroyed") return
    wv.tag = "qb_wv_destroyed"
    runCatching {
        wv.stopLoading()
        wv.webChromeClient = null
        wv.webViewClient = WebViewClient()
        wv.onPause()
        (wv.parent as? ViewGroup)?.removeView(wv)
        wv.removeAllViews()
        wv.destroy()
    }
}

private data class NativeArticleResult(
    val title: String? = null,
    val paragraphs: List<String> = emptyList(),
    val error: String? = null,
)

private object NativeArticleExtractor {
    private const val MAX_BYTES = 512 * 1024
    private val SCRIPT_STYLE_RE = Regex("(?is)<(script|style|noscript|svg|iframe|nav|footer|header|aside)[^>]*>.*?</\\1>")
    private val TITLE_RE = Regex("(?is)<title[^>]*>(.*?)</title>")
    private val BLOCK_TAG_RE = Regex("(?i)</?(p|div|article|section|h[1-6]|li|blockquote|br|tr)[^>]*>")
    private val ANY_TAG_RE = Regex("<[^>]+>")
    private val MULTI_SPACE_RE = Regex("[ \\t\\x0B\\f\\r]+")

    fun fetch(urlStr: String): NativeArticleResult {
        if (!BriefingReaderActivity.isSafeWebUrl(urlStr)) {
            return NativeArticleResult(error = "不支持的链接地址")
        }
        return runCatching {
            var current = urlStr
            var conn: HttpURLConnection? = null
            var hops = 0
            while (hops < 3) {
                val c = (URL(current).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 9_000
                    readTimeout = 10_000
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) QuotaBoard/1.54")
                    setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                }
                val code = c.responseCode
                if (code in 301..308) {
                    val loc = c.getHeaderField("Location").orEmpty()
                    c.disconnect()
                    val next = runCatching { URL(URL(current), loc).toString() }.getOrNull().orEmpty()
                    if (!BriefingReaderActivity.isSafeWebUrl(next)) {
                        return@runCatching NativeArticleResult(error = "重定向目标不可用")
                    }
                    current = next
                    hops++
                    continue
                }
                conn = c
                break
            }
            val finalConn = conn ?: return@runCatching NativeArticleResult(error = "重定向次数过多")
            try {
                if (finalConn.responseCode !in 200..299) {
                    return@runCatching NativeArticleResult(error = "HTTP ${finalConn.responseCode}")
                }
                val raw = readLimited(finalConn)
                extract(raw)
            } finally {
                finalConn.disconnect()
            }
        }.getOrElse { e ->
            NativeArticleResult(error = e.message?.take(60) ?: "网络连接失败")
        }
    }

    private fun readLimited(conn: HttpURLConnection): String {
        val sb = StringBuilder(32 * 1024)
        BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
            val buf = CharArray(4096)
            var total = 0
            while (total < MAX_BYTES) {
                val n = reader.read(buf)
                if (n <= 0) break
                sb.append(buf, 0, n)
                total += n
            }
        }
        return sb.toString()
    }

    private fun extract(html: String): NativeArticleResult {
        val rawTitle = TITLE_RE.find(html)?.groupValues?.getOrNull(1)?.let { decodeEntities(it).trim() }
        val cleaned = SCRIPT_STYLE_RE.replace(html, " ")
        val withBreaks = BLOCK_TAG_RE.replace(cleaned, "\n")
        val textOnly = ANY_TAG_RE.replace(withBreaks, " ")
        val paragraphs = textOnly
            .split('\n')
            .map { MULTI_SPACE_RE.replace(decodeEntities(it), " ").trim() }
            .filter { it.length >= 24 }
            .distinct()
            .take(80)
        return if (paragraphs.isEmpty()) {
            NativeArticleResult(title = rawTitle, error = "该网页需脚本动态渲染，建议切换原网页或外部浏览器查看")
        } else {
            NativeArticleResult(title = rawTitle, paragraphs = paragraphs)
        }
    }

    private fun decodeEntities(s: String): String = s
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&mdash;", "—")
        .replace("&ndash;", "–")
        .replace("&hellip;", "…")
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BriefingReaderScreen(
    itemId: String,
    initialUrl: String,
    initialTitle: String,
    sourceName: String,
    summary: String,
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    val briefingState by BriefingStore.state.collectAsState()
    val isSaved = itemId.isNotBlank() && itemId in briefingState.savedIds

    var currentUrl by remember { mutableStateOf(initialUrl) }
    var pageTitle by remember { mutableStateOf(initialTitle.ifBlank { BriefingReaderActivity.hostOf(initialUrl) }) }
    var progress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var canGoBack by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // 渲染进程容错状态：首次崩溃自动以软渲染重建 WebView，再次崩溃自动降级为原生精简阅读
    var webViewKey by remember { mutableIntStateOf(0) }
    var useSoftwareLayer by remember { mutableStateOf(false) }
    var rendererCrashCount by remember { mutableIntStateOf(0) }
    var nativeReaderMode by remember { mutableStateOf(false) }
    var nativeLoading by remember { mutableStateOf(false) }
    var nativeArticle by remember { mutableStateOf<NativeArticleResult?>(null) }

    fun flashNotice(msg: String) {
        notice = msg
        scope.launch {
            delay(2800L)
            if (notice == msg) notice = null
        }
    }

    fun openExternal(url: String) {
        if (!BriefingReaderActivity.isSafeWebUrl(url)) return
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            flashNotice("未找到可用的外部浏览器")
        }
    }

    fun copyUrl(url: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("briefing_url", url))
        flashNotice("链接已复制")
    }

    fun loadNativeArticle(url: String) {
        nativeLoading = true
        scope.launch {
            val res = withContext(Dispatchers.IO) { NativeArticleExtractor.fetch(url) }
            nativeArticle = res
            nativeLoading = false
            if (!res.title.isNullOrBlank() && pageTitle == BriefingReaderActivity.hostOf(url)) {
                pageTitle = res.title
            }
        }
    }

    LaunchedEffect(nativeReaderMode, currentUrl) {
        if (nativeReaderMode) {
            loadNativeArticle(currentUrl)
        }
    }

    // 生命周期同步 WebView 暂停与恢复
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> webViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> webViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
        }
    }

    BackHandler(enabled = !nativeReaderMode && canGoBack) {
        webViewRef?.goBack()
    }

    val animProgress by animateFloatAsState(
        targetValue = (progress / 100f).coerceIn(0f, 1f),
        animationSpec = tween(160),
        label = "readerProgress",
    )
    val hostText = remember(currentUrl) { BriefingReaderActivity.hostOf(currentUrl) }
    val isHttps = remember(currentUrl) { currentUrl.startsWith("https://", ignoreCase = true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(qb.bg)
            .systemBarsPadding(),
    ) {
        // ── 顶部阅读栏 ───────────────────────────────────────────
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(qb.surface)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            QBIconButton(
                icon = R.drawable.ic_qb_back,
                onClick = {
                    val wv = webViewRef
                    if (!nativeReaderMode && wv != null && wv.canGoBack()) {
                        wv.goBack()
                    } else {
                        onClose()
                    }
                },
                contentDescription = "返回",
                modifier = Modifier.testTag("reader_back_button"),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pageTitle.ifBlank { hostText },
                    color = qb.ink,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(1.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (sourceName.isNotBlank()) {
                        Text(
                            text = sourceName,
                            color = qb.brand,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                        Text(
                            text = " · ",
                            color = qb.caption,
                            fontSize = 11.sp,
                        )
                    }
                    Text(
                        text = (if (isHttps) "🔒 " else "") + hostText,
                        color = qb.muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            if (itemId.isNotBlank()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reader_save_button")
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSaved) Color(0xFFF59E0B).copy(alpha = if (qb.isDark) 0.22f else 0.14f) else qb.tile)
                        .border(
                            1.dp,
                            if (isSaved) Color(0xFFF59E0B).copy(alpha = 0.45f) else qb.stroke,
                            RoundedCornerShape(10.dp),
                        )
                        .qbPressable(haptic = true) {
                            BriefingStore.toggleSaved(ctx, itemId)
                            flashNotice(if (isSaved) "已取消收藏" else "已加入早报收藏")
                        }
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = if (isSaved) "★" else "☆",
                        color = if (isSaved) Color(0xFFF59E0B) else qb.secondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.width(6.dp))
            }
            QBIconButton(
                icon = R.drawable.ic_qb_refresh,
                onClick = {
                    loadError = null
                    if (nativeReaderMode) {
                        loadNativeArticle(currentUrl)
                    } else {
                        webViewRef?.reload() ?: run { webViewKey++ }
                    }
                },
                contentDescription = "刷新网页",
                modifier = Modifier.testTag("reader_reload_button"),
            )
            Spacer(Modifier.width(6.dp))
            QBIconButton(
                icon = R.drawable.ic_qb_copy,
                onClick = { copyUrl(currentUrl) },
                contentDescription = "复制链接",
                modifier = Modifier.testTag("reader_copy_button"),
            )
        }

        // ── 细进度条与分割线 ─────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(qb.stroke),
        ) {
            if (!nativeReaderMode && isLoading && animProgress > 0f && animProgress < 1f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animProgress)
                        .fillMaxHeight()
                        .background(qb.brand),
                )
            }
        }

        // ── 网页主体 / 原生精简阅读 ──────────────────────────────
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (nativeReaderMode) {
                NativeReaderContent(
                    title = pageTitle,
                    sourceName = sourceName,
                    host = hostText,
                    summary = summary,
                    loading = nativeLoading,
                    result = nativeArticle,
                    onRetry = { loadNativeArticle(currentUrl) },
                    onTryWebView = {
                        rendererCrashCount = 0
                        useSoftwareLayer = true
                        loadError = null
                        nativeReaderMode = false
                        webViewKey++
                    },
                    onOpenExternal = { openExternal(currentUrl) },
                )
            } else {
                key(webViewKey) {
                    val targetUrl = currentUrl
                    val softwareLayer = useSoftwareLayer
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            WebView(context).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                if (softwareLayer) {
                                    setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                                }
                                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    safeBrowsingEnabled = true
                                    setSupportMultipleWindows(false)
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    cacheMode = WebSettings.LOAD_DEFAULT
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        isAlgorithmicDarkeningAllowed = qb.isDark
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        progress = newProgress
                                        isLoading = newProgress < 100
                                    }

                                    override fun onReceivedTitle(view: WebView?, title: String?) {
                                        val clean = title?.trim().orEmpty()
                                        if (clean.isNotBlank() && !clean.startsWith("http")) {
                                            pageTitle = clean
                                        }
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        val target = request?.url?.toString().orEmpty()
                                        return !BriefingReaderActivity.isSafeWebUrl(target)
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        isLoading = true
                                        loadError = null
                                        if (!url.isNullOrBlank() && BriefingReaderActivity.isSafeWebUrl(url)) {
                                            currentUrl = url
                                        }
                                        canGoBack = view?.canGoBack() == true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isLoading = false
                                        progress = 100
                                        if (!url.isNullOrBlank() && BriefingReaderActivity.isSafeWebUrl(url)) {
                                            currentUrl = url
                                        }
                                        canGoBack = view?.canGoBack() == true
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?,
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            isLoading = false
                                            loadError = error?.description?.toString()?.ifBlank { "页面加载失败" } ?: "页面加载失败"
                                        }
                                    }

                                    override fun onRenderProcessGone(
                                        view: WebView?,
                                        detail: RenderProcessGoneDetail?,
                                    ): Boolean {
                                        // 完整接管渲染进程异常退出，避免宿主应用崩溃
                                        if (webViewRef === view) {
                                            webViewRef = null
                                        }
                                        safeDestroyWebView(view)
                                        isLoading = false
                                        rendererCrashCount += 1
                                        if (rendererCrashCount == 1 && !useSoftwareLayer) {
                                            useSoftwareLayer = true
                                            webViewKey += 1
                                            flashNotice("网页渲染已自动切换为兼容模式")
                                        } else {
                                            nativeReaderMode = true
                                            flashNotice("原网页占用过高，已自动切至精简正文")
                                        }
                                        return true
                                    }
                                }
                                loadUrl(targetUrl)
                                webViewRef = this
                            }
                        },
                        update = { wv ->
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                wv.settings.isAlgorithmicDarkeningAllowed = qb.isDark
                            }
                        },
                        onRelease = { wv ->
                            if (webViewRef === wv) {
                                webViewRef = null
                            }
                            safeDestroyWebView(wv)
                        },
                    )
                }

                loadError?.let { err ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(qb.bg)
                            .padding(QB.Space.s5),
                    ) {
                        QBSectionCard(title = "页面暂时无法直连") {
                            Text(
                                text = "原因：$err",
                                color = qb.muted,
                                fontSize = 12.5.sp,
                            )
                            if (summary.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = summary,
                                    color = qb.secondary,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                )
                            }
                            Spacer(Modifier.height(QB.Space.s4))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                QBSecondaryButton(
                                    text = "精简正文",
                                    onClick = {
                                        loadError = null
                                        nativeReaderMode = true
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                QBPrimaryButton(
                                    text = "外部浏览器打开",
                                    onClick = { openExternal(currentUrl) },
                                    modifier = Modifier.weight(1.2f),
                                )
                            }
                        }
                    }
                }
            }

            notice?.let { msg ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = QB.Space.s5, vertical = 10.dp),
                ) {
                    QBInlineNotice(msg)
                }
            }
        }

        // ── 底部轻工具条（返回 / 精简模式切换 / 外部浏览器） ─────
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .background(qb.surface)
                .border(0.5.dp, qb.stroke)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("reader_close_button")
                    .clip(RoundedCornerShape(10.dp))
                    .qbPressable(haptic = true, onClick = onClose)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "返回早报",
                    color = qb.secondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reader_mode_toggle")
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (nativeReaderMode) qb.chipSelectedBg else qb.tile)
                        .border(
                            1.dp,
                            if (nativeReaderMode) qb.chipSelectedBorder else qb.stroke,
                            RoundedCornerShape(10.dp),
                        )
                        .qbPressable(haptic = true) {
                            if (nativeReaderMode) {
                                rendererCrashCount = 0
                                loadError = null
                                nativeReaderMode = false
                                webViewKey++
                            } else {
                                nativeReaderMode = true
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = if (nativeReaderMode) "原网页" else "精简正文",
                        color = if (nativeReaderMode) qb.chipSelectedInk else qb.secondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reader_external_browser_button")
                        .clip(RoundedCornerShape(10.dp))
                        .background(qb.tile)
                        .border(1.dp, qb.stroke, RoundedCornerShape(10.dp))
                        .qbPressable(haptic = true) { openExternal(currentUrl) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "外部打开",
                        color = qb.brand,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.width(3.dp))
                    QBIcon(id = R.drawable.ic_qb_chevron_right, tint = qb.brand, size = 13.dp)
                }
            }
        }
    }
}

@Composable
private fun NativeReaderContent(
    title: String,
    sourceName: String,
    host: String,
    summary: String,
    loading: Boolean,
    result: NativeArticleResult?,
    onRetry: () -> Unit,
    onTryWebView: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    val qb = LocalQBColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = QB.Space.s5, vertical = QB.Space.s4),
    ) {
        QBSectionCard {
            if (sourceName.isNotBlank()) {
                Text(
                    text = "$sourceName · $host",
                    color = qb.brand,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
            }
            Text(
                text = title,
                color = qb.ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 25.sp,
            )
            if (summary.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(qb.tile)
                        .padding(12.dp),
                ) {
                    Text(
                        text = summary,
                        color = qb.secondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            when {
                loading -> {
                    Text(
                        text = "正在提取精简正文…",
                        color = qb.muted,
                        fontSize = 13.sp,
                    )
                }
                result != null && result.paragraphs.isNotEmpty() -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        result.paragraphs.forEach { para ->
                            Text(
                                text = para,
                                color = qb.ink,
                                fontSize = 14.5.sp,
                                lineHeight = 23.sp,
                            )
                        }
                    }
                }
                else -> {
                    Text(
                        text = result?.error ?: "暂未提取到正文内容",
                        color = qb.muted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QBSecondaryButton(text = "重试提取", onClick = onRetry, modifier = Modifier.weight(1f))
                        QBSecondaryButton(text = "重试原网页", onClick = onTryWebView, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    QBPrimaryButton(text = "外部浏览器打开", onClick = onOpenExternal)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

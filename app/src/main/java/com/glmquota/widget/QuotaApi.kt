package com.glmquota.widget

import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

sealed class FetchResult {
    data class Success(val snapshot: QuotaSnapshot, val raw: String) : FetchResult()
    data class Failure(val kind: String, val message: String) : FetchResult()
}

/**
 * 多来源拉取（v10）：HttpURLConnection，不引入 OkHttp/Retrofit。
 *
 *  - glm      ：GET https://open.bigmodel.cn/api/monitor/usage/quota/limit
 *               官方文档写 Bearer，社区实测也用裸 Key → 先 Bearer，AUTH 时裸 Key 重试一次。
 *  - deepseek ：GET https://api.deepseek.com/user/balance（仅 Bearer 鉴权）。
 */
object QuotaApi {
    private const val GLM_PATH = "/api/monitor/usage/quota/limit"
    private const val DEEPSEEK_PATH = "/user/balance"
    private const val DEEPSEEK_HOST = "api.deepseek.com"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    fun fetch(
        sourceId: String,
        apiKey: String,
        host: String = QuotaStore.DEFAULT_HOST,
        baselineCents: Long = 10_000L,
    ): FetchResult {
        val key = apiKey.trim()
        if (key.isEmpty()) return FetchResult.Failure("NO_KEY", "尚未配置 API Key")
        return when (sourceId) {
            QuotaSourceCatalog.DEEPSEEK -> deepSeek(key, baselineCents)
            else -> glm(key, host)
        }
    }

    private fun glm(key: String, host: String): FetchResult {
        val url = glmUrl(host)
        val first = request(url, "Bearer $key") { QuotaParser.parse(it) }
        if (first is FetchResult.Failure && first.kind == "AUTH") {
            return request(url, key) { QuotaParser.parse(it) }
        }
        return first
    }

    private fun deepSeek(key: String, baselineCents: Long): FetchResult =
        request("https://$DEEPSEEK_HOST$DEEPSEEK_PATH", "Bearer $key") {
            DeepSeekParser.parse(it, baselineCents)
        }

    private fun glmUrl(host: String): String {
        val base = host.trim().trimEnd('/').ifBlank { QuotaStore.DEFAULT_HOST }
        return if (base.startsWith("http://") || base.startsWith("https://")) "$base$GLM_PATH"
        else "https://$base$GLM_PATH"
    }

    private fun request(
        urlText: String,
        authorization: String,
        parse: (String) -> QuotaSnapshot,
    ): FetchResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlText).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Authorization", authorization)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "GLMQuotaWidget/1.0 (Android)")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""

            when {
                code == 401 || code == 403 ->
                    FetchResult.Failure("AUTH", "Key 失效：API Key 无效或已过期（HTTP $code）")
                code == 429 ->
                    FetchResult.Failure("RATE", "请求过于频繁，请稍后再试（HTTP 429）")
                code !in 200..299 ->
                    FetchResult.Failure("HTTP", "服务返回 HTTP $code")
                else -> try {
                    FetchResult.Success(parse(body), body)
                } catch (e: QuotaError) {
                    FetchResult.Failure(e.kind, e.message ?: "响应解析失败")
                }
            }
        } catch (e: UnknownHostException) {
            FetchResult.Failure("NETWORK", "网络不可用（无法连接服务器）")
        } catch (e: SocketTimeoutException) {
            FetchResult.Failure("NETWORK", "网络超时，请稍后重试")
        } catch (e: Exception) {
            FetchResult.Failure("NETWORK", "网络不可用：${e.message ?: e.javaClass.simpleName}")
        } finally {
            conn?.disconnect()
        }
    }
}

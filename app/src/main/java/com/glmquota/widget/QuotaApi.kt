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
 * 直接使用 HttpURLConnection（不引入 OkHttp/Retrofit，不依赖 Google Play Services）。
 *
 * 接口：GET https://open.bigmodel.cn/api/monitor/usage/quota/limit
 * 鉴权：官方文档写 Authorization: Bearer <API Key>；社区实测也用裸 Key。
 *       这里先用 Bearer 发一次，若返回 AUTH 再自动用裸 Key 重试一次，两种写法都兼容。
 */
object QuotaApi {
    private const val PATH = "/api/monitor/usage/quota/limit"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    fun fetch(apiKey: String, host: String = QuotaStore.DEFAULT_HOST): FetchResult {
        val key = apiKey.trim()
        if (key.isEmpty()) return FetchResult.Failure("NO_KEY", "尚未配置 API Key")

        val first = request(host, "Bearer $key")
        if (first is FetchResult.Failure && first.kind == "AUTH") {
            val second = request(host, key)
            if (second is FetchResult.Success) return second
            return second
        }
        return first
    }

    private fun request(host: String, authorization: String): FetchResult {
        val base = host.trim().trimEnd('/').ifBlank { QuotaStore.DEFAULT_HOST }
        val urlText = if (base.startsWith("http://") || base.startsWith("https://")) {
            "$base$PATH"
        } else {
            "https://$base$PATH"
        }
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
                    FetchResult.Success(QuotaParser.parse(body), body)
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

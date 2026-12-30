package com.glmquota.widget.adapter

import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorMetric
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 服务器节点适配器（Phase 1）：对接自托管 qb-agent 探针（协议 qb-agent/v1，见 server-agent/qb_agent.py）。
 *
 *  - 请求 GET <host>，Bearer Token 鉴权；用户只填 http(s)://ip:port 时自动补 /metrics；
 *  - 记录请求耗时 RTT（ms）并作为一条 STATUS 次指标产出；
 *  - 解析逻辑抽成纯函数 [parseMetrics] / [normalizeEndpoint]，可脱离 Android 环境单测。
 *
 * 指标约定（USAGE_PERCENT 语义：数值越高越危险）：
 *  - 内存   mem_main        ：USAGE_PERCENT，current/total = used/total MiB，remainingPercent = 占用百分比；
 *  - CPU    cpu_second      ：USAGE_PERCENT，current = cpu_pct，total = 100；
 *  - Swap   swap_second     ：USAGE_PERCENT，仅 swap_total_mb > 0 时产出；
 *  - 磁盘   disk_<mnt>_second：USAGE_PERCENT，current/total = used/total GiB（逐挂载点）；
 *  - 负载   load_second     ：STATUS，current = load1，total = CPU 核数（load/核即可比负载）；
 *  - 运行   uptime_second   ：DURATION，current = uptime_sec（秒）；
 *  - 网卡   net_second      ：STATUS，current = rx_rate_kbps，total = tx_rate_kbps（↓ / ↑ KB/s）；
 *  - RTT    rtt_second      ：STATUS，current = 本次请求耗时 ms。
 */
class ServerAgentAdapter : MonitorAdapter {

    override val sourceId: String = SOURCE_ID

    override fun displayName(): String = "服务器节点"

    override fun summary(): String = "qb-agent 探针 · CPU / 内存 / 磁盘 / 负载"

    override fun defaultHost(): String = "http://127.0.0.1:19876"

    override fun supportsCustomHost(): Boolean = true

    // ── 纯函数：端点规整 ────────────────────────────────────────────────

    /**
     * 兼容三种填法：
     *  - `10.0.0.8:19876` → `http://10.0.0.8:19876/metrics`
     *  - `http://10.0.0.8:19876` → `http://10.0.0.8:19876/metrics`
     *  - `http://10.0.0.8:19876/metrics`（或任意自定义路径）→ 原样保留
     */
    internal fun normalizeEndpoint(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""
        if (!s.startsWith("http://", ignoreCase = true) && !s.startsWith("https://", ignoreCase = true)) {
            s = "http://$s"
        }
        while (s.endsWith("/")) s = s.dropLast(1)
        val afterScheme = s.substringAfter("://", missingDelimiterValue = "")
        return if (afterScheme.contains('/')) s else "$s/metrics"
    }

    // ── 纯函数：qb-agent/v1 解析 ───────────────────────────────────────

    /** 严格校验 schema，缺字段逐项容错跳过；一个指标都提不出来才算解析失败。 */
    internal fun parseMetrics(text: String, rttMs: Long = 0L): AdapterResult {
        val root = try {
            JSONObject(text)
        } catch (t: Throwable) {
            return AdapterResult.Failure("PARSE", "响应不是有效的 JSON")
        }
        val schema = root.optString("schema", "")
        if (schema != AGENT_SCHEMA) {
            return AdapterResult.Failure("PARSE", "协议版本不符（期望 $AGENT_SCHEMA，实际「$schema」）")
        }

        val out = ArrayList<MonitorMetric>(8)
        val host = root.optString("hostname", "").trim()
        val os = root.optString("os", "").trim()

        root.optJSONObject("mem")?.let { mem ->
            val total = mem.optDouble("total_mb", 0.0)
            if (total > 0.0) {
                out.add(
                    MonitorMetric(
                        id = METRIC_MEM,
                        label = "内存占用",
                        type = MetricType.USAGE_PERCENT,
                        currentValue = mem.optDouble("used_mb", 0.0),
                        totalValue = total,
                        unit = "MiB",
                        resetAt = 0L,
                        remainingPercent = clampPct(mem.optDouble("pct", 0.0)),
                    )
                )
            }
        }

        val cpu = clampPct(root.optDouble("cpu_pct", 0.0))
        out.add(
            MonitorMetric(
                id = METRIC_CPU,
                label = "CPU 占用",
                type = MetricType.USAGE_PERCENT,
                currentValue = cpu,
                totalValue = 100.0,
                unit = "%",
                resetAt = 0L,
                remainingPercent = cpu,
            )
        )

        root.optJSONObject("swap")?.let { swap ->
            val total = swap.optDouble("total_mb", 0.0)
            if (total > 0.0) {
                out.add(
                    MonitorMetric(
                        id = METRIC_SWAP,
                        label = "Swap 占用",
                        type = MetricType.USAGE_PERCENT,
                        currentValue = swap.optDouble("used_mb", 0.0),
                        totalValue = total,
                        unit = "MiB",
                        resetAt = 0L,
                        remainingPercent = clampPct(swap.optDouble("pct", 0.0)),
                    )
                )
            }
        }

        val disks = root.optJSONArray("disks")
        if (disks != null) {
            // 根分区排最前，其余按返回顺序
            val rows = (0 until disks.length()).mapNotNull { disks.optJSONObject(it) }
                .sortedByDescending { it.optString("mount", "") == "/" }
            rows.forEach { d ->
                val mount = d.optString("mount", "").trim()
                if (mount.isEmpty()) return@forEach
                val total = d.optDouble("total_gb", 0.0)
                if (total <= 0.0) return@forEach
                val key = mount.trim('/').replace('/', '_').ifEmpty { "root" }
                out.add(
                    MonitorMetric(
                        id = "$METRIC_DISK_PREFIX${key}_second",
                        label = if (mount == "/") "磁盘" else "磁盘 $mount",
                        type = MetricType.USAGE_PERCENT,
                        currentValue = d.optDouble("used_gb", 0.0),
                        totalValue = total,
                        unit = "GiB",
                        resetAt = 0L,
                        remainingPercent = clampPct(d.optDouble("pct", 0.0)),
                    )
                )
            }
        }

        val loadArr = root.optJSONArray("load")
        val load1 = if (loadArr != null && loadArr.length() > 0) loadArr.optDouble(0, 0.0) else null
        if (load1 != null && !load1.isNaN()) {
            out.add(
                MonitorMetric(
                id = METRIC_LOAD,
                    label = "负载 Load",
                    type = MetricType.STATUS,
                    currentValue = load1,
                    totalValue = root.optDouble("cpu_cores", 0.0),
                    unit = "",
                    resetAt = 0L,
                    remainingPercent = null,
                )
            )
        }

        val uptime = root.optDouble("uptime_sec", 0.0)
        if (uptime > 0.0) {
            out.add(
                MonitorMetric(
                id = METRIC_UPTIME,
                    label = "运行时长",
                    type = MetricType.DURATION,
                    currentValue = uptime,
                    totalValue = 0.0,
                    unit = "秒",
                    resetAt = 0L,
                    remainingPercent = null,
                )
            )
        }

        root.optJSONObject("net")?.let { net ->
            val iface = net.optString("iface", "").trim()
            out.add(
                MonitorMetric(
                id = METRIC_NET,
                    label = if (iface.isNotEmpty()) "网卡 $iface" else "网卡流量",
                    type = MetricType.STATUS,
                    currentValue = net.optDouble("rx_rate_kbps", 0.0),
                    totalValue = net.optDouble("tx_rate_kbps", 0.0),
                    unit = "KB/s",
                    resetAt = 0L,
                    remainingPercent = null,
                )
            )
        }

        if (rttMs > 0L) {
            out.add(
                MonitorMetric(
                id = METRIC_RTT,
                    label = "响应延迟",
                    type = MetricType.STATUS,
                    currentValue = rttMs.toDouble(),
                    totalValue = 0.0,
                    unit = "ms",
                    resetAt = 0L,
                    remainingPercent = null,
                )
            )
        }

        // 可选扩展：Top 内存进程（qb-agent 进阶透视）
        val procs = root.optJSONArray("top_procs")
        if (procs != null) {
            val count = minOf(procs.length(), 5)
            for (i in 0 until count) {
                val p = procs.optJSONObject(i) ?: continue
                val name = p.optString("name", "").trim()
                if (name.isEmpty()) continue
                val memMb = p.optDouble("mem_mb", 0.0)
                val pid = p.optInt("pid", 0)
                out.add(
                    MonitorMetric(
                        id = "${METRIC_PROC_PREFIX}${i}_info",
                        label = name,
                        type = MetricType.STATUS,
                        currentValue = memMb,
                        totalValue = pid.toDouble(),
                        unit = "MiB",
                        resetAt = 0L,
                        remainingPercent = null,
                    )
                )
            }
        }

        // 可选扩展：Docker 容器运行态
        val containers = root.optJSONArray("docker")
        if (containers != null) {
            val count = minOf(containers.length(), 8)
            for (i in 0 until count) {
                val c = containers.optJSONObject(i) ?: continue
                val name = c.optString("name", "").trim()
                if (name.isEmpty()) continue
                val state = c.optString("state", "").lowercase()
                val statusText = c.optString("status", state).trim()
                out.add(
                    MonitorMetric(
                        id = "${METRIC_DOCKER_PREFIX}${i}_info",
                        label = name,
                        type = MetricType.STATUS,
                        currentValue = if (state == "running") 1.0 else 0.0,
                        totalValue = 0.0,
                        unit = statusText,
                        resetAt = 0L,
                        remainingPercent = null,
                    )
                )
            }
        }

        if (out.isEmpty()) {
            return AdapterResult.Failure("PARSE", "响应里没有任何可用指标字段")
        }

        // 节点名 / 系统名进 level：历史列表一眼看出是哪台机器
        val level = listOf("qb-agent", host.takeIf { it.isNotBlank() }, os.takeIf { it.isNotBlank() })
            .filterNotNull()
            .joinToString(" · ")
            .take(48)
        return AdapterResult.Success(level, out)
    }

    private fun clampPct(v: Double): Double = if (v.isNaN()) 0.0 else v.coerceIn(0.0, 100.0)

    // ── 网络 ───────────────────────────────────────────────────────────

    override fun fetch(apiKey: String, host: String): AdapterResult {
        val endpoint = normalizeEndpoint(host)
        if (endpoint.isEmpty()) {
            return AdapterResult.Failure("API", "请先填写探针地址（Endpoint）")
        }
        val startedAt = System.nanoTime()
        return try {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "quota-board/server-monitor-phase1")
            }
            val code = conn.responseCode
            val rttMs = (System.nanoTime() - startedAt) / 1_000_000L
            val body = try {
                (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            } finally {
                conn.disconnect()
            }
            when {
                code == 401 -> AdapterResult.Failure("AUTH", "鉴权失败（401）：QB_TOKEN 不匹配")
                code in 200..299 -> parseMetrics(body, rttMs)
                else -> AdapterResult.Failure("HTTP", "探针返回 HTTP $code")
            }
        } catch (t: IOException) {
            AdapterResult.Failure("NETWORK", "连不上探针：${t.message ?: t.javaClass.simpleName}")
        } catch (t: Throwable) {
            AdapterResult.Failure("NETWORK", "请求异常：${t.message ?: t.javaClass.simpleName}")
        }
    }

    companion object {
        const val AGENT_SCHEMA = "qb-agent/v1"
        const val SOURCE_ID = "server_agent"
        // 指标 id 约定（UI 层按 id 取数渲染；勿在 Adapter/UI 之外硬编码字符串）
        const val METRIC_MEM = "mem_main"
        const val METRIC_CPU = "cpu_second"
        const val METRIC_SWAP = "swap_second"
        const val METRIC_DISK_PREFIX = "disk_"   // 实际 id：disk_<mnt>_second（根分区 = disk_root_second）
        const val METRIC_DISK_ROOT = "disk_root_second"
        const val METRIC_LOAD = "load_second"
        const val METRIC_UPTIME = "uptime_second"
        const val METRIC_NET = "net_second"
        const val METRIC_RTT = "rtt_second"
        const val METRIC_PROC_PREFIX = "proc_"
        const val METRIC_DOCKER_PREFIX = "docker_"
        const val CONNECT_TIMEOUT_MS = 8_000
        const val READ_TIMEOUT_MS = 10_000
    }
}

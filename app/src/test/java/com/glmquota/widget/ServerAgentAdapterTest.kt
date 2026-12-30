package com.glmquota.widget

import com.glmquota.widget.adapter.AdapterResult
import com.glmquota.widget.adapter.ServerAgentAdapter
import com.glmquota.widget.data.MetricType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ServerAgentAdapter 解析单测（qb-agent/v1 协议，Phase 1 服务器监控）。 */
class ServerAgentAdapterTest {

    private val adapter = ServerAgentAdapter()

    private val fullBody = """
    {
      "schema": "qb-agent/v1",
      "ts": 1766900000,
      "hostname": "web-01",
      "os": "Debian GNU/Linux 12",
      "arch": "aarch64",
      "cpu_cores": 2,
      "uptime_sec": 691200,
      "cpu_pct": 23.4,
      "load": [0.85, 0.6, 0.4],
      "mem": {"used_mb": 640, "total_mb": 1024, "avail_mb": 384, "pct": 62.5},
      "swap": {"used_mb": 64, "total_mb": 512, "pct": 12.5},
      "disks": [
        {"mount": "/data", "used_gb": 12.5, "total_gb": 40.0, "pct": 31.3},
        {"mount": "/", "used_gb": 8.2, "total_gb": 20.0, "pct": 41.0}
      ],
      "net": {"iface": "eth0", "rx_bytes": 1000, "tx_bytes": 2000, "rx_rate_kbps": 120.5, "tx_rate_kbps": 45.2}
    }
    """.trimIndent()

    @Test
    fun `正常响应_主指标为内存_其余次指标齐全`() {
        val r = adapter.parseMetrics(fullBody, rttMs = 35L)
        assertTrue(r is AdapterResult.Success)
        val metrics = (r as AdapterResult.Success).metrics
        val ids = metrics.map { it.id }
        assertTrue(ids.first() == "mem_main")
        assertEquals(listOf("mem_main", "cpu_second", "swap_second", "disk_root_second", "disk_data_second",
            "load_second", "uptime_second", "net_second", "rtt_second"), ids)

        val mem = metrics[0]
        assertEquals(MetricType.USAGE_PERCENT, mem.type)
        assertEquals(640.0, mem.currentValue, 1e-9)
        assertEquals(1024.0, mem.totalValue, 1e-9)
        assertEquals("MiB", mem.unit)
        assertEquals(62.5, mem.remainingPercent!!, 1e-9)

        val cpu = metrics[1]
        assertEquals(MetricType.USAGE_PERCENT, cpu.type)
        assertEquals(23.4, cpu.currentValue, 1e-9)
        assertEquals(23.4, cpu.remainingPercent!!, 1e-9)

        // 根分区排在最前（磁盘列表原顺序 /data 在前）
        assertEquals("磁盘", metrics[3].label)
        assertEquals(8.2, metrics[3].currentValue, 1e-9)
        assertEquals(41.0, metrics[3].remainingPercent!!, 1e-9)
        assertEquals(31.3, metrics[4].remainingPercent!!, 1e-9)

        val load = metrics[5]
        assertEquals(MetricType.STATUS, load.type)
        assertEquals(0.85, load.currentValue, 1e-9)
        assertEquals(2.0, load.totalValue, 1e-9)

        assertEquals(MetricType.DURATION, metrics[6].type)
        assertEquals(691200.0, metrics[6].currentValue, 1e-9)

        assertEquals(120.5, metrics[7].currentValue, 1e-9)
        assertEquals(45.2, metrics[7].totalValue, 1e-9)
        assertEquals(35.0, metrics[8].currentValue, 1e-9)

        assertTrue((r as AdapterResult.Success).level.contains("web-01"))
        assertTrue(r.level.contains("Debian"))
    }

    @Test
    fun `缺字段容错_只有cpu也能解析成功`() {
        val body = """{"schema":"qb-agent/v1","cpu_pct": 7.7}"""
        val r = adapter.parseMetrics(body)
        assertTrue(r is AdapterResult.Success)
        val metrics = (r as AdapterResult.Success).metrics
        assertEquals(1, metrics.size)
        assertEquals("cpu_second", metrics[0].id)
        // cpu_pct 本身就是占用比 → remainingPercent 承载它（供负载反向预警分级）
        assertEquals(7.7, metrics[0].remainingPercent!!, 1e-9)
    }

    @Test
    fun `缺字段容错_内存缺total时跳过_主指标回退`() {
        val body = """{"schema":"qb-agent/v1","cpu_pct":1,"mem":{"used_mb":10}}"""
        val r = adapter.parseMetrics(body)
        assertTrue(r is AdapterResult.Success)
        val metrics = (r as AdapterResult.Success).metrics
        assertEquals(1, metrics.size) // total_mb <= 0 的内存被跳过
        assertEquals("cpu_second", metrics[0].id)
    }

    @Test
    fun `非法JSON_报PARSE`() {
        val r = adapter.parseMetrics("not json at all")
        assertTrue(r is AdapterResult.Failure)
        assertEquals("PARSE", (r as AdapterResult.Failure).kind)
    }

    @Test
    fun `401错误体_缺schema报PARSE协议不符`() {
        // fetch() 先拦截 HTTP 401 → AUTH；只有当代理返回 200 + 该错误体时才走这里
        val r = adapter.parseMetrics("""{"error":"unauthorized"}""")
        assertTrue(r is AdapterResult.Failure)
        assertEquals("PARSE", (r as AdapterResult.Failure).kind)
        assertTrue((r as AdapterResult.Failure).message.contains("协议版本不符"))
    }

    @Test
    fun `schema版本不符_报PARSE`() {
        val r = adapter.parseMetrics("""{"schema":"qb-agent/v9","cpu_pct":1}""")
        assertTrue(r is AdapterResult.Failure)
        assertEquals("PARSE", (r as AdapterResult.Failure).kind)
    }

    @Test
    fun `负载pct越界被夹紧`() {
        val body = """{"schema":"qb-agent/v1","cpu_pct": 140.0}"""
        val r = adapter.parseMetrics(body)
        val metrics = (r as AdapterResult.Success).metrics
        assertEquals(100.0, metrics[0].remainingPercent!!, 1e-9)
    }

    @Test
    fun `normalizeEndpoint_自动补协议与metrics路径`() {
        assertEquals("http://10.0.0.8:19876/metrics", adapter.normalizeEndpoint("10.0.0.8:19876"))
        assertEquals("http://10.0.0.8:19876/metrics", adapter.normalizeEndpoint("http://10.0.0.8:19876"))
        assertEquals("http://10.0.0.8:19876/metrics", adapter.normalizeEndpoint("http://10.0.0.8:19876/"))
        assertEquals("https://srv.example.com/metrics", adapter.normalizeEndpoint("https://srv.example.com/metrics"))
        assertEquals("http://10.0.0.8:19876/agent/metrics", adapter.normalizeEndpoint("http://10.0.0.8:19876/agent/metrics"))
        assertEquals("", adapter.normalizeEndpoint("   "))
    }

    @Test
    fun `NotifierPolicy_loadState_尊重用户阈值且区分warn与error`() {
        // 默认阈值 80%：80–89 warn，≥90 error
        assertEquals("ok", com.glmquota.widget.data.NotifierPolicy.loadState(79.9, 80.0))
        assertEquals("warn", com.glmquota.widget.data.NotifierPolicy.loadState(80.0, 80.0))
        assertEquals("warn", com.glmquota.widget.data.NotifierPolicy.loadState(89.9, 80.0))
        assertEquals("error", com.glmquota.widget.data.NotifierPolicy.loadState(90.0, 80.0))

        // 自定义阈值 90%：85% 不误报，90–94 warn，≥95 error
        assertEquals("ok", com.glmquota.widget.data.NotifierPolicy.loadState(85.0, 90.0))
        assertEquals("warn", com.glmquota.widget.data.NotifierPolicy.loadState(90.0, 90.0))
        assertEquals("error", com.glmquota.widget.data.NotifierPolicy.loadState(95.0, 90.0))

        // 服务器节点 NETWORK 失败应允许通知（配合连续失败防抖）；AI 订阅保持静默
        assertTrue(com.glmquota.widget.data.NotifierPolicy.shouldNotifyFailure("NETWORK", serverNode = true))
        assertTrue(!com.glmquota.widget.data.NotifierPolicy.shouldNotifyFailure("NETWORK", serverNode = false))
    }

    @Test
    fun `解析top_procs与docker容器状态`() {
        val body = """
            {
              "schema": "qb-agent/v1",
              "cpu_pct": 12.5,
              "top_procs": [
                {"pid": 1001, "name": "java", "mem_mb": 256.4},
                {"pid": 2002, "name": "nginx", "mem_mb": 18.2}
              ],
              "docker": [
                {"name": "caddy", "state": "running", "status": "Up 3 days"},
                {"name": "redis-old", "state": "exited", "status": "Exited (0) 2 hours ago"}
              ]
            }
        """.trimIndent()
        val r = adapter.parseMetrics(body)
        assertTrue(r is AdapterResult.Success)
        val metrics = (r as AdapterResult.Success).metrics
        val procs = metrics.filter { it.id.startsWith(ServerAgentAdapter.METRIC_PROC_PREFIX) }
        val dockers = metrics.filter { it.id.startsWith(ServerAgentAdapter.METRIC_DOCKER_PREFIX) }
        assertEquals(2, procs.size)
        assertEquals("java", procs[0].label)
        assertEquals(256.4, procs[0].currentValue, 1e-6)
        assertEquals(1001.0, procs[0].totalValue, 1e-6)
        assertEquals(2, dockers.size)
        assertEquals("caddy", dockers[0].label)
        assertEquals(1.0, dockers[0].currentValue, 1e-6)
        assertEquals("Up 3 days", dockers[0].unit)
        assertEquals(0.0, dockers[1].currentValue, 1e-6)
    }
}

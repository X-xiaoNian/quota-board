package com.glmquota.widget

import org.junit.Assert.assertEquals
import org.junit.Test

/** Phase 3 服务器 / 云账户小组件纯函数单测（文案拼接 + 语义色档位，覆盖全部阈值边界）。 */
class WidgetServerFormatTest {

    private val GOOD = WidgetServerFormat.ToneKind.GOOD
    private val WARN = WidgetServerFormat.ToneKind.WARN
    private val ERR = WidgetServerFormat.ToneKind.ERR
    private val MUTED = WidgetServerFormat.ToneKind.MUTED

    // ── 服务器节点 ────────────────────────────────────────────────

    @Test
    fun `负载色_60与80边界_离线灰`() {
        assertEquals(GOOD, WidgetServerFormat.loadTone(0.0, false))
        assertEquals(GOOD, WidgetServerFormat.loadTone(59.9, false))
        assertEquals(WARN, WidgetServerFormat.loadTone(60.0, false))
        assertEquals(WARN, WidgetServerFormat.loadTone(79.9, false))
        assertEquals(ERR, WidgetServerFormat.loadTone(80.0, false))
        assertEquals(ERR, WidgetServerFormat.loadTone(100.0, false))
        assertEquals(MUTED, WidgetServerFormat.loadTone(95.0, offline = true))
        assertEquals(MUTED, WidgetServerFormat.loadTone(null, offline = false))
    }

    @Test
    fun `在线状态行_含延迟与离线`() {
        assertEquals("● 在线 · 38ms", WidgetServerFormat.serverStateLine(true, 38.4))
        assertEquals("● 在线 · 1ms", WidgetServerFormat.serverStateLine(true, 1.2))
        assertEquals("● 在线", WidgetServerFormat.serverStateLine(true, null))
        assertEquals("● 离线", WidgetServerFormat.serverStateLine(false, 12.0))
    }

    @Test
    fun `负载行数值_量纲口径`() {
        assertEquals("—", WidgetServerFormat.loadValueText(null, 0.0, 0.0, ""))
        assertEquals("43%", WidgetServerFormat.loadValueText(43.4, 0.0, 0.0, ""))
        assertEquals("43% · 1,224/2,816 MiB", WidgetServerFormat.loadValueText(43.4, 1224.0, 2816.0, "MiB"))
        assertEquals("41% · 8.2/20.0 GiB", WidgetServerFormat.loadValueText(41.0, 8.2, 20.0, "GiB"))
    }

    @Test
    fun `总览指标段_分段文案与离线兜底`() {
        val segs = WidgetServerFormat.serverMetricSegs(43.0, 12.0, 67.0, offline = false)
        assertEquals(listOf("M 43%", "C 12%", "D 67%"), segs.map { it.text })
        assertEquals(listOf(GOOD, GOOD, WARN), segs.map { it.tone }) // 67% 落在 60–79 琥珀档

        val warnSegs = WidgetServerFormat.serverMetricSegs(65.0, 85.0, null, offline = false)
        assertEquals(WARN, warnSegs[0].tone)
        assertEquals(ERR, warnSegs[1].tone)
        assertEquals(MUTED, warnSegs[2].tone)

        val offlineSegs = WidgetServerFormat.serverMetricSegs(43.0, 12.0, 67.0, offline = true)
        assertEquals(listOf("M —", "C —", "D —"), offlineSegs.map { it.text })
        assertEquals(listOf(MUTED, MUTED, MUTED), offlineSegs.map { it.tone })

        assertEquals(2, WidgetServerFormat.serverMetricSegs(43.0, 12.0, null, false, includeDisk = false).size)
    }

    @Test
    fun `最差档位`() {
        assertEquals(ERR, WidgetServerFormat.worstTone(listOf(GOOD, WARN, ERR)))
        assertEquals(WARN, WidgetServerFormat.worstTone(listOf(GOOD, WARN)))
        assertEquals(GOOD, WidgetServerFormat.worstTone(listOf(GOOD)))
        assertEquals(MUTED, WidgetServerFormat.worstTone(emptyList()))
    }

    @Test
    fun `底栏拼接_Swap_Load_Uptime_时钟`() {
        assertEquals(
            "Swap 13% · Load 0.85 · Up 8天2小时 · 14:32",
            WidgetServerFormat.serverFootLine(12.5, 0.851, "8天2小时", "14:32"),
        )
        assertEquals("Load 0.85", WidgetServerFormat.serverFootLine(null, 0.85, null, ""))
        assertEquals("Up 3天 · 09:00", WidgetServerFormat.serverFootLine(null, null, "3天", "09:00"))
        assertEquals("—", WidgetServerFormat.serverFootLine(null, null, null, ""))
        assertEquals(
            "刷新中… · Swap 12%",
            WidgetServerFormat.serverFootLine(12.0, null, null, "", prefix = "刷新中…"),
        )
    }

    @Test
    fun `延迟文本`() {
        assertEquals("39ms", WidgetServerFormat.rttText(38.6))
        assertEquals("—", WidgetServerFormat.rttText(null))
    }

    @Test
    fun `节点排序_异常离线优先_其次负载_稳定序`() {
        data class R(val id: String, val risk: WidgetServerFormat.RowRisk)
        val rows = listOf(
            R("a", WidgetServerFormat.RowRisk(offline = false, failed = false, maxPct = 10.0)),
            R("b", WidgetServerFormat.RowRisk(offline = false, failed = true, maxPct = 50.0)),
            R("c", WidgetServerFormat.RowRisk(offline = false, failed = false, maxPct = 90.0)),
            R("d", WidgetServerFormat.RowRisk(offline = true, failed = false, maxPct = 0.0)),
            R("e", WidgetServerFormat.RowRisk(offline = false, failed = false, maxPct = 10.0)),
        )
        val ordered = WidgetServerFormat.prioritizeServerRows(rows) { it.risk }.map { it.id }
        assertEquals(listOf("b", "d", "c", "a", "e"), ordered)
    }

    // ── 云账户 ────────────────────────────────────────────────────

    @Test
    fun `到期色_7与30边界`() {
        assertEquals(GOOD, WidgetServerFormat.expiryTone(31.0))
        assertEquals(WARN, WidgetServerFormat.expiryTone(30.0))
        assertEquals(WARN, WidgetServerFormat.expiryTone(8.0))
        assertEquals(ERR, WidgetServerFormat.expiryTone(7.0))
        assertEquals(ERR, WidgetServerFormat.expiryTone(0.0))
        assertEquals(ERR, WidgetServerFormat.expiryTone(-3.0))
        assertEquals(MUTED, WidgetServerFormat.expiryTone(null))
    }

    @Test
    fun `状态标签分级`() {
        assertEquals("待获取", WidgetServerFormat.statusLabel(null))
        assertEquals("已到期", WidgetServerFormat.statusLabel(0.0))
        assertEquals("已到期", WidgetServerFormat.statusLabel(-1.0))
        assertEquals("即将到期", WidgetServerFormat.statusLabel(7.0))
        assertEquals("临近到期", WidgetServerFormat.statusLabel(8.0))
        assertEquals("临近到期", WidgetServerFormat.statusLabel(30.0))
        assertEquals("正常", WidgetServerFormat.statusLabel(31.0))
    }

    @Test
    fun `大字倒计时`() {
        assertEquals("—", WidgetServerFormat.countdownText(null))
        assertEquals("已到期", WidgetServerFormat.countdownText(0.0))
        assertEquals("已到期", WidgetServerFormat.countdownText(-2.5))
        assertEquals("剩 43 天", WidgetServerFormat.countdownText(42.7))
        assertEquals("剩 118 天", WidgetServerFormat.countdownText(118.0))
    }

    @Test
    fun `精确到期日期`() {
        assertEquals("到期日待锚定", WidgetServerFormat.expiryDateText(0L))
        assertEquals("到期日待锚定", WidgetServerFormat.expiryDateText(-5L))
        // 2027-02-08 00:00:00 UTC
        assertEquals("2027-02-08 到期", WidgetServerFormat.expiryDateText(1802044800000L))
    }

    @Test
    fun `运行实例与档位`() {
        assertEquals("● 2/2 台运行", WidgetServerFormat.runningInstancesText(2.0, 2.0))
        assertEquals("● 1/3 台运行", WidgetServerFormat.runningInstancesText(1.2, 3.0))
        assertEquals("● 5 台运行", WidgetServerFormat.runningInstancesText(5.0, 0.0))
        assertEquals(GOOD, WidgetServerFormat.runningTone(2.0, 2.0))
        assertEquals(WARN, WidgetServerFormat.runningTone(1.0, 3.0))
        assertEquals(ERR, WidgetServerFormat.runningTone(0.0, 2.0))
    }

    @Test
    fun `到期摘要片文案`() {
        assertEquals("阿里云 剩42天", WidgetServerFormat.cloudChipText("阿里云", 42.4))
        assertEquals("AWS 剩118天", WidgetServerFormat.cloudChipText("AWS", 118.0))
        assertEquals("AWS 已到期", WidgetServerFormat.cloudChipText("AWS", 0.0))
        assertEquals("AWS 待获取", WidgetServerFormat.cloudChipText("AWS", null))
        assertEquals(ERR, WidgetServerFormat.cloudChipTone(5.0))
        assertEquals(GOOD, WidgetServerFormat.cloudChipTone(42.0))
    }

    @Test
    fun `云账户排序_最先到期在前_无数据沉底`() {
        data class C(val id: String, val days: Double?)
        val ordered = WidgetServerFormat
            .sortedByExpiry(listOf(C("a", 118.0), C("b", 3.0), C("c", 42.0), C("d", null))) { it.days }
            .map { it.id }
        assertEquals(listOf("b", "c", "a", "d"), ordered)
    }
}

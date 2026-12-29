package com.glmquota.widget

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Phase 3 服务器 / 云账户小组件的文案与语义色纯函数层（可脱离 Android 运行，供 JVM 单测覆盖）。
 *
 *  - 负载反向语义色（SERVER_NODE · 与 ui/QBFluid 的 LOAD_* 阈值同源）：
 *    < 60% 绿 / 60–79% 琥珀 / ≥ 80% 红；离线灰。
 *  - 到期倒计时语义色（CLOUD_ACCOUNT · 与 QBFluid 的 EXPIRY_* 阈值同源）：
 *    > 30 天绿 / 8–30 天琥珀 / ≤ 7 天（含已到期）红。
 *  - 阈值在此以常量镜像，避免纯 JVM 单测拉起 Compose 依赖；调整 QBFluid 阈值时需同步此处。
 */
object WidgetServerFormat {

    /** 语义色档位（渲染层映射到 WidgetStyle.palette / QBColors 的具体颜色，不在此持有颜色）。 */
    enum class ToneKind { GOOD, WARN, ERR, MUTED }

    const val LOAD_CAUTION_AT = 60.0
    const val LOAD_ALERT_AT = 80.0
    const val EXPIRY_CAUTION_AT = 30.0
    const val EXPIRY_ALERT_AT = 7.0

    /** 单段带语义色的文案（渲染层拼 Spannable 逐段着色）。 */
    data class Seg(val text: String, val tone: ToneKind)

    /** 总览行的风险画像（排序用：异常 / 离线优先，其次负载最高优先）。 */
    data class RowRisk(val offline: Boolean, val failed: Boolean, val maxPct: Double)

    // ── 服务器节点（SERVER_NODE） ─────────────────────────────────────

    /** 负载反向语义色：< 60% 绿 / 60–79% 琥珀 / ≥ 80% 红；离线或无数据灰。 */
    fun loadTone(pct: Double?, offline: Boolean): ToneKind = when {
        offline || pct == null -> ToneKind.MUTED
        pct >= LOAD_ALERT_AT -> ToneKind.ERR
        pct >= LOAD_CAUTION_AT -> ToneKind.WARN
        else -> ToneKind.GOOD
    }

    /** 多档位取最差（ERR > WARN > GOOD > MUTED），空集为灰。 */
    fun worstTone(tones: List<ToneKind>): ToneKind = when {
        ToneKind.ERR in tones -> ToneKind.ERR
        ToneKind.WARN in tones -> ToneKind.WARN
        ToneKind.GOOD in tones -> ToneKind.GOOD
        else -> ToneKind.MUTED
    }

    fun pctText(pct: Double?, offline: Boolean): String =
        if (offline || pct == null) "—" else "${pct.roundToInt()}%"

    /** 顶栏在线状态：● 在线 · 38ms / ● 在线 / ● 离线。 */
    fun serverStateLine(online: Boolean, rttMs: Double?): String =
        if (online) {
            "● 在线" + (rttMs?.let { " · ${it.roundToInt()}ms" } ?: "")
        } else {
            "● 离线"
        }

    /** 总览行右侧延迟：38ms / —。 */
    fun rttText(ms: Double?): String = ms?.let { "${it.roundToInt()}ms" } ?: "—"

    /** 单卡负载行数值：43% · 1,224/2,816 MiB（GiB 保留 1 位小数，与 QuotaConfigActivity 同口径）。 */
    fun loadValueText(pct: Double?, current: Double, total: Double, unit: String): String {
        if (pct == null) return "—"
        if (total <= 0.0) return pctText(pct, offline = false)
        return "${pct.roundToInt()}% · " + quantity(current, total, unit)
    }

    private fun quantity(current: Double, total: Double, unit: String): String =
        if (unit.equals("GiB", ignoreCase = true) || unit.equals("GB", ignoreCase = true)) {
            String.format(Locale.US, "%.1f/%.1f %s", current, total, unit)
        } else {
            "${QuotaFormat.number(current.toLong())}/${QuotaFormat.number(total.toLong())} $unit"
        }

    /** 总览 / 预览行负载段：M 43% · C 12% · D 67%，每段独立语义色。 */
    fun serverMetricSegs(
        memPct: Double?,
        cpuPct: Double?,
        diskPct: Double?,
        offline: Boolean,
        includeDisk: Boolean = true,
    ): List<Seg> {
        val out = ArrayList<Seg>(3)
        out.add(Seg("M ${pctText(memPct, offline)}", loadTone(memPct, offline)))
        out.add(Seg("C ${pctText(cpuPct, offline)}", loadTone(cpuPct, offline)))
        if (includeDisk) out.add(Seg("D ${pctText(diskPct, offline)}", loadTone(diskPct, offline)))
        return out
    }

    /** 单卡底栏：Swap 12% · Load 0.85 · Up 8天2小时 · 14:32（可前置刷新/通知短语）。 */
    fun serverFootLine(
        swapPct: Double?,
        load1: Double?,
        uptimeText: String?,
        clock: String,
        prefix: String? = null,
    ): String = listOfNotNull(
        prefix?.takeIf { it.isNotBlank() },
        swapPct?.let { "Swap ${it.roundToInt()}%" },
        load1?.takeIf { it >= 0.0 }?.let { "Load " + String.format(Locale.US, "%.2f", it) },
        uptimeText?.takeIf { it.isNotBlank() && it != "—" }?.let { "Up $it" },
        clock.takeIf { it.isNotBlank() },
    ).joinToString(" · ").ifEmpty { "—" }

    /** 总览行排序：异常 / 离线优先 → 负载最高优先 → 组内保持原相对顺序（稳定排序）。 */
    fun <T> prioritizeServerRows(rows: List<T>, riskOf: (T) -> RowRisk): List<T> =
        rows.sortedWith(
            compareByDescending<T> { riskOf(it).failed || riskOf(it).offline }
                .thenByDescending { riskOf(it).maxPct },
        )

    // ── 云账户（CLOUD_ACCOUNT） ──────────────────────────────────────

    /** 到期语义色：> 30 天绿 / 8–30 天琥珀 / ≤ 7 天（含已到期）红；无数据灰。 */
    fun expiryTone(daysLeft: Double?): ToneKind = when {
        daysLeft == null -> ToneKind.MUTED
        daysLeft <= EXPIRY_ALERT_AT -> ToneKind.ERR
        daysLeft <= EXPIRY_CAUTION_AT -> ToneKind.WARN
        else -> ToneKind.GOOD
    }

    /** 状态标签：正常 / 临近到期 / 即将到期 / 已到期（无数据 → 待获取）。 */
    fun statusLabel(daysLeft: Double?): String = when {
        daysLeft == null -> "待获取"
        daysLeft <= 0.0 -> "已到期"
        daysLeft <= EXPIRY_ALERT_AT -> "即将到期"
        daysLeft <= EXPIRY_CAUTION_AT -> "临近到期"
        else -> "正常"
    }

    /** 大字倒计时：剩 42 天 / 已到期 / —。 */
    fun countdownText(daysLeft: Double?): String = when {
        daysLeft == null -> "—"
        daysLeft <= 0.0 -> "已到期"
        else -> "剩 ${daysLeft.roundToInt()} 天"
    }

    /** 精确到期日期：2027-02-08 到期（未锚定 → 到期日待锚定）。 */
    fun expiryDateText(resetAtMs: Long): String =
        if (resetAtMs <= 0L) {
            "到期日待锚定"
        } else {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(resetAtMs)) + " 到期"
        }

    /** 运行实例：● 2/2 台运行（total 缺失 → ● 2 台运行）。 */
    fun runningInstancesText(running: Double, total: Double): String {
        val r = running.roundToInt()
        return if (total > 0) "● $r/${total.roundToInt()} 台运行" else "● $r 台运行"
    }

    fun runningTone(running: Double, total: Double): ToneKind = when {
        total > 0 && running >= total -> ToneKind.GOOD
        running <= 0 -> ToneKind.ERR
        else -> ToneKind.WARN
    }

    /** 总览顶栏到期摘要片：阿里云 剩42天 / AWS 已到期 / AWS 待获取。 */
    fun cloudChipText(name: String, daysLeft: Double?): String = when {
        daysLeft == null -> "$name 待获取"
        daysLeft <= 0.0 -> "$name 已到期"
        else -> "$name 剩${daysLeft.roundToInt()}天"
    }

    /** 摘要片语义色：与到期倒计时一致（≤ 7 天红）。 */
    fun cloudChipTone(daysLeft: Double?): ToneKind = expiryTone(daysLeft)

    /** 云账户按最先到期排序（无到期数据沉底，保持稳定顺序）。 */
    fun <T> sortedByExpiry(rows: List<T>, daysOf: (T) -> Double?): List<T> =
        rows.sortedBy { daysOf(it) ?: Double.MAX_VALUE }
}

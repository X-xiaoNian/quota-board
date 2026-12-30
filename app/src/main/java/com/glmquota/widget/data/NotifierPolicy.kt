package com.glmquota.widget.data

import java.util.Calendar
import java.util.TimeZone

/**
 * 通知节流与免打扰（纯逻辑，可单测）。
 *
 *  - 免打扰 23:00–08:00：静默丢弃，次日刷新时状态依旧异常会重新触发；
 *  - 冷却：同类通知在冷却期内不重发（余额跨越/燃尽 24h，刷新失败 2h）；
 *  - 跨级才通知：ok→warn、ok/warn→error，平级不重复打扰。
 */
object NotifierPolicy {
    const val COOL_LEVEL_MS: Long = 24 * 3_600_000L
    const val COOL_BURN_MS: Long = 24 * 3_600_000L
    const val COOL_FAIL_MS: Long = 2 * 3_600_000L
    const val QUIET_FROM = 23
    const val QUIET_TO = 8

    /** 免打扰（默认 23:00–08:00，含起始整点、不含结束整点）。 */
    fun isQuietHour(
        now: Long,
        zone: TimeZone = TimeZone.getDefault(),
        fromHour: Int = QUIET_FROM,
        toHour: Int = QUIET_TO,
    ): Boolean {
        if (fromHour == toHour) return false
        val h = Calendar.getInstance(zone).apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        return if (fromHour > toHour) {
            h >= fromHour || h < toHour
        } else {
            h in fromHour until toHour
        }
    }

    /** 距上次同类通知是否已过冷却期。 */
    fun cooledDown(lastAt: Long, now: Long, coolMs: Long): Boolean = now - lastAt >= coolMs

    /** 余额告警态：error（负数）/ warn（低于预警线）/ ok。 */
    fun balanceState(balance: Double, threshold: Double): String = when {
        balance < 0.0 -> "error"
        balance < threshold -> "warn"
        else -> "ok"
    }

    /** 额度百分比告警态：error（已耗尽 ≤0%）/ warn（低于预警线）/ ok。 */
    fun quotaState(remainingPercent: Double, threshold: Double): String {
        val warnLine = threshold.coerceIn(1.0, 99.0)
        return when {
            remainingPercent <= 0.0 -> "error"
            remainingPercent < warnLine -> "warn"
            else -> "ok"
        }
    }

    /** 是否比 old 更糟；old 为 null（无旧快照）不视为跨越。 */
    fun worsened(old: String?, new: String): Boolean = when (old) {
        null -> false
        "ok" -> new != "ok"
        "warn" -> new == "error"
        else -> false
    }

    /** 刷新失败是否需要发通知栏提醒：网络不通畅（NETWORK）静默失败不打扰。
     *  服务器节点例外：NETWORK 失败 = 探针离线，正是需要提醒的信号（配合连续失败防抖）。 */
    fun shouldNotifyFailure(kind: String, serverNode: Boolean = false): Boolean =
        serverNode || !kind.equals("NETWORK", ignoreCase = true)

    /** 负载告警态（USAGE_PERCENT 反向语义）：达到用户阈值 warn；达到高危线（max(threshold+10, 90)，封顶 95%）error。 */
    fun loadState(usage: Double, threshold: Double): String {
        val warnLine = threshold.coerceIn(1.0, 95.0)
        val errLine = maxOf(warnLine + 10.0, 90.0).coerceAtMost(95.0)
        return when {
            usage >= errLine -> "error"
            usage >= warnLine -> "warn"
            else -> "ok"
        }
    }

    /**
     * 到期剩余天数分档（Phase 2 防反薅阶梯）：30 → 7 → 3 → 1 天跨级提醒。
     * 返回值同时用作提醒冷却 kind，保证同一档位 24h 内只提醒一次、降级立刻再响。
     */
    fun expiryTier(daysLeft: Double): String = when {
        daysLeft <= 1.0 -> "d1"
        daysLeft <= 3.0 -> "d3"
        daysLeft <= 7.0 -> "d7"
        daysLeft <= 30.0 -> "d30"
        else -> "ok"
    }
}

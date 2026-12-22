package com.glmquota.widget.data

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 燃尽数学（纯函数，可单测）：把「余额型主指标的时间序列」换算成
 * 今日消耗 / 近 7 日日均消耗 / 预计可用天数。
 *
 * 口径（ROADMAP §3 燃尽分析）：
 *  - 相邻两次成功刷新的余额差分为一段；负差分 = 消耗，正差分 = 充值/赠送到账；
 *  - 「今日」按本机时区的自然日计算；「近 7 日」滚动窗口；
 *  - 日均 = 窗口内各自然日消耗之和 ÷ 有样本的自然日数（只刷不花的日也计入分母，避免高估燃尽速度）；
 *  - |Δ| < 0.005 元视为读数噪声，不计入消耗/充值；
 *  - 估算永远是「约」，UI 必须带「约」字或「—」兜底。
 */
object TrendMath {

    const val DAY_MS: Long = 86_400_000L

    /** 余额序列采样点（RefreshEngine 已把余额型主指标写入 trend.value）。 */
    data class Sample(val time: Long, val value: Double)

    data class Burn(
        /** 今日累计消耗（正数，元）；今日无任何样本段 → null。 */
        val todaySpend: Double?,
        /** 近 7 日日均消耗（元/天）；窗口内无样本段 → null。 */
        val avgDailySpend: Double?,
        /** 今日累计充值/到账（元）；今日无任何样本段 → null。 */
        val topupToday: Double?,
        /** 近 7 日余额序列（时间升序，含窗口边界前的锚点），供 sparkline 使用。 */
        val spark: List<Sample>,
    ) {
        /** (余额 − 预警线) ÷ 日均 → 可用天数；已低于预警线 → 0；日均无效 → null。 */
        fun daysLeft(balance: Double, threshold: Double): Double? = when {
            avgDailySpend == null || avgDailySpend <= 0.0 -> null
            balance <= threshold -> 0.0
            else -> (balance - threshold) / avgDailySpend
        }
    }

    private const val NOISE = 0.005

    fun burn(
        samples: List<Sample>,
        now: Long,
        zone: TimeZone = TimeZone.getDefault(),
        windowDays: Int = 7,
    ): Burn {
        val sorted = samples.filter { !it.value.isNaN() && !it.value.isInfinite() }.sortedBy { it.time }
        if (sorted.size < 2) return Burn(null, null, null, sorted)

        val dayStart = startOfDay(now, zone)
        val windowStart = now - windowDays * DAY_MS

        var todaySpend = 0.0
        var todayTopup = 0.0
        var todaySeen = false
        var todayTopupSeen = false
        var windowSegsSeen = false
        var windowSeen = false
        val dailySpend = HashMap<Int, Double>()
        val dailyDays = HashSet<Int>()

        // spark：窗口内第一个点之前的最后一个点作为锚点（保证折线从窗口起点连续）
        var sparkAnchor: Sample? = null
        val spark = ArrayList<Sample>()

        for (i in 1 until sorted.size) {
            val prev = sorted[i - 1]
            val cur = sorted[i]
            val delta = cur.value - prev.value
            val inToday = cur.time >= dayStart
            val inWindow = cur.time >= windowStart

            if (inWindow) {
                if (!windowSeen) sparkAnchor = prev
                spark.add(cur)
                windowSeen = true
                windowSegsSeen = true
            }

            if (abs(delta) < NOISE) continue
            val day = dayIndex(cur.time, zone)
            if (delta < 0) {
                if (inWindow) {
                    dailySpend[day] = (dailySpend[day] ?: 0.0) - delta
                    dailyDays.add(day)
                }
                if (inToday) {
                    todaySpend -= delta
                    todaySeen = true
                }
            } else {
                if (inToday) {
                    todayTopup += delta
                    todayTopupSeen = true
                }
            }
        }

        // 窗口内没有任何样本段 → null；有段但全是充值/噪声 → 0.0（daysLeft 据此返回 null）
        val avg = if (!windowSegsSeen) null else {
            var total = 0.0
            for (d in dailyDays) total += dailySpend[d] ?: 0.0
            if (dailyDays.isEmpty()) 0.0 else total / dailyDays.size
        }
        val anchor = sparkAnchor
        val sparkOut = if (anchor != null && spark.isNotEmpty()) {
            (listOf(anchor) + spark).takeLast(120)
        } else {
            spark.takeLast(120)
        }
        return Burn(
            todaySpend = if (todaySeen) todaySpend else null,
            avgDailySpend = avg,
            topupToday = if (todayTopupSeen) todayTopup else null,
            spark = sparkOut,
        )
    }

    /** 「约 N 天 / 不足 1 天 / 约 N 个月 / 一年以上」——永远带「约」或明确的模糊词。 */
    fun daysLabel(days: Double): String = when {
        days < 1.0 -> "不足 1 天"
        days < 30.0 -> "约 ${days.roundToInt()} 天"
        days < 365.0 -> "约 ${(days / 30.0).roundToInt()} 个月"
        else -> "一年以上"
    }

    private fun dayIndex(time: Long, zone: TimeZone): Int {
        val c = Calendar.getInstance(zone)
        c.timeInMillis = time
        return c.get(Calendar.YEAR) * 10_000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)
    }

    private fun startOfDay(now: Long, zone: TimeZone): Long {
        val c = Calendar.getInstance(zone)
        c.timeInMillis = now
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }
}

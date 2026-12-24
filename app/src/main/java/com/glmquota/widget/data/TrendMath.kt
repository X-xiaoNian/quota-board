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

    // ── v1.33 可视化洞察：热力日历 / 异常消耗 / 预测线 / 近 24h 消耗 ────────

    /** 热力日历的一天：day = yyyyMMdd，weekday = 1(周一)…7(周日)。 */
    data class HeatDay(val day: Int, val spend: Double, val topup: Double, val weekday: Int)

    /** 异常消耗：今日消耗 > 近 7 日（不含今日）中位数 × SPIKE_RATIO。 */
    data class Spike(val todaySpend: Double, val baseline: Double, val ratio: Double)

    /** 线性回归外推：按近 7 日余额趋势预计多少天后跌破预警线（daysToThreshold）。 */
    data class Forecast(val daysToThreshold: Double, val atTime: Long, val slopePerDay: Double)

    const val SPIKE_RATIO: Double = 2.5

    /** 近 N 个自然日（含今天）的每日消耗 / 充值，老→新；无波动日补 0。 */
    fun heat(
        samples: List<Sample>,
        now: Long,
        days: Int = 30,
        zone: TimeZone = TimeZone.getDefault(),
    ): List<HeatDay> {
        val sorted = samples.filter { !it.value.isNaN() && !it.value.isInfinite() }.sortedBy { it.time }
        val c = Calendar.getInstance(zone)
        c.timeInMillis = startOfDay(now, zone)
        c.add(Calendar.DAY_OF_MONTH, -(days - 1))
        val from = c.timeInMillis

        val spend = HashMap<Int, Double>()
        val topup = HashMap<Int, Double>()
        for (i in 1 until sorted.size) {
            val delta = sorted[i].value - sorted[i - 1].value
            if (abs(delta) < NOISE || sorted[i].time < from) continue
            val key = dayIndex(sorted[i].time, zone)
            if (delta < 0) spend[key] = (spend[key] ?: 0.0) - delta
            else topup[key] = (topup[key] ?: 0.0) + delta
        }

        val out = ArrayList<HeatDay>(days)
        val cc = Calendar.getInstance(zone)
        cc.timeInMillis = from
        for (i in 0 until days) {
            val key = cc.get(Calendar.YEAR) * 10000 + (cc.get(Calendar.MONTH) + 1) * 100 + cc.get(Calendar.DAY_OF_MONTH)
            val weekday = (cc.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
            out.add(HeatDay(key, spend[key] ?: 0.0, topup[key] ?: 0.0, weekday))
            cc.add(Calendar.DAY_OF_MONTH, 1)
        }
        return out
    }

    /** 异常消耗：今日花费超过近 7 日中位数的 2.5 倍才触发；无样本/无基线 → null。 */
    fun spike(samples: List<Sample>, now: Long, zone: TimeZone = TimeZone.getDefault()): Spike? {
        val h = heat(samples, now, 8, zone)
        if (h.size < 2) return null
        val today = h.last().spend
        val baseline = median(h.dropLast(1).map { it.spend })
        if (today <= 0.0 || baseline <= 0.0) return null
        val ratio = today / baseline
        return if (ratio >= SPIKE_RATIO) Spike(today, baseline, ratio) else null
    }

    /** 近 7 日余额最小二乘直线外推：斜率为负且 ≥4 个点才给预测。 */
    fun forecast(samples: List<Sample>, now: Long, threshold: Double): Forecast? {
        val pts = samples
            .filter { it.time in (now - 7 * DAY_MS)..now && !it.value.isNaN() && !it.value.isInfinite() }
            .sortedBy { it.time }
        if (pts.size < 4) return null
        val xs = pts.map { (it.time - now).toDouble() / DAY_MS }
        val ys = pts.map { it.value }
        val n = pts.size.toDouble()
        val meanX = xs.sum() / n
        val meanY = ys.sum() / n
        var sxx = 0.0
        var sxy = 0.0
        for (i in ys.indices) {
            val dx = xs[i] - meanX
            sxx += dx * dx
            sxy += dx * (ys[i] - meanY)
        }
        if (sxx <= 1e-12) return null
        val slope = sxy / sxx
        if (slope >= 0.0) return null
        val last = ys.last()
        val days = if (last <= threshold) 0.0 else (last - threshold) / -slope
        return Forecast(daysToThreshold = days, atTime = now + (days * DAY_MS).toLong(), slopePerDay = slope)
    }

    /** 从 since 起的累计消耗（只看负差分，忽略噪声）——烧钱榜用。 */
    fun spentSince(samples: List<Sample>, since: Long): Double {
        val sorted = samples.filter { !it.value.isNaN() && !it.value.isInfinite() }.sortedBy { it.time }
        var total = 0.0
        for (i in 1 until sorted.size) {
            if (sorted[i].time < since) continue
            val delta = sorted[i].value - sorted[i - 1].value
            if (delta < -NOISE) total -= delta
        }
        return total
    }

    private fun median(xs: List<Double>): Double {
        if (xs.isEmpty()) return 0.0
        val s = xs.sorted()
        val m = s.size / 2
        return if (s.size % 2 == 0) (s[m - 1] + s[m]) / 2.0 else s[m]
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

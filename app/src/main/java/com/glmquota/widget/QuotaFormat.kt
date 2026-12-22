package com.glmquota.widget

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 各处共用的文案格式化。 */
object QuotaFormat {
    fun number(n: Long): String = String.format(Locale.US, "%,d", n)

    /** 金额（分 → ¥x.xx），余额型窗口（DeepSeek）使用。 */
    fun money(cents: Long): String = String.format(Locale.US, "¥%,.2f", cents / 100.0)

    /** 金额（元，Double → ¥x.xx），v12 指标模型直接存真实金额。 */
    fun moneyYuan(v: Double): String = String.format(Locale.US, "¥%,.2f", v)

    /** 币种符号：unit 为 ISO 代码；未知/空 → ¥（人民币为主的默认显示）。 */
    fun currencySymbol(unit: String?): String = when (unit?.uppercase(Locale.US)) {
        "USD" -> "$"
        "EUR" -> "€"
        "GBP" -> "£"
        "JPY" -> "JP¥"
        else -> "¥"
    }

    /** 带币种金额（unit → ¥/$ + 金额），余额型指标按 unit 映射。 */
    fun moneyUnit(unit: String?, v: Double): String =
        currencySymbol(unit) + String.format(Locale.US, "%,.2f", v)

    /** 紧凑金额：≥100 元省略小数，小组件小字号场景使用。 */
    fun moneyCompact(v: Double): String =
        if (v >= 100.0) String.format(Locale.US, "¥%,.0f", v) else moneyYuan(v)

    fun clock(ts: Long): String =
        if (ts <= 0L) "" else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))

    fun dateTime(ts: Long): String =
        if (ts <= 0L) "" else SimpleDateFormat("M月d日 HH:mm", Locale.getDefault()).format(Date(ts))

    /** 相对倒计时（要求：重置时间显示为相对倒计时）。 */
    fun resetText(resetAt: Long, now: Long = System.currentTimeMillis()): String {
        if (resetAt <= 0L) return ""
        val d = resetAt - now
        if (d <= 0L) return "即将重置"
        val totalMin = d / 60_000L
        if (totalMin < 60L) return "$totalMin 分钟后重置"
        val h = totalMin / 60L
        val m = totalMin % 60L
        if (h < 24L) return "$h 小时 $m 分钟后重置"
        val days = h / 24L
        val hh = h % 24L
        return "$days 天 $hh 小时后重置"
    }

    /** 详情页：列出所有窗口 + 等级 + 更新时间。 */
    fun detailText(snap: QuotaSnapshot): String {
        val sb = StringBuilder()
        val now = System.currentTimeMillis()
        for (w in snap.windows) {
            sb.append(w.label).append("：剩余 ").append(w.remainingPercent).append("%")
            sb.append(" · ").append(number(w.remaining)).append(" / ").append(number(w.usage))
            if (w.resetAt > 0L) sb.append(" · ").append(resetText(w.resetAt, now))
            sb.append('\n')
        }
        sb.append("等级：").append(if (snap.level.isBlank()) "未知" else snap.level)
        sb.append(" · 更新于 ").append(dateTime(snap.fetchedAt))
        return sb.toString()
    }
}

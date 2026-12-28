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

    /** 时长（秒 → "3 天 4 小时" / "5 小时 12 分钟" / "8 分钟"），服务器 uptime 使用。 */
    fun durationText(sec: Double): String {
        val s = sec.toLong()
        if (s <= 0L) return "—"
        val d = s / 86_400L
        val h = (s % 86_400L) / 3_600L
        val m = (s % 3_600L) / 60L
        return when {
            d > 0L -> "$d 天 $h 小时"
            h > 0L -> "$h 小时 $m 分钟"
            else -> "$m 分钟"
        }
    }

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

}

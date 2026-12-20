package com.glmquota.widget

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * 一个配额窗口（来自 /api/monitor/usage/quota/limit 的 limits[]）。
 *
 * 实测字段（2025-2026 社区插件与官方接口一致）：
 *   type: "CREDIT_LIMIT"
 *   unit: 3 = 5 小时滚动窗口, 6 = 每周窗口
 *   number: 窗口数量（3 → 5，6 → 1）
 *   usage: 窗口总量, currentValue: 已用, remaining: 剩余
 *   percentage: 已用百分比（0-100）, nextResetTime: 下次重置（epoch 毫秒）
 */
data class QuotaWindow(
    val type: String,
    val unit: Int,
    val number: Int,
    val usage: Long,
    val used: Long,
    val remaining: Long,
    val percentage: Double,
    val resetAt: Long,
) {
    val isHourly: Boolean get() = unit == 3
    val isWeekly: Boolean get() = unit == 6

    /** v10：余额型窗口（8=账户余额，9=赠送余额），金额以「分」为 Long 存储。 */
    val isBalance: Boolean get() = unit == 8 || unit == 9

    val label: String
        get() = when (unit) {
            3 -> if (number > 0) "$number 小时窗口" else "5 小时窗口"
            6 -> "每周窗口"
            8 -> "余额"
            9 -> "赠送余额"
            else -> "窗口 $unit"
        }

    /** 剩余百分比（0-100，四舍五入）。接口的 percentage 是“已用”百分比。 */
    val remainingPercent: Int
        get() = (100.0 - percentage).coerceIn(0.0, 100.0).roundToInt()

    val remainingFraction: Float
        get() = ((100.0 - percentage).coerceIn(0.0, 100.0) / 100.0).toFloat()

    fun toJson(): JSONObject = JSONObject()
        .put("type", type)
        .put("unit", unit)
        .put("number", number)
        .put("usage", usage)
        .put("used", used)
        .put("remaining", remaining)
        .put("percentage", percentage)
        .put("resetAt", resetAt)

    companion object {
        fun fromJson(o: JSONObject): QuotaWindow = QuotaWindow(
            type = o.optString("type", "CREDIT_LIMIT"),
            unit = o.optInt("unit", 0),
            number = o.optInt("number", 0),
            usage = o.optLong("usage", 0L),
            used = o.optLong("used", 0L),
            remaining = o.optLong("remaining", 0L),
            percentage = o.optDouble("percentage", 0.0),
            resetAt = o.optLong("resetAt", 0L),
        )
    }
}

/** 一次成功拉取得到的完整快照（缓存到 SharedPreferences）。 */
data class QuotaSnapshot(
    val level: String,
    val windows: List<QuotaWindow>,
    val fetchedAt: Long,
) {
    val hourly: QuotaWindow? get() = windows.firstOrNull { it.unit == 3 }
    val weekly: QuotaWindow? get() = windows.firstOrNull { it.unit == 6 }
    val primary: QuotaWindow? get() = hourly ?: windows.minByOrNull { it.resetAt }

    /** v10：余额型来源（DeepSeek）的主/副指标窗口。 */
    val isBalanceSource: Boolean get() = windows.any { it.unit == 8 }
    val balance: QuotaWindow? get() = windows.firstOrNull { it.unit == 8 }
    val granted: QuotaWindow? get() = windows.firstOrNull { it.unit == 9 }

    fun toJson(): JSONObject {
        val arr = JSONArray()
        windows.forEach { arr.put(it.toJson()) }
        return JSONObject()
            .put("level", level)
            .put("windows", arr)
            .put("fetchedAt", fetchedAt)
    }

    companion object {
        fun fromJson(o: JSONObject): QuotaSnapshot {
            val arr = o.optJSONArray("windows") ?: JSONArray()
            val ws = ArrayList<QuotaWindow>(arr.length())
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { ws.add(QuotaWindow.fromJson(it)) }
            }
            return QuotaSnapshot(o.optString("level", ""), ws, o.optLong("fetchedAt", 0L))
        }
    }
}

/** 接口/解析错误，kind 用于 UI 和重试逻辑。 */
class QuotaError(val kind: String, message: String) : Exception(message)

/**
 * 对接口响应的容错解析：
 *  - 外层可能是 {code,msg,success,data:{level,limits:[]}}，也可能直接有 limits；
 *  - 字段可能是 camelCase 或 snake_case；
 *  - nextResetTime 可能是秒或毫秒（< 1e12 视为秒）；
 *  - 只取 CREDIT_LIMIT 类型的窗口，其余类型忽略（不报错）。
 */
object QuotaParser {
    fun parse(body: String, now: Long = System.currentTimeMillis()): QuotaSnapshot {
        val root: JSONObject = try {
            JSONObject(body)
        } catch (e: Exception) {
            throw QuotaError("PARSE", "响应不是有效 JSON")
        }
        val success = if (root.has("success")) root.optBoolean("success", true) else true
        val code = root.optInt("code", 200)
        if (!success || (code != 0 && code != 200)) {
            val msg = root.optString("msg", "").ifBlank { "接口返回错误（code=$code）" }
            val kind = if (code == 401 || code == 403 || msg.contains("令牌") || msg.contains("验证")) "AUTH" else "API"
            throw QuotaError(kind, if (kind == "AUTH") "Key 失效：$msg" else msg)
        }

        val data = root.optJSONObject("data") ?: root
        val arr = data.optJSONArray("limits") ?: root.optJSONArray("limits")
            ?: throw QuotaError("PARSE", "响应中缺少 limits")

        val windows = ArrayList<QuotaWindow>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val type = o.strAny("type") ?: ""
            if (type.isNotEmpty() && !type.contains("CREDIT", ignoreCase = true)) continue

            val unit = o.intAny("unit", "unit_type", "unitType") ?: -1
            val number = o.intAny("number", "count") ?: 0
            val usage = o.longAny("usage", "total", "limit", "quota") ?: 0L
            val used = o.longAny("currentValue", "current_value", "used", "usedValue") ?: 0L
            var remaining = o.longAny("remaining", "left", "remain") ?: -1L
            if (remaining < 0) remaining = maxOf(0L, usage - used)
            var pct = o.doubleAny("percentage", "percent", "usedPercent", "used_percentage")
            if (pct == null) pct = if (usage > 0) used * 100.0 / usage else 0.0
            var reset = o.longAny("nextResetTime", "next_reset_time", "resetTime", "resetAt", "resetsAt") ?: 0L
            if (reset in 1..999_999_999_999L) reset *= 1000L

            windows.add(QuotaWindow(type, unit, number, usage, used, remaining, pct, reset))
        }
        if (windows.isEmpty()) throw QuotaError("PARSE", "响应中没有 CREDIT_LIMIT 窗口")

        windows.sortWith(
            compareBy<QuotaWindow> { when (it.unit) { 3 -> 0; 6 -> 1; else -> 2 } }
                .thenBy { it.resetAt }
        )
        return QuotaSnapshot(data.optString("level", ""), windows, now)
    }
}

// ---- JSON 字段容错读取 ----

internal fun JSONObject.strAny(vararg names: String): String? {
    for (n in names) if (has(n) && !isNull(n)) return optString(n)
    return null
}

internal fun JSONObject.intAny(vararg names: String): Int? {
    for (n in names) {
        if (!has(n) || isNull(n)) continue
        val v = opt(n)
        when (v) {
            is Number -> return v.toInt()
            is String -> v.toIntOrNull()?.let { return it }
        }
    }
    return null
}

internal fun JSONObject.longAny(vararg names: String): Long? {
    for (n in names) {
        if (!has(n) || isNull(n)) continue
        val v = opt(n)
        when (v) {
            is Number -> return v.toLong()
            is String -> v.toLongOrNull()?.let { return it }
        }
    }
    return null
}

internal fun JSONObject.doubleAny(vararg names: String): Double? {
    for (n in names) {
        if (!has(n) || isNull(n)) continue
        val v = opt(n)
        when (v) {
            is Number -> return v.toDouble()
            is String -> v.toDoubleOrNull()?.let { return it }
        }
    }
    return null
}

/**
 * DeepSeek 开放平台余额解析（v10）。
 *
 * 接口：GET https://api.deepseek.com/user/balance（Bearer API Key）
 * 响应：{"is_available":true,"balance_infos":[{"currency":"CNY",
 *        "total_balance":"110.03","granted_balance":"10.03","topped_up_balance":"100.00"}]}
 *
 * 余额没有天然的「窗口/重置」，展示口径：
 *  - 参考线（QuotaStore.balanceBaselineCents，默认 ¥100）当作窗口总量 usage；
 *  - 已用 used = 参考线 − 当前余额（下限 0）；
 *  - 剩余百分比 = 余额 / 参考线，沿用现有低余量预警与配色逻辑；
 *  - 主指标 unit=8 账户余额，副指标 unit=9 赠送余额，金额以「分」存储。
 */
object DeepSeekParser {
    fun parse(body: String, baselineCents: Long, now: Long = System.currentTimeMillis()): QuotaSnapshot {
        val root: JSONObject = try {
            JSONObject(body)
        } catch (e: Exception) {
            throw QuotaError("PARSE", "响应不是有效 JSON")
        }
        root.optJSONObject("error")?.let { err ->
            val msg = err.optString("message", "").ifBlank { "无效的 API Key" }
            throw QuotaError("AUTH", "Key 失效：$msg")
        }
        val arr = root.optJSONArray("balance_infos")
            ?: throw QuotaError("PARSE", "响应中缺少 balance_infos")
        var info: JSONObject? = null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.strAny("currency")?.equals("CNY", ignoreCase = true) == true) {
                info = o
                break
            }
            if (info == null) info = o
        }
        info ?: throw QuotaError("PARSE", "balance_infos 为空")

        val baseline = baselineCents.coerceAtLeast(100L)
        fun balanceWindow(unit: Int, cents: Long): QuotaWindow {
            val used = (baseline - cents).coerceAtLeast(0L)
            val pct = used * 100.0 / baseline
            return QuotaWindow("DEEPSEEK_BALANCE", unit, 0, baseline, used, cents, pct, 0L)
        }
        val windows = listOf(
            balanceWindow(8, toCents(info.strAny("total_balance"))),
            balanceWindow(9, toCents(info.strAny("granted_balance"))),
        )
        val level = if (root.optBoolean("is_available", true)) "DeepSeek" else "DeepSeek·已停用"
        return QuotaSnapshot(level, windows, now)
    }

    private fun toCents(text: String?): Long {
        val v = text?.trim()?.toDoubleOrNull() ?: 0.0
        return Math.round(v * 100.0)
    }
}

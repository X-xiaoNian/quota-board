package com.glmquota.widget.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class FocusPhase {
    IDLE,
    FOCUS,
    BREAK,
}

enum class AmbientSound(
    val id: String,
    val label: String,
    val subtitle: String,
) {
    OFF("off", "静音", "安静陪跑"),
    RAIN("rain", "细雨", "柔和雨声"),
    SERVER("server", "机房", "低频风噪"),
    STREAM("stream", "溪流", "缓慢水流");

    companion object {
        fun fromId(id: String?): AmbientSound = entries.firstOrNull { it.id == id } ?: OFF
    }
}

data class FocusDayStat(
    val dayKey: String,
    val label: String,
    val minutes: Int,
)

data class FocusState(
    val phase: FocusPhase = FocusPhase.IDLE,
    val running: Boolean = false,
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5,
    val totalMs: Long = 25 * 60_000L,
    val pausedRemainingMs: Long = 25 * 60_000L,
    val endAtMs: Long = 0L,
    val taskTag: String = "写代码",
    val sound: AmbientSound = AmbientSound.OFF,
    val todayKey: String = "",
    val todaySessions: Int = 0,
    val todayMinutes: Int = 0,
    val streakDays: Int = 0,
    val lastCompletedAt: Long = 0L,
    val lastCompletedFocusMinutes: Int = 0,
    val history7d: List<FocusDayStat> = emptyList(),
)

/**
 * 番茄专注钟纯逻辑与时间计算（零 Android 依赖，便于全量单元测试）。
 */
object FocusMath {

    const val MIN_MS = 60_000L
    const val DAY_MS = 86_400_000L

    val DEFAULT_TAGS = listOf("写代码", "调试排错", "读文档", "深度思考", "折腾服务器")
    val FOCUS_PRESETS = listOf(15, 25, 45, 60)
    val BREAK_PRESETS = listOf(5, 10, 15)

    fun dayKeyOf(epochMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMs))

    fun shortDayLabel(dayKey: String, todayKey: String): String {
        if (dayKey == todayKey) return "今"
        return runCatching {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dayKey) ?: return@runCatching dayKey.takeLast(2)
            val cal = Calendar.getInstance().apply { time = d }
            when (cal.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> "一"
                Calendar.TUESDAY -> "二"
                Calendar.WEDNESDAY -> "三"
                Calendar.THURSDAY -> "四"
                Calendar.FRIDAY -> "五"
                Calendar.SATURDAY -> "六"
                Calendar.SUNDAY -> "日"
                else -> dayKey.takeLast(2)
            }
        }.getOrElse { dayKey.takeLast(2) }
    }

    /** 当前剩余毫秒数。运行态按真实系统时间戳计算，避免后台掉帧误差。 */
    fun remainingMs(state: FocusState, nowMs: Long): Long {
        if (state.phase == FocusPhase.IDLE) return state.focusMinutes * MIN_MS
        return if (state.running && state.endAtMs > 0L) {
            (state.endAtMs - nowMs).coerceAtLeast(0L)
        } else {
            state.pausedRemainingMs.coerceAtLeast(0L)
        }
    }

    /** 液面水位比例（1.0 满杯 → 0.0 排空，呼应液态沙漏视觉）。 */
    fun liquidLevel(state: FocusState, nowMs: Long): Float {
        if (state.phase == FocusPhase.IDLE) return 0.78f
        val total = state.totalMs.coerceAtLeast(1L)
        val remain = remainingMs(state, nowMs)
        return (remain.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    /** 格式化倒计时（MM:SS）。 */
    fun formatClock(ms: Long): String {
        val totalSec = ((ms.coerceAtLeast(0L) + 999L) / 1000L).toInt()
        val m = totalSec / 60
        val s = totalSec % 60
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    /** 计算以 todayKey 结尾（含昨天宽容）的连续专注天数。 */
    fun computeStreak(dayMinutes: Map<String, Int>, nowMs: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val today = dayKeyOf(cal.timeInMillis)
        var streak = 0
        if ((dayMinutes[today] ?: 0) > 0) {
            streak = 1
            cal.add(Calendar.DAY_OF_YEAR, -1)
        } else {
            // 今天还没开始，看昨天是否延续着连胜
            cal.add(Calendar.DAY_OF_YEAR, -1)
            if ((dayMinutes[dayKeyOf(cal.timeInMillis)] ?: 0) <= 0) return 0
        }
        while (true) {
            val k = dayKeyOf(cal.timeInMillis)
            if ((dayMinutes[k] ?: 0) > 0) {
                streak++
                cal.add(Calendar.DAY_OF_YEAR, -1)
            } else {
                break
            }
        }
        return streak
    }

    /** 生成近 7 天（含今天）柱状统计。 */
    fun buildHistory7d(dayMinutes: Map<String, Int>, nowMs: Long): List<FocusDayStat> {
        val todayKey = dayKeyOf(nowMs)
        val list = ArrayList<FocusDayStat>(7)
        for (offset in 6 downTo 0) {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                add(Calendar.DAY_OF_YEAR, -offset)
            }
            val key = dayKeyOf(cal.timeInMillis)
            list += FocusDayStat(
                dayKey = key,
                label = shortDayLabel(key, todayKey),
                minutes = (dayMinutes[key] ?: 0).coerceAtLeast(0),
            )
        }
        return list
    }

    /**
     * 检查运行中的阶段是否已到点。
     * 返回 `(新状态, 是否刚完成一段专注)`，调用方据此触发提示音与历史累加。
     */
    fun advanceIfFinished(
        state: FocusState,
        nowMs: Long,
    ): Pair<FocusState, Boolean> {
        if (!state.running || state.endAtMs <= 0L || nowMs < state.endAtMs) {
            return state to false
        }
        return when (state.phase) {
            FocusPhase.FOCUS -> {
                val gainedMin = ((state.totalMs / MIN_MS).toInt()).coerceAtLeast(1)
                val todayKey = dayKeyOf(nowMs)
                val sameDay = state.todayKey == todayKey
                val nextBreakMs = state.breakMinutes * MIN_MS
                val nextState = state.copy(
                    phase = FocusPhase.BREAK,
                    running = false,
                    totalMs = nextBreakMs,
                    pausedRemainingMs = nextBreakMs,
                    endAtMs = 0L,
                    todayKey = todayKey,
                    todaySessions = (if (sameDay) state.todaySessions else 0) + 1,
                    todayMinutes = (if (sameDay) state.todayMinutes else 0) + gainedMin,
                    lastCompletedAt = nowMs,
                    lastCompletedFocusMinutes = gainedMin,
                )
                nextState to true
            }
            FocusPhase.BREAK -> {
                val focusMs = state.focusMinutes * MIN_MS
                state.copy(
                    phase = FocusPhase.IDLE,
                    running = false,
                    totalMs = focusMs,
                    pausedRemainingMs = focusMs,
                    endAtMs = 0L,
                ) to false
            }
            FocusPhase.IDLE -> state.copy(running = false, endAtMs = 0L) to false
        }
    }

    /** 给当前阶段延长 deltaMin 分钟（支持专注或休息中临时加时）。 */
    fun extend(state: FocusState, deltaMin: Int, nowMs: Long): FocusState {
        if (state.phase == FocusPhase.IDLE || deltaMin <= 0) return state
        val deltaMs = deltaMin * MIN_MS
        val maxMs = 120 * MIN_MS
        val newTotal = (state.totalMs + deltaMs).coerceAtMost(maxMs)
        return if (state.running && state.endAtMs > 0L) {
            val curRemain = (state.endAtMs - nowMs).coerceAtLeast(0L)
            val newRemain = (curRemain + deltaMs).coerceAtMost(maxMs)
            state.copy(totalMs = newTotal, endAtMs = nowMs + newRemain, pausedRemainingMs = newRemain)
        } else {
            val newRemain = (state.pausedRemainingMs + deltaMs).coerceAtMost(maxMs)
            state.copy(totalMs = newTotal, pausedRemainingMs = newRemain)
        }
    }
}

/**
 * 全局专注钟状态仓库（SharedPreferences 持久化 + StateFlow 共享）：
 * 首页「专注」Tab 与横屏「StandBy 赛博副屏」共享同一份状态，切页与进出副屏无缝同步。
 */
object FocusStore {

    private const val PREFS_NAME = "qb_focus_prefs"
    private const val KEY_PHASE = "phase"
    private const val KEY_RUNNING = "running"
    private const val KEY_FOCUS_MIN = "focus_min"
    private const val KEY_BREAK_MIN = "break_min"
    private const val KEY_TOTAL_MS = "total_ms"
    private const val KEY_PAUSED_REMAIN_MS = "paused_remain_ms"
    private const val KEY_END_AT_MS = "end_at_ms"
    private const val KEY_TASK_TAG = "task_tag"
    private const val KEY_SOUND = "sound"
    private const val KEY_TODAY_KEY = "today_key"
    private const val KEY_TODAY_SESSIONS = "today_sessions"
    private const val KEY_TODAY_MINUTES = "today_minutes"
    private const val KEY_HISTORY_JSON = "history_json"
    private const val KEY_LAST_DONE_AT = "last_done_at"
    private const val KEY_LAST_DONE_MIN = "last_done_min"

    private val _state = MutableStateFlow(FocusState())
    val state: StateFlow<FocusState> = _state.asStateFlow()

    @Volatile
    private var loaded = false

    @Synchronized
    fun ensureLoaded(context: Context, nowMs: Long = System.currentTimeMillis()): FocusState {
        if (!loaded) {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val focusMin = sp.getInt(KEY_FOCUS_MIN, 25).coerceIn(5, 90)
            val breakMin = sp.getInt(KEY_BREAK_MIN, 5).coerceIn(1, 30)
            val phase = runCatching {
                FocusPhase.valueOf(sp.getString(KEY_PHASE, FocusPhase.IDLE.name) ?: FocusPhase.IDLE.name)
            }.getOrDefault(FocusPhase.IDLE)
            val running = sp.getBoolean(KEY_RUNNING, false)
            val totalMs = sp.getLong(KEY_TOTAL_MS, focusMin * FocusMath.MIN_MS).coerceAtLeast(FocusMath.MIN_MS)
            val pausedRemain = sp.getLong(KEY_PAUSED_REMAIN_MS, totalMs).coerceAtLeast(0L)
            val endAt = sp.getLong(KEY_END_AT_MS, 0L)
            val tag = sp.getString(KEY_TASK_TAG, "写代码")?.ifBlank { "写代码" } ?: "写代码"
            val sound = AmbientSound.fromId(sp.getString(KEY_SOUND, AmbientSound.OFF.id))
            val todayKey = FocusMath.dayKeyOf(nowMs)
            val savedDayKey = sp.getString(KEY_TODAY_KEY, "") ?: ""
            val sameDay = savedDayKey == todayKey
            val dayMap = parseHistory(sp.getString(KEY_HISTORY_JSON, "{}") ?: "{}")
            val todayMin = if (sameDay) sp.getInt(KEY_TODAY_MINUTES, dayMap[todayKey] ?: 0) else (dayMap[todayKey] ?: 0)
            val todaySess = if (sameDay) sp.getInt(KEY_TODAY_SESSIONS, 0) else 0

            val initial = FocusState(
                phase = phase,
                running = running,
                focusMinutes = focusMin,
                breakMinutes = breakMin,
                totalMs = totalMs,
                pausedRemainingMs = pausedRemain,
                endAtMs = endAt,
                taskTag = tag,
                sound = sound,
                todayKey = todayKey,
                todaySessions = todaySess,
                todayMinutes = todayMin,
                streakDays = FocusMath.computeStreak(dayMap, nowMs),
                lastCompletedAt = sp.getLong(KEY_LAST_DONE_AT, 0L),
                lastCompletedFocusMinutes = sp.getInt(KEY_LAST_DONE_MIN, 0),
                history7d = FocusMath.buildHistory7d(dayMap, nowMs),
            )
            _state.value = initial
            loaded = true
            syncTick(context, nowMs)
        }
        return _state.value
    }

    /** 定时滴答调用：若倒计时到点则自动结算并持久化，返回是否刚完成一段专注。 */
    @Synchronized
    fun syncTick(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!loaded) ensureLoaded(context, nowMs)
        val cur = _state.value
        val todayKey = FocusMath.dayKeyOf(nowMs)
        if (cur.todayKey != todayKey && !cur.running) {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val map = parseHistory(sp.getString(KEY_HISTORY_JSON, "{}") ?: "{}")
            val rolled = cur.copy(
                todayKey = todayKey,
                todaySessions = 0,
                todayMinutes = map[todayKey] ?: 0,
                streakDays = FocusMath.computeStreak(map, nowMs),
                history7d = FocusMath.buildHistory7d(map, nowMs),
            )
            persist(context, rolled, map)
            return false
        }
        val (advanced, completedFocus) = FocusMath.advanceIfFinished(cur, nowMs)
        if (advanced != cur) {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val map = parseHistory(sp.getString(KEY_HISTORY_JSON, "{}") ?: "{}").toMutableMap()
            if (completedFocus) {
                map[advanced.todayKey] = advanced.todayMinutes
                trimHistory(map)
            }
            val enriched = advanced.copy(
                streakDays = FocusMath.computeStreak(map, nowMs),
                history7d = FocusMath.buildHistory7d(map, nowMs),
            )
            persist(context, enriched, map)
        }
        return completedFocus
    }

    @Synchronized
    fun toggleStartPause(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val cur = ensureLoaded(context, nowMs)
        val next = when {
            cur.phase == FocusPhase.IDLE -> {
                val total = cur.focusMinutes * FocusMath.MIN_MS
                cur.copy(
                    phase = FocusPhase.FOCUS,
                    running = true,
                    totalMs = total,
                    pausedRemainingMs = total,
                    endAtMs = nowMs + total,
                )
            }
            cur.running -> {
                val remain = FocusMath.remainingMs(cur, nowMs).coerceAtLeast(1000L)
                cur.copy(
                    running = false,
                    pausedRemainingMs = remain,
                    endAtMs = 0L,
                )
            }
            else -> {
                val remain = cur.pausedRemainingMs.coerceAtLeast(1000L)
                cur.copy(
                    running = true,
                    endAtMs = nowMs + remain,
                )
            }
        }
        persist(context, next)
    }

    @Synchronized
    fun reset(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val cur = ensureLoaded(context, nowMs)
        val total = cur.focusMinutes * FocusMath.MIN_MS
        val next = cur.copy(
            phase = FocusPhase.IDLE,
            running = false,
            totalMs = total,
            pausedRemainingMs = total,
            endAtMs = 0L,
        )
        persist(context, next)
    }

    @Synchronized
    fun extendMinutes(context: Context, deltaMin: Int = 5, nowMs: Long = System.currentTimeMillis()) {
        val cur = ensureLoaded(context, nowMs)
        val next = FocusMath.extend(cur, deltaMin, nowMs)
        if (next != cur) persist(context, next)
    }

    @Synchronized
    fun startBreak(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val cur = ensureLoaded(context, nowMs)
        val breakMs = cur.breakMinutes * FocusMath.MIN_MS
        val next = cur.copy(
            phase = FocusPhase.BREAK,
            running = true,
            totalMs = breakMs,
            pausedRemainingMs = breakMs,
            endAtMs = nowMs + breakMs,
        )
        persist(context, next)
    }

    @Synchronized
    fun skipPhase(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val cur = ensureLoaded(context, nowMs)
        val next = when (cur.phase) {
            FocusPhase.FOCUS -> {
                val breakMs = cur.breakMinutes * FocusMath.MIN_MS
                cur.copy(
                    phase = FocusPhase.BREAK,
                    running = false,
                    totalMs = breakMs,
                    pausedRemainingMs = breakMs,
                    endAtMs = 0L,
                )
            }
            FocusPhase.BREAK, FocusPhase.IDLE -> {
                val focusMs = cur.focusMinutes * FocusMath.MIN_MS
                cur.copy(
                    phase = FocusPhase.IDLE,
                    running = false,
                    totalMs = focusMs,
                    pausedRemainingMs = focusMs,
                    endAtMs = 0L,
                )
            }
        }
        persist(context, next)
    }

    @Synchronized
    fun setFocusMinutes(context: Context, minutes: Int, nowMs: Long = System.currentTimeMillis()) {
        val clamped = minutes.coerceIn(5, 90)
        val cur = ensureLoaded(context, nowMs)
        val next = if (cur.phase == FocusPhase.IDLE) {
            val ms = clamped * FocusMath.MIN_MS
            cur.copy(focusMinutes = clamped, totalMs = ms, pausedRemainingMs = ms)
        } else {
            cur.copy(focusMinutes = clamped)
        }
        persist(context, next)
    }

    @Synchronized
    fun setBreakMinutes(context: Context, minutes: Int, nowMs: Long = System.currentTimeMillis()) {
        val clamped = minutes.coerceIn(1, 30)
        val cur = ensureLoaded(context, nowMs)
        val next = if (cur.phase == FocusPhase.BREAK && !cur.running) {
            val ms = clamped * FocusMath.MIN_MS
            cur.copy(breakMinutes = clamped, totalMs = ms, pausedRemainingMs = ms)
        } else {
            cur.copy(breakMinutes = clamped)
        }
        persist(context, next)
    }

    @Synchronized
    fun setTaskTag(context: Context, tag: String) {
        val clean = tag.trim().ifBlank { "写代码" }
        val cur = ensureLoaded(context)
        if (cur.taskTag != clean) {
            persist(context, cur.copy(taskTag = clean))
        }
    }

    @Synchronized
    fun setAmbientSound(context: Context, sound: AmbientSound) {
        val cur = ensureLoaded(context)
        if (cur.sound != sound) {
            persist(context, cur.copy(sound = sound))
        }
    }

    private fun persist(
        context: Context,
        state: FocusState,
        updatedHistory: Map<String, Int>? = null,
    ) {
        _state.value = state
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = sp.edit()
            .putString(KEY_PHASE, state.phase.name)
            .putBoolean(KEY_RUNNING, state.running)
            .putInt(KEY_FOCUS_MIN, state.focusMinutes)
            .putInt(KEY_BREAK_MIN, state.breakMinutes)
            .putLong(KEY_TOTAL_MS, state.totalMs)
            .putLong(KEY_PAUSED_REMAIN_MS, state.pausedRemainingMs)
            .putLong(KEY_END_AT_MS, state.endAtMs)
            .putString(KEY_TASK_TAG, state.taskTag)
            .putString(KEY_SOUND, state.sound.id)
            .putString(KEY_TODAY_KEY, state.todayKey)
            .putInt(KEY_TODAY_SESSIONS, state.todaySessions)
            .putInt(KEY_TODAY_MINUTES, state.todayMinutes)
            .putLong(KEY_LAST_DONE_AT, state.lastCompletedAt)
            .putInt(KEY_LAST_DONE_MIN, state.lastCompletedFocusMinutes)
        if (updatedHistory != null) {
            val obj = JSONObject()
            updatedHistory.forEach { (k, v) -> obj.put(k, v) }
            editor.putString(KEY_HISTORY_JSON, obj.toString())
        }
        editor.apply()
    }

    private fun parseHistory(raw: String): Map<String, Int> {
        val map = LinkedHashMap<String, Int>()
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optInt(k, 0)
                if (v > 0) map[k] = v
            }
        }
        return map
    }

    private fun trimHistory(map: MutableMap<String, Int>) {
        if (map.size <= 35) return
        val keep = map.keys.sortedDescending().take(35).toSet()
        map.keys.retainAll(keep)
    }
}

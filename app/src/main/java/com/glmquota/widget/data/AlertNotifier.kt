package com.glmquota.widget.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.glmquota.widget.MonitorDetailActivity
import com.glmquota.widget.QuotaFormat
import com.glmquota.widget.R
import com.glmquota.widget.WidgetPrefs
import com.glmquota.widget.adapter.SourceCategory
import com.glmquota.widget.adapter.SourceRegistry
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 刷新后的预警通知（M3）：阈值跨越 / 燃尽预警 / 额度偏低 / 刷新失败。
 * 受设置页总开关、单实例静音与免打扰控制；同类通知按 NotifierPolicy 冷却。
 */
object AlertNotifier {
    private const val CHANNEL = "quota_alert"
    private const val PREFS = "glm_notify"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "额度预警", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "余额跨越预警线、额度偏低、即将耗尽或刷新失败时提醒"
            },
        )
    }

    private fun cdKey(id: String, kind: String) = "cd_${id}_$kind"

    private fun shouldSuppress(context: Context, inst: MonitorInstanceEntity, now: Long): Boolean {
        if (!WidgetPrefs.alertsEnabled(context)) return true
        if (WidgetPrefs.isMonitorMuted(context, inst.id)) return true
        if (WidgetPrefs.quietHoursEnabled(context) && NotifierPolicy.isQuietHour(now)) return true
        return false
    }

    /** 成功刷新后评估：阈值跨越 + 燃尽 + 额度窗口偏低。在刷新线程调用。 */
    fun evaluate(
        context: Context,
        inst: MonitorInstanceEntity,
        prevSnap: MonitorSnapshotEntity?,
        metrics: List<MonitorMetric>,
    ) {
        val now = System.currentTimeMillis()
        if (shouldSuppress(context, inst, now)) return
        ensureChannel(context)
        val primary = MonitorMetric.primaryOf(metrics) ?: return
        if (primary.type == MetricType.USAGE_PERCENT) {
            evaluateLoad(context, inst, prevSnap, metrics, now)
            return
        }
        if (primary.type == MetricType.DURATION && primary.unit == "天") {
            evaluateExpiry(context, inst, prevSnap, metrics, primary, now)
            return
        }
        if (primary.type == MetricType.PERCENTAGE ||
            (primary.type == MetricType.COUNT && primary.remainingPercent != null)
        ) {
            evaluateQuota(context, inst, prevSnap, metrics, primary, now)
            return
        }
        if (primary.type != MetricType.AMOUNT) return
        val thr = inst.lowThreshold.toDouble()
        val oldState = prevSnap?.primary()
            ?.takeIf { it.type == MetricType.AMOUNT }
            ?.let { NotifierPolicy.balanceState(it.currentValue, thr) }
        val newState = NotifierPolicy.balanceState(primary.currentValue, thr)

        if (NotifierPolicy.worsened(oldState, newState)) {
            when (newState) {
                "error" -> post(
                    context, inst, "level", NotifierPolicy.COOL_LEVEL_MS, now,
                    "${inst.name}：余额不足",
                    "当前余额 ${QuotaFormat.moneyUnit(primary.unit, primary.currentValue)} 为负数，请尽快充值恢复服务。",
                )
                "warn" -> post(
                    context, inst, "level", NotifierPolicy.COOL_LEVEL_MS, now,
                    "${inst.name}：余额低于预警线",
                    "当前余额 ${QuotaFormat.moneyUnit(primary.unit, primary.currentValue)}，" +
                        "预警线 ${QuotaFormat.moneyUnit(primary.unit, thr)}，建议尽快补充。",
                )
            }
        }
        // 燃尽预警：≤3 天时提醒（error 态已由跨越通知覆盖紧迫性，不再叠加）
        if (newState != "error") {
            val samples = MonitorRepository.trendOf(context, inst.id, now - TrendMath.DAY_MS * 7)
                .mapNotNull { e -> e.value?.let { TrendMath.Sample(e.time, it) } }
            val left = TrendMath.burn(samples, now, TimeZone.getDefault())
                .daysLeft(primary.currentValue, thr)
            if (left != null && left <= 3.0) {
                post(
                    context, inst, "burn", NotifierPolicy.COOL_BURN_MS, now,
                    "${inst.name}：${TrendMath.daysLabel(left)}后触及预警线",
                    "按近 7 天日均消耗，剩余 ${QuotaFormat.moneyUnit(primary.unit, primary.currentValue)} " +
                        "只够 ${TrendMath.daysLabel(left)}，建议规划充值。",
                )
            }
        }
    }

    /**
     * 负载型反向预警（Phase 1 服务器监控）：同时评估内存与最高占用磁盘，超过阈值报警。
     * 状态判定用 [NotifierPolicy.loadState]：跨级才通知，内存与磁盘各自独立冷却。
     */
    private fun evaluateLoad(
        context: Context,
        inst: MonitorInstanceEntity,
        prevSnap: MonitorSnapshotEntity?,
        metrics: List<MonitorMetric>,
        now: Long,
    ) {
        val thr = inst.lowThreshold.toDouble()
        val prevMetrics = prevSnap?.metrics().orEmpty()

        fun checkOne(cur: MonitorMetric, prev: MonitorMetric?, coolKind: String) {
            val usage = cur.remainingPercent ?: cur.currentValue
            val oldState = prev
                ?.takeIf { it.type == MetricType.USAGE_PERCENT }
                ?.let { NotifierPolicy.loadState(it.remainingPercent ?: it.currentValue, thr) }
            val newState = NotifierPolicy.loadState(usage, thr)
            if (!NotifierPolicy.worsened(oldState, newState)) return
            val pctText = "${usage.roundToInt()}%"
            val errLine = maxOf(thr.coerceIn(1.0, 95.0) + 10.0, 90.0).coerceAtMost(95.0).roundToInt()
            when (newState) {
                "error" -> post(
                    context, inst, coolKind, NotifierPolicy.COOL_LEVEL_MS, now,
                    "${inst.name}：${cur.label}过高",
                    "当前${cur.label} $pctText（≥$errLine%），请登录服务器排查占用来源。",
                )
                "warn" -> post(
                    context, inst, coolKind, NotifierPolicy.COOL_LEVEL_MS, now,
                    "${inst.name}：${cur.label}超过预警线",
                    "当前${cur.label} $pctText，已越过预警线 ${thr.roundToInt()}%，建议留意。",
                )
            }
        }

        // 1. 主指标（内存）
        MonitorMetric.primaryOf(metrics)?.takeIf { it.type == MetricType.USAGE_PERCENT }?.let { mem ->
            val prevMem = prevMetrics.firstOrNull { it.id == mem.id } ?: prevSnap?.primary()
            checkOne(mem, prevMem, "load_mem")
        }
        // 2. 磁盘（取占用最高的挂载点）
        val worstDisk = metrics
            .filter { it.type == MetricType.USAGE_PERCENT && it.id.startsWith("disk_") }
            .maxByOrNull { it.remainingPercent ?: it.currentValue }
        if (worstDisk != null) {
            val prevDisk = prevMetrics.firstOrNull { it.id == worstDisk.id }
            checkOne(worstDisk, prevDisk, "load_disk")
        }
    }

    /**
     * 额度型跨阈值预警：独立评估主窗口（通常 5h）与周窗口（如有），各自冷却。
     * 仅在从正常跨入低于预警线，或从低于预警线跨入已耗尽（≤0%）时通知。
     */
    private fun evaluateQuota(
        context: Context,
        inst: MonitorInstanceEntity,
        prevSnap: MonitorSnapshotEntity?,
        metrics: List<MonitorMetric>,
        primary: MonitorMetric,
        now: Long,
    ) {
        val thr = inst.lowThreshold.toDouble()
        val prevMetrics = prevSnap?.metrics().orEmpty()

        fun checkWindow(cur: MonitorMetric, prev: MonitorMetric?, coolKind: String) {
            val pct = cur.remainingPercent ?: return
            val prevPct = prev?.remainingPercent
            val oldState = prevPct?.let { NotifierPolicy.quotaState(it, thr) }
            val newState = NotifierPolicy.quotaState(pct, thr)
            if (!NotifierPolicy.worsened(oldState, newState)) return
            val label = cur.label.ifBlank { "当前额度" }
            val resetHint = if (cur.resetAt > now) {
                val left = QuotaFormat.resetText(cur.resetAt, now)
                if (left.isNotBlank()) "，预计 $left" else ""
            } else ""
            when (newState) {
                "error" -> post(
                    context, inst, coolKind, NotifierPolicy.COOL_LEVEL_MS, now,
                    "${inst.name}：${label}已耗尽",
                    "当前${label}剩余 0%${resetHint}，请留意限流或切换备用账号。",
                )
                "warn" -> post(
                    context, inst, coolKind, NotifierPolicy.COOL_LEVEL_MS, now,
                    "${inst.name}：${label}余量偏低",
                    "当前${label}仅剩 ${pct.roundToInt()}%（低于预警线 ${thr.roundToInt()}%）${resetHint}。",
                )
            }
        }

        val prevPrimary = prevMetrics.firstOrNull { it.id == primary.id } ?: prevSnap?.primary()
        checkWindow(primary, prevPrimary, "quota_primary")

        val weekly = MonitorMetric.weeklyOf(metrics)
        if (weekly != null && weekly.id != primary.id && weekly.remainingPercent != null) {
            val prevWeekly = prevMetrics.firstOrNull { it.id == weekly.id }
                ?: MonitorMetric.weeklyOf(prevMetrics)
            checkWindow(weekly, prevWeekly, "quota_weekly")
        }
    }

    /** 刷新失败通知：AI 来源 NETWORK 静默；服务器节点 NETWORK = 离线提醒，且连续第 2 次失败才发（防单次抖动误报）。 */
    fun evaluateFail(
        context: Context,
        inst: MonitorInstanceEntity,
        prevPhase: Int,
        kind: String,
        message: String,
    ) {
        val isServer = SourceRegistry.byId(inst.sourceId)?.category == SourceCategory.SERVER_NODE
        if (!NotifierPolicy.shouldNotifyFailure(kind, serverNode = isServer)) return
        val now = System.currentTimeMillis()
        if (shouldSuppress(context, inst, now)) return
        ensureChannel(context)
        if (isServer) {
            if (prevPhase != MonitorStatusEntity.PHASE_FAIL) return
            post(
                context, inst, "fail", NotifierPolicy.COOL_FAIL_MS, now,
                "${inst.name}：节点离线",
                "连续 2 次连不上探针（${message.take(60)}），请检查服务器与 qb-agent 服务。",
            )
            return
        }
        if (prevPhase == MonitorStatusEntity.PHASE_FAIL) return
        post(context, inst, "fail", NotifierPolicy.COOL_FAIL_MS, now, "${inst.name}：刷新失败", message)
    }

    /**
     * 到期防反薅预警（Phase 2 云账户）：剩 30 → 7 → 3 → 1 天跨级提醒，
     * 降级立刻再响（同一档位 24h 冷却）。到期 ≤ 7 天且仍有运行实例时，
     * 文案明确提醒关机 / 释放防扣费。余量型 / 负载型逻辑不受影响。
     */
    private val tierOrder = listOf("ok", "d30", "d7", "d3", "d1")

    private fun tierWorsened(old: String?, new: String): Boolean {
        if (old == null) return true
        val oi = tierOrder.indexOf(old).takeIf { it >= 0 } ?: return false
        val ni = tierOrder.indexOf(new).takeIf { it >= 0 } ?: return false
        return ni > oi
    }

    private fun evaluateExpiry(
        context: Context,
        inst: MonitorInstanceEntity,
        prevSnap: MonitorSnapshotEntity?,
        metrics: List<MonitorMetric>,
        primary: MonitorMetric,
        now: Long,
    ) {
        val days = primary.currentValue
        val tier = NotifierPolicy.expiryTier(days)
        if (tier == "ok") return
        val oldTier = prevSnap?.primary()
            ?.takeIf { it.type == MetricType.DURATION && it.unit == "天" }
            ?.let { NotifierPolicy.expiryTier(it.currentValue) }
        if (!tierWorsened(oldTier, tier)) return
        val dateText = if (primary.resetAt > 0L) {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(primary.resetAt))
        } else ""
        val runningN = metrics
            .firstOrNull { it.id == "instances_second" && it.type == MetricType.STATUS }
            ?.currentValue ?: 0.0
        val guard = if (days <= 7.0 && runningN >= 1.0) {
            "当前仍有 ${runningN.toInt()} 台实例运行中，请及时关机 / 释放防扣费。"
        } else ""
        val text = buildString {
            append("赠金将于 ")
            append(TrendMath.daysLabel(days))
            append("后到期")
            if (dateText.isNotBlank()) append("（$dateText）")
            append("。")
            if (guard.isNotBlank()) append(guard)
        }
        post(
            context, inst, tier, NotifierPolicy.COOL_LEVEL_MS, now,
            "${inst.name}：赠金剩 ${days.roundToInt()} 天", text,
        )
    }

    private fun post(
        context: Context,
        inst: MonitorInstanceEntity,
        kind: String,
        coolMs: Long,
        now: Long,
        title: String,
        text: String,
    ) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = cdKey(inst.id, kind)
        if (!NotifierPolicy.cooledDown(p.getLong(key, 0L), now, coolMs)) return
        p.edit().putLong(key, now).apply()
        val notifId = ("${inst.id}_$kind").hashCode() and 0x7FFFFFFF
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            Intent(context, MonitorDetailActivity::class.java)
                .putExtra(MonitorDetailActivity.EXTRA_MONITOR_ID, inst.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(notifId, n)
        } catch (_: SecurityException) {
            // 未授予通知权限：静默跳过，不阻断刷新
        }
    }
}

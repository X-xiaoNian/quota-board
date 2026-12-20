package com.glmquota.widget

import android.content.Context

data class RefreshOutcome(val ok: Boolean, val message: String)

/** 拉取 → 保存快照 → 记录历史 → 刷新所有桌面小组件 的统一入口。 */
object QuotaRepository {
    fun refreshBlocking(context: Context, source: String): RefreshOutcome {
        val key = QuotaStore.apiKey(context)
        if (key.isBlank()) {
            QuotaStore.recordFailure(context, "未配置 API Key")
            return RefreshOutcome(false, "未配置 API Key")
        }
        RefreshFeedback.start(context)
        val result = QuotaApi.fetch(
            QuotaStore.sourceId(context),
            key,
            QuotaStore.host(context),
            QuotaStore.balanceBaselineCents(context),
        )
        return applyResult(context, result, source)
    }

    fun applyResult(context: Context, result: FetchResult, source: String): RefreshOutcome {
        val now = System.currentTimeMillis()
        return when (result) {
            is FetchResult.Success -> {
                QuotaStore.saveSnapshot(context, result.snapshot)
                result.snapshot.primary?.let { QuotaStore.addTrendPoint(context, it.remainingPercent, now) }
                QuotaStore.recordSuccess(context)
                val msg = "成功 · ${summary(result.snapshot)}"
                QuotaStore.addHistory(context, HistoryEntry(now, source, true, msg))
                RefreshFeedback.finish(context, true)
                RefreshOutcome(true, msg)
            }
            is FetchResult.Failure -> {
                QuotaStore.recordFailure(context, result.message)
                QuotaStore.addHistory(context, HistoryEntry(now, source, false, result.message))
                RefreshFeedback.finish(context, false)
                RefreshOutcome(false, result.message)
            }
        }
    }

    fun summary(snapshot: QuotaSnapshot): String {
        val p = snapshot.primary ?: return "无数据"
        return "${p.label} ${p.remainingPercent}%"
    }
}

/** 手动刷新的 60 秒最小间隔守卫，以及“刷新中”的视觉反馈。 */
object QuotaRefreshFlow {
    const val MIN_MANUAL_INTERVAL_MS = 60_000L

    fun cooldownRemaining(context: Context): Long {
        val last = QuotaStore.lastManualRefreshAt(context)
        if (last <= 0L) return 0L
        return (last + MIN_MANUAL_INTERVAL_MS - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    /**
     * 手动刷新（桌面刷新按钮 / Activity 的「立即刷新」共用）。
     * 60 秒内重复触发直接返回失败提示，不发请求。
     */
    fun manualRefresh(context: Context): RefreshOutcome {
        if (!QuotaStore.hasKey(context)) return RefreshOutcome(false, "请先配置 API Key")
        val remain = cooldownRemaining(context)
        if (remain > 0L) {
            val sec = ((remain + 999L) / 1000L)
            return RefreshOutcome(false, "刷新过于频繁，请 $sec 秒后再试")
        }
        QuotaStore.markManualRefresh(context)
        RefreshFeedback.start(context)
        return QuotaRepository.refreshBlocking(context, "手动")
    }
}

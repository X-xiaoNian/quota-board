package com.glmquota.widget

import android.content.Context

/**
 * 用量来源登记（v9）。
 *
 * 目前只接入智谱 GLM Coding Plan 一个来源；后续每接入一个来源，只需在
 * [QuotaSourceCatalog.all] 里追加一项，并在对应的数据/刷新层实现其 fetch。
 */
data class QuotaSource(
    val id: String,
    val displayName: String,
    val summary: String,
)

object QuotaSourceCatalog {
    const val GLM = "glm"

    /** 已接入的来源。 */
    val all: List<QuotaSource> = listOf(
        QuotaSource(
            id = GLM,
            displayName = "智谱 GLM Coding Plan",
            summary = "5 小时窗口 · 每周窗口",
        ),
    )

    fun current(context: Context): QuotaSource {
        val id = QuotaStore.sourceId(context)
        return all.firstOrNull { it.id == id } ?: all.first()
    }
}

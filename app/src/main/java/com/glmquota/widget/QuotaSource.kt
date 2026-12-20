package com.glmquota.widget

import android.content.Context

/**
 * 用量来源登记（v10）。
 *
 * 每个来源：id（存储键后缀）、名称/摘要（设置页展示）、徽标字符、默认 Host。
 * 数据拉取与解析在 [QuotaApi]（按 id 分发）与对应 Parser 中实现。接入新来源：
 *  1. 在 [QuotaSourceCatalog.all] 追加一项；
 *  2. QuotaApi.fetch 的 when 加分支 + 对应解析器；
 *  3. 特殊口径（如余额参考线）在 QuotaStore 加配置。
 */
data class QuotaSource(
    val id: String,
    val displayName: String,
    val summary: String,
    val badge: String = "·",
    val defaultHost: String = QuotaStore.DEFAULT_HOST,
)

object QuotaSourceCatalog {
    const val GLM = "glm"
    const val DEEPSEEK = "deepseek"

    /** 已接入的来源（顺序 = 设置页选择列表顺序）。 */
    val all: List<QuotaSource> = listOf(
        QuotaSource(
            id = GLM,
            displayName = "智谱 GLM Coding Plan",
            summary = "5 小时窗口 · 每周窗口",
            badge = "G",
            defaultHost = "open.bigmodel.cn",
        ),
        QuotaSource(
            id = DEEPSEEK,
            displayName = "DeepSeek 开放平台",
            summary = "API 余额 · 赠送余额",
            badge = "D",
            defaultHost = "api.deepseek.com",
        ),
    )

    fun byId(id: String): QuotaSource? = all.firstOrNull { it.id == id }

    fun defaultHost(id: String): String = byId(id)?.defaultHost ?: QuotaStore.DEFAULT_HOST

    fun current(context: Context): QuotaSource {
        val id = QuotaStore.sourceId(context)
        return byId(id) ?: all.first()
    }
}

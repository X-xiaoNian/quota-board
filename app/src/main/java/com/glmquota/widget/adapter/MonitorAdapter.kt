package com.glmquota.widget.adapter

import com.glmquota.widget.data.MonitorMetric

/** Adapter 拉取结果：成功带平台标签与指标列表；失败带分类（AUTH/RATE/HTTP/NETWORK/PARSE/API）。 */
sealed class AdapterResult {
    data class Success(val level: String, val metrics: List<MonitorMetric>) : AdapterResult()
    data class Failure(val kind: String, val message: String) : AdapterResult()
}

/**
 * 平台适配层（v12）：一个平台一个 Adapter，不感知具体账号实例。
 * 接入新平台 = 新增一个实现 + 注册进 [MonitorAdapterRegistry.all]，核心刷新流程不改。
 */
interface MonitorAdapter {
    /** 平台类型 id（= MonitorInstance.sourceId）。 */
    val sourceId: String

    fun displayName(): String

    /** 设置页/首页展示的一句话摘要（说明该平台的指标口径）。 */
    fun summary(): String

    fun defaultHost(): String

    /** Host 是否允许用户自定义（DeepSeek 固定官方地址 → false）。 */
    fun supportsCustomHost(): Boolean

    /** 同步拉取（后台线程调用）；实现内部自行完成鉴权重试与解析容错。 */
    fun fetch(apiKey: String, host: String): AdapterResult

    /**
     * 带扩展配置的同步拉取（Phase 2）：云账户适配器从 metaJson 读取 Region、
     * 手动锚定的赠金到期时间戳等非密钥配置；旧适配器默认忽略 metaJson。
     */
    fun fetch(apiKey: String, host: String, metaJson: String): AdapterResult =
        fetch(apiKey, host)
}

/** 平台注册表：来源顺序 = 添加监控时的选择顺序。 */
object MonitorAdapterRegistry {
    val all: List<MonitorAdapter> by lazy {
        listOf(
            GlmAdapter(), DeepSeekAdapter(), OpenRouterAdapter(), SiliconFlowAdapter(), MoonshotAdapter(),
            OpenCodeGoAdapter(), CommandCodeAdapter(), ServerAgentAdapter(),
            AliyunCloudAdapter(), AwsCloudAdapter(),
        )
    }

    fun byId(sourceId: String): MonitorAdapter? = all.firstOrNull { it.sourceId == sourceId }

    /** 未知来源兜底到第一个平台（历史数据损坏时不抛异常）。 */
    fun require(sourceId: String): MonitorAdapter = byId(sourceId) ?: all.first()
}

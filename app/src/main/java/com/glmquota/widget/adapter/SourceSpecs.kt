package com.glmquota.widget.adapter

import androidx.annotation.DrawableRes
import com.glmquota.widget.R

/** 来源能力（ROADMAP §4.1）：添加向导 chips / 详情指标说明统一读这里。 */
enum class Capability(val label: String) {
    /** 余额型：主指标是金额，低量预警线解释为「金额」。 */
    BALANCE("余额"),

    /** 窗口额度型：主指标带 remainingPercent，低量预警线解释为「%」。 */
    WINDOW_QUOTA("窗口额度"),

    /** 平台给出已用统计（usage）。 */
    USAGE("用量"),

    /** 接口可能返回多币种（按 CNY 优先选币）。 */
    MULTI_CURRENCY("多币种"),

    /** 允许用户自定义 API Host（如 GLM 国际版 api.z.ai）。 */
    CUSTOM_HOST("自定义 Host"),
}

/**
 * 来源声明规范（ROADMAP §4.1，v2）：一个平台一份 SourceSpec，id 落库后永不变更。
 * UI 不再按来源写 when 分支（ADR-04）：chips / 徽标 / 品牌色 / Key 校验全部读 SourceRegistry。
 */
data class SourceSpec(
    val id: String,
    val displayName: String,
    @DrawableRes val brandMark: Int,
    /** 品牌主色（深浅主题同值）；软底分浅/深两版。 */
    val brandColor: Long,
    val brandSoftLight: Long,
    val brandSoftDark: Long,
    val capabilities: Set<Capability>,
    /** 设置页/添加向导的一句话指标口径。 */
    val metricSummary: String,
    val keyHint: String,
    /** Key 形状校验；null 表示该平台不做形状校验（粘贴即用）。 */
    val keyPattern: Regex?,
    val keyDocsUrl: String,
    val keyDocsLabel: String,
    val defaultHost: String,
    val supportsCustomHost: Boolean,
    /** 高级 Host 输入框下的提示语；null 用通用文案。 */
    val hostHint: String? = null,
)

/** 来源注册表：接入新平台 = SourceRegistry.all 追加一项 + 新增一个 MonitorAdapter 实现。 */
object SourceRegistry {

    val GLM = SourceSpec(
        id = "glm",
        displayName = "智谱 GLM",
        brandMark = R.drawable.ic_source_glm,
        brandColor = 0xFF4266F5,
        brandSoftLight = 0xFFEAEFFF,
        brandSoftDark = 0xFF223046,
        capabilities = setOf(Capability.WINDOW_QUOTA, Capability.CUSTOM_HOST),
        metricSummary = "5 小时窗口 · 每周窗口",
        keyHint = "粘贴 32 位 ID.secret 格式的 API Key",
        keyPattern = Regex("^[0-9a-fA-F]{32}\\.[A-Za-z0-9]{16}$"),
        keyDocsUrl = "https://open.bigmodel.cn/usercenter/proj-mgmt/apikeys",
        keyDocsLabel = "open.bigmodel.cn → API Keys",
        defaultHost = "open.bigmodel.cn",
        supportsCustomHost = true,
        hostHint = "GLM 国际版填 api.z.ai；留空使用默认地址",
    )

    val DEEPSEEK = SourceSpec(
        id = "deepseek",
        displayName = "DeepSeek",
        brandMark = R.drawable.ic_source_deepseek,
        brandColor = 0xFF4D6BFE,
        brandSoftLight = 0xFFEAF0FF,
        brandSoftDark = 0xFF242E4A,
        capabilities = setOf(Capability.BALANCE),
        metricSummary = "账户余额 · 充值/赠送拆分",
        keyHint = "粘贴 sk- 开头的 API Key",
        keyPattern = Regex("^sk-[A-Za-z0-9]{20,}$"),
        keyDocsUrl = "https://platform.deepseek.com/api_keys",
        keyDocsLabel = "platform.deepseek.com → API Keys",
        defaultHost = "api.deepseek.com",
        supportsCustomHost = false,
    )

    val OPENROUTER = SourceSpec(
        id = "openrouter",
        displayName = "OpenRouter",
        brandMark = R.drawable.ic_source_openrouter,
        brandColor = 0xFF6E56CF,
        brandSoftLight = 0xFFF0EDFF,
        brandSoftDark = 0xFF2A2547,
        capabilities = setOf(Capability.BALANCE, Capability.USAGE),
        metricSummary = "剩余额度（USD） · 已用统计",
        keyHint = "粘贴 sk-or-v1- 开头的 API Key",
        keyPattern = Regex("^sk-or-v1-[0-9a-fA-F]{32,64}$"),
        keyDocsUrl = "https://openrouter.ai/settings/keys",
        keyDocsLabel = "openrouter.ai → Keys",
        defaultHost = "openrouter.ai",
        supportsCustomHost = false,
    )

    val SILICONFLOW = SourceSpec(
        id = "siliconflow",
        displayName = "硅基流动",
        brandMark = R.drawable.ic_source_siliconflow,
        brandColor = 0xFF1E6FFF,
        brandSoftLight = 0xFFEAF2FF,
        brandSoftDark = 0xFF20304A,
        capabilities = setOf(Capability.BALANCE),
        metricSummary = "账户余额（CNY） · 赠送余额",
        keyHint = "粘贴 sk- 开头的 API Key",
        keyPattern = Regex("^sk-[A-Za-z0-9]{20,}$"),
        keyDocsUrl = "https://cloud.siliconflow.cn/account/ak",
        keyDocsLabel = "cloud.siliconflow.cn → API 密钥",
        defaultHost = "api.siliconflow.cn",
        supportsCustomHost = false,
    )

    val MOONSHOT = SourceSpec(
        id = "moonshot",
        displayName = "Moonshot (Kimi)",
        brandMark = R.drawable.ic_source_moonshot,
        brandColor = 0xFF141414,
        brandSoftLight = 0xFFEDEDF0,
        brandSoftDark = 0xFF26262B,
        capabilities = setOf(Capability.BALANCE),
        metricSummary = "可用余额（CNY） · 代金券",
        keyHint = "粘贴 sk- 开头的 API Key",
        keyPattern = Regex("^sk-[A-Za-z0-9]{20,}$"),
        keyDocsUrl = "https://platform.moonshot.cn/console/api-keys",
        keyDocsLabel = "platform.moonshot.cn → API Keys",
        defaultHost = "api.moonshot.cn",
        supportsCustomHost = false,
    )

    val OPENCODE = SourceSpec(
        id = "opencode",
        displayName = "OpenCode Go",
        brandMark = R.drawable.ic_source_opencode,
        brandColor = 0xFF0C0C0C,
        brandSoftLight = 0xFFF0F0F0,
        brandSoftDark = 0xFF2A2A2A,
        capabilities = setOf(Capability.WINDOW_QUOTA, Capability.BALANCE),
        metricSummary = "5 小时窗口 · 每周窗口 · 月度窗口 · 预算余额",
        keyHint = "粘贴 OpenCode 个人 API Key（oc_sk_ 开头）",
        keyPattern = Regex("^oc_(sk|at)_[A-Za-z0-9_-]{16,}$"),
        keyDocsUrl = "https://opencode.ai/docs/console/go/",
        keyDocsLabel = "opencode.ai → Console → API Keys",
        defaultHost = "opencode.ai",
        supportsCustomHost = false,
    )

    val COMMANDCODE = SourceSpec(
        id = "commandcode",
        displayName = "Command Code",
        brandMark = R.drawable.ic_source_commandcode,
        brandColor = 0xFF3B3765,
        brandSoftLight = 0xFFEDEBF7,
        brandSoftDark = 0xFF262440,
        capabilities = setOf(Capability.WINDOW_QUOTA, Capability.BALANCE),
        metricSummary = "5 小时窗口 · 每周窗口 · 积分余额",
        keyHint = "粘贴 Command Code API Key（user_ 开头）",
        keyPattern = Regex("^user_[A-Za-z0-9_-]{10,}$"),
        keyDocsUrl = "https://commandcode.ai/studio",
        keyDocsLabel = "commandcode.ai → Studio → API Keys",
        defaultHost = "api.commandcode.ai",
        supportsCustomHost = false,
    )

    /** 来源顺序 = 添加监控向导里的选择顺序。 */
    val all: List<SourceSpec> = listOf(GLM, DEEPSEEK, OPENROUTER, SILICONFLOW, MOONSHOT, OPENCODE, COMMANDCODE)

    fun byId(id: String): SourceSpec? = all.firstOrNull { it.id == id }
}

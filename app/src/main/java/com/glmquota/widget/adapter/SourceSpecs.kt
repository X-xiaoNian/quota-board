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
 * 来源大类（Phase 1 服务器监控）：决定添加向导分组与首页分类筛选。
 * 现有 7 个 AI 订阅来源默认 AI_QUOTA，零破坏。
 */
enum class SourceCategory {
    /** AI 订阅：配额窗口 / 账户余额。 */
    AI_QUOTA,

    /** 云账号（Phase 2 预留：阿里云 / AWS 账单与到期）。 */
    CLOUD_ACCOUNT,

    /** 服务器节点：qb-agent 探针的 CPU / 内存 / 磁盘负载。 */
    SERVER_NODE,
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
    /** 来源大类：默认 AI_QUOTA，现有订阅来源零改动。 */
    val category: SourceCategory = SourceCategory.AI_QUOTA,
    /** 自动刷新允许的最小间隔（防把探针打挂）；手动刷新不受限。 */
    val minAutoRefreshMs: Long = 15 * 60_000L,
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

    /** Phase 1 服务器监控：自托管 qb-agent 探针（qb-agent/v1 协议）。 */
    val SERVER_AGENT = SourceSpec(
        id = "server_agent",
        displayName = "服务器节点",
        brandMark = R.drawable.ic_source_server,
        brandColor = 0xFF0E9F8A,
        brandSoftLight = 0xFFE3F6F1,
        brandSoftDark = 0xFF1D3833,
        capabilities = setOf(Capability.CUSTOM_HOST, Capability.USAGE),
        metricSummary = "CPU · 内存 · 磁盘 · 负载 / 运行时长",
        keyHint = "粘贴 qb-agent 的 QB_TOKEN（openssl rand -hex 32 生成）",
        keyPattern = null,
        keyDocsUrl = "",
        keyDocsLabel = "",
        defaultHost = "http://127.0.0.1:19876",
        supportsCustomHost = true,
        hostHint = "填探针地址，如 http://10.0.0.8:19876 或 http://10.0.0.8:19876/metrics",
        category = SourceCategory.SERVER_NODE,
    )

    /** Phase 2 云账户监控：阿里云赠金/代金券 + ECS 运行态（RAM 只读子账号）。 */
    val ALIYUN_CLOUD = SourceSpec(
        id = "aliyun_cloud",
        displayName = "阿里云账户",
        brandMark = R.drawable.ic_source_aliyun,
        brandColor = 0xFFFF6A00,
        brandSoftLight = 0xFFFFF1E6,
        brandSoftDark = 0xFF3F2410,
        capabilities = setOf(Capability.BALANCE),
        metricSummary = "代金券 / 赠金 · 现金余额 · ECS 运行数 · 到期倒计时",
        keyHint = "粘贴 RAM 只读子账号的 AccessKeyId:AccessKeySecret",
        keyPattern = null,
        keyDocsUrl = "https://ram.console.aliyun.com/users",
        keyDocsLabel = "ram.console.aliyun.com → 用户 → 创建 AccessKey",
        defaultHost = "bssopenapi.aliyuncs.com",
        supportsCustomHost = false,
        category = SourceCategory.CLOUD_ACCOUNT,
        minAutoRefreshMs = 2 * 60_000L,
    )

    /** Phase 2 云账户监控：AWS 赠金到期（手动锚定）+ EC2 运行态（IAM 只读）。 */
    val AWS_CLOUD = SourceSpec(
        id = "aws_cloud",
        displayName = "AWS 账户",
        brandMark = R.drawable.ic_source_aws,
        brandColor = 0xFFFF9900,
        brandSoftLight = 0xFFFFF6E5,
        brandSoftDark = 0xFF3B2B08,
        capabilities = setOf(Capability.BALANCE, Capability.CUSTOM_HOST),
        metricSummary = "赠金到期倒计时（手动锚定）· EC2 运行数 · Free Tier（可选）",
        keyHint = "粘贴 IAM 只读用户的 AccessKeyId:SecretAccessKey（可留空纯手动）",
        keyPattern = null,
        keyDocsUrl = "https://console.aws.amazon.com/iam/home#/users",
        keyDocsLabel = "console.aws.amazon.com → IAM → 用户 → Security credentials",
        defaultHost = "ec2.ap-northeast-1.amazonaws.com",
        supportsCustomHost = true,
        hostHint = "填你所在区域的 EC2 端点，如 ec2.ap-northeast-1.amazonaws.com",
        category = SourceCategory.CLOUD_ACCOUNT,
        minAutoRefreshMs = 2 * 60_000L,
    )

    /** 来源顺序 = 添加监控向导里的选择顺序（须在全部来源声明之后初始化）。 */
    val all: List<SourceSpec> =
        listOf(GLM, DEEPSEEK, OPENROUTER, SILICONFLOW, MOONSHOT, OPENCODE, COMMANDCODE, SERVER_AGENT,
            ALIYUN_CLOUD, AWS_CLOUD)

    fun byId(id: String): SourceSpec? = all.firstOrNull { it.id == id }
}

# 余量看板 · 产品与工程规划 v2

> 状态：规划稿 v1（2026-12-22）· 对应代码基线 v1.15（versionCode 17）
> 本文是后续所有迭代的总控文档：诊断 → 定位 → 设计 → 工程 → 控制。改动方向以本文为准，视觉规范落地后回写 [DESIGN.md](DESIGN.md)，迭代记录写入 [../CHANGELOG.md](../CHANGELOG.md)。
> 阅读顺序：想了解「为什么像半成品」看 §0；想改 DS 看 §3；想加来源看 §4；想做 UI 看 §5–§7；要排期看 §9。

---

## 0. 诊断：半成品感的来源（证据清单）

当前版本功能链路已通（多实例、加密、刷新引擎、4×2 大尺寸小组件），但每一层都停在「能用」而没到「完整」。按层列出证据，后续章节逐条对应。

| 层 | 现状证据 | 用户感受 |
|---|---|---|
| 产品 | 只回答「还剩多少」；对「还能用吗」只有状态胶囊，对「够撑多久」完全没有；余额型来源没有任何趋势/消耗概念 | 看到数字，但没有洞察 |
| DS 接入 | `AddMonitorActivity.kt` 平台选择是两个文本胶囊（未选中仅 alpha 0.45），无品牌标识、无「去哪拿 Key」、无粘贴按钮、无格式校验，验证通过后直接保存，看不到账户预览 | 像一张没填完的表 |
| DS 主卡 | 余额 hero 与下方「刷新失败 / 尚未配置 API Key」告警条状态冲突（迁移遗留实例无 Key 但有快照）；`MonitorDetailActivity.kt:84-85` 阈值对余额型也显示 `%`；`detail_money_sub` 把所有指标用 ` · ` 拼成一行重复展示；余额型画一条恒为 0 的 `SlimBarView` | 细节经不起看 |
| 余额口径 | `DeepSeekAdapter.kt` 只取 CNY 项，丢弃 USD 与 `topped_up_balance`；`RefreshEngine.describe` 金额硬编码 `¥`；`MetricType.AMOUNT` 无币种字段 | 多币种无法表达 |
| 视觉体系 | `ui_*`（DESIGN.md）与 v1.15 新增的 `hb_*` 两套 token 并存，DESIGN.md 自述「规范与实现偏差以代码为准」；平台徽标是 "GL"/"DS" 两个字母；设置页只有刷新 + 小组件主题/不透明度 | 没有成体系的组件库，每页各写一套 |
| 交互 | 全部 `Thread{} + Handler`，无 ViewModel/Flow；刷新结果用 Toast；对话框裸 `EditText`；首页靠 `signature()` 字符串去重决定重绘；`hero.animate()` 固定 180ms 之外没有动效体系 | 没有反馈感、没有连续性 |
| 小组件 | `WidgetRenderer.kt` 状态色用全局 `QuotaStore.lowThreshold` 而非实例阈值；余额型在 wide/medium/large 中 `setProgressBar(…, 0)`、圆环为空；配置页余额型选中点永远灰色 | 余额型是二等公民 |
| 文案 | `strings.xml` 中 `key_hint` 仍写 SharedPreferences、`host_label` 仍描述 DeepSeek 固定地址、`baseline_label` 为 v10 参考线残留、`settings_about_desc` 硬编码「1.0」、小组件描述只提 GLM；README「已知限制」仍写参考线口径（v12 已取消） | 文档与实现漂移 |
| 工程 | `app/src/test`、`app/src/androidTest`、`.github/workflows` 均不存在；两套网络链路（`QuotaApi` 旧链路 + adapter 新链路）并存；`MonitorAdapterRegistry.all` 硬编码 | 没有安全网，改一处怕坏三处 |

结论：不是功能少，而是**每个功能都缺最后一公里**。v2 的主线是：先把 DS 走成「一等公民闭环」（§3），再把视觉/动效收成体系（§5–§6），然后才是扩来源（§4）。扩来源放在闭环之后，否则每个新来源都会复制一遍现在的半成品体验。

---

## 1. 产品定位与设计原则

**一句话定位**：桌面小组件优先的 AI API 余额 / 额度看板 —— 把「还剩多少、还能用吗、够撑多久」变成一眼可见的数字。App 本体是小组件的配置台与深度视图，不是反过来。

**三个核心问题（所有版式必须按顺序回答）**

1. 还能用吗？→ 状态：充足 / 偏低 / 预警 / 欠费或停用 / 获取失败 / 刷新中（六态，全来源统一）。
2. 还剩多少？→ 主数字：额度型显示剩余百分比，余额型显示金额 + 币种。
3. 够撑多久？→ 额度型显示重置倒计时；余额型显示燃尽估算（今日消耗、7 日日均、预计可用天数，§3.4）。

**设计原则**

| # | 原则 | 含义 / 落地约束 |
|---|---|---|
| P1 | 小组件是第一公民 | 任何指标先问「小组件上怎么一眼看懂」，再决定 App 里怎么展示 |
| P2 | 一眼三层 | Glance（颜色 + 大数字）→ Read（二级指标 + 变化方向）→ Inspect（详情页历史与趋势）；首页只放前两层 |
| P3 | 动效只服务数据 | 只为「数字变化 / 状态迁移 / 加载→就绪 / 页面连续性」做动效，禁止装饰性动效（§6） |
| P4 | 来源无关 | 版式按指标能力（余额 / 窗口额度 / 用量）渲染，UI 内禁止出现 `if (sourceId == "deepseek")` |
| P5 | 诚实的状态 | 失败就是失败，不用旧数据伪装正常；但旧数据保留展示并标注「截至 HH:mm」 |
| P6 | 零信任输入 | Key 只经 Keystore 加密落库；默认零遥测；导出配置永不含 Key |
| P7 | 可演进 | 新来源 = 一份 `SourceSpec` + 一个 `MonitorAdapter` 实现 + 解析器单测，UI 零改动 |

---

## 2. 信息架构（目标态）

```
桌面小组件 (4×2 大尺寸) ──点击──▶ 详情页（单实例）
                                 │
首页 ◀── 返回 ────────────────────┤
  ├─ 顶栏：状态点 · N 个异常 · 刷新 · 设置
  ├─ 统计带：正在监控 / 需要留意
  ├─ 实例切换 chips（含品牌标）
  ├─ 主卡：额度型圆环 / 余额型金额+燃尽
  ├─ 内联通知（刷新结果，替代 Toast）
  └─ 其他监控列表（轻量行）
        ├─ 添加监控（三步引导） ──┐
        └─ 详情 ─────────────────┤
设置                             │
  ├─ 刷新：间隔 / 仅 Wi-Fi / 全部刷新
  ├─ 预警：通知开关 / 燃尽天数 / 冷却 / 免打扰
  ├─ 外观：应用主题 / 小组件主题与不透明度 / 减少动效
  ├─ 数据：导出 / 导入 / 清空历史
  └─ 关于：版本 / 来源与文档 / 许可
系统入口：预警通知 ──点击──▶ 详情页
```

与现状的差异：新增「内联通知」「燃尽分析」「预警通知」「数据管理」「关于页」；「添加监控」从表单改为三步引导；设置页从 2 组扩为 5 组。

---

## 3. DeepSeek 接入重做（M1 重点）

### 3.1 现状问题清单

| # | 问题 | 位置 |
|---|---|---|
| a | 平台选择无品牌、无说明、无能力标签，选中态只是透明度变化 | `activity_add_monitor.xml`、`AddMonitorActivity.selectPlatform()` |
| b | 无「获取 Key」入口、无剪贴板粘贴、无 Key 格式提示与实时校验 | 同上 |
| c | 验证成功后直接保存，用户看不到将要监控的账户数据 | `AddMonitorActivity.save()` |
| d | Host 段对 DS 隐藏是对的，但对支持自定义 Host 的来源（GLM 国际版）没有说明「何时需要填」 | `add_host_section` |
| e | 余额 hero 与告警条状态冲突；迁移遗留实例无 Key 时只显示「刷新失败」 | `QuotaConfigActivity.renderAlertStrip()` |
| f | 阈值单位对余额型仍显示 `%`；编辑阈值标题写死 `%` | `MonitorDetailActivity.kt:84-85`、`editThreshold()` |
| g | 余额型详情画空进度条；`detail_money_sub` 拼接重复 | `activity_monitor_detail.xml`、`bindHero()` |
| h | 趋势只统计 `pct`，余额型恒为空 | `MonitorDetailActivity.renderTrend()` |
| i | 解析器丢弃 USD 与 `topped_up_balance` | `DeepSeekAdapter.parseBody()` |
| j | 金额格式硬编码 `¥` | `RefreshEngine.describe()`、`QuotaFormat.moneyYuan()` |

### 3.2 添加流程：三步引导

```
[Step 1 选择平台]        [Step 2 粘贴 Key]                 [Step 3 命名与预警]
┌──────────────────┐    ┌──────────────────────────────┐   ┌──────────────────────┐
│ ◉ 智谱 GLM        │    │ 粘贴 DeepSeek API Key         │   │ 实例名称              │
│   5 小时窗口·周额度│    │ 在 platform.deepseek.com      │   │ [DeepSeek 主账号   ] │
│   ✓ 额度型        │    │  → API Keys 创建  (打开 ↗)    │   │ 预警线 ¥[ 10 ]        │
│ ○ DeepSeek        │    │ ┌──────────────────────┬───┐ │   │ ≈ 当前余额的 18%      │
│   账户余额·赠送余额│    │ │ sk-••••••••••••••••  │粘贴│ │   │ 低于此值标红并通知    │
│   ✓ 余额型        │    │ └──────────────────────┴───┘ │   │ ☑ 低于预警线时通知    │
│   [品牌标] [能力] │    │ ✓ 格式正确                    │   │                      │
│ ▸ 高级：API Host  │    │ ── 验证通过 ────────────────  │   │      [ 保存并完成 ]  │
└──────────────────┘    │ 可用余额 ¥58.64  赠送 ¥50.00 │   └──────────────────────┘
                        │ 充值 ¥8.64     账户状态 可用  │
                        │ 币种 ● CNY ○ USD              │
                        └──────────────────────────────┘
```

规则：

- **平台卡**来自 `SourceSpec`（§4.1）：品牌矢量标、名称、一行指标说明、能力标签（额度型 / 余额型 / 多币种）、支持自定义 Host 时才显示「高级」折叠。
- **Key 输入**：密码框 + 显示切换 + 「粘贴」按钮（读剪贴板，按 `keyPattern` 自动提取 `sk-…` 片段）；实时格式校验（通过显示绿色勾，未通过显示灰色并禁用验证按钮）；错误分类可执行：401 → 「Key 无效，确认已复制完整且未撤销」；429 → 「请求过于频繁，N 秒后重试」；网络 → 「无法连接 api.deepseek.com」。
- **验证 ≠ 保存**：验证成功后先展示账户预览卡（余额、赠送、充值、账户状态、币种切换），用户点「保存」才落库；首次创建后不再阻塞等待刷新（预览数据即首帧快照）。
- **预警线**默认建议：余额型取当前余额 20%（向下取整到个位，最低 ¥1）；额度型保持 20%。单位跟随指标类型（¥ / %）。
- **多币种**：DS 返回多个 `balance_infos` 时默认 CNY，预览卡可切 USD；选择写入 `displayCurrency`。
- 预设名称取 `displayName`，可改；Host 仅 `supportsCustomHost` 来源显示，并带一句说明（GLM 国际版填 `api.z.ai`）。
- 实现为 Compose（§8.5），新建页面不背包 View 包袱。

### 3.3 余额主卡 v2

```
┌────────────────────────────────────────────────────────────┐
│ [DS] DeepSeek 余额        刷新失败 · 尚未绑定 Key   [重新绑定]│  ← 状态行：失败态给可执行动作
│                                                            │
│ ¥ 58.64                                        ▁▂▃▅▆▇ 7日  │  ← 大金额 + 7 日余额 sparkline
│ 赠送 ¥50.00 · 充值 ¥8.64 · 截至 23:02                        │
│                                                            │
│ 预警线 ¥10.00   距预警 ¥48.64   今日 -¥2.30   预计可用 ~25 天 │  ← 四格指标带
└────────────────────────────────────────────────────────────┘
```

- 状态六态（全来源统一）与色义：充足 绿 / 偏低 琥珀（< 阈值×1.5）/ 预警 红（< 阈值）/ 欠费或停用 深红（`is_available=false`）/ 失败 灰红 + 原因 + 动作 / 刷新中 数字骨架。
- **告警条去重**：状态为「充足」时不显示告警条；「偏低/预警」显示一次（主卡已着色，告警条只在「失败 / 欠费」出现，并带按钮）。
- **无 Key 的遗留实例**：状态行显示「尚未绑定 Key」+「重新绑定」按钮直达 `MonitorDetailActivity` 的 Key 编辑，而不是「刷新失败」。
- 数字使用等宽数字（`fontFeatureSettings="tnum"` / Compose `FontFeatureSettings "tnum"`），刷新时做数字滚动（§6）。

### 3.4 燃尽分析（余额趋势 → 消耗 / 可用天数）

余额型来源没有官方用量接口，「够撑多久」只能从余额序列估算。规则明确、可单测：

- **样本**：每次成功刷新记录 `(fetchedAt, total_balance)`（已有 `MonitorTrendEntity.value`），保留 30 天。
- **区间分解**：相邻两样本 `Δ = cur − prev`；`Δ < 0` 记消耗 `−Δ`；`Δ > 0` 记充值 `Δ`（该区间消耗记 0，略低估，文档标注「约」）。
- **日汇总**（新表 `daily_rollup`）：`open` = 当日首个样本（或前一日 close），`close` = 当日末个样本，`spend` = 当日区间消耗之和，`topup` = 当日充值之和，`samples` = 样本数；刷新引擎每次成功后增量更新，WorkManager 每日任务收口。
- **指标**：
  - 今日消耗 = 当日 `spend`；
  - 7 日日均 = 近 7 天有样本日的 `spend` 之和 ÷ 天数；
  - 预计可用天数 = `(balance − threshold) ÷ 日均`；日均 < ¥0.01 → 显示「暂无消耗」；> 365 → 显示「> 1 年」。
- **展示**：主卡四格指标带；详情页 30 天余额面积图（充值点标记）；小组件 4×1 / 4×2 显示「今日 −¥x · 约 N 天」。
- **精度声明**：依赖采样密度（前台 15 分钟一采，后台受系统限制），UI 用「约 / ~」措辞。

### 3.5 详情页修正清单

| # | 修正 | 做法 |
|---|---|---|
| 1 | 阈值单位 | `thresholdUnit = type == AMOUNT ? "¥" : "%"`，标题「预警线（¥）」/「低量阈值（%）」 |
| 2 | 余额型 hero | 去掉 `SlimBarView`，改为 sparkline；`detail_money_sub` 仅在赠送 > 0 时显示「其中赠送 ¥x」，充值单独一行 |
| 3 | 趋势 | 余额型按 `value` 绘制；额度型按 `pct` |
| 4 | 指标列表 | `metricLine()` 文本行改为 `MetricRow` 组件（标签 / 值 / 副文本） |
| 5 | 历史 | 纯文本 ✓/✗ 行改为 `HistoryRow`（时间 · 结果 · 原因胶囊） |
| 6 | 编辑 | 编辑 Key / Host 从详情页直接可用（现在只有名称与阈值） |
| 7 | 刷新 | 内联进度（按钮转圈 + 主卡骨架），结果走内联通知，不再 Toast |

### 3.6 M1 验收

- 新建 DS 实例：三步完成，验证后能看到余额预览，保存后首页首帧即有数据。
- 首页余额主卡：无重复告警条；六态色义正确；遗留实例有「重新绑定」入口。
- 详情页：阈值单位正确；余额型有 sparkline 与 30 天面积图；今日消耗 / 可用天数与手算一致（用单测样例核对）。
- 小组件：余额型实例按实例阈值着色，4×1 显示「今日 −¥x · 约 N 天」。

---

## 4. 来源接入框架 v2

### 4.1 SourceSpec：来源数据化

```kotlin
data class SourceSpec(
    val id: String,                       // "deepseek"（落库 sourceId，永不变更）
    val displayName: String,              // "DeepSeek 开放平台"
    val brandMark: Int,                   // @DrawableRes 矢量品牌标（ic_source_deepseek）
    val brandColor: Long,                 // 仅用于徽标底色 / 选中描边
    val capabilities: Set<Capability>,    // BALANCE, WINDOW_QUOTA, USAGE, MULTI_CURRENCY, CUSTOM_HOST
    val metricSummary: String,            // "账户余额 · 赠送余额"（平台卡副标题）
    val keyHint: String,                  // "sk-…"
    val keyPattern: Regex?,               // 粘贴时自动提取
    val keyDocsUrl: String,               // 获取 Key 的页面
    val defaultHost: String,
    val supportsCustomHost: Boolean,
    val hostHint: String?,                // "国际版填 api.z.ai"
)

object SourceRegistry { val all: List<SourceSpec>; fun byId(id: String): SourceSpec? }
```

所有平台选择、chips、徽标、小组件品牌标、设置页来源列表均读 `SourceRegistry`；删除 `MonitorAdapterRegistry.all` 的硬编码与 UI 内的平台分支。

### 4.2 指标模型 v2

```kotlin
data class MonitorMetric(
    val id: String, val label: String,
    val kind: MetricKind,            // PRIMARY_AMOUNT / PRIMARY_PERCENT / SECONDARY_AMOUNT / SECONDARY_PERCENT / RESET_COUNTDOWN
    val value: Double,               // 当前值（余额型=余额；额度型=剩余）
    val total: Double?,              // 总量（额度型=窗口总量）
    val currency: String? = null,    // AMOUNT 必填："CNY" / "USD"
    val resetAt: Long? = null,
) {
    val remainingPercent: Double? get() = if (total != null && total > 0) value / total * 100 else null
}
```

- `MetricType` 保留为存储兼容，渲染只看 `MetricKind` + `currency`。
- DS 解析：按币种输出多条 AMOUNT 指标（CNY 主 + 可选 USD），每条含 `granted` / `topped_up` 作为附属字段；`is_available=false` → 状态「欠费或停用」。
- GLM 解析：`5h_main` PRIMARY_PERCENT + `weekly_second` SECONDARY_PERCENT + `resetAt`；国际版仅 Host 不同。
- 格式化统一走 `MoneyFormat.money(value, currency)`，删除硬编码 `¥`。

### 4.3 Adapter 契约 v2 与错误分类

```kotlin
interface MonitorAdapter {
    val spec: SourceSpec
    suspend fun fetch(credential: Credential): AdapterResult      // 协程；调用方不再起 Thread
    fun parse(body: String, now: Long): AdapterResult              // 纯函数，单测覆盖
}

sealed class AdapterError {
    data class Auth(val detail: String?) : AdapterError()           // 401/403
    data class RateLimited(val retryAfterSec: Long?) : AdapterError() // 429
    data class Http(val code: Int) : AdapterError()
    object Network : AdapterError()
    data class Parse(val reason: String) : AdapterError()
    data class Unavailable(val reason: String?) : AdapterError()   // is_available=false
}
```

每个解析器必须带 fixture 单测（正常 / 缺字段 / 空数组 / 多币种 / 停用 / 非 JSON）。

### 4.4 候选来源（按价值 ÷ 可行性排序；端点需逐一用真实 Key 验证后进 backlog 转承诺）

| 优先 | 来源 | 端点（待验证） | 指标 | 认证 | 类型 | 备注 |
|---|---|---|---|---|---|---|
| 1 | OpenRouter | `GET /api/v1/auth/key` | `limit_remaining` / `usage`，`limit` 可空 | Bearer | 额度型（百分比）/ 余额型 | 单 Key 维度，与现有两源互补 |
| 2 | 硅基流动 | `GET /v1/user/info` | `balance`、`totalBalance` | Bearer | 余额型 CNY | 国内用户重叠度高 |
| 3 | Moonshot (Kimi) | `GET /v1/users/me/balance` | `available_balance` | Bearer | 余额型 CNY | 需确认公开可用 |
| 4 | 智谱国际 Z.ai | 同 GLM，Host `api.z.ai` | 同 GLM | Bearer | 额度型 | 现有 Host 已覆盖，补 hostHint 即可 |
| 5 | OpenAI（Admin Key） | `GET /v1/organization/costs?start_time&end_time` | 组织日成本 | Admin Key | 用量型（USAGE） | 非个人余额；按日成本展示 |
| 6 | Anthropic（Admin Key） | `GET /v1/organizations/usage_report/costs` | 工作区日成本 | Admin Key | 用量型 | 同上 |
| — | 火山方舟 / 阿里百炼 | 无公开余额接口 | — | — | — | 观察，不排期 |

> 进度：①②（1.22，R3）与 ③（1.23，R4）已接入——Adapter + SourceSpec + 品牌矢量标 + fixture 单测落地；端点行为基于公开文档推断并以 fixture 单测锁回归，真 Key 全字段验证仍是穿插项。⑤ 已随 GLM SourceSpec 的 hostHint 覆盖（1.22，无需独立来源）。下一批候选：⑤⑥ Admin-Key 用量型（需第三种指标版式）。

用量型（USAGE）来源需要第三种版式：日成本柱状 / 月累计，复用 §3.4 的 `daily_rollup` 表结构（字段换为 `cost`）。

### 4.5 旧链路合并 ✅（1.24）

- `GlmAdapter` 内置 HTTP + 解析（从 `QuotaApi` / `QuotaParser` 迁入），删除 `DeepSeekParser`、`QuotaModels.legacy`。
- `QuotaStore` 仅剩小组组件偏好，改名 `WidgetPrefs`；全局阈值逻辑删除，改为实例阈值。
- 迁移：`legacy_migrated_v12` 逻辑保留一次幂等迁移；v9→v10 裸键分键迁入 `MonitorRepository.ensureMigrated` 头部（幂等），覆盖「v9 直升最新版」路径。

落地记录（1.24）：GlmAdapter 内置 `GET /api/monitor/usage/quota/limit`（AUTH 裸 Key 重试 + QuotaParser 容错）；`QuotaApi.kt` / `QuotaSource.kt` / `DeepSeekParser` / `QuotaFormat.detailText` 删除；`QuotaStore`→`WidgetPrefs` 沿用旧 prefs 文件与键名，升级零迁移；DB schema 无需 +1（Room 侧本轮无变更）；小组件「是否需要立即刷新」改读 `MonitorRepository.enabledMonitors()`；`DeepSeekParserTest` 更名 `DeepSeekAdapterTest`。

---

## 5. 界面设计系统 v2

### 5.1 Token 统一（回写 DESIGN.md 为唯一真源）

| 类别 | 现状 | 目标 |
|---|---|---|
| 颜色 | `ui_*`（冷调蓝紫）+ `hb_*`（暖灰 + 柔绿）两套并存 | 合并为 `QB.Color.*`：背景 / 表面 / 墨色 / 次要 / 分隔线；品牌主色取 v1.15 柔绿（`hb_green_*`），`ui_brand` 蓝仅保留给 GLM 品牌标 |
| 状态色 | 散落在各 Activity / Renderer | 六态语义色 `state.ok / low / warn / debt / fail / running`，各含 fg / bg-soft / ring，深浅色各一，与品牌色解耦 |
| 品牌色 | 无 | 每来源一色，仅用于徽标与选中描边：GLM `#4266F5`、DeepSeek `#4D6BFE`、OpenRouter `#6E56CF`、硅基流动 `#1E6FFF`、Moonshot `#141414`（近黑，深色底靠白色月标反白）——以 DESIGN.md §2.3 为准 |
| 字体 | Display 32 / 标题 22 / 区块 16 / 正文 14 / 说明 12 | 保留，新增 **Numeric**：大数字 44–52sp（手机）等宽数字；详情页金额 26sp → 与首页 hero 统一 |
| 圆角 / 间距 | `radius_*`、`space_1..6` | 保留；组件内禁止裸 dp |
| 动效 | DESIGN.md 动效表 | 迁入 `QB.Motion`（§6），含时长与曲线常量 |

工程约束：布局 / Compose 中只允许引用 token（lint 规则或 PR 检查项）；`DESIGN.md` 每个里程碑结束与代码对照一次。

### 5.2 字体与数字

- 所有数字启用 `tnum`（等宽数字），避免数字滚动时抖动。
- 金额：符号小一号、上标感（`¥` 0.5×，与现有 hero 一致）；≥ 1 万用「万」紧凑（`¥1.2万`），≥ 100 省小数（沿用 `moneyCompact`）。
- 百分比：整数；窗口剩余用「次」计数用千分位。
- 倒计时：沿用 `resetText`（「X 小时 Y 分钟后重置」）。

### 5.3 组件库（Compose 版；若回退 View 则同名 View 实现）

| 组件 | 用途 | 关键属性 |
|---|---|---|
| `BrandBadge(source)` | 平台徽标（替代 "GL"/"DS" 字母） | 品牌矢量标 + 柔和底；单色版用于深色模式 |
| `StatusChip(state)` | 六态胶囊 | tone 决定 fg/bg；可带「重新绑定 / 重试」动作 |
| `StatTile(label, value, tone)` | 统计带 | 等宽数字；数值变化时滚动 |
| `MoneyHero(metric, burn)` | 余额主卡 | 金额 + sparkline + 四格指标带 |
| `QuotaRingHero(metrics)` | 额度主卡 | 圆环 + 窗口条 + 重置行（沿用 `QuotaGaugeView` 思路） |
| `MetricRow(label, value, secondary)` | 指标行 | 替代 `metricLine()` 文本 |
| `SectionCard(title, action)` | 分区容器 | surface + 1dp 描边 |
| `Sparkline(points)` / `AreaChart(points, markers)` | 趋势 | 纯 Canvas；充值点标记 |
| `SegmentedControl(options)` | 主题 / 不透明度 / 币种 | 替代三组胶囊按钮 |
| `InlineNotice(tone, title, body, action)` | 刷新结果 | 替代 Toast；成功 4s 自消失，错误常驻 |
| `SkeletonBlock` | 刷新中 | 数字位置 shimmer |
| `EmptyState / ErrorState` | 空态 / 错态 | 图标 + 标题 + 说明 + 主按钮 |
| `PrimaryButton / SecondaryButton / DangerButton` | 按钮 | 48dp，ripple 120–200ms |

### 5.4 页面规格与三态

每页必须具备 **载入 / 空 / 错误** 三态与深浅色，并各附一张截图入库 `screenshots/`：

| 页面 | 载入 | 空 | 错误 |
|---|---|---|---|
| 首页 | 统计带 + 主卡骨架 shimmer | 「还没有监控」+ 添加按钮 | 顶栏状态点红 + 内联通知「刷新失败 · 原因」+ 重试 |
| 添加 | 验证中按钮转圈 + 预览卡骨架 | — （步骤即内容） | Step 内联错误（按 §3.2 错误文案） |
| 详情 | 主卡骨架 | 历史为空：「暂无刷新记录」 | 状态行失败态 + 动作 |
| 小组件配置 | — | 无实例：「先添加监控」 | — |
| 设置 | — | — | 导入失败内联提示 |

### 5.5 品牌标识

- 新增矢量 `ic_source_glm.xml`、`ic_source_deepseek.xml`（后续每个来源一枚），单色路径 + 品牌色底；徽标圆形 32dp（列表）/ 40dp（主卡）。
- 应用图标维持「Q」绿色方标；关于页展示来源列表与文档链接。

---

## 6. 动效规范 v2

**原则**：M1 动效只做数据反馈（数字变化、状态迁移、加载→就绪、页面连续性）；M2 每个页面同一时刻只有一种主动效；M3 尊重系统「移除动画」（`Settings.Global.ANIMATOR_DURATION_SCALE == 0` → 全部退化为 0ms 交叉淡化）与设置页「减少动效」开关。

| 场景 | 动效 | 时长 | 曲线 / 备注 |
|---|---|---|---|
| 数字变化 | 从旧值滚动到新值（count-up） | 500ms | FastOutSlowIn；等宽数字；仅当值变化 |
| 跨越阈值 | 数字 tone 颜色过渡 + 轻微 scale 1.0→1.04→1.0 | 400ms | 只在状态等级变化时触发一次 |
| 圆环（额度型） | sweep 0→pct | 700ms | 首次进入 / 刷新成功后 |
| 刷新中 | 数字位置骨架 shimmer | 循环 1.2s linear | 替代「刷新中」文字 |
| 首页入场 | 顶栏 180ms fade → 统计带 240ms fade + 8dp → 主卡 300ms fade + 12dp → 列表项 stagger 40ms | — | decelerate；仅在冷启动与返回首页时 |
| 主卡 → 详情 | 共享元素（主卡 → 详情 hero） | 300ms | Compose `SharedTransitionLayout`；View 时期用 `makeSceneTransitionAnimation` + `transitionName` |
| 返回 | 预测性返回（`enableOnBackInvokedCallback=true`） | 系统决定 | Android 14+ |
| 状态胶囊变化 | `AnimatedContent` 纵向滑入 | 200ms | — |
| 列表重排 / 增删 | `animateItemPlacement` | 250ms | — |
| 刷新结果 | 内联通知从顶部滑入；成功 4s 自消失，错误常驻 | 250ms | 替代 Toast |
| 添加流程切步 | 水平滑动 + fade | 250ms | — |
| 删除确认 | 对话框 scale 0.9→1 + fade | 150ms | — |
| 小组件 | 静态（RemoteViews 限制），仅保留 Chronometer 倒计时 | — | 不追求动画，追求信息密度 |

实现：Compose 侧 `animate*AsState` / `AnimatedContent` / `Crossfade` / `SharedTransitionLayout`；View 过渡期用 `ValueAnimator` + `TransitionManager.beginDelayedTransition`。所有常量集中在 `QB.Motion`。

---

## 7. 小组件 v2 🔶（1.25 落地 1×1 大金额 / 2×2 多实例四格 / 4×2 余额面积图 / 全规格点击直达详情；1.26 落地 2×1 迷你趋势 / 2×2 单实例余额专用卡；1.27 落地「余量模式 / 计费模式」双版式 4 套并删除 4×2 中尺寸；1.28 只保留 4×2 大尺寸并修复余额卡空白；「约 N 天」角标、页头摘要行顺延）

设计约束不变：RemoteViews、无动画、按规格（1×1 / 2×1 / 2×2 / 4×1 / 4×2）与绑定模式（单实例 / 轮播）。改动点：

| 规格 | 额度型（现状保留） | 余额型（新） |
|---|---|---|
| 1×1 | 圆环 + 百分比 | ✅（1.25）大金额 24sp 隐藏圆环；「约 N 天」角标顺延 |
| 2×1 | 百分比 + 窗口条 + 重置 | ✅（1.26）徽标 · 名称 · 金额 + 7 天迷你折线（进度条位）· 状态竖条（既有） |
| 2×2 | 仪表盘 | ✅（1.25/1.26）绑定 ≥2 实例切四格版式（点击直达详情，余格空位）；单实例余额型切专用卡（大金额 + 面积图 + 四格指标带：预警线 / 距预警 / 今日 / 可用） |
| 4×1 | 主百分比 + 窗口 + Chronometer | ✅（1.17）左：金额；右：「今日 −¥x」「约 N 天」+ 状态 |
| 4×2 | 圆环 + 标签 | ✅（1.25）7 天余额面积图（折线 + 6% 填充，样本 <2 自动隐藏）+ 指标带顺延 |

- **状态色按实例阈值**：删除 `WidgetRenderer` 对 `QuotaStore.lowThreshold` 的依赖。
- **配置页**：余额型选中点按「余额 vs 阈值」着色；增加「默认展示币种」。
- **主题化**：沿用壁纸明暗自动主题；Android 12+ 可按实例品牌色轻着色（仅徽标底）。
- **点击目标**：卡片点击进对应实例详情（现在统一进首页）。
- **轮播**：保留 v14 稳定逻辑；页头增加「全部正常 · 1 个需注意」摘要行。
- **锁屏小组件**（Android 15+ `keyguard`）：进 backlog，不进 v2 承诺。

---

## 8. 工程架构目标

### 8.1 分层（单模块、按包分层）

```
com.glmquota.widget
├─ core/
│  ├─ model/      MonitorMetric, MetricKind, Snapshot, SourceSpec, Capability, HomeRow
│  ├─ data/       Room 实体 / Dao / Database / Migration, MonitorRepository, KeyCrypto
│  ├─ source/     GlmAdapter, DeepSeekAdapter, (OpenRouterAdapter…), SourceRegistry
│  ├─ net/        Http 客户端封装（沿用 HttpURLConnection 或换 OkHttp）, AdapterError
│  ├─ format/     MoneyFormat, ResetText, PercentFormat
│  ├─ analytics/  TrendMath（spend / topup / burn / daysLeft）, DailyRollup
│  ├─ notify/     AlertNotifier（阈值跨越 / 燃尽 / 停用）
│  └─ work/       RefreshScheduler, QuotaRefreshWorker, DailyRollupWorker
├─ feature/
│  ├─ home/       HomeActivity + HomeViewModel
│  ├─ add/        AddMonitorActivity（三步引导，Compose）
│  ├─ detail/     MonitorDetailActivity + ViewModel
│  ├─ settings/   SettingsActivity
│  └─ widgetcfg/  WidgetConfigActivity
├─ widget/        QuotaWidgetLargeProvider, WidgetRenderer, WidgetStyle, WidgetUpdater
└─ ui/            QB（token）, components（§5.3）, motion, theme
```

包名 `com.glmquota.widget` 保持不变（已发布，改包名等于换应用）。

### 8.2 异步模型

- 用 `lifecycleScope` / `viewModelScope` + `Dispatchers.IO` 替换全部 `Thread{} + Handler`；`RefreshEngine` 改为 `suspend`，每个实例一把 `Mutex` 去重，首页不再需要 `signature()` 去重。
- UI 由 Room `Flow`（`homeRows()`、`snapshotOf(id)`）驱动；刷新状态通过 `StateFlow<RefreshUiState>` 暴露。
- WorkManager 周期任务保留（15 分钟），新增每日 rollup 任务。
- 手动冷却 60s 保留；冷却期按钮显示倒计时而不是 Toast。

### 8.3 Room v2 schema

```sql
-- monitors 新增
displayCurrency TEXT NULL,          -- 余额型展示币种
alertEnabled    INTEGER NOT NULL DEFAULT 1,
alertCooldownH  INTEGER NOT NULL DEFAULT 24,

-- 新表
CREATE TABLE daily_rollup (
  monitorId TEXT NOT NULL, date TEXT NOT NULL,       -- yyyy-MM-dd
  open REAL, close REAL, spend REAL, topup REAL, samples INTEGER,
  PRIMARY KEY(monitorId, date));
CREATE TABLE alert_state (
  monitorId TEXT PRIMARY KEY, lastLevel TEXT, lastAlertAt INTEGER, mutedUntil INTEGER);

-- 新增字段（迁移 1→2，带默认值；导出 schema JSON 供迁移测试）
```

### 8.4 测试与 CI

| 层 | 工具 | 覆盖 |
|---|---|---|
| 解析器 | JUnit + 资源 fixture | GLM ×3、DS ×5（CNY+USD、仅 USD、`is_available=false`、空数组、非 JSON） |
| 纯逻辑 | JUnit | `TrendMath`（充值识别、日均、可用天数）、`MoneyFormat`、`ResetText` |
| DAO / 迁移 | Robolectric + Room in-memory + `MigrationTestHelper` | v1→v2 迁移、rollup 聚合 |
| 页面截图 | Paparazzi（View）/ Roborazzi（Compose） | 5 页 × 深浅色 × 三态，作为 PR 门禁 |
| 小组件 | Robolectric 构建 `RemoteViews` 的轻量断言 + 手动截图清单 | 文案 / 进度值 |

CI（GitHub Actions）：`actions/checkout` → JDK 17 + Android SDK → `./gradlew assembleDebug lintDebug testDebugUnitTest` → 上传 debug APK；main 绿才允许打 tag。

### 8.5 UI 技术决策

| 选项 | 收益 | 代价 | 结论 |
|---|---|---|---|
| A. 留在 View 体系 + 自建组件库 | 零迁移成本 | 动效 / 主题 / 预览迭代慢；现有 696 行首页 Activity 继续膨胀 | 备选 |
| **B. 应用内页面迁 Compose，小组件保持 RemoteViews** | 动效与状态驱动 UI 天然契合；Material 3 + 自定义 token；深浅色预览；删除 ~3.5k 行 XML 的手工同步 | APK +2–3 MB；两套 UI 范式并存（小组件包已独立） | **采用** |

- 基线满足：Kotlin 2.0.21 → 使用 `org.jetbrains.kotlin.plugin.compose` 编译器插件；Compose BOM 2024.12+。
- 迁移顺序：**M1 添加流程（新建即 Compose）→ M2 设置页（最小）→ 详情页 → 首页**；每迁一页删对应 XML 与 `findViewById`。
- 数据层（Room / Repository / RefreshEngine）不随 UI 范式变化，先于 UI 完成 `Flow` 化。

---

## 9. 项目控制

### 9.1 里程碑

| ID | 名称 | 范围 | 退出标准 | 预估 | 版本 |
|---|---|---|---|---|---|
| **M0** | 止血与基线 | §3.5 清单 1/2/3；告警条去重；遗留实例「重新绑定」；清理陈旧 `strings`；README 已知限制更正；CI + 解析器单测 | CI 绿；解析器单测 ≥ 8；无 `%`/`¥` 混用 | 2–3 天 | 1.15.1 |
| **M1** | DS 一等公民 | §3.2 三步引导（Compose）；§3.3 主卡 v2；§3.4 `daily_rollup` + 燃尽；§3.5 全部；小组件余额型着色与「今日 / 约 N 天」 | §3.6 验收全过；真机 Open 实测 | 1 周 | 1.16 |
| **M2** | 设计系统 v2 + 动效 | §5 token 合并、组件库、品牌标；§6 动效落地；Compose 迁移设置 / 详情 / 首页；DESIGN.md 重写 | DESIGN.md 与代码一致；5 页三态截图入库 | 1.5–2 周 | 1.17 |
| **M3** | 预警与通知 | `AlertNotifier`（阈值跨越、燃尽 < N 天、停用）；通知权限流程；冷却 / 免打扰 / 静音 | 通知可开关、可冷却、可点进详情 | 3–4 天 | 1.18 |
| **M4** | 更多来源 | §4.1 SourceSpec；§4.5 旧链路合并；OpenRouter、硅基流动（验证后）；用量型版式（若接 Admin Key 来源） | 新增 ≥ 2 来源，UI 零改动 | 1 周 | 1.19 |
| **M5** | 打磨与发布 | 小组件 v2 全规格；导出 / 导入；关于页；冷启动 < 1s；vivo 实测；截图基线 | 发版清单完成；2.0 | 1 周 | 2.0 |

执行进度（2026-12-22 第七轮）：M0 ✅；M1 ✅（§3.2 三步引导 Compose + MuMu 实测步骤 1/2 与 AUTH 错误态；§3.3/3.4/3.5 前轮落地；小组件余额型——实例阈值状态色、进度条隐藏、wide/medium 燃尽行「今日 −¥x · 约 N 天」、large 状态行附带——1.17 落地；余额型真值回归待真 Key）；M3 核心 ✅（设置页开关并入 M2）；M2 ✅（1.19–1.20：QB.* token 层 + 六态语气 + QB.Brand 品牌色 + 矢量标 + 组件库 + QB.Motion 动效 + 设置 / 详情 / 首页 Compose + DESIGN.md 唯一真源）；M4 部分 ✅（R3 / 1.22：SourceSpec + SourceRegistry 数据化、UI 平台分支清零、OpenRouter / 硅基流动接入 + 品牌矢量标 + 解析 fixture 单测 9 例；R4 / 1.23 Moonshot 接入；R5 / 1.24 §4.5 旧链路合并完成——GlmAdapter 内置 HTTP + 解析、QuotaApi / QuotaSource / DeepSeekParser 删除、QuotaStore→WidgetPrefs 零迁移、v9 直升迁移修正；端点真 Key 全字段验证仍未做，穿插挂账）；M5 部分 ✅（R6 / 1.25：1×1 余额大金额、2×2 多实例四格版式、4×2 余额 7 天面积图、全规格点击直达详情；R7 / 1.26：2×1 迷你趋势、2×2 单实例余额专用卡（大金额 + 面积图 + 四格指标带）、sparkBitmap / balanceBurn 重构收敛；剩「约 N 天」角标 / 页头摘要行 / 导出导入 / 关于页 / 2.0 收口）。依赖不变。

下轮排期（2026-12-22 规划；版本按实际消耗重映射，M1/M3 已占 1.16–1.18）：

| 轮次 | 版本 | 范围 | 关键退出标准 |
|---|---|---|---|
| R1 | 1.19 | M2 地基：`QB.*` token 合并（六态语义色 + 来源品牌色）、品牌矢量标（ic_source_glm / ic_source_deepseek）、组件库首批（BrandBadge / StatusChip / StatTile / SectionCard / MetricRow / Sparkline / 按钮组）、设置页迁 Compose、DESIGN.md 重写为唯一真源 | DESIGN.md 与代码一致；设置页零 XML —— ✅ 已达成（1.19 已发） |
| R2 | 1.20 | M2 收口：`QB.Motion` 动效落地（tnum 数字滚动、刷新骨架、内联通知替代 Toast、状态胶囊过渡）、详情页与首页迁 Compose、主卡→详情共享元素、减少动效开关、5 页 × 深浅色 × 三态截图入库 | 全应用 Toast 清零；截图 15 张入库 |
| R3 | 1.21 | M4：`SourceSpec` + `SourceRegistry`、`MonitorMetric` v2（kind + currency）、Adapter 契约 v2（suspend fetch + `AdapterError` 分类）、旧链路合并（GlmAdapter 内置 HTTP+解析、QuotaStore→WidgetPrefs）、OpenRouter / 硅基流动接入（端点真 Key 验证后才进 Adapter） | 新增 ≥2 来源且 UI 零平台分支；解析器 fixture 单测全绿 —— ✅ 核心已达成（实发 1.22：注册表数据化 + 双新来源 + UI 零分支 + 9 例单测；MonitorMetric v2 / Adapter 契约 v2 / 旧链路合并 / 真 Key 端点验证顺延为 R4 前置） |
| R4 | 2.0 | M5：小组件余额型全规格新版式（1×1 大金额、2×1 徽标+迷你趋势、2×2 四格、4×1 燃尽行、4×2 面积图 Bitmap）、卡片点击直达实例详情、导出导入（不含 Key）、关于页、冷启动 <1s、vivo 实测、截图基线 | 发版清单完成，2.0 发布 —— 实际 R4 发 1.23 Moonshot（§4.4 ③），M5 顺延 |
| R5 | 1.24 | M4 收尾：§4.5 旧链路合并（GlmAdapter 内置 HTTP + 解析、删 QuotaApi / QuotaSource / DeepSeekParser / detailText、QuotaStore→WidgetPrefs 零迁移、v9 直升迁移并入 ensureMigrated 头部、组件刷新判断改库状态、DeepSeekParserTest→DeepSeekAdapterTest） | 五来源单链路；`testDebugUnitTest` 全绿；升级零迁移 —— ✅ 已达成（1.24 已发） |
| R6 | 1.25 | M5 第一批：§7 余额型版式 1×1 大金额 / 2×2 多实例四格（≥2 实例切网格、点击直达详情、余格空位）/ 4×2 余额 7 天面积图（折线 + 填充，样本 <2 隐藏）/ 六规格卡片主点击直达实例详情 | `testDebugUnitTest` 全绿；单实例规格行为不变 —— ✅ 已达成（1.25 已发） |
| R7 | 1.26 | M5 第二批：§7 2×1 余额迷你趋势（进度条位 7 天折线）、2×2 单实例余额专用卡（大金额 + 面积图 + 四格指标带：预警线 / 距预警 / 今日 / 可用）、`sparkBitmap` / `balanceBurn` 重构收敛三处重复 | `testDebugUnitTest` 全绿；百分比型行为不变 —— ✅ 已达成（1.26 已发；「约 N 天」角标 / 页头摘要行顺延 R8） |
| R8 | 1.27 | M5 第三批：§7 双模式——主指标 AMOUNT 走计费模式（金额 / 今日消耗 / 约 N 天 / 预警线，禁 %、圆环、进度条、倒计时），窗口型走余量模式；新增 `widget_billing_detail/small/wide/large` + buildBilling* 4 个 + sparkBitmap thresholdY；删除 4×2 中尺寸 | `testDebugUnitTest` 全绿 —— ✅ 已达成（1.27 已发） |
| R9 | 1.28 | 按用户反馈只保留 4×2 大尺寸（余量 / 计费两种模式）；删除 2×1 / 1×1 / 2×2 / 4×1 四规格（provider / layout / info / 预览 / 字符串），onReceive 广播与 advanceAutoCarousel 并入 QuotaWidgetLargeProvider；修复 4×2 余额卡片空白（buildBillingLarge 对 ImageView 调 setTextColor） | build 成功 + `testDebugUnitTest` 全绿 —— ✅ 已达成（1.28 已发） |
| R10 | 1.29 | 修复 4×2 余额（计费）大卡仍空白：lint `RemoteViewLayout` 指出 `widget_billing_large.xml` 用了 RemoteViews 不允许的 `<View>` 分隔线 → 实例化抛异常、只剩系统 loading 占位；换 `LinearLayout` 分隔线（同 widget_quota_large） | lintDebug 0 error + build 成功 + `testDebugUnitTest` 全绿 —— ✅ 已达成（1.29 已发） |
| R11 | 1.30 | M5 视觉：Fluid Glass 规范（v1.28+）落地——QBFluid 色板 / 液位映射 / 语义色 / 字阶 / 动效参数；QBFluidLevel · QBFluidBar · QBFluidRing 接入首页 Hero 与详情页 | `testDebugUnitTest` 全绿；余额型无 % / 圆环 / 进度条 / 倒计时 —— ✅ 已达成（1.30 已发） |
| R12 | 1.31 | M5 数据管理：ConfigBackup 导出 / 导入（schema quota-board/config · 永不含 Key）+ 设置页「数据」分组 + 清空历史 | `testDebugUnitTest` 全绿；导出 JSON 无 Key 字段 —— ✅ 已达成（1.31 已发） |
| R13 | 1.32 | 修复 1.20 Compose 回归：首页监控总览列表末尾 + 设置页「监控管理」补回「+ 添加监控」入口 | 列表非空时首页可直达 AddMonitorActivity；build 成功 —— ✅ 已达成（1.32 已发） |
| R14 | 1.33 | M5 可视化洞察：TrendMath heat / spike / forecast / spentSince + QBHeatCalendar · QBForecastSpark · 详情页「数据洞察」卡 · 首页「近 24 小时消耗榜」 | `testDebugUnitTest` 全绿；build 成功 —— ✅ 已达成（1.33 已发） |
| R15 | 1.34 | 余量型按周额度：Trend 加 weeklyPct（Room v2 迁移）→ 详情页热力日历 / 异常 / 预测改用周窗口；消耗榜纳入余量型「本周周额度已用 %」 | `testDebugUnitTest` 全绿；build 成功 —— ✅ 已达成（1.34 已发） |
| R16 | 1.35 | 新来源：OpenCode Go（Go 套餐三窗口 + Console 预算）+ Command Code（5 小时 / 每周窗口 + 积分余额） | `testDebugUnitTest` 全绿；build 成功 —— ✅ 已达成（1.35 已发） |
| 穿插 | — | 余额型真值回归（真 Key 全字段验证 + 燃尽手算核对，R3 前完成，为解析器重写锁回归基线）；GLM 真实 schema 全字段验证；vivo 后台冻结抽测 | `last_error` 为空，fixture 与真值一致 |

顺序理由：M2 先于 M4（铁律「扩来源排在视觉体系之后」，否则每个新来源复制半成品体验）；真值回归提前到 R3 前（解析器要进新契约重写，先锁行为基线再迁移）。

依赖：M1 依赖 M0；M2 可与 M3 并行；M4 依赖 M2（组件库到位后才扩来源）；M5 收口。

### 9.2 完成定义（DoD，每个提交）

- 功能：空 / 载入 / 错误三态齐全；深浅色；阈值单位随指标类型；小组件同步刷新。
- 文案：无硬编码字符串；无 `%` / `¥` 混用；平台描述覆盖全部已接来源。
- 工程：`.\build.ps1 assembleDebug` 与 `lintDebug` 通过；新增纯逻辑有单测；无 `Thread{}` 新增。
- 文档：CHANGELOG 顶部条目；README 状态（若功能变化）；DESIGN.md（若视觉变化）；版本号只在 `app/build.gradle.kts` 改。
- 提交：`feat:` / `fix:` / `docs:` / `chore:` 前缀，一句话；完成后 `git push origin main`。

### 9.3 优先级法则

RICE-lite：Reach（多少实例受益）× Impact（是否回答三问之一）× Confidence（端点 / 方案已验证）÷ Effort。

排序铁律：**正确性（单位 / 状态 / 文案）→ DS 闭环 → 视觉体系 → 扩来源**。扩来源永远排在 DS 闭环之后。

### 9.4 范围控制

- 每个里程碑最多 5 个功能点，超出进 §10 backlog。
- 冻结：里程碑最后 20% 时间只修 bug。
- v2 周期「不做」：账号系统 / 云同步、遥测、内购、iPad 专版、多语言（先中英）。

### 9.5 风险

| 风险 | 概率 | 影响 | 对策 |
|---|---|---|---|
| DS 无用量接口，燃尽只能靠余额差 | 高 | 中 | §3.4 规则明确 + 充值识别 + 「约」措辞；足以回答「够撑多久」 |
| 第三方端点变更 | 中 | 高 | 解析器 fixture 单测；错误分类可执行；失败文案不裸抛异常 |
| vivo 后台冻结 | 高 | 中 | WorkManager 兜底 + 小组件点击触发刷新 + 「截至 HH:mm」标注 |
| Compose 学习 / 迁移成本 | 中 | 中 | 分阶段（添加页先行）；组件库规格与 View 实现等价可回退 |
| 阈值通知打扰 | 中 | 中 | 仅跨越时触发 + 冷却 + 免打扰 + 静音 24h |
| RemoteViews 限制 | 高 | 低 | 版式按能力设计，不依赖动画 |

### 9.6 版本与发版

- patch：修复与文案；minor：里程碑功能；major：Compose 迁移完成 / schema 大版本。
- 每个里程碑 = 1 个 minor 发版 + CHANGELOG 条目 + README 状态 + `screenshots/` 更新。
- 发版清单：版本号 → CHANGELOG → README → `.\build.ps1` → 真机安装 → 截图 → commit / push → tag `vX.Y.Z`。

### 9.7 度量（本地、零遥测）

- 刷新成功率与耗时：详情页「最近 N 次」可见；调试面板显示冷启动 / 刷新耗时。
- 验收机型：vivo 主力机 + Pixel 模拟器各一套截图（深浅色）。

---

## 10. Backlog（本轮不承诺）

- 90 天趋势 / 月度账单导出 CSV
- 应用内多币种切换动画与汇率换算
- 长按图标快捷方式「添加监控」
- Quick Settings Tile「全部刷新」
- Android 15 锁屏小组件
- 英文 locale
- 剪贴板识别到 Key 时建议「添加监控」（需用户确认）
- 用量型来源（OpenAI / Anthropic Admin Key）日成本版式

---

## 附：决策记录（ADR 简表）

| # | 决策 | 状态 |
|---|---|---|
| ADR-01 | 余额型来源不伪造百分比；以金额 + 预警线（元）展示 | 已定（v12），保持 |
| ADR-02 | 应用内 UI 迁 Compose；小组件保持 RemoteViews；迁移顺序 添加 → 设置 → 详情 → 首页 | 本轮采纳 |
| ADR-03 | 燃尽分析基于余额差 + 充值识别，数据落 `daily_rollup`，UI 标「约」 | 本轮采纳 |
| ADR-04 | 来源注册数据化（`SourceSpec`），UI 内禁止平台分支 | 本轮采纳 |
| ADR-05 | 零遥测；度量仅本地可见 | 已定，保持 |
| ADR-06 | 状态色（六态）与品牌色解耦；token 合并为 `QB.*`，DESIGN.md 为唯一真源 | 本轮采纳 |
| ADR-07 | 刷新结果用内联通知替代 Toast；通知系统独立为 M3 | 本轮采纳 |

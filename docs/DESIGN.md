# UI 设计规范（DESIGN）— 唯一真源（v1.19 起）

> 本文是 QB 设计系统（M2）的**唯一真源**：Compose 侧 token 取值以 `ui/QB.kt` + `ui/QBTheme.kt` 为准，本文与之同步维护；XML 侧 `dimens.xml` 是 QB.* 的镜像（View 页迁移期过渡层）。规范与代码不一致时，以仓库代码为准并回写本文。
> 设计关键词不变：**清爽、克制、现代、轻盈、有呼吸感、数据可视化**。里程碑与排期见 [ROADMAP.md](ROADMAP.md)，逐版变更见 [../CHANGELOG.md](../CHANGELOG.md)。

## 1. 设计原则

1. 数据是第一视觉焦点：数字 > 标签，数值一律 tabular-nums。
2. 统一设计语言：颜色、字号、圆角、间距全部 token 化（`QB.*`），组件不持硬编码色。
3. 轻量不花哨：微动效只做「数据变化反馈」，不做装饰性动画（动效 token 归 R2 的 `QB.Motion`）。
4. 信息层级清晰：主数据 → 辅助数据 → 状态信息。
5. 深浅色双主题同构；小组件另有独立调色板（见 §6）。

## 2. Token 正典（QB.*）

### 2.1 主题色（QBColors · ui/QBTheme.kt）

| Token | 用途 | Light | Dark |
|---|---|---|---|
| bg | 页面底色 | #F3F4F0 | #13160F |
| surface | 卡片 / 弹层 | #FFFFFF | #1B1F17 |
| ink | 主文字 | #20251F | #EDEFE7 |
| muted | 次要文字 | #8A9184 | #96A08C |
| caption | 说明文字 | #9AA08F | #7C8773 |
| stroke | 描边 / 分割 | #EDF0E9 | #282D22 |
| tile | 灰砖底（次按钮 / 徽章底） | #E9ECE5 | #20251B |
| inputBg | 输入框底 | #F8FAFC | #20261C |
| btn | 主按钮 / 实时强调 | #8FC84C | #8FC84C |
| btnInk | 主按钮深字（双主题同值） | #1E2A15 | #1E2A15 |
| success / successSoft | ok 绿 / 软底 | #139D76 / #E4F5EC | #139D76 / #22301C |
| warn / warnSoft | low 琥珀 / 软底 | #B26B1F / #FBF1E2 | #E3A85C / #2E2517 |
| err / errSoft | warn 红 / 软底 | #C2503F / #FAE9E5 | #F09482 / #33231F |
| debt / debtSoft | debt 深红 / 软底 | #9E3223 / #F7E4E0 | #F0715C / #2B1D19 |
| fail / failSoft | fail 灰红 / 软底 | #A08580 / #F2EAE8 | #C4A9A3 / #2E2624 |
| runSoft | running 软底 | #E4EFD8 | #232B16 |

> v1.17 及以前的 ui_* / app_* 冷调色板为遗留层：仅旧 View 页引用，随页面迁移逐步删除（R2）。hb_* 保留给现行 View 页与小组件。**不要在新代码里引用 ui_* / app_***。

### 2.2 状态语义（QBState → QBColors.stateTone）

六态 = ok / low / warn / debt / fail / running；每态给 fg（文字/图标）+ soft（胶囊底）+ ring（描边，自动 = fg @ 35%）。

| 态 | fg token | soft token | 语义 |
|---|---|---|---|
| OK | success | successSoft | 充足 / 验证通过 |
| LOW | warn | warnSoft | 偏低（阈值内缓冲） |
| WARN | err | errSoft | 触发预警 / 欠费 |
| DEBT | debt | debtSoft | 深度欠费 / 强风险（1.20+ 详情页启用） |
| FAIL | fail | failSoft | 刷新失败 / 不可用 |
| RUNNING | btn | runSoft | 刷新中 / 实时 |

阈值语义（何时判为 low/warn/debt）以 [ROADMAP.md](ROADMAP.md) §2.2 状态机为准；本文只管视觉映射。

### 2.3 来源品牌色（QB.Brand）

| 来源 | 主色（徽标圆底，双主题同值） | 软底 Light | 软底 Dark | 矢量标 |
|---|---|---|---|---|
| GLM | #4266F5（`qb_brand_glm`） | #EAEFFF | #223046 | `drawable/ic_source_glm.xml`（四角星光·白） |
| DeepSeek | #4D6BFE（`qb_brand_ds`） | #EAF0FF | #242E4A | `drawable/ic_source_deepseek.xml`（鲸鱼剪影·白+品牌色眼点） |
| OpenRouter | #6E56CF（仅注册表常量） | #EFECFB | #251F3D | `drawable/ic_source_openrouter.xml`（路由风筝·白+品牌色定位点） |
| 硅基流动 | #1E6FFF（仅注册表常量） | #E8F1FF | #16294A | `drawable/ic_source_siliconflow.xml`（三条流动线·白） |
| Moonshot (Kimi) | #141414 近黑（仅注册表常量；深色底靠白标反白） | #EDEDF0 | #26262B | `drawable/ic_source_moonshot.xml`（新月·白 evenOdd 剪出） |

取值一律 `QB.Brand.fg(sourceId)` / `QB.Brand.soft(sourceId, dark)`；`QB.Brand` 按 `adapter/SourceSpecs.kt` 的 `SourceRegistry` 查表（1.22 起 UI 不再写平台 when 分支），未知来源回退 GLM 蓝。XML 侧品牌色仅 `qb_brand_*` 两个（View 页/小组件过渡用）；新来源颜色与图标只进注册表，不新增 XML token。

### 2.4 间距 / 圆角 / 字号

- 间距 `QB.Space`：s1=4 / s2=8 / s3=12 / s4=16 / s5=20 / s6=24 dp（镜像 `space_1..6`）。
- 圆角 `QB.Radius`：small=8 / button=12 / input=12 / card=16 / xl=20 dp（镜像 `radius_*`）。
- 字阶 `QB.Type`：display=32 / title=22 / section=16 / body=14 / caption=12 sp（镜像 `text_*`）；数值一律 `QB.Type.numeric(size)`（tabular-nums）。
- 字重：主数字 bold；标签 regular/medium；区块标题 semibold。

## 3. 组件库首批（ui/components/QBComponents.kt）

| 组件 | 规格 | 1.19 落点 |
|---|---|---|
| QBSectionCard(title?, action?) | surface + 1dp stroke + radius_card + padding s4，标题行右挂动作位 | 设置页全部区块；添加页私有 `Card` 已委托 |
| QBStatTile(label, value, valueTone?) | 灰砖底 + radius_input，标签 caption，数值 14sp tnum | 组件就绪，首页迁移时启用 |
| QBMetricRow(label, value, secondary?, valueTone?) | 标签 caption 左 / 数值 14sp tnum 右 | 组件就绪，详情页迁移时启用 |
| QBStatusChip(state, label, actionLabel?, onAction?) | 六态软底胶囊，右挂小动作（重试等） | 组件就绪 |
| QBBrandBadge(sourceId, size=32dp) | 品牌色圆底 + 来源矢量标 | 添加页平台卡片（24dp） |
| QBSparkline(points, stroke?, fill) | 36dp 高归一化折线，可选渐变面积 | 组件就绪（View 版 SparklineView 迁移后退役） |
| QBPrimaryButton(text, enabled, height=48dp) | 柔绿底 + 深字，禁用灰砖 | 设置页；添加页私有主按钮已委托（52dp 保持原高） |
| QBSecondaryButton | 灰砖底 + 主字 | 组件就绪 |
| QBDangerButton | 红软底 + 红字 | 组件就绪 |
| QBSegmented(options, selectedIndex) | 等宽分段，选中柔绿+深字，未选灰砖+弱字 | 设置页主题 / 不透明度 |

## 4. 页面状态（迁移台账）

| 页面 | 实现 | 状态 |
|---|---|---|
| 设置 SettingsActivity | **Compose 全量**（1.19）：QBSectionCard ×3 + QBSegmented ×2 + QBPrimaryButton；刷新结果走卡内内联通知（4.5s 自动清除），Toast 清零；activity_settings.xml 已删 | ✅ |
| 添加 AddMonitorActivity | Compose（1.16 起），1.19 接入 QBBrandBadge + 私有组件委托共享库；token 核对已随 1.20 完成 | ✅ |
| 首页 QuotaConfigActivity（View） | 迁 Compose（**1.20** 落地，主页 + 管理合一；1.21 起 Hero 按监控类型二选一） | ✅ |
| 详情 MonitorDetailActivity（View） | 迁 Compose + 六态启用（**1.20**）；1.21 余量副窗口重排 + 24h 趋势图（QBSparkline + 语气 chip） | ✅ |
| 绑定 WidgetConfigActivity（View） | 迁 Compose（**1.20** 收口） | ✅ |

## 5. 动效规范（ui/QBMotion.kt · 1.20 已实现）

| 场景 | 时长 | 效果 |
|---|---|---|
| 页面切换 | 240/200ms | 共享 X 轴（qb_enter/exit/qb_pop_enter/qb_pop_exit：新页右滑入 24%，旧页轻移淡出） |
| 快速反馈 | 150ms | FAST 档（chip / 开关等小状态） |
| 进度条 / 迷你趋势线 | 500ms | BAR 档数值动画 |
| 数字变化 | 600ms | NUMBER 档计数（tnum 不抖动） |
| 圆环 | 650ms | GAUGE 档扫过动画 |
| 刷新反馈 | 2.2s 自动回 | 刷新中… → ✓ 已更新 / ⚠ 更新失败 |
| 减少动效 | — | 设置开关 + 系统动画时长=0 均生效；qbAnimated* 瞬时落位（snap） |

## 6. 小组件（5 种规格 × 两种模式，视觉独立层）

> v1.27 起：主指标 `MetricType.AMOUNT`（余额型）→ **计费模式**（只谈钱：金额 / 今日消耗 / 约 N 天 / 预警线，不出现 %、圆环、进度条、倒计时）；
> 其余（窗口型百分比）→ **余量模式**。5 种规格各有 `widget_*`（余量）与 `widget_billing_*`（计费）两套 layout，按主指标自动选。4×2 中尺寸已删除。

| 规格 | provider | 余量 layout / 计费 layout | 内容（余量 → 计费） |
|---|---|---|---|
| 2×1 详细 | QuotaWidgetProvider | widget_quota_detail / widget_billing_detail | 大字剩余%、剩余/总量、重置倒计时、周窗口小字 → 大金额 + 今日 −¥ · 约 N 天 + 预警线 + ⟳ |
| 1×1 圆环 | QuotaWidgetSmallProvider | widget_quota_small / widget_billing_small | 圆环 + 中央 % → 大金额 + 约 N 天（无圆环） |
| 2×2 | QuotaWidgetDashboardProvider | widget_quota_dashboard / widget_balance_dash | 品牌标 + 大 % 圆环 + 窗口摘要 → 余额专用卡（大金额 + 7 天面积 + 四格指标带） |
| 4×1 横条 | QuotaWidgetWideProvider | widget_quota_wide / widget_billing_wide | % + 进度条 + 倒计时 → 金额 + 7 天 spark（含阈值线）+ 燃尽行 |
| 4×2 大尺寸 | QuotaWidgetLargeProvider | widget_quota_large / widget_billing_large | 圆环 + 双窗口完整指标 → 大金额 + 约 N 天 + 7 天面积 + 指标行 |

- 小组件走 RemoteViews + `widget_*` res 调色板 + `WidgetStyle.palette(context)`（主题 AUTO/LIGHT/DARK × 不透明度 80/94/100），**不经 QBColors**；全规格新版式（含品牌矢量徽标进 RemoteViews）归 2.0 的 M5。
- 绑定统一走 `WidgetConfigActivity`（单实例或总览聚合 ≤8 实例）；根布局 `widget_layout_anim` 入场；点击主体开首页，刷新按钮带 60s 冷却。
- 金额符号一律经 `QuotaFormat.moneyUnit`（跟随实例币种），禁止硬编码 `¥`。

## 7. 信息架构（v12+ 多实例）

- `QuotaConfigActivity`（首页 / Launcher）：统计头 + 来源筛选 + 实例卡片列表。
- `AddMonitorActivity`：平台选择 → Key 显隐输入 → 保存前 fetch 验证。
- `MonitorDetailActivity`：指标行 / 近 24h 折线 / 刷新历史 20 条 / 编辑名与阈值 / 启停删除。
- `WidgetConfigActivity`：桌面小组件绑定（单实例或总览聚合）。
- `SettingsActivity`：外观（主题三档 + 不透明度三档）+ 立即刷新全部 + 关于（**Compose，1.19 起**）。
- 数据层 Room 多实例，Key AES-256-GCM 加密（架构总览见 [../README.md](../README.md)）。

## 8. 验收清单（1.19）

- [x] `QB.*` token 层成立：间距/圆角/字号/品牌色集中（ui/QB.kt），QBColors 含六态语气。
- [x] 品牌矢量标落地（ic_source_glm / ic_source_deepseek），设置页零 XML（activity_settings.xml 已删）。
- [x] 组件库首批 10 件入库，设置页为首个全量消费者；添加页徽标 + 组件委托。
- [x] Toast 清零（设置页内联通知）；本文与代码一致（token 表逐值核对）。
- [x] 首页 / 详情 / 绑定迁 Compose、QB.Motion 动效、六态 UI 全面启用（1.20 落地；1.21 补 Hero 去重 / 详情余量重排 / 24h 趋势图）。

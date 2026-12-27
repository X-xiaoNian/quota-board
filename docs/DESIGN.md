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

### 2.1 主题色（QBColors · ui/QBTheme.kt · v1.36 Design System v3）

> v1.36 起彻底统一 `QBTheme`、`QBFluid` 与 `WidgetStyle` 为同一套「Porcelain & Obsidian（冷瓷白 / 深曜石）」色板，并在设置页联动控制 App 本体与 4×2 桌面小组件。

| Token | 用途 | Light（冷瓷白） | Dark（深曜石） |
|---|---|---|---|
| bg | 页面底色（L0 画布） | #F3F6FA | #0A0E14 |
| surface | 卡片 / 列表（L1 承载） | #FFFFFF | #121821 |
| surfaceElevated | Hero / 浮层卡（L2 景深） | #FFFFFF + 柔影 | #171F2B + 顶边微光 |
| tile / inputBg | 内嵌指标砖 / 轨道 / 输入底（L3） | #EDF1F7 | #1C2432 |
| ink / secondary / muted / caption | 文字四阶 | #0F172A / #475569 / #64748B / #8594A9 | #F1F5F9 / #CBD5E1 / #94A3B8 / #64748B |
| stroke | 标准描边 / 分割线 | #E3E9F2 | #232C3B |
| glassTop / glassBottom | 玻璃浮层 1dp 垂直高光边 | #FFFFFF@90% → #D6E0EE@60% | #FFFFFF@18% → #FFFFFF@3% |
| btn / btnInk | 主动作按钮（默认晴海清青，随 5 套预设切换） | #0EA5E9 / #FFFFFF | #38BDF8 / #062030 |
| chipSelectedBg / Border / Ink | 浅色柔和选中胶囊 / 顶栏强调图标底 | #E0F2FE / #7DD3FC / #0369A1 | #0F2B3D / #38BDF8@55% / #38BDF8 |
| brand / brandSoft | 品牌强调 / 软底（支持 5 套预设：晴海清青 / 青翠森语 / 星际钴蓝 / 暮光紫藤 / 暖阳陶土） | #0284C7 / #E0F2FE | #38BDF8 / #0F2B3D |
| success / successSoft | ok 翡翠绿 / 软底 | #059669 / #E6F7F1 | #34D399 / #102924 |
| warn / warnSoft | low 琥珀橙 / 软底 | #B45309 / #FEF5E7 | #FBBF24 / #2D2312 |
| err / errSoft | warn 珊瑚红 / 软底 | #DC2626 / #FEECEE | #FB7185 / #30181D |
| debt / debtSoft | debt 深红 / 软底 | #991B1B / #FDE2E2 | #F87171 / #3B161C |
| fail / failSoft | fail 板岩灰 / 软底 | #64748B / #F1F5F9 | #94A3B8 / #1E2530 |
| runSoft | running 冰青软底 | #E0F2FE | #0E2838 |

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

## 6. 小组件（仅 4×2 大尺寸，两种模式，视觉独立层）

> v1.28 起只保留 4×2 大尺寸一个规格（2×1 详细 / 1×1 圆环 / 2×2 / 4×1 横条及其计费版式已按用户反馈删除）。
> 同一规格按主指标类型自动选版式：`MetricType.AMOUNT`（余额型）→ **计费模式**（只谈钱：金额 / 今日消耗 / 约 N 天 / 预警线，不出现 %、圆环、进度条、倒计时）；
> 其余（窗口型百分比）→ **余量模式**。两套 layout：`widget_quota_large` / `widget_billing_large`，按主指标自动选。

| 规格 | provider | 余量 layout / 计费 layout | 内容（余量 → 计费） |
|---|---|---|---|
| 4×2 大尺寸 | QuotaWidgetLargeProvider | widget_quota_large / widget_billing_large | 圆环 + 双窗口完整指标 → 大金额 + 约 N 天 + 7 天面积 + 指标行（今日 / 日均 / 今日充值 / 预警线） |

- 小组件走 RemoteViews + `widget_*` res 调色板 + `WidgetStyle.palette(context)`（主题 AUTO/LIGHT/DARK × 不透明度 80/94/100），**不经 QBColors**。
- 绑定统一走 `WidgetConfigActivity`（单实例或总览聚合 ≤8 实例）；根布局 `widget_layout_anim` 入场；点击主体开首页，刷新按钮带 60s 冷却。
- 金额符号一律经 `QuotaFormat.moneyUnit`（跟随实例币种），禁止硬编码 `¥`。
- `buildBillingLarge` 不得对 ImageView（`btn_bl_refresh`）调 `setTextColor`——RemoteViews 会按 TextView 强转，整个卡片空白（1.28 修复）。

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

## 9. Fluid Glass 视觉与动效（v1.30，`ui/QBFluid.kt` + `ui/components/QBFluidViz.kt`）

> 定位 **Kinetic Fluid Glass（动能液态玻璃）**：通透但不飘、灵动但不吵。
> 核心原则：**余额型（AMOUNT）保持克制** —— 不出现 %、圆环、进度条、倒计时，统一用「液面高度 + 柔和波纹线」；
> **窗口型（QUOTA）** 可用液态圆环（QBFluidRing）与能量条（QBFluidBar）。

### 9.1 色板（`QBFluid.light` / `QBFluid.dark`）

| Token | Light | Dark | 用途 |
|---|---|---|---|
| surfaceCanvas | #F3F6FA | #0B0F14 | 页面底层画布 |
| glassBase | #FFFFFF | #121821 | 卡片底色（叠用户不透明度档位） |
| glassStrokeTop | #FFFFFF @85% | #FFFFFF @22% | 顶部 1dp 高光描边（渐变起点） |
| glassStrokeBottom | #D7E2EE @60% | #FFFFFF @4% | 底部描边（渐变终点） |
| glassShadow | #0F2942 @8% | #000000 @45% | 柔和弥散阴影 |
| textPrimary | #0E1726 | #EEF3F8 | 主金额 / 主百分比 / 标题 |
| textSecondary | #526075 | #94A3B8 | 日均消耗 / 燃尽说明 |
| textMuted | #7C8B9E | #64748B | 更新时间 / 冷却倒计时 |

不透明度档位（沿用设置页）：通透 80 → 0.80f，标准 94 → 0.94f（默认），不透明 100 → 1.00f；`QBFluid.alpha(percent)`。

### 9.2 语义色（`QBFluid.Tone(start, end, glow)`）

| 状态 | 渐变起点 | 渐变终点 | 辉光 | 触发 |
|---|---|---|---|---|
| HEALTHY | #22D3EE | #10B981 | #22D3EE @28% | 额度 > 40% 或 燃尽 > 7 天 |
| CAUTION | #FBBF24 | #F59E0B | #F59E0B @26% | 额度 21–40% 或 燃尽 4–7 天 |
| ALERT | #FB7185 | #EF4444 | #F43F5E @36% | 额度 ≤ 阈值（默认 20%）/ 转负 / 燃尽 ≤ 3 天 |
| STALE | #94A3B8 | #64748B | 无 | 刷新失败保留上次快照 |

`QBFluid.stateOf(percent, daysLeft, threshold = 20f, negative, failed)` → `QBFluid.toneFor(...)`；多信号取最坏。

### 9.3 液位映射（`QBFluid`）

- 窗口型 `quotaLevel(pct)`：`clamp(pct / 100, 0, 1)`；0 → 0（空液位，只留 2dp 底座描边）；`0 < level < 0.08` → 抬到 0.08；其余真实比例。
- 余额型 `amountLevel(balance, threshold)`：`safeCeiling = max(threshold × 5, balance)`；`balance <= 0` → 0；否则 `clamp(balance / safeCeiling, 0.08, 1)`；`warningLine = threshold / safeCeiling` 为 1dp 虚线「预警水位线」。
- 波纹（`QBFluid.Wave`）：正常 振幅 2.5dp / 波长 1.25× 卡宽 / 周期 4200ms；刷新 4.5dp / 1800ms（叠加 Shimmer）。小组件静态 5 档 0/20/45/75/100（`STATIC_LEVELS`，不在后台推进帧）。
- 组件：`QBFluidLevel`（液面）、`QBFluidBar`（能量条）、`QBFluidRing`（液态圆环）。
  接入：首页 Hero 额度卡（圆环 + 窗口能量条）、Hero 余额卡（液面 + 预警水位线）、详情页 AmountHero / PercentHero。

### 9.4 字阶（`QB.Typography`，全部 tnum）

| Token | 字号/行高 | 字重 | 字距 | 位置 |
|---|---|---|---|---|
| metricHero | 32/36 sp | Bold 700 | -0.5sp | 详情页主余额 / 2×2 大金额 |
| metricCard | 24/28 sp | SemiBold 600 | -0.3sp | 首页总览 / 2×1 · 4×1 主指标 |
| metricCompact | 18/22 sp | SemiBold 600 | -0.2sp | 1×1 主数值 |
| cardTitle | 15/20 sp | Medium 500 | 0 | 实例名称 / 平台标题 |
| body | 13/18 sp | Normal 400 | 0 | 燃尽说明 / 状态文案 |
| caption | 11/14 sp | Medium 500 | +0.2sp | 更新时间 / 标签 / 冷却倒计时 |

### 9.5 动效（`QBMotion`）

- 曲线：`springSnappy()` = spring(0.72, 420)；`springFluid()` = spring(0.80, 220)；`easeStandard()` = tween(280, FastOutSlowInEasing)；`easeExit()` = tween(180, FastOutLinearInEasing)。
- 时长：LIQUID 650（数字与液位联动）/ CARD_ENTER 320 + CARD_STAGGER 45 / LOADING_CYCLE 1400 / SUCCESS 900 / ERROR_SHAKE 320 / COOLDOWN_SECONDS 60。
- 无障碍：`rememberReducedMotion()` 开启时跳过波纹相位与入场位移，只留状态色与数值直切（0ms）。

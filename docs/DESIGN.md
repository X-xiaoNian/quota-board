# UI 设计规范（DESIGN）

> 目标：把工具感 UI 重做为一套统一、现代、轻量的视觉系统。设计关键词：**清爽、克制、现代、轻盈、有呼吸感、数据可视化**。
> 本文是设计规范与实现落点的对照（类 / 布局 / 资源名）。第 1–6 节基于 v5 建立的设计系统，仍是全局 token 与动效的权威来源；后续视觉演进（v1.15 首页重构等）见 [../CHANGELOG.md](../CHANGELOG.md)，规范与实现的偏差以仓库内布局与 `values/colors.xml` 为准。

## 1. 设计原则

1. 数据是第一视觉焦点：数字 > 标签。
2. 统一设计语言：颜色、字号、圆角、间距、阴影全部 token 化。
3. 轻量不花哨：微动效只做「数据变化反馈」，不做装饰性动画。
4. 信息层级清晰：主数据 → 辅助数据 → 状态信息。
5. 支持深色模式、动态字体、小屏。
6. 不改变业务逻辑（接口 / 解析 / 刷新 / 存储 / 权限）。

## 2. 设计 Token

### 2.1 颜色（values/colors.xml；values-night 同名深色）

| Token | 用途 | Light | Dark |
|---|---|---|---|
| ui_bg | 页面底色 | #F5F7FB | #0E1422 |
| ui_surface | 卡片 / 弹层 | #FFFFFF | #171F30 |
| ui_ink | 主文字 | #172033 | #ECF1FB |
| ui_muted | 次要文字 | #7B8496 | #93A0B8 |
| ui_line | 分割线 / 描边 | #E9EDF3 | #2A354C |
| ui_brand | 主色 | #4268F5 | #6C8CFF |
| ui_brand_2 | 辅助色 | #7655E8 | #8F7BFF |
| ui_success | 安全 / 充足 | #20A36A | #3DD69B |
| ui_warning | 偏低 | #E6A23C | #F1B94C |
| ui_error | 危险 / 低余量 | #E05252 | #FF7B7B |
| ui_surface_alt | 输入框底 | #F8FAFC | #111A2A |
| ui_brand_soft | 柔色胶囊 | #EAEFFF | #1A2440 |
| ui_ink_soft | 正文次级 | #4B5568 | #B2BED5 |
| ui_track | 进度条轨道 | #E9EDF3 | #2A354C |

小组件用同名 `widget_*` 系列：widget_bg / widget_stroke / widget_text / widget_muted / widget_accent / widget_track / widget_progress / widget_error / widget_warn / widget_good / widget_accent_2。主题与不透明度由 `WidgetStyle.palette(context)` 动态取色。

### 2.2 字号（values/dimens.xml）

- Display 32sp（`text_display`）/ 标题 22sp（`text_title`）/ 区块标题 16sp（`text_section`）/ 正文 14sp（`text_body`）/ 说明 12sp（`text_caption`）
- 小组件数据主数字：2×1 55sp、1×1 36sp、2×2 48sp、4×1 26sp、4×2 27sp、4×3 30sp（代码内直写，随尺寸）
- 字重：主数字 bold；标签 regular / medium；区块标题 bold。

### 2.3 圆角、间距、阴影

- `radius_xl` 20dp（大卡）、`radius_card` 16dp、`radius_input` 12dp、`radius_button` 12dp、`radius_small` 8dp
- 间距：`space_1` 4dp、`space_2` 8dp、`space_3` 12dp、`space_4` 16dp、`space_5` 20dp、`space_6` 24dp
- 卡片：ui_surface + 1dp ui_line stroke（不用大面积彩色 gradient）。

## 3. 首页（activity_quota_config.xml）

首页承载「余量总览 + 实例列表」，v12 后为多实例形态：

- 顶部：品牌标识 + 应用名 + 副标题 + 右上角设置入口。
- 统计头：监控实例数 / 启用数 / 异常数概览，GLM / DeepSeek 来源筛选。
- 实例列表（`monitor_card_item` / `item_home_other`）：额度型为圆环主卡（大百分比 + 剩余额度 + 重置倒计时），余额型为金额卡；点击卡片进入 `MonitorDetailActivity`。
- 刷新记录 / 刷新状态反馈内嵌于列表与状态区。

### 3.1 趋势与燃尽（1.16+）

- **余额趋势线**：`SparklineView`（自绘 Polyline，无第三方库），7 天余额快照折线，随主题着色；首页余额卡 `spark_home`（22dp 高）与详情页 `spark_detail`（34dp 高）共用组件。样本 < 2 个时整块隐藏。
- **燃尽预估行**：`今日消耗 ¥X · 日均 ¥Y · 还能用 N 天`（`burn_row_home` / `detail_burn_row`），数学由 `TrendMath` 提供：充值日不计日均、噪声级差分（±1% 总量）忽略、样本 < 2 天不显示预估；剩余 ≤ 7 天用 `ui_warning` 橙。
- **告警条**：`alert_bar` 三态——ok 时不渲染（不占版面）；warn / error 正文附带燃尽预估；refresh_fail 提供整条可点的「重试」。
- **币种符号**：金额一律经 `QuotaFormat.moneyUnit` 输出，符号跟随实例币种（¥ / $ / € / £ / JP¥），禁止硬编码 `¥`。

## 4. 小组件（6 种）

| 规格 | provider | layout | 内容 |
|---|---|---|---|
| 2×1 详细 | QuotaWidgetProvider | widget_quota_detail | 大字剩余%、剩余/总量、重置倒计时、周窗口小字、刷新键 |
| 1×1 圆环 | QuotaWidgetSmallProvider | widget_quota_small | 圆环 + 中央 % |
| 2×2 | QuotaWidgetDashboardProvider | widget_quota_dashboard | 品牌标 + 大 % 圆环 + 窗口摘要 + 状态 |
| 4×1 横条 | QuotaWidgetWideProvider | widget_quota_wide | % + 进度条 + 倒计时 + 刷新 |
| 4×2 中尺寸 | QuotaWidgetMediumProvider | widget_quota_medium | 大百分比 + 剩余额度 + 渐变进度条 + 摘要 |
| 4×3 大尺寸 | QuotaWidgetLargeProvider | widget_quota_large | 大百分比 + 双窗口完整指标 + 状态 + 刷新 |

- 绑定流程统一走 `WidgetConfigActivity`：选单个实例，或选总览聚合（≤8 实例等分卡片，按组件尺寸自适应渲染）。
- 所有 widget 根布局 `android:layoutAnimation="@anim/widget_layout_anim"`（进入淡入 + 上移）。
- 点击主体打开应用首页；刷新按钮直接刷新（实例级 60s 冷却）。
- 低余量 `⚠ 低余量`（≤ lowThreshold，默认 20%）；状态色：充足绿 / 一般蓝 / 低橙 / 危险红。

## 5. 动效规范

| 场景 | 时长 | 效果 |
|---|---|---|
| 页面进入 | 250–350ms | fade + 8–16dp 上移 |
| 卡片入场 | 300–400ms | fade + stagger 40–60ms |
| 数字变化 | 400–650ms | ValueAnimator 计数（与进度条联动） |
| 进度条 | 500–700ms | ObjectAnimator 宽度 |
| 展开 / 收起 | 250–300ms | height + alpha |
| 按钮 | 120–200ms | ripple / scale |
| 刷新反馈 | 2.2s 自动回 | 刷新中… → ✓ 已更新 / ⚠ 更新失败 |

## 6. 验收清单

- [x] 统一 token，无旧 style 硬编码色。
- [x] 深浅色完整（应用与小组件都跟随主题 / 不透明度设置）。
- [x] 6 种 widget 可添加、缩放、预览图存在。
- [x] 数字 / 进度条 / 折叠有动效；刷新四态反馈可用。
- [x] 功能（验证、刷新、60s 冷却、历史 20 条、阈值、host）未回退。

## 7. 信息架构（当前，v12+ 多实例）

- `QuotaConfigActivity`（首页 / Launcher）：统计头 + 来源筛选 + 实例卡片列表。
- `AddMonitorActivity`：平台选择 → Key 显隐输入 → 保存前 fetch 验证。
- `MonitorDetailActivity`：指标行 / 近 24h 折线 / 刷新历史 20 条 / 编辑名与阈值 / 启停删除。
- `WidgetConfigActivity`：桌面小组件绑定（单实例或总览聚合）。
- `SettingsActivity`：外观（主题三档 + 不透明度三档）+ 立即刷新全部 + 关于。
- 应用名「余量看板」；数据层 Room 多实例，Key AES-256-GCM 加密（架构总览见 [../README.md](../README.md)）。

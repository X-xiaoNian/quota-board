# GLM 余量桌面组件 · UI 设计规范（v5）

> 目标：把工具感 UI 重做为一套统一、现代、轻量的视觉系统。设计关键词：**清爽、克制、现代、轻盈、有呼吸感、数据可视化**。
> 本文同时记录实现落点（类 / 布局 / 资源名）。

## 1. 设计原则

1. 数据是第一视觉焦点：数字 > 标签。
2. 统一设计语言：颜色、字号、圆角、间距、阴影全部 token 化。
3. 轻量不花哨：微动效只做「数据变化反馈」，不做装饰性动画。
4. 信息层级清晰：主数据 → 辅助数据 → 状态信息。
5. 支持深色模式、动态字体、小屏。
6. 不改变已有业务逻辑（接口 / 解析 / 刷新 / 存储 / 权限）。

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

小组件用同名 `widget_*` 系列：widget_bg / widget_stroke / widget_text / widget_muted / widget_accent / widget_track / widget_progress / widget_error / widget_warn / widget_good / widget_accent_2。

### 2.2 字号（values/dimens.xml）

- Display 32sp（`text_display`）/ 标题 22sp（`text_title`）/ 区块标题 16sp（`text_section`）/ 正文 14sp（`text_body`）/ 说明 12sp（`text_caption`）
- 小组件数据主数字：2×1 55sp、1×1 36sp、2×2 48sp、4×1 26sp、4×2 27sp、4×3 30sp（代码内直写，随尺寸）
- 字重：主数字 bold；标签 regular / medium；区块标题 bold。

### 2.3 圆角、间距、阴影

- `radius_xl` 20dp（大卡）、`radius_card` 16dp、`radius_input` 12dp、`radius_button` 12dp、`radius_small` 8dp
- 间距：`space_1` 4dp、`space_2` 8dp、`space_3` 12dp、`space_4` 16dp、`space_5` 20dp、`space_6` 24dp
- 卡片：ui_surface + 1dp ui_line stroke（不用大面积彩色 gradient）。

## 3. 首页 / 配置页（activity_quota_config.xml）

- 取消旧「彩色渐变 hero」。顶栏：GLM 圆角标（`bg_brand_mark` #4268F5→#7655E8）+「GLM 余量」+ 副标题 + 右侧状态点 `status_dot` + 设置齿轮 `btn_settings`。
- 「余量总览」大卡：`quota_card_hourly` / `quota_card_weekly`：36sp 大数字 `tv_hourly_percent` / `tv_weekly_percent`，`tv_hourly_amount`「剩余 x / y」，ProgressBar `bar_hourly` / `bar_weekly`（max 100，剩余百分比），`tv_hourly_used`「已用 p%」，`tv_hourly_reset`「x 后重置」，顶部 `tv_hourly_name`。
- 账户状态卡 `account_status`：状态点 `status_dot`；`tv_account_status`（已连接 / 连接异常 / 未连接）、`tv_account_level`「等级 pro」、`tv_account_detail`、`tv_account_updated`「更新于 12:30」、`tv_account_auto`「每 15 分钟自动刷新」。
- 「连接设置」默认折叠：`settings_toggle` + `tv_settings_arrow` → `settings_content`。内容：`edit_key`（隐藏显示）、`btn_toggle_key`「显示 / 隐藏」、`edit_host`、`edit_threshold`、`btn_verify`、`btn_refresh`、`btn_clear`、`tv_status_message`。
- 「刷新记录」`history_section`：`tv_history`（默认最近 5 条）、`btn_history_toggle`「查看全部（n）」，`tv_history_empty`。
- 视觉层级：大数字（brand）> 标签（muted）> 状态（小字 muted）。
- 动效：整页内容 alpha 0→1 + 14dp 上移 320ms（5 组 45ms 错开）；百分比值 ValueAnimator 500ms；进度条 ObjectAnimator 600ms；折叠 260ms / 240ms；按钮 ripple。

## 4. 小组件（6 种）

| 规格 | provider | layout | 内容 |
|---|---|---|---|
| 2×1 详细 | QuotaWidgetProvider | widget_quota_detail | 大字剩余%、剩余/总量、重置倒计时、周窗口小字、刷新键 |
| 1×1 圆环 | QuotaWidgetSmallProvider | widget_quota_small | 圆环 + 中央 % + 5h |
| 2×2 小尺寸 | QuotaWidgetDashboardProvider | widget_quota_dashboard | GLM 标 + 5 小时窗口 + 大 % + 单进度条 + 状态 |
| 4×1 横条 | QuotaWidgetWideProvider | widget_quota_wide | % + 5h/周进度条 + 倒计时 + 刷新 |
| 4×2 中尺寸 | QuotaWidgetMediumProvider | widget_quota_medium | 5 小时 + 每周并排、两条进度条、更新时间 |
| 4×3 大尺寸 | QuotaWidgetLargeProvider | widget_quota_large | GLM 标识、两个完整指标、等级、更新时间、刷新 |

- 所有 widget 根布局 `android:layoutAnimation="@anim/widget_layout_anim"`（进入淡入 + 4dp 上移）。
- 点击整个 widget 打开配置页；右上刷新按钮直接刷新；2×1 点 % 可切主指标。
- 低余量 `⚠ 低余量`（≤ lowThreshold，默认 20%）；≥60% 绿 / 正常蓝 / 低橙 / ≤10% 红。

## 5. 动效规范

| 场景 | 时长 | 效果 |
|---|---|---|
| 页面进入 | 250–350ms | fade + 8–16dp 上移 |
| 卡片入场 | 300–400ms | fade + stagger 40–60ms |
| 数字变化 | 400–600ms | ValueAnimator 计数 |
| 进度条 | 500–700ms | ObjectAnimator 宽度 |
| 展开 / 收起 | 250–300ms | height + alpha |
| 按钮 | 120–200ms | ripple / scale |

## 6. 验收清单

- [x] 统一 token，无旧 style 硬编码色。
- [x] 深浅色完整。
- [x] 6 种 widget 可添加、缩放、预览图存在。
- [x] 数字 / 进度条 / 折叠有动效。
- [x] 功能（验证、刷新、60s 冷却、历史 20 条、阈值、host）未回退。
- [x] assembleDebug BUILD SUCCESSFUL（v5 产物）。

## 7. v9 信息架构（2026-12-19）

- 应用名：余量看板；首页 = QuotaConfigActivity（只读总览、账户状态、刷新记录，右上角齿轮 → 设置）。
- 设置页：独立 SettingsActivity（activity_settings.xml），分使用量来源（QuotaSourceCatalog，当前 glm，预留其他来源）、连接设置、关于 三个卡片。
- 设置页完全承接原折叠连接设置：API Key 显隐、API Host、低余量阈值、验证并保存、立即刷新、清除 Key、主题与不透明度。

## 8. v12 多实例监控（2026-12-20）

- 数据层（com.glmquota.widget.data）：Room 多实例——MonitorInstanceEntity / MonitorStatusEntity / MonitorSnapshotEntity / MonitorHistoryEntity / MonitorTrendEntity，MonitorDao（43 个 @Query/@Upsert/@Transaction 方法），MonitorRepository（homeRows / createMonitor / updateMonitor / moveMonitor / deleteMonitor 级联 / binding / history / trend / trimTrend）。API Key AES 加密存储（MonitorKeyVault），后台明文仅驻内存。
- 刷新引擎（RefreshEngine）：15 分钟前台轮询 + WorkManager 周期兜底（QuotaRefreshWorker → refreshAllBlocking），实例级 60s 冷却（manualRefreshOne），失败退避指数 30s 起。
- 适配器层（com.glmquota.widget.adapter）：MonitorAdapter 接口（fetch/supportsCustomHost/displayName/summary），GlmAdapter 复用已验证 QuotaApi（Bearer→系 Key 自动重试），DeepSeekAdapter 余量参考线换算；MonitorAdapterRegistry 按 sourceId 分发。QuotaSourceCatalog 仅保留 id 常量。
- UI 五页：QuotaConfigActivity（统计头 + GLM/DeepSeek 筛选 + 实例卡片列表，点击卡片 → 详情）、AddMonitorActivity（平台选择 + Key 显隐 + 保存前 fetch 验证）、MonitorDetailActivity（指标行 / 近 24h 折线统计 / 刷新历史 20 条 / 编辑名与阈值 / 启停删除）、WidgetConfigActivity（单实例或总览聚合 ≤8，单实例即时生效，总览需勾选后保存）、SettingsActivity（外观：主题三档 + 不透明度三档 + 立即刷新全部；来源管理移除）。
- Widget：六规格 provider 保留；onDeleted 级联解绑 binding；点击主体打开应用首页；WidgetRenderer metricVM/multiCards 走多实例快照。
- 验证：assembleDebug BUILD SUCCESSFUL（JDK 17 + AGP 8.7）；静态审计通过（字符串引用完整、无重复资源名、无遗留单实例 Repository 引用）。设备冒烟因本机暂无可用模拟器未执行，待有设备后补。
- 新增 QuotaSource.kt 与 QuotaStore.sourceId（quota_source）预留多来源。

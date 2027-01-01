# UI 与视觉设计规范 · Design System v3

> **文档状态**：正式规范（唯一真源） · **适用基线**：`v1.54`（`versionCode 56`）
> **代码真源**：[`ui/QB.kt`](../app/src/main/java/com/glmquota/widget/ui/QB.kt) · [`ui/QBTheme.kt`](../app/src/main/java/com/glmquota/widget/ui/QBTheme.kt) · [`ui/QBFluid.kt`](../app/src/main/java/com/glmquota/widget/ui/QBFluid.kt) · [`ui/QBMotion.kt`](../app/src/main/java/com/glmquota/widget/ui/QBMotion.kt) · [`WidgetStyle.kt`](../app/src/main/java/com/glmquota/widget/WidgetStyle.kt)
> **关联文档**：[项目主页](../README.md) · [更新日志](../CHANGELOG.md) · [服务器与云监控架构](SERVER_MONITOR_DESIGN.md) · [演进规划](ROADMAP.md)

---

## 1. 设计理念与原则

**设计定位**：**Porcelain & Obsidian · Kinetic Fluid Glass（冷瓷白与深曜石 · 动能液态玻璃）**——清爽、克制、精密、轻盈、有呼吸感的数据仪表盘。

| # | 核心原则 | 工程落地约束 |
| :--- | :--- | :--- |
| **1** | **数据是第一视觉焦点** | 数字权重高于标签；全部数值强制启用等宽数字（`fontFeatureSettings = "tnum"`），防止滚动或刷新时横向抖动。 |
| **2** | **语义诚实，拒绝伪造** | 余额型平台绝不伪造百分比、圆环或进度条，统一采用「液面高度 + 预警水位线 + 燃尽天数」；负载型（CPU/内存/磁盘）采用反向语义色。 |
| **3** | **全站 Token 化与来源解耦** | 颜色、字号、圆角、间距与动效统一走 `QB.*` Token；UI 层禁止 `if (sourceId == ...)` 硬编码分支，品牌标识与色值统一查询 `SourceRegistry`。 |
| **4** | **动效只服务数据与物理反馈** | 仅用于数值迁移、状态切换、加载就绪与倾角物理响应；严格遵循系统「移除动画」与设置页「减少动效」开关。 |
| **5** | **三端视觉同源** | 应用内 Compose（`QBTheme`）、液态可视化（`QBFluid`）与 4×2 桌面小组件（`WidgetStyle`）共享同一套色板与主题预设。 |

---

## 2. 色彩系统（Token 正典）

### 2.1 五套主题色系预设（`QBThemePreset`）

设置页支持 5 套和谐主题预设，每套均提供浅色冷/暖瓷白画布（Porcelain Glass）与深色曜石画布（Obsidian Glass），切换时经 `animateColorAsState` 全站平滑过渡并同步联动 4×2 桌面小组件：

| 预设名称 | 主强调色（Light / Accent） | 浅色画布基调 | 气质定位 |
| :--- | :--- | :--- | :--- |
| **晴海清青**（默认） | `#0EA5E9` / `#10B981` | 浅海冷瓷白 `#F2F7FB` | 清透冷静、科技感 |
| **青翠森语** | `#10B981` / `#059669` | 清晨薄荷白 `#F2F8F5` | 自然舒缓、护眼 |
| **星际钴蓝** | `#2563EB` / `#3B82F6` | 冷瓷白 `#F3F6FA` | 精密工程、专业 |
| **暮光紫藤** | `#7C3AED` / `#A855F7` | 柔雾紫白 `#F6F4FB` | 赛博流光、个性 |
| **暖阳陶土** | `#D97706` / `#F59E0B` | 暖瓷米白 `#FAF7F2` | 温润纸感、低蓝光 |

### 2.2 核心界面色板（`QBColors` · 默认晴海清青）

| Token | 视觉层级 / 用途 | Light（冷瓷白） | Dark（深曜石） |
| :--- | :--- | :--- | :--- |
| `bg` | L0 页面底层画布 | `#F2F7FB` | `#0A0E14` |
| `surface` | L1 标准卡片 / 列表容器 | `#FFFFFF` | `#121821` |
| `surfaceElevated` | L2 Hero / 浮层卡片 | `#FFFFFF` + 轻盈层次投影 | `#171F2B` + 顶边高光 |
| `tile` / `inputBg` | L3 内嵌指标砖 / 轨道 / 输入框 | `#EDF1F7` | `#1C2432` |
| `ink` / `secondary` / `muted` / `caption` | 文字四阶层级 | `#0F172A` / `#475569` / `#64748B` / `#8594A9` | `#F1F5F9` / `#CBD5E1` / `#94A3B8` / `#64748B` |
| `stroke` | 1dp 标准描边与分割线 | `#E3E9F2` | `#232C3B` |
| `glassTop` → `glassBottom` | 玻璃浮层 1dp 垂直高光描边 | `#FFFFFF@90%` → `#D6E0EE@60%` | `#FFFFFF@18%` → `#FFFFFF@3%` |
| `btn` / `btnInk` | 主动作按钮（随 5 套预设联动） | `#0EA5E9` / `#FFFFFF` | `#38BDF8` / `#062030` |
| `chipSelectedBg` / `Border` / `Ink` | 选中胶囊 / 顶栏强调底色 | `#E0F2FE` / `#7DD3FC` / `#0369A1` | `#0F2B3D` / `#38BDF8@55%` / `#38BDF8` |

### 2.3 六态语义色（`QBState` → `QBColors.stateTone`）

每态输出 `fg`（文字/图标）、`soft`（胶囊软底）与 `ring`（描边，自动取 `fg @ 35%`）：

| 状态 | Light（`fg` / `soft`） | Dark（`fg` / `soft`） | 业务语义 |
| :--- | :--- | :--- | :--- |
| **`OK`** | `#059669` / `#E6F7F1` | `#34D399` / `#102924` | 余量充足 / 节点健康 / 验证通过 |
| **`LOW`** | `#B45309` / `#FEF5E7` | `#FBBF24` / `#2D2312` | 余量偏低（缓冲区间） / 中等负载（60–79%） |
| **`WARN`** | `#DC2626` / `#FEECEE` | `#FB7185` / `#30181D` | 触及预警线 / 高负载（≥80%） / 即将到期（≤7 天） |
| **`DEBT`** | `#991B1B` / `#FDE2E2` | `#F87171` / `#3B161C` | 余额转负 / 欠费或账号不可用 |
| **`FAIL`** | `#64748B` / `#F1F5F9` | `#94A3B8` / `#1E2530` | 网络或鉴权失败（保留上次快照并标注时间） |
| **`RUNNING`** | `#0EA5E9` / `#E0F2FE` | `#38BDF8` / `#0E2838` | 正在刷新 / 实时同步中 |

### 2.4 来源品牌色正典（`SourceRegistry` · 10 来源）

所有品牌色与矢量图标统一定义于 [`adapter/SourceSpecs.kt`](../app/src/main/java/com/glmquota/widget/adapter/SourceSpecs.kt)，UI 层通过 `QB.Brand.fg(sourceId)` 与 `QB.Brand.soft(sourceId, dark)` 查表读取：

| 来源 ID | 显示名称 | 品牌主色 | 浅色软底 | 深色软底 | 矢量图标资源 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `glm` | 智谱 GLM | `#4266F5` | `#EAEFFF` | `#223046` | `ic_source_glm` |
| `deepseek` | DeepSeek | `#4D6BFE` | `#EAF0FF` | `#242E4A` | `ic_source_deepseek` |
| `openrouter` | OpenRouter | `#6E56CF` | `#F0EDFF` | `#2A2547` | `ic_source_openrouter` |
| `siliconflow` | 硅基流动 | `#1E6FFF` | `#EAF2FF` | `#20304A` | `ic_source_siliconflow` |
| `moonshot` | Moonshot (Kimi) | `#141414` | `#EDEDF0` | `#26262B` | `ic_source_moonshot` |
| `opencode` | OpenCode Go | `#0C0C0C` | `#F0F0F0` | `#2A2A2A` | `ic_source_opencode` |
| `commandcode` | Command Code | `#3B3765` | `#EDEBF7` | `#262440` | `ic_source_commandcode` |
| `server_agent` | 服务器节点 | `#0E9F8A` | `#E3F6F1` | `#1D3833` | `ic_source_server` |
| `aliyun_cloud` | 阿里云账户 | `#FF6A00` | `#FFF1E6` | `#3F2410` | `ic_source_aliyun` |
| `aws_cloud` | AWS 账户 | `#FF9900` | `#FFF6E5` | `#3B2B08` | `ic_source_aws` |

---

## 3. 间距、圆角与排版规范

### 3.1 空间与圆角（`QB.Space` / `QB.Radius`）

- **间距阶梯（`QB.Space`）**：`s1 = 4dp` · `s2 = 8dp` · `s3 = 12dp` · `s4 = 16dp` · `s5 = 20dp` · `s6 = 24dp`。
- **圆角阶梯（`QB.Radius`）**：`small = 8dp` · `button = 12dp` · `input = 12dp` · `card = 16dp` · `xl = 20dp`（桌面小组件外框采用 `22dp`）。

### 3.2 字阶规范（`QB.Typography` · 全数值启用 `tnum`）

| Token | 字号 / 行高 | 字重 | 字距 | 典型使用场景 |
| :--- | :--- | :--- | :--- | :--- |
| `metricHero` | `32 / 36 sp` | Bold 700 | `-0.5 sp` | 首页 / 详情页主金额与主百分比 |
| `metricCard` | `24 / 28 sp` | SemiBold 600 | `-0.3 sp` | 卡片主指标 / 总览核心数值 |
| `metricCompact` | `18 / 22 sp` | SemiBold 600 | `-0.2 sp` | 紧凑指标砖与次级关键数字 |
| `cardTitle` | `15 / 20 sp` | Medium 500 | `0` | 实例名称 / 卡片标题 |
| `body` | `13 / 18 sp` | Normal 400 | `0` | 燃尽说明 / 状态描述 / 早报摘要 |
| `caption` | `11 / 14 sp` | Medium 500 | `+0.2 sp` | 更新时间 / 辅助标签 / 冷却倒计时 |

> [!NOTE]
> 金额组件 `QBMoneyText` 采用货币符号 60% 基线缩排 + 小数部分降对比度设计，且严格经 `QuotaFormat.moneyUnit` 随实例币种（CNY / USD）动态格式化，禁止硬编码 `¥`。

---

## 4. Fluid Glass、流光光影与传感器物理

### 4.1 液态语义色与液位映射（`ui/QBFluid.kt`）

| 状态 | 渐变起点 → 终点 | 辉光 | 余量 / 余额触发规则 | 负载型（`USAGE_PERCENT`）反向规则 |
| :--- | :--- | :--- | :--- | :--- |
| **`HEALTHY`** | `#22D3EE` → `#10B981` | `#22D3EE @28%` | 额度 > 40% 或燃尽 > 7 天 | 负载 `< 60%` |
| **`CAUTION`** | `#FBBF24` → `#F59E0B` | `#F59E0B @26%` | 额度 21–40% 或燃尽 4–7 天 | 负载 `60% – 79%` |
| **`ALERT`** | `#FB7185` → `#EF4444` | `#F43F5E @36%` | 额度 ≤ 阈值 / 转负 / 燃尽 ≤ 3 天 | 负载 `≥ 80%` |
| **`STALE`** | `#94A3B8` → `#64748B` | 无 | 刷新失败（保留上次快照） | 节点离线 / 超时 |

- **窗口型液位（`quotaLevel`）**：`clamp(pct / 100, 0, 1)`，非零低余量保底抬升至 `0.08` 以维持视觉可见性。
- **余额型液位（`amountLevel`）**：`safeCeiling = max(threshold × 5, balance)`；`warningLine = threshold / safeCeiling` 绘制 1dp 虚线预警水位标。
- **不透明度三档**：通透 `80%` / 标准 `94%`（默认） / 不透明 `100%`。

### 4.2 流光光影引擎（`ui/components/QBLuminescence.kt`）
- **极光扫光边框（`qbAuroraBorder`）**：Hero 浮层卡配备 1dp 液态极光边框（常态 8.2s 慢流转 / 刷新态 1.6s 充能扫描）。
- **双核极光底晕（`QBAuroraGlow`）**：右上平台品牌色 + 左下当前主题色双核慢漂移，在浅色瓷白底上保持克制通透显色。
- **刷新完成高光扫描**：数据更新完成后触发 750ms 斜向玻璃高光脉冲；设置页提供独立的「流光氛围」开关。

### 4.3 传感器物理与活物交互（`ui/QBSensorPhysics.kt` · `ui/components/QBMascot.kt`）
- **陀螺仪液面物理**：重力/加速度传感器结合 `DisplayManager` 旋转轴重映射，驱动余额液面与专注沙漏随手机倾角真实晃动，液内微气泡按倾角动态裁切；全链路绑定 `ON_RESUME` / `ON_PAUSE`，退后台立即注销零耗电。
- **摇一摇全局刷新**：采用防误触双峰值检测，触发刷新并向小 Q 传递眩晕能量（`shakenEnergy`）。
- **算力小精灵（算力小 Q）**：纯 Canvas 绘制，瞳孔随倾角追视、Q 形尾巴随情绪摆动，涵盖 11 种状态（惬意 / 超频 / 留意 / 催用 / 失联 / 同步 / 专注戴耳机 / 短休喝茶 / 深夜或扣放打盹 / 摇晃眩晕 / 连点或长按撒娇）及全服务器在线小皇冠彩蛋。

---

## 5. 核心组件与模块架构

应用内 UI 已 100% 采用 Jetpack Compose 实现，按职责划分为基础组件库与页面模块：

| 模块目录 | 核心文件 | 职责说明 |
| :--- | :--- | :--- |
| `ui/components/` | `QBComponents.kt` | `QBElevatedCard`、`QBSectionCard`、`QBStatTile`、`QBMetricRow`、`QBStatusChip`、`QBBrandBadge`、`QBMoneyText`、`QBTopBar`、`QBIconButton`、`QBSegmented`、`QBToggle`、`qbPressable` |
| `ui/components/` | `QBFluidViz.kt` | `QBFluidLevel`（含液面反光边与微气泡）、`QBFluidBar`（丝绸流光带）、`QBFluidRing`（发光端头） |
| `ui/components/` | `QBDataViz.kt` · `QBInsights.kt` | `QBSparkline` 面积折线、`QBHeatCalendar` 7 列 30 天热力日历、`QBForecastSpark` 线性回归预测图 |
| `ui/components/` | `QBLuminescence.kt` · `QBMascot.kt` · `QBServerRadar.kt` | 流光引擎、逐位翻滚数字 `QBRollingText`、呼吸脉冲点 `QBPulseDot`、算力小 Q、服务器实时 ECG 心跳雷达 |
| `ui/home/` | `HomeChrome.kt` · `HomeHeroCards.kt` · `HomeMonitorList.kt` · `BriefingTab.kt` · `FocusTab.kt` | 首页悬浮毛玻璃三段底栏、Hero 横滑视差卡、分类列表、官方直连早报与专注陪跑工作台 |
| `ui/detail/` | `DetailSections.kt` · `DetailDialogs.kt` | 详情页指标分区、内嵌关联节点监控、原地换 Key / 编辑阈值 / 关联节点弹窗 |

---

## 6. 动效规范（`ui/QBMotion.kt`）

| 场景 | 时长 / 参数 | 曲线与表现 |
| :--- | :--- | :--- |
| **弹簧物理** | `springSnappy(0.72, 420)` / `springFluid(0.80, 220)` | 胶囊切换、Hero 高度衔接、小 Q 弹跳与按压回弹 |
| **液位与数字联动** | `LIQUID = 650ms` · `NUMBER = 600ms` | 逐位纵滑翻滚数字（`QBRollingText`）与液面平滑过渡 |
| **卡片入场 / 错峰** | `CARD_ENTER = 320ms` · `STAGGER = 45ms` | `EaseOutExpo` 克制渐进微浮现 |
| **页面切换** | `240 / 200ms` | 共享 X 轴滑入与淡出（`qb_enter` / `qb_pop_enter`） |
| **验证失败抖动** | `ERROR_SHAKE = 320ms` | 水平阻尼微震 + 触觉反馈（`qbErrorShake`） |
| **无障碍降级** | `0ms`（瞬时落位） | 系统动画时长缩放 = 0 或设置页开启「减少动效」时自动跳过波纹与位移 |

---

## 7. 4×2 桌面小组件视觉规范（RemoteViews 独立层）

项目聚焦单一 **4×2 大尺寸** 规格，通过 `QuotaWidgetLargeProvider` 与 `WidgetRenderer` 自动选择以下 **6 套自适应 XML 版式**：

| 版式名称 | 布局文件 | 适用场景与展示结构 |
| :--- | :--- | :--- |
| **余量模式** | `widget_quota_large.xml` | 72dp 液态渐变圆环 + 双窗口进度条 + 重置倒计时 |
| **计费模式** | `widget_billing_large.xml` | 大号金额 + 预计可用天数 + 7 天面积图（含预警虚线）+ 四格指标行 |
| **多实例同屏总览** | `widget_overview_large.xml` | 单卡同屏 4 行主力实例（高清品牌标 + 名称 + 副指标 + 实时状态） |
| **服务器节点** | `widget_server_large.xml` | 在线态与 RTT + CPU / 内存 / 磁盘负载条 + 实时网速 |
| **云账户到期** | `widget_cloud_large.xml` | 赠金余额 + 最早到期倒计时 + 运行实例数 |
| **服务器混合总览** | `widget_server_overview_large.xml` | 顶栏云账户最早到期 + 主体 3 行节点紧凑负载条 |

> [!CAUTION]
> **RemoteViews 工程约束**：
> 1. 小组件使用独立的 `WidgetStyle.palette(context)`（同步响应主题预设、明暗模式与 `80 / 94 / 100%` 三档不透明度），**不得直接引用 Compose `QBColors`**。
> 2. 禁止在 RemoteViews 布局中使用原生 `<View>` 作为分隔线（会导致系统 inflate 异常白屏），须改用 `1dp` 高度的 `<LinearLayout>`。
> 3. 禁止对 `ImageView` 调用 `RemoteViews.setTextColor`，否则将触发 `ClassCastException` 导致整卡空白。

---

## 8. 应用信息架构（7 个 Compose 页面）

| 页面 Activity | 核心定位 |
| :--- | :--- |
| **`QuotaConfigActivity`** | 应用主入口（Launcher）：顶栏 + 算力小 Q + 悬浮毛玻璃三段底栏（订阅 / 服务器 / 日常）、Hero 轮播、账单汇总与全部监控列表 |
| **`AddMonitorActivity`** | 三步添加向导：平台分组网格 → 凭证粘贴与实时验真 → 命名与阈值配置（内置云凭证与探针 AI 提示词） |
| **`MonitorDetailActivity`** | 单实例深度视图：主卡、指标明细、30 天热力日历、预测线、ECG 实时雷达、内嵌关联节点、原地换 Key 与刷新历史 |
| **`WidgetConfigActivity`** | 4×2 桌面小组件绑定页：单实例 / 轮播 / 同屏总览 / 服务器混合总览勾选 + 顶部实时渲染预览 |
| **`SettingsActivity`** | 全局配置：5 套色盘与明暗/不透明度/流光控制、预警与刷新频率策略、vivo 后台保活诊断、无密钥配置备份 |
| **`StandByActivity`** | 横屏 OLED 防烧屏赛博副屏：大号流光时钟 + 小 Q 互动 + 监控遥测轮播 / 专注时钟双模切换 |
| **`BriefingReaderActivity`** | 官方早报应用内沉浸阅读页：主题适配顶栏、进度条、页内历史返回、收藏同步与 WebView 安全沙箱隔离 |

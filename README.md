# 余量看板（quota-board）

vivo 手机桌面的 AI 平台用量看板：Android AppWidget + 应用内管理页。把智谱 GLM Coding Plan、DeepSeek 开放平台、OpenRouter、硅基流动、Moonshot (Kimi)、OpenCode Go、Command Code 的额度 / 余额余量放到桌面实时查看，支持多来源、多实例监控，已预留更多用量来源接入。

| | |
|---|---|
| 包名 | `com.glmquota.widget` |
| 当前版本 | 1.41（versionCode 43） |
| 技术栈 | Kotlin · Room · WorkManager · KSP，minSdk 26 / targetSdk 35 |
| 构建 | JDK 17（需 jlink）· Gradle 8.10.2 · AGP 8.x |
| 版本历史 | [CHANGELOG.md](CHANGELOG.md) · 设计规范 [docs/DESIGN.md](docs/DESIGN.md) |

![首页 · 浅色](screenshots/10-home-light-unified.png)
![首页 · 深色](screenshots/11-home-dark-unified.png)

更多界面截图见 [screenshots/](screenshots/)（首页浅色 / 深色、设置页、余额型主卡等）。

## 功能特性

- **多来源多实例**：同一来源可添加多个监控实例（不同 Key / Host），实例间数据、状态、历史、趋势完全隔离；首页按来源筛选，总览大卡 + 轻量实例列表。
- **三步添加引导**：选平台（额度型 / 余额型标签）→ 粘贴 Key（剪贴板提取 + 实时格式校验 + 验证预览）→ 命名与预警（余额型默认预警线 = 当前余额 20%）；验证 ≠ 保存，错误分类给可执行文案。
- **趋势与燃尽**：余额型实例首页 / 详情页有 7 天余额趋势折线；燃尽预估给出今日消耗、近 7 日日均与"还能用多久"（充值日不计入日均，噪声级差分忽略）。
- **预警通知**：余额跨越预警线 / 转负、燃尽剩余 ≤3 天、刷新失败时系统通知提醒；跨级才发、平级不打扰；23:00–08:00 免打扰静默，同类通知冷却（余额 24h / 失败 2h）。
- **4×2 大尺寸桌面小组件 · 两种模式**：主指标 AMOUNT（余额型）自动走「计费模式」（金额 / 今日消耗 / 约 N 天 / 预警线，不出现 %、圆环、进度条、倒计时），窗口型走「余量模式」（圆环 + 双窗口完整指标）。1.28 起只保留 4×2 大尺寸这一种规格；卡片点击直达实例详情，刷新 / 翻页按钮独立。
- **刷新引擎**：前台 15 分钟轮询 + WorkManager 周期兜底；固定线程池并发上限 2；实例级 60 秒手动冷却；单实例失败不影响其他实例、保留上次成功快照；失败退避指数 30s 起。
- **安全**：API Key 用 AndroidKeyStore 主密钥 AES-256-GCM 加密后存 Room，明文仅驻内存；权限仅自声明 `INTERNET` 与 `POST_NOTIFICATIONS`（预警通知用，Android 13+ 进首页时请求一次）。
- **外观**：主题三选一（跟随系统 / 浅色 / 深色）、背景不透明度三档（通透 80 / 标准 94 / 不透明）；「跟随系统」档同时参考壁纸明暗，系统 / 壁纸变化即时全量重绘。
- **动效**：数字滚动与进度条联动（ValueAnimator 650ms）、刷新状态四态反馈（刷新中 / ✓ 已更新 / ⚠ 更新失败）、卡片入场动画、低余量预警（阈值可配，默认 20）。
- **Fluid Glass（1.30）**：液态玻璃语义色板 + 液位映射。窗口型用液态圆环 / 能量条；余额型只用「液面高度 + 柔和波纹线 + 预警水位线」，不出现 % / 圆环 / 进度条 / 倒计时。详见 [docs/DESIGN.md](docs/DESIGN.md) §9。
- **数据管理（1.31）**：设置页「数据」分组可导出 / 导入实例配置（JSON，schema `quota-board/config`，永不含 API Key —— 导入后需重填 Key），并可一键清空刷新历史与趋势。
- **添加监控入口（1.32 修复）**：首页「监控总览」列表末尾与设置页「监控管理」分组都提供「+ 添加监控」（1.20 Compose 改写时旧版 `btn_home_add` 丢失，只剩空态入口）。
- **可视化洞察（1.33）**：详情页「数据洞察」卡——近 30 天消耗热力日历、今日异常消耗提醒（≥ 7 日中位数 2.5 倍）、余额型 7 日预测线 + 预计触线时间；首页「近 24 小时消耗榜」按余额差 Top 5。
- **余量型按周额度（1.34）**：余量型热力日历（含异常消耗 / 预测线）改用周窗口剩余百分比日差（不用 5 小时窗口 pct）；首页「消耗榜」纳入余量型「本周周额度已用 %」Top 5（余额型仍按 24h 余额差）。
- **新来源（1.35）**：OpenCode Go（5 小时 / 每周 / 月度窗口 + Console 预算余额）与 Command Code（5 小时 / 每周窗口 + 积分余额）接入；两者 UI 零改动。

## 支持的用量来源

| 来源 | 拉取接口 | 口径 | 默认 Host |
|---|---|---|---|
| 智谱 GLM Coding Plan | `GET https://open.bigmodel.cn/api/monitor/usage/quota/limit`（Bearer，失败自动裸 Key 重试一次） | 5 小时窗口 + 每周窗口余量，`percentage` 为已用百分比，显示取 `100 − percentage` | `open.bigmodel.cn`（国际版填 `api.z.ai`） |
| DeepSeek 开放平台 | `GET https://api.deepseek.com/user/balance`（Bearer） | 账户余额（unit 8）+ 赠送余额（unit 9），金额以「分」存储；无官方百分比，用可配置参考线（默认 ¥100）当总量换算余量 | `api.deepseek.com` |
| OpenRouter | `GET https://openrouter.ai/api/v1/auth/key`（Bearer） | 单 Key 额度（USD）：`limit` 明确时显示剩余额度 + 真实百分比（优先 `limit_remaining`）；`limit` 为空只报已用量、不伪造百分比 | `openrouter.ai` |
| 硅基流动 | `GET https://api.siliconflow.cn/v1/user/info`（Bearer） | 账户余额（`totalBalance` 优先、回退 `balance`）+ 赠送余额（CNY）；无官方百分比，用预警线换算余量 | `api.siliconflow.cn` |
| Moonshot (Kimi) | `GET https://api.moonshot.cn/v1/users/me/balance`（Bearer） | 可用余额（`available_balance`，缺省回退 `total_balance`）+ 代金券（CNY）；余额字段字符串 / 数字双兼容 | `api.moonshot.cn` |
| OpenCode Go | `GET https://opencode.ai/zen/go/v1/usage`（Bearer + `x-opencode-org-id`） | 5 小时 / 每周 / 月度窗口余量（`percent` 为已用，显示 `100 − percent`）；Console 预算 `GET https://opencode.ai/console/api/policies/current-budgets` 汇总 USD 余额 | `opencode.ai` |
| Command Code | `GET https://api.commandcode.ai/v1/billing/credits`（Bearer，orgId 来自 `/v1/whoami`） | `windowLimits.fiveHour` / `weekly` 窗口余量 `(cap − used) / cap` + `credits` 三项合计积分余额（USD） | `api.commandcode.ai` |
| 服务器节点（`qb-agent`） | `GET http(s)://<host>/metrics`（Bearer Token，纯 Python 3 零依赖只读探针 [server-agent/](server-agent/)） | 内存（含 MiB 与 Swap）、CPU、磁盘分区（GiB）、Load、Uptime、网速与延迟；负载反向色与离线防抖告警 | `http://127.0.0.1:19876` |
| 阿里云账户 | `bssopenapi.aliyuncs.com` + `ecs.<region>.aliyuncs.com`（RAM 只读 AK/SK，纯 Kotlin ACS3 签名） | 代金券/赠金余额与最早到期倒计时、现金余额、ECS 运行实例数 | `bssopenapi.aliyuncs.com` |
| AWS 账户 | `ec2.<region>.amazonaws.com` + `freetier.us-east-1.amazonaws.com`（IAM 只读 AK/SK，纯 Kotlin SigV4；支持纯手动到期卡） | 赠金到期倒计时（手动锚定）、赠金余额（USD）、EC2 运行实例数、Free Tier 750h 余量（可选） | `ec2.ap-northeast-1.amazonaws.com` |

解析器按社区响应样例做了容错（camelCase / snake_case 都认）；原始 JSON 解析失败会存入 `last_error`。接入新来源（1.22 起）：`adapter/SourceSpecs.kt` 的 `SourceRegistry` 追加一份 `SourceSpec` → 实现 `MonitorAdapter`（HTTP + 纯函数解析）→ 配 `ic_source_*` 品牌矢量标与解析 fixture 单测，UI 零改动。

## 架构

```
┌─ UI ──────────────────────────────────────────────────────┐
│ QuotaConfigActivity   首页：统计头 + 来源筛选 + 实例列表   │
│ AddMonitorActivity    添加监控：平台选择 + Key 验证         │
│ MonitorDetailActivity 详情：指标 / 趋势 / 历史 / 编辑      │
│ WidgetConfigActivity  小组件绑定：单实例或总览聚合          │
│ SettingsActivity      设置：外观 / 立即刷新全部             │
├─ 刷新 ────────────────────────────────────────────────────┤
│ RefreshEngine（并发 2、60s 冷却、退避）                      │
│ RefreshScheduler + QuotaRefreshWorker（15min 周期兜底）     │
│ RefreshFeedback（全局刷新四态）                             │
├─ 适配器 ───────────────────────────────────────────────────┤
│ MonitorAdapter ← GlmAdapter / DeepSeekAdapter              │
│ MonitorAdapterRegistry（按 sourceId 分发）                  │
├─ 数据 ────────────────────────────────────────────────────┤
│ Room：MonitorInstance/Status/Snapshot/History/Trend        │
│ MonitorDao · MonitorRepository · KeyCrypto（AES-256-GCM）  │
│ TrendMath（燃尽）· AlertNotifier + NotifierPolicy（预警）   │
├─ 小组件 ───────────────────────────────────────────────────┤
│ 6 个 Provider · WidgetRenderer · WidgetStyle（主题/取色）   │
└───────────────────────────────────────────────────────────┘
```

### 目录结构

```
quota-board\
├─ settings.gradle.kts / build.gradle.kts / gradle.properties
├─ build.ps1                        # 一键构建（默认 assembleRelease）
├─ CHANGELOG.md                     # 全部版本迭代记录
├─ docs\DESIGN.md                   # UI 设计规范（token / 布局 / 动效）
├─ dist\                            # 归档的版本化安装包
├─ screenshots\                     # 界面截图
├─ tools\gen_previews.py            # 生成小组件 previewImage 的 Pillow 脚本
├─ local.properties                 # sdk.dir（gitignore，不入库）
├─ release.keystore + keystore.properties  # 正式签名（gitignore，不入库）
└─ app\
   ├─ build.gradle.kts              # versionCode / versionName / 签名 / R8 在此
   ├─ proguard-rules.pro
   └─ src\main\
      ├─ AndroidManifest.xml
      ├─ java\com\glmquota\widget\
      │  ├─ GlmQuotaApp.kt          # Application：壁纸 / 系统变化监听 → 全量重绘
      │  ├─ QuotaConfigActivity.kt  # 首页
      │  ├─ AddMonitorActivity.kt   # 添加监控实例
      │  ├─ MonitorDetailActivity.kt# 实例详情
      │  ├─ WidgetConfigActivity.kt # 小组件绑定流程
      │  ├─ SettingsActivity.kt     # 设置
      │  ├─ data\
      │  │  ├─ MonitorModels.kt     # Room 实体
      │  │  ├─ MonitorDao.kt / MonitorDatabase.kt / MonitorRepository.kt
       │  │  ├─ RefreshEngine.kt     # 多实例刷新引擎
       │  │  ├─ TrendMath.kt         # 燃尽数学（日均 / 剩余天数）
       │  │  ├─ AlertNotifier.kt     # 预警通知（阈值 / 燃尽 / 失败）
       │  │  ├─ NotifierPolicy.kt    # 通知节流与免打扰
       │  │  └─ KeyCrypto.kt         # Key AES-256-GCM 加密
      │  ├─ adapter\
      │  │  ├─ MonitorAdapter.kt / MonitorAdapterRegistry.kt
      │  │  ├─ GlmAdapter.kt / DeepSeekAdapter.kt
      │  ├─ QuotaModels.kt          # 旧快照模型 + 容错解析（QuotaParser）
      │  ├─ WidgetPrefs.kt / QuotaFormat.kt / QuotaGaugeView.kt / SlimBarView.kt
      │  ├─ RefreshScheduler.kt / QuotaRefreshWorker.kt / RefreshFeedback.kt
      │  ├─ WidgetRenderer.kt / WidgetStyle.kt
      │  └─ QuotaWidgetLargeProvider.kt          # 4×2 大尺寸（唯一规格）
      └─ res\
         ├─ layout\                 # 五个 Activity 布局 + 两个 widget 布局（widget_quota_large / widget_billing_large）
         ├─ xml\                    # 1 个 quota_widget_info_large.xml
         ├─ drawable\               # 背景 / 预览图
         └─ values\ + values-night\ # colors / dimens / strings / themes
```

## 构建

本机环境（`build.ps1` 已固化）：

- JDK 17（需 jlink）：直接钉死 `.tmp-jdk\jdk-17.0.21.1+2`（不探测不回退——回退 JBR 会因缺 jlink 静默炸 JdkImageTransform）
- Android SDK：`D:\rea\tools\android-sdk`（platforms/android-35、build-tools/35.0.0）
- Gradle 8.10.2：`D:\rea\tools\gradle-8.10.2\bin\gradle.bat`
- Gradle / Android 可写缓存收进仓库内 `.gradle-home`、`.android-user`（已 gitignore）

```powershell
.\build.ps1                    # assembleRelease（默认，正式签名）
.\build.ps1 assembleDebug
.\build.ps1 lintDebug
# 若执行策略拦截本地脚本：
pwsh -ExecutionPolicy Bypass -File .\build.ps1
```

产物：

- 正式包 `app\build\outputs\apk\release\app-release.apk`：`release.keystore`（RSA 2048，别名 `quotaboard`，有效期 30 年）签名；keystore 丢失需重新生成，相同 alias 重新签名即可覆盖安装。
- R8 混淆映射 `app\build\outputs\mapping\release\mapping.txt`：minify + shrinkResources 已开启，每次发版保留对应 mapping 用于崩溃反解。
- debug 包 `app\build\outputs\apk\debug\app-debug.apk`。
- 历史版本安装包归档在 `dist\`。

本机注意：工作区根目录带 Low 完整性标签（沙箱配置所致），`app` 下的构建输出目录必须继承该标签，否则 aapt2 对 PNG 报 `file failed to compile`。当前 `app` 目录已重建为带标签；若重建 `app` 目录，请保持它直接位于仓库根下创建。

## 安装与使用（vivo 手机）

1. 把 `app-release.apk` 传到手机（微信文件传输 / 网盘 / USB）→ 文件管理器点开 → 允许未知来源 → 安装。
2. 打开「余量看板」→ 添加监控 → 选平台 → 粘贴 API Key → 验证并保存。
3. 长按桌面空白 → 组件 / 原子组件 → 找到「余量看板」→ 选择规格拖到桌面 → 绑定单个实例或总览聚合。
4. 到 vivo i 管家：允许「自启动」+「后台高耗电」（否则系统冻结后台，自动刷新会失效）；系统电池 / 后台管理里也建议放开。
5. 卡片上的「刷新」按钮可立即刷新（单实例 60 秒冷却）；首页可统一「立即刷新全部」。

## 版本与发布管理

- 版本号只在 `app\build.gradle.kts` 的 `versionCode` / `versionName` 一处维护，发版时递增。
- 每次发布在本仓库根 [CHANGELOG.md](CHANGELOG.md) 顶部追加条目（新版本在上），说明功能 / 修复 / 破坏性变更与安装注意事项。
- README 只描述「当前状态」：功能、架构、构建、使用。历史演进一律看 CHANGELOG，不要写回 README。
- 视觉与交互规范见 [docs/DESIGN.md](docs/DESIGN.md)；规范与实现的偏差以代码为准，改版后同步更新该文档。
- 安装包按版本归档到 `dist\`，命名 `quota-board-<version>.apk`。
- 发布自动化：推 `v*` tag 触发 `.github/workflows/release.yml`。Actions Secrets 里的 `KEYSTORE_BASE64`（release.keystore 的 Base64）、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD` 还原签名配置 → `gradle assembleRelease` → apksigner 验签 → 创建 GitHub Release 并上传 `quota-board-<version>.apk`、mapping 与 SHA256SUMS；tag 必须与 `versionName` 一致。

## 已知限制与不确定项

- DeepSeek 余额接口只返回余额本身（总额 / 赠送 / 充值），无官方用量百分比；余额型实例不做百分比换算，以金额 + 预警线（元，按实例设置）展示。
- GLM 接口真实响应 schema 未用真实 Key 在全字段上验证过（解析器容错，失败信息存 `last_error`）；建议安装后对照平台「用量统计」页核对一次。
- 接口限频未知，已保守处理：手动刷新 60 秒冷却，自动刷新 15 分钟轮询 + WorkManager 周期兜底。
- vivo 后台冻结可能把 WorkManager 刷新推迟到 30 分钟或更长，需实测验证。

## Roadmap

完整规划见 [docs/ROADMAP.md](docs/ROADMAP.md)（诊断 · 定位 · DS 接入重做 · 来源框架 v2 · 设计系统 · 动效 · 小组件 v2 · 工程架构 · 项目控制）。里程碑概览：

| 里程碑 | 内容 | 版本 | 状态 |
|---|---|---|---|
| M0 止血与基线 | 单位 / 文案 / 状态冲突修正，CI 与解析器单测 | 1.15 | ✅ |
| M1 DS 一等公民 | 三步添加引导、余额主卡 v2、燃尽分析、小组件余额型一等公民 | 1.16–1.17 | ✅（余额型真值回归待真 Key） |
| M3 预警与通知 | 阈值跨越 / 燃尽 / 停用通知，冷却与免打扰 | 1.16–1.18 | ✅ |
| M2 设计系统 v2 + 动效 | token 合并、组件库、品牌标、动效规范、应用内页面迁 Compose | 1.19–1.20 | ✅（QB.* token / 组件库 / QB.Motion / 设置 详情 首页 Compose） |
| M4 更多来源 | `SourceSpec` 数据化注册，OpenRouter / 硅基流动 / Moonshot 等 | 1.22–1.24 | 🔶 注册表 + 四来源 + 旧链路合并落地，真 Key 端点验证待做 |
| M5 打磨与发布 | 小组件 v2 全规格新版式（1.25 第一批）、导出导入、关于页、冷启动与 vivo 实测 | 1.25–2.0 | 🔶 新版式落地，导出导入 / 关于页 / 2.0 收口待做 |

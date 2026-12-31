# 余量看板（quota-board）

Android 桌面小组件 + 应用内监控看板，统一追踪 **AI 平台额度与余额**、**云账户赠金与实例**（阿里云 / AWS）以及 **Linux 服务器节点资源**（`qb-agent`）。针对 vivo / OriginOS 桌面与后台保活做了深度适配，支持多来源、多实例隔离监控与 4×2 桌面实时展示。

| 项目 | 说明 |
|---|---|
| 包名 | `com.glmquota.widget` |
| 当前版本 | `1.54`（`versionCode 56`） |
| 技术栈 | Kotlin 2.0.21 · Jetpack Compose · Material 3 · Room · WorkManager · KSP |
| 系统要求 | Android 8.0+（`minSdk 26` / `targetSdk 35`） |
| 构建工具 | JDK 17（需 `jlink`）· Gradle 8.10.2 · AGP 8.7.3 |
| 配套文档 | [更新日志](CHANGELOG.md) · [设计规范](docs/DESIGN.md) · [服务器与云监控设计](docs/SERVER_MONITOR_DESIGN.md) · [探针与凭证教程](server-agent/README.md) |

## 界面预览

| 首页 · 浅色 | 首页 · 深色 |
|---|---|
| ![首页 · 浅色](screenshots/10-home-light-unified.png) | ![首页 · 深色](screenshots/11-home-dark-unified.png) |

更多界面截图见 [screenshots/](screenshots/)。

---

## 核心特性

### 1. 三域统一监控、算力小 Q 与赛博副屏
- **分区视图**：首页通过悬浮毛玻璃底栏分离「AI 订阅」、「服务器（云账户 + 节点）」与「日常（官方早报 / 专注陪跑）」，支持按来源筛选、Hero 主卡横向滑动切换、下拉刷新与摇一摇全局刷新。
- **算力小精灵（算力小 Q）**：呼应四色 Q 图标的液态小精灵，瞳孔随手机倾角真实追视、Q 形小尾巴摇摆；覆盖惬意 / 超频 / 留意 / 催用 / 失联 / 同步 / 专注戴耳机 / 短休 / 深夜打盹 / 摇晃眩晕 / 连点或长按撒娇 11 种状态，服务器稳健在线时还会戴上小皇冠。
- **「日常」官方直连早报 + 专注陪跑**：默认进入无算法「官方早报」，直连 OpenAI / DeepMind / Hugging Face / GitHub Releases / 阮一峰周刊等官方 RSS/Atom 源，支持应用内直接打开阅读（同步收藏 / 复制链接 / 外部浏览器兜底）、输入 `owner/repo` 追更发版、分类筛选与收藏；同屏一键切换「专注陪跑」（陀螺仪液态番茄钟 + 零联网白噪音 + 横屏 StandBy 专注副屏）。
- **「别浪费」防过期提示**：自动扫描即将重置且余量仍偏高的 AI 配额窗口（短窗口 / 周窗口 / 月窗口），在首页建议卡、Hero 卡「趁早用」角标、详情页及小 Q 语录中提醒优先使用。
- **横屏 OLED「StandBy 赛博副屏」**：纯黑防烧屏副屏模式（每分钟微位移 + 夜间护眼降亮 + 屏幕常亮），支持在「监控轮播」与「专注时钟」间自由切换，左侧大号流光时钟与可互动小 Q。
- **完全隔离与三步添加**：同一来源可添加多个实例，支持置顶排序、单实例通知静音与原地换 Key（保留历史）；三步引导内置云凭证与探针部署 AI 提示词。

### 2. 4×2 桌面小组件（六套自适应版式 · 定向刷新）
仅保留单一 **4×2 大尺寸** 规格，根据绑定内容自动切换版式并同步跟随主题与不透明度；点击小组件刷新按钮仅定向刷新当前展示实例（或当前总览页最多 4 个实例）：
- **额度型**：液态渐变圆环 + 双窗口余量指标与倒计时。
- **余额型**：计费模式展示当前金额、今日消耗、预计可用天数与预警线（不伪造百分比或圆环）。
- **多实例同屏总览**：单卡同屏展示最多 4 个主力实例（支持在「单页轮播」与「同屏总览」间切换）。
- **服务器节点**：CPU / 内存 / 磁盘 / 负载与实时网速，异常采用负载反向语义色。
- **云账户到期**：赠金余额、最早到期倒计时与运行实例数。
- **服务器 + 到期混合总览**：一屏聚合服务器负载与云账户到期状态。

### 3. 趋势、燃尽与数据洞察
- **燃尽预估**：基于近 7 日消耗计算今日花费、日均消耗与预计可用天数（自动过滤充值/回升日与噪声差分）。
- **30 天消耗热力日历**：标准 7 列周对齐日历网格（余额型按日余额差，额度型按周窗口剩余百分比日差），支持点选查看当日明细。
- **异常与预测**：今日消耗达到近 7 日中位数 2.5 倍时发出异常提醒；余额型提供 7 日线性回归预测线与预计触线时间。
- **全局花费汇总**：首页按币种（CNY / USD）汇总多平台今日 / 近 7 日 / 近 30 日花费，并展示消耗榜 Top 5。

### 4. 云账户与服务器进阶雷达
- **纯 Kotlin 免 SDK 签名**：内置阿里云 `ACS3-HMAC-SHA256` 与 AWS `SigV4` 签名，仅调用免费只读接口。
- **赠金自动扣减**：阿里云接入按日/按月账单自动扣减手动锚定的赠金；AWS 基于运行中 EC2 实例规格 + 区域 + 公网 IPv4 估算日费自动扣减赠金（免 Cost Explorer 费用），支持手动覆盖日费。
- **实时心跳与进程 / Docker 透视**：`qb-agent` 探针纯 Python 3 零依赖采集 Top 5 内存进程（`/proc`）与 Docker 容器运行态（`/var/run/docker.sock`）；服务器详情页展示每 2.5 秒实时滚动的发光 ECG 心跳波形（RTT + 网速）与进程/容器列表；云账户详情页可直接内嵌关联节点监控。

### 5. 刷新引擎与可配预警策略
- **稳健刷新**：WorkManager 周期刷新支持在设置页自由切换 `15 / 30 / 60` 分钟及「仅 Wi-Fi 自动刷新」，固定并发上限 4、单实例 60s 手动冷却、云账户 2h 自动刷新节流与指数退避；单实例失败不影响其余实例并保留上次成功快照。
- **全类型分级预警**：覆盖余额跨预警线 / 转负、额度窗口（5h / 周）低余量、燃尽 ≤3 天、云赠金 `30 / 7 / 3 / 1` 天到期防反薅、服务器内存/磁盘跨级与连续 2 次失败离线防抖；支持全局通知总开关、23:00–08:00 夜间免打扰开关与单实例静音。

### 6. 视觉、物理交互与安全
- **Fluid Glass & 陀螺仪液面物理**：冷瓷白 / 深曜石双色系，5 套主题色盘预设、明暗三档与小组件三档不透明度；重力/加速度传感器驱动余额液面随倾斜真实晃动，配流光氛围独立开关与逐位翻滚数字。
- **本地加密与备份**：API Key 与云账号 AK/SK 经 AndroidKeyStore 主密钥 AES-256-GCM 加密存 Room，仅申请 `INTERNET` 与 `POST_NOTIFICATIONS`；支持导出 / 导入不含密钥的 JSON 配置（`quota-board/config`）及一键清空历史。

---

## 支持的监控来源

### AI 平台（7 个）

| 来源 | 拉取接口 | 指标口径 | 默认 Host |
|---|---|---|---|
| **智谱 GLM Coding Plan** | `GET /api/monitor/usage/quota/limit`（Bearer，失败回退裸 Key） | 5 小时 / 每周窗口余量（`100 − percentage`） | `open.bigmodel.cn`（国际版 `api.z.ai`） |
| **DeepSeek 开放平台** | `GET /user/balance`（Bearer） | 账户余额 + 赠送余额（CNY，以分存储），按可配置预警线衡量 | `api.deepseek.com` |
| **OpenRouter** | `GET /api/v1/auth/key`（Bearer） | 单 Key 额度（USD）：有 `limit` 时展示剩余额度与真实百分比；无 `limit` 仅展示已用量 | `openrouter.ai` |
| **硅基流动** | `GET /v1/user/info`（Bearer） | 账户余额（`totalBalance` 优先，回退 `balance`）+ 赠送余额（CNY） | `api.siliconflow.cn` |
| **Moonshot (Kimi)** | `GET /v1/users/me/balance`（Bearer） | 可用余额（`available_balance`，回退 `total_balance`）+ 代金券（CNY） | `api.moonshot.cn` |
| **OpenCode Go** | `GET /zen/go/v1/usage` + `/console/api/policies/current-budgets` | 5 小时 / 每周 / 月度窗口余量 + Console 预算余额（USD） | `opencode.ai` |
| **Command Code** | `GET /v1/billing/credits`（orgId 取自 `/v1/whoami`） | 5 小时 / 每周窗口余量 + 三项积分合计余额（USD） | `api.commandcode.ai` |

### 云账户与服务器（3 个）

| 来源 | 拉取接口 / 协议 | 指标口径 | 默认 Host |
|---|---|---|---|
| **阿里云账户** | `business.aliyuncs.com` + `ecs.<region>.aliyuncs.com`（RAM 只读 AK/SK，ACS3 签名） | 代金券 / 储值卡 / 兑换券聚合余额与最早到期倒计时、现金余额、日/月账单扣减、ECS 全地域自动扫描与逐台明细 | `business.aliyuncs.com` |
| **AWS 账户** | `ec2.<region>.amazonaws.com` + `freetier.us-east-1.amazonaws.com`（IAM 只读 AK/SK，SigV4；支持纯手动卡） | 赠金到期倒计时与余额（按运行中 EC2 自动估算日费扣减）、多 Region EC2 实例明细、Free Tier 750h 余量（可选） | `ec2.ap-northeast-1.amazonaws.com` |
| **服务器节点（`qb-agent`）** | `GET http(s)://<host>/metrics`（Bearer Token，纯 Python 3 零依赖探针，见 [server-agent/](server-agent/)） | 内存（含 MiB 与 Swap）、CPU、磁盘分区（GiB）、Load、Uptime、实时网速与 RTT | `http://127.0.0.1:19876` |

> **扩展新来源**：在 `adapter/SourceSpecs.kt` 的 `SourceRegistry` 注册 `SourceSpec` → 实现 `MonitorAdapter`（HTTP + 纯函数容错解析）并加入 `MonitorAdapterRegistry` → 补充 `ic_source_*` 矢量图标与解析单测，应用内与小组件 UI 零改动。

---

## 架构与目录结构

```text
┌─ UI（Jetpack Compose · Material 3）─────────────────────────────────────┐
│ QuotaConfigActivity   首页：毛玻璃底栏（订阅/服务器）、Hero 轮播、账单与列表 │
│ AddMonitorActivity    三步添加向导：平台选择 / 密钥校验 / 命名与预警        │
│ MonitorDetailActivity 详情：指标明细、30 天热力日历、预测线、内嵌节点与编辑  │
│ WidgetConfigActivity  4×2 小组件绑定：单实例 / 多实例总览 + 实时预览        │
│ SettingsActivity      外观色盘、流光开关、后台保活诊断、配置备份与清空      │
├─ 视觉与模块（ui/）──────────────────────────────────────────────────────┤
│ QB / QBTheme / QBMotion / QBFluid / QBSensorPhysics                     │
│ components/：QBComponents / QBFluidViz / QBDataViz / QBInsights /       │
│              QBLuminescence / QBMascot / QBServerRadar                  │
│ home/：HomeChrome / HomeHeroCards / HomeMonitorList / FocusTab /        │
│        BriefingTab                                                      │
│ detail/：DetailSections / DetailDialogs                                 │
├─ 刷新与调度 ────────────────────────────────────────────────────────────┤
│ RefreshEngine（并发 4、60s 冷却、分级节流、指数退避）                       │
│ RefreshScheduler + QuotaRefreshWorker（WorkManager 可配 15/30/60min）     │
│ RefreshFeedback（全局四态反馈）                                           │
├─ 来源适配（adapter/）───────────────────────────────────────────────────┤
│ SourceRegistry（SourceSpecs.kt）+ MonitorAdapterRegistry                │
│ 10 个 MonitorAdapter（7 AI + Aliyun + AWS + ServerAgent）               │
├─ 数据与告警（data/）────────────────────────────────────────────────────┤
│ Room v3（MonitorInstance / Status / Snapshot / History / Trend）         │
│ MonitorDao · MonitorRepository · KeyCrypto（AES-256-GCM）· ConfigBackup │
│ TrendMath · QuotaWasteAdvisor · FocusEngine · AmbientSoundEngine        │
│ FeedParser · BriefingStore · AlertNotifier + NotifierPolicy             │
├─ 桌面小组件（RemoteViews · 4×2 唯一规格）───────────────────────────────┤
│ QuotaWidgetLargeProvider · WidgetRenderer · WidgetStyle · 6 套 XML 布局 │
└─────────────────────────────────────────────────────────────────────────┘
```

```text
quota-board/
├── build.gradle.kts / settings.gradle.kts / gradle.properties
├── build.ps1                                # Windows 一键构建脚本（默认 assembleRelease）
├── CHANGELOG.md                             # 全部版本迭代记录
├── docs/
│   ├── DESIGN.md                            # UI / 动效 / Fluid Glass 设计规范
│   ├── SERVER_MONITOR_DESIGN.md             # 服务器与云账户监控架构设计
│   └── ROADMAP.md                           # 阶段规划
├── server-agent/
│   ├── qb_agent.py                          # 纯 Python 3 零依赖只读服务器探针
│   └── README.md                            # 探针部署与阿里云/AWS 只读凭证教程
├── screenshots/                             # 界面截图
├── dist/                                    # 历史版本 APK 归档
├── tools/gen_previews.py                    # 小组件预览图生成脚本
├── .github/workflows/
│   ├── ci.yml                               # push / PR 自动单测、lint 与 debug 构建
│   └── release.yml                          # v* tag 自动签名构建与 GitHub Release
└── app/
    ├── build.gradle.kts                     # versionCode / versionName / 签名 / R8 配置
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── java/com/glmquota/widget/
        │   │   ├── GlmQuotaApp.kt           # Application：主题与壁纸变化监听
        │   │   ├── *Activity.kt             # 6 个 Compose 页面（含 StandBy 副屏）
        │   │   ├── ui/                      # 主题、传感器物理、组件、home/ 与 detail/ 模块
        │   │   ├── adapter/                 # SourceSpecs + 10 个来源适配器
        │   │   ├── data/                    # Room、刷新引擎、燃尽/防过期数学、预警、加密与备份
        │   │   ├── QuotaWidgetLargeProvider.kt / WidgetRenderer.kt / WidgetStyle.kt
        │   │   └── RefreshScheduler.kt / QuotaRefreshWorker.kt / RefreshFeedback.kt
        │   └── res/
        │       ├── layout/                  # 6 套 4×2 桌面小组件布局
        │       ├── xml/                     # quota_widget_info_large.xml 等
        │       ├── drawable/                # 图标、品牌矢量标与玻璃背景
        │       └── values/ + values-night/
        └── test/                            # 20 套 JUnit 单元测试（适配器 / 数学 / 防过期 / 专注 / RSS / 策略 / 备份）
```

---

## 安装与使用

1. **安装 APK**：从 [Releases](https://github.com/X-xiaoNian/quota-board/releases) 或本地构建产物获取 `app-release.apk`，传至手机并允许安装未知来源应用。
2. **添加监控**：打开「余量看板」→ 点击 `+` → 选择 AI 平台、云账户或服务器节点 → 按三步引导验证并保存。
   - 如需部署 `qb-agent` 或获取阿里云 / AWS 最小权限只读凭证，请参考 [server-agent/README.md](server-agent/README.md)（App 添加向导内也提供一键复制 AI 提示词）。
3. **添加桌面小组件**：长按桌面空白处 → 组件 / 原子组件 → 找到「余量看板」→ 拖出 4×2 小组件 → 选择单实例、多实例轮播或同屏总览。
4. **后台保活（vivo / OriginOS 推荐）**：进入 App「设置 → 后台保活与刷新诊断」，一键放开通知权限与电池优化白名单，并在 i 管家允许「自启动」与「后台高耗电」，避免后台定时刷新被系统冻结。

---

## 构建、测试与发布

### 本地构建

项目默认使用 JDK 17（需含 `jlink`）、Gradle 8.10.2 与 Android SDK 35。Windows 本机已通过 `build.ps1` 固化环境与仓库内缓存目录：

```powershell
.\build.ps1                        # 默认 assembleRelease（正式签名 + R8 混淆）
.\build.ps1 assembleDebug          # 构建调试包
.\build.ps1 testDebugUnitTest      # 运行全部单元测试
.\build.ps1 lintDebug              # 运行 Android Lint

# 若 PowerShell 执行策略拦截脚本：
pwsh -ExecutionPolicy Bypass -File .\build.ps1
```

标准 Gradle 环境（Linux / macOS / CI）可直接运行：

```bash
gradle testDebugUnitTest lintDebug assembleDebug
```

**构建产物与签名**：
- 正式包：`app/build/outputs/apk/release/app-release.apk`（由未入库的 `release.keystore` + `keystore.properties` 签名；开启 `minifyEnabled` 与 `shrinkResources`）。
- 混淆映射：`app/build/outputs/mapping/release/mapping.txt`。
- 调试包：`app/build/outputs/apk/debug/app-debug.apk`。
- Windows 沙箱提示：若工作区根目录带 Low 完整性标签，`app` 目录需直接创建在仓库根下以继承标签，避免 `aapt2` 编译 PNG 失败。

### CI 与发版流程

- **CI（`.github/workflows/ci.yml`）**：`main` 分支 push 与 PR 自动执行 `testDebugUnitTest` → `lintDebug` → `assembleDebug` 并上传调试包。
- **自动发版（`.github/workflows/release.yml`）**：
  1. 在 `app/build.gradle.kts` 递增 `versionCode` / `versionName`，并在 [CHANGELOG.md](CHANGELOG.md) 顶部追加版本记录。
  2. 推送与 `versionName` 一致的 `v*` tag（如 `v1.48`）。
  3. Actions 自动校验 tag、还原签名配置、执行单测与 `assembleRelease`、`apksigner` 验签，并创建 GitHub Release 上传 `quota-board-<version>.apk`、`mapping.txt` 与 `SHA256SUMS.txt`。

---

## 已知限制

- **余额型平台无官方百分比**：DeepSeek、硅基流动、Moonshot 等仅返回账户余额，不伪造官方用量百分比，统一以金额 + 实例级预警线呈现。
- **AWS 赠金无公开读取 API**：AWS 官方未提供查询控制台 Credits 余额与到期日的免费 API，因此赠金到期日与初始余额需在 App 内手动锚定，后续由运行中 EC2 实例规格自动估算日费扣减。
- **接口限频保守策略**：各第三方平台未公开严格限频规则，客户端统一限制手动刷新 60 秒冷却、前台 15 分钟轮询与云账户 2 小时自动刷新节流。
- **系统后台调度限制**：Android Doze 与国产 ROM（如 vivo 后台冻结）可能延迟 WorkManager 周期任务，需按「设置 → 后台保活与刷新诊断」放开白名单。

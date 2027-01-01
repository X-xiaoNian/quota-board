<div align="center">

# 余量看板 · Quota Board

**面向个人开发者的 Android 桌面小组件与三域统一监控看板**

统一追踪 **AI 平台额度与余额** · **云账户赠金与实例** · **Linux 服务器节点遥测**，内置无算法官方早报与专注陪跑工作台

<p>
  <a href="https://github.com/X-xiaoNian/quota-board/releases"><img src="https://img.shields.io/badge/Version-v1.54-0EA5E9?style=flat-square&logo=android&logoColor=white" alt="Version v1.54" /></a>
  <a href="https://github.com/X-xiaoNian/quota-board/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/X-xiaoNian/quota-board/ci.yml?branch=main&style=flat-square&label=CI" alt="CI Status" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026%E2%80%9335)-10B981?style=flat-square" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7C3AED?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.0.21" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20%C2%B7%20M3-2563EB?style=flat-square" alt="Jetpack Compose Material 3" />
</p>

<p>
  <a href="#界面预览">界面预览</a> ·
  <a href="#核心能力">核心能力</a> ·
  <a href="#支持的监控来源">支持来源</a> ·
  <a href="#系统架构">系统架构</a> ·
  <a href="#快速上手">快速上手</a> ·
  <a href="#构建测试与发布">构建与发布</a> ·
  <a href="#配套文档">配套文档</a>
</p>

</div>

---

## 项目概览

**余量看板（`com.glmquota.widget`）** 是一款以 **4×2 桌面小组件优先** 的原生 Android 监控工具，旨在将多平台分散的「还剩多少、还能用吗、够撑多久」收敛为桌面与掌中一眼可见的精密流体仪表。

项目遵循 **Porcelain & Obsidian（冷瓷白 / 深曜石）+ Fluid Glass** 设计体系，提供多实例隔离监控、本地硬件密钥库加密、免 SDK 云厂商签名、纯 Python 3 零依赖服务器探针，并针对 **vivo / OriginOS** 桌面小组件与后台保活进行了专项适配。

| 维度 | 规格说明 |
| :--- | :--- |
| **应用包名** | `com.glmquota.widget` |
| **当前版本** | `v1.54`（`versionCode 56`） |
| **系统要求** | Android 8.0+（`minSdk 26` / `targetSdk 35`） |
| **核心技术栈** | Kotlin 2.0.21 · Jetpack Compose · Material 3 · Room v3 · WorkManager · KSP |
| **构建工具链** | JDK 17（需含 `jlink`）· Gradle 8.10.2 · Android Gradle Plugin 8.7.3 |
| **安全与权限** | AndroidKeyStore AES-256-GCM 本地加密 · 仅申请 `INTERNET` 与 `POST_NOTIFICATIONS` |

---

## 界面预览

<div align="center">

| Porcelain Glass · 浅色瓷白 | Obsidian Glass · 深色曜石 |
| :---: | :---: |
| <img src="screenshots/10-home-light-unified.png" alt="首页浅色模式" width="320" /> | <img src="screenshots/11-home-dark-unified.png" alt="首页深色模式" width="320" /> |

</div>

> [!TIP]
> 更多历史界面与设置页截图请浏览 [screenshots/](screenshots/) 目录。

---

## 核心能力

### 1. 三域统一监控与「日常」工作台
- **悬浮毛玻璃三段式导航**：首页通过 `FrostedBottomNavBar` 清晰划分 **AI 订阅**、**服务器（云账户 + 节点）** 与 **日常（官方早报 / 专注陪跑）** 三大分区，支持平台胶囊筛选、Hero 卡片横滑景深视差、下拉刷新及摇一摇全局刷新。
- **官方直连早报（无算法推荐）**：直连 OpenAI News、Google DeepMind、Hugging Face、Simon Willison、GitHub Releases（支持 `owner/repo` 简写追更发版）、阮一峰周刊、少数派与 Hacker News 等公开 RSS/Atom 源；内置 `BriefingReaderActivity` 应用内沉浸阅读页（支持收藏同步、页内历史回退、安全沙箱隔离与外部浏览器兜底）。
- **专注陪跑工作台**：陀螺仪驱动的液态沙漏番茄钟（`15 / 25 / 45 / 60` 分钟专注与短休 + 近 7 日节拍统计），内置零依赖原生 `AudioTrack` 实时白噪音合成器（细雨 / 机房 / 溪流），退后台自动静音释放。
- **完全隔离的多实例模型**：同一平台支持添加多个独立账号，支持置顶排序、单实例通知静音与原地换 Key（完整保留 30 天趋势与热力日历）；三步添加向导内置阿里云、AWS 与 `qb-agent` 的 AI 部署提示词。

### 2. 算力小 Q 与横屏 OLED「StandBy 赛博副屏」
- **活物感算力小精灵（算力小 Q）**：呼应四色 Q 图标的纯 Canvas 液态小精灵，瞳孔随手机重力倾角真实追视、Q 形尾巴随情绪摇摆；覆盖 **11 种实时状态**（惬意 / 超频 / 留意 / 催用 / 失联 / 同步 / 专注戴耳机 / 喝茶短休 / 深夜打盹 / 摇晃眩晕 / 连点或长按撒娇），全部服务器稳健在线时还会佩戴隐藏小皇冠。
- **OLED 防烧屏赛博副屏（`StandByActivity`）**：纯黑高对比度横屏模式，支持每分钟 `±5dp` 微位移防烧屏、夜间护眼降亮与屏幕常亮；一键在「监控遥测轮播」与「专注时钟」间切换，退后台自动停止定时器。

### 3. 4×2 桌面小组件（6 套自适应版式 · 定向刷新）
聚焦单一 **4×2 大尺寸** 规格，根据绑定内容自动匹配最合适的版式，并同步响应主题色盘与三档不透明度（`80% / 94% / 100%`）；点击小组件刷新键仅定向刷新当前卡片或当前总览页实例（最多 4 个）：

| 版式模式 | 适用对象 | 展示要点 |
| :--- | :--- | :--- |
| **额度型（余量模式）** | 窗口配额型 AI 订阅 | 72dp 液态渐变圆环 + 双窗口进度条 + 重置倒计时 |
| **余额型（计费模式）** | 预付费余额型 AI 平台 | 大号金额 + 今日消耗 + 预计可用天数 + 7 日面积图与预警线（绝不伪造百分比） |
| **多实例同屏总览** | 多实例聚合绑定 | 单卡同屏展示最多 4 个主力实例（支持「单页轮播」与「同屏总览」自由切换） |
| **服务器节点** | `qb-agent` 主机 | CPU / 内存 / 磁盘 / Load / 实时网速与 RTT，采用负载反向语义色 |
| **云账户到期** | 阿里云 / AWS 账户 | 赠金余额、最早到期倒计时与运行实例数 |
| **服务器 + 到期混合总览** | 云账户 + 多台节点 | 顶栏聚合云赠金到期倒计时 + 主体 3 行节点实时负载条 |

### 4. 趋势分析、燃尽预估与「别浪费」防过期洞察
- **余额燃尽估算**：基于近 7 日样本自动过滤充值/回升日与噪声差分，计算今日消耗、日均消耗与预计可用天数。
- **30 天消耗热力日历**：标准 7 列周对齐日历网格（余额型按日余额差，额度型按周窗口剩余百分比日差），支持点选查看当日明细。
- **异常预警与线性预测**：今日消耗达到近 7 日中位数 2.5 倍时自动提示异常；余额型提供 7 日最小二乘线性回归预测线与预计触线时间。
- **「别浪费」防过期顾问**：自动扫描即将重置且余量偏高的 AI 配额窗口（短窗口 / 周窗口 / 月窗口），在首页建议卡、Hero「趁早用」角标、详情页与小 Q 语录中联动提醒。
- **多平台账单汇总**：首页按币种（CNY / USD）自动汇总今日 / 近 7 日 / 近 30 日花费并呈现消耗占比与 Top 5 榜单。

### 5. 云账户免 SDK 签名与服务器实时雷达
- **纯 Kotlin 零 SDK 签名**：内置阿里云 `ACS3-HMAC-SHA256` 与 AWS `SigV4` 签名实现，仅调用免费只读接口。
- **赠金自动扣减**：阿里云接入按日/按月账单自动扣减锚定赠金并支持 12 地域 ECS 自动扫描；AWS 基于运行中 EC2 实例规格 + 区域 + 公网 IPv4（\$0.005/h）自动估算日费扣减赠金（免 Cost Explorer 费用），支持手动覆盖日费。
- **实时心跳与进程 / Docker 透视**：`qb-agent` 纯 Python 3 零依赖采集 `/proc` Top 5 内存进程与 `/var/run/docker.sock` 容器运行态；服务器详情页提供每 2.5 秒实时滚动的发光 ECG 心跳波形（RTT + 上下行网速），云账户详情页可直接内嵌关联节点监控。

### 6. 刷新引擎、分级预警与安全隐私
- **稳健并发调度**：WorkManager 周期刷新支持 `15 / 30 / 60` 分钟与「仅 Wi-Fi 自动刷新」；`RefreshEngine` 固定并发上限 4、单实例 60 秒手动冷却、云账户 2 小时自动节流与指数退避；单实例失败保留上次成功快照，互不影响。
- **全类型分级预警**：覆盖余额跨预警线 / 转负、额度 5h / 周窗口低余量、燃尽 ≤ 3 天、云赠金 `30 / 7 / 3 / 1` 天防反薅提醒、服务器内存/磁盘跨级与连续 2 次失败离线防抖；支持全局总开关、23:00–08:00 夜间免打扰与单实例静音。
- **Fluid Glass 与本地加密**：5 套和谐主题色盘（晴海清青 / 青翠森语 / 星际钴蓝 / 暮光紫藤 / 暖阳陶土）、重力传感器驱动液面晃动、逐位翻滚数字与独立流光开关；所有密钥经 AndroidKeyStore AES-256-GCM 加密存储，支持无密钥 JSON 配置备份（`quota-board/config`）与一键清空历史。

---

## 支持的监控来源

### AI 平台（7 个）

| 平台来源 | 拉取接口 | 指标与计费口径 | 默认 Host |
| :--- | :--- | :--- | :--- |
| **智谱 GLM Coding Plan** | `GET /api/monitor/usage/quota/limit`（Bearer，失败回退裸 Key） | 5 小时 / 每周窗口余量（`100 − percentage`） | `open.bigmodel.cn`（国际版 `api.z.ai`） |
| **DeepSeek 开放平台** | `GET /user/balance`（Bearer） | 账户余额 + 赠送余额（CNY/USD），按实例预警线衡量 | `api.deepseek.com` |
| **OpenRouter** | `GET /api/v1/auth/key`（Bearer） | 单 Key 额度（USD）：有 `limit` 显示剩余额与百分比；无 `limit` 仅示已用量 | `openrouter.ai` |
| **硅基流动** | `GET /v1/user/info`（Bearer） | 账户余额（`totalBalance` 优先，回退 `balance`）+ 赠送余额（CNY） | `api.siliconflow.cn` |
| **Moonshot (Kimi)** | `GET /v1/users/me/balance`（Bearer） | 可用余额（`available_balance`，回退 `total_balance`）+ 代金券（CNY） | `api.moonshot.cn` |
| **OpenCode Go** | `GET /zen/go/v1/usage` + `/console/api/policies/current-budgets` | 5 小时 / 每周 / 月度窗口余量 + Console 预算余额（USD） | `opencode.ai` |
| **Command Code** | `GET /v1/billing/credits`（`orgId` 取自 `/v1/whoami`） | 5 小时 / 每周窗口余量 + 三项积分合计余额（USD） | `api.commandcode.ai` |

### 云账户与服务器（3 个）

| 平台来源 | 协议 / 接口 | 监控指标口径 | 默认 Host |
| :--- | :--- | :--- | :--- |
| **阿里云账户** | `business.aliyuncs.com` + `ecs.<region>.aliyuncs.com`（RAM 只读，ACS3 签名） | 代金券 / 储值卡 / 兑换券聚合余额、最早到期倒计时、现金余额、账单自动扣减与 ECS 逐台明细 | `business.aliyuncs.com` |
| **AWS 账户** | `ec2.<region>.amazonaws.com` + `freetier.us-east-1.amazonaws.com`（IAM 只读，SigV4） | 赠金到期倒计时与余额（按运行 EC2 估算日费自动扣减）、多 Region EC2 明细与 Free Tier 余量 | `ec2.ap-northeast-1.amazonaws.com` |
| **服务器节点（`qb-agent`）** | `GET http(s)://<host>/metrics`（Bearer Token，纯 Python 3 探针） | 内存（含 MiB 与 Swap）、CPU、磁盘分区、Load、Uptime、实时网速、RTT、Top 5 进程与 Docker 容器 | `http://127.0.0.1:19876` |

> [!NOTE]
> **扩展新来源（UI 零改动）**：在 `adapter/SourceSpecs.kt` 的 `SourceRegistry` 注册 `SourceSpec` → 实现 `MonitorAdapter`（HTTP 请求 + 纯函数容错解析）并加入 `MonitorAdapterRegistry` → 补充 `ic_source_*` 矢量图标与解析单测，应用内与 4×2 桌面小组件即自动适配。

---

## 系统架构

```mermaid
flowchart TB
    subgraph UI["表现层 · Jetpack Compose (Material 3) & RemoteViews"]
        Home["QuotaConfigActivity<br/>三段底栏 · Hero · 账单 · 日常"]
        Detail["MonitorDetailActivity<br/>指标 · 热力日历 · ECG 雷达"]
        OtherUI["Add / Settings / WidgetConfig<br/>StandBy 副屏 · BriefingReader"]
        Widget["QuotaWidgetLargeProvider<br/>4×2 桌面小组件 (6 套自适应版式)"]
    end

    subgraph Engine["调度与领域引擎"]
        Refresh["RefreshEngine<br/>并发 4 · 60s 冷却 · 分级节流 · 退避"]
        Work["RefreshScheduler + WorkManager<br/>15 / 30 / 60min · Wi-Fi 策略"]
        Analytics["TrendMath · QuotaWasteAdvisor<br/>FocusEngine · AmbientSoundEngine"]
        Briefing["FeedParser · BriefingStore<br/>RSS / Atom / GitHub Releases"]
        Alert["AlertNotifier + NotifierPolicy<br/>全类型分级预警 · 夜间免打扰"]
    end

    subgraph Adapters["来源适配层 · SourceRegistry + 10 Adapters"]
        AI["7 × AI 平台适配器<br/>GLM / DeepSeek / OpenRouter / ..."]
        Cloud["云账户免 SDK 签名<br/>Aliyun (ACS3) · AWS (SigV4)"]
        Agent["ServerAgentAdapter<br/>qb-agent/v1 只读探针协议"]
    end

    subgraph Storage["持久化与安全层"]
        Room["Room v3 (MonitorDatabase)<br/>Instance / Status / Snapshot / History / Trend"]
        Crypto["KeyCrypto (AndroidKeyStore)<br/>AES-256-GCM 凭证加密"]
        Backup["ConfigBackup<br/>无密钥 JSON 导入导出"]
    end

    Home & Detail & OtherUI --> Refresh
    Home & Detail --> Analytics
    Home & OtherUI --> Briefing
    Widget --> Refresh
    Work --> Refresh
    Refresh --> AI & Cloud & Agent
    Refresh --> Room
    Refresh --> Alert
    Room <--> Crypto
    OtherUI --> Backup
```

<details>
<summary><strong>展开查看完整仓库目录结构</strong></summary>

```text
quota-board/
├── build.gradle.kts / settings.gradle.kts / gradle.properties
├── build.ps1                                # Windows 一键构建脚本（默认 assembleRelease）
├── CHANGELOG.md                             # 全部版本迭代记录
├── docs/
│   ├── DESIGN.md                            # Design System v3 & Fluid Glass 设计规范
│   ├── SERVER_MONITOR_DESIGN.md             # 服务器与云账户监控架构设计
│   └── ROADMAP.md                           # 产品与工程演进规划
├── server-agent/
│   ├── qb_agent.py                          # 纯 Python 3 零依赖只读服务器探针
│   └── README.md                            # 探针部署与阿里云 / AWS 只读凭证教程
├── screenshots/                             # 界面视觉截图
├── dist/                                    # 历史版本 APK 归档
├── tools/gen_previews.py                    # 小组件预览图生成脚本
├── .github/workflows/
│   ├── ci.yml                               # push / PR 自动单测、Lint 与 Debug 构建
│   └── release.yml                          # v* tag 自动签名构建与 GitHub Release
└── app/
    ├── build.gradle.kts                     # 版本号 / 签名 / R8 混淆与资源压缩配置
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── java/com/glmquota/widget/
        │   │   ├── GlmQuotaApp.kt           # Application：主题与壁纸变化监听
        │   │   ├── *Activity.kt             # 7 个 Compose 页面（含 StandBy 与早报阅读页）
        │   │   ├── ui/                      # 主题、传感器物理、组件库、home/ 与 detail/ 模块
        │   │   ├── adapter/                 # SourceSpecs + 10 个来源适配器
        │   │   ├── data/                    # Room、刷新引擎、燃尽/防过期数学、预警、加密与备份
        │   │   ├── QuotaWidgetLargeProvider.kt / WidgetRenderer.kt / WidgetStyle.kt
        │   │   └── RefreshScheduler.kt / QuotaRefreshWorker.kt / RefreshFeedback.kt
        │   └── res/
        │       ├── layout/                  # 6 套 4×2 桌面小组件 RemoteViews 布局
        │       ├── xml/                     # quota_widget_info_large.xml 等
        │       ├── drawable/                # 图标、10 来源品牌矢量标与玻璃底图
        │       └── values/ + values-night/
        └── test/                            # 20 套 JUnit 单元测试（适配器 / 数学 / 防过期 / 专注 / RSS / 策略 / 备份）
```

</details>

---

## 快速上手

1. **安装应用**：前往 [GitHub Releases](https://github.com/X-xiaoNian/quota-board/releases) 下载最新签名 APK（或本地自行构建），在 Android 设备上完成安装。
2. **接入监控实例**：打开「余量看板」→ 点击右上角 `+` → 选择 **AI 订阅 / 云账户 / 服务器节点** → 按三步引导完成鉴权校验与预警线配置。
   - 如需部署 `qb-agent` 探针或申请阿里云 / AWS 最小权限只读凭证，请参阅 [探针部署与云凭证教程](server-agent/README.md)（App 添加向导内亦支持一键复制 AI 配置提示词）。
3. **放置 4×2 桌面小组件**：长按手机桌面空白处 → 组件 / 原子组件 → 选择「余量看板」4×2 小组件 → 绑定单个实例、多实例轮播或同屏总览。
4. **开启后台保活（vivo / OriginOS 推荐）**：进入 App「设置 → 后台保活与刷新诊断」，按指引放行通知权限与电池优化白名单，并在 i 管家开启「自启动」与「允许后台高耗电」，确保后台定时刷新稳定运行。

---

## 构建、测试与发布

### 本地构建与验证

项目要求 **JDK 17（需含 `jlink`）**、**Gradle 8.10.2** 与 **Android SDK 35**。Windows 环境已通过 [`build.ps1`](build.ps1) 固化 JDK、SDK 与仓库内缓存路径：

```powershell
.\build.ps1                        # 默认执行 assembleRelease（正式签名 + R8 混淆压缩）
.\build.ps1 assembleDebug          # 构建调试包
.\build.ps1 testDebugUnitTest      # 运行全部 20 套 JUnit 单元测试
.\build.ps1 lintDebug              # 执行 Android Lint 静态检查

# 如遇 PowerShell 执行策略拦截：
pwsh -ExecutionPolicy Bypass -File .\build.ps1
```

Linux / macOS 或标准 Gradle 环境可直接执行：

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

| 产物类型 | 默认输出路径 | 说明 |
| :--- | :--- | :--- |
| **正式签发 APK** | `app/build/outputs/apk/release/app-release.apk` | 使用未入库的 `release.keystore` + `keystore.properties` 签名，开启 `minifyEnabled` 与 `shrinkResources` |
| **R8 混淆映射** | `app/build/outputs/mapping/release/mapping.txt` | 随正式版发布归档 |
| **调试版 APK** | `app/build/outputs/apk/debug/app-debug.apk` | 用于本地联调与 CI 验证 |

### 自动化 CI / CD 流程

- **持续集成（[`.github/workflows/ci.yml`](.github/workflows/ci.yml)）**：每次推送到 `main` 或发起 Pull Request 时，自动执行 `testDebugUnitTest` → `lintDebug` → `assembleDebug` 并上传 Debug APK 产物。
- **自动发版（[`.github/workflows/release.yml`](.github/workflows/release.yml)）**：
  1. 在 [`app/build.gradle.kts`](app/build.gradle.kts) 递增 `versionCode` / `versionName`，并在 [`CHANGELOG.md`](CHANGELOG.md) 顶部追加对应版本说明。
  2. 推送与 `versionName` 一致的 `v*` 标签（例如 `v1.54`）。
  3. GitHub Actions 自动校验标签一致性、还原签名配置、执行单元测试与 `assembleRelease`、`apksigner` 验签，并创建 GitHub Release 上传 `quota-board-<version>.apk`、`mapping.txt` 与 `SHA256SUMS.txt`。

---

## 已知限制与设计边界

| 限制项 | 原因与当前策略 |
| :--- | :--- |
| **余额型平台无官方百分比** | DeepSeek、硅基流动、Moonshot 等仅返回账户金额；客户端坚持不伪造百分比，统一以「金额 + 实例级预警线 + 燃尽天数」呈现。 |
| **AWS Credits 无公开免费 API** | AWS 未提供免费读取控制台赠金余额与到期日的 API（Cost Explorer 按次收费，客户端绝不调用）；需在 App 内手动锚定初始赠金与到期日，后续由运行中 EC2 实例规格自动估算日费扣减。 |
| **第三方接口限频保守策略** | 为避免触发未知上游限频，客户端统一实施单实例 60 秒手动冷却、WorkManager 周期调度与云账户 2 小时自动刷新节流。 |
| **国产 ROM 后台调度限制** | Android Doze 与部分 ROM 后台冻结策略可能延迟 WorkManager 周期任务，需按「设置 → 后台保活与刷新诊断」完成白名单放行。 |

---

## 配套文档

| 文档 | 内容说明 |
| :--- | :--- |
| [CHANGELOG.md](CHANGELOG.md) | 全部版本迭代记录与发布历史 |
| [docs/DESIGN.md](docs/DESIGN.md) | Design System v3（Porcelain & Obsidian）、Fluid Glass 与动效视觉规范 |
| [docs/SERVER_MONITOR_DESIGN.md](docs/SERVER_MONITOR_DESIGN.md) | 云账户免 SDK 签名与 `qb-agent` 服务器监控架构设计 |
| [server-agent/README.md](server-agent/README.md) | `qb-agent` 探针部署教程、阿里云 / AWS 最小权限只读凭证指南（含 AI 提示词） |
| [docs/ROADMAP.md](docs/ROADMAP.md) | 产品与工程演进规划及架构决策记录（ADR） |

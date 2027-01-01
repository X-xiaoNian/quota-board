# 更新日志 · Changelog

> 本文件记录 **余量看板（quota-board）** 的全部版本迭代历史。新版本条目按时间倒序追加于最上方；当前版本号以 [`app/build.gradle.kts`](app/build.gradle.kts) 中的 `versionCode` / `versionName` 为唯一准绳。
> 配套文档：[项目主页](README.md) · [UI 设计规范](docs/DESIGN.md) · [服务器与云监控架构](docs/SERVER_MONITOR_DESIGN.md)

| 当前版本 | Version Code | 发布日期 | 演进摘要 |
| :--- | :--- | :--- | :--- |
| **`v1.54`** | `56` | `2026-12-31` | 官方早报支持应用内沉浸阅读与 WebView 安全沙箱 |

<details>
<summary><strong>展开查看全部历史版本索引（v1.54 → v1）</strong></summary>

- `1.54`（2026-12-31）· `versionCode 56` ← 当前
- `1.53`（2026-12-31）· `versionCode 55`
- `1.52`（2026-12-31）· `versionCode 54`
- `1.51`（2026-12-31）· `versionCode 53`
- `1.50`（2026-12-31）· `versionCode 52`
- `1.49`（2026-12-30）· `versionCode 51`
- `1.48`（2026-12-29）· `versionCode 50`
- `1.47`（2026-12-29）· `versionCode 49`
- `1.46`（2026-12-29）· `versionCode 48`
- `1.45`（2026-12-29）· `versionCode 47`
- `1.44`（2026-12-29）· `versionCode 46`
- `1.43`（2026-12-29）· `versionCode 45`
- `1.42`（2026-12-29）· `versionCode 44`
- `1.41`（2026-12-29）· `versionCode 43`
- `1.40`（2026-12-27）· `versionCode 42`
- `1.39`（2026-12-27）· `versionCode 41`
- `1.38`（2026-12-27）· `versionCode 40`
- `1.37`（2026-12-25）· `versionCode 39`
- `1.36`（2026-12-25）· `versionCode 38`
- `1.35`（2026-12-24）· `versionCode 37`
- `1.34`（2026-12-24）· `versionCode 36`
- `1.33`（2026-12-24）· `versionCode 35`
- `1.32`（2026-12-24）· `versionCode 34`
- `1.31`（2026-12-24）· `versionCode 33`
- `1.30`（2026-12-24）· `versionCode 32`
- `1.29`（2026-12-24）· `versionCode 31`
- `1.28`（2026-12-24）· `versionCode 30`
- `1.27`（2026-12-24）· `versionCode 29`
- `1.26`（2026-12-22）· `versionCode 28`
- `1.25`（2026-12-22）· `versionCode 27`
- `1.24`（2026-12-22）· `versionCode 26`
- `1.23`（2026-12-22）· `versionCode 25`
- `1.22`（2026-12-22）· `versionCode 24`
- `1.21`（2026-12-22）· `versionCode 23`
- `1.20`（2026-12-22）· `versionCode 22`
- `1.19`（2026-12-22）· `versionCode 21`
- `1.18`（2026-12-22）· `versionCode 20`
- `1.17`（2026-12-22）· `versionCode 19`
- `1.16`（2026-12-22）· `versionCode 18`
- `1.15`（2026-12-21）· `versionCode 17`
- `1.14` / `1.13` / `1.12.3` / `1.12.2` / `1.12.1` / `1.12.0`（2026-12-20 → 12-21）
- `1.10.0`（2026-12-20）· `versionCode 10`
- `1.9.0`（2026-12-19 → 12-20）· `versionCode 9`
- `v1–v8` 内部迭代（2026-12-19）

</details>

---

## 1.54（2026-12-31）

### 官方早报支持应用内直接阅读（`BriefingReaderActivity.kt`）

- **应用内沉浸阅读页**：点击早报条目直接在 App 内打开阅读，不再强制跳出系统浏览器；顶部栏紧贴浅色瓷白 / 深色曜石主题，内置加载进度条、来源与域名展示、页内历史返回（系统返回键优先回退网页历史）、一键同步收藏、刷新、复制链接与「外部浏览器打开」兜底入口；加载异常时展示摘要与重试卡片。
- **内置网页安全防护**：仅放行标准 `http/https` 链接，禁用本地文件/内容协议访问与混合内容加载，不暴露原生脚本桥接，离开页面自动清理释放 WebView 资源。

## 1.53（2026-12-31）

### 第 3 Tab 改名「日常」与早报前置 · 浅色瓷白玻璃主题全面调优

- **第 3 Tab 改名「日常」并置顶官方早报（`HomeChrome.kt` + `BriefingTab.kt` + `QuotaConfigActivity.kt`）**：
  - 底部悬浮栏第 3 Tab 由「专注」更名为「日常」并换用全新双星芒矢量图标 `ic_qb_daily.xml`，兼顾官方早报与专注陪跑；专注运行中仍实时展示倒计时与青点，未专注但有未读早报时亮起紫色微光点；
  - 顶部二段切换调整为「官方早报」居左默认展开、「专注陪跑」居右，进入「日常」即可第一时间浏览官方资讯。
- **浅色瓷白玻璃（Porcelain Glass）全面调优（`QBTheme.kt` + `QBLuminescence.kt` + `QBComponents.kt` + `QBMascot.kt`）**：
  - 5 套主题预设浅色画布深化为通透的冷/暖雾面底色（加深画布与纯白卡片的明度落差），文字层级更利落，玻璃阴影与底边描边按色系精准着色；
  - 首页浅色模式增加柔雾天光底晕，强化 `QBAuroraGlow` 双核极光光团与 `qbAuroraBorder` 扫光描边在浅底上的通透显色；
  - 为 `QBElevatedCard`、`QBSectionCard`、`QBIconButton`、`QBMascotBanner`、`WasteAdvisorCard`、早报卡片与悬浮毛玻璃底栏补齐轻盈层次投影与高光描边，使白色主题拥有接近深色曜石主题的立体精致感。

## 1.52（2026-12-31）

### 官方直连早报（RSS / Atom / GitHub Releases）· 工作台双模联动

- **零依赖 RSS 2.0 / Atom / GitHub Releases 解析器（`FeedParser.kt` + `FeedParserTest.kt`）**：
  - 预置 10 个官方公开直连源（OpenAI News、Google DeepMind、Hugging Face、Simon Willison、Claude Code / Ollama / llama.cpp GitHub Releases、阮一峰周刊、少数派、Hacker News），无需登录、零算法推荐；
  - 支持直接粘贴任意 RSS/Atom URL 或输入 GitHub 仓库简写 `owner/repo` 自动展开为 `releases.atom` 追更发版；附带 6 组解析与时间格式化单测。
- **并发早报仓库与工作台界面（`BriefingStore.kt` + `BriefingTab.kt`）**：
  - 第 3 Tab 升级为「工作台」，顶部一键切换「专注陪跑」与「官方早报」，支持分类筛选（全部 / 未读 / AI 官方 / 发版追更 / 极客社区 / 收藏）、已读与收藏持久化、一键全部已读、单源失败保留缓存与订阅源管理弹窗；
  - 专注休息或待机时在专注页顺带展示一条最新未读早报快捷入口，休息 5 分钟随手刷两眼。

## 1.51（2026-12-31）

### 第 3 Tab「专注陪跑」· 小 Q 赛博耳机 · 纯本地白噪音 · StandBy 专注副屏

- **首页 3 Tab 毛玻璃底栏 + 「专注」陪跑工作台（`FocusTab.kt` + `FocusEngine.kt`）**：
  - 底栏升级为「订阅 / 服务器 / 专注」三段式毛玻璃导航，专注运行中切去其他页会在底栏实时显示剩余 `MM:SS` 与青色指示点；
  - 液态沙漏主卡结合陀螺仪物理液面随倒计时平滑排空，支持写代码 / 调试 / 读文档等主题标签、`15 / 25 / 45 / 60` 分钟专注与 `5 / 10 / 15` 分钟短休、临时 `+5` 分钟加时与近 7 天专注节拍柱状图；休息时若存在快过期 AI 额度会顺带弹出「别浪费」卡片；
  - 附带 `FocusEngineTest.kt`（7 组纯逻辑单元测试）。
- **纯本地实时白噪音合成器（`AmbientSoundEngine.kt`）**：
  - 基于原生 `AudioTrack` 零依赖、零权限、零音频包体实时合成「细雨 / 机房 / 溪流」三套环境白噪音及柔和风铃完成音，全链路绑定生命周期 `ON_PAUSE` 立即静音释放。
- **小 Q 专注态与 StandBy 专注副屏联动（`QBMascot.kt` + `StandByActivity.kt`）**：
  - 小 Q 新增 `FOCUS`（佩戴赛博头戴式降噪耳机）与 `BREAK`（笑眼喝茶休息）两种情绪态；
  - StandBy 横屏 OLED 副屏新增「专注时钟 / 监控轮播」一键切换，支持从专注页直达专注副屏并在副屏直接暂停、继续或 `+5` 分钟，同时保持白噪音与防烧屏微位移。

## 1.50（2026-12-31）

### 活物感算力小 Q · 「别浪费」防过期提示 · 首页/详情页模块化收口

- **活物感算力小 Q（`QBMascot.kt` + `QBSensorPhysics.kt` + `StandByActivity.kt`）**：
  - 传感器新增 `DisplayManager` 旋转轴重映射、俯仰角（`pitch`）、扣放检测（`faceDown`）与摇晃晕眩能量（`shakenEnergy`）；
  - 小 Q 瞳孔随手机倾角真实追视、Q 形小尾巴随情绪摇摆；新增 **打盹（`SLEEPY`，深夜或手机扣放冒 Zzz 气泡）**、**眩晕（`DIZZY`，摇一摇后蚊香眼 + 头顶转星星）**、**撒娇开心（`HAPPY`，三连拍或长按撸它笑眯眼 + 腮红 + 闪星）**、**催用（`NUDGE`，额度快过期时主动提醒）** 四种新状态；全部服务器稳健运行且正常时佩戴隐藏小皇冠彩蛋；
  - 横屏 StandBy 赛博副屏同步接入传感器追视与点击撸宠互动。
- **「别浪费」防过期额度顾问（`QuotaWasteAdvisor.kt` + `QuotaWasteAdvisorTest.kt`）**：
  - 自动扫描启用的 AI 窗口型订阅（短窗口 / 周窗口 / 月窗口），识别「即将重置但剩余比例仍然较高」的配额并按紧迫度排序（自动跳过超 2 小时陈旧快照与非窗口型监控）；
  - 首页新增 `WasteAdvisorCard`（点击直达对应详情）、Hero 额度卡右上角显示「趁早用」角标、详情页顶部给出防过期提示、小 Q 与 StandBy 同步播报优先使用建议；附带 7 组纯逻辑单元测试。
- **代码架构模块化收口（`ui/home/` + `ui/detail/`）**：
  - 将 2500+ 行的 `QuotaConfigActivity.kt` 拆分为 `ui/home/HomeChrome.kt`、`HomeHeroCards.kt`、`HomeMonitorList.kt` 与精简 Activity 编排层；
  - 将 2370 行的 `MonitorDetailActivity.kt` 拆分为 `ui/detail/DetailSections.kt`、`DetailDialogs.kt` 与精简主屏幕编排层；同步刷新文档与版本号。

## 1.49（2026-12-30）

### 陀螺仪液面物理 · 算力小 Q · OLED 赛博副屏 · 服务器实时雷达 · 预警与定向刷新全闭环

- **陀螺仪真实液面物理 + 摇一摇刷新（`QBSensorPhysics.kt`）**：重力/加速度传感器驱动 `QBFluidLevel` 液面随手机倾角真实晃动，微气泡按倾斜液面动态裁切不飘出水面；首页支持防误触双峰值「摇一摇刷新」；全链路绑定 `ON_RESUME` / `ON_PAUSE` 生命周期，退后台立即注销零耗电。
- **会呼吸的「算力小精灵」（`QBMascot.kt`）**：首页新增纯 Canvas 液态 Q 形小精灵，随全局状态在惬意 / 超频 / 留意 / 失联 / 同步 5 种情绪间实时变色与切换表情，点击触发弹簧跳跃与俏皮状态语，右侧直达横屏副屏。
- **横屏 OLED「StandBy 赛博副屏」（`StandByActivity.kt`）**：纯黑防烧屏副屏模式（强制深色高对比度 + 每分钟 ±5dp 微位移 + 屏幕常亮 + 夜间护眼降亮），左侧大号流光时钟与小 Q 状态，右侧每 8 秒轮播全部启用监控的核心遥测，退后台自动暂停所有定时器与刷新。
- **服务器进阶雷达（`qb_agent.py` + `QBServerRadar.kt`）**：纯 Python 3 探针新增零依赖 `/proc` Top 5 内存进程与 `/var/run/docker.sock` Docker 容器状态（向后兼容旧版探针）；服务器详情页新增每 2.5 秒实时滚动的发光 ECG 心跳波形（RTT + 上下行网速，支持暂停且退后台自动停）与进程/容器透视卡片。
- **额度型低余量预警 & 可配策略**：`AlertNotifier` 补齐额度型（5h / 周窗口）跨阈值预警且按 `(monitorId, kind)` 隔离通知 ID 防互相覆盖；设置页新增「预警与自动刷新」卡片（预警总开关 / 23:00–08:00 免打扰 / 15·30·60 分钟刷新频率 / 仅 Wi-Fi 自动刷新）；详情页新增单实例「通知开 / 已静音」开关。
- **4×2 桌面小组件定向刷新 & 性能提升**：点击小组件刷新按钮改为仅刷新当前卡片/当前总览页绑定实例；首页数据查询与聚合迁至 `Dispatchers.IO` 协程，`RefreshEngine` 线程池并发提升至 4；云账户列表行支持回退约剩天数并在刷新时并发刷新关联服务器节点；同步重构 `README.md` 与清理过时资源文案。

## 1.48（2026-12-29）

### 云账户卡片与实例明细全面打磨 + 隐藏已关联重复节点

- **云账户大字智能回退**：未填到期日期时，首页与详情页主卡大字自动回退为「约剩 N 天（按日均估算）」或赠金余额，不再显示 `—`。
- **重设计云账户「指标明细」**：费用汇总与「云端实例」分区展示；实例改为两行圆角卡片（实例名自动省略 + 右侧状态 + 副行规格与区域），长名称不再挤乱排版；全局 [`QBMetricRow`](app/src/main/java/com/glmquota/widget/ui/components/QBComponents.kt) 增加左侧省略保护。
- **隐藏已关联节点重复项**：已关联到阿里云 / AWS 的 `qb-agent` 节点自动从首页「服务器」Tab 的轮播和「服务器节点」列表中隐藏，仅在对应云账户详情页内嵌展示（保留底部红点异常提醒）。
- **消除首页 AWS 卡片空白占位**：移除混排高卡片并为首页 `CloudHeroCard` 补上日费 / 月费行，高度自然齐整。

## 1.47（2026-12-29）

### 修复云账户详情页「实例监控 / 关联节点」板块未渲染

- **补全云账户详情页渲染调用**：修复 `v1.46` 中 [`CloudLinkedNodesSection`](app/src/main/java/com/glmquota/widget/MonitorDetailActivity.kt) 在 `DetailScreen` 漏挂载导致「实例监控（CPU / 内存 / 磁盘 / 网络）」与「关联节点」按钮未显示的问题。

## 1.46（2026-12-29）

### 阿里云/AWS 赠金自动扣减 + 云账户内嵌 `qb-agent` 实时监控 + 磁盘标签优化

- **修复阿里云按量 ECS `26666 天` 误判**：跳过 `PostPaid` 按量实例的 `2099-12-31` 永久占位到期日，不再干扰真实赠金倒计时。
- **阿里云每日计费 + 手动赠金自动扣减**：复用现有 `AliyunBSSReadOnlyAccess` 接入 `QueryAccountBill`（按日）与 `QueryBillOverview`（按月），按 `PretaxAmount + DeductedByCoupons` 计入优惠券抵扣后的真实消耗；在详情页「编辑」填入当前赠金余额（可选起算日期）后，每次刷新自动扣减后续账单，并展示昨日/今日计费、本月累计与按日均预计可用天数。
- **AWS 按运行中 EC2 日费自动扣减赠金**：基于 `DescribeInstances` 自动按运行实例规格 + 区域 + 公网 IPv4（\$0.005/h）估算日费（免 Cost Explorer 费用），支持在「编辑」里手动覆盖每日费用与起算日期，自动按天数扣减手动锚定的 USD 赠金余额。
- **云账户详情页直接内嵌 `qb-agent` 实时监控（方案 A）**：支持自动按主机名匹配或手动多选关联已有 `qb-agent` 节点，在阿里云 / AWS 详情页直接展示每台实例的 CPU、内存、磁盘、Load、实时上下行网速与 24h 内存趋势折线图，点击直达节点详情。
- **去掉根磁盘多余斜杠**：首页、详情页与 4×2 桌面小组件的根分区统一显示为 `磁盘`（额外数据盘仍保留挂载点如 `磁盘 /data`）。

## 1.45（2026-12-29）

### 阿里云全卡券聚合 + ECS 全地域自动扫描 + 子接口诊断

- **阿里云赠金/卡券全覆盖**：在 `QueryCashCoupons`（代金券）之外新增 `QueryPrepaidCards`（储值卡）与 `QueryRedeem`（兑换券）聚合查询，覆盖高校/活动赠金与储值卡余额及最早到期日。
- **ECS 全地域自动扫描**：当填写的 Region 拼写错误、为空或查到 0 台时，自动并发扫描国内与海外 12 个常用地域，自动找出账户下所有 ECS 实例并展示逐台规格与状态，不再因为填错 Region 导致实例空白。
- **子接口错误透明诊断**：若卡券或 ECS 子接口因 RAM 权限不足等原因失败，在详情页「指标明细」直接展示原因，不再静默显示 `—`。

## 1.44（2026-12-29）

### 阿里云签名彻底修复 + 云实例明细 + 悬浮毛玻璃底部导航栏

- **修复阿里云 ACS3-HMAC-SHA256 签名**：补齐 `CanonicalHeaders` 与 `SignedHeaders` 之间的规范空行，经阿里云真实服务端 `CanonicalRequest` SHA-256 逐位比对通过，彻底解决 `SignatureDoesNotMatch`。
- **云账户逐台实例明细 & AWS 多区域支持**：AWS 支持逗号分隔多 Region 查询（如 `ap-northeast-1,ap-southeast-1`）；阿里云 ECS 与 AWS EC2 均在详情页「指标明细」逐台列出实例名称、规格（如 `t4g.micro`）、运行状态与所在 Region；修复到期倒计时副标「后重置」为「后到期」，AWS 详情隐藏无意义的空「现金余额」砖。
- **首页订阅 / 服务器彻底分离 + 毛玻璃底部菜单**：新增悬浮毛玻璃底部导航栏（`FrostedBottomNavBar`，双层柔焦玻璃 + 顶边高光 + 弹性滑动选中胶囊 + 异常红点提醒），将「订阅」与「服务器（云账户 + 节点分块）」独立分区，并配方向感知的滑动 + 淡入淡出过渡动画。

## 1.43（2026-12-29）

### 全新桌面应用图标

- **白底粗描边四色 Q 形仪表标**：重绘自适应桌面图标（`ic_launcher_foreground.xml` + 纯白 `ic_launcher_bg`），以珊瑚红 / 暖阳黄 / 薄荷绿 / 晴空蓝四色分块配合圆角粗黑描边，呼应余量仪表与「Q」首字母，融入主流手绘/扁平粗描边桌面图标包风格。

## 1.42（2026-12-29）

### 修复阿里云 / AWS 云账户连接与添加向导多项实测问题

- **修复阿里云 BSS 域名**：将阿里云费用中心端点从不存在的 `bssopenapi.aliyuncs.com` 更正为官方外网域名 `business.aliyuncs.com`（旧实例自动兼容迁移）。
- **修复云账户 AccessKey 拼装与 Region 落库**：修复添加向导中 `AccessKey ID` 与 `AccessKey Secret` 分框输入未拼接成 `ID:Secret` 导致校验/保存失败的问题；将用户填写的 `Region` 写入 `metaJson`；修复可选到期日留空时「验证并继续」按钮被禁用的问题。
- **完善错误提示与节流**：网络失败时透出真实错误原因（不再只报泛化提示）；云账户自动刷新最小间隔修正为 2 小时；阿里云在仅有余额/ECS 数据而无到期时间戳时正常展示而非报错。

## 1.41（2026-12-29）

### 服务器与云账户监控全链路落地（Phase 1–3）

- **纯 Python 3 零依赖探针（`server-agent/qb_agent.py`）与节点监控**：新增 `SERVER_AGENT` 来源与 `ServerAgentAdapter`（`qb-agent/v1` 协议），专为 1 GiB 小机（如 AWS `t4g.micro`）优化，监控内存（含 MiB 与 Swap）、CPU、磁盘分区（GiB 保留 1 位小数）、Load、Uptime、实时网速与 RTT；支持负载反向语义色（`<60%` 绿 / `60–79%` 琥珀 / `≥80%` 红）、内存与磁盘独立跨级预警、连续 2 次失败离线防抖告警，并开启 HTTP 明文访问兼容直连探针。
- **阿里云 & AWS 云账户监控（免 SDK，纯 Kotlin 签名）**：
  - `AliyunCloudAdapter`（ACS3-HMAC-SHA256）：调用免费只读接口 `QueryCashCoupons`、`QueryAccountBalance`、`DescribeInstances`，自动拉取代金券/赠金总额、最早到期日、现金余额与 ECS 运行实例数（兼容 BSS `Data` 包裹与无秒时间戳）。
  - `AwsCloudAdapter`（AWS SigV4）：调用免费只读接口 `EC2 DescribeInstances` 与可选 `GetFreeTierUsage`，结合 `metaJson` 手动锚定赠金到期日与余额（亦支持纯手动到期卡模式），提供 `30 / 7 / 3 / 1` 天阶梯防反薅预警（到期 ≤7 天且仍有运行实例时明确提醒关机/释放）。
  - 自动刷新按来源 `minAutoRefreshMs` 分级节流（云账户 2 小时），手动刷新不受限；Room 数据库无损迁移 v2→v3（新增 `metaJson` 列），同步兼容配置导出导入。
- **首页 / 详情 / 添加页三域协同**：首页新增 `全部 / AI 订阅 / 服务器` 分类筛选及服务器/云账户专属 Hero 卡与列表行；添加向导按「AI 订阅 / 云账户 / 服务器节点」三分组并内置「一键复制 AI 部署/配置提示词」；详情页支持随时编辑云账户手动到期日与赠金余额。
- **4×2 服务器桌面小组件**：在现有唯一 4×2 规格内新增服务器节点（`widget_server_large`）、云账户到期（`widget_cloud_large`）与服务器+到期混合总览（`widget_server_overview_large`）三套版式，完整适配浅色/深色/三档不透明度，配置页支持自由组合勾选与实时预览。

## 1.40（2026-12-27）

### App 本体流光、动效与微交互全面升级（Luminescence & Kinetic Motion）

- **流光光影引擎（`QBLuminescence.kt`）**：Hero 浮层卡接入 1dp 液态极光流光边框（常态 8.2s 慢流转 / 刷新态 1.6s 充能扫描）、双核慢漂移极光氛围光（右上平台品牌色 + 左下主题预设色）与刷新完成 750ms 斜向玻璃高光脉冲扫过。
- **流体组件立体升级（`QBFluidViz.kt`）**：余额液面波浪顶沿新增 1.25dp 液面反光高光边（Meniscus Highlight）与液内慢升微气泡；能量条内增 4.4s 柔和丝绸流光带；液态圆环进度弧末端新增柔和发光端头（Glow Cap）。
- **动能数据与微交互**：大金额与大百分比升级为逐位纵滑翻滚数字（`QBRollingText` Odometer）；首页 `HorizontalPager` Hero 接入 3D 跟手景深视差（缩放 / 透明度 / 极光错位）；监控列表行按压柔亮且右侧尖角轻向右移引导；预警/偏低/欠费/刷新中状态胶囊接入 2.2s 呼吸脉冲圆点（`QBPulseDot`）；验证 Key 失败接入 320ms 水平阻尼微震 + 触觉反馈（`qbErrorShake`）。
- **主题全域水彩变色 & 独立流光开关**：`QBTheme` 核心色板接入 `animateColorAsState`，切预设与深浅模式如水彩晕染平滑过渡；设置页「动效与光影」卡片新增独立的「流光氛围」开关。

## 1.39（2026-12-27）

### 多预设主题色系（5 套和谐色板 · 浅色通透协调升级）

- **告别浅色深黑块**：重调浅色模式下分组选中胶囊（`SwitchChips`）、右上角 `+` 新增按钮与详情页刷新按钮，改用柔和通透的 `chipSelectedBg` + `chipSelectedBorder` + `chipSelectedInk` 同色系搭配，与明亮画布浑然一体。
- **新增 5 套精选主题色系预设（`QBThemePreset`）**：
  - **晴海清青（默认）** `#0EA5E9 / #10B981` · 浅海冷白画布 `#F2F7FB`
  - **青翠森语** `#10B981 / #059669` · 清晨薄荷白画布 `#F2F8F5`
  - **星际钴蓝** `#2563EB / #3B82F6` · 冷瓷白画布 `#F3F6FA`
  - **暮光紫藤** `#7C3AED / #A855F7` · 柔雾紫白画布 `#F6F4FB`
  - **暖阳陶土** `#D97706 / #F59E0B` · 暖瓷米白画布 `#FAF7F2`
  - 每套预设均配有深浅双色同构微色温画布与高对比度语义色，切预设实时生效于全站 5 页与 4×2 桌面小组件。
- **设置页可视化色盘选择器**：外观卡片内置 5 枚渐变色球主题卡片，点选即时切换全站主题并联动上方 4×2 玻璃预览卡。

## 1.38（2026-12-27）

### 全方位体验升级：下拉刷新 · Hero 横滑 · 多平台账单 · 换 Key 保历史 · 4×2 同屏总览 · 后台保活诊断

- **首页交互与账单汇总**：接入 Material 3 `PullToRefreshBox` 下拉刷新；Hero 主卡升级为 `HorizontalPager` 支持手指左右滑动切平台，并与顶部平台胶囊双向联动（附底部胶囊页码指示点）；新增「多平台花费汇总」卡，按币种（CNY / USD）自动分组展示今日 / 近 7 日 / 近 30 日总花费及各账号占比彩条。
- **详情页原地换 Key 与置顶排序**：新增「换 Key」弹窗（支持剪贴板一键粘贴提取、可选自定义 Host、先调用适配器验真再保存），替换密钥完整保留 30 天趋势与热力日历；新增「置顶到首位」快捷动作，首页与小组件同步按新顺序展示。
- **4×2 桌面小组件「多实例同屏总览」模式**：新增 `widget_overview_large.xml` 与 `WidgetRenderer.buildOverviewLarge`，多实例绑定支持在「单页轮播」与「同屏总览（4行）」之间自由切换，一屏展示最多 4 个主力实例（真实品牌标 + 名称 + 副指标 + 实时余量/余额），点击任意行直达对应详情；绑定页顶部实时预览同步联动。
- **设置页后台保活与刷新诊断（vivo / OriginOS 适配）**：实时检测预警通知权限、电池后台白名单与 `WorkManager` 最近后台触发时间，提供一键直达系统通知/电池优化设置，从系统设置返回自动重检刷新状态。

## 1.37（2026-12-25）

### 视觉体验精调：首页顶栏重排 · 7 列日历热力格 · 物理动效重调

- **首页顶栏排版修复**：拆分为干净双行结构——行 1「余量看板」大标题与 3 枚图标按钮水平居中对齐，行 2 全宽承载「日期 · 监控数 + 需留意微胶囊 | 同步状态胶囊」，彻底消除文案被按钮挤压折行；列表中负金额改为 `−¥0.06` 前置符号。
- **详情页数据洞察重做为标准 7 列日历格子**：`QBHeatCalendar` 由 5 列纵向巨型方块改为「周一至周日 7 列 × ~5 行」标准日历网格（每格固定 36dp 高、9dp 圆角），格子内直接显示日期数字（今天描边标记、1 号月标、充值/回升日右上微点），上方附日期跨度与 5 阶图例，点选微弹并平滑切换底部明细条。
- **动效体系精调**：`QBMotion` 引入 `EaseOutExpo` 精密缓动与 `qbSpringFloat` 物理弹簧；首页切换同类平台时 Hero 卡外壳稳固原地、仅品牌光晕/液位/圆环/数字原地丝滑变形，跨类型切换改用 220ms 轻淡入 + 弹簧高度衔接，告别整卡横飞与归零重涨；刷新按钮改用 `Animatable` 结束时顺滑转完当前圈停稳；胶囊与分段切换补齐颜色平滑过渡，页面首帧增加克制渐进微浮现。

## 1.36（2026-12-25）

### 整体视觉升级：Design System v3（Porcelain & Obsidian · 精密流体仪表盘）

- **三套视觉系统合流**：彻底统一应用内 Compose（`QBTheme`）、液态数据可视化（`QBFluid`）与 4×2 桌面小组件（`WidgetStyle`）为同一套「冷瓷白 `#F3F6FA` / 深曜石 `#0A0E14`」色板与翡翠/琥珀/珊瑚红语义色；设置页主题三档（跟随系统 / 浅色 / 深色）同时驱动 App 本体与小组件，并自动适配系统栏图标亮暗。
- **轻量矢量图标集与组件库 v3**：新增 13 枚统一描边轻量 Vector Drawable 图标，全面替换纯字符按钮；`QBComponents` 新增 `QBElevatedCard`（顶部 1dp 玻璃高光描边 + 平台品牌径向微光晕）、`QBMoneyText`（货币符号 60% 基线缩排 + 小数降对比度 + `tnum`）、`QBTopBar`、`QBIconButton`、`QBToggle`、`qbPressable` 按压弹性微缩与触觉反馈；`QBSegmented` 升级为现代轨道滑块样式；`QBFluidLevel` 补全刷新态斜向 Shimmer 与预警水位标注。
- **首页与监控详情重设计**：首页动线重排——极简顶栏（含 `+` / 刷新旋转 / 设置图标键）→ 横向可滚动 `LazyRow` 平台切换胶囊 → Hero 玻璃浮层卡置顶（余额型 3 格对称燃尽指标砖，额度型 122dp 液态圆环 + 嵌套窗口条）→「全部监控一览」分组列表（每行右侧直接展示核心余量百分比 + 迷你能量条或余额金额）→「消耗洞察」置于下方；详情页升级品牌微光头卡 + 4 枚图标操作砖、修复 `AmountHero` 币种硬编码 `CNY` 问题、热力日历增加星期标与 5 阶图例、刷新历史升级为时间轴样式。
- **添加 / 设置 / 绑定三页精修**：添加监控 Step 1 升级为 7 平台 2 列品牌网格卡片，Step 2 接入矢量粘贴/显隐键，Step 3 增加快捷阈值预设胶囊；设置页内置 4×2 玻璃质感实时预览卡并修复动效/数据卡片间距缺失；小组件绑定页新增 4×2 实时预览卡并修复余额型预警线单位显示。
- **4×2 桌面小组件同源重绘**：更新 6 套玻璃底（圆角 22dp + 深曜石 `#121821`）与翡翠流体进度条；`WidgetRenderer` 将 `SourceRegistry` 平台矢量标绘制为高清圆形品牌标 Bitmap，圆环放大至 72dp 并使用液态渐变弧，7 天面积图增加垂直渐变填充与末端发光锚点，全处金额跟随实例真实币种。

## 1.35（2026-12-24）

### 新来源：OpenCode Go · Command Code（余量型 + 余额型）

- 新增 `OpenCodeGoAdapter`：OpenCode Go 套餐 `GET https://opencode.ai/zen/go/v1/usage`（Bearer，`x-opencode-org-id` 取自 `/console/api/v2/me` 的 workspace.id）→ `rolling` / `weekly` / `monthly` 三窗口余量（`percent` 为已用，显示 `100 − percent`；`rate-limited` 为 100% 已用）；Console 预算 `GET https://opencode.ai/console/api/policies/current-budgets` → `budget_balance`（USD，Σ(limitDollars − spentDollars)）。401 报 AUTH，403 报未开通套餐 AUTH。
- 新增 `CommandCodeAdapter`：`GET https://api.commandcode.ai/v1/whoami?limits=1` → orgId；`/v1/billing/credits?orgId=…` → `windowLimits.fiveHour` / `weekly` 窗口余量 `(cap − used) / cap` + `credits.{monthlyCredits,purchasedCredits,freeCredits}` 合计 `credits_balance`（USD）；`/v1/billing/subscriptions?orgId=…` → `currentPeriodEnd` 作重置时间。
- `SourceRegistry` 追加 `OPENCODE`（id `opencode`，名 "OpenCode Go"）与 `COMMANDCODE`（id `commandcode`，名 "Command Code"），capabilities = WINDOW_QUOTA + BALANCE；新增 `ic_source_opencode` / `ic_source_commandcode` 品牌矢量标；`MonitorAdapterRegistry.all` 追加两适配器（UI 零改动）。
- 新增 `OpenCodeGoAdapterTest` 5 例、`CommandCodeAdapterTest` 4 例（三窗口 / budgets 汇总 / 空数组 / 坏 JSON / 能力断言）。

## 1.34（2026-12-24）

### 余量型按周额度：热力日历改周窗口 · 消耗榜纳入余量型（M5 · R15）

- 趋势表新增 `weeklyPct`（周窗口剩余百分比）：`MonitorTrendEntity.weeklyPct` + Room v2 `MIGRATION_1_2`（`ALTER TABLE monitor_trend ADD COLUMN weeklyPct INTEGER`）；`RefreshEngine.appendTrend` 写入 `MonitorMetric.weeklyOf(metrics)?.remainingPercent`。
- 详情页「数据洞察」的 30 天热力日历（含异常消耗 / 预测线）对余量型改用 `weeklyPct` 日差；不再用 5 小时窗口的 pct 当日消耗口径（5h pct 仍用于「24h 趋势」）。
- 首页「消耗榜」分两类：余额型按近 24 小时余额差（¥），余量型按「本周周额度已用 %」＝100 − 周窗口 remainingPercent，各自 Top 5。
- `WeeklyQuotaTest` 新增 2 例；`detail_heat_day_topup` 文案「充值」→「回升」。

## 1.33（2026-12-24）

### 可视化洞察：消耗热力日历 · 预测线 · 异常消耗提醒 · 烧钱榜（M5 · R14）

- `TrendMath` 新增 `heat`（近 30 自然日热力日历）、`spike`（今日消耗 ≥ 近 7 日中位数 2.5 倍异常提醒）、`forecast`（近 7 日最小二乘斜率外推测触线天数）、`spentSince`（区间消耗）。
- 新增 `ui/components/QBInsights.kt`：`QBHeatCalendar`（7 列周对齐、点选当天查看消耗 / 充值）、`QBForecastSpark`（历史折线 + 触线虚线）。
- 详情页新增「数据洞察」卡：异常消耗横幅、30 天热力日历、余额型预测线 + 预计触线时间。
- 首页新增「近 24 小时消耗榜」：金额型实例按 24h 余额差降序 Top 5（QBSectionCard）。
- `TrendMathTest` 新增 7 例（热力日历 / 异常消耗 / 预测线 / spentSince）。

## 1.32（2026-12-24）

### 修复：首页「+ 添加监控」入口丢失（1.20 Compose 改版回归）

- 1.20 全站 Compose 改写时，旧 View 版挂在「其他监控」分节行尾的 `btn_home_add` 随布局一起删除，只剩空态里的「+ 添加监控」；列表非空时首页没有任何添加入口（1.15 的 `btn_home_add` 还在）。
- 首页「监控总览」列表末尾补回 `QBSecondaryButton`「+ 添加监控」→ `AddMonitorActivity`（空态主按钮保留）。
- 设置页「监控管理」分组在「全部刷新」下方补一个「+ 添加监控」次级入口。

## 1.31（2026-12-24）

### 数据管理：配置导出 / 导入（永不含 Key）+ 清空历史（M5 · R12）

- 新增 `data/ConfigBackup.kt`：配置备份纯逻辑（schema `quota-board/config` · version 1）。导出字段白名单 = sourceId / name / host / lowThreshold / enabled，**永不包含 API Key**；decode 对 schema / 版本 / 结构逐项校验，非法输入抛 `IllegalArgumentException`（文案可直接展示）。
- `MonitorRepository` 新增 `exportConfig` / `importConfig` / `clearHistory`；导入逐条重建实例（Key 留空，待用户补填），未知来源与同来源同名重复条目跳过；`MonitorDao` 新增 `clearHistory` / `clearTrend`。
- 设置页新增「数据」分组：导出配置（SAF CreateDocument → `quota-board-config.json`）、导入配置（SAF OpenDocument → `ConfigBackup.decode` → `importConfig`）、清空历史（二次点击确认，3s 内有效）。
- 新增 `ConfigBackupTest` 8 例：往返一致 / 导出不含 Key 字段 / schema 不符 / 版本过新 / 非法 JSON / 缺省字段默认 / 空 sourceId 跳过 / 阈值 clamp。

## 1.30（2026-12-24）

### Fluid Glass：余额型液面 + 语义色板 + 动效参数（v1.28+ 规范落地）

- 新增 `ui/QBFluid.kt`：Fluid 色板（light/dark：surfaceCanvas / glassBase / glassStrokeTop·Bottom / glassShadow / textPrimary·Secondary·Muted）、不透明度档位 `alpha`（80/94/100）、语义色 Tone（HEALTHY / CAUTION / ALERT / STALE）、`quotaLevel` / `amountLevel`（safeCeiling = max(threshold×5, balance)）/ `warningLine`、`stateOf` 阈值判定、Wave 参数与 5 档静态液位。
- 新增 `ui/components/QBFluidViz.kt`：`QBFluidLevel`（液面高度 + 柔和波纹线 + 预警水位线）、`QBFluidBar`（能量条）、`QBFluidRing`（液态圆环）。
- `ui/QB.kt` 补 `QB.Typography` 字阶（metricHero / metricCard / metricCompact / cardTitle / body / caption，全部 tnum）；`ui/QBMotion.kt` 补 springSnappy / springFluid / easeStandard / easeExit 与 LIQUID / CARD_ENTER / CARD_STAGGER / LOADING_CYCLE / SUCCESS / ERROR_SHAKE / COOLDOWN_SECONDS。
- 首页 Hero 额度卡（QBFluidRing + QBFluidBar）、Hero 余额卡（QBFluidLevel 液面 + 预警水位线）、详情页 AmountHero / PercentHero 全部接入；余额型不再出现 % / 圆环 / 进度条 / 倒计时。
- 新增 `QBFluidTest` 单测（液位映射 / 状态 / 不透明度 / Wave 常量）；[docs/DESIGN.md](docs/DESIGN.md) 新增 §9 Fluid Glass。

## 1.29（2026-12-24）

### 修复 4×2 余额（计费）大卡空白：RemoteViews 不允许 `<View>` 分隔线

- 真正根因（lint `RemoteViewLayout`）：`widget_billing_large.xml` 的 1dp 分隔线用了 `<View>`，而 `RemoteViews` 不允许该控件，inflate 直接抛异常 → 整张卡只剩系统 loading 占位（「余量看板」标题下的灰色圆圈）。
- 改成与 `widget_quota_large.xml` 同款的 `LinearLayout` 分隔线（1dp、`@color/widget_line`）。`lintDebug` 0 error；build + `testDebugUnitTest` 全绿。
- 1.28 的 `setTextColor` on ImageView 修复保留（那也是真实 bug）。

## 1.28（2026-12-24）

### 小组件只保留 4×2 大尺寸 + 修复 4×2 余额卡片空白

- 按用户反馈删除 2×1 详细 / 1×1 圆环 / 2×2 / 4×1 横条四个规格，只保留 4×2 大尺寸（余量模式 + 计费模式）。删除 `QuotaWidgetProvider` / `QuotaWidgetSmallProvider` / `QuotaWidgetDashboardProvider` / `QuotaWidgetWideProvider`、对应 layout / widget info xml / 预览图 / 字符串；`WidgetRenderer` 只保留 `buildLarge` / `buildBillingLarge` 及所需 helper；`WidgetUpdater` / `QuotaRefreshWorker` / `MonitorRepository` / `AndroidManifest` 只引用 `QuotaWidgetLargeProvider`，onReceive 广播与 `advanceAutoCarousel` 并入该类。
- **修复 4×2 余额（计费）卡片空白**：`buildBillingLarge` 对 `btn_bl_refresh`（ImageView）调用 `rv.setTextColor(...)`，RemoteViews 在 TextView 上执行 `setTextColor` 时 ClassCastException，整个卡片不显示。删除该行。

## 1.27（2026-12-24）

### 小组件「余量模式 / 计费模式」双版式（M5 · R8）

- 同一规格按主指标类型自动选版式：主指标 `MetricType.AMOUNT`（余额型）→ 计费模式（只谈钱：金额 / 今日消耗 / 约 N 天 / 预警线，不出现 %、圆环、进度条、倒计时）；窗口型百分比 → 余量模式（原版式）。
- 新增 4 套计费版式（`widget_billing_detail` / `widget_billing_small` / `widget_billing_wide` / `widget_billing_large`），2×2 复用余额专用卡 `widget_balance_dash`；`WidgetRenderer` 增 `buildBillingDetail` / `buildBillingSmall` / `buildBillingWide` / `buildBillingLarge`，按 `primary.isBalance` 自动分发。
- 2×1 详细 · 计费：大金额 + 今日消耗 + 约 N 天 + 预警线 + 刷新键；1×1 · 计费：大金额 + 约 N 天（无圆环）；4×1 横条 · 计费：金额 + 7 天 spark（含预警阈值虚线）+ 燃尽行；4×2 大尺寸 · 计费：大金额 + 约 N 天 + 7 天面积图 + 四格指标行（今日 / 日均 / 今日充值 / 预警线）。
- `sparkBitmap` 增 `thresholdY` 参数：余额型 spark 上叠加预警线虚线。
- **删除 4×2 中尺寸**（`QuotaWidgetMediumProvider` / `widget_quota_medium.xml` / `quota_widget_info_medium.xml` / `widget_preview_medium.png`）——版位与 4×2 大尺寸重叠；小组件数 6 → 5 规格。
- README / DESIGN §6 同步为「5 种规格 × 两种模式」。

## 1.26（2026-12-22）

### 小组件余额型版式第二批（M5 · R7）

- 2×1 余额型迷你趋势：第一行进度条位置改画近 7 天余额折线（accent 色，样本不足 2 点自动隐藏），百分比型保持进度条不变。
- 2×2 单实例余额型专用卡：不再复用圆环仪表盘，改为大金额（26sp，阈值状态色）+ 7 天面积图 + 四格指标带（预警线 / 距预警 / 今日消耗 / 可用天数）；多实例仍走 1.25 的四格网格版式。
- 重构：`sparkBitmap` 通用位图（折线 + 可选半透明填充 + `spanEnd` 控制右端），`trendAreaBitmap` / wide sparkline 共用；`balanceBurn` / `balanceOf` helper 收敛燃尽数据获取，`burnLineOf` 改调，消除三处重复取样。
- 新增布局 `widget_balance_dash.xml`。

## 1.25（2026-12-22）

### 小组件余额型版式升级 + 点击直达详情（M5 第一批 · R6）

- 1×1（Small）余额型大金额版式：隐藏圆环，余额金额放大至 24sp 居中展示（百分比型保持圆环不变）；低余量时金额转状态色。
- 2×2（Dashboard）多实例四格版式：绑定 ≥ 2 个实例时不再轮播复用单实例卡，改为 2×2 网格——每格一个实例（名称 / 数值 / 状态行，数值按实例阈值六态着色），点击任意格直达该实例详情；不足 4 格时余格显示「空位 · 点击添加实例」；单实例保持原轮播卡。
- 4×2（Medium）余额型 7 天面积图：余额实例自动在状态行上方绘制近 7 天余额曲线（折线 + 6% 半透明填充，accent 色），样本不足 2 点自动隐藏；百分比型保持隐藏。
- 全部六种规格卡片主点击直达实例详情页（携带 `EXTRA_MONITOR_ID`，RequestCode 4000+id 与配置页区分）；无绑定实例时保持跳转配置页。刷新按钮 / 翻页区行为不变。
- 新增布局 `widget_dashboard_grid.xml`（四格网格）与 `WidgetRenderer.buildDashboardGrid` / `trendAreaBitmap` / `detailPendingIntent` / `mainPendingIntent`。

## 1.24（2026-12-22）

### 旧链路合并收官（§4.5 · R5）

- `GlmAdapter` 内置 HTTP 与解析：`GET https://{host}/api/monitor/usage/quota/limit`（Bearer → AUTH 裸 Key 重试一次 + `QuotaParser` 容错解析）全部内联，五个来源适配器自此同一形态（自持 HTTP + internal 纯解析）。
- 删除旧分发层：`QuotaApi.kt`（含 `FetchResult`）、`QuotaSource.kt`（v9 来源目录 `QuotaSourceCatalog`）、`QuotaModels.kt` 里的 `DeepSeekParser`（v10 参考线口径，已被 v16 真实金额口径取代）、`QuotaFormat.detailText`（无调用死代码）。
- `QuotaStore` 瘦身重命名为 `WidgetPrefs`：只剩桌面小组件自己的 UI 状态（刷新动效相位、每组件分页页码、自动轮播开关），存储沿用 `glm_quota_prefs` 旧文件与旧键名，升级零迁移；全局阈值 / 参考线 / 单监控快照 / 趋势 / 历史 / sourceId 等访问器全部删除。
- 迁移收敛：`MonitorRepository.ensureMigrated` 头部并入 v9→v10 裸键分键迁移（幂等），确保「v9 直升最新版」用户先分键再走 v12 入库；迁移读取趋势 / 历史 / 阈值 / quota_source 改为直读旧 prefs，不再依赖旧包装层。
- 组件「是否需要立即刷新」判断从 `hasKey`（旧 prefs）改为 `MonitorRepository.enabledMonitors().isNotEmpty()`（真实库状态）；渲染阈值兜底常量 `WidgetRenderer.DEFAULT_LOW_THRESHOLD = 20`。
- 测试：`DeepSeekParserTest` 更名 `DeepSeekAdapterTest`（1.22 起实际测 `DeepSeekAdapter.parseBalance`）。

## 1.23（2026-12-22）

### 新来源接入：Moonshot (Kimi)（M4 §4.4 ③ · R4）

- 新增 `adapter/MoonshotAdapter.kt`：`GET /api.moonshot.cn/v1/users/me/balance`（Bearer），余额字段字符串 / 数字双兼容；`available_balance` → 主指标「可用余额」（CNY），`voucher_balance` → 次指标「代金券余额」（可缺省），`available` 缺省回退 `total_balance`；OpenAI 风格 `error` 对象 → AUTH，业务码非 0 按消息分 AUTH / API。
- `SourceRegistry` 追加 Moonshot `SourceSpec`（近黑品牌色 `#141414`，深色底靠白色新月标反白）+ 品牌矢量标 `ic_source_moonshot`（新月 evenOdd）+ 解析 fixture 单测 6 例；`MonitorAdapterRegistry` 注册，添加向导 / 徽标 / 品牌色全走注册表零改动。
- Z.ai（§4.4 ⑤）确认已随 GLM `SourceSpec.hostHint` 覆盖（1.22），无需独立来源；端点真 Key 验证仍为穿插挂账。

## 1.22（2026-12-22）

### 来源接入框架 v2：SourceSpec 数据化 + OpenRouter / 硅基流动（M4 §4 · R3）

- 新增 `adapter/SourceSpecs.kt`：`Capability`（余额 / 窗口额度 / 用量 / 多币种 / 自定义 Host）+ `SourceSpec`（品牌矢量标 / 品牌色 / 指标摘要 / Key 格式与文档链接 / Host 能力与提示）+ `SourceRegistry` 四来源注册表；`MonitorAdapterRegistry` 改注册表驱动。
- UI 平台分支清零（ADR-04）：`QB.Brand.fg/soft`、`QBBrandBadge`、添加流程全部读 `SourceRegistry`；平台卡能力标签改为 Capability chips；预警线默认值按指标能力推导（带百分比 → 20%，金额型 → 余额 20% 向下取整）；预警线币种符号跟随指标（¥ / $）。
- 新来源接入：**OpenRouter**（`GET /api/v1/auth/key`，剩余额度 USD，`limit` 为空只报已用、不伪造百分比，`limit_remaining` 优先）与**硅基流动**（`GET /v1/user/info`，`totalBalance` 优先回退 `balance` + 赠送拆分，CNY）；各配品牌矢量标 `ic_source_openrouter` / `ic_source_siliconflow` 与解析 fixture 单测 9 例。
- 金额格式统一：`RefreshEngine.describe()` 金额分支改走 `QuotaFormat.moneyUnit`（按指标币种输出），删除硬编码 `¥`。

## 1.21（2026-12-22）

### 真机反馈修正（Hero 去重 · 详情余量 · 趋势图）

- 首页 Hero 按监控类型二选一：余额型（DeepSeek）只渲染余额 Hero，不再在其上方叠一张空的「AVAILABLE QUOTA」配额卡（此前 pct 为空、圆环隐藏、窗口区为空，只剩 kicker，意义不明）。
- 详情页余量重排：副窗口（每周窗口）从“灰色隐形进度条 + 小字”改为独立标签行（窗口名 + 百分比右对齐、低于预警线转警示色）+ 7dp 彩色进度条（正常 qb.btn / 低于预警线 qb.warn）。
- 详情页 24h 趋势升级为图表：QBSparkline 面积折线（56dp、品牌色渐变填充）+ 低 / 均 / 现三枚语气 chip（warn / ink / btn 软底胶囊），原统计文案保留在图下。
- 文档纠偏：1.20 文案中不存在的 `HomeActivity` / `QBActivity` 已更正——主屏类实为 `QuotaConfigActivity`（主页 + 管理合一）；DESIGN.md 迁移台账与动效规范表同步对齐实况。

## 1.20（2026-12-22）

### 全站 Compose 收官 + 动效系统（M2 §2 · R2）

- 首页全量迁 Compose：`QuotaConfigActivity`（即应用首屏 / Launcher，主页 + 管理合一）承载 `QuotaBoardScreen` 列表 + 全局状态条 + 空状态，旧 View 版首页删除。
- 配置两页迁 Compose：`MonitorDetailActivity`（实例头 + 主指标 Hero（金额条 / 百分比圆环）+ 指标明细 + 24h 趋势 + 刷新历史；重命名 / 预警线 / 删除用 Compose 对话框）、`WidgetConfigActivity`（小组件绑定：勾选监控 + 自动轮换开关 + 分列提示，沿用 launcher RESULT_OK 协议）。
- 动效系统 `ui/QBMotion.kt`：FAST(150)/NORMAL(240)/NUMBER(600)/BAR(500)/GAUGE(650) 五档时长，`qbAnimatedFloat/Int` 在减少动效时瞬时落位（snap）；页面切换走 `qb_enter / qb_exit / qb_pop_enter / qb_pop_exit` 共享 X 轴动画（新页右滑入 24%、旧页轻移淡出）；系统「动画时长缩放=0」自动视为减少动效。
- 设置页新增「动效」卡：流畅动效开关（`QBMotion.setReduced`），`rememberReducedMotion` 贯穿进度条 / 圆环 / 迷你趋势线等全部自绘组件。
- 清库：删除 8 个 View 版死布局（activity_quota_config / activity_widget_config / activity_monitor_detail / activity_monitor_home / monitor_card_item / item_home_other / item_quota_window / widget_pick_item），工程仅保留小组件 RemoteViews 所需的 6 个 widget_quota_* 布局。

## 1.19（2026-12-22）

### 设计系统 v2 地基（M2 §2 · R1）

- QB token 层成立：`ui/QB.kt` 集中间距 / 圆角 / 字阶（与 dimens.xml 镜像），QBColors 扩六态语气（ok / low / warn / debt / fail / running，`stateTone` 返回 fg + soft + ring）。
- 来源品牌色正典：`QB.Brand`（GLM #4266F5 / DeepSeek #4D6BFE + 主题软底），新增矢量标 `ic_source_glm`（四角星光）/ `ic_source_deepseek`（鲸鱼剪影），colors.xml 增 `qb_brand_glm` / `qb_brand_ds`。
- 组件库首批 10 件（`ui/components/QBComponents.kt`）：SectionCard / StatTile / MetricRow / StatusChip / BrandBadge / Sparkline / Primary·Secondary·Danger 按钮 / Segmented 分段。
- 设置页全量迁 Compose：外观分段 + 关于卡读真实版本号；「全部刷新」结果改为卡内内联通知（4.5s 自动清除），本页 Toast 清零；删除 `activity_settings.xml`。
- 添加页平台卡接入品牌徽标（24dp），私有 Card / PrimaryButton 委托共享组件库。
- `docs/DESIGN.md` 重写为唯一真源：token 表逐值对齐代码、六态语义映射、组件与页面迁移台账、小组件独立调色板说明。

## 1.18（2026-12-22）

### 首页视觉一致性

- DeepSeek 余额型 hero 卡补上右上角品牌装饰圆（淡蓝四分之一弧，夜间自动降饱和），与 GLM 额度型的淡绿装饰完全对称，两种卡片视觉权重一致。

## 1.17（2026-12-22）

### 三步添加引导（M1 §3.2，Compose 重写）

- 添加监控改为三步引导：选择平台（能力标签：额度型 / 余额型 + 指标说明）→ 粘贴 Key（剪贴板自动提取、实时格式校验、密码态显示切换）→ 命名与预警（余额型默认取当前余额 20% 向下取整）。
- 验证 ≠ 保存：验证通过先展示账户预览卡（余额、赠送、充值、账户状态），点「保存并完成」才落库；保存后首帧即有数据，不再阻塞等待刷新。
- 错误分类给可执行文案：Key 无效（重查复制）/ 请求过频（稍后再试）/ 无法连接主机；GLM 支持自定义 API Host（国际版 api.z.ai）。
- 添加流程整体迁移 Compose（Kotlin 2.0.21 + Compose BOM 2024.12），新增品牌令牌主题 `QBTheme`；深浅色随系统。

### 小组件余额型一等公民（M1 §5）

- 状态色全部改按实例阈值计算，不再读全局低量阈值；余额型低于预警线红色、低于 1.5× 琥珀色。
- 余额型不再画恒为 0 的进度条（wide / medium / large 自动隐藏），腾出版面给燃尽行。
- wide / medium 新增燃尽行「今日 −¥x · 约 N 天」；large 状态行附带同样预估；1×1 / 圆环数字随余额状态着色。
- 趋势样本保留期 24 小时 → 30 天（燃尽估算需要 ≥7 天样本）。

## 1.16（2026-12-22）

### 首页趋势与燃尽（M1）

- 余额卡新增 7 天余额趋势折线（轻量自绘，随主题着色），一眼看出"花钱的速度"。
- 新增燃尽预估行：今日消耗 / 近 7 日日均 / 按当前速度剩余天数；充值日不计入日均。
- 告警条重做：状态正常时不再占用版面；偏低 / 欠费时正文附带燃尽预估；刷新失败给"重试"直达入口。
- 多指标修正：赠送余额正确识别（DeepSeek 三指标不再误选充值余额）；金额符号跟随币种（¥ / $ / € / £）。

### 预警通知（M3）

- 阈值跨越通知：余额从充足跌到偏低 / 欠费时提醒，跨级才发、平级不打扰。
- 燃尽预警：按当前日均消耗，剩余不足 3 天时提醒规划充值。
- 刷新失败通知：从成功转失败时提醒，连续失败 2 小时冷却。
- 免打扰 23:00–08:00 静默丢弃，次日刷新自动补报；同类通知 24 小时冷却。
- Android 13+ 进入首页时请求一次通知权限。

### 稳定化与测试

- 构建脚本工具链固化（本地 JDK 17 + 仓库内 Gradle 缓存），不同执行环境不再静默回退。
- 单元测试扩充：燃尽数学（充值 / 噪声 / 样本不足）、通知节流策略、解析容错共 26 项。

## 1.15（2026-12-21）

### 首页 UI 重构

- 额度型实例改为圆环主卡（5 小时 / 每周窗口，大百分比圆环 + 剩余额度 + 重置倒计时）；余额型实例为深色大金额卡。
- 实例列表轻量化；设置页对齐新视觉；深浅色主题完整跟随；主按钮与选中态改品牌柔绿。

### 余额卡并入统一视觉

- 去掉余额卡的固定深色底，随主题白卡 / 深卡自适应；状态色（充足绿 / 偏低琥珀 / 欠费红）双主题。

## 1.14（2026-12-21）

- 桌面小组件回滚到 v14 稳定版。
- 应用本体页面重设计（首页 / 设置 / 添加 / 详情）。

## 1.13（2026-12-21）

- 多实例总览按组件尺寸自适应渲染（size-aware overview rendering）。
- 修复底部导航条（nav strip）显示问题。

## 1.12.3（2026-12-21）

- 4×3 大板缩为 4×2，紧凑圆环布局。

## 1.12.2（2026-12-21）

- 大板左列改为极简圆环 + 中央百分比。

## 1.12.1（2026-12-21）

- 4×3 大板主百分比单行自适应防换行，加大字号与行距填充高度。

## 1.12.0（2026-12-20 → 12-21）

### 多实例监控

- 数据层（`data` 包）：Room 多实例——`MonitorInstanceEntity` / `MonitorStatusEntity` / `MonitorSnapshotEntity` / `MonitorHistoryEntity` / `MonitorTrendEntity`；`MonitorDao`（43 个 @Query/@Upsert/@Transaction）；`MonitorRepository`（homeRows / createMonitor / updateMonitor / moveMonitor / deleteMonitor 级联 / binding / history / trend / trimTrend）。
- API Key 改为 AES-256-GCM 加密存储（`KeyCrypto`，AndroidKeyStore 主密钥），后台明文仅驻内存。
- 刷新引擎（`RefreshEngine`）：固定线程池并发上限 2；实例级 60 秒手动冷却；单实例失败不影响其他实例、保留上次成功快照；失败退避指数 30s 起；前台 15 分钟轮询 + WorkManager 周期兜底（`QuotaRefreshWorker → refreshAllBlocking`）；全局刷新动效计数器（并发时头尾只切换一次）。
- 适配器层（`adapter` 包）：`MonitorAdapter` 接口（fetch / supportsCustomHost / displayName / summary）；`GlmAdapter` 复用已验证 QuotaApi（Bearer 失败自动裸 Key 重试）；`DeepSeekAdapter` 余额参考线换算；`MonitorAdapterRegistry` 按 sourceId 分发。`QuotaSourceCatalog` 仅保留 id 常量。
- UI 五页：`QuotaConfigActivity`（统计头 + GLM/DeepSeek 筛选 + 实例卡片列表，点击卡片 → 详情）、`AddMonitorActivity`（平台选择 + Key 显隐 + 保存前 fetch 验证）、`MonitorDetailActivity`（指标行 / 近 24h 折线 / 刷新历史 20 条 / 编辑名与阈值 / 启停删除）、`WidgetConfigActivity`（单实例或总览聚合 ≤8，单实例即时生效）、`SettingsActivity`（外观：主题三档 + 不透明度三档 + 立即刷新全部）。
- Widget：六规格 provider 保留；`onDeleted` 级联解绑 binding；点击主体打开应用首页；`WidgetRenderer` metricVM/multiCards 走多实例快照。
- 多实例总览改为等分卡片（两行铺满 4×3 大板）。
- debug 变体导出内部 Activity，便于 adb 直启冒烟截图。
- 构建脚本 `build.ps1` 改用本地 JDK 17（jlink）作为默认 `JAVA_HOME`。

历史安装包：`dist/quota-board-1.12.{0,1-hotfix,2,3}.apk`。

## 1.10.0（v11，2026-12-20）

### DeepSeek 开放平台接入

- 新来源：`QuotaSourceCatalog` 增 `deepseek`（徽标 D，api.deepseek.com）；`QuotaApi.fetch(sourceId, key, host, baselineCents)` 按 id 分发——GLM 走 `open.bigmodel.cn/api/monitor/usage/quota/limit`（Bearer 失败自动裸 Key 重试一次），DeepSeek 走 `api.deepseek.com/user/balance`（仅 Bearer）。
- 新解析器 `DeepSeekParser`（`QuotaModels.kt`）：取 `balance_infos` 中 CNY 项，账户余额=unit 8、赠送余额=unit 9，金额以「分」Long 存储；`QuotaFormat.money()` 输出 `¥x.xx`。
- 余额口径：无官方百分比，用可配置参考线（`balance_baseline_cents`，默认 ¥100）当总量，已用=参考线−余额（下限 0），剩余% = 余额/参考线，沿用低余量预警与状态色；参考线在设置页输入、验证时保存。
- 多来源存储：`QuotaStore` 的 api_key/host/snapshot 按来源分键（`<键>_<sourceId>`），首次访问 `migrateIfNeeded()` 把旧键迁到 GLM 名下再删旧键；切换来源后表单/小组件立即跟随。
- 全部 UI 来源感知：小组件 + 首页卡的「5h/周」文案与数额行按快照类型切换为「余额/赠送」与金额；来源卡片可点击弹单选对话框。
- versionCode=10，versionName="1.10.0"。正式签名与此前 debug 包不同，需先卸载旧包再安装 release。

## 1.9.0（2026-12-19 → 12-20）

### v9 · 独立设置页 + 应用改名 + 多来源预留（2026-12-19）

- 应用显示名改为「余量看板」；包名仍为 `com.glmquota.widget`（升级不丢配置）。
- 新增独立 `SettingsActivity` + `activity_settings.xml`：用量来源卡片、连接设置卡片（Key 显隐 / Host / 低余量阈值 / 验证并保存 / 立即刷新 / 清除 Key 二次确认）、关于卡片；主题 / 不透明度选择迁入设置页。
- 首页改为只读总览（总览大卡 + 账户状态 + 刷新记录），右上角齿轮进设置页；首次添加组件无 Key 时自动进入设置页。
- 新增 `QuotaSource.kt`：`QuotaSourceCatalog` 多来源登记，预留后续来源接入。

### v10 · 发布化（2026-12-20）

- 版本号对齐 v9：versionCode=9、versionName="1.9.0"。
- 正式签名：`release.keystore` + `keystore.properties`（均 gitignore）；缺失时 release 构建仅出未签名包兜底。
- release 开启 R8 minify + shrinkResources + proguard-android-optimize，新增 `app/proguard-rules.pro`。
- 自适应图标 `mipmap-anydpi-v26/ic_launcher.xml`（minSdk 26 全覆盖），纯色背景 + 白色圆环前景。
- 新增 `build.ps1` 一键构建；预览图脚本 `tools/gen_previews.py` 收进仓库。

## v8 · 方向 1+2：数字滚动联动 + 壁纸自适应（2026-12-19）

- 数字滚动与进度联动：`QuotaConfigActivity.animateWindow` 用 ValueAnimator + DecelerateInterpolator 650ms 同步更新百分比文本与进度条；进程复用时先 cancel 上一轮；颜色按余量档位设置。
- 壁纸自适应：`WidgetStyle.isDark()`「自动」档改为「系统深色 OR 壁纸暗色」（`WallpaperManager.getWallpaperColors` 主色亮度判暗，60s 缓存，API<27 不调用）；`GlmQuotaApp` 动态注册系统/壁纸变化 receiver → 失效缓存并全量重绘。

## v7 · 主题外观 + 刷新动效（2026-12-19）

- 新增 `WidgetStyle.kt`：主题三选一（跟随系统 / 浅色 / 深色）+ 背景不透明度三档（通透 80 / 标准 94 / 不透明 100）；`palette(context)` 提供浅色 / 深色两套取色，六种组件全部动态取色，深色下玻璃卡同步换色。
- 方向 4 刷新动效：新增 `RefreshFeedback.kt`，`refreshPhase` 四态（空闲/刷新中/成功/失败），「刷新中…」→「✓ 已更新」/「⚠ 更新失败」2.2s 自动回空闲（时间戳防串台）。

## v6.1 · 修复（2026-12-19）

- 2×2 底部窗口名拼上周窗口余量。
- 修复 4×2 / 4×3 不显示：`<View>` 分隔线不是 RemoteViews 允许控件（lint `RemoteViewLayout`），换 `LinearLayout`。
- 预览图重新生成；`lintDebug` 0 errors（`windowLightNavigationBar` 加 `tools:targetApi="27"`）。

## v6 · 小组件视觉重做（2026-12-19）

- 按设计稿重做 2×2 / 4×2 / 4×3：玻璃卡 + 品牌 G 标 + 中央百分比圆环 / 渐变进度条 / 双窗口竖列等新版式；新增玻璃底、渐变进度条、chip 等资源；预览图同步更新。

## v5 · 设计系统重构（2026-12-19）

- 按《UI 设计规范》整页重做：全部页面 token 来自 `values/colors.xml` 的 `ui_*` 与 `values/dimens.xml`。
- 首页结构：顶栏 → 余量总览大卡（5 小时 / 每周）→ 账户状态卡 → 折叠连接设置 → 刷新记录。
- 动效：页面淡入 260ms、卡片错位 45ms 入场、数字 ValueAnimator 500ms、进度条 ObjectAnimator 600ms、折叠展开 260ms、按钮 ripple。
- 小组件扩到六种：新增 4×2 中尺寸 `QuotaWidgetMediumProvider`、4×3 大尺寸 `QuotaWidgetLargeProvider`。
- 设计规范文档：`docs/DESIGN.md`（原仓库根 DESIGN.md）。

## v4 · 视觉修正（2026-12-19）

- 圆环内字号调小、双环线条变细，解决「100%」溢出。
- 2×1 周窗口副文案缩短；4×1 文字放大。
- 新增 `widget_good` 色：≥60% 绿、一般蓝、≤阈值橙、≤10% 红。
- 已配置 Key 后添加新组件自动完成，不再弹配置页。

## v3 · 「流光仪表盘」（2026-12-19）

- 新增 2×2 双环仪表盘 `QuotaWidgetDashboardProvider`：外环 5 小时、内环每周，中间主指标点击切换，`Chronometer` 实时倒计时，24 小时趋势 sparkline。
- 新增 4×1 横条 `QuotaWidgetWideProvider`。
- 配置页新增 150dp 圆环 `QuotaGaugeView` 与页面动画；新增「低余量预警阈值」（默认 20）。
- `QuotaStore.trendPoints` 最多 240 点 / 24 小时内；四张卡片根布局加入场动画。

## v2 · 首批修复（2026-12-19）

- 修复 2×1 详细组件不显示：`minWidth/minHeight` 远超 2×1 可用格，按 AppWidget 尺寸公式（`70×n−30`）改为 `110dp×40dp`，small 改 `40dp×40dp`。
- 详细卡重排为紧凑 2×1；配置页视觉重做（渐变 Hero、圆角卡片、彩色按钮），适配 Android 15 edge-to-edge。

## v1 · 初版（2026-12-19）

- 2×1 详细卡 + 1×1 圆环卡两种组件；`updatePeriodMillis` 30 分钟自动刷新 + WorkManager 15 分钟周期任务；手动刷新（60 秒冷却）。
- 配置页：API Key 验证并保存（SharedPreferences MODE_PRIVATE）、API Host 可配置（默认 `open.bigmodel.cn`，国际版 `api.z.ai`）。
- 错误降级：Key 失效提示、网络失败保留上次成功值 + 「上次更新」时间戳；深色 / 浅色两套配色；窗口明细 + 最近 20 条刷新记录。
- 权限仅自声明 `INTERNET`（WorkManager 合并 4 个非敏感系统权限）。

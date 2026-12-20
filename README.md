# 余量看板（quota-board）

用于 vivo 手机桌面显示的 Android 用量看板 AppWidget：当前接入智谱 GLM Coding Plan 的 5 小时窗口 / 每周窗口余量，已预留多用量来源扩展。

- 包名：`com.glmquota.widget`
- 项目目录：`D:\workspace\quota-board`
- 产物：`app\build\outputs\apk\release\app-release.apk`（正式签名）/ `app\build\outputs\apk\debug\app-debug.apk`

## 功能

| 需求 | 实现 |
|---|---|
| 2×1 详细卡 | `widget_quota_detail`：5h 窗口大字剩余百分比、剩余 / 总额数值、重置倒计时（「3 小时 12 分后重置」）、周窗口一行小字 |
| 1×1 紧凑卡 | `widget_quota_small`：剩余百分比圆环（Bitmap 绘制） |
| 两种规格均可 resize | `quota_widget_info.xml` / `quota_widget_info_small.xml` 的 `resizeMode`，均带 `previewImage` |
| 自动刷新 | `updatePeriodMillis=1800000`（30 分钟）+ WorkManager 15 分钟周期任务 `glm_quota_periodic` |
| 手动刷新 | 卡片「刷新」按钮 → `ACTION_REFRESH` 广播 → 立即请求；60 秒最小间隔（`QuotaRefreshFlow.MIN_MANUAL_INTERVAL_MS`） |
| Key 配置 | 配置页粘贴 API Key → 「验证并保存」当场调接口校验 → 存 SharedPreferences（MODE_PRIVATE） |
| host 可配置 | 配置页「API Host」输入框，留空默认 `open.bigmodel.cn`，国际版可填 `api.z.ai` |
| 错误降级 | 401/403 显示「Key 失效，点击进入配置页」；网络失败保留上次成功值 + 「上次更新 HH:mm」+ 错误小标 |
| 深色 / 浅色 | `values/colors.xml` + `values-night/colors.xml` |
| 详情 | 配置 Activity 内：所有窗口明细 + 最近 20 条刷新记录 |
| 权限 | 自写声明仅 `INTERNET`；WorkManager 合并进来 4 个普通系统权限（WAKE_LOCK / ACCESS_NETWORK_STATE / RECEIVE_BOOT_COMPLETED / FOREGROUND_SERVICE，均非敏感、无弹窗）；无存储/定位 |

## 目录结构

```
D:\workspace\quota-board\
├─ settings.gradle.kts
├─ build.gradle.kts
├─ build.ps1                        # 一键构建（默认 assembleRelease）
├─ gradle.properties
├─ local.properties                 # sdk.dir=D:/rea/tools/android-sdk
└─ app\
   ├─ build.gradle.kts              # compileSdk 35 / minSdk 26 / targetSdk 35 / buildTools 35.0.0
   └─ src\main\
      ├─ AndroidManifest.xml
      ├─ java\com\glmquota\widget\
      │  ├─ QuotaModels.kt          # 数据模型 + 容错 JSON 解析（QuotaParser）
      │  ├─ QuotaStore.kt           # SharedPreferences（API Key / 快照 / 错误 / 历史 / host）
      │  ├─ QuotaApi.kt             # HttpURLConnection 网络层（Bearer → 裸 key 重试）
      │  ├─ QuotaFormat.kt          # 数字 / 时间 / 倒计时格式化
      │  ├─ QuotaRepository.kt      # 刷新流程 + 60s 冷却 + 历史
      │  ├─ WidgetRenderer.kt       # RemoteViews 详细卡 / 圆环卡 / 圆环 Bitmap
      │  ├─ QuotaWidgetProvider.kt  # 2×1 AppWidgetProvider + 刷新按钮 Receiver
      │  ├─ QuotaWidgetSmallProvider.kt
      │  ├─ RefreshScheduler.kt     # WorkManager 周期 / 立即任务
      │  ├─ QuotaRefreshWorker.kt   # CoroutineWorker 周期任务
      │  └─ QuotaConfigActivity.kt  # 唯一 Activity：配置 + 状态 + 详情 + 历史
      └─ res\
         ├─ layout\{widget_quota_detail,widget_quota_small,activity_quota_config}.xml
         ├─ xml\{quota_widget_info,quota_widget_info_small}.xml
         ├─ drawable\{widget_bg,card_bg,ic_refresh,ic_launcher}.xml
         ├─ drawable\{widget_preview_detail,widget_preview_small}.png
         └─ values\{strings,colors,themes}.xml + values-night\{colors,themes}.xml
```

辅助脚本：`tools\gen_previews.py`（生成两枚 previewImage 的 Pillow 脚本）。

## 构建

本机环境（已完成）：

- JDK 21：`D:\IntelliJ IDEA 2025.1.1.1\jbr`
- Android SDK：`D:\rea\tools\android-sdk`（platforms/android-35、build-tools/35.0.0、platform-tools）
- Gradle 8.10.2：`D:\rea\tools\gradle-8.10.2\bin\gradle.bat`
- Gradle 缓存：`D:\rea\tools\gradle-home`

```powershell
.\build.ps1                    # assembleRelease（默认，正式签名）
.\build.ps1 assembleDebug
.\build.ps1 lintDebug
# 若执行策略拦截本地脚本：
pwsh -ExecutionPolicy Bypass -File .\build.ps1
```

脚本固化 JAVA_HOME / ANDROID_HOME，并把 GRADLE_USER_HOME、ANDROID_USER_HOME 指到仓库内 `.gradle-home`、`.android-user`（已 gitignore）；`local.properties` 提供 `sdk.dir`，同样不入库。

本机注意：工作区根目录带 Low 完整性标签（沙箱配置所致），`app` 下的构建输出目录必须继承该标签，否则 aapt2 对 PNG 报 `file failed to compile`。当前 `app` 目录已重建为带标签；若重建 `app` 目录，请保持它直接位于仓库根下创建。

产物：

- 正式包 `app\build\outputs\apk\release\app-release.apk`：签名来自 `release.keystore`（RSA 2048，别名 `quotaboard`，有效期 30 年）+ `keystore.properties`，两者均已 gitignore；丢失需重新生成（相同 alias 重新签名即可覆盖安装）。
- 混淆映射 `app\build\outputs\mapping\release\mapping.txt`：R8 已启用（minify+shrinkResources），崩溃堆栈反解需要保留每次发版对应的 mapping。
- debug 包 `app\build\outputs\apk\debug\app-debug.apk`。

版本号在 `app/build.gradle.kts`：当前 `versionCode=9` / `versionName="1.9.0"`。

## 手机安装 / 使用

1. 把 `app-release.apk`（或 debug 包）传到 vivo 手机（微信文件传输 / 网盘 / USB）→ 文件管理器点开 → 允许未知来源 → 安装。
2. 长按桌面空白 → 组件 / 原子组件 → 找到「GLM 余量」→ 拖到桌面（会打开配置页）。
3. 粘贴智谱开放平台 API Key → 点「验证并保存」→ 显示验证结果后保存。
   API Host 默认 `open.bigmodel.cn`，国际版填 `api.z.ai`。
4. 首次配置后，请到 vivo i 管家：允许「自启动」+「后台高耗电」（否则系统冻结后台，自动刷新会失效）。建议在系统的电池 / 后台管理里也放开。
5. 卡片上的「刷新」按钮可立即刷新（60 秒冷却）。

## 数据接口

```
GET https://open.bigmodel.cn/api/monitor/usage/quota/limit
Authorization: Bearer <用户 API Key>
```

无 key 实测：HTTP 200 `{"code":1001,"msg":"Header中未收到Authorization参数，无法进行身份验证","success":false}`；
假 key 实测：HTTP 200 `{"code":401,"msg":"令牌已过期或验证不正确","success":false}`。
真实 key 的完整响应 schema 需用户用真实 Key 在手机上验证（需求文档第 0 步）。

解析器按社区响应样例做了容错（camelCase / snake_case 都认）：
`data.limits[]` 每项 `{type:"CREDIT_LIMIT", unit (3=5小时窗口, 6=周窗口), number, usage, currentValue, remaining, percentage, nextResetTime}`；
`percentage` 是**已用**百分比，卡片显示 `remainingPercent = 100 - percentage`；`nextResetTime` 毫秒时间戳（小于 1e12 时按秒处理）。
如果真实字段不同，改 `QuotaModels.kt` 的 `QuotaParser.parse()` 一处即可；原始 JSON 会在失败时存 `last_error` 信息。

## 验收对照

1. APK 安装 → 组件列表出现、带 previewImage：`quota_widget_info*.xml` 的 `previewImage` 指向生成的 PNG。
2. 添加组件 → 贴真实 Key → 30 秒内显示：配置页「验证并保存」当场调接口并写快照（瞬时），成功后立即 `WidgetUpdater.updateAll`。
3. 点「刷新」3 秒内更新；飞行模式显示缓存值 + 失败态，恢复后刷新成功：`QuotaApi` 连接超时 10s / 读超时 15s；`WidgetRenderer` 有缓存时保留快照并显示「缓存」。
4. 重启手机组件仍在：两个 AppWidgetProvider 均注册；`RefreshScheduler.ensureScheduled` 在 Activity 与 Provider `onEnabled` 里调用（`ExistingPeriodicWorkPolicy.KEEP`）。i 管家放自启动后 30 分钟粒度刷新。
5. 深色 / 浅色：`values-night/colors.xml` 提供对应的深色配色。

## v2 修复（2026-12-19）

- 2×1 详细组件不显示：`quota_widget_info.xml` 原 `minWidth=250dp / minHeight=80dp` 远超 2×1 可用格，桌面会拒绝添加。按 Android AppWidget 尺寸公式（`70×n−30`）改为 `110dp×40dp`，small 改为 `40dp×40dp`（均保留 `targetCellWidth/Height`）。
- 详细卡重新排版为紧凑 2×1：30sp 大字百分比 + 3 行小字（剩余额度 / 重置倒计时 / 周窗口）+ 小刷新键；去掉占高的旧标题行。
- 配置页视觉重做：渐变 Hero 头图、22dp 圆角卡片 + elevation、彩色主/次/危险按钮、圆角输入框、状态色；并适配 Android 15 edge-to-edge（`config_root` 的 `OnApplyWindowInsetsListener`）。

## v3 升级（2026-12-19）「流光仪表盘」

- 新增 2×2 双环仪表盘 `QuotaWidgetDashboardProvider`（`widget_quota_dashboard`）：外环 5 小时、内环每周（`dualRingBitmap`），中间主指标大字可点击在 自动→5h→周 间切换（`ACTION_CYCLE_METRIC`），`Chronometer` 实时倒计时，24 小时趋势 sparkline。
- 新增 4×1 横条 `QuotaWidgetWideProvider`（`widget_quota_wide`）：5h / 周两条 ProgressBar + 实时倒计时 + 刷新。
- 配置页新增 150dp 圆环 `QuotaGaugeView`（数值变化动画）与整页淡入/位移动画；新增「低余量预警阈值」输入（默认 20，1–100；≤阈值时卡片显示「⚠ 低余量」）。
- `QuotaStore.trendPoints` 最多 240 点、24 小时内；`QuotaRepository.applyResult` 成功时记录。`QuotaStore.metricMode` 保存主指标模式。
- 四张卡片根布局加 `android:layoutAnimation="@anim/widget_layout_anim"`。

## v4 视觉修正（2026-12-19）

- 调小圆环内字号（2×2 24→18sp、1×1 24→20sp、2×1 30→26sp），双环线条变细，解决「100%」被环压住的溢出。
- 2×1 周窗口副文案缩短为「周窗口 88%」，不再被省略号截断；4×1 文字放大到 10sp。
- 新增 `widget_good` 色：≥60% 绿、一般蓝、≤阈值橙、≤10% 红。
- 已配置 Key 后添加新组件自动完成：`ACTION_APPWIDGET_CONFIGURE` 时若有 Key 直接 `RESULT_OK` + 刷新，不再弹配置页。

## v5 设计系统重构（2026-12-19）

按《UI 设计规范》整页重做，不再沿用旧渐变 hero 样式；全部页面 token 来自 `values/colors.xml` 的 `ui_*` 与 `values/dimens.xml`。

- 首页 `QuotaConfigActivity`：顶栏（GLM 标识 + 应用名 + 连接状态点 + 设置齿轮）→「余量总览」两张大数字卡片（5 小时 / 每周：剩余百分比、剩余 / 总量、进度条、已用%、重置倒计时）→ 账户状态卡（等级 / 状态 / 更新时间）→ 折叠的「连接设置」→ 最近刷新记录（默认 5 条，可展开全部）。
- 设置默认折叠；「显示 / 隐藏 Key」切换、低余量阈值（1–100）、API Host、验证并保存 / 仅保存 / 清除（二次确认）。
- 动效：页面淡入 260ms、卡片错位 45ms 入场、数字 ValueAnimator 500ms、进度条 ObjectAnimator 600ms、折叠展开 260ms、按钮 ripple。
- 六种小组件：2×1 详细、1×1 圆环、2×2 小尺寸（重做：GLM 标识 + 5 小时窗口 + 大百分比 + 单进度条）、4×1 横条、4×2 中尺寸 `QuotaWidgetMediumProvider`（双指标并排）、4×3 大尺寸 `QuotaWidgetLargeProvider`（完整指标 + 等级 + 更新时间）。
- 新增：`widget_quota_medium.xml` / `widget_quota_large.xml` / `quota_widget_info_medium.xml` / `quota_widget_info_large.xml` / `QuotaWidgetMediumProvider.kt` / `QuotaWidgetLargeProvider.kt` / `widget_preview_medium.png` / `widget_preview_large.png` / `values/dimens.xml` / `bg_card_large.xml` / `bg_brand_mark.xml` / `bg_pill_soft.xml` / `bg_dot.xml`。
- `WidgetUpdater.updateAll` 现在遍历六种 Provider；`WidgetRenderer.buildMedium` / `buildLarge` 新增。
- 设计规范文档：仓库内 `DESIGN.md`。

## v6 小组件视觉重做（2026-12-19）

按 `C:\Users\nian\Downloads\glm_widget_redesign_demo.html` 设计稿重做 2×2 / 4×2 / 4×3 三种卡片：

- 2×2 `widget_quota_dashboard`：玻璃卡 + 品牌 G 标 + 「GLM 余量」+「5h」，中央 86dp 绿色百分比圆环（`dash_ring`，`ringBitmap`），「剩余」小字，底部窗口名 + 更新时间。
- 4×2 `widget_quota_medium`：左侧大百分比 + 当前剩余；中间「剩余额度 1,977 / 2,000」+ 6dp 蓝紫渐变进度条 + 重置时间 + 每周摘要；两个 ↻ 刷新按钮；底部「lite · 连接正常」/「更新于 19:30」。
- 4×3 `widget_quota_large`：大百分比 + 整体状态；5 小时 / 每周双窗口竖列（百分比、7dp 进度条、amount、重置）；右上「● 本地连接正常」、Coding Plan、刷新按钮。
- 新增资源：`widget_glass_bg.xml`（#F0FFFFFF 玻璃底 24dp 圆角）、`widget_progress_bar.xml`（蓝→紫渐变）、`bg_brand_mark_sm.xml`、`widget_chip_bg.xml`；新增 `widget_line`、`widget_sub`、`widget_value`、`widget_caption`、`widget_foot`、`widget_chip_bg`、`widget_ring_track` 色值。
- `WidgetRenderer.buildDashboard` / `buildMedium` / `buildLarge` 按新 ID 重写；`drawRing` 轨道改用 `widget_ring_track`（#E8F1EE）。
- 预览图 v6：`widget_preview_dashboard.png` 480×480、medium 960×294、large 1100×270（`tools\gen_previews.py`）。

## v6.1 修复（2026-12-19）

- 2×2 `widget_quota_dashboard` 底部窗口名改为 `5 小时窗口 · 周余额 88%`（`tv_dash_window` 文本由 `WidgetRenderer.buildDashboard` 拼上周窗口 `remainingPercent`）。
- 修复 4×2 / 4×3 小组件不显示：`widget_quota_medium.xml:177` 与 `widget_quota_large.xml:94` 的 `<View>` 分隔线不是 RemoteViews 允许的控件（lint `RemoteViewLayout`），已换成 `LinearLayout`；`assembleDebug` 重新构建通过。
- 重新生成预览图（`widget_preview_dashboard.png` 等）并重建 APK。
- `lintDebug` 修复后通过（0 errors）：`windowLightNavigationBar` 的 2 个 `NewApi` 报错加 `tools:targetApi="27"`。

## v7 主题外观 + 刷新动效（2026-12-19）

- 方向 3「小组件壁纸自适应 / 透明度与主题」：新增 `WidgetStyle.kt`。主题三选一（跟随系统 / 浅色 / 深色），背景不透明度三档（通透 80 / 标准 94 / 不透明 100），存在 `glm_quota_prefs` 的 `widget_theme` / `widget_opacity`；`WidgetStyle.palette(context)` 提供浅色 / 深色两套 Palette（text、muted、accent、track、progress、good、warn、error、accent2、sub、value、caption、foot、chipBg、ringTrack、line），`WidgetRenderer` 的 6 种组件全部改为动态取色，深色主题下玻璃卡换成深色玻璃（`widget_glass_bg_dark_100/94/80`），文字、分隔线、chip 色同步切换。
- 配置页「连接设置」新增「小组件外观」：主题（跟随系统 / 浅色 / 深色）+ 背景不透明度（通透 / 标准 / 不透明）两组三段选择，保存后立即 `WidgetUpdater.updateAll` 生效；`renderAppearance()` 用 `bg_chip_selected` / `bg_chip_choice` 高亮当前选项。
- 方向 4「刷新状态完整动效」：新增 `RefreshFeedback.kt`。`QuotaStore.refreshPhase` 记状态（0 空闲 / 1 刷新中 / 2 成功 / 3 失败），`RefreshFeedback.start()` 设 RUNNING 并首次重绘（所有带 status 的小组件显示「刷新中…」），`finish(ok)` 设 OK（「✓ 已更新」）或 FAIL（「⚠ 更新失败」），2.2 秒后自动回 IDLE（带时间戳防串台）。`QuotaRepository.refreshBlocking` 与 `QuotaRefreshFlow.manualRefresh` 都走这套状态。
- 新增资源：`widget_glass_bg_light_100/80`、`widget_glass_bg_dark_100/94/80`、`widget_chip_bg_dark`、`bg_chip_choice`、`bg_chip_selected`。

## v8 方向 1+2：数字滚动联动 + 壁纸自适应（2026-12-19）

- 方向 1（数字滚动与进度联动）：`QuotaConfigActivity.animateWindow(percent, bar, from, to)` 用 `ValueAnimator.ofFloat(0f, 1f)` + `DecelerateInterpolator(1.6f)` 650ms，同时平滑更新百分比文本和 `ProgressBar.progress`（进度条不再跳变）；进程复用时 `activeAnims` 先 cancel 上一轮动画；进入首帧直接 set 目标值；百分比文字 / 进度条颜色在 renderUi 内按余量档 `colorFor(...)` 设 `setTextColor` / `progressTintList`。
- 方向 2（壁纸自适应）：`WidgetStyle.isDark()` 在「自动」档改为「系统深色 OR 壁纸暗色」——`WallpaperManager.getWallpaperColors(FLAG_SYSTEM).primaryColor.toArgb()` 取主色 `299r+587g+114b < 114750` 判暗，60s 缓存，异常回退浅色（API<27 不调用）。新增 `GlmQuotaApp : Application` onCreate 动态注册 `ACTION_CONFIGURATION_CHANGED` / `ACTION_WALLPAPER_CHANGED` receiver → `WidgetStyle.invalidateWallpaperCache()` + `WidgetUpdater.updateAll(this)`；AndroidManifest `<application android:name=".GlmQuotaApp">`。文案「自动（系统/壁纸）」、「桌面小组件立即生效 · 自动主题会参考系统深浅与壁纸明暗」。
- `assembleDebug` BUILD SUCCESSFUL（build_v8d.log），`lintDebug` BUILD SUCCESSFUL：0 errors, 177 warnings。

## v9 独立设置页 + 应用改名 + 多来源预留（2026-12-19）

- 应用显示名改为「余量看板」：`app_name` 改为「余量看板」、`app_subtitle` 改为「多来源用量看板 · 本地实时查看」；三个卡片的硬编码标题改用 `@string/app_name`，品牌字由 G 改为「余」；包名仍为 `com.glmquota.widget`（升级不丢配置）。
- 新增独立 `SettingsActivity` + `activity_settings.xml`（511 行）：返回按钮 + 「设置」标题、`用量来源` 卡片（当前 1 个`智谱 GLM Coding Plan`，已接入，底部 `＋ 更多用量来源 · 后续接入`）、`连接设置` 卡片（API Key 显示/隐藏、API Host、低余量阈值、验证并保存、立即刷新、清除 Key 二次确认）、`关于` 卡片与本地保存提示；主题 / 不透明度两组三段选择也迁入设置页。
- `activity_quota_config.xml` 删掉内嵌 SettingsSection（808→471 行），首页右上角 `btn_settings` 改为 `openSettings()` 打开独立设置页；`QuotaConfigActivity.kt` 598→360 行：新增 `openSettings()`、`onActivityResult()`（设置页保存成功时回传 widgetId 并 `finish`）、`companion object { REQUEST_SETTINGS = 1001 }`；首次添加组件无 Key 时自动进入设置页。
- 新增 `QuotaSource.kt`：`QuotaSource(id, displayName, summary)` + `QuotaSourceCatalog`（当前唯一来源 `glm` → 智谱 GLM Coding Plan / 5 小时窗口 · 每周窗口），`QuotaStore` 增 `quota_source` 键（`sourceId()` / `saveSourceId()`）；后续接入其他用量只需在 `QuotaSourceCatalog.all` 追加来源与对应解析器。
- AndroidManifest 注册 `SettingsActivity`（exported=false，`@string/settings_title`，singleTop）。
- `assembleDebug` BUILD SUCCESSFUL in 28s（build_v9.log）；`lintDebug` BUILD SUCCESSFUL：0 errors, 174 warnings。APK 3,151,615 B。

## v10 发布化（2026-12-20）

- 版本号对齐 v9：`versionCode=9`、`versionName="1.9.0"`。
- 正式签名：`release.keystore` + `keystore.properties`（均 gitignore）；`app/build.gradle.kts` 的 `signingConfigs` 读取该文件，缺失时 release 构建不指定签名（仅出未签名包作兜底）。
- release 开启 `isMinifyEnabled` + `isShrinkResources` + `proguard-android-optimize`，新增 `app/proguard-rules.pro`（当前仅保留行号属性；WorkManager / androidx 自带 consumer 规则）。
- 自适应图标：`mipmap-anydpi-v26/ic_launcher.xml`（minSdk 26 全覆盖，无需 legacy mipmap），背景纯色 `ic_launcher_bg` + 前景 `drawable/ic_launcher_foreground.xml` 白色圆环图案；Manifest `android:icon` 改为 `@mipmap/ic_launcher`，删除旧 `drawable/ic_launcher.xml`。
- 新增 `build.ps1` 一键构建；预览图脚本 `tools/gen_previews.py` 收进仓库；README 路径全部修正为 quota-board。

## v11 DeepSeek 开放平台接入（v1.10.0，2026-12-20）

- 新来源：`QuotaSourceCatalog` 增 `deepseek`（徽标 D，api.deepseek.com）；`QuotaApi.fetch(sourceId, key, host, baselineCents)` 按 id 分发——GLM 走 `open.bigmodel.cn/api/monitor/usage/quota/limit`（Bearer 失败自动裸 Key 重试一次），DeepSeek 走 `api.deepseek.com/user/balance`（仅 Bearer）。
- 新解析器 `DeepSeekParser`（`QuotaModels.kt`）：取 `balance_infos` 中 CNY 项，账户余额=unit 8、赠送余额=unit 9，金额以「分」Long 存储；`QuotaFormat.money()` 输出 `¥x.xx`。
- 余额口径：无官方百分比，用可配置参考线（`balance_baseline_cents`，默认 ¥100）当总量，已用=参考线−余额（下限 0），剩余% = 余额/参考线，沿用低余量预警与状态色；参考线在设置页输入、验证时保存。
- 多来源存储：`QuotaStore` 的 api_key/host/snapshot 按来源分键（`<键>_<sourceId>`），首次访问 `migrateIfNeeded()` 把 v9 旧键迁到 GLM 名下再删旧键；切换来源后表单/小组件立即跟随，互不串数据。
- 全部 UI 来源感知：六种小组件 + 首页两张卡的「5h/周」文案与数额行按快照类型切换为「余额/赠送」与金额；设置页来源卡片可点击弹出单选对话框；来源提示、Key 占位、Host 说明、清除确认文案同步更新。
- 版本号 `versionCode=10`、`versionName="1.10.0"`。安装提示：正式签名与此前 debug 包不同，先卸载旧包再安装 release（`adb uninstall com.glmquota.widget` 或系统内卸载）。

## 已知不确定项

- DeepSeek 余额口径是「参考线」近似：接口只返回余额本身（total/granted），没有官方用量百分比；本应用用可配置参考线（默认 ¥100）当作总量，已用 = 参考线 − 余额。参考线在设置页可改，验证时保存。
- 接口真实 schema 未用真实 Key 验证（开发环境无可用 Key）——解析器容错，建议装后按需求文档第 0 步对照「用量统计」页确认。
- 接口限频未知，已保守：手动刷新 60s 冷却，自动刷新 30 分钟系统 + 15 分钟 WorkManager。
- vivo 后台冻结可能把 WorkManager 延迟到 30 分钟或更长，按需求文档第 4 条实测。

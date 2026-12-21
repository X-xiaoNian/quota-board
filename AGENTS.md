# AGENTS.md — 本仓库的 Agent 工作约定

供在本仓库工作的 AI Agent / 协作者遵循的默认行为。**这是默认授权，不需要每轮再询问。**

## 默认行为

1. **改完默认推送**：每轮完成代码 / 文档改动后，直接 `git add` 相关文件 → commit（一句话概括，`feat:` / `fix:` / `docs:` / `chore:` 前缀）→ `git push` 到 `origin main`，不问、不停。
2. **正式版 APK 回复可点击**：回复中只要涉及正式版产物，直接给出 APK 的可点击链接（markdown 链接指向 `app\build\outputs\apk\release\app-release.apk` 或 `dist\` 归档路径），并标注版本号，便于一键打开安装。
3. **不提交的内容**：`.gitignore` 已覆盖的构建缓存、临时目录、`local.properties`、签名文件（`release.keystore` / `keystore.properties`）一律不入库。

## 版本与发布约定

- 版本号只改 `app\build.gradle.kts` 的 `versionCode` / `versionName`，发版递增。
- 每次发布在根目录 [CHANGELOG.md](CHANGELOG.md) 顶部追加条目（新版本在上），写清功能 / 修复 / 破坏性变更与安装注意事项。
- 发版流程：改版本号 → 更新 CHANGELOG → `.\build.ps1`（默认 assembleRelease）→ 确认产物 → 提交推送 → 回复附 `app-release.apk` 链接。
- 版本化安装包按 `dist\quota-board-<version>.apk` 归档。

## 文档分工

- [README.md](README.md)：只描述当前状态（功能 / 架构 / 构建 / 使用），不写历史演进。
- [CHANGELOG.md](CHANGELOG.md)：全部版本迭代记录的唯一去处。
- [docs/DESIGN.md](docs/DESIGN.md)：UI 设计规范与 token；规范与实现的偏差以代码为准，改版后同步更新。

## 构建环境

- 入口：`.\build.ps1`（默认 `assembleRelease`；`assembleDebug` / `lintDebug` 可选）。脚本固化 JDK 17、Android SDK、仓库内 Gradle 缓存。
- 提交前建议至少跑通目标 variant 的构建或 `lintDebug`。
- 工作区根目录带 Low 完整性标签（沙箱所致）：`app` 目录必须保持在仓库根下、带该标签重建，否则 aapt2 编 PNG 报 `file failed to compile`。

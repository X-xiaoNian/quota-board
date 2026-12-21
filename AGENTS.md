# AGENTS.md — Agent 工作约定

本仓库 Agent 协作的默认授权，开工即生效，每轮照此执行，不需要再询问。

## 核心约定

1. **改完默认推送**
   每轮完成代码 / 文档改动后：`git add` 相关文件 → commit（一句话概括，`feat:` / `fix:` / `docs:` / `chore:` 前缀）→ `git push origin main`。不问、不停、不等确认。

2. **正式版 APK 回复可点击（仅新包）**
   只有本轮产出了新包（版本号变更或重新构建出新的 release APK）时，才在回复中给出 APK 的可点击链接（markdown 链接指向 `app\build\outputs\apk\release\app-release.apk` 或 `dist\` 归档路径）并标注版本号；没有新包就不要显示。

## 配套事实

- 远程：`origin` = https://github.com/X-xiaoNian/quota-board ，主分支 `main`。
- 构建：`.\build.ps1`（默认 `assembleRelease`，另有 `assembleDebug` / `lintDebug`），脚本已固化 JDK 17 与 Android SDK。
- 版本号：只在 `app\build.gradle.kts` 的 `versionCode` / `versionName` 处改；发版同时在 [CHANGELOG.md](CHANGELOG.md) 顶部追加条目。
- 文档分工：[README.md](README.md) 只写当前状态；[CHANGELOG.md](CHANGELOG.md) 记全部迭代；[docs/DESIGN.md](docs/DESIGN.md) 记设计规范。
- 不入库：`.gitignore` 已覆盖的构建缓存、`local.properties`、`release.keystore` / `keystore.properties`。

## 环境备注

沙箱模式下 git 写 `.git` 可能被 Windows 完整性策略拒绝（仓库根带 Low 标签而 `.git` 没有）：按弹窗批准一次完全权限重试即可，不影响约定执行。

---
description: DecafLauncher APK 构建版本号递进与输出文件名命名规范
---

# APK 构建版本号与命名规范

在为 DecafLauncher 执行 APK 构建（`assembleDebug` / `assembleRelease`）时，必须遵守以下版本迭代与文件命名规则：

1. **起始版本**：版本号从 `0.0.1` 起步（采用三段式 `MAJOR.MINOR.PATCH`）。
2. **默认递进规则**：
   - 每次构建默认**仅自动递增第三位小版本号（`PATCH + 1`）**，例如 `0.0.1` → `0.0.2` → `0.0.3`。
   - **禁止擅自修改前两位版本号（`MAJOR` / `MINOR`）**：只有当用户明确声明或确认升级大版本号时，才可变更前两位并将第三位归零（或按用户指定值设置）。
3. **产物命名与同步**：
   - 构建输出的 APK 文件名必须包含当前版本号，格式为：`DecafLauncher-v<versionName>-debug.apk` / `DecafLauncher-v<versionName>-release-unsigned.apk`（同步更新 `app/build.gradle.kts` 中的 `versionName` 与 `versionCode`，确保构建产物文件名与版本配置一致）。

# Android Local Build Toolchain Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为小乐用户交付独立于 AntiGem/Termux 的 Debian ARM64 Android 构建、C/C++ 编译、APK 回编译和签名导出能力。

**Architecture:** 复用 rootfs、VerifiedArtifactDownloader、InstallerShellRunner 与前台执行服务，新增两组受管理组件。工具清单固定制品，版本目录验证后激活；Linux 内 `xiaole-android` 管理本次构建配置，现有终端/Agent 保留进程所有权。

**Tech Stack:** Kotlin、Compose、shell/Python（受管理 Linux 命令）、Debian PRoot/chroot、AOSP ARM64 Build-Tools、官方 SDK/NDK、Gradle Wrapper。

**Spec:** `docs/superpowers/specs/2026-12-12-android-local-build-toolchain-design.md`

## Global Constraints

- 用户已确认整体设计、完整 C/C++ 范围和相关旧逻辑清理；当前会话直接实施，无需重复确认。
- Android 14+、arm64-v8a；完整构建首轮仅 Debian，PRoot 与 chroot 独立安装。
- SDK 路径 `/opt/xiaole/android/current/sdk`，组件 `android_build` / `android_native`；清单固定大小与 SHA-256。
- 不修改用户工程的版本要求或全局 Java/Gradle 设置，不伪造 NDK 版本，不访问其他 App 私有工具。
- NDK r31 ARM64 是预发布；4 KB/16 KB 页运行验证分别记录，未知或失败不能显示为已验证。
- 实际编译、JNI 产物、APK 回编译修改与签名验证是交付标准；宿主构建和 marker 不能代替。
- 不覆盖工作区已有记忆系统/UI 修改；不使用 Root、ADB、Shizuku 进行未授权真机操作。

## Review Focus

- 工程目录含空格、引号或 shell 字符：参数必须原样传递（Task 3 命令测试）。
- 工程指定未安装 NDK/CMake、AGP 自动下载 x86 工具：预检明确失败而非替换（Task 3 native 集成测试）。
- 安装取消或 native 更新失败：保留旧可用版本和 build 组件（Task 2 激活失败测试）。
- PRoot env -i、Root 变化或 current 更新：新调用初始化配置，运行中构建保持选定版本（Tasks 2/3）。
- 正式签名秘密及 debug 密钥稳定性：不进入参数/日志、两次签名证书一致（Task 4）。

## File Structure

- `agent/terminal/linux/AndroidToolchainManifest.kt`：版本、制品、组件、就绪记录。
- `agent/terminal/linux/AndroidToolchainInstaller.kt`：安装编排、进度、后端运行、激活与检查。
- `agent/terminal/linux/AndroidToolchainArchive.kt`：有界 ZIP 解包，保留文件模式/合法链接。
- `app/src/main/assets/android-toolchain/xiaole-android.py`：独立可测试构建/doctor/签名命令。
- `app/src/main/assets/android-toolchain/gradle.init.gradle`：受管理 AGP 设置和禁止隐式下载。
- `ui/screens/terminal/AndroidToolchainSection.kt`：组件列表、许可、安装/检查/取消。
- `TerminalExecutionContext.kt` / `AgentPromptBuilder.kt`：模型事实投影。
- `LinuxApkAnalysisInstaller.kt` / `AlpineEnvironmentPaths.kt`：wrapper 与 revision。
- `scripts/verify-android-toolchain.py`：隔离 staging、制品摘要和可复现 smoke；不修改主机 SDK。
- `scripts/tests/test_android_toolchain.py`：命令入口行为测试，临时 fake 工具与实际 Linux smoke 分开。
- `docs/ANDROID_BUILD_TOOLCHAIN.md`：用户用法、精确版本、验证结果与边界。

### Task 1: 锁定制品与可运行性

**Files:** Create `scripts/verify-android-toolchain.py`, `AndroidToolchainManifest.kt`, `docs/ANDROID_BUILD_TOOLCHAIN.md`; Test `AndroidToolchainManifestTest.kt`。

**Interfaces:** `AndroidToolchainComponent { BUILD, NATIVE }`; `AndroidToolchainManifest.artifacts(component): List<VerifiedArtifact>`; 清单中的 `bundleId`, `ndkVersion`, `sdkApi`, `buildToolsVersion` 供后续任务使用。

- [ ] 从官方 SDK repository 元数据和固定 GitHub Release 核实制品；在任务专属目录下载、校验官方摘要、计算 SHA-256，记录来源、大小、许可证。
- [ ] 编写并运行 `AndroidToolchainManifestTest`：非 Debian/非 ARM64 被拒绝、native 依赖 build、所有制品摘要为 64 位十六进制且大小正数；先确认缺少实现失败。
- [ ] 实现固定清单；用干净 Linux staging 实际运行 SDK 原生工具和官方 ARM64 NDK；输出主机页大小与 C/C++ 产物检查。已知 16 KB 缺陷明确拒绝或使用已验证修复制品。
- [ ] 运行清单测试与制品脚本；无独立可运行制品时报告真实阻碍，不添加假摘要。

### Task 2: 有界解包与原子安装

**Files:** Create `AndroidToolchainArchive.kt`, `AndroidToolchainInstaller.kt`; Test `AndroidToolchainArchiveTest.kt`, `AndroidToolchainInstallerTest.kt`。

**Interfaces:** `AndroidToolchainInstaller(context, distribution).status(): AndroidToolchainStatus`; `suspend install(component, licenseAccepted, onProgress): AndroidToolchainInstallResult`; `suspend check(): AndroidToolchainInstallResult`; `AndroidToolchainProgress(stage, artifact, downloadedBytes, totalBytes)`。

- [ ] 测试 ZIP 路径逃逸、重复项、链接逃逸、解包上限、可执行位与 NDK 合法相对链接；确认实现缺失导致测试失败。
- [ ] 实现解包器；复用已有 tar 解包与下载校验，对 NDK 大包显式配置足够而有限的预算。
- [ ] 测试缺许可/基础组件、native 缺 build、取消、空间不足、检查失败不激活、旧版本保留、后端绑定。
- [ ] 实现下载→staging→依赖安装→工具/编译检查→原子 current→记录的流程，取消传播；不删除被活动构建使用的旧版本。
- [ ] 运行本任务测试；检查 marker 含 bundle/backend/检查状态，离线检查与 Gradle 端到端验证分开。

### Task 3: Gradle 与 C/C++ 构建命令

**Files:** Create asset `xiaole-android.py`, asset `gradle.init.gradle`, `scripts/tests/test_android_toolchain.py`。

**Interfaces:** CLI `doctor`, `build [--project PATH] [--jdk VERSION] -- <Gradle args>`；命令退出码保持子进程状态，进程在当前 supervisor 管理下；toolchain 版本从启动时解析的真实目录固定。

- [ ] 用 Python unittest 验证缺 Wrapper、特殊字符目录、用户参数边界、未知命令、缺组件、版本不匹配、不会写用户配置。Run `python -m unittest discover -s scripts/tests -p test_android_toolchain.py`，先见缺命令失败。
- [ ] 实现一次性 JDK/ANDROID_HOME/SDK/AAPT2 配置；从当前工具链 resolved 路径启动项目 Wrapper，不设置全局变量，不调用 shell 拼接用户参数。
- [ ] 增加 NDK/CMake 选择和显式版本不匹配测试；AGP init script 拦截自动 SDK 下载，配置真实 ARM64 NDK/CMake/strip/Prefab 所需路径。
- [ ] 在 staging 编译最小 Compose 与 JNI/CMake APK、ndk-build 样例；检查 `.so` 不是预置文件，检查目标 ABI/API 和对齐。记录任何 AGP 版本限制。

### Task 4: APK 回编译与签名

**Files:** Modify CLI asset, `LinuxApkAnalysisInstaller.kt`, `AlpineEnvironmentPaths.kt`; Test existing `LinuxApkAnalysisInstallerTest.kt` and CLI tests。

**Interfaces:** CLI `apktool <args>`, `sign INPUT --output OUTPUT [--keystore PATH --alias ALIAS --ks-pass-file PATH --key-pass-file PATH]`, `verify APK`；默认签名使用稳定 debug keystore。

- [ ] 测试缺构建组件提示、原样参数传递、回编译注入已验证 AAPT2；替换当前无条件拒绝断言，确认先失败。
- [ ] 实现 wrapper 能力检查与 revision 升级；分析/构建组件独立，Alpine 保留真实不支持状态。
- [ ] 测试对齐→签名→验签顺序、输入输出冲突、签名失败无成功产物、密码只传文件、两次 debug 证书相同。
- [ ] 实现 sign/verify；以自有样例 APK 完成修改字符串的回编译闭环并验证最终资源与签名。

### Task 5: 页面与模型接线

**Files:** Create `AndroidToolchainSection.kt`, three localized `android_toolchain.xml`; Modify `LinuxEnvironmentScreen.kt`, `TerminalExecutionContext.kt`, `AgentPromptBuilder.kt`; Test capability/context tests。

**Interfaces:** 页面消费 Task 2 status/progress/result；上下文输出 `android_build`, `android_native` 及 bundle/version/check 状态，维持 `environment=linux`。

- [ ] 测试仅安装根环境不投影构建就绪、仅 build 不投影 native、后端/清单不匹配失效、预发布与已知页大小缺陷明确呈现。
- [ ] 实现两组组件状态与安装依赖，许可摘要/原文链接、下载及空间提示、进度/取消/重试、doctor 检查；当前全局 busy 与新增任务互斥。
- [ ] 接入模型事实和命令用法；Alpine 明确提示选择 Debian，不自动切换；避免显示实现细节而无用户用途。
- [ ] 运行定向测试与资源/编译检查。

### Task 6: 全链验收与清理

**Files:** Modify `docs/ANDROID_BUILD_TOOLCHAIN.md`, `docs/TECHNICAL.md`, `docs/AGENT_RUNTIME.md`, `docs/THIRD_PARTY_NOTICES.md`, plan checkboxes。

- [ ] 执行独立 staging 制品验证、CLI 测试及相关 Kotlin 单元测试；修复本功能失败，不回退其他改动。
- [ ] 执行 `:app:compileDebugKotlin :app:assembleDebug`；当前测试通道使用 `scripts/proot-gradle.sh`，worktree 路径以实际工作目录适配。
- [ ] 在具备授权的实际小乐 App UID 环境验收 PRoot；仅经用户明确要求才使用 Root/ADB。缺少实际 App 控制时保留未验收项并继续可执行的全部工作。
- [ ] 扫描所有本次变更，删除被批准替换的拦截/过期表述，列出清理清单；更新精确制品/许可/限制与证据。
- [ ] 独立审查变更并处理发现；只提交本功能文件，保留其他用户工作。最终报告区分已实现、已验证和真机/16KB/chroot 缺测。

## Self-review

设计第 1–4 节映射 Task 1/3；第 5 节映射 Task 5；第 6–7 节映射 Task 1/2；第 8 节映射 Task 3/5；第 9 节映射 Task 4；第 10–11 节映射 Task 6。Review Focus 每项均有对应测试。用户已选择建议方案并授权持续实施，本会话直接执行，避免重复审批。

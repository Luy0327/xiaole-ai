# 小乐 Android 与 Linux 环境补全推进计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. 本文不授权自行启动子代理；执行方式遵守用户后续指示及当前工作区规则。

**Goal:** 让普通用户在小乐自己的环境中可靠完成工程导入、依赖安装、AI 修改代码、后台构建、APK/JNI 验证及产物导出，并具备可检查、可修复的长期使用能力。

**Architecture:** Android 宿主负责系统与应用操作，Debian ARM64 负责主要开发工具链，复用现有 PRoot/chroot、PTY、文件后端、后台任务和执行前台服务。先补运行可靠性和能力状态，再补组件安装恢复、完整 Android 构建及工作区导出，最后扩展交互与维护能力。通用环境任务与既有构建专项分别交付，通过明确接口衔接。

**Tech Stack:** Kotlin、Coroutines/StateFlow、Compose、JUnit/Robolectric、Android Shell、Debian APT、PRoot/chroot、Python CLI、Gradle Wrapper、AOSP ARM64 Build-Tools、Android NDK。

**Spec:** [环境完整性审计](../../ANDROID_ENVIRONMENT_COMPLETENESS_AUDIT.md)、[已确认的 Android 构建设计](../specs/2026-12-12-android-local-build-toolchain-design.md)、[既有构建专项计划](2026-12-12-android-local-build-toolchain.md)。

## Global Constraints

- Android 14+、arm64-v8a；完整构建首轮仅 Debian，PRoot 与 chroot 独立安装、独立验证。
- SDK 路径 `/opt/xiaole/android/current/sdk`，组件 `android_build` / `android_native`；清单固定大小与 SHA-256。
- 不修改用户工程的版本要求或全局 Java/Gradle 设置，不伪造 NDK 版本，不访问其他 App 私有工具。
- NDK r31 ARM64 是预发布；4 KB/16 KB 页运行验证分别记录，未知或失败不能显示为已验证。
- 实际编译、JNI 产物、APK 回编译修改与签名验证是交付标准；宿主构建和 marker 不能代替。
- 不覆盖工作区已有记忆系统/UI 修改；不使用 Root、ADB、Shizuku 进行未授权真机操作。
- 保留现有 PRoot/chroot 数据与工作目录，不自动迁移、合并、改属主或切换运行中任务的后端。
- 延续「琉光 Lumen Glass v2」当前 UI 基线；环境入口沿用现有设置和终端，不新增顶级 IDE 路由。
- 工具链包含 C/C++；Java 构建阶段性可用时单独展示，不能据此把完整范围标为完成。
- 安装/检查按实际阶段、版本和后端报告；旧 marker 仅说明曾安装，不等价于刚通过实际验证。
- 发现旧逻辑、重复代码、过期文案先列清单；构建专项已经批准的替换按其设计执行，新增语义变更不借机扩大清理范围。
- 本轮用户要求是编写推进文档。本计划中的新增通用功能为待实施方案；写完文档不自动开始改产品代码，也不重新索取已有构建范围的批准。

## Review Focus

1. 前台通知存在但页面已销毁：安装任务继续由应用宿主持有；服务停止或进程死亡时准确结束，不自动重放（E05）。
2. 输出超过预览预算、marker 跨字节块、中文被分片：管道持续排空，状态仍能解析，内存不随历史增长（E02/E16）。
3. 下载服务器返回 200/206/416、ETag 变化或镜像切换：不把不同文件拼接为已验证制品（E06）。
4. 切换 PRoot/chroot、Root 撤权或目录含空格/引号：任务和产物仍绑定原始路径，无法访问时明确失败（E03/E08/E09/E10）。
5. 多文件补丁后项失败、日志轮换或组件激活中断：已产生的变更和输出损失可见，保留用户工作与上一可用版本（E07/E13/E14/E15）。

---

## 1. 文档定位与完成定义

日期：2026-12-12。起始代码参考 `c59e5ee3` 及审计时工作区，不是固定交付版本；执行前必须重新确认当前实现。

本文件是总推进与通用环境实施计划。Android 构建的具体清单、安装器、CLI、签名逻辑继续由已有专项计划的 Task 1–6 承担，本文通过 B01–B06 建立映射，避免两套构建实现。

| 范围 | 当前依据 | 本计划中的处理 |
| --- | --- | --- |
| Debian ARM64 完整 Android 构建，含 C/C++ | 既有设计记录已确认 | 沿用原范围与验收标准，纳入总进度 |
| 会话协议、大输出、安装宿主、诊断、导出等 | 本次审计 F02–F14 | 形成详细待办与接口建议，尚未实施 |
| 完整 Bionic 软件包仓库、x86 模拟、桌面 Android Studio、Docker/systemd | 不在现有交付范围 | 本轮不列为默认建设项 |

全部完成需要同时满足：

- 用户环境独立安装、检查、修复组件，失败不会摧毁已有可用工具或用户工程。
- AI 和用户能在固定环境中修改和执行工程，取消、输出、退出码与后台任务状态准确。
- Java/Kotlin/Compose、JNI+CMake、ndk-build、APK 资源回编译及签名验签均有真实产物。
- PRoot/chroot 产物出口可用；未验证的设备、页大小和后端明确列为缺测。
- 文档、页面和模型能力描述一致；没有把设计目标、安装记录或开发机结果冒充用户环境验收。

## 2. 分期、里程碑与依赖

| 阶段 | 任务 | 阶段交付物 | 进入下一阶段的条件 |
| --- | --- | --- | --- |
| M0：锁定基线 | E00 | 当前代码、改动归属和验证通道记录 | 不覆盖他人工作，关键现状已核实 |
| M1：执行可靠 | E01–E04 | 可靠会话协议、有界输出、准确环境状态 | 协议/大输出回归通过；旧环境不误报新验证 |
| M2：安装可靠 | E05–E08，B01/B02 | 独立安装任务、恢复下载、事务激活、可用制品 | 离页/取消/中断可解释；失败保留旧版本 |
| M3：构建交付 | E09/E10，B03–B06 | APK/JNI/回编译/签名及导出闭环 | 干净小乐环境生成并验证真实产物 |
| M4：长期使用 | E11–E15 | 网络诊断、工程依赖、日志管理、补丁恢复、AI 交互 | 各扩展任务独立验证，已有能力无回归 |
| M5：全链验收 | E16/E17 | 真机矩阵、证据索引、清理及用户说明 | 完成项可追溯；阻碍和缺测明确 |

建议主线：`E00 → E01/E02 → E03/E04 → E05 → E06/E07/E08 → E09/E10 → E16/E17`。

构建制品可行性 B01 在 E00 后即可开展；B02 接入 E05–E08，B03/B04 接入 E09/E10，B05 使用 E03/E04 的同一份能力状态。E11/E12/E13/E14 在基础接口稳定后可独立推进；E15 依赖 E01/E02。

这表示工作依赖，默认由当前执行者按任务顺序实施，不表示需要多代理并行。主线受阻时继续处理已授权、无依赖的任务，保留原阻碍，不降低“含 C/C++ 完整交付”的标准。

工作量按 S/M/L 标记，表示影响范围而非时间承诺：S 为局部接口和回归，M 为跨少数模块，L 为跨生命周期或原生/构建链。工具下载与真机条件在 B01/E00 核实后才能估算日历排期。

## 3. 文件职责与约定

为便于阅读，以下前缀用于任务文件表；均相对于仓库根目录：

| 前缀 | 完整路径 |
| --- | --- |
| `TERM/` | `app/src/main/kotlin/ai/xiaole/app/agent/terminal/` |
| `LINUX/` | `app/src/main/kotlin/ai/xiaole/app/agent/terminal/linux/` |
| `FILES/` | `app/src/main/kotlin/ai/xiaole/app/agent/terminal/files/` |
| `MODEL/` | `app/src/main/kotlin/ai/xiaole/app/agent/model/` |
| `UI/` | `app/src/main/kotlin/ai/xiaole/app/ui/` |
| `TEST/` | `app/src/test/kotlin/ai/xiaole/app/` |

| 新增文件或职责 | 所属任务 | 责任边界 |
| --- | --- | --- |
| `TERM/SessionOutputJournal.kt`、`TERM/SessionStatusDecoder.kt` | E02 | 字节流、游标、日志与状态解析；不负责调度模型 |
| `LINUX/EnvironmentCapability.kt`、`EnvironmentCapabilityStore.kt` | E03 | 安装与检查事实、rootfs 身份、持久化快照 |
| `LINUX/EnvironmentDoctor.kt` | E04 | 显式检查所选环境及组件，不自动修复 |
| `LINUX/EnvironmentInstallCoordinator.kt`、`EnvironmentInstallRecord.kt` | E05 | 应用级任务、状态与取消；复用执行服务租约 |
| `LINUX/ArtifactTransferRecord.kt` | E06 | 续传元数据；沿用 `VerifiedArtifactDownloader` 校验 |
| `LINUX/ManagedComponentActivation.kt` | E07 | 单组件版本目录、事务、切换和恢复 |
| `LINUX/EnvironmentComponentActions.kt` | E08 | 将检查/修复/更新入口接到已有安装器 |
| `TERM/WorkspaceBinding.kt`、`ArtifactReference.kt`、`UI/state/ProjectArchiveImporter.kt` | E09 | 真实宿主目录、产物引用与工程 ZIP 导入，不迁移用户文件 |
| `TERM/BuildArtifactReport.kt` | E10 | 产物检查结果及导出数据，不新建构建调度器 |
| `LINUX/EnvironmentNetworkDoctor.kt` | E11 | 分阶段网络诊断，不擅改代理和镜像 |
| `LINUX/NativeDependencyProfiles.kt` | E12 | Linux 主机原生扩展依赖，与 Android NDK 区分 |
| `TERM/TerminalLogPolicy.kt`、`TerminalLogStore.kt` | E13 | 日志分段、配额、游标；复用任务停止与记录 |
| `FILES/PatchPreflight.kt`、`PatchApplyReport.kt` | E14 | 多文件预检、提交报告与恢复材料 |
| `TERM/AgentInteractiveTerminal.kt` | E15 | 模型交互会话与接管；复用现有 PTY 组件 |
| `docs/ANDROID_ENVIRONMENT_GUIDE.md`、`docs/verification/android-environment/` | E16/E17 | 用法和实际证据，明确未验收项 |

这些是拟新增的内部文件，执行时若当前基线已出现同职责代码，应直接复用并更新计划，不再建重复抽象。现有 `InstallerShellRunner` 定义在 `AlpineEnvironmentInstaller.kt` 尾部，不要误以为已有同名独立文件。

资源新增至 `app/src/main/res/values/environment_completion.xml`、`values-b+zh+Hans/environment_completion.xml`、`values-b+zh+Hant/environment_completion.xml`；只为实际交付行为添加文案。

## 4. 通用接口与状态合同

### 4.1 环境和组件

拟在 `EnvironmentCapability.kt` 定义：

- `EnvironmentKey(distribution: LinuxDistribution, backend: LinuxExecutionBackend, rootfsPath: String, installationId: String)`：创建任务时冻结。新安装生成独立 ID；旧 rootfs 首次登记生成身份记录，不移动目录。替换/重建后使用新 ID。
- `ComponentInstallState { ABSENT, INSTALLING, INSTALLED, INTERRUPTED }`。
- `ComponentCheckState { NOT_CHECKED, PASSED, FAILED, STALE, UNSUPPORTED }`。
- `ComponentCapability(componentId: String, revision: Int, version: String?, installState: ComponentInstallState, checkState: ComponentCheckState, checkedAt: Long?, reasonCode: String?, checks: List<CapabilityCheck>)`。
- `CapabilityCheck(id: String, passed: Boolean, code: String?, summary: String)`。
- `EnvironmentSnapshot(key: EnvironmentKey, components: List<ComponentCapability>, capturedAt: Long)`。

组件 ID 沿用 `base`、`common_tools`、`python`、`node`、`dsh`、`ssh`、`apk_analysis`、`android_build`、`android_native`；E12 新增 `native_dependencies`。判定使用 key、组件 revision 和安装版本；安装 ID、受管理版本或后端改变即失效。用户自行改文件无法全量自动感知，显示上次检查时间并保留主动检查入口，不承诺实时完整性监测。

### 4.2 安装与操作

- `EnvironmentInstallOperation { INSTALL, REPAIR, UPDATE }`。
- `EnvironmentInstallRequest(key: EnvironmentKey, componentId: String, operation: EnvironmentInstallOperation)`。
- `EnvironmentInstallState { QUEUED, CHECKING, DOWNLOADING, EXTRACTING, CONFIGURING, VERIFYING, ACTIVATING, SUCCEEDED, FAILED, CANCELLED, INTERRUPTED }`。
- `EnvironmentInstallTask(id: String, request: EnvironmentInstallRequest, state: EnvironmentInstallState, progressBytes: Long, totalBytes: Long?, reasonCode: String?, startedAt: Long, updatedAt: Long)`。
- `EnvironmentInstallCoordinator.submit(request): String` 返回任务 ID；`observe(taskId): StateFlow<EnvironmentInstallTask>`；`cancel(taskId): Boolean`；`suspend reconcileInterrupted(): Unit`。

初版同一时间只运行一个受管理安装任务，重复请求同一任务返回已有 ID，不增加复杂并行队列；APT/APK 遇用户在外部终端持锁时返回可重试错误，不删除锁文件、不强杀用户进程。取消仅作用于该任务，不停止无关 Agent 或终端。

### 4.3 输出与工作区

- `OutputCursor(generation: Long, offsetBytes: Long)`、`SessionOutputPage(bytes: ByteArray, next: OutputCursor, lostBefore: Boolean, processExited: Boolean)`。
- `SessionOutputJournal.append(bytes)`、`read(cursor, maxBytes): SessionOutputPage`、`close()`；磁盘写入失败时继续排空、明确日志不完整，不让命令因读管道阻塞。
- `WorkspaceBinding(id: String, environment: String, backend: LinuxExecutionBackend?, identity: String, hostRoot: String, guestRoot: String?, installationId: String?)`。
- `ArtifactReference(binding: WorkspaceBinding, relativePath: String, sizeBytes: Long, sha256: String)`：导出时重新核对文件和访问权，不把外部 URI 伪装成本地路径。

以上类型均为计划接口，不是当前已经存在的生产 API。后续签名变化必须同步所有引用任务。

## 5. 验证方式与提交纪律

执行前读取已有构建说明，先验证开发机通道。当前可用命令形式：

```bash
bash scripts/full-test.sh --tests 'ai.xiaole.app.agent.terminal.RootShellTerminalControllerTest'
bash scripts/proot-gradle.sh --no-daemon -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" -PfullSuite=true :app:compileDebugKotlin :app:lintDebug :app:assembleDebug
```

本文后续“定向测试”均指 `bash scripts/full-test.sh --tests '<全限定类名>'`，多个类添加多个 `--tests`。新测试先验证缺实现或原行为导致失败，再完成实现并通过。低影响的文案与文档变动只做资源/链接/构建检查，不为静态文本编写镜像测试。

注意当前 `proot-gradle.sh` 对仓库位置有硬编码；在 worktree 执行前先核对它实际运行的 checkout，不能在旧主目录跑成功后声称新 worktree 通过。确需适配时只改已确认的路径解析，并记录验证，不重写构建系统。

每任务完成后，检查差异及相关测试；提交时只 `git add` 本任务明确文件，并先检查该文件是否混有其他人的改动。提交格式建议 `fix(terminal): ...` / `feat(environment): ...`。文档阶段不创建产品提交；执行阶段按实际用户要求提交，不自动推送或发布。

## 6. 任务清单

### E00：核对当前基线与实施条件（S，M0）

**Files:** 阅读审计、上述三份基线文档及相关生产文件；创建 `docs/verification/android-environment/README.md`，记录代码版本、环境和验收目录约定。

**Interfaces:** 产出当前基线记录；无生产 API。

- [x] 运行 `git status --short`、`git rev-parse HEAD`，记录相关未提交文件归属；有其他人的文件改动时保留。
- [x] 核查 F01–F14 当前是否仍成立；已实现项目写出对应文件和验证证据，不重复施工。
- [x] 核对 JDK/PRoot 测试通道和 checkout 路径；运行一个现有定向测试，记录真实结果。
- [x] 列出可用的 PRoot/chroot、Android 版本、4 KB/16 KB 页验证条件；未授权设备操作标为未具备。
- [x] 建立任务看板，记录任务 ID、负责人/执行会话、状态、commit、证据和阻碍；初始状态按本次实际完成情况填写，后续只凭验证更新。

**完成门槛:** 后续执行者能分清开发机与小乐用户环境，能找到正确 checkout 和已有用户改动。

### E01：统一 AI 持久会话状态协议（S，M1；F07）

**Files:** 修改 `TERM/RootShellTerminalController.kt`、`TERM/SessionStatusProtocol.kt`；测试 `TEST/agent/terminal/RootShellTerminalControllerTest.kt`，新增 `TEST/agent/terminal/SessionStatusProtocolTest.kt`。

**Interfaces:** 复用 `SessionStatusProtocol.commandLine(marker: String, command: String): String`；现有 terminal open/exec/close 返回字段保持真实语义。

- [x] 添加协议测试 `readDoesNotConsumeStatusCommand`：使用 pipe 和可控独立输入写者，先写命令行再写 `provided-input\n`，断言读到实际输入且 marker/exit code 正确；原分行协议应失败。
- [x] 添加 `multilineCommandPreservesCwdAndExitCode`、`earlyExitReportsClosedSession`、`cancelDoesNotWaitForMarker`；断言目录/变量保持、退出关闭、取消有界。
- [x] 运行两个定向测试类，确认新增用例因当前协议失败，而非测试环境未启动。
- [x] AI 路径改用同一可靠逻辑行协议；核查 `statusCommand` 引用，只在确认不再使用且符合清理范围时移除。
- [x] 重跑定向测试与既有 cancellation 测试，18 项通过并完成差异复核；遵守不自动提交约定，本轮未创建 commit。

**完成门槛:** 修复控制协议被 stdin 消费的问题；尚不宣称模型已具备交互输入功能。

### E02：流式状态解码与有界输出（M，M1；F08）

**Files:** 新增 `TERM/SessionOutputJournal.kt`、`TERM/SessionStatusDecoder.kt`；修改 `TERM/RootShellTerminalController.kt`、`TERM/TerminalOutputSpill.kt`；新增同名测试类到 `TEST/agent/terminal/`。

**Interfaces:** 使用 §4.3 输出类型；`SessionStatusDecoder.feed(bytes: ByteArray)` 和 `finish(): SessionStatusProtocol.Status?`；构造时固定本命令 marker，解析状态独立于预览保留量。

- [x] 添加 `markerSurvivesPreviewLimitAndEveryChunkBoundary`：对 marker 的每一切分点喂入字节，断言相同退出码；中文分片重组一致。
- [x] 添加 `largeOutputDoesNotGrowRetainedMemory`：流式输入 64 MiB，断言内存预览不超过拟定的 256 KiB/流，日志读取有游标且进程正常退出；64 MiB 仅为测试输入，不一次性分配。
- [x] 定向测试先失败，再实现日志顺序写入、增量扫描、读游标和总输出计数，移除每 50 ms 解码整段历史的路径。
- [x] 磁盘日志预算初版每命令 64 MiB；超过预算仍排空管道，结果明确 `output_complete=false` 及原因。后续统一接 E13，不能仅给路径就称完整日志。
- [x] 测试注入 ENOSPC `IOException` 时仍返回退出状态、超时取消和 UTF-8 分片；开发环境以 65 MiB 持久会话实测 64 MiB journal 上限，并记录实际保留字节。

**完成门槛:** 状态标记不会因预览满而消失，输出不会无限增长内存；落盘失败仍能返回准确状态。

### E03：统一组件事实与检查快照（M，M1；F02）

**Files:** 新增 `LINUX/EnvironmentCapability.kt`、`EnvironmentCapabilityStore.kt`；修改 `TERM/TerminalExecutionContext.kt`、`agent/tool/AgentLocalTools.kt`、`agent/plugin/dsh/DshPluginRuntimeFactory.kt`、Alpine/Debian 基础安装成功后的 installationId 轮换；新增 `TEST/agent/terminal/linux/EnvironmentCapabilityStoreTest.kt`，扩展 `TerminalExecutionContextTest.kt`。

**Interfaces:** §4.1 类型；`EnvironmentCapabilityStore.read(key): EnvironmentSnapshot`、`write(snapshot): Unit`、`invalidate(key, componentId, reasonCode): Unit`。检查记录置于 App 私有 `filesDir/environment-state`，原子写；不依赖 App UID 遍历 Root rootfs。

- [x] 测试旧 marker 读取映射为 `INSTALLED + NOT_CHECKED`，不能生成不存在的版本/检查时间。
- [x] 测试相同发行版的 PRoot/chroot 与不同 installationId 不共享快照；显式轮换后新 key 无旧状态、旧记录仍保留；doctor 会将检查结果更新为当前组件 revision。
- [x] 定向测试先失败，再实现原子记录及旧安装登记；Alpine/Debian 基础 rootfs 安装成功时轮换 installationId，旧 rootfs 首次登记不移动文件；损坏身份记录会生成新身份，旧能力不会串用。
- [x] 将模型能力快照改为安装和检查两部分，保留 `environment=android/linux`；不把所有命令探测塞进每轮提示。
- [x] 测试记录损坏返回“未检查/原因码”，不能宣称已通过；运行上下文测试后提交。

**完成门槛:** 页面和 AI 可复用同一份事实；受管理重建后旧检查不会误用。

### E04：环境 doctor 与组件运行检查（M，M1；F02/F12）

**Files:** 新增 `LINUX/EnvironmentDoctor.kt`；修改 `UI/screens/terminal/LinuxEnvironmentScreen.kt`、`MODEL/AgentPromptBuilder.kt`；新增 `TEST/agent/terminal/linux/EnvironmentDoctorTest.kt`，三语资源。

**Interfaces:** `suspend EnvironmentDoctor.check(key: EnvironmentKey, componentIds: Set<String>): EnvironmentSnapshot`；执行器固定 key、后端和身份。输出使用 E03 类型。

- [x] 定义并测试检查表：base 实际启动 shell；common_tools 检查 CLI；Python 检查 uv/Python/import；Node 检查 node/npm；SSH 检查版本与配置语法，不监听网络；分析检查 Java/JADX/Apktool。仅持久化经过白名单清洗的版本摘要与原因码，不保存原始命令输出。
- [x] 单项启动预算 10 秒、总检查预算 120 秒作为首版工程默认；超时和 Root 撤权输出对应原因码，不自动换后端。
- [x] 定向测试先失败，再通过显式 rootfs/backend/identity 调用现有 `InstallerShellRunner`；10 秒单项/120 秒总预算可测，Root 撤权不切换 PRoot；检查运行在 IO dispatcher，无 UI 主线程阻塞或宿主 guest 路径探测。
- [x] 提供主动“检查”，显示实际版本和上次时间；安装/修复后调用同一检查器。基础工具检查不等同完整 Android 构建验收。
- [x] 验证 CLI 缺失时显式检查变 `FAILED`，普通能力快照读取不启动进程；设置页主动“检查”，安装完成调用同一检查器，三语资源编译通过。按仓库规则不自动创建提交。

**完成门槛:** 可区分“安装记录存在”和“当前检查通过”，失败原因可用于后续修复。

### E05：应用级安装任务宿主（L，M2；F03）

**Files:** 新增 `LINUX/EnvironmentInstallCoordinator.kt`、`EnvironmentInstallRecord.kt`；修改 `UI/screens/terminal/LinuxEnvironmentScreen.kt`、`agent/runtime/AgentExecutionService.kt`（仅必要租约接线）；按需修改 `LINUX/AlpineEnvironmentInstaller.kt`、`DebianEnvironmentInstaller.kt`、`LinuxPackageProfiles.kt`、`LinuxApkAnalysisInstaller.kt`；新增 coordinator 测试。

**Interfaces:** §4.2；`EnvironmentInstallCoordinator` 由 applicationContext 持有，使用应用级 SupervisorJob；现有安装器接受提交时固定的 `EnvironmentKey`，不能执行期间重读当前选择。

- [x] 测试离页观察 scope 取消不影响任务，通知停止只取消所属安装；无关协程保持运行且只释放一个安装租约。
- [x] 测试 Root/后端切换、前台服务启动拒绝、重复点击、另一个包管理器持锁；未取得执行租约不能开始下载和修改环境。
- [x] 测试进程重建后持久非终态转 `INTERRUPTED`，不请求租约、不自动重放；E07 尚未实现前不对中断中 activation 自动恢复，后续由 E07 接事务对账。
- [x] 先运行失败测试，再实现 TerminalRuntime 应用级 `SupervisorJob` coordinator、原子记录、租约取得/释放；阶段变化立即落盘、字节进度节流。
- [x] 页面只订阅 `StateFlow` 任务并调用 submit/cancel；PRoot/chroot 同一模型；每个 task 固定 key/rootfs，已把 rootfs override 接入 Alpine/Debian/profile/APK 安装器，基础安装不再覆盖全局 backend 选择。
- [x] 运行 coordinator、执行服务及现有安装测试；记录离页行为真机待测项后提交。

**完成门槛:** 页面生命周期不再决定安装存亡；服务停止/进程死亡仍按 Android 真实限制准确中断。

### E06：可校验的下载续传（M，M2；F04）

**Files:** 修改 `LINUX/VerifiedArtifactDownloader.kt`；新增 `LINUX/ArtifactTransferRecord.kt`、`TEST/agent/terminal/linux/VerifiedArtifactDownloaderTest.kt`。测试 HTTP 服务优先复用项目现有依赖；无可用 mock server 时使用本地测试服务，不增加产品网络框架。

**Interfaces:** 保持 `download(artifact, target, onProgress): Boolean` 调用形态；内部 partial 记录绑定 id/version/url/size/sha256/ETag 或 Last-Modified。只有完整验证后 target 才可见。

- [x] HTTP 用例覆盖正确 206/Content-Range、200 重置、416 重新校验/重下、区间总长不符及 ETag 变化；不同源 partial 不拼接。
- [x] 测试取消触发 `Call.cancel()` 并保留绑定 partial；显式丢弃只删所选 partial/sidecar；镜像切换重新下载。支持强 ETag 或 Last-Modified；没有 validator 不续传。
- [x] 先失败再实现 Range/If-Range 和原子元数据；无可靠验证器时从头下载；最终仍验证固定大小与 SHA-256。
- [x] 增加已知可用空间预检（剩余下载量 + 16 MiB 暂存余量），未知空间继续尝试；取消中断读循环且调用 `Call.cancel()`；总调用预算按制品大小估算并限制为 10–90 分钟，不无限挂起。
- [x] 运行续传/恢复/取消及既有 Alpine/Debian/APK/rootless 安装器测试；无新下载验证器的老调用保持完整 SHA-256 检查，未创建提交。

**完成门槛:** 大包可恢复且不混包；没有通过摘要的 partial 永远不是已安装制品。

### E07：受管理组件的激活与失败恢复（L，M2；F05）

**Files:** 新增 `LINUX/ManagedComponentActivation.kt`；修改 `LINUX/PinnedLinuxToolInstaller.kt`、`LinuxPackageProfiles.kt`、`LinuxApkAnalysisInstaller.kt`；B02 的 `AndroidToolchainInstaller.kt` 复用相同激活约定；新增激活测试。

**Interfaces:** `suspend activate(key: EnvironmentKey, componentId: String, versionDir: String, verify: suspend (String) -> Boolean): ActivationResult`；`suspend recover(key, componentId): ActivationResult`。`ActivationResult(success: Boolean, activeVersion: String?, reasonCode: String?)`。

- [ ] 测试各中断点：staging 完成前、预检失败、current 切换前后、检查记录写入前后；恢复只完成已验证事务或回到上一可用版本。
- [ ] 先失败再实现 `STAGED → VERIFIED → ACTIVATING → COMMITTED` 日志及同文件系统 current 切换；不允许删除活动版本后才准备新版本。
- [ ] Node/uv 受管理二进制使用不可变版本目录；npm 全局工具、uv 管理 Python 等用户可变目录单独保留，不承诺这些目录的自动事务回滚。
- [ ] 已有单版本布局登记为既有安装，用户主动升级时切入新结构；不批量迁移 rootfs，不主动删除旧目录。
- [ ] staging 清理严格限定任务目录，运行中的构建固定 resolved 工具版本；受引用版本不能被删除。运行各安装器测试后提交。

**完成门槛:** 修改某组件失败不破坏已有可用版本；系统包依赖由包管理器恢复，不能宣称 apt 整个 rootfs 可原子回滚。

### E08：组件检查、修复、更新及容量入口（M，M2；F05）

**Files:** 新增 `LINUX/EnvironmentComponentActions.kt`；修改 `UI/screens/terminal/LinuxEnvironmentScreen.kt`、`LinuxEnvironmentSections.kt`、E03/E05 状态接线与三语资源；新增 actions 测试。

**Interfaces:** `availableActions(snapshot, componentId): Set<EnvironmentComponentAction>`，枚举 `INSTALL, CHECK, REPAIR, UPDATE, CANCEL`；操作提交到 E05，CHECK 调用 E04。明确目录大小估算返回 `StorageEstimate(downloadBytes: Long, additionalBytes: Long?, measuredAt: Long)`。

- [ ] 测试有旧 marker 时能 CHECK/REPAIR，新清单版本能 UPDATE，运行任务只能查看/取消，依赖不满足不能直接启动。
- [ ] 先失败再接线实际版本、前台任务进度、依赖、许可、下载体积和空间估算；解包上限不是实际体积估算，无精确依据时显示未知及实测剩余空间。
- [ ] 修复只处理所选组件；系统包管理器执行已有恢复流程，不删除锁，不重装整个 rootfs，不覆盖用户自定义镜像。
- [ ] 组件成功后先 E04 检查再写 PASSED；失败可重试，页面返回能重新接上任务。
- [ ] 运行 actions 和状态测试、资源与编译检查；文案标明预发布/不支持环境；提交。

**完成门槛:** 已安装不是操作死角；用户能知道失败在哪、可做什么、需要多少空间。

### E09：工作区绑定与 chroot 产物导出（M，M3；F06）

**Files:** 新增 `TERM/WorkspaceBinding.kt`、`ArtifactReference.kt`、`UI/state/ProjectArchiveImporter.kt`；修改 `UI/state/WorkspaceFileStore.kt`、`UI/screens/terminal/WorkspaceScreen.kt`、`UI/navigation/AppRoute.kt`、`UI/app/AgentAppRoot.kt`；扩展 `WorkspaceFileStoreTest.kt`，新增 WorkspaceBinding 与 ProjectArchiveImporter 测试。

**Interfaces:** §4.3；`WorkspaceFileStore(context, binding: WorkspaceBinding, backendFor)`；`suspend exportArtifact(reference: ArtifactReference, destination: Uri): Unit`；`suspend ProjectArchiveImporter.importZip(source: Uri, projectName: String, binding: WorkspaceBinding): ProjectImportResult`，结果包含成功后的相对工程路径或失败原因码。旧工作区入口默认构造私有 binding，已有用户路径不变。

- [ ] 测试 App 私有工作区与 `/data/local/tmp/xiaole` chroot 工作区互不混用；Root 文件通过对应后端读取，不能按 App UID 直接访问假定可读。
- [ ] 测试产物路径含中文/空格/引号、链接指向根外、文件生成后变化、导出中撤权；越界或内容变化失败，不能导出另一文件。
- [ ] 补工程 ZIP 导入：流式复制到任务 staging，展开预算首版 2 GiB/100,000 项，拒绝越界、重复归档路径和未支持链接；允许 ZIP 中 wrapper 执行位并在需要时明确恢复。导入最终目录必须不存在，取消/失败只清理该次 staging，不覆盖同名工程。现有多文件导入保留；用户可通过 Git clone 直接建立工程，不要求新增 Git 图形界面。
- [ ] 先失败再实现 binding 注入和合法路径解析，导出重新计算/核对摘要；实际产物较大时流式读写。
- [ ] 工作区页面增加现有项目/后端选择或入口绑定，名称解释用户能理解的来源；不显示临时工程实现细节。
- [ ] 运行工作区测试和导航往返；记录两后端导出真机用例并提交。

**完成门槛:** chroot `/workspace` 的 APK 能从绑定入口导出；切换后端不会偷偷移动用户文件。

### E10：构建结果与产物校验接线（M，M3；F01/F06）

**Files:** 新增 `TERM/BuildArtifactReport.kt`；修改 B03 CLI `app/src/main/assets/android-toolchain/xiaole-android.py`、现有任务结果 UI、`MODEL/AgentPromptBuilder.kt`；新增 `TEST/agent/terminal/BuildArtifactReportTest.kt`，扩展 `scripts/tests/test_android_toolchain.py`。

**Interfaces:** `BuildArtifactReport(jobId: String, outcome: String, artifacts: List<VerifiedBuildArtifact>, reasonCode: String?)`；`VerifiedBuildArtifact(reference: ArtifactReference, kind: String, targetAbis: List<String>, signatureVerified: Boolean, alignmentVerified: Boolean)`。CLI 以 `--report-json PATH` 写实际报告，终端退出码继续保持构建进程状态；报告路径不自动改变工程输出目录。

- [ ] 测试构建失败但磁盘存在旧 APK、签名失败、多个变体/拆分 APK、用户指定不同输出位置；不能扫描到旧文件就报告本次成功。
- [ ] B03/B04 明确本次选定任务和实际产物来源；新产物检查 Manifest/DEX/资源、JNI ABI、大小、SHA-256、对齐和验签状态；未检查项不得默认为 true。
- [ ] 先失败再接 E09 引用和导出动作；验签失败保留诊断，不展示“可安装成功”结论。
- [ ] APK 导出使用已有系统流程；不自动执行 adb/root 安装。AAB 若未实现专门验证，仅按真实文件导出，不承诺 bundletool 安装能力。
- [ ] 运行 Kotlin 与 Python 定向测试，用 B06 真实样例报告交叉验证后提交。

**完成门槛:** 构建状态、检查状态和导出产物一一对应，旧 APK 不会冒充新构建结果。

### E11：环境网络诊断（M，M4；F12）

**Files:** 新增 `LINUX/EnvironmentNetworkDoctor.kt`；修改 E04/环境页诊断入口；新增同名测试类与三语资源。

**Interfaces:** `suspend diagnose(key: EnvironmentKey, targets: List<NetworkDiagnosticTarget>): List<CapabilityCheck>`；`NetworkDiagnosticTarget(id: String, url: String, client: String)`，client 为 `app_http/linux_curl/java/apt/git/npm/uv` 中实际支持项。

- [ ] 测试 DNS、TLS、连接超时、HTTP 错误、重定向、需要认证、离线、Android 局域网访问权限分别返回可区分结果；错误摘要不含口令和令牌。
- [ ] 定向测试先失败，再实现用户主动诊断，单目标 10 秒、整批 60 秒默认预算；只检查当前任务需要的目标，不批量访问所有仓库。
- [ ] 诊断中记录实际客户端配置来源；App 的 HTTP 设置不推断为 Java/Git/npm 已继承，只有已有启用配置才传递。
- [ ] DNS 修复或镜像修改仅作为明确动作建议；不关闭 TLS/签名校验，不擅自写用户源配置。
- [ ] 用本地可控网络故障测试及实际只读联网结果核对；完成提交。

**完成门槛:** 用户能区分“下载器能联网”和“Gradle/APT 实际可联网”，并看到具体失败阶段。

### E12：Linux 工程原生依赖组件（M，M4；F13）

**Files:** 新增 `LINUX/NativeDependencyProfiles.kt`；修改 `LINUX/LinuxPackageProfiles.kt`、`UI/screens/terminal/LinuxEnvironmentScreen.kt`、E04 检查表；新增依赖 profile 测试及最小源码样例 `scripts/fixtures/environment-native/`。

**Interfaces:** 新增 `LinuxPackageProfiles.NATIVE_DEPENDENCIES`，id 为 `native_dependencies`，复用现有 `LinuxPackageProfile`；不把它命名为 Android NDK。

- [ ] Debian 首轮包清单：`build-essential pkg-config cmake ninja-build python3 python3-dev`；仅按需安装。Python 扩展样例使用该发行版 Python，不能用不匹配的 Python-dev 头文件编译 uv 的另一个 Python 版本。
- [ ] Alpine 首轮明确为不支持该受管理组件；保留用户自行 apk 安装能力，后续独立验收再扩展，不把 Debian 包名套给 Alpine。
- [ ] 定向测试缺发行版支持/依赖返回准确状态，先失败再实现清单与检查；不替换已有 `/usr/local/bin/python`、Node 或 NDK 路径。
- [ ] 用本地 C/C++ 可执行程序、发行版 Python 的最小 C 扩展、当前支持 Node 的本地 addon 验证；Node addon 使用锁版本头文件和固定依赖，不要求先安装 node-gyp 全局最新版。
- [ ] 记录 Linux 主机工具与 Android 交叉编译器的各自用途，实际版本进入状态；完成测试/样例后提交。

**完成门槛:** 原生扩展有真实构建证据；不宣称任意 pip/npm 包都可编译。

### E13：日志容量、分段读取与任务对账（L，M4；F10）

**Files:** 新增 `TERM/TerminalLogPolicy.kt`、`TerminalLogStore.kt`；修改 `TERM/DetachedTaskSupervisor.kt`、`DetachedTask.kt`、`BackgroundTerminalJobs.kt`，接入 E02；新增日志测试并扩展后台任务测试。

**Interfaces:** `TerminalLogPolicy(segmentBytes: Long, retainedSegments: Int, totalBudgetBytes: Long)`；`TerminalLogStore.read(taskId, cursor, maxBytes): SessionOutputPage`。拟定默认分段 16 MiB、每任务保留 4 段、总预算 512 MiB；可调范围分别为 1–64 MiB、1–16 段、64–2048 MiB，要求单任务保留量不超过总预算。降低配额只淘汰允许清理的已退出日志；运行中任务不足预算则拒绝本次配置并说明原因。

- [ ] 测试活跃日志超过 64 MiB、游标跨段、旧段淘汰、读取时轮换、空间不足、进程重建、Root 暂不可用；明确 `lostBefore` 和日志完整性。
- [ ] 不用简单 rename 正在被子进程打开的文件冒充轮换。实现持续排空输出的写入宿主；Root 长驻服务如需独立日志中继，先做生命周期可行性验证并记录，无可用中继则准确标明该路径尚未覆盖。
- [ ] 定向测试先失败，再接应用普通任务日志；Root detached 服务需保持此前“不随 Agent run 回收”的语义，不能改为静默随页面退出。
- [ ] 预算不能满足时，拒绝新的日志任务或按已披露策略停止/降级并记录原因；不删除仍被使用文件、不悄悄吞掉构建日志。
- [ ] 回归任务完成通知一次、停止、超时、App 重建认领和历史淘汰；开发测试不能替代 Root 服务真机验收，完成部分分别记录并提交。

**完成门槛:** 实际支持的任务路径具备容量管理，未覆盖路径明确；不因引入轮换改变进程生命周期。

### E14：工程写入策略和多文件补丁预检（M，M4；F11）

**Files:** 新增 `FILES/PatchPreflight.kt`、`PatchApplyReport.kt`；修改 `FILES/AgentPatchApplier.kt`、`ShellFileToolBackend.kt`、`FileToolBackend.kt`，必要时更新文件工具 schema；扩展文件/补丁测试。

**Interfaces:** `PatchPreflight.prepare(patch, backend): PreparedPatch`；`PreparedPatch` 固定路径、原 revision/hash、操作顺序及拟写内容；`PatchApplyReport(completedPaths: List<String>, failedPath: String?, reasonCode: String?, recoveryPaths: List<String>)`。失败返回 `partial_applied` 和已完成项。

- [ ] 测试后项上下文不匹配时所有文件保持原样；预检与提交间发生冲突时停止并报告已完成项；连续修改同文件按补丁中的虚拟结果验证。
- [ ] 测试 Move 与后续操作、符号链接变化、跨目录、执行位、Root 配置标签；不能把多文件提交描述为全局原子事务。
- [ ] 定向测试先失败，再实现全量解析/匹配预检和提交报告；恢复材料保存到受限任务目录，不能写入模型提示的敏感文件正文。
- [ ] 普通项目文件可明确选择原子替换；需保留原 inode/属主/SELinux 标签的系统文件保持原位写并准确返回 `atomic=false`。无法保留必要元数据时失败，不自动降级。
- [ ] 提供逐文件恢复材料及冲突说明，不自动 git reset/checkout 用户工程；运行 Local/Shell/patch 集成测试后提交。

**完成门槛:** 失败时能知道哪些文件变了，能安全处理恢复；普通工程写入更可靠，系统文件语义不被破坏。

### E15：模型可用的交互 PTY 与用户接管（L，M4；F09）

**Files:** 新增 `TERM/AgentInteractiveTerminal.kt`；修改 `TERM/ConsoleSessionController.kt`、`MODEL/catalog/AgentTerminalToolCatalog.kt`、`agent/tool/AgentLocalTools.kt`、`agent/tool/AgentToolRequirements.kt`、`agent/runtime/decision/RuntimeToolDecisionPolicy.kt`、`agent/subagent/SubagentProfile.kt`、`MODEL/format/AgentTraceFormatter.kt`、`agent/overlay/AgentOverlayText.kt`、现有终端 UI 状态和 `MODEL/AgentPromptBuilder.kt`；新增交互控制器、schema 与能力/决策策略测试。

**Interfaces:** 使用独立工具 `terminal_interactive`，action 为 `open/read/write/signal/resize/close`；open 返回 session_id，read 使用 E02 游标；`signal` 首轮仅 `INT/EOF`。归属状态 `AGENT/USER/CLOSED`，用户接管后拒绝 Agent write/signal。

- [ ] 测试 REPL 回显、等待输入时继续读取、Ctrl-C 后 shell 继续、EOF、resize、UTF-8 粘贴和输出游标；已有 exec/job/daemon 合同不变。
- [ ] 测试两会话隔离、用户接管时并发写被拒绝、Root 撤权、run 结束时默认关闭 Agent 会话；显式交给用户后由用户终端生命周期持有，交接失败不丢失归属。
- [ ] 将新工具接入现有终端开关、能力要求、动作决策和日志展示；验证终端关闭时不向模型公开且执行被拒绝，既有自治策略仍覆盖实际命令和写入行为。子代理仅按已配置能力获得可用工具，不因工具集合扩大而自动获得持久用户会话。
- [ ] 定向测试先失败，再复用现有 PTY native、write/resize 和进程所有权；不另建原生 PTY 实现，不默认接管用户已有终端。
- [ ] 敏感输入通过用户终端完成并暂停模型访问该交互通道；不记录键入内容到模型工具参数或诊断日志。无法保证隔离时提示用户在自己会话完成，不提供虚假隐藏密码功能。
- [ ] 控制台屏幕快照如未实现，明确首轮只支持字节流交互 CLI；不能仅解析 ANSI 文本就承诺任意全屏 TUI 可操作。
- [ ] 运行交互/控制台/schema 测试，用 Python REPL 和本地交互脚本真机验证，提交。

**完成门槛:** AI 能继续读写受管交互会话，用户能可靠接管，归属与生命周期可见。

### E16：全链验证和故障注入（L，M5；全部 F）

**Files:** 新增 `docs/verification/android-environment/acceptance-matrix.md`、实际样例和证据索引；复用 B06 `scripts/verify-android-toolchain.py` 及相应测试，不另写第二套构建验证器。

**Interfaces:** 每条证据包含版本/commit、App 包版本、后端、安装 ID、设备/页大小、命令、exit code、检查结果、产物摘要、缺测原因；日志去除签名口令、令牌和用户私有内容。

- [ ] 执行第 8 节矩阵；模拟下载错误/取消/进程中断/磁盘不足和文件冲突，明确故障注入发生在哪个任务及阶段。
- [ ] 从干净小乐 PRoot 环境完成 B06，禁止借用 AntiGem/Termux 的私有二进制、软链或 SDK；另做已有用户环境升级回归。
- [ ] 在已有明确授权的 Root 测试条件下验证 chroot、后台服务和产物导出；没有授权/设备就记录缺测并继续其他可执行检查。
- [ ] 分别验证 4 KB/16 KB 主机工具启动、C/C++ 编译和目标库对齐；主机页支持与 APK 中 `.so` 对齐是两个检查。
- [ ] 运行受影响单元测试及 `compileDebugKotlin/lintDebug/assembleDebug`；无新变化不反复重跑已通过的相同检查。
- [ ] 全量测试按本轮风险与已知环境问题执行，失败先定位；外部/其他改动失败保留证据，不回退用户工作，不标为通过。

**完成门槛:** 每个完成声明都有本次证据；缺测及阻碍准确列出，不借用开发机结果填充。

### E17：文档、清理与交付记录（S/M，M5；F14）

**Files:** 更新 `docs/TECHNICAL.md`、`docs/AGENT_RUNTIME.md`、`docs/ROOTLESS_SUPPORT.md`、`docs/THIRD_PARTY_NOTICES.md`、`docs/ANDROID_BUILD_TOOLCHAIN.md`、本计划；新增 `docs/ANDROID_ENVIRONMENT_GUIDE.md`。

**Interfaces:** 无新增产品 API；产出用户用法、精确版本、已验证范围、升级/修复路径和最终证据索引。

- [ ] 逐项对照 E00–E16/B01–B06，勾选实际完成步骤，阶段性实现、缺测和受阻分别记录。
- [ ] 更新旧 Root-only、旧 daemon 接口、固定版本却称最新版、无条件回编译不支持等已失效描述；构建功能尚未完成时保留准确限制。
- [ ] 按第 9 节清单处理已获批准的替换，其他废弃候选先列出；不删除旧用户数据路径、迁移合同、许可证或用户缓存。
- [ ] 检查新增生产代码与本次改动引用，清理本次引入的未用代码、重复逻辑及过期注释；全仓库只读扫描结果注明范围，不冒充全仓库都已清干净。
- [ ] 链接/资源/差异检查，核对每条用户承诺有验收依据；提交时仅包含本任务文件，按用户要求交付 APK/PR，不自动发布。

**完成门槛:** 用户按文档能完成安装、检查、构建、签名与导出；实施状态与真实产品一致。

## 7. 既有构建专项 B01–B06 的接入要求

以下各项直接执行原专项对应 Task，不重复创建清单、安装器或 CLI。仅列出与总计划的接缝及验收增量。

| 总任务 | 原专项 | 文件与产出 | 接入要求 |
| --- | --- | --- | --- |
| B01 | Task 1 | `AndroidToolchainManifest.kt`、制品验证脚本、来源/摘要/版本 | E00 后可推进；验证 NDK 候选、AAPT2 实际链接方式和页大小；无可运行制品准确受阻 |
| B02 | Task 2 | `AndroidToolchainArchive.kt`、`AndroidToolchainInstaller.kt` | 使用 E05 任务宿主、E06 下载和 E07 激活约定；不建第二套长任务状态 |
| B03 | Task 3 | `xiaole-android.py`、`gradle.init.gradle`、Compose/JNI/ndk-build 样例 | 一次调用固定工具目录；用既有 terminal_job 跑长构建；不改工程 Wrapper/NDK 声明 |
| B04 | Task 4 | Apktool wrapper、签名/验签、debug keystore | 能力检查成功才启用回编译；debug 密钥跨构建稳定；正式密钥用户自有，输入不入日志 |
| B05 | Task 5 | `AndroidToolchainSection.kt`、模型事实与三语文案 | 构建状态映射 E03，操作映射 E08，结果和导出映射 E09/E10 |
| B06 | Task 6 | 真实用户环境构建、验证证据、文档 | 使用 E16 同一验收矩阵，Java/native/4KB/16KB/PRoot/chroot 分别记状态 |

- [ ] B01 制品可行性和固定清单完成。
- [ ] B02 安装、取消、激活及恢复验证完成。
- [ ] B03 Java/Kotlin/Compose 与 JNI/CMake、ndk-build 真实构建完成。
- [ ] B04 自有 APK 资源修改→回编译→对齐→签名→验签完成。
- [ ] B05 UI/模型/任务/导出接线完成。
- [ ] B06 独立用户环境、版本与设备范围验收完成。

签名顺序沿用已确认设计：未签名 APK → zipalign → 签名 → apksigner verify；签名后不再修改 APK 字节。NDK 不支持工程声明版本时诊断失败，不把 r31 伪装成 r30。

## 8. 验收矩阵与发布门槛

初始状态全部为“未执行”。执行时补证据链接，不按代码存在自动填写“通过”。

| ID | 场景 | 成功条件 | 对应任务 | 初始状态 |
| --- | --- | --- | --- | --- |
| A01 | 新安装、无 Root、Debian PRoot | 独立安装及检查，不依赖其他 App 私有目录 | E03–E08/B02 | 未执行 |
| A02 | 已有 PRoot 环境 | 原工程保留，旧 marker 不冒充新检查 | E03/E07/E08 | 未执行 |
| A03 | Root chroot | 独立环境可用，执行/导出均走对应身份和路径 | E05/E09/B06 | 未执行 |
| A04 | 页面返回、转后台、旋转屏幕 | 安装继续由宿主持有，重新进入恢复进度 | E05 | 未执行 |
| A05 | 通知停止、下载取消、安装取消 | 仅对应任务停止，旧版本保留，无虚假 ready | E05–E08 | 未执行 |
| A06 | App 进程死亡/强停/重启 | 中断有记录、不自动重放，激活事务可对账 | E05/E07/E13 | 未执行 |
| A07 | Range/ETag/镜像变化 | 正确续传或重下，摘要错误不激活 | E06 | 未执行 |
| A08 | 磁盘不足、包管理器占用 | 可解释错误，不删锁、不破坏原环境 | E05–E08/E13 | 未执行 |
| A09 | `read`、多行、提前 exit、超时取消 | 状态标记准确、会话关闭与退出码正确 | E01 | 未执行 |
| A10 | 64 MiB 输出、中文分片、日志写失败 | 预览内存有界、退出仍准确、丢失明确 | E02/E13 | 未执行 |
| A11 | Java/Kotlin/Compose APK | Manifest、DEX、资源、签名检查通过 | B03/B04/E10 | 未执行 |
| A12 | JNI/CMake 与 ndk-build | 本次源码生成正确 ABI/API 的 `.so` 并打入 APK | B03/B06 | 未执行 |
| A13 | APK 修改回编译 | 修改后的资源在验签通过的最终 APK 中 | B04 | 未执行 |
| A14 | 不支持的版本和 x86 插件 | 明确失败，不静默下载或冒充 ARM64 工具 | B01/B03 | 未执行 |
| A15 | 4 KB / 16 KB 页 | 主机工具启动与 C/C++ 分别验证 | B01/B06/E16 | 未执行 |
| A16 | chroot/PRoot 产物导出 | 导出与本次报告摘要一致，撤权/变更准确失败 | E09/E10 | 未执行 |
| A17 | 长驻日志轮换与认领 | 容量受控、游标感知丢失、进程生命周期保留 | E13 | 未执行 |
| A18 | 多文件补丁冲突 | 预检失败零写入，提交失败报告已完成项 | E14 | 未执行 |
| A19 | 交互会话和用户接管 | 输入/信号/归属隔离，敏感输入无模型访问 | E15 | 未执行 |
| A20 | 网络/原生扩展 | 诊断阶段准确，样例扩展真正编译运行 | E11/E12 | 未执行 |
| A21 | 工程 ZIP 导入、同名工程、取消 | 安全展开、执行位正确，不覆盖用户工程，失败可重试 | E09 | 未执行 |

可以发布已验收的阶段性能力，但页面和说明必须按支持范围陈述。完整交付要求核心 A01、A03、A09–A16、A21 的适用项与所有 B 任务完成；未测试的页大小/后端不能进入已支持列表。M4 功能若列入本轮版本承诺，也必须完成对应验收，不能以“后续优化”遮盖。

## 9. 清理、失败恢复与阻碍处理

### 清理候选

| 候选 | 处理时点 | 边界 |
| --- | --- | --- |
| Apktool 无条件 build 拦截 | B04 | 构建可用才替换，并升级安装 revision |
| AI/用户终端重复状态写法 | E01 | 核查引用后统一，不为旧错误路径保留双实现 |
| uv/Node 先删旧目录的激活逻辑 | E07 | 新事务生效后替换，不删除用户工具与工程 |
| marker 即就绪、固定版本称最新版 | E03/E04/E08 | 改为真实版本和检查状态 |
| 页面持有安装执行 Job | E05 | 页面保留订阅，任务归属只保留一处 |
| 旧 Root-only/daemon 文档 | E17 | 当前基线为准，保留真实旧数据恢复路径 |

对构建专项已批准的清理不重复申请；新增清理依用户既有规则先列出、后按授权执行。当前文档没有执行任何删除。

### 失败恢复原则

- 下载失败：保留合法 partial 和诊断；确认制品变化或用户明确丢弃时才清理对应 partial。
- 激活失败：依据事务记录恢复原 current；不删除根环境，不影响其他组件。
- APT/APK 配置失败：使用包管理器自身修复语义；不可把系统包目录回滚描述成文件夹切换。
- 构建失败：保留工程输出和日志，报告退出码；旧 APK 不标成新产物。
- 修改失败：报告已提交路径与恢复材料，不自动回退用户其他改动。
- Root/权限丢失：中断当前需要该身份的动作，保留数据和记录；不自动提权或切换已有任务后端。

### 阻碍记录模板

每项写：`任务 ID / 具体失败 / 最小复现 / 已确认根因 / 影响范围 / 可继续的任务 / 所需条件 / 证据路径`。

例如官方 NDK 候选在 16 KB 页无法启动，应继续验证 4 KB 与其他独立组件、追踪或构建可溯源修复制品；16 KB 支持保持受阻。不能修改工程 NDK 声明、跳过 JNI 样例或只检查目录存在来消除阻碍。

## 10. 进度记录、交接与自检

每个任务更新一行：

| 任务 | 状态 | 本次完成 | 测试/证据 | commit | 阻碍/下一步 |
| --- | --- | --- | --- | --- | --- |
| E00–E17/B01–B06 | 未开始 | 尚未按本计划实施 | 无本计划实施证据 | — | 执行时拆为逐任务记录 |

状态限定为“未开始、进行中、已实现待验证、通过、受阻”；只有验证通过才勾完成。工作交接必须附当前 checkout、修改归属、已通过命令和未通过项，不重新按旧历史方案开工。

本次文档自检映射：

| 审计项 | 对应任务 |
| --- | --- |
| F01 构建链 | B01–B06、E10/E16 |
| F02 状态 | E03/E04/E08 |
| F03 安装生命周期 | E05 |
| F04 下载 | E06 |
| F05 激活/修复 | E07/E08 |
| F06 工作区出口 | E09/E10 |
| F07 协议 | E01 |
| F08 输出 | E02 |
| F09 AI 交互 | E15 |
| F10 日志 | E13 |
| F11 文件修改 | E14 |
| F12 网络 | E04/E11 |
| F13 工程依赖 | E12 |
| F14 文档 | E17 |

执行顺序、接口生产者/消费者、五项 Review Focus 和对应验收均已列明。本文中的空间/输出/检查预算是首版工程建议，实施时可凭测量调整并同步测试与文档；已确认的平台、构建范围、权限边界及用户数据规则不能作为普通实现细节自行更改。

# Android 与 Linux 环境验证与进度记录

2026-12-13 · 开发机 4 KB 页 Ubuntu PRoot 已完成自有样例的 Java → DEX、Compose、CMake 与 ndk-build 编译、修改资源、回编译和验签。真实 CMake 报告经 Robolectric 导出后，副本摘要、签名和对齐均通过。见[首轮构建记录](runs/20261213T162200+0800-B03-B04/dev-ubuntu-proot/4k/result.md)和[报告与导出复测](runs/20261213T165200+0800-E09-E10/dev-ubuntu-proot/4k/result.md)。小乐应用内 A01–A21 仍待验收，尤其缺少独立 Debian 安装、chroot 和 16 KB 页设备结果。

[环境审计](../../ANDROID_ENVIRONMENT_COMPLETENESS_AUDIT.md) · [总计划与验收矩阵](../../superpowers/plans/2026-12-12-android-environment-completion.md) · [构建设计](../../superpowers/specs/2026-12-12-android-local-build-toolchain-design.md) · [构建专项 Task 1–6](../../superpowers/plans/2026-12-12-android-local-build-toolchain.md)

## E00 基线

| 核对项 | 2026-12-13 的结果 |
| --- | --- |
| 分支与 HEAD | `fix/ui-full-audit-20261212` · `c59e5ee3ab7914514e79e0fa98c845b1791defb4` |
| 实际 checkout | `/data/user/0/ai.antigem/files/home/xiaole-ai`。`git rev-parse --show-toplevel` 与 [proot-gradle.sh](../../../scripts/proot-gradle.sh#L55) 的 `-w` 指向同一目录。脚本还固定了此处的 `app/build/proot-sqlite`，换工作树时需重新核对两处。 |
| 写入本文件前 | `git status --short` 显示 87 项已修改、55 项未跟踪，含合并显示的目录。工作区已有 UI、记忆系统、测试、依赖配置、附件及文档改动。`agent/terminal` 生产和测试目录、`scripts/` 均无待提交改动。本次仅新增本记录，测试使用含已有改动的工作区。 |
| 交接范围 | 环境审计和总计划均为本地未跟踪文件，仅检出上述 HEAD 时会缺少这两份文档。构建设计和构建专项已在 HEAD 中。 |
| 开发机 | 通过 `getprop` 读取 Android 17、API 37、`arm64-v8a`。`os.sysconf('SC_PAGE_SIZE')` 返回 4096 字节。 |
| 构建配置 | [Gradle Wrapper](../../../gradle/wrapper/gradle-wrapper.properties) 9.9.2，[版本目录](../../../gradle/libs.versions.toml) 声明 AGP 9.5.2、Kotlin 2.4.21。`app/build.gradle.kts`、版本目录与 `gradle/verification-metadata.xml` 均有既存改动。 |
| 测试通道 | AntiGem 的 Ubuntu 24.04.5 LTS PRoot。内部 `pwd -P` 与上述 checkout 一致，`java -version` 返回 Temurin 25.0.3+9 LTS。[full-test.sh](../../../scripts/full-test.sh#L13) 显式指定 `$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux`、`--no-daemon`、`-PfullSuite=true` 和 `--rerun-tasks`。 |

### 开发机定向测试

从上述 checkout 根目录运行以下命令。E00 时的[测试类](../../../app/src/test/kotlin/ai/xiaole/app/agent/terminal/RootShellTerminalControllerTest.kt) 覆盖会话环境保持、后台作业停止和输出截断等行为，当时未覆盖 F07 的 `read` 场景。

```bash
bash scripts/full-test.sh --tests 'ai.xiaole.app.agent.terminal.RootShellTerminalControllerTest'
```

2026-12-13 14:38:32 至 14:43:21（UTC+8），命令退出码为 0。Gradle 报告 `BUILD SUCCESSFUL in 4m 43s`，执行了 34 个任务。JUnit 报告 10 项通过，失败、错误、跳过均为 0，测试类用时 2.165 秒。

本次报告为 `app/build/test-results/testDebugUnitTest/TEST-ai.xiaole.app.agent.terminal.RootShellTerminalControllerTest.xml`，时间戳 `2026-12-13T06:43:05.749Z`。后续 Gradle 任务可能覆盖该文件。

17:14 [E09–E10 专项复测](runs/20261213T165200+0800-E09-E10/dev-ubuntu-proot/4k/result.md)完成，Kotlin 41 类 268 项、Python 8 项全部通过。Debug APK 通过 v2 验签和对齐检查。当时全仓 Lint 报告 133 个错误，`environment_completion.xml` 原有的 18 个翻译错误已消失。

### 全仓 Lint 复测

**17:32（UTC+8）通过，错误 133 → 0，另有 625 个警告、4 个提示。** 按总计划第 5 节在 PRoot 运行 `:app:compileDebugKotlin :app:lintDebug :app:assembleDebug --continue`，Gradle 退出码 0，耗时 7 分 56 秒。计数来自 `app/build/reports/lint-results-debug.xml`。本轮未调整 Lint 规则或添加基线。清理待复核项包括 329 条 `UnusedResources` 警告，尚未逐条确认引用关系或删除资源。

2026-12-13，在同一开发机和 checkout 上复测。原报告中的 131 个 `MissingTranslation` 涉及 5 份未声明默认语言的英文资源（111 个键）和辅助面板缺少简繁中文翻译的 20 个键。补齐后逐项比对三个语言版本，131 个键均存在且格式占位符一致。日记日期改用 Compose 的 `LocalLocale`，提示消息收集改用 `LifecycleResumeEffect`，暂停或离开组合时取消收集。

17:28，PRoot 下 `:app:testDebugUnitTest` 定向运行 `LocaleResourcesTest`、`AuxiliaryPaneAuditTest`、`CompanionProactiveScreenTest` 和 `DynamicToastLifecycleTest`，共 7 项通过，失败、错误、跳过均为 0。新增提示测试覆盖后台排队、恢复展示、暂停与销毁时各结算一次。A01–A21 应用内验收状态见[验收矩阵](acceptance-matrix.md)。

### 小乐应用内验收条件

| Debian ARM64 后端 | 4 KB 页 | 16 KB 页 |
| --- | --- | --- |
| PRoot | 宿主页大小匹配，尚未在小乐 App UID 下验证干净安装与已有环境升级 | 缺对应设备 |
| chroot | 本次无 Root 操作授权，缺测 | 缺对应设备及授权 |

开发机测试只覆盖仓库回归。B06 和 E16 要分别记录各后端的安装身份、主机工具启动、C/C++ 实编译和目标库对齐。当前没有小乐环境生成的 APK、JNI、验签或导出证据。

## 审计复核

下表保留 E00 时的静态核对结果和行号。实施后的状态见[任务看板](#任务看板)。Kotlin 文件位于 [agent/terminal](../../../app/src/main/kotlin/ai/xiaole/app/agent/terminal/)、[agent/model/catalog](../../../app/src/main/kotlin/ai/xiaole/app/agent/model/catalog/) 或 [ui](../../../app/src/main/kotlin/ai/xiaole/app/ui/)。

| 编号 | 已有能力与仍需验证或补全的内容 | 对应任务 |
| --- | --- | --- |
| F01 | `LinuxApkAnalysisInstaller.kt:471–472` 仍拒绝 `b/build`。`app/src/main` 未找到 `AndroidToolchainInstaller`、`android_build`、`android_native` 或 `xiaole-android`。 | B01–B06、E10、E16 |
| F02 | `LinuxEnvironmentPaths.kt:36–38` 检查 ready 文件，`LinuxPackageProfiles.kt:129` 检查 revision，`TerminalExecutionContext.kt:45–51` 据此列出安装项。缺少独立运行检查结果。 | E03、E04、E08 |
| F03 | `LinuxEnvironmentScreen.kt:110,159–182` 的两种安装都由页面协程启动。PRoot 通过 `ForegroundExecution.kt:18` 在调用方作用域创建 Job，chroot 直接调用 `launch`。离页、后台和进程中断行为待设备验证。 | E05 |
| F04 | `VerifiedArtifactDownloader.kt:37–54,92–93,135` 可复用大小和 SHA-256 匹配的完整文件。未完成的文件在每次 GET 前删除，调用上限 10 分钟。未见 Range 续传和版本校验信息。 | E06 |
| F05 | `LinuxEnvironmentScreen.kt:374,421` 已就绪时禁用安装，`LinuxPackageProfiles.kt:158` 直接返回 `AlreadyReady`。`PinnedLinuxToolInstaller.kt:85–86,126,165` 激活前删除旧目标或版本目录，缺少统一修复和失败恢复。 | E07、E08 |
| F06 | `TerminalExecutionContext.kt:36–37` 与 `TerminalRuntime.kt:17` 将 chroot 工作区映射至 `/data/local/tmp/xiaole`。`WorkspaceFileStore.kt:26,89–90` 将导出源限定在应用私有工作区。 | E09、E10 |
| F07 | `RootShellTerminalController.kt:453–458` 分行写入状态命令，`UserTerminalController.kt:297` 已用 `commandLine()`。下方实验复现了状态行丢失。 | E01 |
| F08 | `RootShellTerminalController.kt:143,146,475` 持久会话读取两路输出并反复解码累计文本。`SessionStatusProtocol.kt:50` 的默认上限为 `Int.MAX_VALUE`，大输出内存占用待实测。 | E02 |
| F09 | `ConsoleSessionController.kt:136–143` 已有用户 PTY 写入和调整窗口。`AgentTerminalToolCatalog.kt:19,34,54` 未提供模型持续输入和调整窗口的动作。 | E15 |
| F10 | `DetachedTaskSupervisor.kt:41–43,187–191,404,541` 限制任务数、保留记录和单次读取量，活动进程直接写日志文件，未见按容量轮换。 | E13 |
| F11 | `LocalFileToolBackend.kt:121,153` 覆盖写采用临时文件与原子替换。`ShellFileToolBackend.kt:156–164` 原位写入并返回 `atomic=false`。`AgentPatchApplier.kt:40` 按操作提交，后项失败可能留下前项改动。 | E14 |
| F12 | `RootlessLinuxInstaller.kt:136–138` 写入固定 DNS，`DebianEnvironmentInstaller.kt:330–331` 已有 APT 镜像选择。未找到覆盖宿主下载、Linux DNS、TLS 和包仓库的分阶段诊断。 | E04、E11 |
| F13 | `LinuxPackageProfiles.kt:53–83` 已提供 Python 和 Node。`DebianEnvironmentInstaller.kt:323–328` 的基础包未列通用编译器、Make、CMake 或 Ninja，Linux 扩展编译待验证。 | E12 |
| F14 | [TECHNICAL.md](../../TECHNICAL.md#L163) 第 163、168 行仍使用 `daemon_start`、仅描述 chroot 并称 Node 为最新版。对照 `AgentTerminalToolCatalog.kt:48–54`、`LinuxEnvironmentPaths.kt:17–22` 和 `PinnedLinuxToolInstaller.kt:176–177`，实际有 `terminal_daemon`、双后端及固定版本。 | E17 |

### F07 协议复现

在宿主分别把下面两段脚本通过管道送入 `sh`。固定标记 `E00` 方便观察，协议来自 [SessionStatusProtocol.kt](../../../app/src/main/kotlin/ai/xiaole/app/agent/terminal/SessionStatusProtocol.kt#L16)。

```bash
cat <<'SHELL' | sh
read -r x
printf '\nE00:%s:%s\n' "$?" "$PWD"
printf 'input=%s\n' "$x"
SHELL

cat <<'SHELL' | sh
eval 'read -r x'; xiaole_ec=$?; printf '\nE00:%s:%s\n' "$xiaole_ec" "$PWD"
provided-input
printf 'input=%s\n' "$x"
SHELL
```

两次 `sh` 均退出 0。第一段的 `input=` 后面是整条 `printf` 命令，没有独立状态行。第二段得到 `E00:0:<当前目录>` 和 `input=provided-input`。该实验只复现协议差异，A09 还需验证应用内多行命令、提前退出、超时与取消。

## 任务看板

按总计划第 10 节使用「未开始、进行中、已实现待验证、通过、受阻」。12-13 指当天同一 checkout 的多轮执行。`—` 表示尚无负责人、提交或证据。开发机定向回归和应用内验收分别记录。

| 任务 | 负责人 / 执行会话 | 状态 | 本次完成 / 证据 | commit | 阻碍 / 下一步 |
| --- | --- | --- | --- | --- | --- |
| E00 基线 | 12-13 | 通过 | [开发机测试 10/10](#开发机定向测试)、[F01–F14 复核](#审计复核) | — | [设备条件](#小乐应用内验收条件) |
| E01 会话协议 | 12-13 | 已实现待验证 | `SessionStatusProtocolTest`、`RootShellTerminalControllerTest` 覆盖 read、多行、提前退出 | — | A09 应用内超时和取消 |
| E02 输出收集 | 12-13 | 已实现待验证 | `SessionStatusDecoder`、`SessionOutputJournal`，覆盖 64 MiB、中文跨块、日志写失败 | — | A10 设备内存和长时间输出 |
| E03 组件状态 | 12-13 | 进行中 | `EnvironmentCapabilityStore` 分开记录安装与最近检查 | — | 补齐版本、后端和安装身份失效场景 |
| E04 环境检查 | 12-13 | 进行中 | `EnvironmentDoctor` 按组件执行命令并记录退出状态 | — | 按后端实测组件 |
| E05 安装任务 | 12-13 | 进行中 | `EnvironmentInstallCoordinatorTest` 覆盖前台拒绝、通知取消、重复提交、租约释放和中断读取 | — | 真机离页、通知和强停恢复 |
| E06 下载续传 | 12-13 | 进行中 | `VerifiedArtifactDownloaderTest` 覆盖 200/206/416、错位、总长、ETag、跨镜像和摘要错误 | — | 应用内断网重连、取消再续传。NDK 归档由 curl 续传 |
| E07 组件激活 | 12-13 | 进行中 | Android 工具链先检查，再切换版本链接。失败与退出 130 保留旧版 | — | uv、Node 与 APK 分析组件的恢复还需独立处理 |
| E08 组件操作 | 12-13 | 进行中 | `LinuxEnvironmentScreen` 增加检查、修复及空间信息 | — | 更新和恢复依赖 E07 |
| E09 工作区 | 12-13 | 进行中 | [ZIP 导入、同名保护、取消重试、中文路径及导出](runs/20261213T165200+0800-E09-E10/dev-ubuntu-proot/4k/result.md) | — | 真机 SAF、双后端及授权变化 |
| E10 构建结果 | 12-13 | 进行中 | [真实报告导出、大小与摘要校验、未签名包和多产物筛选](runs/20261213T165200+0800-E09-E10/dev-ubuntu-proot/4k/result.md) | — | 应用内任务关联与跨后端验证 |
| E11 网络诊断 | 12-13 | 进行中 | `EnvironmentNetworkDoctor` 检查宿主 HTTP 与 guest curl | — | 补包管理器、DNS、TLS 故障注入 |
| E12 原生依赖 | 12-13 | 进行中 | Debian `native_dependencies` 已接入 | — | 实编译并运行 Linux 扩展 |
| E13 日志管理 | — | 未开始 | — | — | 验证轮换、游标和任务认领 |
| E14 文件修改 | 12-13 | 进行中 | `AgentPatchApplierTest` 覆盖后项冲突零写入和移动后编辑 | — | 补提交中断、部分写入及 Shell 路径测试 |
| E15 交互终端 | — | 未开始 | — | — | 验证 PTY 输入和用户接管 |
| E16 全链验收 | 12-13 | 进行中 | [验收矩阵](acceptance-matrix.md) | — | 小乐应用内逐场景取证 |
| E17 交付记录 | 12-13 | 进行中 | 回填看板和本轮实测结果 | — | 核对交付文档、清理清单和支持范围 |
| B01 制品清单 | 12-13 | 进行中 | [制品与约束](../../ANDROID_BUILD_TOOLCHAIN.md)，r31 beta 1 实编译 | — | 16 KB 页主机缺测，native 暂禁用 |
| B02 工具链安装 | 12-13 | 进行中 | 五份真实制品经 Kotlin 校验解包，已接任务宿主、许可、下载、检查和版本切换 | — | 小乐独立安装、升级、强停和恢复 |
| B03 工程构建 | 12-13 | 已实现待验证 | [Compose、JNI、Prefab 联网与离线构建、CMake 版本冲突与 x86_64 插件失败](runs/20261213T165200+0800-E09-E10/dev-ubuntu-proot/4k/result.md) | — | 小乐独立 Debian 内复验 |
| B04 回编译与签名 | 12-13 | 已实现待验证 | 分析组件 revision 2，样例资源修改、重新打包、签名、验签通过 | — | 应用内验证组件升级、失败恢复 |
| B05 页面与模型 | 12-13 | 进行中 | 安装、修复、许可、依赖和检查状态已接页面与模型提示 | — | 真机交互和应用内验收 |
| B06 构建验收 | 12-13 | 受阻 | 仅有开发机证据 | — | 缺独立小乐环境、16 KB 设备及 chroot 授权 |

## 验收目录与交接

- 本页保存基线、定向测试摘要和进度。验收场景及通过条件见总计划第 8 节。E16、B06 共用[验收矩阵](acceptance-matrix.md)。
- 本目录下按 `runs/<日期时间>-<任务或场景ID>/<开发机或后端>/<页大小>/` 存放后续记录，例如 `runs/20261213T143800+0800-A12/debian-proot/4k/`。示例路径仅说明命名方式。复测保留原记录，从矩阵和任务行链接到对应 `result.md`。
- `result.md` 记录时间与时区、执行人、任务和场景、commit 与工作区差异、App 版本、后端及安装 ID、设备/API/ABI/页大小、工具版本、命令、退出码、预期与实测。附脱敏日志和产物路径、大小、SHA-256、验签及导出检查结果。缺测写明原因，去除口令、令牌及用户私有内容。
- 受阻时记录失败阶段、最小复现、已确认原因、影响范围、可继续的任务、恢复条件及证据路径。未确认的原因标为待查。
- 清理复核已确认 `RootShellTerminalController` 与 `UserTerminalController` 都调用 `SessionStatusProtocol.commandLine`，Apktool 的 `b/build` 已按构建组件状态分流，安装任务由 `EnvironmentInstallCoordinator` 持有。
- 待确认的清理项仍有 `PinnedLinuxToolInstaller.kt` 第 85、126、165 行先删除旧目标的激活逻辑，以及 `docs/TECHNICAL.md` 第 163、168、177 行的 `daemon_start`、Node 最新版和仅 Root 描述。本轮保留这些内容，待 E07 和 E17 处理。

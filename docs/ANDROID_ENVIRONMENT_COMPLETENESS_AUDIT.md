# 小乐 Android 与 Linux 环境补全分析

日期：2026-12-12。分析对象为当前工作区源码，HEAD 为 `c59e5ee3`，同时存在其他功能的未提交修改。本文为差距分析和补全建议，不代表相关功能已实现或已在用户手机验收。

## 1. 结论与基线

小乐已经具备 Android 命令执行、文件工具、用户 PTY、多会话、后台任务和可选 Debian/Alpine 用户空间。现阶段的主要缺口，是 Android 构建工具链以及安装、检查、修复、交互和产物交付之间尚未连通的部分。

“能启动 Shell”“有 glibc”“已下载工具”和“用户能完成真实工程”是不同层次，不能互相代替。补全目标应按用户任务验收：导入工程、检查环境、安装依赖、修改代码、后台构建、定位错误、生成并导出经过校验的 APK。

沿用已有的 [Android 本地构建设计](superpowers/specs/2026-12-12-android-local-build-toolchain-design.md) 与 [实施计划](superpowers/plans/2026-12-12-android-local-build-toolchain.md)：首轮使用 Debian ARM64，PRoot 与 chroot 分别验证，范围包括 C/C++。本报告不重新选择已确认的技术路线。新增的通用环境补全项是本次分析建议，不能把此前对构建功能的批准自动扩展为所有通用功能的实施批准。

核查方式：生产源码和现有测试阅读、工具目录检索、Shell 协议最小复现、上游文档核对。本次没有修改生产代码，没有安装 SDK/NDK，没有运行 Root/ADB/Shizuku，没有执行 App 真机验收或重跑整套测试。

## 2. 保留并复用的现有能力

| 层次 | 当前实现 | 继续复用的边界 |
| --- | --- | --- |
| Android 宿主 | 系统 Shell，普通 App UID；已授权 Root 可使用 Root；发现现有 BusyBox | 系统命令能找到不等于有权限执行对应服务操作 |
| Linux 用户空间 | Debian 13/glibc、Alpine/musl，PRoot/chroot，工作区与共享目录 | 共享 Android 内核；PRoot 的 root 不提供 Android Root |
| 基础 CLI | Debian 基础包已含 Git、curl、jq、rg、rsync、SQLite、压缩工具等 | 这些已经存在，不应重复立项“新增基础开发命令” |
| 语言运行时 | Python/uv、Node.js、DSH、SSH 可选 profile | 工具存在、版本匹配和工程依赖完整仍需验证 |
| 用户终端 | 真实 PTY、窗口尺寸、键盘字节、终端网格、块式终端、多会话 | 用户控制台与模型工具接口是两条不同的调用路径 |
| 模型终端 | `terminal` 持久 Shell；`terminal_job` 后台命令；`terminal_daemon` 服务 | 普通命令、后台作业与长驻服务的生命周期已经区分 |
| 文件工具 | stat/read/write/edit/patch/list/glob/grep，revision、UTF-8、有界返回 | 本地与 Shell 后端的写入原子性不同 |
| APK 分析 | Java、JADX、Apktool、Smali/Baksmali | 分析组件还不能提供资源回编译闭环 |
| 下载与解包 | 固定大小及 SHA-256、镜像候选、临时解包、路径/链接检查 | 断点续传、安装任务持久化及全组件版本管理尚需补全 |

主要依据：`DebianEnvironmentInstaller.kt` 的 `AGENT_PACKAGES`；`LinuxPackageProfiles.kt`；`ConsoleSessionController.kt`；`AgentTerminalToolCatalog.kt`；`FileToolDispatcher.kt`；`RootlessLinuxInstaller.kt`。

## 3. 具体差距、影响与建议

### F01：Android 构建链未交付给用户（P0，已确认缺失）

生产源码未检索到已规划的 `AndroidToolchainInstaller`、`android_build`、`android_native` 或 `xiaole-android`。已有设计和未勾选计划不能作为完成证据。

`LinuxApkAnalysisInstaller.kt:468` 的 `APKTOOL_WRAPPER` 仍明确拒绝首参数为 `b/build` 的调用，返回 `APKTOOL_BUILD_UNAVAILABLE`。当前组件的产品用途是解码与检查，不能承诺资源回编译。

补全内容：ARM64 JDK、SDK Platform/Build-Tools 真实目录与元数据、ARM64 AAPT2/aidl/zipalign、D8/R8/apksigner、ARM64 NDK、CMake/Ninja/Make 及实际需要的 Python。JDK/SDK/NDK 按工程约束选择，Gradle 使用工程 Wrapper。AAPT2 override、AGP 自动下载和 `linux-arm64` 主机 tag 必须在所选组合里验证。

完成标准：Java/Kotlin/Compose APK、JNI+CMake APK、ndk-build 样例、Apktool 修改资源后回编译、对齐签名验签均有真实产物。仅 Java 构建通过时可以准确展示该部分可用，但整体含 C/C++ 的交付仍未完成。

### F02：安装记录与实际可用性没有统一表达（P0，已确认结构限制）

`LinuxEnvironmentPaths.kt:36` 以 ready marker 是否存在判断 rootfs。`LinuxPackageProfiles.kt:125` 读取 profile revision，`TerminalExecutionContext.kt:45` 据此列出已安装组件。Debian 基础工具状态也主要来自 toolset marker。

这些 marker 能证明安装器曾写入完成记录，不能证明用户后来修改过的文件、动态库和 CLI 仍可运行。普通 profile 的激活脚本在 setup 后写 marker，也没有统一的版本与功能检查表。

建议保留快速读取安装记录的既有方式，增加用户主动“检查”和安装/修复后的有界实际运行检查。分别记录“未安装、安装中、已安装但未检查、检查通过、检查失败、当前条件不支持”，并携带组件版本、后端、rootfs 身份、检查时间和失败原因。不在每次页面打开或每轮模型运行时遍历整个 rootfs。

安装状态与检查结果进入同一份能力数据，由设置页、终端和模型使用。检查过期或环境被用户修改时，应如实表示验证范围，而不是伪装成刚验证完成。

### F03：安装任务由页面协程持有（P0，已确认调用关系，整机行为待测）

`LinuxEnvironmentScreen.kt:110` 使用 `rememberCoroutineScope()`；`:159` 的安装方法在该 scope 中启动。`ForegroundExecution.kt:18` 虽取得前台执行资格，但实际 Job 仍由调用方 scope 创建。前台服务没有因此成为安装任务的独立宿主。

页面 Composition 被移除时 scope 会取消，前台通知不能使该 Job 脱离页面生命周期。具体返回栈与导航情况下何时移除，需要设备验收。

补全方向：让安装过程由应用级的任务宿主持有，页面仅观察进度，复用现有执行前台服务与停止入口。持久记录组件、后端、阶段和可重试信息；App 重建后对账中断状态，不自动重放用户未确认的安装。PRoot 和 chroot 均需明确取消、离页及后台语义。

### F04：大包下载没有断点恢复（P1，已确认）

`VerifiedArtifactDownloader.kt:39` 每次尝试候选 URL 前删除目标文件；请求为普通 GET，没有 Range 或 ETag/Last-Modified 恢复信息。它可以复用完整且校验通过的文件，但不能继续未下载完的包。默认整次调用上限为 10 分钟。

对于官方 ARM64 NDK 约 687 MB 的压缩包，网络中断后重下会直接影响可用性。

补全方向：任务绑定 `.part` 文件及服务器验证信息；服务器正确支持 Range 才续传，返回 200 或版本变化时重新开始；最终仍校验固定大小和 SHA-256。网络重试、取消后保留策略、剩余空间和镜像切换需明确处理。先估算下载文件、解包目录、保留旧版本和构建缓存共同占用的空间。

### F05：已安装组件缺少统一更新、检查与修复入口（P1，已确认）

`LinuxEnvironmentScreen.kt:374` 与 `:421` 在组件 ready 后禁用安装按钮；页面没有统一的检查、修复、受控更新操作。`LinuxPackageProfileInstaller.installLocked()` 在 marker 满足时直接返回 `AlreadyReady`。

`PinnedLinuxToolInstaller.kt:85` 激活同版本前会删除旧 target；Root 分支的 uv/Node 激活脚本则删除整个该工具版本目录再启用新内容。PRoot 激活没有先运行待启用工具的统一健康检查。这些是当前安装/失败恢复边界，并非断言现有用户已发生数据损坏。

建议对受管理组件采用已验证 staging、版本目录、切换 current、失败保留上一可用版本的共同流程。用户通过 apt/npm/uv 自行修改的部分要说明与受管理版本的关系。修复单组件，避免把“删除整个 Linux 环境”作为常规解决方法。

### F06：Root chroot 工作区与导出页未打通（P0，已确认目录关系）

`TerminalExecutionContext.kt:36` 将 chroot 的宿主工作区设为 `/data/local/tmp/xiaole`，PRoot 工作区则位于 App 私有目录。

`WorkspaceFileStore.kt:26` 的 root 固定为 `TerminalPrivateStorage.workspace(filesDir)`，`:89` 限定导出源在这个 root 下。`WorkspaceScreen.kt:57` 没有按 Linux 后端传入不同工作区。

因此，工作区页能够通过 Root 后端读取“私有工作区里由 Root 创建的文件”，不等于能直接浏览或导出 chroot 默认 `/workspace` 下的产物。这两件事必须分开。

补全方向：工作区入口识别明确选择的项目/后端及真实宿主目录，或由构建结果向现有导出流程提交经过绑定的产物引用。保留原用户目录，不迁移、改属主或合并已有 PRoot/chroot 工作区。产物结果应包含路径、ABI、构建状态、验签结果和可用导出动作。

### F07：AI 持久 Shell 仍使用会被交互读取消费的状态行协议（P0，协议层已复现）

`RootShellTerminalController.kt:453` 将 command、换行、`statusCommand(marker)` 依次写入 stdin。`UserTerminalController.kt:297` 已使用 `SessionStatusProtocol.commandLine()`，将命令与状态输出放在一个 shell 逻辑行内。

最小复现用 `sh` 接收当前格式的 `read -r x` 和下一行状态 printf：`read` 把 printf 行当输入消费，stdout 没有状态 marker。使用既有单行协议并提供实际输入时，marker 正常返回。根因是控制协议与用户程序共用 stdin，且状态命令成为下一段可读输入。

本次仅执行 Shell 协议级复现，没有调用小乐 Android 工具。实际 AI 路径还存在串行执行锁与缺少输入接口，所以不能据此声称单独替换为单行协议就完成交互支持。

建议先统一可靠的状态协议，验证多行命令、read、提前 exit、EOF、取消和 cwd；随后单独补交互输入接口。不要靠放大 180 秒超时规避 marker 丢失。

### F08：AI 持久会话输出收集无明确小容量上限（P0，静态确认）

`RootShellTerminalController.kt:142` 的 stdout/stderr 线程调用 `readFrom(input)` 时未传 maxBytes。`SessionStatusProtocol.kt:50` 默认 `Int.MAX_VALUE`，而 `runSessionCommand()` 每约 50 ms 用 `text()` 复制、解码累积输出。返回 JSON 的 16,000 字符截断发生在命令结果形成之后，不能限制过程中的内存占用。

单次非会话命令另有 256 KiB 收集上限；后台任务直接写日志文件。不能将这些路径的保护错误归到 AI 持久会话上。

建议持续排空管道，输出写入有界预览及磁盘日志；marker 解析使用独立流式扫描，不能因预览满了而丢掉退出信息。读取 API 使用游标，避免反复复制完整历史。补大输出及取消场景验证，并测量内存和响应性。

### F09：模型没有持续交互 PTY 接口（P1，已确认缺失）

`AgentTerminalToolCatalog.kt` 提供 exec/open/close/check_root、后台命令和 daemon，没有模型可调用的增量读取、写入 stdin、发送 Ctrl-C/EOF 或调整窗口操作。后台命令启动后也关闭 stdin（`DetachedTaskSupervisor.kt:244`）。

用户侧 `ConsoleSessionController` 已有 write/resize/close，因此无需重新实现 PTY 原生组件。补全应复用它的进程与所有权基础，并明确模型会话和用户控制台之间的归属、接管、退出与输出游标。不会因为“有用户终端”就自动让 AI 能驱动 REPL、SSH 交互或 TUI。

对于可以非交互完成的构建和安装，仍优先使用现有后台命令及工具原生参数。账号、私钥密码等输入需要有明确的用户交接渠道。

### F10：长驻服务日志缺少运行期间的容量管理（P1，静态确认）

`DetachedTaskSupervisor.kt` 将后台命令和 daemon 输出重定向到日志文件；已有尾部有界读取、任务数量上限和历史记录淘汰，淘汰时会清理对应日志。这些机制已经存在。

但当前写入路径未看到活跃日志的轮换或按容量配额管理。8 个任务/32 条记录的限制不能限制某一个长驻进程持续写日志的体积。

建议为运行日志提供可配置容量、轮换和保留策略，游标能够感知轮换与截断；空间不足时明确报告。不能直接截断“完整构建日志”却仍称其完整，也不能删除仍被构建或用户查看的文件。

### F11：Linux/Root 文件写入与多文件补丁需要更明确的失败恢复（P1，已确认）

`LocalFileToolBackend.kt:121` 对覆盖写使用临时文件和原子替换。`ShellFileToolBackend.kt:156` 为保留原 inode 的属主、模式和 SELinux 标签，使用 `cat >` 原位写入，并明确返回 `atomic=false`。不能说两个后端都具备相同原子性，也不能无条件改成 rename 而破坏系统文件元数据语义。

`AgentPatchApplier.kt:40` 逐操作执行多文件补丁，后续匹配失败不自动撤销前面已经写入的文件。当前没有多文件事务保证；用户/模型若只看到最后错误，需要能辨别哪些文件已变更。

建议普通工程文件提供可保留必要元数据的原子提交路径；系统配置原位写保持明确声明。多文件补丁先做全量解析和匹配预检，报告实际已提交项及失败项，冲突与恢复材料可追踪。跨文件、跨文件系统不承诺虚假的全局原子性，不使用自动 git reset 恢复用户工作。

### F12：网络问题缺少面向环境的一次性诊断（P1，已确认已有机制，建议补全诊断）

当前已有国内镜像及官方回退、Debian APT 状态检查/修复、下载大小及摘要验证。PRoot 的 `resolv.conf` 在基础安装时写入固定公共 DNS（`RootlessLinuxInstaller.kt:136`）。

补全应分别检查 Android 客户端下载、Linux DNS、TLS、系统时间、APT 仓库、Maven/Gradle、npm/uv 的实际链路，并显示失败阶段。App 网络设置能否被子进程、Java、Git 等使用需要逐项核对，不能假定会继承。

只有用户启用的网络配置才传给相应工具；不关闭 TLS 或包签名验证，不擅自覆盖用户已有软件源。无必要时不扩大镜像尝试数量。

### F13：语言运行时已有，但工程所需的原生依赖仍需覆盖（P1，已确认）

Python profile 安装 uv，并由 uv 安装 Python；Node 在 Debian 使用固定的上游 ARM64 包，补装 `libatomic1`，在 Alpine 使用发行版包。当前基础工具不含通用 C/C++ 构建依赖。

因此 pure-Python 或纯 JS 项目能运行，不等于 pip 扩展、node-gyp、JNI 项目均能编译。建议按实际用途补充 Make、C/C++ 编译器、Python 开发依赖、pkg-config、CMake/Ninja 等，并清楚区分“编译 Linux 扩展的主机编译器”和“生成 Android JNI 的 NDK 交叉编译器”。具体包以选定样例和发行版验证结果为准。

uv/Node 源码常量已经锁版本，界面和文档中的“最新稳定版”不应被解释为安装时动态解析所有上游最新版本。应展示实际安装版本。

### F14：部分技术文档落后于当前后端实现（P1，已确认）

`docs/TECHNICAL.md` 的若干段落仍按 Root-only Linux、Root-only 文件引用等描述；当前 `ROOTLESS_SUPPORT.md` 和生产代码已包含 PRoot。`daemon_start` 等旧接口术语与当前 `terminal_daemon(action=...)` 也不一致。

补全文档时以生产代码和实际验证为准。旧环境路径和用户数据恢复是有效数据边界，不因名称含 legacy 就判为死代码；也不能把构建设计文档中的目标能力直接写成已上线能力。

## 4. 技术路线与补全顺序

沿用 Android 宿主处理系统/应用操作，Debian ARM64 承担主要开发工具链。Alpine 保持现有能力，首轮构建组件范围继续遵守已确认设计。单独维护完整 Bionic 包仓库会增加第二套工具分发与路径适配；x86_64 模拟会增加构建和调试成本，两者均不作为这次补全的默认路线。

| 顺序 | 内容 | 用户可见结果 | 依赖与完成要求 |
| --- | --- | --- | --- |
| 1 | 环境检查与准确能力状态；修正 AI 会话协议及输出收集 | 环境不可用时能说明原因，常见命令不会因协议或大量输出失控 | 明确记录与验证差别；有协议和大输出证据 |
| 2 | Android build/native 制品可行性；安装任务宿主、失败恢复与空间检查 | 用户可在页面离开后继续安装，失败可重试并保留已有环境 | ARM64 工具真实运行，页大小限制可见，版本目录不破坏原环境 |
| 3 | Gradle、JNI/CMake、ndk-build、回编译、签名与导出 | 从工程或 APK 输入得到可验证、可导出的产物 | 既有构建计划全部验收；PRoot/chroot 目录出口分别验证 |
| 4 | 断点下载、组件修复更新、日志配额、网络诊断 | 多次使用和升级不必反复手工救环境 | 取消、中断、断网、磁盘不足、旧版保留均覆盖 |
| 5 | 模型交互 PTY、用户接管、工程原生依赖与补丁恢复 | AI 能处理确有必要的交互 CLI，工程修改和错误恢复更可靠 | 会话所有权、敏感输入、并发冲突和部分写入语义清楚 |

顺序是建议的依赖关系，不是五个互不关联的大重构。构建链已确认的独立工作可以持续推进；通用补全项应形成有界改动，不顺带重写聊天、记忆、UI 基线或全部终端实现。

## 5. 上游可行性与风险（2026-12-12 核对）

- [官方 NDK 下载页](https://developer.android.com/ndk/downloads)当前列出 r30 LTS 和 r31 beta 1，后者包含 `31.0.16996043-beta1` 的 Linux ARM64 包，大小 687,475,634 字节。不能将 ARM64 主机支持一概写成不存在，也不能把它称为已验证稳定版。
- [r31 更新记录](https://github.com/android/ndk/wiki/Changelog-r31)将 Linux ARM64 支持称为 early/alpha，目标 Android API 下限为 23。新主机 tag 和工具兼容需要逐项接入。
- [NDK #2272](https://github.com/android/ndk/issues/2272)报告官方 r31 beta 1 ARM64 LLVM 在 16 KB 页主机因 jemalloc 失败。当前页面仍有修复讨论，不能据讨论推断已下载包已修复。必须实跑 clang、ld.lld 和 C/C++，ELF 对齐正确不能代替主机启动验证。
- [lzhiyong/android-sdk-tools](https://github.com/lzhiyong/android-sdk-tools)提供 AOSP aapt/aapt2/aidl/zipalign 等源码构建和多架构方案，支持 Bionic、musl、glibc 等不同构建路径。应锁定具体制品及其实际链接方式，不能把 README 的全部构建选项当作某个 Release 已经过小乐验证。
- [AndroidDevTools](https://github.com/inferjay/AndroidDevTools)可作资源导航，不能代替 ARM64 工具链清单和验证。条目中的 Linux、mac_arm、ARM 目标镜像均需区分宿主系统/架构与目标 ABI。

## 6. 验收矩阵

| 场景 | 必须看到的结果 |
| --- | --- |
| 干净 App、无 Root、Debian PRoot | 基础环境和工具独立安装，不引用 AntiGem/Termux 私有路径 |
| Root chroot | 使用自身 rootfs，Root worker/BusyBox 条件准确，构建产物可从对应入口导出 |
| 权限或后端变化 | 不自动迁移文件、不更改属主、不把 PRoot 模拟 root 当宿主特权，不将已有任务切换到新后端 |
| 安装时离开页面、后台、取消、App 重建 | 任务状态可解释；按声明继续或中断；已有可用组件仍在；不会偷偷重放安装 |
| 网络中断和空间不足 | 错误阶段明确；正确续传或重下；摘要与空间检查保留；不留虚假就绪状态 |
| AI 持久 Shell `read`、大量输出、取消 | 状态协议不被 stdin 消费；输出可增量读取；内存受控；退出码与取消准确 |
| Java/Kotlin/Compose APK | Manifest、DEX、资源与签名实际检查通过 |
| JNI+CMake 与 ndk-build | 本次源码真正生成 `.so`，ABI/API 正确并进入 APK |
| APK 资源回编译 | 修改后的字符串在最终 APK 中可验证，随后对齐、签名、验签 |
| 4 KB 与 16 KB 主机页 | 工具启动和编译分别有记录；未测页大小不显示已验收 |
| 工程版本不匹配 | 对缺少 JDK/SDK/NDK/CMake 或 x86 主机插件给出准确诊断，不改工程声明或伪造版本 |
| 多文件修改中途失败 | 已修改文件、未修改文件及恢复所需信息清楚，不自动回退用户其他工作 |

现有 `BackgroundTerminalJobsTest`、`RootlessLinuxInstallerTest`、`ProotCommandBuilderTest`、`RootlessTerminalAccessTest`、`LinuxApkAnalysisInstallerTest`、文件工具测试等可继续使用。本报告只确认这些测试存在和涉及的合同，没有将过去通过状态当作本次执行结果。

## 7. 相关清理/替换候选清单

本次仅列清单，没有删除或改写下列内容：

1. 构建能力落地时，按已批准设计替换 Apktool 的无条件 build 拦截，同时升级组件 revision，避免旧 wrapper 继续生效。
2. AI 会话与用户会话重复且行为不同的状态写入逻辑：建议统一到经过验证的协议；目前不能删除用于其他调用的接口而不查引用。
3. uv/Node 激活时先删旧版本树的相关流程：建议在组件事务化改造中替换，保留用户实际安装与数据。
4. “已安装即功能全部就绪”“固定版本却写最新版”等状态与文案：以真实检查和版本清单替换。
5. `TECHNICAL.md` 的 Root-only、旧 daemon 接口及失实能力描述：按当前实现更新，保留有效用户数据与外部协议边界。

这不是全仓库死代码审计，也没有将旧数据兼容、当前 UI 基线或其他人的未提交工作纳入删除范围。

# 小乐本地 Android 完整构建工具链设计

日期：2026-12-12

状态：用户已于 2026-12-12 确认按建议实施；开始实施计划与验证。

## 1. 目标与已确认范围

用户希望把小乐 APP 的 Android 开发能力打通，明确选择“包含 C/C++ 的完整构建”。交付对象是安装小乐的普通用户，而不是当前 AntiGem 开发环境。

用户安装工具组件后，能够让 AI 或自己在小乐终端中完成：

1. Java/Kotlin、Compose Android 项目的资源处理、编译、DEX 转换和 APK 打包。
2. 通过 Android NDK、CMake/Ninja 或 ndk-build 编译 C/C++，把真正编译得到的 JNI 库打入 APK。
3. APK 解码、修改后回编译、zipalign 对齐、签名和验签。
4. 查看构建过程与失败原因，从现有工作区入口导出产物。

“完整”指上述编译链路，不承诺任意历史项目、任意 AGP/NDK 版本或包含闭源 x86 主机插件的工程零修改运行。首个已验收目标 ABI 为 arm64-v8a，其他目标 ABI 在实际验证后单独列入能力清单。

## 2. 现状与证据

- `LinuxEnvironmentScreen.kt` 已有基础环境、基础工具、可选工具安装入口，支持 Debian/Alpine 与 PRoot/chroot。
- `LinuxPackageProfiles.kt`、`PinnedLinuxToolInstaller.kt` 已有可选组件、固定版本下载、发行版选择与不同执行后端。
- `LinuxApkAnalysisInstaller.kt` 已提供 Java、JADX、Apktool、Smali/Baksmali，但其 wrapper 明确拦截 `apktool b/build`，缺少 ARM64 AAPT2。
- `TerminalExecutionContext.kt` 和 `AgentPromptBuilder.kt` 向模型提供环境、后端、工作目录、基础工具及 profiles 的事实。
- PRoot 命令使用 `env -i`，不能只在一个安装会话里 export SDK 变量就假定后续终端或 Agent 调用会继承。
- 当前开发机 SDK 37 的 aapt2 链接到 AntiGem 的 Termux 目录，zipalign 链接到另一个项目的解包目录；没有 SDK 内 NDK 安装。这不是可交付给小乐用户的独立工具链，也不证明 C/C++ 构建已通过。
- 本机只读检查显示内核页大小为 4096；在此机完成验证也不能覆盖 16 KB 页设备。
- 当前小乐工程使用 Gradle 9.9.2、AGP 9.5.2、JDK toolchain 25，声明 NDK 30.0.16248370。这些是小乐自身工程的当前配置，不是所有用户工程的默认需求，也不因本功能而自动升级。
- 工作区已有记忆系统与 UI 等未提交修改；本功能不得覆盖或回退这些修改。

## 3. 路线比较与建议

### A. 沿用 Debian，安装原生 ARM64 Linux 工具链（建议）

官方 JDK/SDK 中可跨架构的组件，加上可在 ARM64 主机执行的 AOSP Build-Tools 与官方 ARM64 NDK，运行在小乐自己的 Debian 中。

优点：复用现有终端、安装器、工作区、模型协议与后台任务；普通设备可用 PRoot，Root 用户可使用独立 chroot。没有对 AntiGem、Termux 或其他 APK 私有目录的依赖。

代价：需要验证 AGP、AAPT2、NDK/CMake 的实际组合；最新官方 ARM64 NDK 仍处于早期测试阶段。

### B. 另建 Android/Bionic 开发环境

自行维护面向小乐包名和目录的 JDK、SDK、NDK 等 Android 主机工具，以及 Android 执行策略适配。社区 Termux 工具只能作为构建参考，不能当作任意路径可运行的 glibc 制品。

优点：可参考既有手机开发工具的做法。代价：新增一套宿主工具分发、路径与依赖维护体系，偏离当前 Debian 基础，不作为本次路线。

### C. 模拟 x86_64 主机工具

在 ARM64 手机模拟 Google 的 x86_64 工具。会增加 CPU、内存、PRoot 嵌套行为和调试成本，不作为本次交付路线，也不作为失败后的静默回退。

用户已确认按建议采用 A，包括第 10 节所列相关语义变更。

## 4. 上游现状与必须处理的限制

截至本次查证：

- 官方 NDK 下载页列出 r31 beta 1 的 Linux ARM64 包，`31.0.16996043-beta1`，压缩包 687,475,634 字节。r31 更新记录明确将 ARM64 主机支持标为 early/alpha。
- 官方主机 tag 是 `linux-arm64`，不能沿用仅支持 `linux-x86_64` 的路径假设。
- NDK #2272 报告该包的 jemalloc 在 16 KB 页主机上启动失败。工具 ELF 对齐正确仍可能失败，必须实际运行 clang 和链接器，并编译 C/C++。
- 该 issue 内已有修复建议及维护者讨论，但本次没有验证包含修复的官方二进制包。
- `lzhiyong/android-sdk-tools` 提供 AOSP aapt/aapt2/aidl/zipalign 等 ARM64 工具构建方案；37.0.0 发布说明使用 Android 17 源码、musl 和 mimalloc。发布说明不是小乐上的运行验证。
- Google Android Studio Linux 安装文档仍不支持 ARM 主机；NDK 新增 ARM64 主机支持不等于整个 Studio/SDK 所有组件都支持。

默认候选是官方 ARM64 NDK r31；上线前必须通过下述验证。若首个候选有问题，继续完成可追溯的源码修复/重建并形成独立固定制品，或改用已验证的新官方修订；不得把失败环境包装成“已就绪”。确实无法解决时，该项任务明确受阻，整体不宣称完整交付。不得伪造旧 NDK 版本号来满足用户工程。

NDK r31 的目标 API 下限为 23；低于该版本的工程需显式报告不受当前组合支持。未来兼容其他 NDK 版本需独立制品和验证，不做暗中替换。

## 5. 产品边界与入口

沿用“Linux 工具环境”的可选工具列表，不新增独立 IDE 或顶级导航路由。

建议列表形态：

```text
Linux 工具环境 · Debian
  Android 构建工具        [安装 / 已就绪 / 检查失败]
    Java/Kotlin、Compose、APK 打包和签名
  Android C/C++ 工具      [安装 / 已就绪 / 检查失败]
    NDK、CMake、Ninja、ndk-build
  APK 分析               [安装 / 已就绪]
    代码与资源查看；已装构建工具时支持回编译
```

Android 构建与 C/C++ 组件首轮支持 Debian。Alpine 不安装 glibc 包，不自动切换当前发行版；页面说明该组件需选择 Debian。用户原有 Alpine 分析能力继续按其真实支持范围展示。

两个构建组件分开安装以便用户控制下载量，但本次交付范围必须包含两者。NDK 候选版本处于预发布时，页面标注具体版本和状态，不把它写成稳定版。

下载前显示所需组件、下载体积与磁盘空间估算；SDK/NDK 许可在产品安装流程中由用户阅读接受并记录，不能以后台批量 `yes` 代替。复用现有后台执行与通知机制，支持取消、失败重试、阶段进度和明确的诊断信息。

## 6. 组件与版本管理

建立一份受版本控制的工具链清单：

- `android_build`：ARM64 JDK、SDK command-line tools、一个经验证的 SDK Platform/Build-Tools 组合、ARM64 aapt2/aidl/zipalign 等原生工具，以及 SDK 中的 D8/R8、apksigner 等 Java 组件。
- `android_native`：依赖 `android_build`，安装真正 ARM64 主机 NDK、CMake、Ninja、Make，满足 NDK 构建脚本实际需要的 Python 等依赖。
- Gradle 使用工程自身 Wrapper，遵守工程声明的 distribution 与校验信息；不安装全局“最新版 Gradle”覆盖 Wrapper。无 Wrapper 的工程明确提示补充，样例工程自带固定 Wrapper。
- JDK 与 NDK 根据工程约束和已验证组合选用，组件清单可以记录多个明确版本。不得自动重写用户的 `ndkVersion`、Gradle、AGP、Kotlin 或 Java toolchain 声明。
- 首批验证组合包含可运行现代 Java/Kotlin/Compose 与 JNI 样例的组合；小乐当前 JDK 25/AGP 9.5.2 工程作为额外回归，不把已有宿主构建成功当作此组件验收。

具体制品 URL、SHA-256、大小、源码 tag/commit、构建记录、许可证及兼容条件在实现的制品清单任务中核实锁定；未锁定的制品不能进入安装器。官方仅提供 SHA-1 时，先校验官方摘要，并对该官方制品计算、评审和锁定 SHA-256，运行时继续统一使用固定大小和 SHA-256 验证。

SDK 树必须包含所需的真实 metadata、Java JAR、资源及工具，不通过创建虚假 NDK 或仅放几个可执行文件的目录让 AGP 误判安装成功。第三方 ARM64 工具的源码版本与 SDK 声明版本分别记录，不用不实版本标签掩盖差异。

受管理的 SDK 不向模型承诺可任意使用 `sdkmanager --update`。构建前检查所需版本；不支持的版本明确失败并提供诊断。控制和验证 AGP 自动下载行为，避免其在后台引入 x86_64 NDK/CMake 或覆盖已校验的 ARM64 工具；不能仅靠环境变量假定自动下载不会发生。

## 7. 安装与激活

1. 在当前选定 Debian 后端上检查基础环境、基础工具、主机架构、真实页大小、存储和组件依赖。
2. 使用现有 `VerifiedArtifactDownloader` 下载到 App 可写 cache staging，验证大小和 SHA-256；不下载到可能属于 Root 的管理目录。
3. ZIP/TAR 解包拒绝路径逃逸，约束符号链接、解包总量与文件数量，并保留必要的可执行位和合法 NDK 链接。先检查和准备，再在对应后端激活。
4. 所有新目录放入该 rootfs 的 `/opt/xiaole/android`，例如 `versions/<bundle-id>/`，稳定 SDK 路径为 `/opt/xiaole/android/current/sdk`。缓存和 SDK 不进入公共存储。
5. 对待激活版本运行实际工具检查与最小构建验证。所有相关工具路径来自该版本，不混用旧版本和新版本。
6. 验证成功才原子切换 current 并写入带清单版本、后端和验证结果的就绪记录。失败保留原可用版本，清理本次 staging；升级不能在仍被构建使用时删除旧版本。
7. Android 构建与 native 分别记录状态。native 失败不抹去已可用的 Java/APK 功能，但整个“含 C/C++ 完整构建”交付仍未完成。

首次安装时做离线可执行工具与 C/C++ smoke；完整 Gradle 样例验收需要依赖下载，单独显示验证是否完成。禁止用“检查待执行”标记等同“完整构建已验证”。当前 rootfs、后端、版本记录变化时，旧验证结果不能直接套用。

## 8. 终端、Agent 与构建入口

增加可在普通终端与 Agent `environment=linux` 中使用的 `xiaole-android` 命令，负责以下明确职责：

- `doctor`：输出清单版本、架构、页大小、路径、组件状态及可复现的检查失败原因。
- `build`：使用当前目录或显式工程目录的 Gradle Wrapper，按参数传递目标 task；注入本次构建使用的 JDK、ANDROID_HOME、SDK 路径、AAPT2 override 等。
- `apktool`：在相应组件就绪时调用 Apktool 与已验证 ARM64 AAPT2，保留参数边界。
- `sign` / `verify`：调用已安装对齐、签名及校验工具；明确区分 debug 签名和用户选择的正式密钥。

这些是现有 shell 执行链中的命令，不新增一套模型构建调度器。长构建复用现有后台任务、取消、进程组、日志与执行通知，避免 Agent 回复结束导致任务停止。

构建配置只对该次执行生效，不改写工程配置、用户全局 Gradle 配置或覆盖现有 `/usr/local/bin/java`。通过命令参数、受管理启动脚本与必要的 Gradle init script 传递 SDK/JDK/native 路径；可行性阶段必须确认这些配置能在所选 AGP 版本中生效。若 AGP 必须依赖工程显式配置才能运行，给出具体诊断与修改建议，不静默改工程。

交互终端可以增加受管理的环境初始化脚本；因为 PRoot 清空环境，Agent 非交互调用必须仍由 `xiaole-android` 自己初始化，不能依赖登录 shell 的偶然状态。

就绪 profiles、实际版本、已验收能力、SDK 位置及受阻原因进入 `TerminalExecutionContext` 与模型提示。维持 `environment=linux` 协议。未就绪时模型能指出缺少哪个组件，不误用 Android/Bionic shell 或临时从宿主复制工具。

## 9. APK 回编译、签名与导出

保留“分析”和“构建”的独立组件关系。只有当前环境已安装兼容 AAPT2 并通过检查，才允许 Apktool 资源回编译；未安装时给出安装 Android 构建工具的明确提示。

分析组件升级后刷新旧 wrapper，避免仍被固定的拒绝逻辑阻断。Apktool 支持的 `--aapt` 参数和参数位置在实现时对锁定版本验证，路径有空格或特殊字符也要正确传递。

处理顺序：生成未签名 APK → zipalign → 签名 → apksigner verify → 报告最终产物。需要时检查 16 KB native library 对齐。签名后不可再修改 APK 字节。

debug 密钥可在本环境首次使用时生成并持久保存；不得在每次构建中重生成导致无法覆盖安装。正式签名使用用户自己的密钥，不复制小乐项目或其他 App 的签名材料；密码通过标准工具支持的受限文件或其他不进入参数/日志的渠道传递。构建目录、临时密码材料和导出文件的权限随所选后端处理。

产物保留工程正常输出路径，在终端结果中给出可访问路径，复用工作区导出。源码或 APK 位于模拟共享存储且无法满足构建文件权限/链接语义时，明确提示导入私有工作区，不暗中移动原始工程。用户安装 APK 走 Android 现有安装流程，本次不引入自动安装、ADB 或系统权限提升。

## 10. 清理与语义变更清单

按用户规则，以下项先列出，随本设计确认后只对相关项修改：

1. `LinuxApkAnalysisInstaller.APKTOOL_WRAPPER` 的无条件 build 拦截：改为检查当前环境真实构建能力并使用 ARM64 AAPT2。
2. APK 分析组件就绪 revision/验证：需要更新，以便用户主动升级时获得新 wrapper；不读取一次旧 marker 就宣称回编译可用。
3. `docs/AGENT_RUNTIME.md`、`docs/TECHNICAL.md` 等关于“官方 NDK Linux 主机仅 x86_64”的表述：替换为 r31 已有早期 ARM64 支持及实际小乐支持状态。
4. 分析页摘要、模型提示和第三方许可：按实际交付组件更新，不遗留“永远无法回编译”等过期说法。

不在本功能中顺带清理其他死代码，不删除旧 rootfs、用户缓存、工程数据，不保留与当前方案冲突的双重实现。旧安装尚未升级时的真实功能边界仍需准确呈现。

## 11. 验证与交付标准

### 逻辑与安装测试

覆盖制品架构/发行版选择、清单版本与依赖、下载/解包失败与取消、目录逃逸、原子激活、旧版本保留、存储不足、版本不匹配、特殊字符路径、模型能力描述及签名参数脱敏。更新已有 Apktool wrapper 测试，使其验证缺组件失败和具备组件后真实参数调用。

### 必须在小乐实际环境执行的验收

1. 从干净 Debian PRoot 开始，在 App UID 下安装两组组件；不能访问或依赖 AntiGem/Termux 的私有工具目录。
2. 运行 Java、AAPT2、aidl、zipalign、apksigner、clang、ld.lld、llvm-ar、CMake、Ninja、Make 检查并记录版本。
3. 构建 Java/Kotlin/Compose 样例 APK；验签并检查 Manifest、DEX、资源。
4. 构建 JNI C/C++ + CMake 样例，以及 ndk-build 样例；检查生成的 arm64-v8a ELF、目标 API、依赖与对齐，并确认 APK 中包含本次生成的库。
5. 对自有最小 APK 执行解码、修改字符串、回编译、对齐、签名、验签，检查修改确实进入最终 APK。
6. 验证正式密钥输入不进入日志或命令参数；debug 签名跨两次构建保持一致。
7. 覆盖下载中断/重试、安装取消、空间不足、工程指定不支持版本、后台构建取消和日志、工作区导出。
8. 4 KB 与 16 KB 页设备分别验证主机工具启动和 C/C++ 编译；没有对应设备时记录缺测，不能将该页大小标为已验收。对已知 r31 缺陷不得仅依赖 ELF 对齐检查。
9. chroot 使用同一套组件逻辑，但需在用户已授权且可用的 Root 测试设备验证，不能用 PRoot 结果冒充 chroot 通过。

软件回归沿用仓库当前测试通道，并执行相关单元测试、Kotlin 编译与 assembleDebug。当前工作区其他改动引起的失败单独报告，不回退用户修改。

下载、源码与工具启动验证没有完成前，不承诺安装体积、耗时、所有 AGP 工程兼容或 NDK 稳定性。完成定义是实际 APK 与 JNI 构建产物和验签证据，不是按钮、目录或 marker 已创建。

## 12. 实施顺序与开发方可自行决定的事项

实施顺序：锁定制品与小乐内运行可行性 → 工具链清单及安装激活 → 构建入口与 native 集成 → 回编译/签名闭环 → 页面和模型能力接线 → 真机验收与文档。

可由开发方自行决定：内部类拆分、安装进度类型、合适的磁盘预留阈值和解包上限、日志字数上限、低内存设备构建并发、首批样例的最小源码与 Gradle/AGP 组合。所有选定的精确工具版本必须在制品清单与验证记录中公开。

需要用户确认的是这份整体设计及第 10 节列出的相关语义变更，而不是每次实现细节。确认后编写实施计划并持续执行；只有新增范围或必须由用户选择的实际阻碍才另行询问。

## 13. 外部资料

- AndroidDevTools：<https://github.com/inferjay/AndroidDevTools>（资源导航，不是 ARM64 完整工具链）
- 官方 NDK 下载：<https://developer.android.com/ndk/downloads>
- r31 变更：<https://github.com/android/ndk/wiki/Changelog-r31>
- 官方主机 tag：<https://developer.android.com/ndk/guides/other_build_systems>
- 16 KB 页问题：<https://github.com/android/ndk/issues/2272>
- ARM64 AOSP SDK 工具：<https://github.com/lzhiyong/android-sdk-tools>
- SDK 工具发布：<https://github.com/lzhiyong/android-sdk-tools/releases>
- Termux NDK 参考：<https://github.com/lzhiyong/termux-ndk>
- Android Studio 主机要求：<https://developer.android.com/studio/install#linux>
- NDK/CMake 安装与版本选择：<https://developer.android.com/studio/projects/install-ndk>
- NDK CMake toolchain：<https://developer.android.com/ndk/guides/cmake>

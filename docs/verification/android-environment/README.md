# Android 环境补全验证记录

计划：`docs/superpowers/plans/2026-12-12-android-environment-completion.md`。状态截至 2026-12-13（Asia/Shanghai）。

## 基线与环境

- 执行 checkout：既有隔离 worktree `~/.local/share/opencode/worktree/d3addc/android-environment-completion`，当前 HEAD `c59e5ee3ab7914514e79e0fa98c845b1791defb4`，detached；不是原始主 checkout。
- 原始主 checkout 在检查时有 86 个 tracked changes、52 个 untracked files，主要为记忆系统/UI 改动；环境计划路径没有重叠修改。此 worktree 原有 Lumen/UI 审计与测试通道改动也予以保留，不回退、不覆盖。
- 本地 Android 只读信息：Android 17 / API 37、`aarch64`、`getconf PAGE_SIZE=4096`。16 KB 页设备未提供，不能据此宣称支持 16 KB。
- 开发测试可使用 glibc Ubuntu PRoot rootfs `/data/user/0/ai.antigem/files/usr/var/lib/proot-distro/containers/ubuntu/rootfs` 与 JDK 25。此为开发验证通道，不等价于小乐 App UID 的 Debian 环境。
- 小乐产品的 PRoot Debian/Alpine 和 chroot Debian/Alpine rootfs 路径在本次检查时均不存在。chroot/Root、真实 App UID 安装行为及 16 KB 验证未执行；未使用 Root、ADB 或 Shizuku。
- 当前全链测试入口：`bash scripts/full-test.sh --tests '<类名>'`。worktree 内 `scripts/proot-gradle.sh` 已从脚本路径解析 checkout，避免误测原主 checkout。定向增量验证也可用 `bash scripts/proot-gradle.sh --no-daemon -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" -PfullSuite=true :app:testDebugUnitTest --tests '<类名>'`。

## 当前任务看板

`commit` 为 `—` 表示未创建提交；本轮不自动提交或推送。证据均相对于仓库根目录。

| 任务 | 负责人/执行会话 | 状态 | commit | 测试/证据 | 阻碍/限制 |
| --- | --- | --- | --- | --- | --- |
| E00 | Codex CLI / android-environment-completion | 通过 | — | 本记录；F01–F14 审计复核；只读设备信息 | 无产品 chroot rootfs、无 16 KB 设备 |
| E01 | Codex CLI / android-environment-completion | 通过 | — | `RootShellTerminalControllerTest`、`SessionStatusProtocolTest`、`RootShellTerminalControllerCancellationTest`：18 项通过；旧分行协议红测复现 | 不代表 AI 已有 stdin 接管/交互接口 |
| E02 | Codex CLI / android-environment-completion | 通过 | — | `RootShellTerminalControllerTest`、`SessionOutputJournalTest`、`SessionStatusDecoderTest`、取消与协议回归：28 项通过；实际会话流式输出 65 MiB | 开发 PRoot 验证，非 App UID 用户环境验收 |
| E03 | Codex CLI / android-environment-completion | 通过 | — | `EnvironmentCapabilityStoreTest`（7）、`TerminalExecutionContextTest`（8）、`AgentPromptBuilderTest`（9）；rootfs marker migration、key 隔离/轮换、组件 revision 刷新、语义损坏/原子记录验证 | 实际 App UID/chroot 环境无设备 rootfs |
| E04 | Codex CLI / android-environment-completion | 通过 | — | `EnvironmentDoctorTest`（8）、`TerminalExecutionContextTest`（8）、`AgentPromptBuilderTest`（9）；三语资源处理、10 秒/120 秒预算、缺命令、Root 撤权、修订更新、输出脱敏和安装后检查接线 | 开发 PRoot 只验证 stub runner；真实安装环境 checks 缺测 |
| E05 | Codex CLI / android-environment-completion | 通过（逻辑测试） | — | `EnvironmentInstallCoordinatorTest` 8 项、`AgentExecutionServiceTest` 6 项、lease registry 5 项、stop queue 1 项及 Alpine/Debian/profile/APK 安装回归 | 通知 UI/离页 Activity lifecycle 真机未测；E07 activation 对账后续补齐 |
| E06 | Codex CLI / android-environment-completion | 通过（HTTP 合约测试） | — | `VerifiedArtifactDownloaderTest` 10 项与 APK/Alpine/Debian/rootless 安装回归 | 本地拦截/HTTP fixture，用户真实网络长断点续传未实测 |
| E07 | Codex / android-environment-completion | 已实现待验证 | — | 综合回归 28 类 196 项通过，含阶段传播、事务恢复、npm 真实归档与旧版本保留；Kotlin/资源处理/打包完成 | 真实 App UID/chroot 故障注入未执行；整条检查命令因现有 UI Lint 错误失败 |
| E08 | Codex / android-environment-completion | 已实现待验证 | — | 同轮 196 项通过；两发行版 profile/Java 维护、自定义源及 npm 配置保留、动作与 coordinator 回归通过 | 真实页面/Root 权限验收未执行；全局 Lint 2 项现有错误待处理 |
| E09 | Codex CLI | 未开始 | — | — | 产品 chroot rootfs 未安装/未验证 |
| E10 | Codex CLI | 未开始 | — | — | 依赖 B03/B04 与真实产物 |
| E11 | Codex CLI | 未开始 | — | — | — |
| E12 | Codex CLI | 未开始 | — | — | — |
| E13 | Codex CLI | 未开始 | — | — | 依赖 E02 日志接口 |
| E14 | Codex CLI | 未开始 | — | — | — |
| E15 | Codex CLI | 未开始 | — | — | — |
| E16 | Codex CLI | 未开始 | — | — | 小乐真实环境、chroot、16 KB 页缺测 |
| E17 | Codex CLI | 未开始 | — | — | 汇总阶段 |
| B01 | Codex CLI | 进行中 | — | [`toolchain-candidates.md`](toolchain-candidates.md) | 真实小乐环境、AGP 集成和 16 KB 验证缺测 |
| B02 | Codex CLI | 未开始 | — | — | — |
| B03 | Codex CLI | 未开始 | — | — | 依赖 B02 |
| B04 | Codex CLI | 未开始 | — | — | 依赖 B02/B03 |
| B05 | Codex CLI | 未开始 | — | — | 依赖能力状态接口 |
| B06 | Codex CLI | 未开始 | — | — | 需要真实 Compose/JNI 样例 |

### 2026-12-13 本次接续

- 用户确认由本会话接管 E07/E08；沿用现有隔离目录，保留检测到的并行修改。最新完整日志并未全绿：158 项中旧目录识别测试失败。恢复后先复核失败，不把先前 155 项通过扩展为最终验收。
- 首次恢复验证遇 Kotlin 增量缓存注册错误，测试未运行；改用本次命令参数关闭增量编译并使用 in-process compiler，不删除缓存、不修改项目配置。后续运行记录在同计划私有目录 `resume-maintenance-*.log`。
- 本轮新增 CMake 真实构建与最小 APK 打包证据，见 [`toolchain-candidates.md`](toolchain-candidates.md)。CMake/Ninja + 官方 ARM64 NDK 生成的新库已进入最小 APK，完成 AAPT2/D8、16 KB ZIP 对齐和 v1/v2/v3 验签。该证据只覆盖开发 PRoot 手工链路，不提前完成 B01/B03/B04/B06。
- 尚未开始 E09 产品修改；已记录工作区冻结、后端读取、摘要复核和 ZIP 安全边界，待维护回归收敛后推进。

## E01 验证摘录

- 先以旧格式将 `read` 命令和独立 `statusCommand(marker)` 分行写入 pipe；`SessionStatusProtocolTest` 按预期失败，实际输入与 marker 输出不一致。
- `RootShellTerminalController.runSessionCommand` 改为复用 `SessionStatusProtocol.commandLine()`；自然 shell 退出时标记并回收 session，且将自然失败与主动取消区分。
- 修复后用 glibc Ubuntu PRoot 增量运行三个定向测试类，18 项全部通过；`git diff --check` 通过。
- 本项只修复状态协议和退出语义，不宣称新增 Agent 交互输入能力。旧 `statusCommand` 仍被 `commandLine` 使用，没有删除兼容或死代码。

## E02 验证摘录

- 新增 `SessionOutputJournal`：每流保留最多 256 KiB 预览、游标分页、独立 generation、顺序落盘及丢失范围标记；单命令 stdout+stderr 共享 64 MiB 落盘预算。
- 新增 `SessionStatusDecoder`：按字节增量匹配 marker，不依赖预览大小；marker 切分、UTF-8 分片、异常不完整 marker 和写盘初始化失败均有测试。
- 持久会话现使用流式 capture；测试命令生成 65 MiB 输出，验证实际读满 `68,157,440` 字节、日志仅写 `67,108,864` 字节，并返回 `output_complete=false`/`OUTPUT_LIMIT` 与成功退出状态。
- 定向测试命令与退出码：`bash scripts/proot-gradle.sh --no-daemon -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" -PfullSuite=true :app:testDebugUnitTest --tests 'ai.xiaole.app.agent.terminal.RootShellTerminalControllerTest' --tests 'ai.xiaole.app.agent.terminal.SessionOutputJournalTest' --tests 'ai.xiaole.app.agent.terminal.SessionStatusDecoderTest' --tests 'ai.xiaole.app.agent.terminal.RootShellTerminalControllerCancellationTest' --tests 'ai.xiaole.app.agent.terminal.SessionStatusProtocolTest'`，退出码 0。

## E05 验证摘录

- `TerminalRuntime` 接收 `AppContainer.applicationScope`；warmup 创建唯一应用级 coordinator，持久任务记录放在 App 私有 `environment-install/tasks.json`。非终态重启标成 `INTERRUPTED`，不申请租约、不自动重放。
- coordinator 同时只接受一个受管安装；重复相同请求复用 task ID，不同请求返回 busy；启动必须先取得既有 `AgentExecutionService` lease，通知取消只取消所属 coroutine，最终释放对应 lease。阶段落盘、字节进度节流。
- 安装页不再启动持有安装的 `rememberCoroutineScope` Job；页面仅订阅 coordinator `StateFlow`，可离页后继续观察。安装 executor 使用提交时固定的 distribution/backend/rootfs/installationId，基础安装器提供 override 并避免改写用户当前 backend 设置。
- 安装结束调用相同 `EnvironmentDoctor` 做组件验证；验证失败不会报告安装已完成。chroot/PRoot 实际用户 Activity 导航、通知授权/停止 UI 留待真机，activation 中断对账由 E07 实现。

## E06 验证摘录

- `VerifiedArtifactDownloader` 将 `.part` 内容与原子 sidecar 绑定 artifact ID/version/URL/size/SHA-256；强 ETag 优先、Last-Modified 次之；无 validator 或换镜像从头开始。206 精确核对 Content-Range/If-Range，200 重置 partial，416 只对完整长度 partial 重验 hash；最终原子提升前仍复核全文件 SHA-256。
- 支持取消时 OkHttp `Call.cancel()`；已知空间不足时预检剩余下载量和 16 MiB 余量，空间未知不伪报失败；call timeout 按大小估算且限制 10–90 分钟。默认禁止无限请求挂起。
- `VerifiedArtifactDownloaderTest` 10 项通过，包含 Range/validator/镜像切换、416 合法与损坏 partial、空间预检、保留与定向删除、Call 取消断连；Alpine/Debian/APK/rootless 下载使用回归通过。

## E03 验证摘录

- `EnvironmentCapabilityStore` 使用 App 私有目录原子 JSON 记录，key 绑定发行版、backend、rootfs 路径及 installationId；读写记录包含 schemaVersion，结构或语义损坏返回 `CAPABILITY_RECORD_CORRUPT`，不能回报 PASSED。
- 旧 PRoot marker 明确映射为 `INSTALLED + NOT_CHECKED`；首次登记读取 marker 不改动 rootfs。基础 Alpine/Debian rootfs 重装成功后轮换 installationId，新的 key 不复用旧快照。chroot marker 不由 App UID 直接读取。
- 模型上下文继续保留 `environment=android/linux`，同时展示安装事实、checkState、版本和检查时间；不会对每轮提示执行探测。

## E04 验证摘录

- 页面主动检查与安装完成后的检查均调用 `EnvironmentDoctor`；检查只运行固定命令，不安装软件或监听端口，固定 rootfs/backend/identity；组件 10 秒、总预算 120 秒。
- 成功摘要只提取并清洗 `XIAOLE_VERSION:` 版本字段；失败只保存原因码与通用摘要，不把原始 guest stdout/stderr 写入能力记录。
- Doctor/能力快照/上下文/提示回归加 E01/E02 相关测试共 60 项通过；`:app:processDebugResources` 通过。诊断摘要不保存原始命令输出；模拟 ENOSPC 写入失败仍能解析退出状态。开发环境命令见本会话最终验证记录；未进行真实小乐 rootfs 检查。

## E07/E08 本次恢复推进记录

- 2026-12-13 恢复原隔离 checkout，上次的 E07 实现仍未收尾。新增故障测试先复现路径越界、保留名误作版本、切换后校验异常/取消/记录写入失败、用户 uv wrapper 被覆盖，以及 shell `mv` 跟随 current 目录链接的错误。
- current 切换和回滚改用 `mv -fT`；guest 操作使用 Linux 自带工具，不依赖 guest 中存在 Android BusyBox。回滚重新验证 journal 路径，取消时执行有界的不可取消恢复，并向上传递取消。恢复不删除任何版本目录。
- 安装宿主在 ACTIVATING/VERIFYING 阶段重启时先取得执行 lease 并进行 activation 对账；对账期间阻止新任务。环境 installationId 或 Root 条件变化时不操作原路径。对账后保持 INTERRUPTED，重新检查后才能判断整个组件完成。
- 组件页增加检查/修复/有更新时更新/取消；操作传入既有安装器，修复不受旧 ready marker 短路。已知归档下载字节和剩余空间分别显示，系统包下载及实际新增空间未知；不以解包预算冒充实际体积。
- 综合命令：`bash scripts/proot-gradle.sh --no-daemon -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" -PfullSuite=true :app:testDebugUnitTest --tests 'ai.xiaole.app.agent.terminal.linux.*' --tests 'ai.xiaole.app.agent.terminal.TerminalExecutionContextTest' --tests 'ai.xiaole.app.agent.model.AgentPromptBuilderTest' --tests 'ai.xiaole.app.agent.runtime.AgentExecutionServiceTest' --tests 'ai.xiaole.app.agent.runtime.ExecutionLeaseRegistryTest' --tests 'ai.xiaole.app.agent.runtime.ExecutionStopQueueTest' :app:processDebugResources`；21 类，155 项，0 failures/errors/skipped，退出 0。后续同版本修复目录与旧布局识别审查仍在继续，不能以本轮通过提前标为最终完成。
- 本次修正 E04 Python import 探针的 shell 引号；实际执行 Python 探针后确认失败，不再仅依赖 stub runner。版本提取测试期待值由旧占位名修正为 fixture 的 `12.3.4`。
- 清理候选（仅列出）：`PackageProfileUi.readyRes/debianReadyRes` 已不再被页面读取；固定版本“最新版”旧文案仍需统一；Node npm 全局可变目录尚未隔离出工具版本；`ManagedActivationRecordStore` 排版与重复 binding 校验待整理。保留所有用户旧版本与数据路径，未开展范围外删除。

### 本次续推（2026-12-13）

- 新增实际 shell 回归：APK wrapper 经含空格目录/符号链接调用、Debian 更新失败保留自定义源、Alpine 安装保留自定义源；3 项均先失败。随后补 Node 候选 PATH 和依赖顺序，9 项中 5 项按预期失败，4 项原修复入口回归通过。
- 已调整 Node 系统依赖安装顺序与候选 PATH、wrapper 的自身版本解析、受管理源精确识别；正在组合验证。首轮验证遇 Kotlin 增量缓存缺少 `EnvironmentCapabilityStore.class`，未运行测试；以 `-Pkotlin.incremental=false` 重新构建验证，不删除用户文件。
- 继续核查旧 rootfs helper 调用路径、npm 全局可变前缀及已有数据保留，E07/E08 仍为进行中。

### 本次接续验证（2026-12-13）

- 本会话继续使用上述隔离 worktree，并将会话工作目录切入此 checkout；没有在主 checkout 重做环境功能。
- `continue-maintenance-red.log`：7 项、3 项预期失败，复现 profile 修复调用旧 helper 和当前脚本入口缺失；其余候选 PATH、wrapper 固定版本和自定义源回归通过。
- `continue-prefix-red.log`：7 项、2 项预期失败。专用测试 runner 解决 Android SDK 内置 Commons Compress 与项目依赖的加载冲突后，真实 Node 归档解包到达缺少默认 prefix 的断言；Java 安装实际调用旧 helper 退出 127。
- 已将 profile/Java 维护入口接到当前受保护脚本，并在 Node staging 中设置 npm 内置默认 `prefix=/usr/local`。保留用户配置优先级、旧全局包和旧版本，不自动迁移。`continue-maintenance-green.log` 退出 0，4 类 20 项、0 failures/errors/skipped；真实 npm 配置加载器另验证默认 `/usr/local` 与用户 `/user/chosen` 覆盖成功。
- 审查还发现 Node/uv 激活阶段未从安装器传播到 coordinator；`continue-activation-progress-red.log` 已复现 1 项预期失败。已增加激活前回调、profile/UI 阶段映射，并保持激活状态直至 setup 完成，避免重启时因持久阶段仍为 `DOWNLOADING` 或退回 `CONFIGURING` 而跳过事务对账。
- 综合验证 `continue-environment-verification.log`：28 类、196 项，0 failures/errors/skipped；新增激活阶段传播用例通过。资源处理、Kotlin 编译和 `assembleDebug` 均完成，但整条命令因 `lintDebug` 失败退出 1，耗时 12m21s。E07/E08 标为“已实现待验证”，不表示全链验收通过。
- Lint 结果为 2 errors、629 warnings、4 hints：`CompanionLifeScreen.kt:244` 的 `NonObservableLocale`，以及 `DynamicToast.kt:123` 的 `RepeatOnLifecycleWrongUsage`。两文件与本 worktree HEAD 无差异，属于当前基线已有问题；本轮不修改伴侣页/Toast，也不添加 suppression 或 baseline 掩盖错误。
- 本轮已打包 `app/build/outputs/apk/debug/XiaoleAI-v4.0.0-debug.apk`，41,824,704 字节，SHA-256 `22ed4473df5d3dff02c34aae2c46371f4670714ab1a9f9fa27b3c595cdb9d090`。仅为隔离 worktree 的开发验证产物，不代表小乐用户环境/Root/16 KB 页验收完成；未安装或发布。
- 单独执行相同 JDK/PRoot 参数的 `:app:assembleDebug` 确认退出 0，日志 `continue-assemble.log`，44 秒、40 项任务均 up-to-date；APK 摘要未变。未因这次确认重复运行已通过的 196 项测试。

本轮综合命令（在本记录指定 worktree 执行）：

```bash
bash scripts/proot-gradle.sh --no-daemon \
  -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" \
  -PfullSuite=true -Pkotlin.incremental=false -Pkotlin.compiler.execution.strategy=in-process \
  :app:testDebugUnitTest \
  --tests 'ai.xiaole.app.agent.terminal.linux.*' \
  --tests 'ai.xiaole.app.agent.terminal.TerminalExecutionContextTest' \
  --tests 'ai.xiaole.app.agent.terminal.RootShellTerminalControllerTest' \
  --tests 'ai.xiaole.app.agent.terminal.RootShellTerminalControllerCancellationTest' \
  --tests 'ai.xiaole.app.agent.terminal.SessionStatusProtocolTest' \
  --tests 'ai.xiaole.app.agent.terminal.SessionStatusDecoderTest' \
  --tests 'ai.xiaole.app.agent.terminal.SessionOutputJournalTest' \
  --tests 'ai.xiaole.app.agent.model.AgentPromptBuilderTest' \
  --tests 'ai.xiaole.app.agent.runtime.AgentExecutionServiceTest' \
  --tests 'ai.xiaole.app.agent.runtime.ExecutionLeaseRegistryTest' \
  --tests 'ai.xiaole.app.agent.runtime.ExecutionStopQueueTest' \
  :app:processDebugResources :app:compileDebugKotlin :app:lintDebug :app:assembleDebug
```

清理自检：本轮替换 profile/Java 的旧 helper 执行路径，未保留两套维护分支；新增测试 runner 仅用于归档依赖加载。`readyRes/debianReadyRes`、三语“最新正式版”文案及记录类排版仍按审查清单保留，未擅自删除或扩大语义修改。自检范围为本轮维护代码及关联调用，不是全仓库清理完成声明。

## 证据约定

每条后续记录包含任务、代码版本、命令与退出状态、设备/后端/页大小、产物摘要和限制。实际产物可放入 `docs/verification/android-environment/` 子目录；开发机测试不能替代小乐 App UID、PRoot/chroot、真实 4 KB/16 KB 页验收。

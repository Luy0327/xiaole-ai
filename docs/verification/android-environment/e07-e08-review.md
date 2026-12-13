# E07/E08 审查与剩余边界

日期：2026-12-13。执行 checkout 为 `android-environment-completion` 隔离工作树。

## 本次已发现并处理

1. `mv -f next current` 跟随目录链接，未替换 current；真实 shell 测试复现，切换和恢复使用 `mv -fT`。
2. journal previousTarget 含 `..`，rollbackActiveVersion 未核对 currentLink；入口进行规范路径和保留名验证。
3. 激活后 verify 抛异常、取消或 journal 写入失败未回滚；恢复旧 current，取消继续向上传递。
4. uv wrapper 无所有权判断而覆盖用户文件；切换前验证受管理 wrapper，拒绝外部文件。
5. Debian guest 不保证安装 BusyBox；guest 脚本使用常规 Linux 工具，宿主 Root 解包继续使用原 BusyBox 逻辑。
6. APK rootless 直接复制到最终版本目录；改为独立 installing 目录完成权限设置后提升。
7. coordinator 重启不对账 activation；按原 key 取得 lease 后恢复，不重放安装，结束保持 INTERRUPTED。
8. repair 被旧 marker 短路且可能复用损坏版本；显式操作绕过 marker，修复/更新分配新目录，保留已有版本。
9. Python doctor 探针引号错误；真实执行 Python 探针复现后修复。版本测试的占位期待值改为输入 fixture 的版本。
10. 本轮回归发现旧 APK `current` 目录检查生成空 `else`，POSIX shell 报 `fi unexpected`；补入空操作，已在本轮综合 196 项回归中通过。

## 尚待核实的实现边界

- Node 的候选 PATH 与 libatomic1 预检顺序回归已通过；真实 App UID 安装条件仍待验收。
- 新 Node staging 的 npm 默认可变前缀 `/usr/local` 已验证，用户配置优先级保持；旧版本的全局包保留原位，不自动搬迁，需用户主动修复/更新并按需重新安装工具。
- APK wrapper 自身版本解析已通过带空格目录和入口符号链接的实际 shell 回归；真实运行中升级仍待设备验收。
- App 维护入口已改为当前受保护脚本；Debian 失败路径、Alpine 成功路径、两种发行版的 profile 和 Java 维护保留自定义源回归均已通过。用户手动运行旧磁盘 helper 的行为未改变。
- `PackageProfileUi.readyRes/debianReadyRes` 读取者已消失；固定版本“最新版”旧文案待统一。按用户规则列清单，未作范围外删除。

## 本轮恢复核实

- `e07-e08-final.log` 实际结果是 158 项中 1 项失败，失败用例为 `inspectionRecognizesLegacyCurrentDirectoryForRollback`；不是最终通过证据。
- 已定位到 `inspectionCommand` 为 apk-analysis 生成空 `else` 分支，POSIX shell 在执行前就报语法错误。当前轮次保留这个失败用例验证修复。
- Node PATH、软件源保留、wrapper 固定版本与依赖先行的代码已有后续改动，须以本轮重新运行的结果为准。新增 Node 归档准备行为测试，验证默认 npm prefix 独立于版本、用户 `.npmrc` 与旧全局包不被修改。
- 首次恢复测试在 Kotlin 增量编译阶段因 `source-to-classes.tab is already registered` 失败，没有运行用例；XML 中仍是旧红测结果。当前仅在验证命令加 `-Pkotlin.incremental=false -Pkotlin.compiler.execution.strategy=in-process`，不改项目配置、不清理用户/全局缓存。
- 后续接线审查候选：已有环境可能仍执行磁盘上旧版 `xiaole-apt/xiaole-apk` helper，不能仅改新安装时生成的脚本就宣称修复入口已保护自定义源；需补真实调用路径测试并处理。
- 本轮额外核查：DSH 已有 profile，由插件宿主入口安装，不在当前环境页三项 profile 列表；其独立宿主维护接线仍需后续核查，本轮不新增页面入口。旧环境安装的 helper 不会随 App 更新自动换新，维护调用需要直接使用本次受控脚本，不能继续调用旧的改源 helper。
- 接管后 `resume-maintenance-red2.log`：旧目录识别 7 项全部通过；维护 shell 5 项中，新增“当前脚本而非旧 helper”用例按预期失败（退出 127）；归档测试触发 Commons Compress 链接错误，未触达 prefix 断言。已检查 Android 16/17 的 Robolectric SDK JAR 都内含同名 Commons Compress 类，与项目依赖 1.28.0 的方法签名不同，需在测试加载边界解决，不能据该错误修改生产解包器。

### 本次接续的实测（2026-12-13）

- `continue-maintenance-red.log`：7 项中 3 项按预期失败；两种发行版的实际 profile 修复路径仍调用旧 helper，单独的当前脚本入口退出 127。4 项候选 PATH、wrapper 与直接脚本保留源配置回归通过。
- 为归档测试使用专用 `ArchiveDependencyTestRunner`，只将 `org.apache.commons.compress` 交给项目依赖加载；未修改生产解包器或全局依赖。`continue-prefix-red.log`：真实 Node 解包完成后，npmrc 因缺少 `prefix=/usr/local` 触发断言失败；Java 维护实际 shell 因旧 helper 不存在退出 127。该轮共 7 项、2 项失败。
- 已接线当前受保护脚本到 profile 与 Java 安装入口，并在 Node staging 中配置内置 npm 默认前缀；用户 `.npmrc` 和既有版本不作迁移。`continue-maintenance-green.log` 退出 0，4 类 20 项、0 failures/errors/skipped；真实 npm 配置加载器另验证默认值及用户覆盖。当前尚不标为最终完成。
- 接线复查另发现：Node/uv 激活期间 profile 进度仍为 `DOWNLOADING`，进程死亡时 coordinator 可能跳过 E07 对账。`continue-activation-progress-red.log` 已复现该行为；已增加激活前回调并保持 `ACTIVATING` 到 setup 完成，新增用例已在综合回归通过。APK 分析原已单独报告 `ACTIVATING`。

### 综合验证结果

`continue-environment-verification.log`：28 类 196 项、0 failures/errors/skipped；资源处理、Kotlin 编译与 APK 打包完成。整条命令因全局 Lint 失败退出 1：2 errors、629 warnings、4 hints。错误为 `CompanionLifeScreen.kt:244` 的 `NonObservableLocale` 和 `DynamicToast.kt:123` 的 `RepeatOnLifecycleWrongUsage`；两文件与 HEAD 无差异。本轮不扩展修改 UI 基线或屏蔽 Lint。

因此 E07/E08 状态为“已实现待验证”。这轮指定范围测试全部通过，不等于全仓库测试、全局 Lint 或真机矩阵通过。

后续独立 `:app:assembleDebug` 确认退出 0（`continue-assemble.log`，44 秒），APK 摘要与综合命令产物一致；没有重新运行相同测试。

复核范围与保留项：本轮检查了维护脚本的参数引用、staging 内 npm 配置、旧目录保留及激活阶段接线；没有替代整个分支的独立审查。旧 rootfs 上用户直接手动运行的磁盘 helper 仍是原文件，本轮只保护 App 的受管理组件入口。旧 Node 版本中的全局工具保留原位，不自动迁移；用户需主动修复组件或按自己的前缀重新安装所需全局包。主 checkout 的记忆/UI 修改保持原样。

这些项目未因定向测试通过而视为解决。App UID 的 PRoot/chroot、页面离开/通知停止、进程强停、16 KB 页设备仍未实际验收。

## 本轮清理候选（暂不删除）

- `PackageProfileUi.readyRes/debianReadyRes` 及仅为其服务的 ready 文案：已由实际检查状态展示替代。
- 三语 `linux_apk_tools_summary`、Python/Node summary 仍称“最新正式版/latest stable”；当前下载清单实际锁版本，应改为受管理版本并展示检查所得版本。
- `ManagedActivationRecordStore` 排版与 binding 重复所有权判断：可读性整理，未混入本轮语义修复。

本轮修复仅替换清单中已列出的 E07/E08 错误执行路径，未删除旧版本、用户 npm 全局工具或自定义源配置。

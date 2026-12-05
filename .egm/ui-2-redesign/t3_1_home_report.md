# T3.1 P10 主页实现报告

## 本次交付

- 增加主页只读 UI 模型、在场/自主模式/注意力聚合/待确认顺序/未读完成和快捷指令纯投影。
- 增加 `AgentHomeDashboardScreen`，包含在场区、队头待确认、固定单张运行聚合卡、可见停止入口、停止全部范围确认、未读完成堆叠与预填快捷指令。
- `AgentHomeScreen` 以可选 `dashboardState` / `dashboardActions` 暴露主页表面，旧聊天屏默认路径不变。
- 新增英文、简中、繁中独立资源：`values/ui2_home_strings.xml`、`values-b+zh+Hans/ui2_home_strings.xml`、`values-b+zh+Hant/ui2_home_strings.xml`（项目的繁中实际目录为 `values-b+zh+Hant`）。

## TDD 记录

- **RED**：`./gradlew :app:testDebugUnitTest --tests ai.xiaole.app.ui.state.AgentHomeProjectionTest --console=plain`。
  - 观察到新增测试引用的 `HomeRunStatus`、`HomeRunUi`、`HomeDashboardProjection` 均未定义。
  - 同一次编译还因并行工作区中的其他代理未完成代码而报错（例如 `AgentExecutionServiceTest`、`TaskInboxScreen.kt`）；因此这是含全模块编译噪声的 RED，不是隔离测试运行。
- **GREEN**：未能实际达成，不能声称测试通过。
  - 之后 `:app:testDebugUnitTest --tests ai.xiaole.app.ui.state.AgentHomeProjectionTest` 分别遇到 Gradle 并发输出目录 `NoSuchFileException`，以及全模块 Kotlin 编译错误，测试任务未运行到断言阶段。
  - 最近一次 `:app:assembleDebug` 在全模块编译失败，错误来自其他代理修改的 `AgentChatBody.kt`（缺 `pendingDecisions` / 决策回调）、`DecisionInlineCard.kt`（缺 `material3` 依赖及相应类型/符号）、`AgentAppState.kt`（`AgentRunCheckpointStore` 未解析等）。该命令没有报告本任务主页文件的编译错误，但全模块未通过。
  - 环境/并行构建异常：一次 `compileDebugKotlin` daemon 收到 stop 命令；一次 KSP cache `NoSuchFileException`。这不是 Robolectric 测试失败，不能据此声称 Robolectric 签名或通过。
- **严格 TDD 缺口**：由于全模块测试/编译被并行改动阻断，除最初聚合用例观察到缺少类型外，其余新增队列、在场、自主模式、未读完成、快捷指令和 Runtime 映射测试没有逐个完成 RED→GREEN；这些不能记为按要求通过的 TDD 循环。

## 修改文件

- `app/src/main/kotlin/ai/xiaole/app/ui/model/AgentHomeUiState.kt`
- `app/src/main/kotlin/ai/xiaole/app/ui/screens/home/AgentHomeScreen.kt`
- `app/src/main/kotlin/ai/xiaole/app/ui/screens/home/AgentHomeDashboardScreen.kt`
- `app/src/main/kotlin/ai/xiaole/app/ui/screens/home/AgentHomeDashboardActions.kt`
- `app/src/main/kotlin/ai/xiaole/app/ui/state/AgentHomeDashboardProjection.kt`
- `app/src/test/kotlin/ai/xiaole/app/ui/state/AgentHomeProjectionTest.kt`
- `app/src/main/res/values/ui2_home_strings.xml`
- `app/src/main/res/values-b+zh+Hans/ui2_home_strings.xml`
- `app/src/main/res/values-b+zh+Hant/ui2_home_strings.xml`

## 生产接线与未解决风险

- `HomeDashboardProjection.activeRun` 接受现有 `AgentRuntimeWire.ActiveRunSnapshot`，将 Runtime phase 投影为 P10 状态；停止请求以独立 `stopping` 标记显示，未把它伪装成终态。`DeviceTaskProjection` 本身只提供任务键，不含主页所需的状态/标题/节点进度/未读记录，故本次未把键投影误称为完整事实接线。
- `AgentHomeDashboardActions` 为宿主留出导航、Runtime 停止、决策延后、完成已读/打开、权限设置与快捷指令预填回调。`AppRoot` 尚未传入 `dashboardState` / `dashboardActions`，主页目前不能作为生产默认首屏；跨域的 P10 首页事实汇总和路由/执行接线留给主会话。
- 现有 `PendingDecision` 不含风险、可逆性、创建时间；主页模型对此使用 nullable 字段，不编造这些元数据。无时间戳时保留事实源顺序。
- Runtime active snapshot 不含任务标题、当前节点、已执行步数或停止中标记；生产汇总器需从对应 Runtime/RunStore/归档事实源补齐，仅展示真实存在的值。完成记录未读仍由宿主 ACK/已读状态源管理，主页不做本地乐观清除。
- 快捷指令只调用 `onPrefillShortcut(prompt)`；宿主必须接成 P20 草稿填充，而不是直接提交。
- 本地测试尚未达到 GREEN，全模块 `assembleDebug` 未通过；需要其他并行 T3 文件修复/接线后重跑 `AgentHomeProjectionTest` 与 `assembleDebug`。

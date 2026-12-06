# Eta 主界面改造 P0：导航与入口 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把启动根路由改为对话、移除底部五栏与分栏返回栈，并让任务收件箱、能力目录、自主授权、设置在对话、抽屉与设置路径上全部可达。

**Architecture:** 导航从“五个顶层栏 + 分栏返回栈”改为“单栈 + 对话为根”。旧五栏路由对象保留为重定向入口，保证已保存的旧返回栈与旧深链不会因反序列化未知路由而失败；旧页面实现本期删除。会话抽屉与顶栏作为对话的宿主入口，任务收件箱获得独立路由。待确认通知的补发对账从被删除的看板移到前台恢复与收件箱触发。

**Tech Stack:** Kotlin、Jetpack Compose、Miuix KMP（`NavDisplay` / `NavBackStack`）、Robolectric、JUnit4。

**Spec:** `docs/superpowers/specs/2026-12-06-eta-ui-deep-rework-design.md`（§6 信息架构、§7.1 导航骨架、§7.2 对话首页、§10 分期 P0、§13 与旧文档的关系）

## Global Constraints

- 不改 Agent 执行循环、工具权限、Provider 协议与手机操作合同。
- 不新增依赖；本仓库没有 Compose 测试框架，UI 断言沿用 Robolectric + 语义树。
- 新增文案必须同时写入 `app/src/main/res/values/`、`values-b+zh+Hans/`、`values-b+zh+Hant/`；`androidResources.localeFilters` 只含 `en`、`b+zh+Hans`、`b+zh+Hant`。
- lint 为 `abortOnError = true` 且无基线：新增资源不得留下未使用键或缺失翻译。
- 保留 `ui/state/AgentHomeDashboardProjection.kt` 及其测试（后续分期复用其排序与聚合纯函数）。
- 旧五栏路由对象（`Dashboard`、`Workbench`、`ToolCatalog`、`Security`、`Profile`）本期不删除，只改为重定向入口；页面实现按任务删除。
- 每个任务结束时 `:app:compileDebugKotlin` 必须通过；纯 JVM 导航测试用 `./gradlew :app:testDebugUnitTest --tests '<类名>'`，涉及 Room/SQLite 的测试用 `scripts/proot-gradle.sh :app:testDebugUnitTest --tests '<类名>'`。
- 只在本地提交，不推送。

## Review Focus

- 进程重建后恢复的返回栈必须以对话为根，且保留完整子页栈。→ Task 1 测试。
- 通知与外部深链冷启动时，栈必须是“对话 → 目标页”，返回到对话而不是直接退出应用。→ Task 1 测试。
- 删除看板后，待确认通知的补发对账不能丢：应用被杀重启后待确认仍要能补发。→ Task 3 测试。
- 已保存的旧返回栈或旧深链里含 `Dashboard`/`Workbench` 等路由时不能崩溃，应落到新目标。→ Task 2 测试。
- 从抽屉进入子页再返回时，抽屉开合状态与搜索词应保持。本计划不改动 `pushRoute` 的抽屉状态保留逻辑；该行为的自动化回归留到 P5 引入 UI 测试基建时补。

---

### Task 1: 单栈导航核心与对话根路由

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/navigation/AgentNavigator.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppShell.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/navigation/AgentNavigatorTest.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/navigation/AgentNavigationRestorationTest.kt`

**Interfaces:**
- Consumes: 现有 `AppRoute`（本任务不改路由集合）。
- Produces: `AgentNavigator(backStack: NavBackStack)` 单参构造；`push(route: AppRoute)`、`replace(route: AppRoute)`、`pop(): Boolean`、`popToChat()`、`onDeepLink(route: AppRoute)`。移除 `selectTopLevel`、`isTopLevel`、`topLevelRoot`、`savedSectionStacksJson`、`SavedSectionStack`、`onSavedStacksChanged`。`AgentAppShell` 不再接收 `onTopLevelSelected`；`TopBarOverflowMenu` 新增 `onOpenSettings: () -> Unit`。

- [ ] **Step 1: 写失败测试（重写 `AgentNavigatorTest`）**

用以下五个用例替换现有全部用例：

```kotlin
@Test fun singleStackKeepsPushOrder()
@Test fun popAtRootReturnsFalse()
@Test fun popToChatResetsStackToChat()
@Test fun deepLinkLandsOnChatThenTarget()
@Test fun pushDoesNotDuplicateSameRoute()
```

断言要点：`push` 按顺序追加且同一路由不重复；`pop()` 在栈长为 1 时返回 `false`、栈长大于 1 时弹出并返回 `true`；`popToChat()` 后栈等于 `listOf(AppRoute.Chat)`；`onDeepLink(AppRoute.TaskDetail("scheduled_task","t-1"))` 后栈等于 `listOf(AppRoute.Chat, AppRoute.TaskDetail("scheduled_task","t-1"))`，`onDeepLink(AppRoute.Chat)` 后栈等于 `listOf(AppRoute.Chat)`。

- [ ] **Step 2: 运行测试确认失败**

Run: `./gradlew :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.navigation.AgentNavigatorTest'`
Expected: FAIL（`selectTopLevel`/`savedSectionStacksJson` 仍存在或新语义未实现）。

- [ ] **Step 3: 改写 `AgentNavigator` 为单栈**

按 Interfaces 的签名实现；`onDeepLink` 语义为清空后写入 `[Chat]` 或 `[Chat, route]`；删除分栏栈映射与 `SavedSectionStack`。`AgentNavigationRestorationTest` 的 `rememberNavBackStack<AppRoute>(AppRoute.Dashboard)` 改为 `AppRoute.Chat`，断言列表首项改为 `AppRoute.Chat`。

- [ ] **Step 4: 改壳层与根组件**

`AgentAppShell`：删除 `TopLevelNavigationBar` 与 `bottomBar` 条件；顶栏条件改为“当前路由不是 `AppRoute.Settings` 就画 `AgentTopBar`”；`TopBarOverflowMenu` 增加「设置」菜单项并接 `onOpenSettings`；`titleForRoute` 对五个旧顶层路由返回空串。
`AgentAppRoot`：初始栈改为 `rememberNavBackStack<AppRoute>(AppRoute.Chat)`；删除 `savedSectionStacks` 状态与双参构造；删除 `onTopLevelSelected` 传参；`requestedDecision`、`openSpeechSettings`、`openTerminal` 三处改用 `navigator.onDeepLink(...)`。

- [ ] **Step 5: 运行测试与编译**

Run: `./gradlew :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.navigation.AgentNavigatorTest' --tests 'ai.xiaole.app.ui.navigation.AgentNavigationRestorationTest'`
Expected: PASS。
Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 6: 提交**

```bash
git add app/src/main/kotlin/ai/xiaole/app/ui/navigation/AgentNavigator.kt app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppShell.kt app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt app/src/test/kotlin/ai/xiaole/app/ui/navigation/
git commit -m "refactor(ui): 导航改为单栈并以对话为根"
```

---

### Task 2: 任务收件箱独立路由与旧五栏重定向

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/navigation/AppRoute.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/navigation/AppRouteSerializationTest.kt`

**Interfaces:**
- Consumes: Task 1 的 `navigator.onDeepLink` / `navigator.replace`。
- Produces: `AppRoute.TaskInbox`（`data object`）。`AgentAppRoot` 中 `entry<AppRoute.TaskInbox>` 复用原 `Workbench` entry 的收件箱装配与回调；`Dashboard`→`AppRoute.Chat`、`Workbench`→`AppRoute.TaskInbox`、`Security`→`AppRoute.Settings`、`Profile`→`AppRoute.Settings` 的重定向 entry；`ToolCatalog` 保持能力目录页面但不再是顶层入口。

- [ ] **Step 1: 写失败测试**

在 `AppRouteSerializationTest.allRoutesRoundTripWithMiuixNavJsonConfiguration` 的路由列表中加入 `AppRoute.TaskInbox`、`AppRoute.Autonomy`、`AppRoute.CapabilityDetail("cap")`、`AppRoute.DecisionDetail(decisionId = "d", taskId = "t", runId = "r")`、`AppRoute.CompanionLife`、`AppRoute.CompanionRelationships`、`AppRoute.CompanionPersonMemory`。

- [ ] **Step 2: 运行测试确认失败**

Run: `./gradlew :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.navigation.AppRouteSerializationTest'`
Expected: FAIL（`AppRoute.TaskInbox` 未定义）。

- [ ] **Step 3: 新增路由并接线**

`AppRoute` 增加 `data object TaskInbox : AppRoute`。
`AgentAppRoot`：把原 `entry<AppRoute.Workbench>` 的收件箱内容整体移到 `entry<AppRoute.TaskInbox>`，`onBack` 改为 `::popRoute`；`Dashboard`、`Workbench`、`Security`、`Profile` 四个 entry 改为只渲染一个 `LaunchedEffect { navigator.replace(target) }`（target 按 Interfaces），不渲染旧页面；`ToolCatalog` entry 保留 `CapabilityCatalogScreen`，`onBack` 改为 `::popRoute`。

- [ ] **Step 4: 运行测试与编译**

Run: `./gradlew :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.navigation.AppRouteSerializationTest'`
Expected: PASS。
Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 5: 提交**

```bash
git add app/src/main/kotlin/ai/xiaole/app/ui/navigation/AppRoute.kt app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt app/src/test/kotlin/ai/xiaole/app/ui/navigation/AppRouteSerializationTest.kt
git commit -m "feat(ui): 任务收件箱独立路由并重定向旧五栏"
```

---

### Task 3: 待确认对账与抽屉任务入口

**Files:**
- Create: `app/src/main/kotlin/ai/xiaole/app/ui/state/PendingDecisionReconciler.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/components/pane/ConversationSidePaneScaffold.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/components/pane/ConversationPanePanel.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/state/PendingDecisionReconcilerTest.kt`

**Interfaces:**
- Consumes: `AgentRunCheckpointStore.list(context): List<AgentRunCheckpointStore.Checkpoint>`、`AgentRunCheckpointStore.findPendingDecision(events): PendingDecision?`、`AgentUiHandoffPayload.from(payload)`、`PendingDecisionNotice(decisionId, taskId, runId, actionScope, risk, conversationId, destination)`、`PendingDecisionNotificationCenter.present(context, notices)`（均已存在）。
- Produces: `internal object PendingDecisionReconciler { fun buildNotices(checkpoints: List<AgentRunCheckpointStore.Checkpoint>): List<PendingDecisionNotice>; suspend fun reconcile(context: Context): Int }`；`reconcile` 读真实 checkpoint、调用 `buildNotices`、`present` 后返回通知数量。`ConversationSidePaneScaffold` 与 `ConversationPanePanel` 新增参数 `onOpenTaskInbox: () -> Unit` 与 `taskAttentionCount: Int`。

- [ ] **Step 1: 写失败测试**

`PendingDecisionReconcilerTest`（纯 JVM，只测 `buildNotices`）断言：
- 空列表返回空列表；
- 有会话 ID 的 checkpoint 产出 `destination == DecisionDestination.CONVERSATION` 且 `conversationId` 非空；
- 无会话 ID 且 `taskId` 非空时 `destination == DecisionDestination.SCHEDULED_TASK`；
- 多个 checkpoint 含同一 `decisionId` 时结果按 `decisionId` 去重。

- [ ] **Step 2: 运行测试确认失败**

Run: `./gradlew :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.state.PendingDecisionReconcilerTest'`
Expected: FAIL（`PendingDecisionReconciler` 未定义）。

- [ ] **Step 3: 实现对账器**

`buildNotices` 按 Interfaces 语义实现（`findPendingDecision` 取未裁决项，`actionScope` 取决策的 `actionScope`，`conversationId` 取 `AgentUiHandoffPayload.from(checkpoint.handoff.payload).conversationId` 空白则 null）。`reconcile` 在 IO 读取 `AgentRunCheckpointStore.list(context)`、调用 `buildNotices`、`PendingDecisionNotificationCenter.present(context, notices)` 并返回 `notices.size`。重复发布的去重由既有通知台账负责，不在本任务新增。

- [ ] **Step 4: 接线**

`AgentAppRoot`：在已有的 `ON_RESUME` 生命周期回调里调用 `PendingDecisionReconciler.reconcile(context)` 并把返回数量写入 `taskAttentionCount` 状态；进入 `AppRoute.TaskInbox` 时也调用一次。
`ConversationSidePaneScaffold` / `ConversationPanePanel`：在「工作台」条目中加入「任务」入口，回调 `onOpenTaskInbox`；`taskAttentionCount > 0` 时在该条目右侧显示计数。

- [ ] **Step 5: 运行测试与编译**

Run: `./gradlew :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.state.PendingDecisionReconcilerTest'`
Expected: PASS。
Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 6: 提交**

```bash
git add app/src/main/kotlin/ai/xiaole/app/ui/state/PendingDecisionReconciler.kt app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt app/src/main/kotlin/ai/xiaole/app/ui/components/pane/ app/src/test/kotlin/ai/xiaole/app/ui/state/PendingDecisionReconcilerTest.kt
git commit -m "feat(ui): 待确认对账移到前台恢复并补抽屉任务入口"
```

---

### Task 4: 设置页补齐三条入口

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/screens/settings/SettingsScreen.kt`
- Create: `app/src/main/res/values/ui2_p0_strings.xml`
- Create: `app/src/main/res/values-b+zh+Hans/ui2_p0_strings.xml`
- Create: `app/src/main/res/values-b+zh+Hant/ui2_p0_strings.xml`

**Interfaces:**
- Consumes: `AppRoute.TaskInbox`、`AppRoute.ToolCatalog`、`AppRoute.Autonomy`（均已存在）。
- Produces: 三个新文案键 `ui2_p0_entry_task_inbox`、`ui2_p0_entry_capabilities`、`ui2_p0_entry_autonomy`（三语）。

- [ ] **Step 1: 新增三语文案**

三个文件各定义上述三个键，英文、简体、繁体各一份。

- [ ] **Step 2: 在设置页加入口**

在 `SettingsScreen` 的「扩展」分组加入「任务收件箱」→ `AppRoute.TaskInbox` 与「自主与授权」→ `AppRoute.Autonomy`；在「工具」分组加入「能力目录」→ `AppRoute.ToolCatalog`。均用 `ArrowPreference`。

- [ ] **Step 3: 编译与 lint**

Run: `./gradlew :app:compileDebugKotlin :app:lintDebug`
Expected: BUILD SUCCESSFUL（lint 无未使用资源或缺失翻译错误）。

- [ ] **Step 4: 提交**

```bash
git add app/src/main/kotlin/ai/xiaole/app/ui/screens/settings/SettingsScreen.kt app/src/main/res/values/ui2_p0_strings.xml app/src/main/res/values-b+zh+Hans/ui2_p0_strings.xml app/src/main/res/values-b+zh+Hant/ui2_p0_strings.xml
git commit -m "feat(ui): 设置页补任务、能力与授权入口"
```

---

### Task 5: 删除旧页面实现与旧五栏文案

**Files:**
- Delete: `app/src/main/kotlin/ai/xiaole/app/ui/screens/home/AgentHomeDashboardScreen.kt`
- Delete: `app/src/main/kotlin/ai/xiaole/app/ui/screens/home/AgentHomeDashboardActions.kt`
- Delete: `app/src/main/kotlin/ai/xiaole/app/ui/state/AgentHomeDashboardFacts.kt`
- Delete: `app/src/main/kotlin/ai/xiaole/app/ui/screens/dashboard/CapabilityHubScreen.kt`
- Delete: `app/src/main/kotlin/ai/xiaole/app/ui/screens/dashboard/DashboardScreen.kt`
- Delete: `app/src/test/kotlin/ai/xiaole/app/ui/screens/dashboard/DashboardSnapshotTest.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/screens/home/AgentHomeScreen.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/model/AgentHomeUiState.kt`
- Modify: `app/src/main/res/values/strings.xml`、`values-b+zh+Hans/strings.xml`、`values-b+zh+Hant/strings.xml`

**Interfaces:**
- Consumes: Task 2 已把旧五栏 entry 改为重定向，Task 3 已把对账迁出。
- Produces: 无新增接口。`AgentHomeScreen` 去掉 `dashboardState`/`dashboardActions` 参数。

- [ ] **Step 1: 删除文件并清理引用**

删除上列文件；`AgentHomeScreen` 移除看板分支与相关参数；`AgentAppRoot` 移除对已删类型的 import 与引用。`ui/model/AgentHomeUiState.kt` 与 `ui/state/AgentHomeDashboardProjection.kt` 保持不变（投影仍被后续分期复用）；仅当编译报错时删除确无引用的声明。

- [ ] **Step 2: 删除旧五栏文案键**

删除三个语言目录中的 `route_dashboard`、`route_workbench`、`route_tool_catalog`、`route_security`、`route_profile`。

- [ ] **Step 3: 编译与 lint**

Run: `./gradlew :app:compileDebugKotlin :app:lintDebug`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 4: 运行导航与投影测试**

Run: `./gradlew :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.navigation.*' --tests 'ai.xiaole.app.ui.state.AgentHomeProjectionTest'`
Expected: PASS。

- [ ] **Step 5: 提交**

```bash
git add -A app/src/main/kotlin/ai/xiaole/app/ui app/src/main/res/values app/src/main/res/values-b+zh+Hans app/src/main/res/values-b+zh+Hant app/src/test/kotlin/ai/xiaole/app/ui
git commit -m "refactor(ui): 删除旧看板与五栏页面实现"
```

---

### Task 6: 文档与台账同步

**Files:**
- Modify: `docs/TECHNICAL.md`
- Modify: `.egm/ui-2-redesign/implementation_tasks.md`
- Modify: `.egm/ui-2-redesign/design_draft.md`
- Modify: `.egm/ui-2-redesign/concepts_brief.md`
- Modify: `.egm/xiaole-ai/design_draft.md`
- Modify: `.egm/xiaole-ai/concepts_brief.md`
- Modify: `.egm/stage1-3/design_draft.md`
- Modify: `.egm/stage1-3/concepts_brief.md`

**Interfaces:**
- Consumes: 本计划 Task 1–5 的最终路由与入口形态。
- Produces: 无代码接口。

- [ ] **Step 1: 改写 `docs/TECHNICAL.md` 的导航段落**

把“可保存路由栈”“首页聊天”“首页顶栏”改写为：根导航为单栈、对话为根路由、左侧会话抽屉与顶栏溢出菜单的入口清单。

- [ ] **Step 2: 重写实施台账**

`.egm/ui-2-redesign/implementation_tasks.md` 改为按设计稿 §10 的 P0–P5 分期列出任务，P0 标已完成，删除已过期的“未接线”结论，并注明 T3.7 编号与 `t3_7_runtime_decision_report.md` 的冲突。

- [ ] **Step 3: 标注被取代的旧文档**

在 `.egm/ui-2-redesign/design_draft.md`、`.egm/ui-2-redesign/concepts_brief.md`、`.egm/xiaole-ai/design_draft.md`、`.egm/xiaole-ai/concepts_brief.md`、`.egm/stage1-3/design_draft.md`、`.egm/stage1-3/concepts_brief.md` 文件头各加一行：导航与首页相关条款已被 `docs/superpowers/specs/2026-12-06-eta-ui-deep-rework-design.md` 取代，其余章节继续有效。

- [ ] **Step 4: 提交**

```bash
git add docs/TECHNICAL.md .egm
git commit -m "docs: 同步导航改造后的文档与实施台账"
```

---

## 自检记录

- 设计稿 §10 的 P0 条目逐项对应：根路由改对话与移除五栏（Task 1）、抽屉与顶栏入口（Task 1 顶栏设置、Task 3 抽屉任务入口、Task 4 设置入口）、任务收件箱独立路由（Task 2）、详情来源返回（Task 1 单栈 + Task 2 收件箱 `::popRoute`）、深链落位接线（Task 1 `onDeepLink` + Task 2 重定向）。
- 设计稿 §7.2 的“其他会话与定时任务在收件箱与抽屉角标可见”“对账由收件箱与前台恢复触发”由 Task 3 覆盖。
- 未纳入 P0：对话内运行中任务条与通知兜底条（属 P1）、能力与工具合并（P2）、状态与诊断（P3）、记忆与陪伴（P4）、设计系统（P5）。
- 旧五栏路由对象保留为重定向，避免旧存档反序列化失败；页面实现已在 Task 5 删除。

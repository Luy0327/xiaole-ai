# T3.5 实施报告 — P40/P41 能力目录与详情、P63 自主与授权

* **任务：** implementation_tasks.md T3.5（AutonomyPolicy 单一事实源）
* **设计依据：** design_draft.md §4.1/§4.2、§5.1.1（L125）、§5.4（L217）、§5.5（L219–244）、P40/P41（L593–603）、P63（L632–636）、§13.1 第 5 条
* **执行方式：** 子代理 inline TDD；未 commit/push；未派子代理
* **日期：** 2026-12-05

---

## 1. 交付物（全部为新增文件，零既有文件改动）

### 生产代码
| 文件 | 职责 |
|---|---|
| `app/src/main/kotlin/ai/xiaole/app/autonomy/AutonomyPolicy.kt` | 领域模型：四可委托域 + 联网/支付固定只读；派生模式；安全不变式求值 |
| `app/src/main/kotlin/ai/xiaole/app/autonomy/AutonomyPolicyStorage.kt` | 存储接口 + 扁平键编解码（唯一持久化映射）+ Repository（StateFlow 发布） |
| `app/src/main/kotlin/ai/xiaole/app/autonomy/SharedPreferencesAutonomyPolicyStorage.kt` | 独立偏好文件 `xiaole_autonomy_policy_v1`（不改 Prefs） |
| `app/src/main/kotlin/ai/xiaole/app/ui/screens/dashboard/CapabilityCatalog.kt` | P40 纯投影/搜索/分组/高阶默认逻辑 + `CapabilityGrantStore` 接口 |
| `app/src/main/kotlin/ai/xiaole/app/ui/screens/dashboard/CapabilityGrantPrefsStore.kt` | Grant 适配器：只读写既有 `Prefs` 工具开关，不另造 Grant 表 |
| `app/src/main/kotlin/ai/xiaole/app/ui/screens/dashboard/CapabilityCatalogScreen.kt` | P40 Compose：已启用/可发现/全部 + 按目标搜索 |
| `app/src/main/kotlin/ai/xiaole/app/ui/screens/dashboard/CapabilityDetailScreen.kt` | P41 Compose：能力开关唯一主入口（启用/撤销写真实工具开关） |
| `app/src/main/kotlin/ai/xiaole/app/ui/screens/dashboard/AutonomyPolicyScreen.kt` | P63 Compose：四域开关 + 两只读域 + 派生标签 + 快捷操作 + 范围/到期 + 例外区 |

### 资源（仅新建独立文件名，三语）
- `values/ui2_autonomy_strings.xml`（英文基线）
- `values-b+zh+Hans/ui2_autonomy_strings.xml`
- `values-b+zh+Hant/ui2_autonomy_strings.xml`

> locale 目录按项目实际（`b+zh+Hans`/`b+zh+Hant`）落地，未用 `values-zh-rTW`；文件名独立，未触碰其他资源。

### 测试
- `app/src/test/kotlin/ai/xiaole/app/autonomy/AutonomyPolicyTest.kt`（5 用例）
- `app/src/test/kotlin/ai/xiaole/app/autonomy/AutonomyPolicyStoreTest.kt`（3 用例）
- `app/src/test/kotlin/ai/xiaole/app/ui/screens/dashboard/CapabilityCatalogTest.kt`（3 用例）

---

## 2. 关键设计裁决（Ruling）

1. **Grant 事实源 = 既有 Prefs 工具开关。** `CapabilityGrantPrefsStore` 仅委托 `Prefs.isToolEnabled / setToolsEnabled / AGENT_DISABLED_TOOLS_JSON`；能力卡启用态 = 其下真实工具开关并集。**未新建第二套 capability Grant 表。**
2. **AutonomyPolicy 独立存储。** 新偏好文件 `xiaole_autonomy_policy_v1`，不改 `Prefs` 既有文件、不导入旧能力状态。符合“若必须扩展 Prefs 则改新独立存储”的约束。
3. **固定域不可写。** 联网固定 AUTO、支付固定 CONFIRM，不进 `rules` Map；`withRule`/构造器对固定域抛 `IllegalArgumentException`；编解码永不落盘固定域。
4. **安全不变式（§5.3/§13.1-5）。** `requiresConfirmation`：支付恒确认；高风险或不可逆动作即使域 AUTO 也必停；到期/范围外 AUTO 回落确认。任务预授权（exceptions）不能覆盖该不变式。
5. **派生模式只对四可委托域求值**（每次确认 / 部分自动·明细 / 可委托域全自动·支付与不可逆仍必问）。
6. **高阶默认关闭**：`applyAdvancedCapabilityDefaults` 仅在无显式工具开关记录时写入一次，写的就是既有禁用集合本身。
7. **快捷操作作用于策略，不是决策批量允许**；“全部自动”弹范围说明（支付/不可逆仍必问）。

---

## 3. TDD 证据（RED → GREEN）

### RED（亲见失败）
首次运行定向测试，全部因实现缺失而编译失败（预期 RED）：
```
> Task :app:compileDebugUnitTestKotlin FAILED
e: .../autonomy/AutonomyPolicyStoreTest.kt:11:24 Unresolved reference 'AutonomyPolicy'.
e: .../autonomy/AutonomyPolicyTest.kt:12:22 Unresolved reference 'AutonomyPolicy'.
e: .../dashboard/CapabilityCatalogTest.kt:23:21 Unresolved reference 'buildCapabilityCards'.
... (AutonomyDomain / AutonomyRule / AutonomyPolicyCodec / CapabilityGrantStore 等全部 unresolved)
BUILD FAILED — Kotlin compiler: UNRESOLVED_REFERENCE
```

### GREEN（隔离 JVM 实测通过）
因共享工作区被其他并行代理的在途文件阻断 Gradle 全模块编译（见 §5），改用 `kotlin-compiler-embeddable` 对**本任务纯 JVM 文件**独立编译并以 JUnitCore 运行：
```
JUnit version 4.13.2
...........
Time: 0.129
OK (11 tests)
```
覆盖：默认每域确认、派生模式（仅四域）、支付/高风险/不可逆恒确认、到期/范围回落、固定域不可写、持久化往返、坏值失败关闭、Repository 批量/恢复默认、目标搜索/分组、启用/可发现分区、高阶默认不覆盖既有选择。

> 过程中修正两处测试/实现缺陷并复跑至绿：①`delegableDomains` 断言 List/Set 类型对齐；②编解码键统一小写（`rule.background_control`），消除大小写不一致导致的失败关闭误判。

---

## 4. 生产接线状态（诚实边界）

- **已接线（代码层）：** P40/P41/P63 Compose 组件、Grant 适配器、AutonomyPolicy 存储/Repository 均已实现并可被宿主调用。
- **未接线（明确报告，不假装已完成）：**
  - **导航宿主未改**（任务禁止改 AppRoute/导航宿主）。P40/P41/P63 目前**未被 `AgentAppRoot`/`AgentAppShell` 引用**，需主会话在导航层接入路由与入口（P50 首项、主页模式标签直达 P63）。
  - **Runtime 动作边界求值未消费新策略。** `AutonomyPolicy.requiresConfirmation` 已实现并通过测试，但**尚未在 Runtime 动作边界被调用**；当前 Runtime 仍走既有工具开关/敏感策略。此为运行时侧集成，属后续接线，**本报告不声称 Runtime 已消费 AutonomyPolicy**。
  - P10/P50 的派生模式标签同源渲染需主会话在对应屏幕接入 `AutonomyPolicyRepository.policy`（本任务只提供 P63 顶部标签与 `derivedMode()` 单一求值函数）。

---

## 5. 环境性失败签名（非本任务引入）

共享工作区有其他并行代理（T3.1/T3.2/T3.3/T3.6 等）正在编辑的文件，导致 `:app:compileDebugKotlin` / `assembleDebug` / Gradle 定向测试无法整体通过。**所有报错文件均不在 T3.5 文件域内**，且多次重试报错集合随对方编辑进度变化（证明是并行在途状态，而非本任务缺陷）：

```
e: .../ui/components/chat/AgentChatBody.kt: Unresolved reference 'pendingDecisions' / 'onDecisionAllow' ...
e: .../ui/components/decision/DecisionInlineCard.kt: Unresolved reference 'material3' / 'OutlinedCard' / 'MaterialTheme' ...
e: .../ui/components/decision/DecisionUiState.kt: 'public' member exposes its 'internal' receiver type 'OnReject'/'PendingDecision'
e: .../ui/state/AgentAppState.kt / AgentHomeDashboardFacts.kt / ui/app/AgentAppShell.kt / AgentAppRoot.kt: unresolved ...
BUILD FAILED — :app:compileDebugKotlin
```
另有偶发 KSP 缓存损坏（`Storage corrupted .../lookups.tab_i`、`zip END header not found`），为多代理并发写 build 目录所致，重试即恢复。

**判别：** 对 `compileDebugKotlin` 全量错误按文件去重，**无任何 `autonomy/`、`CapabilityCatalog/Detail/GrantPrefs`、`ui2_autonomy` 文件报错**；本任务纯 JVM 逻辑已在隔离编译中 11/11 通过。待并行代理收敛后，主会话应复跑：
```
./gradlew :app:testDebugUnitTest --tests 'ai.xiaole.app.autonomy.*' --tests 'ai.xiaole.app.ui.screens.dashboard.CapabilityCatalogTest'
./gradlew :app:assembleDebug
```

---

## 6. 文件域自检

- `git diff --name-only`（已跟踪文件改动）中**无任何 T3.5 域文件** → 未改 AppRoute/导航宿主/共享模型/Prefs/其他资源/设计台账。
- 新增文件全部落在允许域：`autonomy/**`、`ui/screens/dashboard/*Capability*/*Autonomy*`、对应测试、`values*/ui2_autonomy_strings.xml`。
- 未 commit/push，未派子代理。

---

## 7. 风险与后续

1. **导航/Runtime 接线缺口**（§4）：需主会话接入路由与 Runtime 动作边界求值，否则 P63 策略暂不影响实际执行。
2. **Compose 层未做 UI 测试**：P40/P41/P63 的 Composable 依赖 Miuix/Android，隔离 JVM 无法渲染；逻辑已抽到纯函数并测试，UI 组合待 proot/真机冒烟。
3. **范围/到期/例外为首批最小实现**：范围为字符串前缀匹配、到期为 epoch 回落、例外为可撤销列表；按目标 App 细分、规则编辑器预填等按 §4.1 属二期。
4. **整体 assembleDebug 绿**依赖并行代理收敛，非本任务可单独达成。

# T3.2 P20 Chat + P21 Decision 卡交付记录

## RED / GREEN（TDD）

- 先新增 `DecisionUiStateTest`、`ChatDecisionReducerTest`、`DecisionActionGateTest`：覆盖 R23 投影/onReject 映射、未知契约字段不造数、支付/高风险不可逆逐次确认、事件幂等与队列逐条推进、重复点击门。测试先于实现写入；第一次可运行的测试编译暴露实现缺口（`DecisionResolutionUi` 未解析等），随后修复。
- GREEN 证据（真实执行）：
  - `scripts/proot-gradle.sh testDebugUnitTest -x kspDebugKotlin --tests ...` → `BUILD SUCCESSFUL`。
  - XML 结果：`DecisionUiStateTest` 6/6、`ChatDecisionReducerTest` 9/9、`DecisionActionGateTest` 3/3，failures=0、errors=0。
  - `scripts/proot-gradle.sh compileDebugKotlin -x kspDebugKotlin` → `BUILD SUCCESSFUL`（含全部生产源码）。
  - `scripts/proot-gradle.sh assembleDebug -x kspDebugKotlin` → `BUILD SUCCESSFUL`。
- 环境性签名：完整 `compileDebugKotlin`/`testDebugUnitTest`（不跳过 KSP）在 `:app:kspDebugKotlin` 失败：Room verifier 的 `libsqlitejdbc.so` 报 `/lib/aarch64-linux-gnu/libm.so: invalid ELF header`，随后 `ExceptionInInitializerError`；KSP 在 Kotlin 编译前退出。跳过 KSP 后源码编译与单测全绿，但它是环境缺口，不等于完整 KSP/Room 验证通过。

## 修改文件

- `app/src/main/kotlin/ai/xiaole/app/ui/components/decision/DecisionUiState.kt`：共享 Decision 视图投影与 `PendingDecision` 映射；Runtime 不提供的风险、可逆性、证据、影响范围、补偿建议保持 null/空，不编造。
- `app/src/main/kotlin/ai/xiaole/app/ui/components/decision/DecisionInlineCard.kt`：共享无状态决策卡；逐次允许、依 onReject 二选一拒绝、等待提示、依据与备选/修改指令回调、显示已知影响/风险/可逆性/补偿字段。无批量允许入口。
- `app/src/main/kotlin/ai/xiaole/app/ui/components/chat/ChatDecisionReducer.kt`：复用 Runtime `DecisionRequired/Resolved` 事件，按 decisionId 幂等映射；只呈现最早待确认，处理后自动呈现下一条；重复 action 有 gate。
- `app/src/main/kotlin/ai/xiaole/app/ui/components/chat/AgentChatBody.kt`：P21 卡与回调参数，在聊天底部输入区上方渲染待决项；参数已从 `AgentChatBody` 贯通到 `AgentChatBottomBar`。
- `app/src/main/kotlin/ai/xiaole/app/ui/model/AgentChatUiState.kt`：增加 Runtime Decision 投影列表。
- `app/src/main/kotlin/ai/xiaole/app/ui/state/AgentAppState.kt`：Chat Run 收到既有 Decision 事件时更新投影；裁决使用 `AgentRunCheckpointStore.resolvePendingDecision(context, runId, resolution)` 持久化，仅首次成功后投影 resolved；持久化失败释放 gate。
- 资源：`values/ui2_decision_strings.xml`、`values-en/ui2_decision_strings.xml`、`values-zh-rTW/ui2_decision_strings.xml`。
- 测试：`app/src/test/kotlin/ai/xiaole/app/ui/components/decision/DecisionUiStateTest.kt`、`app/src/test/kotlin/ai/xiaole/app/ui/components/chat/ChatDecisionReducerTest.kt`。

## 生产接线

- 事件事实源是既有 Runtime `AgentEvent.DecisionRequired/DecisionResolved` 与 checkpoint，不创建第二套 Run/Decision 状态。
- 宿主接线已可达：`AgentHomeScreen` 接收 `pendingDecisions/onDecision*` 并传入 `AgentChatBody`；`AgentAppRoot` 将允许/拒绝接到 `AgentAppState.allowChatDecision/rejectChatDecision`。
- 剩余：
  - “依据与备选”尚未导航到 P32，“修改指令”尚不自动裁决原 Decision（均刻意保持不伪造结果）。
  - Runtime `PendingDecision` 只有 actionScope/onReject 等最小字段，风险、影响、可逆性、补偿需由同一 Decision 事实扩充后自然显示。
  - `resolvePendingDecision` 只持久化幂等 DecisionResolved；Chat Runtime 同 runId continuation/resume IPC 尚不存在，UI 不声称允许后已继续执行。
- 资金与高风险不可逆动作按 `canOfferAutoRule` 拒绝长期规则资格；UI 无批量授权，允许始终是本次 Run。

## 文件域自检

只编辑上述 chat/decision 组件、`AgentChatUiState.kt`、AgentAppState 的 Chat Decision 接线、三个许可资源文件与本报告。未改 `AgentAppRoot`、`AgentAppShell`、`AgentHomeDashboardFacts`、导航宿主、Home、其他资源或设计台账；其他代理的既有修改未触碰。

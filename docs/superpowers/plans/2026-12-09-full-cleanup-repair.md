# 全量清理与缺陷修复实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development to implement this plan task-by-task. Each independent task must use test-first changes, a fresh reviewer, and a clean integration gate. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 修复二轮扫描确认的用户可见缺陷，接通 Root worker 有界输出链，并清除当前基线下已证明废弃的内部实现、失效文档/CI 和未使用资源。

**Architecture:** 先处理无共享文件的高风险行为与 CI，再单独串行实施 Root worker v2 输出链（进程并发 drain → 有界 spool → 身份校验的分块读取/ACK → 客户端组装），最后清理可证明为内部死代码的路径并校正文档资源。每个行为变更先增加能复现现状问题的失败测试，再实现最小改动；兼容性边界按设计稿逐条保留。

**Tech Stack:** Kotlin, Android, Jetpack Compose, Room, hand-written Binder/Bundle protocol, Gradle Kotlin DSL, JUnit/Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-09-full-cleanup-repair-design.md`

## Global Constraints

- 用户已有未提交工作是基线的一部分：不 reset、checkout、stash、覆盖或提交；每个任务前后记录 `git status`，只增量编辑本任务声明文件。
- 产品行为修复必须遵循 TDD：先写失败测试、运行并确认失败原因，再写最小实现；每任务完成定向测试和关联回归测试。
- 外部协议与用户数据兼容保留：MCP legacy、Hook 跨进程 operation decoder、Room migrations、旧 archive/backup/transcript/rootfs 恢复、Manifest 系统入口和来源许可证注释。
- Subagent 不暴露 `update_plan`；主 Agent 仍通过 `AgentToolCapabilities` 和用户开关控制工具可用性。
- Root worker 使用 Binder calling UID 推导的身份；App UID 不直接打开 Root spool 文件；不降级到 App UID；不以任意路径或 spool ID 读取文件。
- Root worker 每任务输出最多保留 1 MiB、内联尾最多 16 KiB、全局 spool 总预算 256 MiB、Binder 单块结果不超过 `RootWorkerContract.MAX_RESULT_BYTES`；完整输出不可取得时 `outputTruncated=true`。
- 全局 spool 预算满时不驱逐未 ACK 的输出、不拒绝已开始任务；不建立新 spool，返回 bounded inline tail 并标记 `outputTruncated=true`。
- Worker protocol v2；health 握手发现旧 worker 版本时 fail-closed，不走旧 Bundle、不降级 App UID、不尝试无证据的强制 daemon stop。
- 不自动提交。若任何测试或构建失败，先判定是本任务引入、暴露的基线问题还是环境限制，修复或记录后再进入下一任务。

## Review Focus

1. **角色 scope JSON**：有效 `RoleplayBinding` JSON 中 `characterId` 必须正确解析；空、损坏、缺字段、非法 ID 返回无角色 scope。由功能修复子计划 Task 1 覆盖。
2. **异步 scope/会话切换**：发起后切换角色或会话，操作仍只作用于发起时冻结的 owner，旧请求成功/失败都不能覆盖新 scope UI。由功能修复子计划 Task 1 覆盖。
3. **Root worker 输出**：stderr/stdout 同时大量写入、输出上限、预算满、超时、取消、duplicate、跨 UID 读取、offset 重试、ACK 后重试、worker 版本不符都必须可预测且不死锁。由 Root worker 子计划 Task 1–6 覆盖。
4. **权限与诊断呈现**：权限行进入正确详情/系统设置；Root、worker、协议 mismatch、状态检查全部显示本地化资源而非原始 enum 名称。由功能修复子计划 Task 4 覆盖。
5. **清理候选与兼容消费者**：删除符号前用全仓 main/test/res/Manifest/DI/反射调用搜索复核；旧格式测试若保护用户持久数据必须保留。由内部清理子计划 Task 1–4 覆盖。

---

## 文件与接口地图

- `ui/model/MemoryScopeUi.kt`：将 roleplay JSON 解析边界与 `MemoryScopeUi` 构造明确区分；角色 ID 校验只对解码出的 ID 执行。
- `ui/state/AgentMemoryStore.kt`：记忆加载、操作冻结、scope revision 和异步结果回写。
- `ui/model/SystemDiagnosticsUi.kt` / `ui/screens/diagnostics/SystemDiagnosticsScreen.kt` / `ui/app/AgentAppRoot.kt`：诊断 view model、资源化文案与权限导航。
- `agent/subagent/SubagentProfile.kt`：Subagent 禁止工具集合；`SubagentTest.kt`：wildcard 和 explicit allowlist 回归。
- `agent/memory/people/MemoryWeightCalculator.kt`、`MemoryPerson.kt`、`data/repository/memory/MemoryArchiveRepository.kt`、`ui/state/AgentMemoryStore.kt`：canonical band 映射与既存值 fallback。
- `agent/rootworker/RootWorkerSupervisor.kt`：以 `redirectErrorStream(true)` 合并进程输出并并发 drain，提供 bounded capture 结果与退出 outcome。
- `agent/rootworker/RootWorkerResultSpool.kt`：线程安全的 1 MiB 单任务 capture、16 KiB inline tail、256 MiB 保守预算、按 offset 可重复读取、ACK 删除与 TTL 清理；spool ID 只在 Root 进程内部使用。
- `RootWorkerContract.kt` / `RootWorkerTransport.kt` / `IRootWorker.kt`：protocol v2 metadata（`outputByteCount`、`hasSpoolOutput`、`outputTruncated`）、health/版本、读取请求/响应、ACK 新 Binder 事务；既有事务码保持不变，Bundle 不传 spool ID 或路径。
- `RootWorkerTaskRegistry.kt`：保存输出交付元数据并将 offset/ACK 状态绑定注册表任务键和 Binder caller 身份。
- `RootWorkerRootService.kt`：Root 私有目录、注册表授权、提交/读取/ACK 调度、spool 生命周期清理；App 只经 Binder 收到输出 bytes。
- `RootWorkerClient.kt` / `RootWorkerRuntime.kt`：v2 handshake、完整读取/ACK、fail-closed、UTF-8 解码并组装 `BoundedRootCommandExecutor.Result`。
- `app/build.gradle.kts`、`.github/workflows/*.yml`、`.github/RELEASING.md`：统一构建 metadata 和 APK/artifact 名。
- cleanup 文件任务会在开始时列出确切文件与符号；若当前代码与二轮快照不同，以重新 grep 结果修订任务，不按旧行号机械编辑。

---

## 第一批：行为缺陷与构建故障

### Task 1：记忆角色 scope 正确解析与异步隔离

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/model/MemoryScopeUi.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/state/AgentMemoryStore.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/model/MemoryScopeUiTest.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/state/AgentMemoryStoreScopeTest.kt`（新建；测试依赖必须通过窄接口注入，不要创建 Android 大型 mock 框架）

**Interfaces:**
- Produces: `memoryScopeFromRoleplayJson(roleplayJson: String?, characterName: String?): MemoryScopeUi?`；`AgentMemoryStore` 的后台操作按调用时 snapshot 接收 `{scopeRevision, conversationId, owner, draft}`。
- Consumes: 已有 `RoleplayBinding` (`characterId`, `characterName`)、`MemoryScopeUi.ownerKey()` 语义、现有 `scopeRevision`。

- [ ] **Step 1: 写角色 JSON 的失败测试**：以现有 `RoleplayBinding` serializer 生成真实会话 JSON；验证有效 JSON 返回角色 scope，null/blank、损坏 JSON、缺失/非法 ID 返回 null，裸 ID 不被当作有效 JSON。
- [ ] **Step 2: 运行 `scripts/full-test.sh --tests 'ai.xiaole.app.ui.model.MemoryScopeUiTest'`，确认有效 JSON 用例按当前实现失败。**
- [ ] **Step 3: 实现 JSON decode helper**：只解码 `RoleplayBinding` 并校验其 `characterId`，名称优先用 binding 的 `characterName`，卡片名仅在合同允许时回退；将 Store 调用改为该 helper。
- [ ] **Step 4: 为成功/失败刷新，以及 `savePerson`、`saveMemory`、`clearMemory`、`clearAudit`、`summarizeNow`、`accept/rejectProposal`、`forgetStructuredFact`、external-source configure/sync/forget、`importFrom`、`exportAuditTo` 添加冻结输入/revision 行为测试**：切换 scope 或 conversation 后写入仍限于发起时 owner；旧请求成功/失败不能清除新状态 loading/notice。只读 scope 无法通过任何写 action 改助手/角色数据。
- [ ] **Step 5: 实现 snapshot/revision 防护**：IO lambda 不读可变 `memoryState`；所有开始时只读字段在主线程冻结；UI 成功/失败回写前校验 revision 与 conversation；总结验证绑定 owner 与目标 conversation 一致。
- [ ] **Step 6: 运行 `scripts/full-test.sh --tests 'ai.xiaole.app.ui.model.MemoryScopeUiTest' --tests 'ai.xiaole.app.ui.state.AgentMemoryStoreScopeTest' --tests 'ai.xiaole.app.ui.screens.memory.*' --tests 'ai.xiaole.app.data.repository.memory.*'`。**
- [ ] **Step 7: diff review**：确认只读角色 scope 所有 mutation 仍 fail-closed；敏感内容和导入数据没有改写到 assistant owner。

### Task 2：Subagent 权限

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/agent/subagent/SubagentProfile.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/agent/subagent/SubagentTest.kt`

**Interface:** `SubagentProfile.FORBIDDEN_TOOLS` 包含 `update_plan`。

- [ ] **Step 1: 写 `update_plan` 对 wildcard/default/explicit allowlist 均不可用的失败测试；运行指定 SubagentTest 验证失败。**
- [ ] **Step 2: 将 `update_plan` 加入唯一 forbidden set，测试 wildcard、显式点名和缺省自定义 profile 都拒绝。**
- [ ] **Step 3: 运行 Subagent 测试与相关 AgentRuntime 子工具测试。**

### Task 3：人物 band 统一

**Files:** `MemoryWeightCalculator.kt`、`MemoryPerson.kt`、`MemoryArchiveRepository.kt`、`AgentMemoryStore.kt` 与人物计算/归档/Prompt 对应已有测试。

**Interface:** 新写入只使用 `MemoryWeightCalculator.band(weight)`；历史 band 仅作为无法由 weight 判档时的明确展示 fallback，不改既有 weight 数值或 schema。

- [ ] **Step 1: 写 band 边界失败测试**（0/1/9/10/24/25/44/45/64/65/84/85/100；自动计算、手动保存、archive import 共用 canonical 结果；历史 band fallback 确定）。
- [ ] **Step 2: 运行人物计算、归档导入和人物 prompt 测试，确认当前分歧可复现。**
- [ ] **Step 3: 抽取唯一写入映射并保留旧数据展示 fallback；不更改现有 weight 分数。**
- [ ] **Step 4: 运行 memory people、archive、角色 memory prompt 完整关联测试。**

### Task 4：诊断导航和本地化

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/model/SystemDiagnosticsUi.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/screens/diagnostics/SystemDiagnosticsScreen.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt`
- Modify: `app/src/main/res/values*/ui2_settings_strings.xml`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/model/SystemDiagnosticsProjectionTest.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/screens/diagnostics/SystemDiagnosticsScreenTest.kt`
- Add/update: `AgentAppRoot` 权限诊断导航测试（若现有导航 harness 无法单测，测试权限 ID → permission action 的纯 projector）。

- [ ] **Step 1: 写失败测试**：权限项 ID 映射到现有权限详情目标；Root/worker/mismatch/checking/unknown 状态提供资源 ID，不使用 raw enum name；版本 mismatch 格式传入实际/预期值。
- [ ] **Step 2: 运行诊断投影与 screen 测试确认缺陷。**
- [ ] **Step 3: 以稳定 permission ID 映射 `AppRoute.Permissions` 或既有系统设置 action；检查 `PermissionHealthScreen` 中具体权限按钮如何分派，不把所有权限错误地送到同一 Android Settings intent。**
- [ ] **Step 4: 将 Root、worker、状态、协议版本细节替换为资源；默认/简中/繁中新增键完全等键、占位符一致；删除只读确认无用途的诊断资源和 `protocolMismatch` 死变量。**
- [ ] **Step 5: 运行诊断 model/screen/navigation 与资源校验测试。**

### Task 5：CI 与发布产物合同

**Files:** `.github/workflows/pr-check.yml`、`.github/workflows/android-release.yml`、`.github/RELEASING.md`、`app/build.gradle.kts`（仅必要行）。

- [ ] **Step 1: 添加可执行 shell/config regression check**（现有测试基础设施允许时），断言 workflows 使用 `xiaole.buildMetadata` 且 APK glob/download name 与 Gradle `XiaoleAI-v$versionName.apk` 一致；先运行确认失败。不要只写 grep snapshot 测试，尽量提取命名为单一 Gradle/脚本常量或脚本单测。
- [ ] **Step 2: 修正 metadata property、debug/release glob、artifact download name 与 release 文档示例。**
- [ ] **Step 3: 运行该回归检查和 `./gradlew :app:help`/安全的 Gradle 配置验证；检查 workflow YAML 语法。**

---

## 第二批：Root worker v2 完整输出链

### Task 6：Root worker 协议 v2 与注册表输出状态

**Files:** `RootWorkerContract.kt`、`RootWorkerTaskRegistry.kt`、`RootWorkerTransport.kt`、`IRootWorker.kt`、对应 contract/registry/transport tests。

**Interfaces:**
- submit metadata: `outputByteCount: Long`、`hasSpoolOutput: Boolean`、`outputTruncated: Boolean`；绝不包含 `outputSpoolId` 或 file path。
- `readOutput(sourceType, sourceTaskId, offset, maxBytes)`：服务端从 Binder calling UID/user 构造 registry key；不接受 caller UID 或文件路径；每块响应不超过 `RootWorkerContract.MAX_RESULT_BYTES`。
- Chunk response: task identity、chunk start/end offsets、bytes、eof、`outputTruncated`。inline tail 是 submit 时的 bounded fallback；有 spool 时客户端用 chunk API 取得完整 bounded output。
- `ackOutput(sourceType, sourceTaskId, expectedFinalOffset)`：只有 offset 等于 registry/spool 保存的实际字节数且任务/owner 匹配才 ACK；重复 ACK 幂等。无 spool 的 inline-only 结果无需 ACK。
- protocol `CURRENT_PROTOCOL_VERSION = 2`；现有事务码保持原值；新增方法只分配新事务码。

- [ ] **Step 1: 先写结果 DTO/Bundle v2 contract tests**：metadata、chunk offset/length/eof、`outputTruncated=true`、invalid identity/offset/maxBytes、oversize block、重复 ACK；断言 Bundle 不含 spool ID/path；跑测试看预期失败。
- [ ] **Step 2: 实现 DTO 和 Bundle codec，新增 Binder readOutput/ackOutput 事务与身份字段校验；旧事务码不变。**
- [ ] **Step 3: 为 registry 增加只在任务完成后设置的 output delivery record；duplicate submit 返回同一 task/output state，不重复执行或删除。**
- [ ] **Step 4: 测试 register → chunks/retry same offset → monotonic completion → ack idempotent → unauthorized/foreign owner denied。**

### Task 7：无死锁的有界子进程输出采集与 spool

**Files:** `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerSupervisor.kt`、`RootWorkerResultSpool.kt`、spool/supervisor tests。

**Interfaces:** supervisor 的一次性任务结果返回 `RunOutcome.Exited(exitCode: Int, output: CapturedOutput)` 或对应 timeout/launch-failure；`CapturedOutput` 为有界 inline tail、完整 bounded byte count、truncated flag、Root-internal spool token。`redirectErrorStream(true)` 在启动时合并 stdout/stderr，collector 与 process wait 并发运行，不能等进程退出后才读取 pipe。

- [ ] **Step 1: 编写 FakeProcess 可控合并 output stream 测试**：超过 OS pipe buffer 的输出不死锁；小输出字节顺序与内容正确；timeout/kill 后 drain 线程结束；UTF-8 分块边界不破坏字节（decode 统一在完整输出片段之后）。验证这些测试对当前 supervisor 失败。
- [ ] **Step 2: 配置合并输出流并实现 drain 与 wait 并发；超过每任务 1 MiB 后继续 drain/discard 到 EOF，inline tail ≤16 KiB 且 `outputTruncated=true`。**
- [ ] **Step 3: `RootWorkerResultSpool.beginCapture(taskKey, maxStreamBytes)` 返回 capture writer；实现 `append(bytes)`、`finish()`、`read(taskKey, offset, maxBytes)`、`ack(taskKey, expectedBytes)`。Capture 流式接收，不先全量 ByteArray；写 spool 采用临时文件 + 原子 rename；Root-only 权限；capture 文件系统失败返回受限 capture，不丢 task terminal status。**
- [ ] **Step 4: 全局 256 MiB 预算并发安全；输出累计超过 16 KiB 时才申请新 spool reservation，reservation 以最大 1 MiB 保守计入；空间不足不删除 pending/unacked 文件、不创建新 spool，保留滚动 inline tail 并设 truncated；finish/ACK/TTL 释放相应 reservation/文件预算。**
- [ ] **Step 5: spool tests 覆盖 0/16KiB/16KiB+1/1MiB/1MiB+1、预算恰好/超出、同时写入、写入中断、ACK 前后、TTL/临时文件清理。**

### Task 8：Root service 集成、spool 身份和 ACK 清理

**Files:** `RootWorkerRootService.kt`、`RootWorkerTaskRegistry.kt`、`RootWorkerTransport.kt`、`RootWorkerResultSpool.kt`、RootService/Binder tests。

- [ ] **Step 1: 写 service-level fake-spool/fake-supervisor 测试**：caller A 不能读取 caller B 的输出；任务完成后可读取分块；相同 offset 可重读；ACK 前取消/连接中断不删；ACK 后重读返回明确 expired/acked；预算拒绝保持 terminal response 与 truncated 标记。先观察失败。
- [ ] **Step 2: 在 RootService 的 Root 私有数据目录下 canonicalize spool root，拒绝 symlink/out-of-root 文件；spool ID 仅 Root 内部使用并与 registry task generation/key 绑定。**
- [ ] **Step 3: submit 期间采集输出、落 terminal state + `outputByteCount/hasSpoolOutput/outputTruncated` metadata，再返回 bounded result。读/ACK Binder handler 每次从实际 Binder UID/user 建立 key，并检查 task generation；输出文件始终由 RootService 打开并传 bytes，不传 Root path/内部 spool token。**
- [ ] **Step 4: duplicate/cancel/timeout/launch failure 路径分别保持幂等；ACK 后只删除 output file，sidecar 按 TTL 清理；清理过程与 read/ack 通过同一锁/状态机线性化。**
- [ ] **Step 5: 增加 Binder identity、并发、失败中断与 TTL 定向测试。**

### Task 9：客户端 v2 握手、chunk retry、ACK 与 UI caller

**Files:** `RootWorkerClient.kt`、`RootWorkerRuntime.kt`、`RootExecutionGateway.kt`（仅必要）、相关 runtime/surface tests、调用 `executeFixedCommand`/`executeSubprocess` 的接口测试。

- [ ] **Step 1: 写 client tests**：protocol v2 ready 接受；v1/unknown/health null fail closed；同 offset retry 不重复拼接；offset gap/reordered chunk/error 不返回部分输出为成功；完成全部 chunk 后 ACK；Binder fail before ACK 保留可重试语义。先验证失败。
- [ ] **Step 2: client health handshake 要求 v2，旧 daemon 映射 `INCOMPATIBLE`/明确 protocol error；不调用旧 transaction，不 fallback App UID。错误文案通过本地化修复提示资源展示。**
- [ ] **Step 3: 一次 `execute` 捕获 task identity，submit 后以 `outputByteCount` 为上限拉取 chunks 到 1 MiB bounded buffer；offset 基于已接收字节数，失败重试同一 offset；校验 response identity/start/end/length/eof 与单调进度；收齐后 ACK(expectedFinalOffset)，Binder 断开后重新 submit 同一 task request 取得 duplicate result 并从已知 offset 重试；失败保留 spool 可重试，向 caller 返回 fail-closed，不假报完整。**
- [ ] **Step 4: 组装 stdout 字节并按既有 UTF-8 result 行为 decode；`outputTruncated` 传播至 `BoundedRootCommandExecutor.Result.truncated` 和稳定错误/notice 字段。**
- [ ] **Step 5: 运行 Root worker client/runtime/gateway/caller 全测试和 architecture test。**

### Task 10：Root worker v2 集成验证

**Files:** Root worker unit/integration tests and design notes only if a discovered invariant requires clarification.

- [ ] **Step 1: 加端到端 JVM service→Binder codec→client 测试，覆盖双流并发、inline-only、spool >16KiB、per-task truncate、quota fail-to-spool、offset retry、ACK、duplicate、foreign UID、timeout、cancel、旧 v1 daemon。**
- [ ] **Step 2: 测试断言从 submit 收到终态后 ACK 或 TTL 前输出仍可恢复；不会出现 output file 被预算函数逐出但 registry 仍宣称可读。**
- [ ] **Step 3: 跑 Root worker 完整测试集合、架构测试、`git diff --check`；独立 reviewer 先复核安全/生命周期，修复后复跑。**

---

## 第三批：确定的内部遗留、文档、资源与整体验证

### Task 11：移除旧应用工具入口，保留跨进程 Hook 查询处理与协议

**Files:** `AgentColorOsMemoryTools.kt`、`PersonalSearchTools.kt`、当前工具 requirements/catalog/prefs 与相关 tests；`ColorOsMemoryDatabaseQuery.kt`、`core/ColorOsMemoryBridgeProtocol.kt`、`hook/aimemory/ColorOsMemoryHooks.kt`、历史 formatter/sensitive transcript map 在重新核对实际消费者前不删。

- [ ] **Step 1: 检查 main/test/DI/catalog/Prefs/Hook 调用图并写回归测试**：`exportPage` 和 Root 有界 fallback 正常；模型 catalog 不暴露 realtime search/order/place；Hook 对旧跨进程请求仍按现行协议处理。
- [ ] **Step 2: 只有确认 query 实现不再是 Hook operation handler 后，才删除对应数据库查询分支/常量/测试；否则保留跨进程处理，仅移除 App 当前不可达的模型工具包装和内部 requirement。**
- [ ] **Step 3: 旧工具名按用途分别判断：用户偏好迁移与历史转录渲染/脱敏保留；只存在于被推翻 app-internal routing 的 alias/requirement 才删。**
- [ ] **Step 4: 重跑 adapter sync、ColorOS Hook/protocol、source repository、sensitive transcript 和 formatter 测试。**

### Task 12：移除已验证内部死 API 与未接线 D12 UI

**Files:** 逐任务前重新扫描后确定的工具/harness/runtime/scheduler/repository/UI 文件及对应专属 tests/resources。至少复核旧清单中 `ToolStatus.UNKNOWN`、`RE_OBSERVE`/`observationId`、`AgentPlanStore.clear/current`、旧 `queryActiveRun/MSG_QUERY_ACTIVE_RUN`、`drainCompletedRuns`、`PersonalSearchTools.isIndexedSearch`、DAO/repository methods、`TaskDetailUi.sourceType/sourceTaskId`、D12 chain。

- [ ] **Step 1: 对每个符号记录 main/test/res/manifest/DI/reflective string 引用；将当前仍活或数据兼容项移出删除集。**
- [ ] **Step 2: 每个相对独立组件先删除/改写使旧行为断言失败的测试，再移除符号；行为契约仍有效则将测试改到新调用路径。**
- [ ] **Step 3: D12 全链路只删除生产调用 0 的 fallback view/projection/signal/res/only-consumer accessors；逐项确认其事实源在通知/执行面有其他消费者时保留。**
- [ ] **Step 4: 运行各组件定向测试、runtime IPC tests、DAO tests、UI tests；全仓 grep 旧符号为 0 或仅出现在明确保留的历史兼容测试/文档中。**

### Task 13：重复逻辑、过期文档、构建配置与未使用资源

**Files:** 清单已验证的 `docs/*.md`、README、`app/build.gradle.kts`、scripts、`gradle/libs.versions.toml`、三语言资源与已确认 unused 文件。

- [ ] **Step 1: 更新文档事实**：工具 daemon 名称、catalog 文件链接、engineering rule 同一 system message、memory tools/测试代表性列表、当前 Settings/Memory UI、DexKit 版本；安全发布表的“源码路径存在”和“设备验证完成”分开标注，未知事实不得补造。
- [ ] **Step 2: 删资源前执行 exact-name cross-ref scan（Kotlin/XML/Manifest/test/dynamic lookup）并检查每个 locale；按 key 成套删确认 0 引用资源。**
- [ ] **Step 3: 合并无语义差异的 stopped-result/schema helpers 和真实重复后台模型调用；每次抽取都有行为测试并逐项核对合同差异（例如不同 `minLength` schema 不强行合并）。**
- [ ] **Step 4: Root worker `maybeIdleExit`/supersede、`hookHandles` 等有安全/生命周期不变量的实现不只凭零引用删除；调用入口无效时只修正承诺/注释，除非能证明其不可达且不承担合同。**
- [ ] **Step 5: 运行文档/资源/脚本静态检查和受影响组件测试。**

### Task 14：全量回归、误报复核与最终审查

**Files:** 无预设产品文件；仅修复前面验证暴露的问题。

- [ ] **Step 1: 跑 `scripts/full-test.sh` 当前完整套件。**
- [ ] **Step 2: 跑 `scripts/proot-gradle.sh --no-daemon -PfullSuite=true :app:lintDebug :app:assembleDebug`。**
- [ ] **Step 3: 对任何失败先读取完整日志、归因、写复现/修复测试；区分环境限制与代码失败，不能以跳过或扩大 timeout 充当修复。**
- [ ] **Step 4: 用 `git status --short`、`git diff --check`、全 diff 和符号/资源清单复核：既有工作仍在；没有计划外改动；被删内部实现不留代码/测试/注释残渣；外部/用户数据兼容保留项仍存在。**
- [ ] **Step 5: 由独立 reviewer 审查最终 diff，重点审 Root Binder 身份、offset/ACK 状态机、spool 文件权限/清理、记忆 owner/revision 和 CI 命名；处理意见后重跑受影响测试与全量验证。**
- [ ] **Step 6: 最终报告明确列修复项、删除项、保留的兼容项、每条验证命令结果、未能执行的验证和工作区仍未提交的状态；不自动提交。**

## 执行顺序与并行边界

1. 行为修复子计划中的角色 scope Task 1 与人物 band Task 3 共改 `AgentMemoryStore.kt`，必须串行；Subagent、diagnostics、CI 任务只可与其并行于无重叠文件范围。
2. Root worker 子计划 Task 1→2→3→4→5→6 严格串行：共用 Binder、contract、registry 与 spool 文件，禁止并行编辑。
3. 内部清理子计划 Task 1/2 在功能与 Root worker 批次完成、全仓 caller scan 重跑后按不重叠目录分工；文档/资源/配置文件按确切文件路径分工。
4. 任一子代理只改任务 Files 中列明的目标；遇到需改范围外文件先报告，不自行扩大。
5. 共享原工作树中不创建 worktree、不 checkout 分支，不进行 reset/stash；另一会话已暂停，本轮按现有 dirty tree 增量推进。

## 计划自检

- **Spec coverage:** 记忆、诊断、Subagent、weight band、CI、Root worker v2、内部死代码、文档/资源和全量验证均有子计划任务。
- **Review Focus tests:** 每项已对应功能修复子计划 Task 1–5、Root worker 子计划 Task 1–6、内部清理子计划 Task 1–4 的失败测试或资源/符号检查。
- **Compatibility boundaries:** Hook decoder 与 Root fallback保留；外部协议/既有数据兼容分离评估；旧 worker 明确 v2 fail-closed。
- **Proportion:** 每项任务以测试、实现、验证为界，不要求一次性重构整个对应模块。
- **Open choices:** 已由用户决定输出 ACK、预算满拒绝新 spool、旧 daemon fail-closed 与 `outputTruncated` 语义；不再留产品决策空项。

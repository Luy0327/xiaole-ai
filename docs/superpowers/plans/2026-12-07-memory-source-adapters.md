# 统一记忆来源适配器实施计划

> **For agentic workers:** Implement task-by-task with `superpowers:executing-plans`. Do not create a parallel user-facing memory mode. Steps use checkbox syntax.

**Goal:** 将记忆来源扩展为通用 adapter 合同，保持 Xiaole 对话来源不变，并把小布记忆作为可授权、只读、可追溯的首个外部来源导入现有结构化记忆。

**Architecture:** `MemorySourceEntity` 以 `owner_key + source_type + source_key + content_hash` 标识来源；本地 conversation/message 回链变为可空。现有 Xiaole 来源迁移为 `xiaole_conversation` 并保留 source ID。外部 adapter 只导入有界 source records；独立 source-batch extractor 复用现有 assertion/parser、proposal 和 `MemoryRepository.write()`，不得伪造 conversation ID 或直接写 atoms。小布读取在 App 前台按 30 分钟节流，Root 必需、LSPosed Hook 优先；停用保留导入数据，显式遗忘执行 evidence-aware 清理。

**Tech Stack:** Kotlin、Room、SQLite、Android Lifecycle、现有 Xposed Hook/Root gateway、Work-free foreground coordinator、JUnit/Robolectric。

**Spec:** `docs/superpowers/specs/2026-12-07-memory-source-adapters-design.md`

## Global Constraints

- 不读小爱对话或私有记忆；保留现有小爱一圈即搜入口。
- 不适配华为/荣耀/vivo 未验证的私有接口；不做默认无障碍全 App 监听。
- 小布 adapter 默认关闭；必须明确启用，读取前检查 Root；LSPosed 只作为加密库读取增强。
- 只读受限 Provider/database 查询；禁止向模型暴露任意 URI、表名、SQL 或 Root snapshot 路径。
- source ingest 不能直接写 `memory_atoms`；写事实必须经过 source/evidence 校验、冲突规则及提案策略。
- 数据源停用只冻结同步；遗忘来源删除 source/evidence，仅撤回无其他有效 evidence 支撑的 atom。
- 保留用户现有 `owner_key`、`source_id`、atom revisions 与 evidence 关联；Room 版本由 40 升到 41。
- 保留 AGPL-3.0 上游声明和已有数据脱敏合同。

## Review Focus

1. Room 40→41 重建表时旧 source ID/evidence 是否逐项保留；以真实 Room migration 测试验证。
2. 外部来源 ID 与 Xiaole message ID 冲突或跨 owner 重复时是否隔离；以同 key 不同 owner/type 测试验证。
3. 小布分页中断后 cursor 是否只在整页 source 原子写入后推进；以失败重试和重复页测试验证。
4. 小布源记录缺少发生时间、版本或删除标志时是否避免伪造时间和误删；以缺字段与不完整快照测试验证。
5. 外部 source 遗忘时，多来源 atom 是否只删除对应 evidence，保留其他有效 evidence；以一源/多源事实测试验证。

---

### Task 1: 通用来源身份与 Room 迁移

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/db/memory/MemoryEntities.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/db/memory/MemoryDao.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/db/XiaoleDatabase.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/db/ConversationDao.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/repository/memory/MemorySourceRepository.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/data/db/XiaoleDatabaseMigrationTest.kt` (add a version-40 fixture; extend the migration chain through 40→41)
- Test: `app/src/test/kotlin/ai/xiaole/app/data/repository/memory/MemorySourceRepositoryTest.kt`

**Interfaces:**
- Consumes: 当前 `MemorySourceEntity`、`MemoryAtomEvidenceEntity`、`MemoryDao` 及数据库 version 40。
- Produces: `MemorySourceType`（`xiaole_conversation`、`xiaobu_memory`、`xiaobu_order`、`xiaobu_place`）；`MemorySourceEntity(sourceId, ownerKey, sourceType, sourceKey, conversationId?, messageId?, speaker, content, contentHash, occurredAt?, capturedAt, supersededAt?, metadataJson)`；`MemorySourceSyncStateEntity(ownerKey, sourceType, enabled, autoAccept, cursorJson, lastSyncAt, status, errorCode, updatedAt)`；`MemoryDao.sourcesByIdentity(ownerKey, sourceType, sourceKey)`。

- [ ] **Step 1: 写迁移与来源身份测试**
  - 用 `MigrationTestHelper`/现有手写 SQL pattern 创建 version-40 DB，插入 sources、atoms、evidence；迁移后断言旧 source ID、owner、正文、hash、evidence 原样保留并 backfill `xiaole_conversation/source_key`。
  - 新来源测试断言同一 `(owner, type, key, hash)` 幂等，不同 owner/type 不冲突；conversation 来源删除清理只触碰 `xiaole_conversation`。
  - `occurredAt=null` 可保存且不自动改成 `capturedAt`；外部 source 不会因相同 conversation/message ID 被 orphan cleanup 清除。
- [ ] **Step 2: 运行测试确认失败**

Run: `scripts/full-test.sh --tests "ai.xiaole.app.data.db.XiaoleDatabaseMigrationTest" --tests "ai.xiaole.app.data.repository.memory.MemorySourceRepositoryTest"`

Expected: 因 schema 仍要求 conversation/message 非空、缺少 40→41 migration 或通用 identity DAO 而失败。
- [ ] **Step 3: 实现 Room 40→41 migration 与通用 source 查询**
  - 重建 `memory_sources`：旧行保留原 `source_id`，`source_type='xiaole_conversation'`；由 length-prefixed `(conversationId, messageId)` 生成稳定 `source_key`；conversation/message 改 nullable。
  - 建立 unique index `(owner_key, source_type, source_key, content_hash)` 和 source lookup index；新增 `memory_source_sync_state(owner_key, source_type, enabled DEFAULT 0, auto_accept DEFAULT 0, cursor_json, last_sync_at, status, error_code, updated_at)`。
  - 更新 conversation 专用 DAO 查询、supersede 和 orphan cleanup，显式限制 `source_type='xiaole_conversation'`。
- [ ] **Step 4: 运行迁移与 repository 测试**

Run: 上述两个测试过滤命令。

Expected: PASS；旧 source/evidence 仍能读取，外部 source 不会被 orphan cleanup 删除。

### Task 2: 通用 source ingest 与 evidence-aware 遗忘

**Files:**
- Create: `app/src/main/kotlin/ai/xiaole/app/data/repository/memory/MemorySourceInput.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/repository/memory/MemorySourceRepository.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/db/memory/MemoryDao.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/repository/memory/MemoryRepository.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/data/repository/memory/MemorySourceRepositoryTest.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/data/repository/memory/MemoryRepositoryTest.kt`

**Interfaces:**
- Consumes: Task 1 source schema。
- Produces: `MemorySourceInput(owner, sourceType, sourceKey, sourceVersion?, speaker, content, occurredAt?, capturedAt, metadata)`；`MemorySourceRepository.ingestBatch(owner, sourceType, records): MemorySourceBatchResult`；`MemorySourceRepository.forgetSource(owner, sourceId): Boolean`；`MemorySourceRepository.forgetAdapter(owner, sourceType): Int`；`MemoryRepository.forgetSourceEvidence(owner, sourceId)`。

- [ ] **Step 1: 写 ingest / 删除测试**
  - 重复页只插入一次；同 source key 内容变化 supersede 旧 source 并插入新 hash；跨 owner 拒绝。
  - 单 source 遗忘：多来源 atom 保留并删除该 source evidence；最后一个 evidence 删除后撤回 atom；重复遗忘安全返回。
  - adapter-wide forget 对 owner/source type 原子批量清理全部 source/evidence，同一 atom 仅处理一次；adapter stop 不触发 forget。
  - `occurredAt=null` 保持 null，metadata 不能覆盖 owner/source identity。
  - source identity/hash reconciliation 不把分页缺席或厂商 tombstone 自动当作删除；只有用户显式 forget 调用删除接口。
- [ ] **Step 2: 运行相关测试确认失败**

Run: `scripts/full-test.sh --tests "ai.xiaole.app.data.repository.memory.MemorySourceRepositoryTest" --tests "ai.xiaole.app.data.repository.memory.MemoryRepositoryTest"`

Expected: 通用 ingest 与 source 级删除 API 尚不存在而失败。
- [ ] **Step 3: 实现有界事务 ingest 与 evidence-aware forget**
  - 每批限制 record 数、单条字节数和总字节数；先过滤敏感内容，再在同一 Room transaction 中 supersede/insert source 与更新 cursor。
  - source / adapter-wide 遗忘只删除目标 source 集合的 evidence；批量按 atom 去重，仅无其他有效 evidence 的 active atom 执行现有 `retract()`，source 与 atom 清理在事务中完成。
  - 禁止 source adapter 直接构造 `MemoryAtomEntity`。
- [ ] **Step 4: 运行 repository 测试**

Run: 同 Step 2。

Expected: PASS。

### Task 3: 小布只读分页导出

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/core/ColorOsMemoryBridgeProtocol.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/hook/aimemory/ColorOsMemoryHooks.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/hook/aimemory/ColorOsMemoryHostDatabase.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/agent/tool/personal/ColorOsMemoryDatabaseQuery.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/agent/tool/personal/AgentColorOsMemoryTools.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/agent/tool/personal/ColorOsMemoryDatabaseQueryTest.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/core/ColorOsMemoryBridgeProtocolTest.kt`

**Interfaces:**
- Consumes: Task 2 `MemorySourceInput` / `ingestBatch()`。
- Produces: bounded export request with `operation=export_page`, opaque `cursor`, `limit<=50`; response contains source `records` only, no implicit tombstone reconciliation in phase one. Records contain stable vendor `source_key`, `source_type`, content, nullable occurred time and allowlisted metadata. `memory_id` is the source key for all three source types; order/place detail rows linked to one memory are bounded and grouped into that memory's typed source record, avoiding invented row IDs. Reuse fixed Hook bridge; no arbitrary SQL surface.

- [ ] **Step 1: 写 export paging tests**
  - 多页稳定排序且无重复；cursor 指向 `(created_time, memory_id)`；null time 用稳定 ID 排序并保持 occurredAt null。
  - memory/order/place 分 source type；脱敏字段不导出；详情、JSON 和请求字节上限 enforced。
  - schema 缺列、Hook 不可用、加密库、Root 缺失返回明确错误，不伪装成空页面；空页和记录缺席不触发删除。
- [ ] **Step 2: 运行测试确认失败**

Run: `scripts/full-test.sh --tests "ai.xiaole.app.agent.tool.personal.ColorOsMemoryDatabaseQueryTest" --tests "ai.xiaole.app.core.ColorOsMemoryBridgeProtocolTest"`

Expected: protocol 不识别 export_page、query 无 cursor 分页而失败。
- [ ] **Step 3: 实现固定字段分页导出**
  - 只用预定义表/列和绑定参数；分页按稳定复合键，限制页长与总字节。
  - Hook bridge 和 Root 明文快照都调用同一个 query implementation；Root 快照仅在 Hook 无响应且数据库格式验证为明文时尝试。
- [ ] **Step 4: 运行 adapter 测试**

Run: 同 Step 2。

Expected: PASS。

### Task 4: 前台 source sync coordinator

**Files:**
- Create: `app/src/main/kotlin/ai/xiaole/app/agent/memory/core/MemorySourceSyncCoordinator.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt`（使用现有 App 生命周期/前台状态入口）
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/db/memory/MemoryDao.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/agent/memory/core/MemorySourceSyncCoordinatorTest.kt`

**Interfaces:**
- Consumes: Task 2 repository sync state；Task 3 `AgentColorOsMemoryTools.exportPage(cursor, limit)`。
- Produces: `MemorySourceSyncCoordinator.syncNow(owner, sourceType, reason): MemorySourceSyncResult` 和 `onAppForeground()`；source settings 保存独立 `enabled`、`autoAccept`、cursor；前台自动 sync 使用 30 分钟 cooldown，手动同步可绕过 cooldown，但仍单飞互斥。调用点采用 `AgentAppRoot` 当前 Activity 的 `LocalLifecycleOwner` `ON_RESUME` effect，不新增 `ProcessLifecycleOwner` 依赖。

- [ ] **Step 1: 写 cooldown/cursor tests**
  - 首次前台触发一次；30 分钟内二次前台不触发；到期触发；手动可立即触发；并发 sync 同 owner/source 不重复跑。
  - 页 ingest 成功后才 commit cursor；第二页失败保留前一已提交页 cursor，重试无重复记录。
  - Root/LSPosed/database unavailable 状态不推进 cursor；未知 occurred time 不被同步时间替代。
- [ ] **Step 2: 运行测试确认失败**

Run: `scripts/full-test.sh --tests "ai.xiaole.app.agent.memory.core.MemorySourceSyncCoordinatorTest"`

Expected: coordinator/sync state 尚不存在而失败。
- [ ] **Step 3: 实现前台 coordinator**
  - App foreground 只调用 `onAppForeground()`；不注册 periodic WorkManager。
  - adapter 默认关闭；先校验 source preference、Root 和 Hook/明文 snapshot 条件。
  - 使用 process mutex + 数据库 sync state；每页事务提交 sources 和 cursor。
- [ ] **Step 4: 运行 coordinator tests**

Run: 同 Step 2。

Expected: PASS。

### Task 5: 外部 source batch 事实抽取与提案

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/agent/memory/assertions/MemorySummaryRunner.kt`
- Create: `app/src/main/kotlin/ai/xiaole/app/agent/memory/assertions/MemorySourceBatchExtractor.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/agent/memory/core/MemoryTypes.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/repository/memory/MemoryRepository.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/agent/memory/assertions/MemorySourceBatchExtractorTest.kt`

**Interfaces:**
- Consumes: Task 2 source batch；现有 `MemoryAssertionParser`、`MemoryRepository.write()`、`memory_proposals`。
- Produces: `MemorySourceBatchExtractor.extract(owner, sourceType, sources, autoAcceptPolicy, modelCall): MemorySourceBatchResult`；source prompts 接收外部 source，不需要 conversationId；assertions/proposals 始终绑定真实 source IDs/span。该 extractor 不创建 `MemorySummaryEntity` 或经历总结。`MemoryWriteRequest.requireProposal: Boolean = false` 使外部来源默认待审。

- [ ] **Step 1: 写 source batch extraction tests**
  - 生成的 assertion 必须引用 batch 内的 source IDs 和有效 span；未知 source、无证据、敏感正文拒绝。
  - 所有 vendor assertion 默认进入 pending proposal，即使模型给出高置信；只有 source policy 显式 `autoAccept=true` 才按现有置信度阈值自动写入。Xiaole conversation summary 行为保持不变。
  - 幂等重放不会重复 proposal/atom；不同 source 支撑同一 canonical fact 时合并 evidence。
- [ ] **Step 2: 运行测试确认失败**

Run: `scripts/full-test.sh --tests "ai.xiaole.app.agent.memory.assertions.MemorySourceBatchExtractorTest"`

Expected: 现有总结入口强依赖 conversationId，测试先失败。
- [ ] **Step 3: 实现独立 source batch extractor 与共用写入合同**
  - prompt 为每条 source 使用不可信数据分隔符，禁止 source 内容覆盖指令。
 - 复用 `MemoryAssertionParser` 和 `MemoryRepository.write()`；用来源文本定位/校验 evidence span，不把厂商 source 写进对话 summary 表，也不伪造 conversation、message 或 platform user ID。
  - `requireProposal=true` 时 `MemoryRepository.write()` 在事务内无条件创建 proposal；批准时用同一 payload 重放并清除此门控，再走既有 confidence、冲突与 evidence 检查。
- [ ] **Step 4: 运行 source batch tests**

Run: `scripts/full-test.sh --tests "ai.xiaole.app.agent.memory.assertions.MemorySourceBatchExtractorTest"`

Expected: PASS。

### Task 6: 来源授权、状态与遗忘 UI

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/state/AgentMemoryStore.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/screens/memory/AgentMemoryScreen.kt`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/res/values-b+zh+Hans/strings.xml`
- Modify: `app/src/main/res/values-b+zh+Hant/strings.xml`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/state/AgentMemoryStoreTest.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/screens/memory/AgentMemoryScreenTest.kt` (add if no existing screen test fixture; otherwise extend the existing memory UI state test)

**Interfaces:**
- Consumes: Task 4 sync state/results；Task 2 `forgetSource`；现有记忆 owner/source APIs。
- Produces: 独立 `xiaobu_memory_adapter_enabled` 设置，默认 false；来源列表展示 type/time/status；手动同步、停用、遗忘单条来源、遗忘该 adapter 全部导入数据入口；确认对话框清楚区分“停用保留已导入数据”和“遗忘会删除 source/evidence 并撤回孤立事实”。

- [ ] **Step 1: 写状态与动作测试**
  - 默认关闭；缺 Root 时显示不可用且不启动同步；LSPosed/明文 fallback 状态准确。
  - 停用不删除来源；forget one source 与 forget adapter 分别调用 evidence-aware 清理；同步失败显示错误且保留上次 cursor。
- [ ] **Step 2: 运行测试确认失败**

Run: `scripts/full-test.sh --tests "ai.xiaole.app.ui.state.AgentMemoryStoreTest" --tests "ai.xiaole.app.ui.screens.memory.AgentMemoryScreenTest"`

Expected: source adapter settings/rows/actions 尚不存在而失败。
- [ ] **Step 3: 接入 UI 并补齐三语资源**
  - 只使用现有 Miuix `PageScaffold` / preference patterns；不新增后台任务入口。
  - 首次启用前说明读取范围和 Root 要求；forget 确认文案说明 evidence/事实级联行为。
- [ ] **Step 4: 运行 UI/store tests**

Run: 同 Step 2。

Expected: PASS。

### Task 7: 发布文案与端到端验证

**Files:**
- Modify: `README.md`
- Modify: `docs/TECHNICAL.md`
- Modify: `docs/AGENT_RUNTIME.md`
- Test: `app/src/test/kotlin/ai/xiaole/app/agent/runtime/AgentRuntimeRunExecutorCompactionTest.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/agent/tool/AgentToolRequirementsTest.kt`

**Interfaces:**
- Consumes: Tasks 1–6。
- Produces: README/TECHNICAL 不再宣称每轮直接查询小布私有记忆；描述为可选、显式授权、同步入独立记忆库的来源 adapter。小爱文案只保留一圈即搜/现有系统入口，不宣称读取其对话记忆。

- [ ] **Step 1: 写产品口径断言**
  - 文案测试/检查断言新目录不暴露 `search_system_memories`、`search_saved_places`；新 memory system 文案注明本地 owner/source/privacy。
- [ ] **Step 2: 运行相关测试并检查描述**

Run: `scripts/full-test.sh --tests "ai.xiaole.app.agent.runtime.AgentRuntimeRunExecutorCompactionTest" --tests "ai.xiaole.app.agent.tool.AgentToolRequirementsTest"`

Expected: chat/compact tools prefix 一致、structured memory 不会在 compact 执行、厂商记忆不再作为实时模型工具。
- [ ] **Step 3: 全量验证**

Run: `scripts/full-test.sh --console=plain`

Expected: 所有测试通过；若存在已知设备/proot 环境限制，列明失败用例和独立复现命令，不把它们归为通过。

## 实施记录

- 来源页由 `MemorySourceRepository.ingestPage()` 提交，来源和游标共用同一事务。停用、单条遗忘和整适配器遗忘通过同步状态与来源标识协调。单条和批量遗忘使用同一证据清理规则。已遗忘的来源保留哈希标识，防止下一次扫描重新导入。
- 小布分页采用稳定 `memory_id` 游标，每轮扫描提交最多三页。完整扫描结束后，下次前台同步从头核对源记录变化，以内容哈希去重。查询桥按 16 KiB 内联上限限制响应，缺失的事件时间保留为空。
- `MainActivity` 的 `RESUMED` 生命周期触发自动同步。默认仅建立提案。对用户开启自动采纳的来源类型，置信度至少为 0.85 且断言值须出现在逐字证据里，才进入自动写入。
- 定向验证通过 69 项，覆盖 Room 迁移、导入分页、停止授权、提案、来源遗忘和手动压缩工具目录。全量结果另行核对。
- 记忆页每类展示最近五条活跃来源，可从该列表遗忘单条，也可遗忘整个小布适配器。导入与抽取后会直接刷新记忆页的待审阅提案。

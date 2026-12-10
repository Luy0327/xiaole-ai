# 行为缺陷与构建故障修复实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 修复角色记忆 scope/异步竞态、Subagent 计划工具权限、人物 band、诊断导航/本地化和 CI 构建产物合同。

**Architecture:** 每个缺陷各自先加失败测试并验证红灯，再做最小实现；只读外部兼容路径不动。记忆 scope 的 owner、conversation、表单字段与 revision 都在主线程冻结；诊断文案资源化；CI 使用 Gradle 实际 APK 命名。

**Tech Stack:** Kotlin, Android, Compose, JUnit/Robolectric, Gradle Kotlin DSL, GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-09-full-cleanup-repair-design.md`

## Global Constraints
- 保留当前工作树所有既有未提交改动；不 reset/stash/提交。
- 每个行为变更必须先有失败测试并说明失败原因；每任务做定向测试、相关回归测试。
- 旧 Room/归档/Hook/MCP/历史数据兼容不纳入本计划删除。

## Review Focus
1. 有效 roleplay JSON、损坏 JSON、缺失/非法 ID。Task 1。
2. IO 中切换 scope/conversation 后旧成功/失败的状态回写。Task 1。
3. wildcard/default/explicit Subagent profile 对 `update_plan` 一律拒绝。Task 2。
4. weight band 所有边界及既存旧值显示。Task 3。
5. diagnostics permission id 路由和各语言状态/协议详情。Task 4。

---

### Task 1：记忆角色 scope 正确解析与异步隔离

**Files:** `ui/model/MemoryScopeUi.kt`、`ui/state/AgentMemoryStore.kt`、现有 `MemoryScopeUiTest.kt`、新增 `AgentMemoryStoreScopeTest.kt`。

**Interfaces:** `memoryScopeFromRoleplayJson(roleplayJson: String?, characterName: String?): MemoryScopeUi?`；异步操作使用冻结的 owner/scopeRevision/conversationId/draft snapshot。

- [ ] 写真实 `RoleplayBinding` serializer JSON 测试；有效返回角色 scope；null/blank/损坏/缺 ID/非法 ID 返回 null；现状下验证失败。
- [ ] 运行 `scripts/full-test.sh --tests 'ai.xiaole.app.ui.model.MemoryScopeUiTest'` 观察预期失败。
- [ ] 实现 JSON decode helper，校验解码后的 ID，而非正则校验整段 JSON；将 Store 调用改为正确格式。
- [ ] 写异步竞态测试：scope/conversation 切换后 `setMemoryEnabled`、savePerson、save/clear memory、clearAudit、summarize、proposal、forget、external source、import/export-audit 的 owner/字段不会改指；旧 revision 的刷新成功/失败与其他操作成功/失败都不覆盖当前 state/loading。
- [ ] 在主线程冻结每项操作所需字段；IO 不读取可变 `memoryState`；总结 owner 必须与目标 conversation 的 roleplay binding 相符；完成回写检查 revision 与 conversation。
- [ ] 运行 scope tests、memory screen tests、memory repository tests、companion/summary tests。

### Task 2：Subagent 禁止共享父计划

**Files:** `agent/subagent/SubagentProfile.kt`、`agent/subagent/SubagentTest.kt`。

- [ ] 写 wildcard、显式点名、默认 profile 均不允许 `update_plan` 的测试并观察失败。
- [ ] 将 `update_plan` 放入 `FORBIDDEN_TOOLS` 的单一拒绝门。
- [ ] 运行 Subagent profile/catalog/executor 相关测试。

### Task 3：人物 band 统一

**Files:** `agent/memory/people/MemoryWeightCalculator.kt`、`MemoryPerson.kt`、`data/repository/memory/MemoryArchiveRepository.kt`、`ui/state/AgentMemoryStore.kt` 与现有相关测试。

- [ ] 为 0/1/9/10/24/25/44/45/64/65/84/85/100 编写失败边界测试，涵盖自动计算、手动保存、archive import、人物卡显示和已存旧 band fallback。
- [ ] 运行对应 memory people/archive/UI tests，确认分歧。
- [ ] 新写入统一调用 `MemoryWeightCalculator.band(weight)`；既有 weight 不变；对旧 band fallback 仅保留明确需要的历史显示语义。
- [ ] 重跑人物、归档、结构化记忆相关测试。

### Task 4：诊断导航和本地化

**Files:** `ui/model/SystemDiagnosticsUi.kt`、`ui/screens/diagnostics/SystemDiagnosticsScreen.kt`、`ui/app/AgentAppRoot.kt`、三语言 `ui2_settings_strings.xml`、现有 diagnostics tests。

- [ ] 写权限 ID → 导航 action 的纯 projector 测试，Root/worker 状态的 resource ID 与 protocol formatting 测试；验证现状失败。
- [ ] 权限行通过现有 `AppRoute.Permissions` 或按 ID 直接启动既有系统设置动作；不要统一打开错误 Settings intent。
- [ ] Root/worker/checking/unknown/protocol mismatch 均显示本地化资源，不展示 raw enum 名称；三语言 key 与 placeholder 完全一致。
- [ ] 删除 `protocolMismatch` 写-only 局部值及重新确认无消费者的诊断资源。
- [ ] 跑 diagnostics projection/screen/navigation/resource tests。

### Task 5：CI 与 APK 发布合同

**Files:** `app/build.gradle.kts`、`.github/workflows/pr-check.yml`、`.github/workflows/android-release.yml`、`.github/RELEASING.md`、新增轻量 workflow/config check。

- [ ] 写一个可运行检查，验证 metadata property、Gradle output filename、debug/release glob、upload/download artifact name 和下载 path pattern 一致；确认当前配置失败。
- [ ] workflows 使用 `-Pxiaole.buildMetadata`；APK 查找、upload/download artifact 与发布文档使用 `XiaoleAI-v$versionName.apk` 语义。
- [ ] 运行检查、workflow YAML parse 和 `./gradlew :app:help`/必要 Gradle configuration validation。

### Task 6：本批验证

- [ ] 运行以上所有定向测试与 `scripts/full-test.sh`。
- [ ] 运行 lint/debug assemble；如环境阻断，记录完整错误和可验证替代项。
- [ ] 复核 diff 只包含此批计划文件；独立 reviewer 检查记忆 owner isolation、权限路由和 CI 文件匹配。

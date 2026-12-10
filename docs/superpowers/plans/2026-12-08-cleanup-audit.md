# 全仓库废弃/死代码清理清单（2026-12-08）

状态：**待用户逐项确认，尚未删除任何代码。**

## 0. 基线与快照

- 快照：`dce4076c` + 当时 21 项未提交改动（任务详情来源 / Eta 导航简化）。
- **时效警告**：审计期间 `ui/state/TaskDetailLoader.kt` 被另一会话改动过。所有涉及未提交改动的条目（§A.4、§B.4）在动手前必须重新 `git diff` 复核。
- 判定标准：声称「未使用」必须全仓库验证（main + test + res + AndroidManifest + DI 装配 + 字符串/反射引用）。内部被推翻方案判死；外部协议 / 用户既有数据单独标「需判断」。
- 已定基线：不设编码模式 / HarnessProfile；工具目录不收缩，仅 `apply_patch`/`update_plan` 走文本投影；Subagent 不暴露 `update_plan`；结构化记忆归 Xiaole，厂商记忆只是可选来源，小布只读 adapter 只走 `export_page`；不做 AstrBot 运行时 / QQ-OneBot / 群聊 / 多账号 / Web 面板 / 3D 小屋 / B 站直播。

标记：✅ = 我亲自复核过；🔁 = 两个及以上审计域独立查出同一结论。

---

## A. 直接可删（0 引用，低风险）

### A.1 小布「每轮实时查询」整条死路径 🔁（工具层 + 文档层 + 数据层 + 记忆层四方印证）

设计文档 `2026-12-07-memory-source-adapters-design.md:96` 已把它列为非目标。

| 文件:行 | 内容 |
|---|---|
| `agent/tool/personal/AgentColorOsMemoryTools.kt:46,49,52` | `search()` / `searchOrders()` / `searchSavedPlaces()`，0 调用方（唯一活入口是 `MemorySourceSyncCoordinator.kt:43` 的 `exportPage`） |
| `agent/tool/personal/ColorOsMemoryDatabaseQuery.kt:25-32,122-306,397-427` | `OPERATION_SEARCH/ORDERS/PLACES` 分支、`searchMemories`/`searchPlaces`/`relatedDetails`/`queryRows` 及 `CORE_COLUMNS`/`SEARCH_COLUMNS`/`ORDER_*`/`PLACE_*`/`MAX_LIMIT`/`MAX_RESULT_BYTES` 等常量（保留 `exportPage`/`exportDetails`/`DETAIL_SPECS`） |
| `core/ColorOsMemoryBridgeProtocol.kt:16-18,93` | 三个 operation 常量与 `OPERATIONS` 白名单（**跨进程 Hook 协议，见 §C.1**） |
| `config/Prefs.kt:250` | `search_coloros_memories → search_system_memories` 开关归一化分支 |
| `agent/context/PersonalSearchTools.kt:98,116-117` | `aliases` 第二项 + `execute` 的 `search_system_memories` 分支（不可达） |
| `agent/subagent/SubagentProfile.kt:166-167` | `READ_ONLY_TOOLS` 里两条永不命中的白名单 |
| `agent/model/format/AgentPersonalResultFormatter.kt:197,245`、`agent/model/AgentSensitiveToolPolicy.kt:41-42`、`ui/components/ToolIcons.kt:119,135` | 旧工具名的展示/脱敏映射（**若仍要渲染历史转录则保留，见 §C.2**） |
| 测试 | `ColorOsMemoryDatabaseQueryTest`、`AgentSensitiveTranscriptTest:18`、`AgentPersonalResultFormatterTest:91,97` |

### A.2 运行时旧协议往返与被取代的 IPC

| 文件:行 | 内容 |
|---|---|
| `agent/runtime/ipc/AgentRuntimeWire.kt:380-392` | `KEY_HISTORY` 内联 parcelable 历史：只写不读（被 340 行无条件写的 `history_json` 遮蔽），每请求白做一次全量 encode+decode 并占 Binder 预算 |
| `AgentRuntimeWire.kt:320-334` `toLegacyBundle`、`:446-465` `runRequestFromBundle` | 生产调用方 0，注释自述「新请求不得走此路径」 |
| `AgentRuntimeWire.kt:410` + `ipc/AgentRuntimeImageTransfer.kt:257-281` | 内联 data URL 接收回退，唯一写者已死 |
| `agent/runtime/archive/AgentLegacyConversationProjection.kt:10` + `Wire.kt:382,615` | `DIRECT_CHARS` 两处调用点均不可达（保留 `DRAIN_CHARS`） |
| `Wire.kt:89,92` + `AgentRuntimeService.kt:271-273,737-750` + `AgentRuntimeClient.kt:41-44,282-302,434-440` | `MSG_QUERY_ACTIVE_RUN(9/10)` 整条链，已被 `MSG_QUERY_ACTIVE_RUNS(16/17)` 取代 |
| `AgentRuntimeService.kt:1222-1225,14,1257-1258` | `isNightMode()` + 无用 import + 两个孤儿延时常量 |
| `runtime/EntrySurfaceGuard.kt:25-26` | `wasTriggered` getter |
| `runtime/receipt/AgentActionReceiptStore.kt:85-87` | `clearForTests(context)` |
| `runtime/ipc/AgentRuntimeClient.kt:223-228` | `drainCompletedRuns()` |
| `scheduler/ScheduledTaskHealthChecker.kt:25-26` | `hasCriticalGap` |
| `scheduler/ScheduledDecisionFlow.kt:23,49` | `RecoveryAction` + `onCheckpointMissing()`（生产直接调 `markUnknown()`） |

### A.3 工具 / harness / plan 零散死代码

| 文件:行 | 内容 |
|---|---|
| `agent/plan/AgentPlanStore.kt:106,100` | `clear()`（0 引用，`update(空数组)` 已承担）、`current()`（仅测试用） |
| `agent/context/PersonalSearchTools.kt:103` | `isIndexedSearch` |
| `agent/harness/CanonicalToolResult.kt:5` + `ToolResultProjection.kt:51` | `ToolStatus.UNKNOWN` 从未被构造 → 51 行分支恒假 🔁 |
| `CanonicalToolResult.kt:36,66` | `observationId` 只写不读 |
| `CanonicalToolResult.kt:13,75-78` | `ToolRetryHint.RE_OBSERVE` 及 `hintFor` 中只由 GUI 工具产出的 code 字面量（永不进文本投影器） 🔁 |
| `agent/tool/AgentToolCapabilities.kt:21,84` | `rootState` 只写不读 |
| `agent/tool/AgentToolRequirements.kt:11` + `AgentToolCapabilities.kt:42` | `LsposedRequirement.OPTIONAL` 与恒为 `NONE` 的 `lsposedRequirement` → 42 行分支不可达（同步改 `AgentToolRequirementsTest.kt:102`） |
| `agent/subagent/SubagentProfile.kt:33-34` | `localizedSummary()`（UI 走 `summaryRes` + `stringResource`） |
| `agent/skill/SkillRuntime.kt:18-19` | 两个私有常量别名 |

### A.4 数据层零调用方读接口（约 20 处）

`ModelRepository.kt:21,26,198`（`modelsByProviderFlow`/`allModelsByProviderFlow`/`reorderModels`）、`ProviderDao.kt:44`（`modelsFlow`）、`ConversationDao.kt:58,61`（两个分页）、`RuntimeRunDao.kt:94,147,171,231`（`replaceRuntimeResults`/`deleteArchivedRunByArchiveId`/`replaceArchivedRuns` + `RuntimeArchiveRunWithEventsSeed`）、`MemoryDao.kt:246`（`pendingSummaries`）、`MemoryDao.kt:93` + `MemorySourceRepository.kt:180`（`sourceIds*`，仅测试用）、`MemoryRepository.kt:454`（`retractOrphaned`，语义已被 `cleanupDeletedConversations()` 覆盖）、`AgentMemoryRepository.kt:362` + `SettingsDataStore.kt:254`（`enabledFlow`/`memoryEnabledFlow`）、`Prefs.kt:281`（`setToolEnabled`）、`BuiltinProviders.kt:160`（`localizedDisplayName`）、`CompanionGrowthDao.kt:31`（`eventCount`）、`CompanionGrowthRepository.kt:98`（`KIND_MILESTONE`）、`Model.kt:44,47`（`supportsVision`/`supportsTools`）、`ModuleMain.kt:27,107`（`hookHandles` 只 `+=` 不读）。

### A.5 Root worker「修正案」整套未接线

`RootWorkerResultSpool.kt` 整文件（+ 测试）、`RootWorkerStatus.kt:21-71`（`INCOMPATIBLE`/`SELF_SUPERSEDED`/`CRASHED` 分支不可达）、`RootWorkerRootService.kt:232-241,255-258`（`maybeIdleExit`/`beginSupersede`）、`RootWorkerContract.kt:143-144,177-178,83`（`canComplete`/两个超时常量/`TERMINAL_SESSION_CANCEL`）、`RootWorkerBootstrap.kt:58-59`（`pinSignerAnchor`）、`RootTaskSubmissionLedger.kt:138-152`（`InMemoryRootTaskLedgerStorage`）、`RootWorkerSupervisor.kt:30,218`（`Entry.SessionShell`）。**注意：契约字段 `inlineTail` 等不在此列，见 §B.1。**

### A.6 单行级死常量 / 死方法 / 死枚举

`agent/device/RootAccess.kt:46`（`RETRY_COOLDOWN_MS`）、`agent/memory/core/MemoryTypes.kt:79-86`（`MemoryRecallRequest`）、`agent/companion/CompanionToolInvocationPolicy.kt:104`、`agent/companion/proactive/CompanionProactiveEngine.kt:25`（`REMINISCENCE`）、`agent/terminal/ConsoleSessionController.kt:25`、`agent/virtualdisplay/VirtualDisplayController.kt:86-88`、`agent/virtualdisplay/CanvasRoutingPolicy.kt:21`（`FLAG_PRESENTATION`）、`agent/accessibility/AgentAccessibilityService.kt:1093,1113`、`agent/phone/PhoneOperation.kt:115`、`hook/support/HookSupport.kt:139-143`、`agent/voice/tts/DoubaoTtsCodec.kt:23`、`agent/voice/XiaoleAssistantOverlayService.kt:951-959`（与 `openPermissionSettings` 逐行等价）。

### A.7 UI 死代码与未使用资源

| 文件:行 | 内容 |
|---|---|
| `ui/state/DeviceTaskProjection.kt` + `DeviceTaskProjectionSources.kt` + 两个测试（339 行） | 自称「WP5 统一任务投影」，已被 P35 收件箱取代；main 里只剩 `chatTaskKey` 活着 |
| `ui/preview/FakeAgentUiStates.kt`（229 行） | 全仓库无 `@Preview` 消费者 |
| `ui/components/AgentStatusCard.kt`、`PermissionHealthCard.kt`、`FeatureCard.kt`、`ToolChip.kt` | 各自 1 次命中（仅声明）；`PermissionHealthUiState` 仍被 `PermissionHealthScreen` 用，不要连带删 |
| `ui/model/AgentRuntimeSummaryUi.kt:6,15` + `ui/components/StatusColors.kt:22,30` | `ActiveRunSummaryUi`/`RunSummaryUi`/`RunStatusUi.color()/label()` 互相支撑的死符号组 |
| `ui/components/ui2/SystemSurfaces.kt:36` | `NotificationFallbackBar`（**整条 D12 链见 §C.3**） |
| `ui/markdown/MarkdownInline.kt:599` | `inlineText`，与同文件 584 行「只有这一个入口」的注释矛盾 |
| `ui/components/chat/AgentChatInputBar.kt:131` | `SendIconSize` |
| `res/values*/` 267 条字符串 | 三语言成套 0 引用（项目自带 lint 报告独立报出 254 条）；另有 `colors.xml` 7 个模板默认色、`xml/data_extraction_rules.xml`、`styles.xml` + `values-night/styles.xml` 的 `Theme.XiaoleVoiceInteractionSession`、2 条 plurals、空目录 `res/values-en/` |

### A.8 仓库杂物

`tools/` 空目录、根目录 9 个被 gitignore 的日志（`full-suite.log`、`suite-a.log`、`ksp.log`、`proot-*.log`）、`scripts/scan-brand-residuals.sh` + `brand-residuals-allowlist.txt`（零引用，且 5 个模式都匹配不到实际残留 `-Peta.buildMetadata`）。

---

## B. 真实缺陷 / 违反已定基线（先修，不要当垃圾删）

### B.1 Root worker 任务输出恒为空 ✅
`RootWorkerTaskRegistry.kt:60-70` 构造 `RootWorkerResult` 不传 `inlineTail`（默认 `ByteArray(0)`）；全仓库无生产者（仅已死的 `RootWorkerResultSpool` 与传输层）；`RootWorkerRuntime.kt:171,213` 把 `result.inlineTail` 当 stdout 读。→ Root worker 执行命令拿不到任何输出。**先决定：补齐输出采集，还是承认契约未实现。**

### B.2 Subagent 通配分支漏出 `update_plan` ✅
`SubagentProfile.kt:49-64`：`FORBIDDEN_TOOLS`（84 行起）不含 `update_plan`，通配分支 `return toolName !in DEFAULT_DEVICE_WRITE_TOOLS` 放行它。命中场景：临时专职 Subagent（`:297` 落 `setOf("*")`）、无 `tools:` 的自定义 profile（`SubagentProfileCatalog.kt:177-178`）、显式点名。子执行器复用父 run 的 `AgentLocalTools`/`planStore`，会覆写父计划。→ 把 `update_plan` 加入 `FORBIDDEN_TOOLS` 并补通配路径测试。

### B.3 人物 weight band 四份映射不一致 ✅
`MemoryWeightCalculator.kt:37,41`（85/65/45/25/10 → `imprint/important/close/familiar/acquaintance/stranger`）vs `AgentMemoryStore.kt:389,392` 与 `MemoryArchiveRepository.kt:210,213`（80/60/40/20 → `intimate/close/familiar/acquaintance/stranger`）vs `MemoryPerson.kt:54-63`（只匹配部分词）。→ 手动保存/导入写入的 `intimate`/`imprint` 在人物卡永远显示「还不熟」。

### B.4 未提交改动内部痕迹
`TaskDetailUiState.kt:19-20`（`sourceType`/`sourceTaskId` 只写不读）、`TaskInboxProjection.kt:45,47`（`archiveSource`/`conversationSource` 只写不读，其中 `archiveSource` 的唯一读者正是被本次 diff 删掉的）、`AgentAppRoot.kt:551-559`（三分支体完全相同的 `when`）、`TaskInboxLoader.kt:63-67`（`CHAT` 与 `else` 返回同值）、`TaskDetailLoader.kt:227-244` vs `TaskInboxProjection.kt:84-164`（任务身份解析两套且已出现结构分歧）、`TaskDetailScreen.kt:88,237` 与 `AgentAppRoot.kt:1161`（`"scheduled_task"` 字面量 vs 枚举常量）、`AgentAppRoot.kt:694-702,705-713,1181-1187,1246-1249`（写状态后立刻回读同一值）。

### B.5 CI 与构建元数据三处硬失效 ✅
`build.gradle.kts:26` 读 `xiaole.buildMetadata`，`pr-check.yml:39` 与 `android-release.yml:90` 传 `-Peta.buildMetadata`（属性名不匹配 → 元数据静默丢弃）；`build.gradle.kts:174` 输出 `XiaoleAI-v$versionName.apk`，`android-release.yml:100-101` glob `Xiaole-v*.apk`（本地实测 `XiaoleAI-v4.0.0-debug.apk` → 发版必失败）、`:165` 下载名同样不匹配；`.github/RELEASING.md:49,68` 示例文件名同步。

### B.6 其他重复逻辑
4 路「已停止」判定在 `AgentRuntimeService.kt:1227-1233,1255-1256`、`AgentAppState.kt:2552-2558,2840-2841`、`XiaoleAssistantOverlayService.kt:662-668,785-790,1090` 复制 4 份；5 个 tool catalog 各有一份语义不一致的 `text()`/`integer()`（`AgentWebToolCatalog.kt:37-43`、`AgentTerminalToolCatalog.kt:84-86`、`AgentPhoneToolCatalog.kt:354-358`、`AgentFileToolCatalog.kt:62-65`、`AgentDeviceToolCatalog.kt:317-333`）；`AgentFileToolCatalog.kt:14` 的 `max_bytes` `maximum:262144` 从未执行（实现硬钳 16000）；`MemorySummaryModel.kt:33-64` 与 `CompanionJournalModel.kt:33-64` 归一化后 MD5 相同的 32 行 `complete()`；`AgentToolCatalog` 与 `ToolIcons` 等处的同义不同名字符串组（跨命名空间的不合并）。

### B.7 过期注释
`CanonicalToolResult.kt:19-22`（「手机 profile / 迁移期间」，profile 方案已否决）🔁、`CanonicalToolResult.kt:8-10`（「两个出口」无对应代码）、`:41-44`（`fromLegacy` 命名）、`agent/overlay/AgentOverlayState.kt:11`（引用不存在的 `AgentOverlayBubble`）、`RootWorkerRootService.kt:14-17` 与 `RootWorkerTaskRegistry.kt:9`（文档承诺 idle 退出与 sidecar，实现为 0）、`MemorySourceRepository.kt:19-22`（未提 `ingestPage`）、`AgentColorOsMemoryTools.kt:39-41`（见 §E）、`build.gradle.kts:94-96`（`aidl = true` 空转）、`build.gradle.kts:149`（指向不存在的 `docs/XIAOLE_RELEASE.md`）。

---

## C. 需你判断

### C.1 跨进程 Hook 协议是否收窄
`ColorOsMemoryBridgeProtocol.OPERATIONS` 去掉 `search`/`orders`/`places` 后，已安装的旧版 Hook 若仍发旧 operation 会怎样？同 APK 跨进程，但 Hook 与 App 可能不同版本。

### C.2 历史转录 / 旧工具名的兼容
`input_text`/`replace_text`/`clear_text`/`paste_text` 的执行路径（`AgentLocalTools.kt:424-427,430`、`GuiInteractionTools.kt:348-358,375-383`、`AgentToolRequirements.kt:37-38,79-92`、`Prefs.kt:246`、`SubagentProfile.kt:99-102`、6 条 res 字符串）；`search_system_memories`/`search_saved_places` 的展示与脱敏映射；`AgentRuntimeResultStore.kt:139-154` `legacyCompatibleTranscript`（删掉会让升级用户丢历史 assistant 正文）；`Prefs.kt:36-37,151-155` `POWER_KEY_TAKEOVER`（删掉会让老用户长按电源键行为从 Gemini 变 OEM）；`Prefs.kt:74-85,305-309,317-372` 五个 `LEGACY_TOOL_GROUP_KEYS`（存在「新旧同时存在 → 迁移早退 → 永久 false 且新 UI 无法恢复」的陷阱）；`AgentEvent.success` 可空解码（checkpoint 已落库）；`OpenAiResponsesProvider.kt:582-586` 非标准顶层 `reasoning_text` 回退（外部端点）。

### C.3 未接线特性：删还是待接
D12 通知兜底条整条链（`SystemSurfaceFallbackSignal` → `NotificationFallbackProjection` → `FallbackBarUi` → `NotificationFallbackBar` → `isExecutionActive`/`isS05Dismissed` → 5 条 res 字符串），0 生产调用方；`StatusMatrix`/`Ui2DensityTable`/`Ui2TypeScale` 生产零消费者但现行 spec 强制要求使用、且有测试。

### C.4 只写不读的列（删列需 41→42 migration）
`MemoryEntities.kt:84,98,99,132,133,134` 六个死列（`qualifiersJson`/`lastRecalledAt`/`recallCount`/`weightBase`/`weightCorrection`/`weightComponentsJson`）；`memory_atom_revisions.record_json`/`source_json`（`MemoryDao.revision` 已死）；`memory_summaries.assertions_json`/`model`/`error_code`。

### C.5 功能取舍
- companion 三个屏幕（`CompanionLifeScreen`/`CompanionRelationshipScreen`/`CompanionPersonMemoryScreen` + `AppRoute.kt:119-125`）不在「明确不做」清单内且可达，是否算要砍的范围。
- `search_qq_chat_images` / `search_wechat_chat_images`（本机聊天图片缓存检索，非 OneBot 机器人）是否算「不做 QQ」。
- `agent/phone/NoteOperations.kt:14,50-51` 针对 `com.nearme.note` 私有 Provider 的 `create_note`/`delete_note`（代码自带「尚未提供可验证的数据接口」文案）是否按「不做假设式适配」移除。
- `AgentAppRoot.kt:1161` 那条永不生效的 guard 是否有意。
- `docs/XIAOLE_ARCHITECTURE.md` §6 空表与缺失的 `docs/XIAOLE_RELEASE.md`：补实测还是降级（涉及 Root worker 信任链发布门槛）。
- `.egm/` 46 个文件与 `docs/superpowers/` 11 个 plan/spec：保留为历史档案（补「结论已被取代」标注）还是删除。

---

## D. 文档与脚本修正

`docs/TECHNICAL.md:162`（`daemon_start` → `terminal_daemon(action=…)`）、`README_EN.md:75`（记忆口径缺结构化记忆与来源 adapter，与同文件 59 行矛盾）、`docs/AGENT_RUNTIME.md:216,250,298`（catalog 路径死链）、`:184`（缺 `memory_note`/`memory_navigate`）、`:260`（工程规则是「独立系统消息」，实际拼进同一条）、`:437-452`（回归测试清单缺 4+15 项）、`docs/THIRD_PARTY_NOTICES.md:57`（DexKit 2.2.0 → 2.3.0）、`docs/XIAOLE_ARCHITECTURE.md:47-52,58,60`、`docs/CHARACTERS.md:39`（「未来」记忆面板已存在）、`docs/TECHNICAL.md:107`（「工具列表」→「能力目录」）、`docs/UI_COMPONENTS.md`（缺 Ui2 令牌/状态矩阵/空态/批量开关）；`scripts/proot-gradle.sh:1,18-21`、`scripts/full-test.sh:1,14`（shebang 与路径硬编码本机沙箱）、`gradle/libs.versions.toml:77`（未被引用的 `kotlin-android` alias）、`app/build.gradle.kts:235`（`libsu.service` 位置）、`app/build.gradle.kts:158-164`（5 个测试类在 CI 永不执行，未文档化）、`AgentTraceFormatter.kt:225` + 测试（`open_and_exec` 无文档无执行入口）。

---

## E. 已核实「不要删」（防误删）

- `AgentColorOsMemoryTools.querySnapshot`（Root 明文 SQLite 有界只读快照）：设计文档明确它是 **Hook 不可用时的现行降级**，不是旧实现；只有 `AgentColorOsMemoryTools.kt:39-41` 的注释措辞要改。
- 全部 `Ported from astrbot_plugin_*` 文件头注释：AGPL-3.0 / MIT 归属，**必须保留**。
- `agent/mcp/McpHttpClient` 的 `discoverLegacy`/`initializeLegacy`/`withLegacySessionRetry`：对真实外部 MCP 服务器的协议兼容（2024-11-05 / 2025-03-26 / 2025-06-18）。
- `runtime/ChatTaskId.kt:16-18` + `ipc/AgentUiHandoffPayload.kt:9,20-22` 的 `legacyFallback`：有 6 处活调用方，针对已归档旧 handoff payload。
- `terminal/TerminalPrivateStorage.kt:14-16` 与 `terminal/linux/LinuxEnvironmentPaths.kt:30-31`：既有用户 rootfs 数据兼容。
- `ScheduledTaskSystemReceiver`：Kotlin 侧 0 引用但 `AndroidManifest.xml:211` 已注册。
- `agent/roleplay/CharacterCardCompatibility.kt:38`：SillyTavern 角色卡 `group_only_greetings` 外部数据保全。
- `data/provider/CommunityCatalog.kt:90` 对 `deprecated`/`retired` 状态的过滤：处理外部目录数据。
- `SubagentProfile` 本身：子智能体角色定义，与被否决的 `HarnessProfile` 无关。

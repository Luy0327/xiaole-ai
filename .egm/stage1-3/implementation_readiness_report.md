# Stage 9（实施就绪评审）报告

* **Target:** `.egm/stage1-3/design_draft.md`，DetailedRange = "## Detailed Implementation Plan" 至文末
* **Standard:** `implementation-readiness-standard.md`（egm-implementation-readiness、egm-codebase-details）；egm-style 用人格自带规范
* **Date:** 2026-12-04
* **评审员:** egm-implementation-readiness（下录 Part 1）、egm-codebase-details（待附录）、egm-style（待附录）

---

# Part 1 — egm-implementation-readiness（原文未改动）

# Implementation Readiness Audit — `design_draft.md` §"Detailed Implementation Plan" (lines 272–372)

**Lens:** egm-implementation-readiness (REVIEW mode) · **Rubric:** implementation-readiness-standard.md (Zero-Decision Rule; Phasing & Checkpoints; File Boundary; Test Plan)
**Grounding:** repo tree at `/data/user/0/ai.antigem/files/home/xiaole-ai` verified read-only (file existence, `grep` of call sites, build config). Claims below marked "verified" were checked against the tree.

---

## BLOCKER

### B1. WP3 item 37 strips app-process `su` execution one full WP before its ~17 call sites migrate, contradicting the synchronized plan's own transitional instruction
* **Affected scope:** item 37 (line 325, `BoundedRootCommandExecutor.kt`), WP3 header (line 315), WP4 items 41–47 (lines 332–338), WP0 item 2 (line 281).
* **Finding:** Item 37 says "app 进程内 `su` 启动移除" in WP3. Verified: `BoundedRootCommandExecutor` is referenced by 17 production files (`DmpQueryTransport`, `AgentFileReferenceGateway`, `RootAccess`, `PhoneAppTools`, `AgentLocalTools`, `AgentImageTools`, `ChatImageSearchTools`, `AgentStructuredDeviceTools`, `DeviceStateMutations`, `DisplaySoundControls`, `LogcatQuery`, `SystemStateControls`, `AgentColorOsMemoryTools`, `AgentPrivateDatabaseTools`, `VirtualDisplayController`, `AgentAppRoot` + itself). All of these migrate only in WP4 (items 44/45/47). Between WP3 completion and WP4 completion, every Root operation through these sites has no execution path — violating the standard's requirement that each phase leave the codebase stable **and testable** (existing tests around `RootCommandEnvelopeTest`/device behavior would go red at the WP3 gate).
* **Contradiction:** The synchronized plan (Task 5 Step 4) explicitly says "Remove app-process command execution from `BoundedRootCommandExecutor`; **retain only transitional probe behavior until Task 7 migrates its callers**." WP0 item 2's 废止清单 does not include Task 5 Step 4 among the plan rows to revise, so after WP0 both instructions remain live and mutually inconsistent. The 废止清单's own invariant ("发现新矛盾行先补表") forces the implementer to invent the resolution — exactly the impactful decision the standard forbids.
* **Guidance:** Either (a) move item 37 to the end of WP4 (after items 41–47), or (b) add an explicit 废止清单 row for Task 5 Step 4 defining the transitional contract (what `BoundedRootCommandExecutor` does between WP3 and WP4, and which tests stay green), and state in the WP3/WP4 headers that items 41–47 must precede item 37.

---

## MAJOR

### M1. Trust-chain semantics have no in-scope test home: §1 says "WP3 instrumentation", WP3 has none, WP6 defers all device work
* **Affected scope:** Technical Plan §1 (line 138: "`LibsuInternalsSmokeTest` 只证类存在，不证信任链语义（语义靠 WP3 instrumentation 断言）"; line 146 "隐藏 API 证据表（API 34–37…）随 WP3 产出") vs WP3 items 29–40 (lines 317–328) and Verification Plan line 368 ("E2E/Integration（发布门槛，本轮不执行）").
* **Finding:** No item in WP3 creates an instrumentation test (`app/src/androidTest` appears nowhere in the inventory), and no item produces the API 34–37 hidden-API evidence table (its destination is also unstated — presumably `docs/XIAOLE_ARCHITECTURE.md` from WP0 item 3, but that file is authored before WP3 runs). The plan's own resolution is "release gate", which directly contradicts the feature-range claim that WP3 instrumentation asserts trust-chain semantics. A fresh implementer cannot tell whether to write instrumentation tests in WP3, and the WP3 证伪检查点 (item 31) has no defined artifact to record falsification.
* **Guidance:** Pick one: add explicit `app/src/androidTest/...` test file(s) to WP3 for wrong-UID/signature rejection, or amend line 138/146 to state the semantics are asserted at the release gate and name the file (e.g. `docs/XIAOLE_ARCHITECTURE.md`) and the WP that appends the API 34–37 evidence table.

### M2. Test plan gaps contradict Verification Plan's coverage claim ("gateway 行为全覆盖"); several new components have zero test entries
* **Affected scope:** Verification Plan line 367 vs items 30/33/34/35/36 (lines 318, 321–324); item 40 (line 328).
* **Finding:** No test file exists in the inventory for: **`RootExecutionGateway` itself** (item 36 creates it; Verification Plan claims "新增契约/注册表/台账/gateway 行为全覆盖"; the synchronized plan Task 5 had `RootExecutionGatewayTest.kt`, which the amendment drops); `RootWorkerResultSpool` semantics (交付即删、TTL、墓碑映射 — item 34 and design §2 say "钉定并测试"); `RootWorkerAudit`/`fetchAuditRing` (item 33); `RootWorkerRootService` idle-exit and `SELF_SUPERSEDED` 接管不变式 (item 30); `RootWorkerSupervisor` process-group/deadline kill (item 35). The "Unit Tests" list (line 365) covers none of these. Acceptance criteria that therefore have no test path in the plan: spool retention ordering (墓碑 ≥ 台账 ≥ sidecar TTL), takeover invariants, audit no-body guarantee, gateway fail-closed routing itself.
* **Guidance:** Add named test files (e.g. `RootExecutionGatewayTest.kt`, `RootWorkerResultSpoolTest.kt`, `RootWorkerRootServiceTest.kt` or equivalent) to WP3/WP4 and extend the Verification Plan's Unit Tests list accordingly.

### M3. Numeric bounds left unpinned across the plan (Zero-Decision Rule failure)
* **Affected scope:** item 16 (line 301, 三层时限默认值), item 17 (line 302, `TASK_REJECTED_CAPACITY` threshold), item 30 (line 318, idle-exit 宽限期), item 34 (line 322, 小内联尾上限、spool 总量上限、TTL), item 36 (line 324, 超时/输出上限), design §1 line 144 (retry bound N / window M).
* **Finding:** Every value that shapes semantics — call-timeout / task-deadline / session `idleTimeout`/`maxLifetime` defaults, spool inline-tail byte cap, spool total-size cap and TTL, registry admission limit, idle-exit grace period, `SELF_SUPERSEDED` retry count and reconciliation window M — is marked "实施中钉定". These are pre-determinable constants (the standard's example: "selecting a dependency / deciding how to handle a new edge case"), not implementation detail. Two implementers will produce behaviorally different systems (e.g. different TTL ⇒ different tombstone lifetime ⇒ different decision-table outcomes).
* **Guidance:** Pin concrete values (or tight numeric ranges with a named constant file) in the plan before WP3; the constraints already stated ("远低于 Binder 事务上限") can bound them.

### M4. Amended DTO/verifier/API signatures: old signatures are struck but replacements are only semantic
* **Affected scope:** 废止清单 row "计划 `:79/:80/:105`" (line 126) consumed by items 16, 18, 19, 29, 32 (lines 301, 303–304, 317, 320).
* **Finding:** The plan's concrete Kotlin signatures (`RootWorkerRequest(..., deadlineElapsedRealtime, ...)`, `RootWorkerResult(..., stdout, stderr, ...)`, `verify(uid, androidUser, signingCertificate)`) are abolished and replaced with semantic descriptions: "deadline 字段拆三层语义", "结果改 spool/FD + 小内联尾", "验证器改 `(uid) → (user, signer set)` 解析器接口 + lineage 实现". The concrete field sets / method signatures of the new `RootWorkerRequest`, `RootWorkerResult` (which fields carry the `ParcelFileDescriptor`, inline tail, `truncated`, tombstone codes), the three deadline fields, the resolver interface, and the `IRootWorker.aidl` method list beyond item 29's one-line enumeration are not pinned anywhere. API-signature design is explicitly listed in the standard as a decision that must be documented, not left to the implementer.
* **Guidance:** Write the replacement interface block (constructor/field lists or Kotlin declarations) into item 16/18/29 or the WP0 revision target, the same way the old plan pinned them.

### M5. Reason-code mapping table has a schema but no rows: user copy, repair actions and retryability are unwritten
* **Affected scope:** item 16 (line 301, "映射表（码/含义/检测点/受众/文案/下一步/可否重试）"); design §4 (line 200) defines the columns and the code list.
* **Finding:** Neither the amendment nor the plan contains per-code 用户文案 / 下一步动作 / 可否重试 values for the ~15+ codes (`ROOT_WORKER_*`, `TASK_*`, `WORKER_*`, `ROOT_ACCESS_LOST`, `TASK_CANCEL_UNCONFIRMED`, `TASK_REJECTED_CAPACITY`, …). The implementer must author user-facing error copy and repair-entry mapping — a UX and error-handling design decision — to satisfy an acceptance criterion (fail-closed "给修复入口", CUJ 3).
* **Guidance:** Add the full row set (or pin it in `docs/XIAOLE_ARCHITECTURE.md` as a WP0 deliverable with the row content specified now).

### M6. File-boundary violations: bare class names, directory globs, and "grep 权威清单" deferral instead of exact paths
* **Affected scope:** item 47 (line 338: `AgentImageTools`、`ChatImageSearchTools`、`DeviceStateMutations`… without `.kt` or paths, "以 grep 权威清单为准"), item 27 (line 312: `ui/screens/dashboard/`（Modify）), item 49 (line 340: "各迁移家族的调用方测试（Modify/Create）" — no paths), item 60 (line 354: `ui/theme/**`、`ui/components/**`), item 61 (line 355: "Robolectric/Compose 测试（Create/Modify）" — no paths), item 21 (line 306: test directory entry).
* **Finding:** The standard requires explicit repository-relative paths "suitable for enforcing a write allowlist" and permits globs only for generated output. The plan deliberately punts to a grep run at implementation time (with write-back into WP0 docs), producing a moving allowlist. Verified: every class named in item 47 exists at exactly one path and matches the real `BoundedRootCommandExecutor` call sites, so the list *can* be pinned mechanically today (e.g. `agent/tool/AgentLocalTools.kt`, `agent/tool/chat/AgentImageTools.kt`, `agent/tool/device/DeviceStateMutations.kt`, …). Items 49/61 name zero files, so "which tests change" is an open write-allowlist question during WP4/WP5.
* **Guidance:** Expand items 47/49/61 to full paths now (the grep verification is already reproducible), and replace the item 27/60 globs with the specific files (`DashboardScreen.kt`/`CapabilityHubScreen.kt`; the concrete theme token and component files).

### M7. WP1 residual inventory omits a verified residual file
* **Affected scope:** items 6–12 (lines 288–294) vs tree.
* **Finding:** Verified with grep: `app/src/test/kotlin/ai/xiaole/app/agent/runtime/EntrySurfaceGuardTest.kt` contains `etaVoiceSurfaceDismissal` (2 occurrences) but is not listed (item 12 covers only `AgentOverlayVisibilityPolicyTest.kt`; item 9 covers `EntrySurfaceGuard.kt` only). This contradicts the Goal 2 / §5 claim that the known-residual list covers "调用点与测试命名". The item 15 scan gate will catch it mechanically, but as a write-allowlist it is incomplete, and the WP0 diff-自检 philosophy ("凡被矛盾的行都在清单内") is violated by the plan's own inventory.
* **Guidance:** Add the file to item 12 (or item 9) with its rename scope.

### M8. Item 23 references a nonexistent test file
* **Affected scope:** item 23 (line 308: `app/src/test/kotlin/ai/xiaole/app/agent/device/RootAccessTest.kt`（Modify）); same stale name in plan Task 1 Files (plan line 51).
* **Finding:** Verified: no `RootAccessTest.kt` exists; the device test tree has `RootAccessPolicyTest.kt`, `RootAccessStatusModelTest.kt`, `RootManagerBackendTest.kt`. "Modify" is impossible and the implementer must decide which existing file carries the "识别≠授权" behavior (or create a new one). WP0 item 2's plan-revision list does not include correcting this stale path.
* **Guidance:** Name the real target file(s) or mark the entry "Create", and add the correction to the WP0 plan-revision scope.

### M9. File entries missing relative to the synchronized plan and the feature-range sections
* **Affected scope:** WP3 (no `AndroidManifest.xml` entry), WP5 items 50/53, WP6 item 62; plan File Map lines 42/208; parent design阶段2 dashboard spec.
* **Finding:**
  1. `app/src/main/AndroidManifest.xml` — the plan's File Map/Task 3 says "Modify `AndroidManifest.xml`" (component wiring, non-exported checks) and WP6 item 63 only *checks* the Manifest; no WP item owns any Manifest change. After WP0 (item 2: "File Map 以本设计为准修订"), the plan row loses its home.
  2. `DashboardScreen.kt` — plan Task 8 says "Modify `DashboardScreen.kt` … status projection" (worker health distinct from Hook/HAL) and parent design gives the dashboard an "活动任务摘要" + worker/Root status; WP5 has no `DashboardScreen.kt` entry (item 53 covers only `AgentAppRoot.kt`; item 27 is only helper visibility). Verified `DashboardScreen.kt` exists and already renders `activeTasks`/`rootState`, so the delta (feed from `DeviceTaskProjection`/worker status) is real but unowned.
  3. WP5 item 50 "吸收 `ScheduledTaskDetail`" leaves the fate of `ui/screens/scheduled/ScheduledTaskDetailScreen.kt` (delete vs repurpose) and its three call sites (`AgentAppRoot.kt:948`, `AgentAppShell.kt:516`, `ScheduledTasksScreen.kt:173` — verified) unspecified, and "报告路由" has no named route class.
* **Guidance:** Add explicit entries (including "Delete/Repurpose `ScheduledTaskDetailScreen.kt`" and the report-route class name), or state explicitly that no Manifest change is required and why.

### M10. v1-baseline upgrade/backup test committed in the NFR has no home in the plan range
* **Affected scope:** NFR Rollout (line 270: "升级测试从 v1 起") and §6 (line 212: "验收含'从 v1 基线升级测试'") vs Verification Plan (lines 364–368) and WP6 (lines 359–360).
* **Finding:** The audited range's Verification Plan covers build/unit/static/E2E-smoke only; no WP item creates the `xiaole.db` v31 / `xiaole-backup` v1-baseline upgrade test or registers it in `docs/XIAOLE_RELEASE.md` (item 62 lists P0 smoke, HyperOS, `SELF_SUPERSEDED` and plan Task 3/8 leftovers — not the upgrade test). This is a plan-vs-feature-range contradiction of the kind in scope for this audit.
* **Guidance:** Add the upgrade test (file + assertions) to WP1 or WP6 and to the Verification Plan / release checklist.

### M11. Ledger storage placement and crash-safety mechanism delegated to implementer
* **Affected scope:** item 24 (line 309: "存储落位（复用现有 DataStore 惯例）… 崩溃安全追加与逐迁移更新").
* **Finding:** The schema is fully specified (8 fields, no command bodies — good), but the store file name/location and the write mechanism are not: the repo's DataStore convention (verified: `data/datastore/SettingsDataStore.kt` + repository wrappers) is atomic whole-file preferences, while the required semantics are "崩溃安全**追加**与逐迁移更新" with ordering guarantees that matter to the decision table (`ackRecorded` vs `lastObservedState` consistency). Reconciling journal-append semantics with DataStore is a persistence-design decision (the standard's "choosing a database schema" case).
* **Guidance:** Pin the store (file name + class name + directory) and the exact write ordering/idempotency rules for `ackRecorded`/`lastObservedState` updates.

---

## MINOR

### N1. Item 20 misses two required `RootWorkerStatus.kt` changes
Item 20 (line 305) adds `lastTransitionAt`, `SELF_SUPERSEDED` recovery and bootstrap subcodes, but omits (a) the `INTERRUPTED`→`CRASHED` worker-state rename mandated by the plan-row revision (计划 `:56`, line 124) and (b) the `protocolVersion` field in the plan's `RootWorkerStatus(state, protocolVersion, reasonCode, lastTransitionAt)` interface. Verified current code: `RootWorkerConnectionState` has `INTERRUPTED` and the status record has no `protocolVersion`. Add both to item 20's steps.

### N2. Cross-item dependency inside WP2 unstated
Item 16 (line 301) makes `RootWorkerContract` "消费 `RootTaskSourceTypes`", but `RootTaskSourceTypes.kt` is created in item 24 (line 309), seven entries later. State the intra-WP ordering (24 before 16) or split the WP.

### N3. Dual WP ownership of `AgentAppRoot.kt` and `RootAccess.kt`
Both files appear in WP2 (items 22/26) and WP4 (item 47) with no ownership note. With item 47's "以 grep 为准" deferral, double-edit conflicts are likely. Add a per-file ownership note.

### N4. Item 20 bootstrap subcode naming vs the §4 prefix convention
`BOOTSTRAP_FAILED/HANDOFF_FAILED/PROTOCOL_MISMATCH/UNAVAILABLE` (line 305) are written without the `ROOT_WORKER_*` prefix that §4 (line 200) mandates for reason codes. Clarify whether these are `RootWorkerConnectionState` values or reason codes so the namespace rule stays testable.

### N5. WP5 screen items leave ViewModel/State file names unspecified
Items 54–57 (lines 348–351) say "+ ViewModel/State（Create）" without paths (e.g. `ui/screens/workbench/WorkbenchViewModel.kt` vs a `…State.kt`). Name them for allowlist hygiene.

### N6. Item 61 omits 横竖屏 explicitly
Parent design阶段2 acceptance requires 横竖屏 (orientation) verification; item 61 (line 355) lists "五栏切换/返回/深链/空态/错误态/字体放大/宽屏/无模糊回退". Add orientation explicitly (or state 宽屏 covers it).

---

## QUESTIONS

### Q1. `RootShellDeviceController.kt` absence from WP4 — intentional transitive coverage?
Parent design `:215` names `RootShellDeviceController.kt` among the files whose Root operations must route through `RootExecutionGateway`; it appears nowhere in WP4. Verified it holds no direct `su`/`app_process`/`BoundedRootCommandExecutor` references (its privileged effects run through `VirtualDisplayController`, covered by item 45). Confirm transitive coverage is intended so the grep-derived authority list closes the parent design's row without surprises.

### Q2. Destination and ownership of the API 34–37 hidden-API evidence table
Lines 138/146 say it is produced "随 WP3", but WP0 item 3 creates `docs/XIAOLE_ARCHITECTURE.md` earlier and WP3 items list no doc writes. Confirm the table lands in `XIAOLE_ARCHITECTURE.md` and which item updates it (ties into M1).

### Q3. `LibsuInternalsSmokeTest` feasibility as a JVM unit test
Item 39 (line 327) asserts presence of libsu internal classes in the pinned artifact; that requires those AAR classes on the `testDebugUnitTest` classpath (or a jar/AAR introspection approach). Confirm the current unit-test setup exposes them, or specify the reflection/artifact-inspection mechanism.

### Q4. Q1 (version series) blocking scope
Item 13 (line 295) blocks only the version-口径 sub-item while items 14–15 proceed. Confirm that the WP1 exit gate ("全绿", item 15) is not considered failed while the version sub-item remains blocked — the phrasing is consistent but worth an explicit nod for checkpoint reporting.

---

## Verified-clean (checked, no finding)

- All Modify targets of items 6–12, 16–20, 22, 26–28, 37–38, 41–48, 50–53, 58–59 exist at the stated paths; `values-b+zh+Hans`/`values-b+zh+Hant` locales exist as stated (item 10).
- Items 21's five test files exist (Modify is correct); item 39/40 Create targets do not yet exist.
- Build claims verified: AGP `9.5.2` and `libsu service 5.2.2` (already declared, `app/build.gradle.kts:208`), `buildFeatures` currently lacks `aidl` (item 13 is needed), `versionCode 2026112501` / `versionName "4.0.0"` match item 13's stated现值.
- WP4 family list matches reality: the two `ProcessBuilder("su"...)` sites in `ShellProcessSupervisor.kt` (lines 91, 481) and one in `DetachedTaskSupervisor.kt` (line 490) match items 41–42; the three `app_process` launch sites (`PhoneAppTools.kt:50`, `VirtualDisplayController.kt:719`, `VirtualDisplaySessionResources.kt:89`) match items 44–45; item 47's classes correspond 1:1 to the actual `BoundedRootCommandExecutor` reference set.
- Item 24's ledger schema (8 fields) matches design §2 line 170 exactly; opClass domain, tombstone codes, decision-table rules (items 16–17, 25) are consistent with lines 163–188; `ScheduledTaskDetail` exists at `AppRoute.kt:52` as item 50 assumes.
- WP0's 废止清单 anchors (item 1) cover all 10 design line references named in Goals/§1; item 2 covers all plan rows listed in the 废止清单.

---

# Part 2 — egm-codebase-details（原文未改动）

# Goldfish Review — `egm-codebase-details`, Mode: REVIEW (Document Audit)

**Target:** `.egm/stage1-3/design_draft.md`, DetailedRange = `## Detailed Implementation Plan` → EOF (items 1–63, WP0–WP6, Verification Plan)
**Rubric:** `implementation-readiness-standard.md` (Zero-Decision Rule; exact file boundary; actionable steps; test plan)
**Grounding checked:** repository tree at `/data/user/0/ai.antigem/files/home/xiaole-ai` (incl. uncommitted working tree), `.egm/xiaole-ai/design_draft.md`, `docs/superpowers/plans/2026-12-04-root-worker.md`, cached `libsu service-5.2.2.aar`

---

## Blocker

### B1. WP5 (items 50–61) file inventory collides with live code and omits every file the plan must actually disposition

**Affected scope:** items 50, 52, 53, 54–57, 58–61; `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt:429–530`; `app/src/main/kotlin/ai/xiaole/app/ui/screens/`

**Discrepancy:** The plan presents the four top-level pages as clean `Create` at new package paths, but the tree already contains mounted implementations of those routes:

- `AppRoute.Workbench` (:452), `AppRoute.Security` (:491), `AppRoute.Profile` (:510) currently render `CapabilityHubScreen` (`ui/screens/dashboard/CapabilityHubScreen.kt`) with action lists (workbench_chat/terminal/scheduled, security_permissions/root, profile_providers/settings/backup).
- `AppRoute.ToolCatalog` (:474) currently renders `AgentToolsScreen` (`ui/screens/tools/AgentToolsScreen.kt` + `ToolCard.kt` + `toolsState`/`AgentToolsAction` wiring in `AgentAppRoot.kt`/`AgentAppViewModel.kt`).
- `ui/screens/permissions/PermissionHealthScreen.kt` already displays the `PermissionHealthStore` facts item 56 says the new `SecurityScreen` will "复用".
- Item 50 absorbs `ScheduledTaskDetail` (`AppRoute.kt:52`, `data class ScheduledTaskDetail(val taskId: String)`), but neither `ui/screens/scheduled/ScheduledTaskDetailScreen.kt` nor `ScheduledTasksScreen.kt` (its navigation call site) appears in the inventory.
- The five-tab shell is already built in the working tree: `AgentAppShell.kt:235–244` `TopLevelNavigationBar` maps `Dashboard/Workbench/ToolCatalog/Security/Profile` to `R.string.route_*`, strings exist (`strings.xml:27–31`), `AgentNavigator.kt:108–111` treats them as top-level. None of this is in HEAD; it is uncommitted work. Items 50/52/53 describe as to-be-built what the tree already ships.

The plan never states whether `AgentToolsScreen.kt`/`ToolCard.kt`, `CapabilityHubScreen.kt`, `PermissionHealthScreen.kt`, `ScheduledTaskDetailScreen.kt` are deleted, absorbed, or kept as drill-downs. A fresh executor must make that architectural choice (Zero-Decision Rule violation) and, under a Phase-5 write allowlist built from this inventory, cannot touch those files at all. Creating `ui/screens/catalog/ToolCatalogScreen.kt` alongside the mounted `AgentToolsScreen` would produce two competing Tools pages.

---

## Major

### M1. Item 23 names a test file that does not exist (labeled `Modify`), and items 22–23 describe behavior already implemented and pinned in the tree

**Affected scope:** item 22, item 23; `app/src/test/kotlin/ai/xiaole/app/agent/device/RootAccessTest.kt`; `RootAccess.kt`; `RootAccessPolicyTest.kt`

**Discrepancy:** `RootAccessTest.kt` exists neither in the working tree nor in `HEAD` (history has only `RootAccessPolicyTest.kt` and `RootAccessStatusModelTest.kt`). A `Modify` label asserts the file exists now — it does not. Moreover, the change item 22 prescribes is already in the tree: `RootAccess.kt` defines `internal fun shouldProbeRoot(explicit, suPresent, backend, wasGranted) = explicit || suPresent || backend != RootBackend.UNKNOWN || wasGranted`, and `RootAccessPolicyTest.kt` pins exactly the claimed behavior in `knownManagerMayProbeWithoutPathSuButUnknownBackendDoesNotPrompt` (`shouldProbeRoot(explicit=false, suPresent=false, backend=BAKASU/KERNELSU, wasGranted=false) == true`) plus "识别≠授权" in `availabilityDoesNotGrantRootWhileWaiting`. In `HEAD`, `RootAccess.kt` has no `shouldProbeRoot` at all — this landed as uncommitted work. As written, the plan sends an implementer to re-implement finished behavior in a nonexistent file. If the intended delta is narrower (e.g. still probing after `AUTOMATIC_REQUEST_ATTEMPTED=true && !wasGranted`, or probing a manager-specific `su` path when PATH lookup fails — the current probe runs bare `ProcessBuilder("su", …)` and therefore always fails with `ROOT_UNAVAILABLE` when `su` is not in PATH), that delta is not stated.

### M2. WP1 file inventory omits two files containing true brand residuals — item 15's gate ("真残留清零") is unreachable within the listed files

**Affected scope:** items 4–12, 15; `app/src/test/kotlin/ai/xiaole/app/agent/runtime/EntrySurfaceGuardTest.kt`; `app/src/test/kotlin/ai/xiaole/app/agent/runtime/AgentRuntimeRequestConfigResolverTest.kt`

**Discrepancy:** Enumerating the actual residual set (patterns from item 4) gives, beyond the files items 6–12 cover:

- `EntrySurfaceGuardTest.kt:26,49` — test names `etaVoiceGuardExcludesXiaoleUntilTheVoiceWindowIsDismissed`, `etaVoiceOwnedDismissalCanRetryWithoutSendingBackToTheUnderlyingApp`; `:34,57` — `etaVoiceSurfaceDismissal = {` parameter usage. Not in the inventory (item 12 lists only `AgentOverlayVisibilityPolicyTest.kt`).
- `AgentRuntimeRequestConfigResolverTest.kt:64,82` — test names `etaVoiceRequestUsesRuntimeConfigAndUpdatesArchiveMetadata`, `etaVoiceRequestKeepsEntryToolSwitchesWhileTakingRuntimeModel`. Not in the inventory.

The design text ("…`etaVoiceSurfaceDismissal` …及其调用点与测试命名"是必清项) implies these are mandatory clears, but the per-file inventory (the thing that enforces the write allowlist) omits them. Confirmed-match inventory entries: items 6–12 all check out (`AgentOverlayVisibilityPolicy.kt:38,41,47,48`, `AgentRuntimeService.kt:980,995,1185`, `AgentRuntimeRunExecutor.kt:112`, `EntrySurfaceGuard.kt:123,130`, `strings.xml:296` / `values-b+zh+Hans:287` / `values-b+zh+Hant:275`, `AgentOverlayContent.kt:511`).

### M3. Items 27 and 38 are already implemented in the working tree; the plan asserts outstanding work that does not exist

**Affected scope:** item 27 (`ui/screens/dashboard/`), item 38 (`RootCommandEnvelope.kt`)

**Discrepancy:**
- Item 38: "marker 改名收口（小乐命名）且只判授权不判成功". The tree already has `private val marker = "XIAOLE_ROOT_GRANTED_$token\n"` and grant-only semantics (`inspect` → `Output(granted, …)`, `denied = completed && !granted`; class doc: "避免把命令自身的非零退出误判为授权撤销"). In `HEAD` the marker was `ETA_ROOT_GRANTED_$token` — the rename already landed uncommitted. Nothing remains of this item as written.
- Item 27: "active-task helper 可见性收口（internal 归位）". The only active-task helper, `dashboardActiveTaskCount` (`DashboardScreen.kt:44`), is already `internal fun` (also `dashboardRootCapability`, :52). Either the fix landed with the uncommitted dashboard work or the item targets something else — nothing in the tree matches the described defect.

Related baseline drift (context for M1/M3/B1): the plan predates the uncommitted working tree. Some listed items are done (22/23, 27, 38, part of 50–53), while others are genuinely open (e.g. item 26: `AgentAppRoot.kt:183` still reads `collectAsStateWithLifecycle(initialValue = RootAccessState())`; item 51: no `snapshotFlow` in `AgentNavigator.kt` yet). The plan needs re-basing on the current tree before it can serve as an allowlist.

### M4. WP4 item 46 enumerates 3 of ≥5 installer-family files that route commands through the root shell

**Affected scope:** item 46; `app/src/main/kotlin/ai/xiaole/app/agent/terminal/linux/`

**Discrepancy:** `LinuxPackageProfiles.kt:179,200` (`LinuxPackageProfileInstaller`) and `PinnedLinuxToolInstaller.kt:63` also execute via `InstallerShellRunner.run(...)`, and `InstallerShellRunner` itself (defined in `AlpineEnvironmentInstaller.kt:422`) spawns `ShellProcessSupervisor().startShellProcess(...)` — i.e. the `su` path covered by item 41. Neither of those two files is listed, and the plan's claim that the three listed files are the Root 安装 family is not what grep shows. The WP4 header hedge ("权威清单以 grep 落地") does not satisfy the standard's exact-path requirement for the allowlist.

### M5. Inventory granularity fails the write-allowlist requirement for several items

**Affected scope:** items 24, 47, 49, 54–57, 60, 61

**Discrepancy:** The standard requires exact repository-relative paths (directory globs only for generated output). Violations in range:
- Item 60: `ui/theme/**`、`ui/components/**` — globs over ~35 existing hand-written files (`ui/components/` alone has 30+ files incl. `chat/`, `pane/`), none generated.
- Items 54–57: "+ ViewModel/State（Create）" — 8+ files with no names or paths.
- Item 49 ("各迁移家族的调用方测试（Modify/Create）"） and item 61 ("Robolectric/Compose 测试…`ToolCatalogUiTest` 等同步") — no paths at all.
- Item 24: "+ 存储落位（复用现有 DataStore 惯例）" — the DataStore-backed store has no path; only `RootTaskSubmissionLedger.kt`/`RootTaskSourceTypes.kt` are named.
- Item 47: 12 of 14 names lack `.kt` and paths (all exist and are genuine `BoundedRootCommandExecutor` referencers — see Verified list — but the paths differ across `agent/tool/`, `agent/tool/chat/`, `agent/tool/device/`, `agent/tool/personal/`, `agent/context/`, `agent/device/`).

---

## Minor

### N1. WP1 scan spec does not compose with its own allowlist, and scope is unspecified
**Affected scope:** items 4, 5; `scripts/scan-brand-residuals.sh` spec
**Discrepancy:** (a) None of the four spec'd patterns (`eta[A-Z_]`、`_eta`、`Eta[A-Z]`、`overlay_result_open_eta`) matches anything in the three allowlisted files — verified zero hits in `LICENSE` (only incidental substrings like "retains"/"detail"), `docs/THIRD_PARTY_NOTICES.md`, and `docs/WHY_ETA.md` (no `Eta`/`ETA` token at all). The allowlist is either dead or the pattern set is wrong ("等" leaves it open). (b) Prose "Eta" mentions in `README.md`, `README_EN.md`, `docs/TECHNICAL.md`, `docs/AGENT_RUNTIME.md`, `docs/WHY_XIAOLE_EN.md` are matched by neither the patterns nor the allowlist. (c) Scan scope (repo vs `app/src`) is unspecified; `build/` outputs are not excluded — `app/build/intermediates/lint_partial_results/debug/lintAnalyzeDebug/out/lint-resources.xml` already matches `overlay_result_open_eta` and would count as a hit.

### N2. Item 13 assigns dependency verification to the wrong file
**Affected scope:** item 13, item 14
**Discrepancy:** `gradle/verification-metadata.xml` is auto-detected by Gradle from the root `gradle/` directory; "接入 dependency verification" needs no `app/build.gradle.kts` change. (The entry's other two duties are accurate: `buildFeatures` currently has only `buildConfig`/`compose`, AGP is 9.5.2 (AIDL off by default), `versionCode = 2026112501` / `versionName = "4.0.0"` match the stated 现值.)

### N3. Item 2 vs. item 20 disagree on the `INTERRUPTED` → `CRASHED` rename for the worker status model
**Affected scope:** items 2, 20; `RootWorkerStatus.kt:3–10`
**Discrepancy:** Item 2 mandates "worker 状态 `INTERRUPTED` 改 `CRASHED`（避免与任务态重名）" for the plan's status model, but item 20's change list for `RootWorkerStatus.kt` omits the rename — and the code's enum really does collide today (`RootWorkerConnectionState.INTERRUPTED` at `RootWorkerStatus.kt:9` vs `RootWorkerTaskState.INTERRUPTED` in `RootWorkerContract.kt:53`). An implementer must guess whether the rename applies to code.

### N4. Behavior-defining constants are deferred to the implementer
**Affected scope:** items 16, 34, 36; NFR Performance
**Discrepancy:** Admission cap (drives `TASK_REJECTED_CAPACITY`), spool TTL/total-size caps, inline-tail byte cap, per-op payload shape/caps, and the three-layer timeout defaults are all "上限钉定"/"随实施钉定". Their values determine observable behavior and test expectations; the standard's zero-decision bar covers them. Either pin numbers or pin a deterministic derivation rule.

---

## Questions

### Q1. AndroidManifest: is "no manifest change" the intended outcome?
The superseded plan's line 100 ("Modify `app/src/main/AndroidManifest.xml`") is silently dropped: the WP0 row anchors only `:99` and says "组件更名…；AIDL 方案补 `buildFeatures { aidl = true }`", and WP3 has no manifest entry. Inspection of the cached `service-5.2.2.aar` supports the omission being *correct*: `RootServerMain` resolves the service reflectively via `loadClass(ComponentName.getClassName())` (no `resolveService`), and `RootServiceManager.parseIntent` enforces component-set + "RootServices outside of the app are not supported" — no manifest registration needed. Please state "无 AndroidManifest 变更" explicitly so implementers don't resurrect the old entry, and give WP6's "Manifest/导出组件检查" (item 63) a concrete home (test or script).

### Q2. Trust-chain "WP3 instrumentation 断言" — is instrumentation in scope this round?
Technical Plan §1 (referenced by items 31/39) says trust-chain semantics rest on "WP3 instrumentation 断言", but `app/src` has only `main`/`test`, there is no `testInstrumentationRunner` or androidx.test dependency anywhere, and item 13's gradle changes don't add any. The Verification Plan defers all E2E to the release gate. Confirm the instrumentation assertions belong to the release-gate work (then `docs/XIAOLE_RELEASE.md`'s "待跑命令" must include the missing infra), or add the androidTest source set + runner to the inventory.

---

## Verified as matching the codebase (spot-check log)

- Parent-design anchors `:98/:102/:104/:106/:150/:200/:201/:202/:209/:215/:219` — every quoted phrase in the in-range WP0 item 1 exists verbatim at exactly those lines of `.egm/xiaole-ai/design_draft.md`.
- Root-worker plan anchors `:17/:19/:28/:38/:56/:79/:80/:105/:129/:130/:137` and Task 3 Step 4 / Task 8 — all quoted text present (note: "Modify `AndroidManifest.xml`" is line 100, not 99).
- `AgentRuntimeService`/`ScheduledTaskRunner` do **not** call `BoundedRootCommandExecutor` (only `RootAccess.isGranted` at `AgentRuntimeService.kt:455`, `ScheduledTaskRunner.kt:195,574,595`) — the item-1 correction of the `:209` table row is accurate.
- Item 47's holder family exactly matches the main-source referencers of `BoundedRootCommandExecutor` (14 named + `PhoneAppTools.kt`/`VirtualDisplayController.kt` covered by items 44/45).
- Item 41 "两处 `su`" ✓ (`ShellProcessSupervisor.kt:91,481`); item 42 `su`/`sh` paths ✓ (`DetachedTaskSupervisor.kt:490` / `:399,492`); item 45 "六处构造点" ✓ (six `exec.execute(` sites in `VirtualDisplayController.kt:226,291,467,504,773,801`); item 37 ✓ (`BoundedRootCommandExecutor.kt:35` `ProcessBuilder("su",…)`); item 44/45 app_process strings ✓ (`PhoneAppTools.kt:50`, `VirtualDisplayController.kt:719`, `VirtualDisplaySessionResources.kt:89`).
- `libxiaole_pty.so` ✓ (`ShellProcessSupervisor.kt:531` `PTY_EXECUTABLE`); `AgentRuntimeWire`/`AgentWireText` FD-lifecycle conventions ✓ (incl. the "不引入 AIDL" comment the design quotes); `PermissionHealthStore` ✓ (`ui/state/`); `ScheduledTaskDetail` ✓ (`AppRoute.kt:52`); `onWorkerRestart` ✓ (`RootWorkerTaskRegistry.kt:117`, called from `RootWorkerTaskRegistryTest.kt:48`).
- Rootworker Modify targets 16–20 all exist with their five test files; `RootWorkerStatus` lacks `SELF_SUPERSEDED`/`lastTransitionAt` and only has `ROOT_WORKER_STOPPED/UNAVAILABLE/PROTOCOL_MISMATCH/READY` reason codes (item 20's premise ✓); `RootWorkerIdentityVerifier` is the static tuple comparator item 18 describes; `RootWorkerRequest` has a single `deadlineElapsedRealtimeMs` and `RootWorkerResult` inlines `stdout`/`stderr` (items 16/18 premises ✓); `RootWorkerTaskState` already has the nine states.
- All `Create` targets confirmed absent: `docs/XIAOLE_ARCHITECTURE.md`, `docs/XIAOLE_RELEASE.md`, `scripts/scan-brand-residuals.sh`, `scripts/brand-residuals-allowlist.txt`, `gradle/verification-metadata.xml`, `app/src/main/aidl/`, `RootTaskSubmissionLedger.kt`, `RootTaskSourceTypes.kt`, `RootExecutionGateway.kt`, `RootWorkerRootService/Bootstrap/Client/Audit/ResultSpool/Supervisor.kt`, `LibsuInternalsSmokeTest.kt`, `RootWorkerClientTest.kt`, `PrivilegedLaunchGuardTest.kt`, `DeviceTaskProjection.kt`, `ui/screens/{workbench,catalog,security,profile}/`.
- libsu is already a declared dependency (`gradle/libs.versions.toml:32,73`, `app/build.gradle.kts:208` `implementation(libs.libsu.service)`, JitPack group pinned in `settings.gradle.kts:25`) — correctly no dependency-add entry in the inventory. Evidence pointers in Technical Plan §1 check out against the 5.2.2 AAR (root-shell launch template string, `putBinder`, `android.permission.BROADCAST_PACKAGE_REMOVED`, `createPackageContextAsUser`, `RootServiceServer$AppObserver`, LG `IntegrityManager` fallback).

---

# Part 3 — egm-style（待附录）

---

# Part 3 — egm-style（原文未改动）

# Style Goldfish 文档审计报告（REVIEW · Document Audit）

**Target:** `/data/user/0/ai.antigem/files/home/xiaole-ai/.egm/stage1-3/design_draft.md`
**Range:** `## Detailed Implementation Plan` 至文件末（行 272–372；WP0–WP6、文件清单、Verification Plan）
**Lens:** egm-style（清晰度、术语一致、定义无歧义、列表/表格良构、去浮饰、内部措辞矛盾、文件/符号命名一致）
**核查方式:** 引文与行号已对照 `docs/superpowers/plans/2026-12-04-root-worker.md`、`.egm/xiaole-ai/design_draft.md` 及仓库现状核实（只读）。

---

## Blocker

### B1. WP0 条目 2 的"逐条修订"枚举漏掉废止清单中计划 `:79/:80/:105` 三行
* **Severity:** Blocker
* **Affected Scope:** WP0 条目 2（行 281）；对照 Technical Plan §1 废止清单行（行 126）
* **Style Rationale:** 行 281 以"按废止清单计划行逐条修订 Task 1–4："起头，随后的枚举只列 `:17`、`:19/:28`、`:38`、`:56`、`:99`、`:129`、`:130`、`:137`，后缀"接口块改四元键与九状态"只覆盖 `:102` 行的内容。废止清单表中 `:79/:80/:105` 一行要求的三项接口修订——deadline 拆三层语义、`RootWorkerResult` 输出改 spool/FD、验证器改 `(uid) → (user, signer set)` 解析器接口——在枚举中完全没有对应文字。WP0 是"第一交付物"且行 274 规定"WP0 未完成前不动代码"；照枚举字面执行，计划文件将保留 `RootWorkerResult(..., stdout, stderr, ...)` 内联输出与单一 deadline 签名，与本文 §2 的传输/时限决策直接矛盾，恰是清单不变式要防的"第四套口径"。两种修法任选：把三行补进枚举，或把枚举降格为摘要并明写"以废止清单表为唯一执行依据"。当前措辞让两种读法都成立，是最危险的一种。

---

## Major

### M1. WP1 改名清单遗漏含真实残留的测试文件 `EntrySurfaceGuardTest.kt`
* **Severity:** Major
* **Affected Scope:** WP1 条目 6–12（行 288–294），尤其条目 12（行 294）
* **Style Rationale:** 条目 12 只列 `AgentOverlayVisibilityPolicyTest.kt` 作为测试同步对象，但仓库中 `app/src/test/kotlin/ai/xiaole/app/agent/runtime/EntrySurfaceGuardTest.kt` 第 34、57 行实含 `etaVoiceSurfaceDismissal`（已核实）。该清单自称逐文件，且 §5 的"已知真残留清单……及其调用点与测试命名"被定为必清项；漏一个文件使清单与"真残留清零"门槛（行 204、行 297）不能自洽，只能靠扫描兜底。清单的功能就是让执行者不必靠兜底。

### M2. 条目 13 的"本项阻塞"指代不明，且一项捆绑三件不相干的事
* **Severity:** Major
* **Affected Scope:** WP1 条目 13（行 295）；对照 Goals 行 30
* **Style Rationale:** 条目 13 同时承载 `buildFeatures { aidl = true }`、versionName/versionCode 口径、dependency verification 接入三件事，括注写"Q1 未决时**本项**阻塞、其余不受影响"。在编号清单里"本项"自然读作整条 13；但 Goals 行 30 的口径是"该**子句**阻塞，其余不受影响"。按字面执行，WP3 必需的 AIDL 开关会被 Q1（一个版本号问题）无谓卡住。要么拆条，要么把"本项"改为"版本子句"。另外 `aidl = true` 是 WP3（条目 29）的前置，放在"WP1 阶段 1 收尾"名下没有归属说明。

### M3. 条目 47 的"全部改调 `RootExecutionGateway`"与条目 48 的白名单互相矛盾（`RootAccess`）
* **Severity:** Major
* **Affected Scope:** WP4 条目 47（行 338）与条目 48（行 339）
* **Style Rationale:** 条目 47 把 `RootAccess.kt` 列入"全部改调 `RootExecutionGateway`"的注入持有者族；条目 48 的架构测试白名单却显式保留"`RootAccess` 探测"为直接 `su` 启动点，上位设计 `:209` 亦规定探测"保留为检测与 worker 启动前置"。二者不能同真：若 RootAccess 全部改调 gateway，白名单条目是死文本；若保留探测，"全部"就是错词。执行者据不同条目会写出两种代码。同一条目内文件名书写也不一致——`AgentLocalTools.kt`、`DmpQueryTransport.kt`、`AgentAppRoot.kt` 带扩展名与路径族前缀，而 `AgentImageTools`、`AgentStructuredDeviceTools`、`ChatImageSearchTools`、`LogcatQuery` 等裸名。

### M4. "冲突信封零字节"与"最小信封"的定义冲突
* **Severity:** Major
* **Affected Scope:** WP2 条目 21（行 306）"冲突零字节"；Verification Plan 行 365"冲突信封零字节"；对照 §2 行 186 定义
* **Style Rationale:** 范围内唯一的信封定义是"最小信封（仅调用方身份键 + 原因码，`workerTaskId` 空、`generation=0`）"——它含身份键与原因码，按字面不是零字节。测试项与验收项却写"零字节"。测试要断言的到底是"信封序列化为空"还是"结果负载为空"？两种断言实现不同。压缩词（"零字节""内容摘要相等性"，后者见条目 16 行 301）在验收语言里必须先给定义再使用。

### M5. 条目 29 接口清单里两个同名 `cancel` 并存
* **Severity:** Major
* **Affected Scope:** WP3 条目 29（行 317）
* **Style Rationale:** "execute/query/cancel/health + `fetchAuditRing` + 会话操作（start/input/resize/cancel）"在同一接口签名列表中出现两个 `cancel`，语义不同（任务取消 vs 会话取消）。文档其余处用 `TASK_CANCEL` 与 `TERMINAL_SESSION_INPUT/RESIZE`（§2 行 182–184）区分二者，此处同名符号冲突未消解；同一协议内方法名小写与操作码 SCREAMING_SNAKE 两套命名混用，且 `fetchAuditRing` 又是第三种（camelCase）。接口定义条目是符号命名的源头，应在此处钉死区分。

---

## Minor

### m1. WP 名称双口径，"九项与 WP2 对应"的映射悬空
* **Severity:** Minor
* **Affected Scope:** 行 274 vs WP2 标题（行 299）；对照 Goals 行 33
* **Style Rationale:** 行 274 写"WP2 中断项加固"，行 299 写"WP2 中断项与协议加固"（WP5/WP6 同样被缩写）。同一编号两个名字。另外 Goals 称中断项"九项……与 WP2 对应"，但 WP2（条目 16–28）含台账、`RootTaskSourceTypes`、状态码等协议加固项，而九项中的"全量测试重跑"实际落在 WP6/条目 63。"对应"需要一句话限定到条目号，否则是不可检查的断言。

### m2. 原因码两套写法：带前缀与缩写混用
* **Severity:** Minor
* **Affected Scope:** WP2 条目 20（行 305）"（BOOTSTRAP_FAILED/HANDOFF_FAILED/PROTOCOL_MISMATCH/UNAVAILABLE）"
* **Style Rationale:** 文档其余处强制 `ROOT_WORKER_*` 前缀（§4 行 200 命名空间约定；条目 36 行 324 全名）。条目 20 括注里的四个码既非全名、也未声明是 `RootWorkerStatus` 状态成员还是原因码。符号要么全名，要么明说缩写规则。

### m3. 评审引用格式不统一，且"六份评审一致"无锚点
* **Severity:** Minor
* **Affected Scope:** 条目 4（行 286）、条目 18（行 303）、条目 50（行 344）、条目 62（行 359）
* **Style Rationale:** "（评审 zoom-out m2）""（评审 B1 收敛）""M8/评审一致"三种引用体例混用（文件名+编号 / 纯编号 / 编号+"评审一致"）。行 286 的"（六份评审一致）"无法核实：文档头部（行 7）只列四份评审文件，且未给出编号锚点。"评审一致""（沿用项目现状）"（行 367）同属无证据概括——要么给出可查的条目编号，要么删掉计数与"一致"字样。

### m4. 同一概念三种叫法："事实 / 真实源 / 状态源"；玻璃回退两种叫法
* **Severity:** Minor
* **Affected Scope:** 条目 56（行 350）、条目 59（行 353）、条目 60（行 354）、条目 61（行 355）
* **Style Rationale:** "复用 `PermissionHealthStore` ……事实""接 worker 状态/台账/安装状态真实源""不造新状态源"是同一"单一状态源"概念的三种措辞。玻璃回退在条目 60 是"不透明回退"、条目 61 是"无模糊回退"——若是同一回退应统一命名；若是两种不同回退（关模糊 vs 关透明），需各自定义，否则验收断言无法落地。

### m5. `### Target Files to Create/Modify` 下混入非文件条目
* **Severity:** Minor
* **Affected Scope:** 行 276 标题；条目 15（行 297）、49（行 340）、61（行 355）、63（行 360）
* **Style Rationale:** 条目 15/63 是命令执行、条目 49/61 是测试族动作，不是"Target Files"。标题承诺的是文件清单；执行步骤应另立小节或在标题中写明"与执行步骤"。列表的类别与标题不符会削弱清单可核对性。

### m6. 条目 39 是唯一缺"理由："的条目
* **Severity:** Minor
* **Affected Scope:** 条目 39（行 327）
* **Style Rationale:** 全清单 63 项均以"理由：…"或"同理由"收尾，条目 39 只有括注。括注内容确实承担了理由的功能，但破坏了列表格式的一致性；补"理由：升级护栏。"即可对齐。

### m7. 多处压缩措辞不成句、不可执行
* **Severity:** Minor
* **Affected Scope:** 条目 22（行 307）、条目 27（行 312）、条目 44（行 335）、条目 49（行 340）、行 366
* **Style Rationale:** "后端与原因码收尾""internal 归位"没有动作对象；"合并为 worker 子进程入口操作码"把"子进程入口"与"操作码"两个概念黏成一个（条目 45 的同族表述"迁为 worker 子进程入口"才是正确粒度）；"理由：迁移不改调用方可见契约的验收。"是名词堆叠，歧义在"验收"修饰谁；"残留扫描三段式输出归零真残留"语序错误（应为"真残留归零"），字面读不通。另"爆炸半径控制"（条目 35 理由）是比喻性借词，可换"故障影响范围控制"。

### m8. WP4 标题"回写 WP0 文档"指代不明
* **Severity:** Minor
* **Affected Scope:** WP4 标题（行 330）；对照 §3 行 196
* **Style Rationale:** WP0 修订/产出三份文档（父设计、root-worker 计划、`docs/XIAOLE_ARCHITECTURE.md`），"WP0 文档"是哪一份？§3 行 196 又说权威清单"落地到**实施计划**为准"。grep 权威清单的规范落点必须唯一命名。

### m9. Verification Plan 的零星不一致
* **Severity:** Minor
* **Affected Scope:** 行 365–367
* **Style Rationale:** "uid 派生"小写与全文 `UID` 大写不一致；条目 21 的测试断言"无死代码路径"（行 306）不可测——死代码不存在是静态属性，不是行为断言，应改写为可断言表述（如"`onWorkerRestart` 不可调用/无恢复入口路径"）；"行为全覆盖"（行 367）无衡量口径，与"不设整体百分比"并列时显得是修辞而非门槛。

### m10. 条目 54–57 的 ViewModel/State 文件无名无路径
* **Severity:** Minor
* **Affected Scope:** 条目 54–57（行 348–351）
* **Style Rationale:** "`WorkbenchScreen.kt` + ViewModel/State（Create）"等条目只钉死 Screen 文件名，ViewModel/State 文件既无类名也无路径，与清单其余部分（逐文件精确路径）口径不一致，无法被 grep 或评审检查。

---

## Question

### Q1. "内容摘要相等性"的确切语义
* **Severity:** Question
* **Affected Scope:** 条目 16（行 301）；对照 Goals 行 33
* **Question:** DTO"不可变（构造期防御拷贝、内容摘要相等性）"——"内容摘要相等性"指 `equals` 按内容摘要比较、还是构造后校验摘要一致的完整性检查？与"构造期防御拷贝"的分工是什么？测试侧对应断言（条目 21 的哪一项）是哪一个？需要一句话定义，否则实现者各写各的。

### Q2. 资源键新名是否钉死
* **Severity:** Question
* **Affected Scope:** WP1 条目 10（行 292）
* **Question:** "`overlay_result_open_eta` 键改名（**如** `overlay_result_open_app`）"是全清单唯一带"如"的命名决定。阶段 1 门槛是"真残留清零"，任何名字都能过，但清单其余部分按确定性书写。是否钉死为 `overlay_result_open_app`？

---

**总体判断（就本范围）：** 结构与命名大体与仓库现状吻合（已抽验 WP1/WP2/WP4/WP5 的文件路径与符号名，除 M1 所列遗漏外均存在且拼写正确；计划文件的行号锚点 `:17/:19/:28/:38/:56/:79/:80/:99/:105/:129/:130/:137` 全部命中原文）。问题集中在三处：WP0 条目 2 的枚举完整性（B1）、"全部/本项/零字节"类全称词与定义的碰撞（M2/M3/M4）、以及压缩到不可执行的理由措辞（m7）。修复顺序建议：B1 → M1–M5 → 其余。

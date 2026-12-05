# Goldfish 头脑风暴评审报告 — egm-implementation-readiness（实施就绪/迁移与回滚）

* **Persona:** agents/implementation_readiness.md（egm-implementation-readiness）
* **Mode:** BRAINSTORM
* **Date:** 2026-12-04
* **报告原文如下（由 Goldfish 评审员产出，未改动）**

---

# Multi-Lens Brainstorm Review — "Xiaole AI: complete design stages 1–3 with a Root Worker bootstrap fix"

**Reviewer lens:** implementation-readiness / migration, backward compatibility, rollout & rollback safety. Reviewed against `.egm/xiaole-ai/design_draft.md`, `docs/superpowers/plans/2026-12-04-root-worker.md`, and the current (uncommitted) working tree of `/data/user/0/ai.antigem/files/home/xiaole-ai`. Findings ordered by severity.

---

## BLOCKER

### B1. The corrected bootstrap is exactly as unverified as the bug it replaces, yet "complete stage 3" is this cycle's deliverable
- **Dimension:** Rollout & Rollback Safety
- **Compatibility Hazard:** The fix replaces one unimplementable mechanism (binder exchange over socket/SCM_RIGHTS) with a stack of version-sensitive, non-SDK mechanisms: `ActivityThread.systemMain` / `createPackageContextAsUser` ("stable hidden APIs" — a contradiction in terms), `ServiceManager.addService("libsu-<pkg>", …, dumpPriority=0)`, and a binder handoff via `Bundle.putBinder` in a broadcast to a `RECEIVER_NOT_EXPORTED` receiver. Whether a UID 0 process can deliver such a broadcast to a NOT_EXPORTED receiver, and whether hidden-API access survives in an `app_process`-launched root process, are precisely the questions that only Android 17 + BakaSU real-device testing can answer — and that matrix is explicitly deferred (concept scope boundaries; `design_draft.md` §真机矩阵, lines 262–271). The previous "Approved" design shipped an unimplementable handshake precisely because it was reasoned about instead of executed. Repeating that failure mode on the P0 target is a release-blocking rollout risk, not a documentation item.
- **Evidence:** Concept ("stable hidden APIs", "dumpPriority=0", "BROADCAST_PACKAGE_REMOVED + RECEIVER_NOT_EXPORTED"); `design_draft.md` lines 98, 201 (current unimplementable text still "Approved"); plan lines 40, 115–120 (Task 3 asserts handshakes reach `READY` on device but no device work is scheduled in this cycle).
- **Migration Requirement:** Stage 3 must exit as "code-complete, device-unverified" with that label recorded; any release is gated on at minimum one bootstrap smoke test (worker start, binder handoff, one AIDL call) on the P0 combination; and the product-level fallback when the bootstrap fails on a device class (root features fully unavailable, `ROOT_WORKER_UNAVAILABLE`, no App-UID downgrade) must be written into the brief as accepted degraded behavior.

### B2. Terminal-state semantics contradict themselves for write tasks at worker death, and the mechanism to enforce them cannot exist as designed
- **Dimension:** Migration & Backward Compatibility (task projection schema semantics)
- **Compatibility Hazard:** The concept simultaneously states "worker process death marks unfinished tasks INTERRUPTED" and "lost acknowledgements yield OUTCOME_UNKNOWN and write operations are never replayed". For a `RUNNING` write when the worker dies, the outcome is unprovable — under the never-replay rule it must be `OUTCOME_UNKNOWN`, not `INTERRUPTED`. Worse, the registry that would record the transition is worker-memory-only (`RootWorkerTaskRegistry.kt` line 6 comment; design line 102 requires exactly this), so `onWorkerRestart()` (lines 117–131) marks records in a process that has none: a restarted worker has an empty map and dead code that can never run. Nobody marks anything unless the *app* projects worker death (via `workerInstanceId`/generation mismatch or `DeathRecipient`) into terminal states client-side. As written, two implementers will build two incompatible task-history schemas (which the app persists per `design_draft.md` line 193), and the write-replay safety property is undefined at its most critical boundary.
- **Evidence:** Concept text ("INTERRUPTED" vs "OUTCOME_UNKNOWN"); `design_draft.md` line 102; `RootWorkerTaskRegistry.kt` lines 6, 117–131 (`onWorkerRestart` on in-memory state; `ACTIVE_STATES` sweep).
- **Migration Requirement:** State a precedence rule in the brief: `ACCEPTED` (never started) → `INTERRUPTED`; `RUNNING` write → `OUTCOME_UNKNOWN` (never replayed); `RUNNING` proven-idempotent read → re-queryable. Assign the marking to the app-side projection keyed by `(androidUserId, uid, signing identity, workerInstanceId, generation)`, and delete or repurpose `onWorkerRestart` so no code implies durable registry recovery that does not exist.

---

## MAJOR

### M1. Three-way conflict on the handshake contract: approved design vs implementation plan vs this concept
- **Dimension:** Migration & Backward Compatibility (protocol contract)
- **Compatibility Hazard:** `design_draft.md` lines 98/200–202 still mandate a one-time socket/inherited-FD handshake with a secret ("握手 secret 通过继承 FD/stdin 传递"); the plan retains "handshake secret" semantics (Global Constraints line 17; Task 3 Step 2, lines 112–114, which asserts the secret is absent from argv/env/logs); the concept deletes the secret entirely and replaces it with a first-call nonce + UID/signature checks. The plan's Task 3 acceptance tests are unimplementable against the concept's model. An implementer reading the "approved" spec and the plan together cannot know which security contract to code.
- **Evidence:** `design_draft.md` 98, 200–202; plan 17, 105, 112–114 vs concept ("mutual authentication becomes a first-call nonce challenge … replacing the shell secret").
- **Migration Requirement:** Amend `design_draft.md` §独立 Root worker 与 Binder and plan Task 3 to the libsu/no-secret model before execution, or declare precedence in writing. Note the security-model change explicitly (removal of a transport secret is a downgrade of one stated invariant even if the replacement is sound).

### M2. Post-restart task rediscovery has no mechanism: no enumeration operation and no persisted task keys
- **Dimension:** Migration & Backward Compatibility
- **Compatibility Hazard:** "After app restart the app re-queries tasks by the multi-part identity" — but the protocol's operation set has only `TASK_QUERY`/`TASK_CANCEL` by key (`RootWorkerContract.kt` lines 26–35) and no scoped listing operation, and `DeviceTaskProjection` stores only `sourceType` + `sourceTaskId` with history "from existing persisted results" (`design_draft.md` line 193). If the app process dies with active tasks, the keys live only in the dead process's memory; the worker's tasks become uncancellable orphans, and their results are discarded at idle exit (`stopSelf()`), converting finished writes into `OUTCOME_UNKNOWN` for no reason.
- **Evidence:** `RootWorkerContract.kt` 26–35; `design_draft.md` 102, 193; concept reconnect semantics.
- **Migration Requirement:** Either persist the active key set (sourceType, sourceTaskId, expected workerInstanceId) in app storage, or add a `TASK_LIST`-style operation scoped to the caller identity; define the worker's result-retention window between task completion and idle exit.

### M3. Long-lived root daemon memory model: registry grows without bound and streaming terminal ops are modeled as deduplicable "tasks"
- **Dimension:** Rollout & Rollback Safety (daemon lifetime)
- **Compatibility Hazard:** `TERMINAL_SESSION_INPUT` / `TERMINAL_SESSION_RESIZE` are registry-admitting operations (`RootWorkerContract.kt` 26–35), and `RootWorkerTaskRegistry.accept` dedups by payload digest per `(ownerUid, androidUserId, sourceType, sourceTaskId)` with a `linkedMapOf` that has no eviction (lines 10, 14–47). Terminal keystrokes either collide with dedup (`TASK_ID_CONFLICT` on the second input) or each becomes a permanent record in a UID 0 daemon that "outlives the app process". Unbounded root-process memory is a slow OOM/kill path that silently converts live tasks to `INTERRUPTED`/`OUTCOME_UNKNOWN`.
- **Evidence:** `RootWorkerTaskRegistry.kt` 6–10, 14–47; `RootWorkerContract.kt` 26–35.
- **Migration Requirement:** Define which operations are registry tasks (START/CANCEL/FIXED_COMMAND) versus session-channel calls (INPUT/RESIZE routed by session handle, not admitted to the registry), plus an eviction policy (terminal/metadata TTL or cap) for the daemon.

### M4. "Root revocation mid-task terminates the task" has no detection mechanism
- **Dimension:** Migration & Backward Compatibility (semantics vs implementable behavior)
- **Compatibility Hazard:** A worker already running as UID 0 is not affected by root-manager revocation on any mainstream backend (Magisk/KernelSU/APatch/BakaSU gate `su` invocation, not running processes). The app-side `RootAccess` probe is pull-based (`RootAccess.kt` 112–186) and never runs during a task. As stated, the guarantee is unimplementable; worse, a false guarantee is exactly the class of overclaim this product's non-goals forbid (`design_draft.md` line 28).
- **Evidence:** Concept ("root revocation mid-task terminates the task"); `RootAccess.kt` (probe model, `markDenied` only after executor-confirmed su rejection, line 103–110); `design_draft.md` 104 (`ROOT_ACCESS_LOST`).
- **Migration Requirement:** Specify the actual semantics: revocation is detected at the next gateway checkpoint / periodic re-probe / user cancel; long-running tasks may continue as UID 0 until then; the task then terminates as `ROOT_ACCESS_LOST` (or `OUTCOME_UNKNOWN` if a write was mid-flight). Never claim automatic termination.

### M5. Version-skew and stale-daemon recovery is asserted, not designed
- **Dimension:** Rollout & Rollback Safety (app update path)
- **Compatibility Hazard:** "The process ends when the app is updated/uninstalled" is stated without mechanism. If a daemon from build N survives an update to N+1 (it is a UID 0 process holding old classes), the new app binds to it by the `libsu-<pkg>` name, the handshake reports `INCOMPATIBLE`, and every root feature is fail-closed behind `ROOT_WORKER_UNAVAILABLE` with only a vague "修复入口" (`design_draft.md` 104). The repair action — who may kill a UID 0 daemon and by what allowed path — is unspecified; killing via `su` would itself violate the "no privileged launches outside the gateway" rule unless explicitly allowlisted.
- **Evidence:** Concept daemon-mode bullet; `design_draft.md` 100, 104; plan line 40 (daemon mode + idle timeout).
- **Migration Requirement:** Define daemon fencing (worker identity includes its loaded code path / package lastUpdateTime), a well-defined shutdown operation the app may invoke on a stale daemon before starting a fresh one, and verify libsu 5.2.2's actual update/uninstall behavior against its source — state which behavior is stock libsu versus custom code.

### M6. AIDL cannot compile on this toolchain as planned
- **Dimension:** Migration & Backward Compatibility (build/protocol surface)
- **Compatibility Hazard:** The plan's Task 3 creates `IRootWorker.aidl`, but the module builds with AGP 9.5.2 (`gradle/libs.versions.toml` line 3) where `buildFeatures.aidl` defaults to **false**; `app/build.gradle.kts` lines 91–93 enable only `buildConfig` and `compose`, and the plan's File Map lists no build change. AIDL sources would not generate stubs. Additionally the existing transport is a hand-rolled `Bundle` codec (`RootWorkerTransport.kt`); whether the final protocol is typed AIDL methods or Bundle-over-AIDL is undecided.
- **Evidence:** `app/build.gradle.kts` 91–93; plan 40, 95–107; no `app/src/main/aidl/` directory exists; AGP 9 release notes (AIDL compilation off by default; per-module `buildFeatures { aidl = true }` required).
- **Migration Requirement:** Add `buildFeatures { aidl = true }` to the plan's file map (or specify a hand-written `transact`/`onTransact` Binder protocol and drop AIDL), and pin the transport shape: typed AIDL interface carrying `Bundle`, or Parcelable DTOs — matching the bounded-DTO validation already written.

### M7. Stage 1 identity/version migration: sequence, data identifiers, and unknown installed base
- **Dimension:** Migration & Backward Compatibility
- **Compatibility Hazard:** The working tree renames the applicationId to `ai.xiaole.app` and data identifiers (`XiaoleDatabase.kt` line 52 `"xiaole.db"` at `version = 31`, line 31; `XiaoleBackupRepository.kt` line 56 `FORMAT = "xiaole-backup"`), while the last commit is release preparation "4.0.0" with `applicationId = "io.github.mangi.eta"` and `versionCode = 2026112501` (HEAD `app/build.gradle.kts` 42–47). The design mandates "versionCode/versionName 进入小乐 AI 独立序列" (`design_draft.md` 175) and comments say published versionCodes may only increase. If any `ai.xiaole.app` build (even a debug/tester build) already carries versionCode 2026112501 or the renamed `xiaole.db` in a pre-final schema state, a reset sequence or further identifier changes cause `INSTALL_FAILED_VERSION_DOWNGRADE` or silent data abandonment, and the design's stage-1 acceptance ("重新安装自身新版后读取数据", line 183) has no baseline to test against.
- **Evidence:** HEAD vs working-tree `app/build.gradle.kts`; `XiaoleDatabase.kt` 31, 52; `XiaoleBackupRepository.kt` 56; `design_draft.md` 128, 175, 180, 183.
- **Migration Requirement:** Record the exact installed base (was 4.0.0 published? under which applicationId/branding, to whom?); pick the Xiaole version sequence start above any value that ever escaped; declare all pre-rename `ai.xiaole.app` builds unsupported clean-slate; and freeze `xiaole.db` version 31 / `xiaole-backup` format as the v1 baseline with a stated upgrade test from it.

### M8. Signing-identity semantics: self-referential trust anchor and stale-cert acceptance
- **Dimension:** Migration & Backward Compatibility (identity contract)
- **Compatibility Hazard:** `RootWorkerIdentityVerifier.verify` accepts any non-empty intersection of trusted and peer cert sets (`RootWorkerIdentityVerifier.kt` 20–33) — if the trusted set contains rotation-history certs, an install signed with a rotated-away key is accepted, contradicting the design's rotation-history intent (`design_draft.md` 98). The trust anchor is unstated: if the app supplies its own expected cert at bootstrap, the check is self-referential. And "per-call … signing certificate chain" re-verification is impossible from Binder identity alone — `Binder.getCallingUid()` yields a UID, not a signer; signer checks require PackageManager lookups whose cadence is unspecified (interrupted work admits the verifier is not yet wired to PackageManager).
- **Evidence:** `RootWorkerIdentityVerifier.kt` 20–33; concept ("per-call caller identity re-verification (Binder.getCallingUid, Android user ID, signing certificate chain)"); plan 105–111; interrupted-work list.
- **Migration Requirement:** Define the anchor (the worker independently queries `getPackageInfo(GET_SIGNING_CERTIFICATES)` as root at first contact and pins the current signer; lineage validated as continuity, not as alternative trust), the per-call vs per-connection check split (UID/user per call; signer pinned at bind and re-checked on package change), and the rotation/downgrade policy.

---

## MINOR

### N1. Scope boundary contradicts plan Task 6
"No changes to chat/BYOK/terminal feature semantics" versus plan Task 6 rewriting root terminal plumbing (`ShellProcessSupervisor.kt` 91, 481; `DetachedTaskSupervisor.kt` 490; `RootShellTerminalController`), which necessarily changes root-terminal failure and cancellation behavior (fail-closed refusals, task-ID cancel). Restate the boundary as "no feature-behavior changes except root execution routing and availability semantics".

### N2. Residual-scan spec is unactionable and will produce noise
A case-insensitive `eta` scan matches `metadata`, `beta`, `_meta` (e.g., `HtmlPageContent.kt:25`, `GrokModelCatalog.kt:33`, `McpHttpClient.kt:305`), string resource names (`AgentOverlayContent.kt:511` `R.string.overlay_result_open_eta` — genuine residual), and must exempt attribution (`docs/WHY_ETA.md`, `THIRD_PARTY_NOTICES.md`, per `design_draft.md` 128). Specify token/word-boundary matching, the exemption list, and binary handling (`libxiaole_pty.so` prebuilt, `xiaole-native-build.tgz`).

### N3. Plan DTO/state lists are stale versus the implemented contract
Plan Task 2 specifies `RootWorkerRequest(…, taskId, …)` and `RootWorkerTaskState` without `CANCEL_REQUESTED`/`OUTCOME_UNKNOWN` (plan 79–82), while `RootWorkerContract.kt` 37–60 uses multi-part keys and nine states. Refresh the plan or an implementer will "restore" the stale shape.

### N4. Worker must locate the app's native library dir for the root PTY
Root terminal migration requires the worker to exec `libxiaole_pty.so` from the app's `nativeLibraryDir` (`ShellProcessSupervisor.kt:531` `PTY_EXECUTABLE`; `TerminalRuntime.kt:50–66`). A `CLASSPATH=main.jar` trampoline does not provide that path; specify resolution via `createPackageContextAsUser`'s `applicationInfo.nativeLibraryDir` (or absolute exec path), and that process-group termination (`setsid`/`setpgid` discipline) is owned by the worker for cancel-by-task-ID.

### N5. Interrupted-work list is partially stale
"Moving transport tests to a Robolectric runner" appears done (`RootWorkerTransportTest.kt` uses `RobolectricTestRunner`), and "task keys including sourceType with an atomic state machine" is already implemented (`RootWorkerTaskRegistry.kt` 13–170). Re-baseline the resume list against the tree to avoid re-doing or skipping work.

---

## QUESTIONS

### Q1. `CLASSPATH=main.jar` provenance — stock libsu or custom trampoline?
Current `app_process` call sites use `CLASSPATH=<apk path>` (`PhoneAppTools.kt:50`, `VirtualDisplayController.kt:719`). Where does `main.jar` come from (extracted artifact? generated?), and which of the described mechanisms (`libsu-<pkg>` registration, `dumpPriority=0`, broadcast handoff) are stock `com.github.topjohnwu.libsu:service:5.2.2` behavior versus code we must write? If any must be custom, the "adopt libsu" fix is effectively a fork and needs its own design section.

### Q2. What does the first-call nonce defend?
The binder handle arrives through the guarded broadcast; per-call UID checks are kernel-enforced. State the threat the nonce challenge addresses (stale daemon replay? binder proxy relay?), or drop it to avoid security-theater complexity in the AIDL surface.

### Q3. Idle-exit definition and result lifetime
Does `stopSelf()` fire only when unbound **and** no active tasks **and** a grace period has elapsed? What does the app show for a task that completed after the app died but before idle exit discarded its result — `OUTCOME_UNKNOWN`, or a fetched `SUCCEEDED`? This decides the persisted projection schema and belongs in the brief alongside B2.

---

## Summary for the orchestrator

The concept correctly diagnoses the approved design's unimplementable binder handoff and the proposed libsu-based direction is coherent with the tree (dependency and JitPack repo already configured: `gradle/libs.versions.toml:32,73`, `settings.gradle.kts:23–25`). The migration/rollout exposure is concentrated in three places: (1) the corrected bootstrap is unverified at its only relevant target while stage 3 is claimed complete this cycle (B1); (2) task terminal-state semantics and their enforcement mechanism contradict each other and cannot be implemented as written (B2, M2, M3); (3) identity/revocation/version-skew guarantees are stated stronger than the platform can deliver (M4, M5, M8). On the rename side, the main hazard is the version-identifier and data-format baseline (M7) plus an under-specified residual scan (N2). No blockers were found in stage 2 (navigation/theme/projection) beyond the projection-rediscovery gap folded into M2.

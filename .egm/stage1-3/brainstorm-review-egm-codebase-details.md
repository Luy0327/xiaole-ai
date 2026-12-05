# Goldfish 头脑风暴评审报告 — egm-codebase-details（代码库事实核查）

* **Persona:** agents/codebase_details.md（egm-codebase-details）
* **Mode:** BRAINSTORM
* **Date:** 2026-12-04
* **报告原文如下（由 Goldfish 评审员产出，未改动）**

---

# Goldfish Review — "Xiaole AI: complete design stages 1–3 with a Root Worker bootstrap fix"
**Reviewer lens:** egm-codebase-details (codebase ground-truth checker) · **Mode:** BRAINSTORM · **Grounding:** `design_draft.md`, `docs/superpowers/plans/2026-12-04-root-worker.md`, `app/src/main/kotlin/ai/xiaole/app/agent/{rootworker,device}`, repository working tree.

Summary: the libsu bootstrap fix is technically sound and matches upstream libsu 5.x internals as described. The problems are elsewhere: the lifecycle semantics for worker death contradict the memory-only registry (and the shipped registry code), the privileged call-site inventory in the concept/plan does not match the code, stage-1 rename residuals still exist, and the concept carries zero observability requirements for a UID-0 daemon that outlives the app.

---

## 🔴 Blocker

**1. "Worker process death marks unfinished tasks INTERRUPTED" is unimplementable against the concept's own "registry lives in worker memory only" — and the existing code already embodies the contradiction.**
- Affected scope: concept §Stage 3 (reconnect semantics); `RootWorkerTaskRegistry.kt:116-131` (`onWorkerRestart()`); `design_draft.md:102`.
- The registry dies with the worker process. No component can *mark* dead tasks `INTERRUPTED`; the state can only be *derived* app-side when a query for a remembered `(sourceType, sourceTaskId)` misses on a worker with a different `workerInstanceId`. The current code puts `onWorkerRestart()` on the worker-side registry — a method that can never meaningfully run there (a restarted worker has a brand-new empty registry). Nothing in the codebase can currently produce `TIMED_OUT` or `OUTCOME_UNKNOWN` at all (`RootWorkerTaskState` declares them, `RootWorkerTaskRegistry` has no transition to them), and nothing distinguishes "task vanished because the worker died (⇒ INTERRUPTED)" from "query/response lost (⇒ OUTCOME_UNKNOWN)". The stage-3 acceptance criteria ("worker 崩溃、Binder 死亡、ACK 丢失" coverage, `design_draft.md:219`) cannot be tested until the concept pins **who derives each terminal state, from what evidence, on which side**. Fix the semantics before the design edit, or the same contradiction lands in the approved doc.

## 🟠 Major

**2. The proposed fix understates the exposure of the libsu manager binder; "guarded handoff" is only one of two paths to the worker binder.**
- Affected scope: concept §Proposed fix (binder handoff bullet, "not listable" bullet).
- Verified against upstream libsu (`RootServiceManager.java`, `RootServiceServer.java`, `HiddenAPIs.java`, `Constants.java`): the broadcast handoff and `addService(..., dumpPriority=0)` claims are accurate. But `ServiceManager.getService("libsu-<pkg>")` is **not** access-controlled — dumpPriority=0 only hides the service from *listing*, not from `getService` by exact (guessable) name — and `RootServiceServer.connect()` records **any** calling UID with no verification, after which `bindInternal()` hands the service's `onBind` binder to that UID. The concept's security story must state explicitly: the manager path is reachable by any app that guesses `"libsu-ai.xiaole.app"`; therefore identity enforcement must begin at `onBind`/`onTransact` and cover *every* transaction (including `HEALTH_CHECK` and `TASK_QUERY`), never assuming "we only got this binder via our private broadcast". The first-call nonce proves the worker to the app; it does nothing to stop a foreign UID from *reaching* the worker. This nuance must be in the design edit, since `design_draft.md:150` currently claims the root process "不导出给其他应用".

**3. The privileged call-site inventory in the concept/plan does not match the code — the architecture test would be built against a wrong list.**
- Affected scope: concept §Stage 3 ("migrates every current direct su/app_process call site (root shell terminal sessions, detached tasks, virtual display, phone app_process tools, root installers)"); `design_draft.md:209` table; plan Task 7 file list.
- `design_draft.md:209` names `AgentRuntimeService` and `ScheduledTaskRunner` as direct `BoundedRootCommandExecutor` callers. **Neither references the executor at all** — they only read `RootAccess.isGranted` for bound-service fallback (`AgentRuntimeService.kt:449-455`, `ScheduledTaskRunner.kt:191-195,574,595`).
- Conversely, real call sites missing from the plan's Task 7 list ("AgentAppRoot, AgentFileReferenceGateway, image/structured device tools, runtime service, scheduled runner, RootAccess probe, phone app_process and virtual display paths") and from the concept's parenthetical: **construction sites** — `AgentLocalTools.kt:117`, `VirtualDisplayController.kt:224,289,460,502,771,797` (six), `AgentAppRoot.kt:744`, `AgentFileReferenceGateway.kt:29,48`, `RootAccess.kt:159`; **injected-executor holders** — `AgentImageTools`, `AgentStructuredDeviceTools`, `DmpQueryTransport.kt:38-40`, `PhoneAppTools`, `ChatImageSearchTools`, `AgentColorOsMemoryTools`, `AgentPrivateDatabaseTools`, `DeviceStateMutations`, `DisplaySoundControls`, `LogcatQuery`, `SystemStateControls`; **raw `su` launches outside the executor** — `ShellProcessSupervisor.kt:91,481`, `DetachedTaskSupervisor.kt:490`.
- `design_draft.md:255`'s architecture-test deny-list is likewise a third, different set. Produce one inventory from grep and use it in both the design table and the architecture test.

**4. Stage-1 rename is not complete; the residual scan must be identifier-aware or it will both miss real residue and drown in false positives.**
- Affected scope: concept §Stage 1 wrap-up.
- Actual residues in the working tree today: parameter names `etaUiInForeground` (`AgentOverlayVisibilityPolicy.kt:38,41,47,48`; call sites `AgentRuntimeService.kt:980,995,1185`), `etaVoiceSurfaceDismissal` (`AgentRuntimeRunExecutor.kt:112`, `EntrySurfaceGuard.kt:123,130`), string resource key `overlay_result_open_eta` (`res/values/strings.xml:296`, `values-b+zh+Hans:287`, `values-b+zh+Hant:275`, used at `AgentOverlayContent.kt:511`), test names/params in `AgentOverlayVisibilityPolicyTest.kt:59-104`.
- A case-insensitive whole-word scan for `eta`/`mangi` misses all of these (word boundaries cut `etaUi…`/`overlay_result_open_eta`); a naive substring scan floods with `metadata`/`beta`/`generate`/`target` (dozens of hits). Specify patterns (`eta[A-Z_]`, `_eta`, `overlay_result_open_eta`, resource keys, `Eta[A-Z]`) and the one required exemption: upstream copyright "蛮吉 (Mangi-11)" in `README.md:143` / `README_EN.md:145` (design: 保留上游归属). Everything else in code/config is already renamed (`ai.xiaole.app`, `libxiaole_pty.so`, `xiaole_file_paths.xml`, `XIAOLE_ROOT_GRANTED_` marker, `xiaole_root_access` prefs, `XiaoleDatabase.kt`).

## 🟡 Observability & Operational SRE Debuggability (BRAINSTORM gaps)

**5. No telemetry/audit contract for the worker channel at all.**
- Severity: Major · Dimension: Observability.
- Operational risk: the protocol already carries perfect correlation material (`workerTaskId`, `generation`, `workerInstanceId`, `(sourceType, sourceTaskId)` — `RootWorkerContract.kt:49-81`), and `design_draft.md:106` requires both sides to log association ID, operation class, identity, time and result — but the concept turns none of this into a requirement. A UID-0 daemon that **outlives the app** has no specified log destination, no retention rule, and no way for the app to collect worker-side events after reconnect. At 3 AM, a "root task silently didn't run" report is undiagnosable.
- Mitigation requirement: mandate a structured, content-free audit event (task key, workerTaskId/generation/workerInstanceId, operation code, verified UID/user/signer fingerprint, timestamps, terminal state, reason code) emitted on **both** sides; specify the worker's sink (logcat tag + bounded in-memory ring retrievable over the protocol) and make the correlation IDs visible in the task-detail screen.

**6. Fail-closed and bootstrap phases collapse into one opaque code.**
- Severity: Major · Dimension: Observability.
- Operational risk: `ROOT_WORKER_UNAVAILABLE` (and the concept's handful of stable codes) conflates at least six distinct failures — su launch failure, trampoline/app_process failure, broadcast handoff timeout, handshake nonce mismatch, protocol mismatch, circuit open — each with a different remedy. RootAccess already logs probe outcomes (`RootAccess.kt:170-175`); the worker side has nothing equivalent.
- Mitigation requirement: phase-granular reason codes plus per-phase elapsed times on every bootstrap/connect attempt; count and expose circuit-breaker transitions, handshake failures and identity rejections as queryable metrics, and require the "修复入口" to key off the specific code.

**7. Health self-check output contract and history are unspecified.**
- Severity: Nit · Dimension: Observability.
- Operational risk: `design_draft.md:76` requires each capability result to carry check time, backend/version, stable reason code and next step; the concept's health check states its *scope* but not its output or history. `RootWorkerStatus.kt:12-16` even drops the plan's `lastTransitionAt` (plan Task 1).
- Mitigation requirement: pin the health/status DTO fields (checked-at, backend, app/worker protocol versions, workerInstanceId, last transition, next-step hint) and a short retained history so "it worked yesterday" is answerable.

## 🟡 Minor

**8. The "interrupted work to resume" list is partially stale — two items are already done in the tree.**
- `RootWorkerTransportTest.kt:11` is already `@RunWith(RobolectricTestRunner::class)` (the only Bundle-touching test), so "moving transport tests to a Robolectric runner" appears complete. "Task keys including sourceType" is also done: `RootWorkerTaskRegistry.kt:152-157` keys on `(ownerUid, androidUserId, sourceType, sourceTaskId)` with `@Synchronized` transitions. Re-baseline the list; keep the genuinely pending items (results immutability, operation-level validation, PackageManager wiring — all confirmed absent).

**9. Test name overstates coverage of operation-level validation.**
- `RootWorkerContractTest.kt:26-32` `requestBoundsDependOnOperationAndRejectUnknownPayloads` asserts only the single global `MAX_REQUEST_BYTES` cap; `RootWorkerContract.validate` (`RootWorkerContract.kt:10-23`) has no per-operation limits and no payload-shape checks per opcode (plan Task 2 promises "operation-specific payload size"). Also `RootWorkerTaskRegistry.accept()` performs no validation before admission, confirming the concept's own pending item.

**10. Result/request mutability and bounded-result handling gaps (confirming "making results immutable" is needed).**
- `RootWorkerResult`/`RootWorkerRequest` embed `ByteArray` in data classes (reference equality, shared arrays across `.copy()` and returned `existing.result`, `RootWorkerTaskRegistry.kt:29,46`); `RootWorkerTransport.decodeRequest` returns `bundle.getByteArray` without a defensive copy (`RootWorkerTransport.kt:55`); the `require(...)` in `RootWorkerResult.init` (`RootWorkerContract.kt:77-80`) throws instead of yielding a stable reason code; `truncated` is never set by any code path despite the design's output-limit semantics.

**11. Plan/code drift on protocol surfaces.**
- Plan Task 2 state list (line 81) omits `CANCEL_REQUESTED` and `OUTCOME_UNKNOWN`, both in the code enum (`RootWorkerContract.kt:37-47`) and the concept. Plan Task 1 `RootWorkerStatus(..., lastTransitionAt)` (line 55-56) has no counterpart in `RootWorkerStatus.kt`. Pin one source of truth before implementation churn.

**12. Registry key composition drifts within the concept itself.**
- "keyed by (sourceType, sourceTaskId)" vs "namespaces by (androidUserId, uid, signing identity)" vs code's `(ownerUid, androidUserId, sourceType, sourceTaskId)` with **no signing identity** and a registry-global (not per-task) `generation` (`RootWorkerTaskRegistry.kt:11,40`). Daemon reuse across Android users of the same package is real (verified in `RootServerMain`: existing daemon is rediscovered via `getService("libsu-<pkg>")` and re-broadcasts), so the namespacing decision is security-relevant — pin the exact key and whether signing-identity rotation partitions tasks (the verifier currently accepts any intersection with the trusted cert set, `RootWorkerIdentityVerifier.kt:29-31`, i.e. rotation-history acceptance).

## ❓ Questions

**13.** `app/build.gradle.kts` `buildFeatures` enables only `buildConfig` and `compose` (lines 92-95). The plan creates `IRootWorker.aidl` under `app/src/main/aidl/`. Is `buildFeatures.aidl` enabled by default under AGP 9.5.2, or must it be added explicitly? (Could not verify the AGP default read-only; if the team instead uses a hand-written Binder interface as libsu itself does, the AIDL file and this question go away.)

**14.** `versionName = "4.0.0"` / `versionCode = 2026112501` (`app/build.gradle.kts:46-47`) continue the number Eta shipped with (upstream commit `26e98351 "chore(release): 准备发布 4.0.0"`). `design_draft.md:175` says versionCode/versionName enter a 小乐 AI **independent** sequence. Is 4.0.0 a deliberate continuity choice, or should the independent sequence start elsewhere? Either is defensible; the doc and the build file should say the same thing.

**15.** Scope check: the concept's stage-2 starting point is accurate (five top-level routes already exist in `AppRoute.kt:10-22`; `ui/screens/` contains only `dashboard/` with `DashboardScreen.kt`/`CapabilityHubScreen.kt`; no `DeviceTaskProjection`, no `TaskDetail(sourceType, sourceTaskId)` or report route). Confirm the cycle budget absorbs four new screens + ViewModel/state + navigation-stack work alongside the worker, since stage 3 alone is the plan's eight tasks.

---

## Verified-accurate claims (for grounding, no action)

- "Design contradiction" quote is real: `design_draft.md:98` and `:201` do require exchanging a Binder over local socket/inherited FD with the secret via FD/stdin. The critique is correct (SCM_RIGHTS moves FDs, not binder nodes), and the proposed libsu fix matches upstream 5.x internals exactly: launch command on shell stdin with absolute `app_process64/32` + `CLASSPATH=main.jar`, trampoline argv = component/UID/action with no secret (`RootServiceManager.startRootProcess`); `ActivityThread.systemMain` + `createPackageContextAsUser` (`RootServerMain`); `addService("libsu-<pkg>", …, 0)` "so the service cannot be listed" (`HiddenAPIs.addService`, `Constants.getServiceName`); `BROADCAST_PACKAGE_REMOVED` + `RECEIVER_NOT_EXPORTED` + `Bundle.putBinder` handoff (`RootServiceManager`); daemon survives client death and is reused on relaunch (`RootServiceServer` idle-exit only for non-daemon; `RootServerMain` re-broadcasts to the new client); process ends on package update/uninstall (`AppObserver` FileObserver). All as the concept describes.
- "dependency and JitPack repository already configured": true — `gradle/libs.versions.toml:32,73` (`libsu = "5.2.2"`, `libsu-service`), `app/build.gradle.kts:208`, `settings.gradle.kts:23-25` (content-filtered `com.github.topjohnwu.libsu`).
- "probing for real authorization when a root manager is detected but `su` is not on PATH" is genuinely pending: `suExists()` is PATH-only (`RootAccess.kt:206-209`) and the probe executes `ProcessBuilder("su", ...)` (`BoundedRootCommandExecutor.kt:35`), which fails when `su` is hidden from PATH even though `shouldProbeRoot` (`RootAccess.kt:215-220`) attempts the probe on backend detection.
- Root-worker code inventory is as implied: `RootWorkerContract/IdentityVerifier/Status/TaskRegistry/Transport` exist; `RootWorkerRootService/Bootstrap/Client/Process`, `IRootWorker.aidl` and `RootExecutionGateway` do not yet (proposed files, not defects).
- Stage-1 core identity items are done in the working tree (uncommitted): `namespace`/`applicationId ai.xiaole.app`, `XiaoleAI-v*.apk` output name, `libxiaole_pty.so`, `xiaole_file_paths.xml`, `XiaoleDatabase.kt`, xposed `module.prop`/scope present. Unit-test/lint/assembleDebug status is **unverified** (read-only review; builds were not run).

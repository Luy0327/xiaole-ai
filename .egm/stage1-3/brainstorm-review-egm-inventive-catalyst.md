# Goldfish 头脑风暴评审报告 — egm-inventive-catalyst（矛盾消解与发明性变换）

* **Persona:** agents/inventive_catalyst.md（egm-inventive-catalyst）
* **Mode:** BRAINSTORM
* **Date:** 2026-12-04
* **报告原文如下（由 Goldfish 评审员产出，未改动）**

---

# Inventive-Catalyst Goldfish Review — "Xiaole AI: complete design stages 1–3 with a Root Worker bootstrap fix"

Mode: BRAINSTORM. Lens: contradiction elimination and inventive transforms. Reviewed strictly from the concept text and the read-only grounding material; no conversational history assumed.

## Step 0 — Contradiction existence check

**A genuine contradiction exists, and the concept's diagnosis of it is correct.** The approved design (`design_draft.md:98, 201`) mandates exchanging a Binder over "本地 socket/继承 FD" — but binder handle translation happens only inside a binder transaction in the kernel driver; SCM_RIGHTS conveys file descriptors, and raw Parcel bytes written to a socket never become a usable `IBinder` on the receiving side. The concept's proposed fix moves the handoff into a real binder transaction (protected broadcast carrying `Bundle.putBinder`, then AIDL), which is the only implementable class of solutions.

I independently verified the concept's mechanism claims against the actual libsu 5.2.2 source (`RootServiceManager.java`, `RootServerMain.java`, `RootServiceServer.java`, `HiddenAPIs.java`, tag 5.2.2). **Every bootstrap claim checks out**:

- launch command written to root shell stdin, `app_process64/32`, `CLASSPATH=main.jar`, trampoline argv = component name, client UID, action only (`RootServiceManager.startRootProcess`) ✔
- `ActivityThread.systemMain` + `createPackageContextAsUser` (with `createPackageContext` fallback) (`RootServerMain.getSystemContext`) ✔
- `ServiceManager.addService("libsu-<pkg>", this)` with `dumpPriority=0` so the service is not listable (`HiddenAPIs.addService`, `RootServiceServer` constructor) ✔
- binder handoff via `registerReceiver(..., Manifest.permission.BROADCAST_PACKAGE_REMOVED, null, RECEIVER_NOT_EXPORTED)` + `FLAG_RECEIVER_FROM_SHELL` + `Bundle.putBinder` (`RootServiceManager.getBroadcastIntent` / `startRootProcess`) ✔
- daemon survives client death (per-uid `ClientProcess` death → unbind, no `onDestroy` in daemon mode), re-broadcasts to a requesting user via `sendBroadcastAsUser` ✔
- "process ends when the app is updated/uninstalled" is backed by `RootServiceServer.AppObserver` (FileObserver on the APK path, `exit("Package updated")`) ✔

So the fix direction is not a false compromise of the same species as the one being eliminated — it is a proven, shipped mechanism. What follows are the residual contradictions the concept still accepts.

---

## Findings (by severity)

### 1. Major — Recovery-key provenance gap: nothing survives to re-query with
- **Dimension**: Contradiction Elimination & Inventive Transforms
- **Contradiction**: Recoverability after app process death [X] versus "no second copy of state / worker memory only" [Y].
- **Reason/evidence**: The concept promises "after app restart the app re-queries tasks by the multi-part identity", but the only operation codes are `TASK_QUERY` / `TASK_CANCEL` keyed by `(sourceType, sourceTaskId)` (`RootWorkerContract.kt:26–35`); there is no enumeration-by-owner operation. The registry is worker-memory-only (`RootWorkerTaskRegistry.kt:6`), the Stage-2 projection stores only pointers (`design_draft.md:193`), and the dashboard "不持久化第二份状态" (`design_draft.md:78`). After app process death the worker keeps executing, yet nobody holds the identity keys needed to query or cancel those tasks: they become invisible orphans until they finish unclaimed. Whether source subsystems (RuntimeRunRegistry, terminal, DetachedTaskSupervisor) persist their own task keys is unspecified; `DetachedTaskSupervisor` is a supervisor and the design says history comes "来自已有持久化结果" — results, not active keys.
- **Inventive Resolution Pattern**: **Segmentation + Cheap Dispensables** — either (a) add a bounded `TASK_LIST(ownerUid, androidUserId, signerDigest)` operation returning only identity keys and states (no payloads), or (b) an app-side append-only submission ledger persisting `(sourceType, sourceTaskId)` at submit time. Both preserve the "no second copy of *executable* state" rule: keys are not state.
- **Secondary Operational Trade-offs**: (a) enumeration surface must be strictly identity-gated and bounded to the calling owner, and adds a query-shaped attack surface the design's "不开放任意外部入口" wording must accommodate; (b) the ledger is a small durable artifact that must never contain command bodies (consistent with `design_draft.md:102`) and needs crash-safe appends.
- **IFR**: The worker answers "what of mine is still running?" and the app can always re-attach, cancel, or classify its tasks after any restart, with zero persisted command content.

### 2. Major — Inline results and an unbounded in-memory registry inside a daemon that never idles out by itself
- **Dimension**: Contradiction Elimination & Inventive Transforms
- **Contradiction**: Bounded, defensive-copied results [X] versus provable outcomes / long-lived worker stability [Y].
- **Reason/evidence**: `RootWorkerResult` carries `stdout`/`stderr` as `ByteArray` up to `MAX_RESULT_BYTES` 256 KiB each (`RootWorkerContract.kt:6–7, 76–81`) — up to ~512 KiB per reply riding in a shared ~1 MiB binder buffer, contradicting the design's explicit "Binder 大结果不内联，沿用现有文件描述符/流式数据方式" (`design_draft.md:106`). `RootWorkerTaskRegistry.records` is a `LinkedHashMap` with no eviction ever (`RootWorkerTaskRegistry.kt:10`), and each record keeps its full result. I verified libsu daemon mode has **no built-in idle exit** (the 10-second idle exit in `RootServiceServer` applies only to non-daemon services; the concept's `stopSelf()` idle exit is entirely custom). A daemon living across app restarts accumulating up to 512 KiB per task will OOM or slow a UID 0 process — worker death then marks every in-flight task `INTERRUPTED`.
- **Inventive Resolution Pattern**: **Cheap Dispensables + Extraction** — worker streams full output to a per-task spool file and returns `ParcelFileDescriptor` + a small bounded inline tail; registry stores metadata only (state, exit, reason, digest, timestamps) with LRU/TTL eviction; idle-exit timer calls `RootService.stopSelf()` only when there are no active tasks and no undelivered results.
- **Secondary Operational Trade-offs**: spool file lifecycle and cleanup ownership, FD leak management across binder death, retrieval latency on reconnect, and a small on-disk footprint rule (spools must be deleted at terminal-delivery or TTL).
- **IFR**: The worker's memory and the binder buffer never grow with output size; results remain provable after delivery-loss without a per-task RAM cost.

### 3. Major — Deadline semantics: cancel/query are rejected after deadline, and nothing ever produces TIMED_OUT
- **Dimension**: Contradiction Elimination & Inventive Transforms
- **Contradiction**: Deadline enforcement [X] versus cancellability/recoverability [Y] as currently written.
- **Reason/evidence**: `RootWorkerContract.validate` applies `deadlineElapsedRealtimeMs <= now → WORKER_DEADLINE_EXPIRED` to **every** operation (`RootWorkerContract.kt:17–18`), so `TASK_CANCEL`/`TASK_QUERY`/`HEALTH_CHECK` are refused once the deadline passes — yet the design requires cancellation by task ID at any time (`design_draft.md:102`, "支持按 ID 取消"). Grep confirms `TIMED_OUT` and `OUTCOME_UNKNOWN` appear only in the enum (`RootWorkerContract.kt:37–47`); no transition in `RootWorkerTaskRegistry` produces them, and enforcement at execution time (kill process group at deadline → `TIMED_OUT`) does not exist. The plan's Task 2 validates deadlines "before dispatch" only.
- **Inventive Resolution Pattern**: **Beforehand Cushioning** — deadlines bind execution ops (`FIXED_COMMAND`, terminal ops) at the worker's executor layer (kill process group at deadline → `TIMED_OUT`); query/cancel/health are exempt from deadline admission; `OUTCOME_UNKNOWN` is produced by the client-side reconciliation path (lost ACK + failed query) per `design_draft.md:102`.
- **Secondary Operational Trade-offs**: executor-level deadline enforcement duplicates the bounds already in `BoundedRootCommandExecutor` and must stay in one place; client-side `OUTCOME_UNKNOWN` classification adds a reconciliation state machine in the gateway.
- **IFR**: Every submitted task reaches a terminal or explicitly-unknown state on its own, and the user can always cancel, even after timeout.

### 4. Major — "Mutual authentication via first-call nonce" is ceremony without a threat; the real trust root is undocumented
- **Dimension**: Contradiction Elimination & Inventive Transforms
- **Contradiction**: Authentication strength [X] versus protocol complexity/failure modes [Y].
- **Reason/evidence**: The shell secret protected an unauthenticated socket channel; the binder channel replaces it with kernel identity. The proposed nonce, exchanged over that same binder channel, cannot authenticate the worker to the app against any attacker the channel doesn't already exclude: binder handles are per-process and unforgable, the manager binder is delivered only by a sender holding `BROADCAST_PACKAGE_REMOVED` (root/system; verified in `RootServiceManager.startRootProcess`/`getBroadcastIntent`), and `ServiceManager.addService` for `libsu-<pkg>` is only reachable from root. Conversely, a name-squatting attacker would need root — already outside the threat model. Meanwhile the worker→app direction rests entirely on unexamined assumptions about `FLAG_RECEIVER_FROM_SHELL` + `RECEIVER_NOT_EXPORTED` delivery behavior, which is exactly the kind of OEM-variable broadcast hardening (HyperOS/MIUI etc.) the design warns about (`design_draft.md:29`).
- **Inventive Resolution Pattern**: **Inversion** — replace the nonce ceremony with an explicit written trust chain: kernel binder identity (per-call `getCallingUid` + `PackageManager` signer check, as resumed work already plans), root-only ServiceManager registration, root-only broadcast delivery. Keep the protocol's magic + version exchange as liveness/compatibility, and name broadcast-delivery failure as its own stable reason code in the P0 matrix.
- **Secondary Operational Trade-offs**: dropping the nonce simplifies the protocol but means the security review must carry a documented threat model instead of a ritual token; if a future channel (e.g., an exported surface) is ever added, real mutual auth must be reintroduced.
- **IFR**: Every trust decision in the system derives from a kernel- or root-enforced primitive, and no protocol field exists solely to reassure.

### 5. Major — Revocation-mid-task "terminates the task" is asserted without an enforcement path
- **Dimension**: Contradiction Elimination & Inventive Transforms
- **Contradiction**: Fail-closed security semantics [X] versus physics of a running UID 0 process [Y].
- **Reason/evidence**: The concept states "root revocation mid-task terminates the task" (`design_draft.md:104` says `ROOT_ACCESS_LOST` termination or outcome-unknown). But revocation in a root manager does not reach into an already-running UID 0 worker or its process group; detection is backend-specific and asynchronous, and "no new root backends" excludes manager-specific listeners. Neither the concept nor the plan (`2026-12-04-root-worker.md`, Tasks 4–5) names a detection mechanism.
- **Inventive Resolution Pattern**: **Self-Service + Beforehand Cushioning** — three layered backstops: (a) per-task deadline enforcement in the worker (finding 3) is the hard cap; (b) the app's existing `RootAccess` policy (`RootAccess.kt:103` — "仅由执行器确认 su 拒绝后调用") detects revocation and issues `TASK_CANCEL`; (c) the worker treats cancel as best-effort process-group termination and is allowed to report `OUTCOME_UNKNOWN` when termination cannot be confirmed. Rewrite the concept's wording from "terminates" to "requests termination and reports the truth".
- **Secondary Operational Trade-offs**: users may see `OUTCOME_UNKNOWN` instead of a crisp terminal state in the revoke race; the app must poll or event-drive revocation detection.
- **IFR**: No privileged task runs one instant longer than its deadline, and every revoke race ends in a state that is either proven or honestly unknown.

### 6. Major — The design document still mandates the unimplementable mechanism and now forbids the fix's own primitives
- **Affected scope**: `design_draft.md` §"独立 Root worker 与 Binder" (`:98`), Alternatives (`:150`), Stage 3 (`:201`)
- **False compromise**: The plan defers doc updates to Task 8 "only after verification", so during this cycle the approved, authoritative spec simultaneously (a) demands a socket/FD handshake that cannot work, and (b) rejects the exported-service alternative with the rationale "不声明公开 Service、Intent action 或广播入口" — while the fix necessarily registers in `ServiceManager` and opens a (private, root-guarded) broadcast receiver. Architecture tests and future reviewers will enforce stale text.
- **Proposed Resolution**: **Preliminary Action** — amend `:98`, `:150`, `:201` in this cycle to name the libsu bootstrap precisely (stdin launch, trampoline argv, `libsu-<pkg>` unlistable registration, `BROADCAST_PACKAGE_REMOVED`-guarded `Bundle.putBinder` handoff, per-call identity re-verification replacing the secret), and adjust the acceptance criteria (`:219`) accordingly. The "no exported components / no public intent actions" invariant survives verbatim; what changes is the definition of "private channel".
- **Secondary Liabilities**: doc churn mid-cycle; mitigated by a single normative section edit plus a deviation note.
- **Note**: the corrected facts should also state what remains true — the *secret* never enters argv/environment/logs/disk (`RootServiceManager` writes only component/UID/action; `BoundedRootCommandExecutor.kt:56` already passes payloads via stdin).

### 7. Minor — Stale-daemon protocol skew window after app update needs a named recovery transition
- **Reason/evidence**: libsu's `AppObserver` does exit the daemon on APK replacement (verified), but a new app version that binds before the observer fires (or on OEM builds where the FileObserver event is coalesced) meets the old daemon, gets `ROOT_WORKER_PROTOCOL_MISMATCH` (`RootWorkerStatus.kt:26–29`), and `INCOMPATIBLE` is currently a terminal status with no transition out and no repair action. The design requires a "修复入口" (`design_draft.md:104`).
- **Proposed Resolution**: **Beforehand Cushioning** — handshake returns `SELF_SUPERSEDED` when the client's `appVersion`/code path disagrees with the worker's own; the worker calls `RootService.stopSelf()`; the client retries the bind (fresh trampoline) with a bounded retry count. Extend `RootWorkerStatus` with the recovery path rather than leaving `INCOMPATIBLE` as a dead end.
- **Secondary liabilities**: one extra handshake round-trip on upgrades; retry bound needed to avoid launch loops.

### 8. Minor — "Stable hidden APIs" is proven-practice but device-sensitive; make the failure taxonomy explicit
- **Reason/evidence**: libsu's own `HiddenAPIs.java` header concedes these APIs "will be blocked" outside the root process and carries OEM workarounds (LG ROM `Resources`/`mSystem` hack in `RootServerMain`, 2-arg vs 4-arg `addService` fallback), and `createPackageContextAsUser` silently falls back to `createPackageContext` — losing the per-user context the multi-user claim (`design_draft.md` cross-user daemon reuse) depends on. The concept's fail-closed + "unverified items recorded as unverified" boundary is the correct cushion; the missing piece is a distinct reason-code class for bootstrap-environment failure (e.g. `ROOT_WORKER_BOOTSTRAP_FAILED` ≠ `ROOT_WORKER_UNAVAILABLE` ≠ protocol mismatch) and a named P0-matrix row for broadcast-delivery failure on HyperOS-class ROMs.
- **Secondary liabilities**: more reason codes to keep stable; small.

### 9. Minor — `TASK_ID_CONFLICT` response is disguised as the original task's terminal result
- **Reason/evidence**: `RootWorkerTaskRegistry.accept` returns `existing.result.copy(state = FAILED, reasonCode = "TASK_ID_CONFLICT")` (`RootWorkerTaskRegistry.kt:21–28`) — a payload carrying the *original* task's `workerTaskId`/`generation` in a `FAILED` state. A naive client could cache this as the original's outcome, violating "晚到完成不得覆盖取消终态"-style invariants by another route. Also note the "identical" digest covers operation+payload only (fine, but document it).
- **Proposed Resolution**: return a distinct conflict envelope with empty `workerTaskId` and `generation = 0`. Minor test addition.

### 10. Minor — Residual-name scan and identity-verification wiring details
- **Reason/evidence**: (a) A case-insensitive `eta` scan over the repo will hit `metadata`, `beta`, `verification`, etc.; `docs/WHY_ETA.md` is deliberate upstream attribution linked from `WHY_XIAOLE_EN.md`, consistent with `design_draft.md:128` ("上游版权和许可证归属继续保留"). (b) `RootWorkerIdentityVerifier` is a fixed-tuple check (`RootWorkerIdentityVerifier.kt:21–33`); the resumed "wiring to PackageManager" must resolve identities **per caller uid** (a daemon shared across Android users has one trusted identity per uid), including signing-certificate rotation history (`SigningInfo.getApkContentsSigners` + `hasPastSigningCertificates`) with an explicit rotation-acceptance policy, matching `design_draft.md:98`.
- **Proposed Resolution**: word-boundary regex + allowlist for the scan; verifier takes a resolver `(uid) → (user, signer set)` rather than a static tuple.

### 11. Question — Cycle-boundary inconsistency in verification criteria
- The concept explicitly excludes real-device certification this cycle ("unverified items are recorded as unverified"), but the plan's Task 3 Step 4 and Task 8 require instrumentation identity tests "on an Android 14+ device" as pass conditions. Which governs? Recommendation: plan acceptance for this cycle = tests written + all device-dependent checks recorded as `UNVERIFIED` with the exact commands to run later; otherwise the cycle will self-report failure against its own plan.

### 12. Question — Implement through libsu's public API, not a re-implementation of its internals
- The concept describes the trampoline/`ActivityThread`/`ServiceManager`/broadcast machinery as "the root process does X", which reads as owning that code. Verified: all of it is libsu 5.2.2 internals (`RootServerMain`, `RootServiceServer`, `HiddenAPIs`, `assets/main.jar`). Recommendation: `RootWorkerBootstrap`/`RootWorkerProcess` must be thin `RootService` subclasses using `CATEGORY_DAEMON_MODE`; pin the security claims (unlistable registration, guarded broadcast, per-uid gate in `bindInternal`) as instrumentation assertions rather than prose, so a libsu patch upgrade that changes internals trips a test. Duplicating the internals would forfeit upstream fixes (the LG ROM hack, the `addService` fallback) for nothing.

---

## Fundamental trade-offs this concept accepts as inevitable (and the transforms that soften them)

1. **Centralized privileged execution in one UID 0 daemon + one gateway** — accepts IPC latency and a single point of failure/compromise in exchange for auditability, fail-closed behavior, and lifecycle control. This is a design invariant already chosen deliberately (`design_draft.md:140–142`); do not re-litigate it. Softening transforms: FD-streamed results (finding 2) and session-persistent terminal ops cut per-call overhead; the gateway's architecture test keeps the surface honest.
2. **Hidden-API bootstrap dependence** — accepted in exchange for not being a platform-signed app. Transform: fail-closed with a distinct bootstrap-failure taxonomy and the explicit unverified matrix (finding 8); libsu's OEM fallbacks ride along free if we don't fork them (finding 12).
3. **No durable command state (privacy / no-replay)** — accepted at the cost of provable outcomes and restart recovery. Transforms: identity-key ledger or `TASK_LIST` (finding 1) and a terminal-metadata journal (fsync on terminal transition; contains IDs, operation class, state, exit — never command bodies, per `design_draft.md:102, 106`) convert `OUTCOME_UNKNOWN` into provable outcomes without persisting commands.
4. **Platform-enforced identity instead of shared secrets** — accepted at the cost of having no independent mutual-auth token. Transform: document the trust chain and delete the nonce ceremony (finding 4).
5. **Fail-closed availability** — `ROOT_WORKER_UNAVAILABLE` refusal when root is granted but the worker is not ready is a security invariant (`design_draft.md:104`), not a false compromise. The only legitimate transform is making the repair path faster (self-superseded worker replacement, finding 7), never a silent App-UID fallback.

## Ideal Final Result (overall)

A worker that delivers privileged execution with zero custom bootstrap code (libsu public API), zero unverifiable outcomes (FD results + terminal journal + key ledger), zero recovery holes (list-by-owner re-attach after any restart), zero ceremonial authentication (documented, kernel-grounded trust chain), and honest terminal states everywhere else: the app degrades only where the platform itself cannot guarantee the primitive — and says so with a stable reason code.

## Current-state note for the orchestrator (avoid duplicate work)

- The resumed item "moving transport tests to a Robolectric runner" is **already done**: `RootWorkerTransportTest.kt` runs under `RobolectricTestRunner` with `@Config(sdk = [34])`.
- libsu `5.2.2` and the JitPack repository are already wired (`gradle/libs.versions.toml:32,73`; `settings.gradle.kts:23–25`; `app/build.gradle.kts:208`) — the concept's claim is accurate.
- Stage 1 rename is substantially complete in the working tree (`applicationId`/`namespace` `ai.xiaole.app`, `xiaole_pty.c`, `XiaoleAI-v*.apk` output; no `mangi`/`libeta` in `app/src/main`), uncommitted; Stage 2 routes exist (`AppRoute.kt` Dashboard/Workbench/ToolCatalog/Security/Profile) but only `dashboard/` screens exist so far. `app/src/main/aidl/` does not exist yet — the protocol shape findings (1–3) are actionable before any AIDL is written.

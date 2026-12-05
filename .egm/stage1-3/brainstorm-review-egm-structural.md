# Goldfish 头脑风暴评审报告 — egm-structural（结构与长期技术债）

* **Persona:** agents/structural.md（egm-structural）
* **Mode:** BRAINSTORM
* **Date:** 2026-12-04
* **报告原文如下（由 Goldfish 评审员产出，未改动）**

---

# Structural Goldfish Review — BRAINSTORM Mode

Concept: "Xiaole AI — complete design stages 1–3 with a Root Worker bootstrap fix"
Lens: egm-structural — coupling, brittle state management, long-term tech debt, document/concept symmetry.

---

## BLOCKER

### B1. Three documents now specify three different bootstrap models; the fix exists only in the concept
- **Severity:** Blocker
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** The approved design mandates a "local socket / inherited FD one-time handshake exchanging a Binder" with a "handshake secret passed via inherited FD/stdin" (design_draft.md §独立 Root worker 与 Binder, line 98; repeated at stage-3 line 201). The implementation plan pins "bootstrap secrets never enter argv, environment, logs or disk" and dedicates Task 3 Step 2 to asserting "the handshake secret is absent from argv, environment…" (plan lines 17, 112–114). The concept replaces all of this with a libsu `RootService` daemon, a ServiceManager-registered manager, a broadcast handoff, and a first-call nonce challenge — "mutual authentication becomes a first-call nonce challenge… replacing the shell secret". The concept says it keeps "the design's task/identity/lifecycle semantics" but never enumerates which clauses of the approved design are superseded. A fresh implementer reading the design or the plan will build the impossible socket/FD design or test for a secret that no longer exists. Worse, the design's own Alternatives section (line 150) explicitly rejects the fix's shape: "不声明公开 Service、Intent action 或**广播入口**" — the proposed handoff is a broadcast receiver, directly contradicting the approved text.
- **Maintainability Requirement:** The concept must carry an explicit supersession list (exact design lines 98, 150, 201 and plan lines 17, 112–114) and make "amend design_draft.md and 2026-12-04-root-worker.md to the libsu bootstrap" a named deliverable of this cycle. Define precisely which design semantics survive (task key, state machine, reconnect, fail-closed) and which die (shell secret, socket/FD handshake, the no-broadcast-entry clause). One source of truth for the bootstrap at cycle end, not three.

### B2. Reconnect bootstrap is unspecified and the described mechanisms are forbidden or unusable from an app-UID process
- **Severity:** Blocker
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** The concept states "after app restart the app re-queries tasks by the multi-part identity" but never states how a *fresh app process* reacquires the Binder. The two mechanisms described — `ServiceManager` registration under `"libsu-<pkg>"` and a package-scoped broadcast handoff — each fail the reconnect case: the broadcast only reaches an app that is alive at handoff time, and `ServiceManager.getService` is a non-SDK interface with enforcement that applies to normal app processes (the worker runs UID 0 and is exempt; the app is not). The plan's Task 3 interface surface (`RootWorkerBootstrap.startAndConnect`) covers cold start only. Whoever implements reconnect will improvise — the classic seed of a second, divergent bootstrap path in 18 months.
- **Maintainability Requirement:** Pin the reconnect path in the concept: e.g. "app re-binds via libsu `RootService.bind` in daemon mode, which reuses the existing daemon; app-side code never touches `ServiceManager` or hidden APIs directly." Add an architecture rule that all non-SDK / hidden-API access is confined to `RootWorkerBootstrap`, and a test that fails if app-side code references `ServiceManager`/`ActivityThread`.

---

## MAJOR

### M1. Architecture now depends on libsu *internals*, not its API
- **Severity:** Major
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** The fix leans on `ActivityThread.systemMain`, `createPackageContextAsUser`, `ServiceManager.addService` with `dumpPriority=0`, the `"libsu-<pkg>"` naming convention, the `main.jar`/`app_process` trampoline, `Bundle.putBinder` broadcast handoff, and daemon reuse across Android users. These are libsu 5.2.2 implementation details (evidence: none are exposed as libsu public API; the concept describes them at implementation level). A patch upgrade of libsu can silently break the handshake with no compile error, and the app cannot fall back to anything (fail-closed is correct for safety, but availability then hangs on an unpinned third-party internals contract).
- **Maintainability Requirement:** Isolate every libsu-internal touchpoint inside one adapter (`RootWorkerBootstrap`/`RootWorkerProcess`), with a bytecode/reflection smoke test asserting the pinned artifact still contains the expected internals, and a documented re-audit checklist triggered by any `libs.versions.toml` libsu bump. Record the hidden-API assumptions in `docs/XIAOLE_ARCHITECTURE.md` as unverified-on-device (see M5).

### M2. Worker task registry is unbounded in a process designed to outlive every app instance
- **Severity:** Major
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** `RootWorkerTaskRegistry` (rootworker/RootWorkerTaskRegistry.kt) holds `linkedMapOf<TaskKey, Record>` with no cap, no TTL, no eviction — and each `RootWorkerResult` can carry two 256 KiB byte arrays (`RootWorkerContract.kt` MAX_RESULT_BYTES, result `init` allows both), plus a retained payload digest per task. The concept makes this process a daemon that "outlives the app process" and is "reused across Android users". A long-lived root daemon accumulating every historical task result is an unbounded-memory liability that will surface as a slow root-side OOM months after release.
- **Maintainability Requirement:** Mandate a bounded registry in the contract: max entries and/or TTL with a stable eviction reason (`TASK_EVICTED`), and per-task result bytes dropped or spilled to the existing FD/stream mechanism (design line 106 already prescribes FD/streaming for large results) after terminal state.

### M3. `TASK_ID_CONFLICT` leaks another task's result and produces an incoherent result object
- **Severity:** Major
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** On digest mismatch, `accept()` returns `existing.result.copy(state = FAILED, reasonCode = "TASK_ID_CONFLICT")` (RootWorkerTaskRegistry.kt lines 19–28). The copy inherits the *existing* task's `exitCode`, `stdout`, `stderr`, `workerTaskId`, `generation`. A conflicting submission therefore receives another task's output (cross-task data exposure in a multi-user daemon) and a structurally contradictory result (state `FAILED` carrying a `SUCCEEDED` task's payload and identity fields).
- **Maintainability Requirement:** Conflict must return a minimal dedicated result containing only the caller's identity keys and the reason code — no inherited execution fields. Add a test asserting the conflict response contains zero bytes from the existing task.

### M4. The 9-state machine is defined in prose across two documents and only partially implemented
- **Severity:** Major
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** `RootWorkerTaskState` has 9 states (Contract.kt lines 37–47) including `TIMED_OUT` and `OUTCOME_UNKNOWN`, but no code anywhere produces those states (registry only drives ACCEPTED→RUNNING→SUCCEEDED/FAILED/CANCELLED and onWorkerRestart→INTERRUPTED). The transition rules live in design line 102 and the concept narrative, not in one table. Additionally: `complete()` from `CANCEL_REQUESTED` silently discards the real exit outcome (registry lines 81–83) — intended per design ("晚到完成不得覆盖取消终态") but unpinned as a tested invariant; and `update()` returning `null` on `workerTaskId`/generation mismatch (line 141) conflates "stale generation" with "task not found", giving callers one ambiguous failure for two distinct conditions.
- **Maintainability Requirement:** One authoritative transition table (state × event → state) in `RootWorkerContract` with per-cell tests; every state reachable and every terminal state produced by exactly one owner; distinct reason codes for `TASK_NOT_FOUND` vs `STALE_GENERATION`; explicitly pin the cancel-wins-over-completion rule.

### M5. Root-revocation-mid-task has no specified detection mechanism under daemon mode
- **Severity:** Major
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** The concept requires "root revocation mid-task terminates the task", but the revocation fact lives in app-side `RootAccess`, while the task runs inside a UID-0 daemon that outlives the app. With the app dead (the daemon's raison d'être), nobody observes revocation. The plan repeats the requirement (Review Focus line 30) without a mechanism. As written, the guarantee holds only while the app happens to be alive — a semantic gap that will be "resolved" ad hoc per call site.
- **Maintainability Requirement:** Specify the revocation observer: who polls or is notified (worker-side periodic re-probe of the root backend? app re-probe on foreground plus explicit revoke-forwarding?), and the exact transition it triggers (`ROOT_ACCESS_LOST` → terminate process group → `CANCELLED`/`OUTCOME_UNKNOWN`). One mechanism, referenced by the gateway, not per-caller checks.

### M6. Identity policy is duplicated and the signature check is missing from the hot path
- **Severity:** Major
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** `RootWorkerTransport.decodeRequest` performs inline UID/user checks (Transport.kt lines 63–67) with string reason codes that are re-spelled by hand in `RootWorkerIdentityVerifier.kt` (lines 25–31). The transport path — the one every request actually traverses — performs no signature verification at all; wiring the verifier to `PackageManager` is deferred to "interrupted work". Two sources of truth for identity policy, one of them incomplete, with hand-copied reason strings bound to drift.
- **Maintainability Requirement:** One identity module consulted by both transport decode and per-call re-verification; reason codes as constants defined once in `RootWorkerContract`; signature verification present in the decode path before this cycle's acceptance, not as open work.

### M7. Migration completeness is undecided where it matters most; "done" is undefined
- **Severity:** Major
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** 17 direct privileged launch sites exist today (evidence: `ShellProcessSupervisor.kt` lines 91/481, `DetachedTaskSupervisor.kt` lines 399/490, `BoundedRootCommandExecutor.kt` line 35, `PhoneAppTools.kt` line 50, `VirtualDisplayController.kt` line 719, `VirtualDisplaySessionResources.kt` line 89). The concept leaves virtual display as "migrate **or** remove the entry point" and phone `app_process` as "merge into worker or convert to operation codes". The architecture test forbidding direct privileged launches cannot pass until migration is 100%; a half-migrated tree (some families behind the gateway, some removed, some pending) is the worst stable state and blocks the very test that defines completion. `VirtualDisplayCommandMain` alone carries Android 16/17 `WindowManagerGlobal` workarounds (line 261 comment) that are non-trivial to express as operation codes.
- **Maintainability Requirement:** Pre-decide the disposition of every family in the concept (migrate / remove / freeze behind a fixed self-check op), sequence the migration one family at a time, and define cycle "done" as the architecture test passing with an enumerated allowlist of at most `RootAccess` probe + `RootWorkerBootstrap`.

### M8. Acceptance criteria require real-device instrumentation that the cycle explicitly excludes
- **Severity:** Major
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** Plan Task 3 Step 4 and Task 8 require instrumentation runs on an Android 14+ device for Binder UID/signature rejection, worker death and Android-user boundaries (plan lines 118–120, 209, 214). The concept declares "No real-device certification in this cycle" and records matrix items as unverified. The bootstrap fix's load-bearing claims (hidden API access under `app_process`, daemon reuse across Android users, package-removed death, broadcast handoff under `BROADCAST_PACKAGE_REMOVED`) are precisely the facts only devices prove. If unverified items sit under headings called "验收" (acceptance), the project will report stage 3 "complete" while its core mechanism has run only on JVM/Robolectric stubs — and the unverified flags will fossilize.
- **Maintainability Requirement:** Split stage-3 acceptance into "gated (automated)" and "deferred (device, explicitly unverified)" lists in the concept itself; every unverified item names the risk it carries into release and the release gate that consumes it (design's P0 matrix line 264 already exists — point at it rather than re-scoping).

---

## MINOR (Nit)

### N1. The stage-1 residual scan as specified is a false-positive machine
- **Severity:** Minor
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** A "case-insensitive residual scan for 'eta'/'mangi'" as substrings matches `metadata`, `beta`, `criteria` — and this repo contains `ScreenObservationMetadata.kt`, `PersonalContextQueryService.kt` and many more files with "metadata" in identifiers. The concept also omits the design's exemption (line 182: upstream license names are exempt), while `docs/THIRD_PARTY_NOTICES.md` and `docs/WHY_ETA.md` legitimately retain old names.
- **Maintainability Requirement:** Specify word-boundary-aware matching, a declared allowlist (license/attribution files, `WHY_ETA.md` history doc if kept), and a triage output format; the scan is a lint rule with an allowlist file, not a one-off grep.

### N2. Reason-code and state vocabularies are unnamespaced
- **Severity:** Minor
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** Prefixes are mixed: `ROOT_WORKER_*` (Status.kt, Transport.kt), `WORKER_*` (Contract.kt validation), `TASK_*` (Registry.kt), across three vocabularies (connection states `RootWorkerConnectionState`, task states `RootWorkerTaskState`, free-string reason codes). The UI and gateway will map these; string drift between worker and app sides of an AIDL boundary is not caught by the compiler.
- **Maintainability Requirement:** One reason-code namespace in `RootWorkerContract` (constants or enum with a stable wire string), one documented mapping from each of the three vocabularies to UI status.

### N3. Plan/code interface drift already present
- **Severity:** Minor
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** Plan Task 1 specifies `RootWorkerStatus(state, protocolVersion, reasonCode, lastTransitionAt)`; the shipped `RootWorkerStatus.kt` has no `lastTransitionAt`. Plan Task 2 specifies `RootWorkerResult(taskId, …)`; the shipped result is keyed by the 4-tuple plus `workerTaskId`/`generation`/`workerInstanceId`. Small now, but this cycle's review surface will be polluted by re-litigating drift.
- **Maintainability Requirement:** Re-pin the plan's interface blocks to the shipped contracts before implementation resumes, in one pass.

### N4. `RootWorkerResult` is a `data class` over mutable `ByteArray`
- **Severity:** Minor
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** `data class` equality/hashCode over `ByteArray` is identity-based (broken), and registry `copy()` shares array references (Registry.kt lines 20–27, 63, 83). "Make results immutable" is in the interrupted-work list; as written the invariant is expected at every call site.
- **Maintainability Requirement:** Immutability belongs in the type: defensive copy in the constructor plus `bytes()` accessors, or `ByteString`-style wrapper — enforced once, not per caller.

### N5. Unknown operation codes degrade to `WORKER_REQUEST_MALFORMED`
- **Severity:** Minor
- **Dimension:** Long-Term Tech Debt & Maintainability
- **Tech Debt Description:** `RootWorkerOperation::valueOf` (Transport.kt line 52–53) throws on an operation the worker doesn't know, surfacing as `WORKER_REQUEST_MALFORMED` instead of a stable `WORKER_OPERATION_UNSUPPORTED`/compat code. An older worker meeting a newer app then reports "malformed", pointing recovery at the wrong cause.
- **Maintainability Requirement:** Decode unknown operations into a dedicated stable reason code so the app can distinguish "old worker, upgrade required" from "corrupt request".

---

## QUESTION

### Q1. Query identity tuple derivation
`RootWorkerClient.query(sourceType, sourceTaskId)` (plan Task 3) must resolve the registry key `(ownerUid, androidUserId, sourceType, sourceTaskId)`. Confirm the tuple is derived from the verified `Binder.getCallingUid()`/user on the worker side and never trusted from request fields — otherwise a wrong-tuple query returns `null`, which the app can only interpret as `OUTCOME_UNKNOWN`, misclassifying a healthy task. Pin this in the contract.

### Q2. Registry vs projection key asymmetry
Stage 2's `DeviceTaskProjection` and `TaskDetail` routes use `(sourceType, sourceTaskId)` only (design line 187, 193), while the worker key is a 4-tuple. That is the right decoupling, but the concept should state the invariant that the projection never needs to know the identity suffixes and that all queries resolve them implicitly, so no stage-2 code grows a parallel identity copy later.

### Q3. "Reusable across Android users" vs per-user isolation
Daemon reuse across Android users of the same package (concept: daemon-mode bullet) is a libsu behavior claim, not something this codebase controls. If a device's root manager or a libsu change breaks cross-user reuse, does the design degrade cleanly (per-user worker instances, same protocol) or does the registry's identity namespacing become dead complexity? State the fallback so the multi-user keying is justified either way.

---

**Summary judgment (structural lens):** The concept's diagnosis of the design's binder-bootstrap impossibility is correct, but the fix is currently an *orphan amendment*: it lives only in this brief, contradicts explicit approved text (design line 150's no-broadcast clause), leaves the reconnect path and revocation observation undescribed, and pins the architecture to a third party's internals without an isolation or audit story. The registry and identity code already on disk show the drift this causes (unbounded records, duplicated identity checks, partial state machine). Before implementation resumes: propagate the fix into design + plan with a supersession list (B1), pin reconnect and revocation mechanics (B2, M5), bound the registry and fix the conflict-response leak (M2, M3), and make migration completeness and acceptance gating explicit (M7, M8).

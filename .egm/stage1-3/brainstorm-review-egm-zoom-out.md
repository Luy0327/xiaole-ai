# Goldfish 头脑风暴评审报告 — egm-zoom-out

* **Persona:** agents/zoom_out.md（egm-zoom-out）
* **Mode:** BRAINSTORM
* **Date:** 2026-12-04
* **报告原文如下（由 Goldfish 评审员产出，未改动）**

---

# Xiaole AI Stages 1–3 — Zoom-Out Goldfish Review (BRAINSTORM)

Fresh-context review. Overall verdict: the central engineering decision of this cycle — adopting libsu `RootService` instead of the design's impossible socket/FD binder handoff — is the right call and is genuine reuse (the dependency and content-filtered JitPack repo are already wired: `app/build.gradle.kts:208`, `settings.gradle.kts:23–25`, `gradle/libs.versions.toml:29,32,72–73`). The design contradiction is real: binder objects cross processes only through binder transactions; SCM_RIGHTS moves FDs, not binder nodes. Everything below is about what is wrong, missing, or risky in the cycle as framed.

---

## Blockers

### B1. "Complete stages 1–3" is not an achievable claim in a cycle with no device verification — reframe the exit criteria now
- **Dimension:** Contrarian / scope honesty
- **Challenge/Risk:** Stage 3's acceptance criteria are explicitly behavioral and device-bound: wrong-UID/signature rejection, worker crash, Binder death, revocation mid-task, reconnection (`design_draft.md` line 219), and the plan requires instrumentation tests on an Android 14+ device (`docs/superpowers/plans/2026-12-04-root-worker.md`, Task 3 Step 4, Task 8 Step 3). The load-bearing assumptions of the bootstrap fix are exactly the kind of framework behavior Robolectric cannot represent: broadcast delivery to a `RECEIVER_NOT_EXPORTED` receiver from UID 0, root's bypass of the `BROADCAST_PACKAGE_REMOVED` sender check, `ServiceManager.addService` visibility semantics with `dumpPriority=0`, and daemon reuse across Android users. If any assumption is wrong, it is discovered after the cycle is declared done.
- **Alternative:** Define this cycle's Stage 3 exit as "code-complete + JVM/Robolectric suite green + architecture tests in place; device acceptance explicitly BLOCKED", and gate design approval on one on-device bootstrap smoke test (start worker, complete one FIXED_COMMAND, reject one wrong-UID call) before Stage 4 work begins. The concept's "unverified items recorded as unverified" is necessary but not sufficient — a cycle cannot be labeled "complete" while its own acceptance section is unmet.

### B2. The approved design document still contains the impossible bootstrap on paper — the fix exists only in this concept
- **Dimension:** Contrarian / root problem focus
- **Challenge/Risk:** `design_draft.md` lines 98–102 still specify "通过本地 socket/继承 FD 完成一次性握手并交换 Binder", the "握手 secret 通过继承 FD/stdin 传递", and the four-part task identity (workerTaskId/generation/workerInstanceId). Meanwhile the concept's fix (a) removes the shell secret entirely in favor of a first-call nonce, and (b) narrates the registry keyed by `(sourceType, sourceTaskId)` namespaced by `(androidUserId, uid, signing identity)` — dropping the generation/workerInstanceId story from the fix text even though the code already implements it (`RootWorkerContract.kt:67–69`, `RootWorkerTaskRegistry.kt:8–11,38–40`). Two contradictory identity/bootstrap stories will coexist in the repo the moment this cycle starts.
- **Alternative:** Make "amend `design_draft.md` §独立 Root worker 与 Binder to the libsu-boundary description and reconcile the task-identity tuple" an explicit, first deliverable of the cycle. One source of truth; then the implementation plan (`2026-12-04-root-worker.md` Task 3 Step 2 still tests "the handshake secret is absent from argv…" — a test for a secret the fix deletes) gets updated in the same pass.

---

## Major

### M1. The fix pins libsu internals as project design — write at the library boundary instead
- **Dimension:** YAGNI & code minimization / weeds
- **Challenge/Risk:** `ActivityThread.systemMain`, `createPackageContextAsUser`, `ServiceManager` registration under `"libsu-<pkg>"` with `dumpPriority=0`, and the `BROADCAST_PACKAGE_REMOVED`-guarded `Bundle.putBinder` handoff are library-internal mechanisms of libsu 5.2.2 (or, if any of them is not, the concept is quietly hand-rolling bootstrap while claiming to delegate it — the exact error that produced the current contradiction). Internalizing them in the design makes the doc version-pinned to a JitPack artifact and invites implementers to bend reality to match prose when libsu or ROM hidden-API behavior differs.
- **Alternative:** The design should state only: *bootstrap and binder handoff are owned by libsu `RootService` (daemon mode, idle `stopSelf()`); our policy owns the launch context (command via root-shell stdin, absolute `app_process`, minimal env, no secret in argv/env), per-call identity re-verification, the task registry, and the fail-closed gateway.* Verify each internal claim against the actual 5.2.2 source before it is quoted anywhere in project docs. Also note the security consequence of the global `ServiceManager` name: any app can look it up, so `RootWorkerIdentityVerifier` is the real boundary — and it is currently pure comparison of caller-supplied sets (`RootWorkerIdentityVerifier.kt:20–34`), not yet wired to `PackageManager`. Specify that the trusted signing set is captured worker-side from package info at first contact and never accepted from the peer.

### M2. Full privileged call-site migration in the same cycle as the brand-new worker stack is over-scoped
- **Dimension:** YAGNI
- **Challenge/Risk:** The concept migrates every path — terminal sessions, detached tasks, virtual display, phone `app_process` tools, root installers — through the gateway in one cycle, on top of building the bootstrap/client/gateway layer that does not exist yet (no `RootWorkerClient`/`RootWorkerBootstrap`/`RootExecutionGateway`/AIDL anywhere in `app/src`; only Contract/Transport/Registry/Verifier/Status exist, ~405 LOC). The current direct-launch surface is only 9 files (`BoundedRootCommandExecutor`, `RootAccess`, `PhoneAppTools`, `PhoneProviderAccess`, `DetachedTaskSupervisor`, `ShellProcessSupervisor`, `VirtualDisplayCommandMain/Controller/SessionResources`). The design and plan both provide the escape hatch: "首发若不提供虚拟显示能力则明确下线入口" (`design_draft.md` line 212) and "If a capability cannot be moved safely in this release, remove its Root entrypoint and expose a truthful unavailable state" (plan Task 7).
- **Alternative:** This cycle: bootstrap + gateway + `BoundedRootCommandExecutor`/terminal/detached callers (the vertical slice), with virtual display and phone tools *declared unavailable* behind the gateway's stable reason codes (they are perfect `ROOT_WORKER_UNAVAILABLE`-style fail-closed citizens). Migrate them in a follow-up once the transport has real-device miles. The architecture test forbidding launches outside the gateway stays in this cycle — it is what makes deferral safe.

### M3. The "interrupted work to resume" list is partly stale — re-audit against the tree before resuming
- **Dimension:** YAGNI & code minimization
- **Challenge/Risk:** Several resume items appear already done or partially done: the transport test already runs on Robolectric (`RootWorkerTransportTest.kt:8–11`, `@RunWith(RobolectricTestRunner::class)`), and `RootAccess.kt` already attempts `su` when previously granted even if hidden from PATH (comment at line ~124, KernelSU case). Resuming blindly risks rework and false confidence. Conversely, "results immutable" is genuinely open and worse than stated: `RootWorkerResult` is a `data class` holding `ByteArray` fields (`RootWorkerContract.kt:62–81`), so `equals`/`hashCode` are reference-based and copies alias mutable buffers — this is a correctness bug for the dedup/conflict logic, not a polish item.
- **Alternative:** One pass reconciling the resume list with the code as it stands; keep only what is verifiably open. Promote result immutability (defensive copies + non-ByteArray equality, e.g. content digest for conflict detection) ahead of the registry work that depends on it.

---

## Minor

### m1. Case-insensitive "eta"/"mangi" residual scan will drown in false positives unless scoped
- **Dimension:** YAGNI & code minimization
- **Challenge/Risk:** A naive case-insensitive substring scan hits `metadata`, `database`, `beta`, binary assets (`colorTex4.png`), license texts, and the intentional `docs/WHY_ETA.md` (upstream-narrative doc, akin to the license exception the design already grants — `design_draft.md` line 182). Source-level rename is in fact essentially clean already: no `io.github.mangi`/`libeta`/`EtaApp`/`eta_pty` hits; native side is already `xiaole_pty.c` / `libxiaole_pty.so`.
- **Alternative:** Define the scan as exact-token/word-boundary matching with an explicit exclusion list (licenses, upstream attribution, `WHY_ETA.md`) and treat output as a triage report, not a zero-hit gate.

### m2. `TaskDetail(sourceType, sourceTaskId)` and `DeviceTaskProjection` do not exist yet; avoid a second detail route
- **Evidence:** `AppRoute.kt` has the five top-level routes but only `ScheduledTaskDetail(taskId)`; no `DeviceTaskProjection` in source.
- **Alternative:** When adding the unified route, fold scheduled-task detail into it (or map explicitly) rather than leaving two parallel detail screens — the concept's "one unified read-only projection" rule should extend to routes.

### m3. Nonce challenge may be ceremony — justify or cut
- **Dimension:** YAGNI
- **Challenge/Risk:** Per-call `Binder.getCallingUid` (kernel-assured) plus worker-side signature verification already authenticates every transaction; a binder handle cannot be replayed by a third process without a transaction pass. A first-call nonce adds protocol state whose threat model is not stated. (It does make sense *if* the global `ServiceManager` name makes handle provenance weak — see M1 — but then say so.)
- **Alternative:** Either document the concrete replay/handoff-confusion scenario the nonce defeats, or drop it and rely on the per-call checks.

### m4. Daemon reuse across Android users is likely YAGNI for a first release
- **Challenge/Risk:** Namespacing the registry by `(androidUserId, uid, signing identity)` and testing multi-user worker sharing adds surface for a single-user geek tool. Keep the namespacing in the key (it is nearly free) but do not spend test budget on multi-user worker sharing this cycle.

---

## Question

- **Q1:** Is any real device available at all this cycle (the workspace itself runs on an Android device)? Even one bootstrap smoke test (B1) changes what "done" can mean for Stage 3. If truly none, the cycle plan should name the P0 matrix rows as hard release blockers rather than "checklist items".
- **Q2:** The launch-command detail "written to the root shell's stdin… `CLASSPATH=main.jar`… argv carries only component name, client UID and action" — is this describing what libsu 5.2.2 constructs internally, or a custom launch path layered on top of `RootService`? If the latter, the concept is diverging from the library it just adopted (see M1); if the former, it does not belong in our design as a requirement.

---

## Reuse confirmations (for the orchestrator's ledger)

- libsu `service:5.2.2` + JitPack content filter: already configured and pinned — the fix's premise checks out (`app/build.gradle.kts:208`, `settings.gradle.kts:23–25`).
- `RootWorkerContract`/`Transport`/`Registry`/`IdentityVerifier`/`Status` already encode magic/protocol version, bounded request/result (128 KiB/256 KiB), the 9-state machine including `OUTCOME_UNKNOWN`, `workerTaskId`+`generation` stale-mutation rejection, and uid/user mismatch reason codes — the interrupted-work framing understates how much of the protocol layer exists; the missing piece is the entire bootstrap/client/gateway layer plus call-site migration.
- `BoundedRootCommandExecutor`'s bounded execution semantics are already earmarked for reuse by the design (line 142) — keep it as the execution core inside the worker rather than writing new process handling.

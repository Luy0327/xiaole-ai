# Root Worker Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace app-process `su` task execution with a private, authenticated Root Binder worker that owns cancellable, recoverable privileged tasks and is the only path for Root-required device operations.

**Architecture:** Keep `RootAccess` as the permission fact source, then start an on-demand `libsu RootService` under the granted Root backend. Use the library's protected Binder bootstrap and a daemon RootService with an explicit idle timeout so tasks can survive App-process restart without an always-on worker; enforce UID, Android-user and signer checks on every AIDL transaction. Versioned DTOs and a worker-owned task registry provide bounded requests, deduplication, cancellation, status queries and fail-closed recovery. A single `RootExecutionGateway` routes supported operations and preserves ordinary App-UID behavior only for operations explicitly allowed without Root.

**Tech Stack:** Kotlin, pinned `com.github.topjohnwu.libsu:service:5.2.2` RootService, Android AIDL `Bundle` transport, coroutines, JUnit, Robolectric and instrumentation tests.

**Spec:** `.egm/xiaole-ai/design_draft.md`, Stage 3 and Architecture sections on Root worker, task ownership, identity validation, replay semantics, Root fail-closed behavior, and safety scope — **as amended 2026-12-04** by `.egm/stage1-3/design_draft.md` (libsu RootService bootstrap; App-side reconciliation classification; supersession list in the amendment's 废止清单).

> **修订记录 (2026-12-04):** 本计划已按 `.egm/stage1-3/design_draft.md` 废止清单修订：Global Constraints/Review Focus 死亡与 secret 语义、Task 1 状态模型（`CRASHED`/`SELF_SUPERSEDED`/细分码）、Task 2/3 接口签名块、Task 3 文件与信任链测试、Task 4 注册表内存语义与 `onWorkerRestart` 删除、Task 5 Step 4 过渡契约、Task 8 验收拆分（自动化/发布门槛）、`RootAccessPolicyTest.kt` 文件名修正、Manifest 无变更。

## Global Constraints

- `applicationId`, namespace, and source packages remain `ai.xiaole.app`.
- Root worker uses libsu RootService's protected Binder bootstrap, a distinct Root process, daemon mode, and an explicit idle timeout; it is not a boot-started or permanently running service.
- App UID, Android user, signing certificate and Binder caller UID must be verified on every transaction (control operations included); the startup path carries no secret through argv, environment, logs or disk (libsu RootService bootstrap, 2026-12-04 amendment).
- Root-required tasks fail closed with a category-specific stable code (`ROOT_WORKER_UNAVAILABLE` / `ROOT_WORKER_BOOTSTRAP_FAILED` / `ROOT_WORKER_HANDOFF_FAILED` / `ROOT_WORKER_PROTOCOL_MISMATCH` / circuit code) when worker readiness or protocol compatibility is unknown; no silent downgrade to App UID.
- A lost acknowledgement or worker death never replays a write operation; classification is derived App-side by ledger reconciliation (registered idempotent reads ⇒ `INTERRUPTED` and may be re-sent; writes/non-idempotent reads/sessions ⇒ `OUTCOME_UNKNOWN`).
- Requests and outputs are bounded, deadline-limited and cancellable; command content and secrets are not logged.
- Explicit user terminal input and internal fixed device commands use distinct operation codes and validation paths.
- Root health checks report only Root permission, handshake, protocol and worker health; they do not imply Hook, ioctl, HAL, Zygote or driver capabilities.
- Security workflows operate only on explicitly configured owned/authorized targets or isolated labs.

## Review Focus

- Duplicate `taskId` with an identical payload returns the original task; a mismatched payload is rejected without execution. Pin in Task 2 and Task 4.
- Binder death or lost acknowledgement during a write does not replay it; the task is classified by App-side ledger reconciliation (`INTERRUPTED` for registered idempotent reads, `OUTCOME_UNKNOWN` otherwise) or shows the proven terminal result. Pin in Task 4 and Task 5.
- A valid Binder handle from a wrong UID, Android user or signing certificate is rejected. Pin in Task 3.
- Root revocation during execution cancels or terminates the owned process group and never retries under App UID. Pin in Task 4 and Task 5.
- Requests with oversized payloads, expired deadlines, unsupported protocol versions, or cancellation races return stable bounded errors. Pin in Task 2 and Task 4.

---

## File Map

- Create `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerContract.kt`: protocol constants, operation codes, task states, bounded DTO validation and stable error codes.
- Create `RootWorkerTaskRegistry.kt`: worker-owned in-memory task metadata, admission control, deduplication, cancellation, query with tombstones (`TASK_EVICTED`/`TASK_RESULT_EXPIRED`, explicit `TASK_NOT_FOUND` distinct from null). Interruption classification lives in the App-side `RootTaskSubmissionLedger.kt` (create; see design amendment §2), not in the worker.
- Create `RootWorkerIdentityVerifier.kt`: peer UID, Android user and signer validation independent of Binder transport.
- Add pinned libsu service dependency and JitPack content-filtered repository; create `RootWorkerRootService.kt` extending `RootService`, `RootWorkerBootstrap.kt` (the only libsu-internal/hidden-API touchpoint), `RootWorkerClient.kt`, `RootWorkerSupervisor.kt` (thin supervisor; the only worker-side `app_process` launcher), `RootWorkerResultSpool.kt`, `RootWorkerAudit.kt`, `RootTaskSourceTypes.kt`, and `IRootWorker.aidl` under `app/src/main/aidl/ai/xiaole/app/agent/rootworker/` (enable `buildFeatures { aidl = true }`). Bind with `RootService.CATEGORY_DAEMON_MODE`, start only after confirmed `RootAccess`, and schedule `stopSelf()` after an idle timeout. The protected libsu bootstrap conveys the Binder handle; the worker process itself runs as UID 0. **No `AndroidManifest.xml` change is required** (libsu loads the service class reflectively).
- Create `app/src/main/kotlin/ai/xiaole/app/agent/device/RootExecutionGateway.kt`: the only app-side API for privileged operations, preserving the existing bounded result surface where callers rely on it.
- Modify `RootAccess.kt` (probe path stays whitelisted), `BoundedRootCommandExecutor.kt` (app-process `su` removal happens LAST, after all callers migrate — see Task 5 Step 4), `RootCommandEnvelope.kt`, and `AgentApp.kt` to expose status, start and lifecycle cleanly.
- Migrate direct callers listed in the design: UI self-check, file and image tools, structured device tools, runtime/scheduled tasks, Root shell/detached tasks, phone app_process, virtual-display command path, and Root installation operations.
- Add tests alongside each contract, registry, verifier, gateway and migrated caller. Use Android instrumentation for Binder UID/signature boundaries where Robolectric cannot represent kernel-enforced identity.

### Task 1: Stable Root capability and worker status model

**Files:**
- Modify `app/src/main/kotlin/ai/xiaole/app/agent/device/RootAccess.kt`
- Create `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerStatus.kt`
- Test `app/src/test/kotlin/ai/xiaole/app/agent/device/RootAccessPolicyTest.kt` (existing file; `RootAccessTest.kt` does not exist — 2026-12-04 amendment correction)
- Test `app/src/test/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerStatusTest.kt`

**Interfaces:**
- Produce `RootAccessState(status, suPresent, backend, reasonCode, isChecking)` while preserving `isGranted` as the authoritative permission property.
- Produce `RootWorkerStatus(state, protocolVersion, reasonCode, lastTransitionAt)` with states `STOPPED`, `STARTING`, `READY`, `UNAVAILABLE`, `INCOMPATIBLE`, `CRASHED` (renamed from `INTERRUPTED` to avoid clashing with the task state), plus `SELF_SUPERSEDED` (reason code `ROOT_WORKER_SELF_SUPERSEDED`); bootstrap subcodes `ROOT_WORKER_BOOTSTRAP_FAILED`/`ROOT_WORKER_HANDOFF_FAILED`/`ROOT_WORKER_PROTOCOL_MISMATCH`/`ROOT_WORKER_UNAVAILABLE`.

- [ ] **Step 1: Add tests for Root facts and worker status transitions**

Assert that presence of an `su` executable alone never maps to `GRANTED`; only a successful `id -u == 0` probe does. Assert that protocol mismatch maps to `INCOMPATIBLE`, startup failure maps to `UNAVAILABLE`, and an interrupted worker is not reported `READY`.
- [ ] **Step 2: Run the focused tests and confirm expected failures**

Run: `./gradlew testDebugUnitTest --tests ai.xiaole.app.agent.device.RootAccessPolicyTest --tests ai.xiaole.app.agent.rootworker.RootWorkerStatusTest`
Expected: FAIL on missing backend/reason/status model.
- [ ] **Step 3: Implement stable Root and worker status values**

Keep the existing successful authorization probe as the only source of `GRANTED`; add backend detection and stable, non-sensitive reason codes without logging command bodies.
- [ ] **Step 4: Run focused tests**

Run the same test command. Expected: PASS.

### Task 2: Versioned worker protocol and bounded request validation

**Files:**
- Create `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerContract.kt`
- Test `app/src/test/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerContractTest.kt`

**Interfaces:** (2026-12-04 amendment: see the design amendment's "接口签名块" as the single source)
- `RootWorkerRequest(magic, protocolVersion, appVersion, ownerUid, androidUserId, sourceType, sourceTaskId, operation, callTimeoutMs, taskDeadlineElapsedRealtimeMs?, payload)` — task deadline only on execution-class operations.
- `RootWorkerResult(ownerUid, androidUserId, sourceType, sourceTaskId, workerInstanceId, workerTaskId, generation, state, exitCode, inlineTail, outputFd: ParcelFileDescriptor?, outputTruncated, reasonCode)` — outputs go to spool/FD with a bounded inline tail (16 KiB), never full inline streams.
- `RootWorkerQueryResult`: `Found(record)` / `Tombstone(code)` / `NotFound` / `Unreachable(reason)`.
- `RootWorkerTaskState`: `ACCEPTED`, `RUNNING`, `SUCCEEDED`, `FAILED`, `CANCEL_REQUESTED`, `CANCELLED`, `TIMED_OUT`, `INTERRUPTED`, `OUTCOME_UNKNOWN` (the last two are App-side reconciliation derivations; see the amendment's decision table).
- `RootWorkerContract.validate(request, nowElapsedRealtime): ValidationResult` checks magic, supported version, operation-specific payload size, task ID format, and the operation's time budget (`callTimeoutMs` / task deadline; channel calls exempt from task deadline) before dispatch.

- [ ] **Step 1: Test valid requests and each rejection class**

Test unsupported magic/version, expired deadline, unknown operation, invalid task ID, payload over the operation limit and output over the result limit. Test the explicit-terminal operation separately from fixed internal commands.
- [ ] **Step 2: Run `RootWorkerContractTest` and confirm expected failures**
- [ ] **Step 3: Implement protocol constants and validators**

Set a single current protocol version and bounded request/result sizes in this file. Return stable reason codes; never include request contents in errors.
- [ ] **Step 4: Run `RootWorkerContractTest` and confirm PASS**

### Task 3: Peer identity validation and private Binder bootstrap

**Files:**
- Create `RootWorkerIdentityVerifier.kt`
- Create `RootWorkerBootstrap.kt`
- Create `RootWorkerClient.kt`
- Create `RootWorkerSupervisor.kt` and `RootWorkerRootService.kt` (the libsu RootService subclass) in `agent/rootworker/`
- **No `AndroidManifest.xml` change** (libsu loads the service class reflectively; verified against 5.2.2)
- Test `RootWorkerIdentityVerifierTest.kt`
- Test `RootWorkerBootstrapTest.kt`; trust-chain semantic instrumentation coverage is **release-gate work** (androidTest infra out of scope this cycle; commands recorded in `docs/XIAOLE_RELEASE.md`).

**Interfaces:**
- `RootWorkerSignerResolver.resolve(uid): ResolvedPeerIdentity(androidUserId, packageName, signerSha256Set, lineageContinuous)` (worker-side anchor, `(uid, packageName)` cached, refreshed on package change / `SELF_SUPERSEDED`).
- `RootWorkerBootstrap.startAndConnect(context, deadline): WorkerConnectionResult`.
- `RootWorkerClient.execute(request)`, `query(sourceType, sourceTaskId)`, `cancelTask(sourceType, sourceTaskId)` and `close()`.

- [ ] **Step 1: Add identity tests for the app UID/user/signer tuple**

Accept only the current app package UID, current Android user and installed signing certificate. Reject individually mismatched UID, user and certificate.
- [ ] **Step 2: Add bootstrap tests for the trust chain and failure outcomes**

Assert the startup path carries no secret through argv, environment, persisted files or logs; assert the per-call identity re-verification covers every operation (including `HEALTH_CHECK`/`TASK_QUERY`), and that malformed handoff, timeout, signature mismatch and protocol mismatch all fail closed with their category codes.
- [ ] **Step 3: Implement the libsu RootService Binder endpoint**

Start the RootService only after `RootAccess.isGranted`; verify `Binder.getCallingUid()`, caller Android user and package signing certificate on every transaction. Bind in daemon mode for App-process recovery, but stop the daemon after the configured idle timeout. Do not add exported Android service/provider declarations or a boot receiver.
- [ ] **Step 4: Run JVM tests; record the instrumentation identity test as a release-gate item**

Expected: all JVM-verifiable wrong-identity cases are rejected. The on-device instrumentation identity test (Android 14+) is a **release-gate item** (see `docs/XIAOLE_RELEASE.md`), not a this-cycle pass condition.

### Task 4: Worker-owned task registry, deduplication and recovery

**Files:**
- Create `RootWorkerTaskRegistry.kt`
- Test `RootWorkerTaskRegistryTest.kt`

**Interfaces:**
- `submit(request): RootWorkerResult`, `query(sourceType, sourceTaskId): RootWorkerQueryResult`, `cancelTask(sourceType, sourceTaskId): RootWorkerResult`. (`onWorkerRestart()` is deleted — dead code under the memory-only registry model.)
- Registry keeps **in-memory** task metadata only (operation class, ownership generation, state, timestamps, bounded terminal metadata); it never persists command text or secrets and never survives worker death. Terminal facts go to per-task spool sidecars. Interruption/unknown classification is derived App-side by `RootTaskSubmissionLedger` reconciliation (design amendment §2 decision table).

- [ ] **Step 1: Test duplicate IDs, generation ownership and concurrent submission**

Identical duplicate requests return the existing task; a duplicate ID with a different operation/payload digest returns a minimal `TASK_ID_CONFLICT` envelope carrying zero execution payload; concurrent submissions start only one process group.
- [ ] **Step 2: Test cancel, timeout, exit, eviction and App-side reconciliation inputs**

Cancellation transitions to `CANCELLED` and reaps the process group (cancel wins over late completion). Admission cap rejects with `TASK_REJECTED_CAPACITY`; non-terminal entries are never evicted; terminal eviction returns tombstones (`TASK_EVICTED`/`TASK_RESULT_EXPIRED`), distinct from explicit `TASK_NOT_FOUND` and from null. After worker death, queries return `Unreachable`/`NotFound` and the App-side ledger derives `INTERRUPTED`/`OUTCOME_UNKNOWN`; reconnection queries state and does not resubmit.
- [ ] **Step 3: Run tests and confirm expected failures**
- [ ] **Step 4: Implement an atomic state machine with workerTaskId and generation checks**

Reject stale-generation mutations. Treat acknowledgement loss as unknown until query resolves it; never automatically replay a write.
- [ ] **Step 5: Run `RootWorkerTaskRegistryTest` and confirm PASS**

### Task 5: RootExecutionGateway vertical slice and fail-closed semantics

**Files:**
- Create `app/src/main/kotlin/ai/xiaole/app/agent/device/RootExecutionGateway.kt`
- Modify `BoundedRootCommandExecutor.kt` and `RootCommandEnvelope.kt`
- Test `app/src/test/kotlin/ai/xiaole/app/agent/device/RootExecutionGatewayTest.kt`
- Test/update `BoundedRootCommandExecutorTest.kt` and `RootCommandEnvelopeTest.kt`

**Interfaces:**
- `RootExecutionGateway.executeFixed(operation, boundedInput, deadline): RootExecutionResult`.
- `RootExecutionGateway.openTerminalSession(taskId, initialDirectory): RootTerminalSession`.
- `RootExecutionResult` records actual backend/UID and preserves bounded output, exit, timeout, truncation and reason data.

- [ ] **Step 1: Test gateway routing and unavailable-worker behavior**

Granted + ready executes as UID 0 through worker. Granted + unavailable returns `ROOT_WORKER_UNAVAILABLE`. Revoked Root rejects Root-only actions. Only explicitly classified non-Root actions can run under App UID.
- [ ] **Step 2: Test terminal and internal operation separation**

An explicit terminal request cannot be dispatched through the internal fixed-command operation and vice versa.
- [ ] **Step 3: Run gateway tests and confirm expected failures**
- [ ] **Step 4: Implement the gateway over `RootWorkerClient`**

Preserve existing size and deadline limits. Remove app-process command execution from `BoundedRootCommandExecutor` **only as the final migration step, after every caller listed in Task 7 has migrated** (2026-12-04 amendment transitional contract): until then the app-process `su` path stays live and existing tests stay green; the worker-side execution core keeps the same bounded semantics.
- [ ] **Step 5: Run gateway and bounded executor tests and confirm PASS**

### Task 6: Root shell sessions, detached tasks and cancellation

**Files:**
- Modify `app/src/main/kotlin/ai/xiaole/app/agent/terminal/ShellProcessSupervisor.kt`
- Modify Root terminal controller and `DetachedTaskSupervisor.kt`
- Add `RootTerminalSessionTest.kt` and update `ShellProcessSupervisorTest.kt`

**Interfaces:**
- Root terminal start/write/resize/close calls use `RootExecutionGateway.openTerminalSession` and task IDs; existing App-UID shell session entrypoints retain their behavior.

- [ ] **Step 1: Test Root session UID/backend selection, explicit command input, cancellation and no fallback**
- [ ] **Step 2: Run focused terminal tests and verify they fail before migration**
- [ ] **Step 3: Route Root sessions and detached-task cleanup through the worker-owned process group**

Keep the App-UID path for ordinary unprivileged use. If an already-selected Root session loses the worker, surface the stable failure and do not restart it as App UID.
- [ ] **Step 4: Run focused session/supervisor tests and confirm PASS**

### Task 7: Migrate fixed privileged call sites and remove parallel `su` paths

**Files:**
- Modify direct callers in `AgentAppRoot`, `AgentFileReferenceGateway`, image/structured device tools, runtime service, scheduled runner, RootAccess probe, phone app_process and virtual display paths.
- Modify `AgentApp.kt`, service declarations and Root component wiring.
- Add/update each affected caller's test.
- Add a static architecture test scanning production sources for direct `ProcessBuilder("su"...)` outside `RootAccess` bootstrap and `RootWorkerBootstrap`.

**Interfaces:**
- All fixed privileged work consumes `RootExecutionGateway.executeFixed` with an allowlisted operation and bounded typed input.
- Phone/app_process and virtual-display operations use explicit operation DTOs, not free-form shell strings. If a capability cannot be moved safely in this release, remove its Root entrypoint and expose a truthful unavailable state.

- [ ] **Step 1: Add architecture test for forbidden direct privileged execution**
- [ ] **Step 2: Add caller tests for Root success, unavailable worker and revoked authorization**
- [ ] **Step 3: Migrate one caller family at a time, preserving caller-visible result contracts**
- [ ] **Step 4: Run the architecture test and all migrated caller tests**

Expected: the only remaining `su` process startup is Root authorization/bootstrap; no Root-selected operation silently invokes an App-UID implementation.

### Task 8: Worker health self-check, lifecycle verification and release checks

**Files:**
- Modify `DashboardScreen.kt` and `RootAccess.kt` status projection.
- Add instrumentation tests under `app/src/androidTest` for Binder caller UID, signer mismatch, worker death, cancellation and Android user boundary — **release-gate work** (androidTest infra is out of scope this cycle; the suite and its commands are recorded in `docs/XIAOLE_RELEASE.md` as unverified items).
- Update `.egm/xiaole-ai/design_draft.md` implementation status only after verification.

- [ ] **Step 1: Test dashboard worker health separately from Hook/HAL/ioctl capabilities**
- [ ] **Step 2: Verify worker lazy startup, idle shutdown, Activity recreation and App process restart**
- [ ] **Step 3: Run full unit suite, `assembleDebug`, `lintDebug`, and release manifest checks; register the device items**

Pass conditions this cycle: JVM/Robolectric suite green, `assembleDebug`/`lintDebug` green, manifest checks green. Device-dependent steps (instrumentation suite on Android 14+, P0 smoke) are recorded as **release-gate items** in `docs/XIAOLE_RELEASE.md` with their exact commands and "未验证" status until run.
- [ ] **Step 4: Inspect final APK manifest and strings for private/non-exported worker declarations and absence of Root fallback paths**

Expected: health reports only Root permission, handshake, protocol and worker readiness; other system capabilities remain independently reported.

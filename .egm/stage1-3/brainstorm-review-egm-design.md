# Goldfish 头脑风暴评审报告 — egm-design（设计批评）

* **Persona:** agents/design_critic.md（egm-design）
* **Mode:** BRAINSTORM
* **Date:** 2026-12-04
* **报告原文如下（由 Goldfish 评审员产出，未改动）**

---

# Design-Critic Review — BRAINSTORM, egm-design lens

Concept: "Xiaole AI — complete design stages 1–3 with a Root Worker bootstrap fix"
Grounding read: `design_draft.md`, `docs/superpowers/plans/2026-12-04-root-worker.md`, `agent/rootworker/*`, `agent/device/*`, launcher call sites.

The bootstrap fix's core technical claim (SCM_RIGHTS cannot transfer binder nodes; handle translation only happens inside a binder transaction) is correct. Everything below is about what the fix costs, breaks, or leaves unproven.

---

## BLOCKER

### B1. The fix's load-bearing assumption — "stable hidden APIs" — is unproven and this codebase already has evidence it breaks on Android 16/17
- **Dimension:** Infrastructure feasibility / operational risk (Stage 3 depends on it entirely).
- **Affected:** Concept §Stage 3 proposed fix (`ActivityThread.systemMain`, `createPackageContextAsUser`, `ServiceManager.addService` with `dumpPriority=0`); `app/src/main/kotlin/ai/xiaole/app/agent/virtualdisplay/VirtualDisplayCommandMain.kt:259-262`.
- **Finding:** The concept asserts the root process "creates the app package context via stable hidden APIs." None of these are SDK APIs; all are non-SDK interfaces whose enforcement tightens per Android release. The repo contains a worked example of exactly this failure class: `VirtualDisplayCommandMain.kt` documents that plain `app_process` on **Android 16/17** crashes in `WindowManagerGlobal.getWindowManagerService()` due to uninitialized `ApplicationSharedMemory`, requiring reflection workarounds around `ServiceManager`. That comment is on the P0 target platform (Android 17 + BakaSU, `design_draft.md:264`). The concept carries no per-API-level compatibility probe for the bootstrap itself and no degraded path other than "worker unavailable" — meaning on the flagship device class the entire Stage 3 could silently reduce to permanent `ROOT_WORKER_UNAVAILABLE`.
- **Mitigation requirement:** Before any Stage 3 task builds on this bootstrap, produce an evidence table per API level 34–37 for each hidden entry point (`systemMain`, `createPackageContextAsUser`, `addService`/dumpPriority, hidden-API exemption path used by libsu), with the reflection failure mode and detection hook. Health self-check must include a distinct reason code for "bootstrap reflection blocked by hidden-API policy" vs "worker crashed" vs "root denied" so unverified matrix items stay falsifiable.

### B2. The fix resolves one design contradiction by creating two more, in an "Approved" document
- **Dimension:** Unmitigated risk (security architecture).
- **Affected:** `design_draft.md:98`, `design_draft.md:150`, `design_draft.md:201`; concept §proposed fix (broadcast handoff, nonce challenge).
- **Finding:**
  1. `design_draft.md:150` explicitly rejects the exported-service alternative because it would introduce a broadcast entry point: "拒绝；Root 进程通过本地握手获得私有 Binder，**不声明公开 Service、Intent action 或广播入口**". The fix's handoff is a **broadcast receiver** (`BROADCAST_PACKAGE_REMOVED` + `RECEIVER_NOT_EXPORTED` + `Bundle.putBinder`). It is defensible engineering, but it directly violates an approved alternative-rejection clause and must be written into the design and re-approved, not slipped in as implementation detail.
  2. The design's FD-passed handshake secret provided **channel binding** (the app knew it was talking to the process it launched). The replacement — "a first-call nonce challenge over the binder channel plus UID/signature checks" — authenticates the *app to the worker* but not the *worker to the app*: a nonce answered over a channel whose peer is unproven proves nothing. Registration of `libsu-<pkg>` in `ServiceManager` is first-come-first-served; a hostile root process can pre-register the name or spoof the handoff broadcast and become the app's privileged executor. It then receives every privileged command payload (contradicting the design's own data-minimization goals) and can return fabricated results. The per-call `Binder.getCallingUid` checks protect the worker, not the client.
- **Mitigation requirement:** The Concepts Brief/PRD must (a) amend `design_draft.md` §98/§150/§201 in the same cycle with the new bootstrap and handoff, and (b) add a worker→app authentication story: e.g. the worker signs the first-call nonce with a key derived from the app APK's own signing cert material the app independently verifies, or the app validates the returned binder against `pingBinder`/descriptor plus a challenge that only code loaded from its own APK can answer. If a rogue-root threat is explicitly out of scope, state that in the design's threat model and downgrade the handshake-secret language consistently.

---

## MAJOR

### M1. "Worker death ⇒ INTERRUPTED" is not implementable with a memory-only registry; the reconnect state mapping is undefined
- **Dimension:** Unmitigated risk (state management).
- **Affected:** Concept §Stage 3 ("task registry lives in worker memory only… worker process death marks unfinished tasks INTERRUPTED"); `RootWorkerTaskRegistry.kt:117-124`; `design_draft.md:102`.
- **Finding:** If the registry is in-memory only, a dead worker's registry is gone with it; a restarted worker cannot mark old tasks `INTERRUPTED` because it has never heard of them. `onWorkerRestart()` as written mutates records that only exist if the process did *not* restart — it is incoherent for the stated storage model. The observable fact after restart is only `query() → null`, and the contract never defines whether a not-found task maps to `INTERRUPTED` (proven lost) or `OUTCOME_UNKNOWN` (ACK lost before ACCEPTED — could have run). The plan (`2026-12-04-root-worker.md:137`) says "After restart, unfinished tasks become INTERRUPTED" without saying where that knowledge lives. These two states have different UX and the design distinguishes them (`design_draft.md:102`), so this is a correctness gap, not wording.
- **Mitigation requirement:** Specify explicitly: the app-side projection owns the submitted-task set and maps "query not-found for a task the app previously saw ACCEPTED/RUNNING" to `INTERRUPTED`, and "submitted but never acknowledged / not-found for an unknown-admission task" to `OUTCOME_UNKNOWN`. The worker must expose a monotonic `workerInstanceId` change as the restart signal so the app can distinguish "fresh worker" from "this task was never admitted". Add this to the reconnect acceptance tests (`design_draft.md:219`).

### M2. One root process is now a single failure domain for every privileged workload; merging phone/virtual-display tool mains into it makes it worse
- **Dimension:** Architectural bottleneck / blast radius.
- **Affected:** Concept §Stage 3 ("every current direct `su`/`app_process` call site… behind the worker"); `design_draft.md:211-212` (merge `PhoneCommandMain`, `VirtualDisplayCommandMain` into worker).
- **Finding:** Today a crash in `VirtualDisplayCommandMain` or `PhoneCommandMain` kills one task. After consolidation, any tool-code crash inside the worker process kills terminal sessions, installs, detached tasks and virtual displays simultaneously and marks all of them `INTERRUPTED`. The current call sites (`PhoneAppTools.kt:50`, `VirtualDisplayController.kt:719`, `ShellProcessSupervisor.kt:91,481`, `DetachedTaskSupervisor.kt:490`, `BoundedRootCommandExecutor.kt:35`) are at least process-isolated from each other.
- **Mitigation requirement:** Keep the worker a thin supervisor: opcodes fork child process groups (the registry already terminates process groups, so the model exists) and only the supervisor lives in the root process. Tool entry-point code (`PhoneCommandMain`, `VirtualDisplayCommandMain`) becomes child mains invoked by worker-owned process groups, not classes loaded into the worker. Add a rule that no user-influenced or tool code executes on the worker's main threads.

### M3. "Root revocation mid-task terminates the task" has no detection mechanism when the app is dead
- **Dimension:** Unmitigated risk (lifecycle).
- **Affected:** Concept §Stage 3 fail-closed bullet; `design_draft.md:104`.
- **Finding:** A daemon-mode worker running as UID 0 is unaffected by the root manager revoking the *app's* `su` permission. Revocation is only observable by the app's `RootAccess` probe. In daemon mode the app may be dead while tasks run — precisely the scenario the design builds for (`design_draft.md:102` "App 断连但 worker 存活时任务仍在 worker 中运行"). In that window revoked-but-running root tasks continue to completion undetected.
- **Mitigation requirement:** Define worker-side revocation handling: periodic re-probe of the root grant (or a lease/TTL the app must renew; expiry ⇒ graceful cancel of owned process groups with `ROOT_ACCESS_LOST`), and specify what the app does when it returns and discovers revocation happened while disconnected (tasks it sees as SUCCEEDED under a revoked grant — accept and label, or flag).

### M4. "The process ends when the app is updated/uninstalled" is asserted without a mechanism; stale daemon serving a reinstalled app is unaddressed
- **Dimension:** Unmitigated risk (lifecycle / upgrade safety).
- **Affected:** Concept §Stage 3 daemon-mode bullet; `design_draft.md:128` (stable upgrade/compat requirements).
- **Finding:** libsu daemon mode deliberately survives client death; nothing in the described mechanism kills the daemon on package update or uninstall. A UID-0 JVM holding old code and an old task registry can therefore answer a freshly installed (same-signer) app. Protocol versioning catches protocol drift but not same-protocol code drift. This also leaks a persistent root process on the device after uninstall.
- **Mitigation requirement:** Worker validates `appVersion` from `RootWorkerRequest` (`RootWorkerContract.kt:53`) against the version of the code it loaded and refuses on mismatch; worker self-terminates when the app's APK/data dir is gone or its signer set changed; make "daemon exits within N seconds of update/uninstall" an explicit verification checklist item alongside the other unverified matrix items.

### M5. Cycle scope is roughly three cycles of work with a shared integration point
- **Dimension:** Cost / engineering throughput.
- **Affected:** Concept scope (stages 1–3 + resumed work).
- **Finding:** Stage 1 is a repo-wide rename (manifest, native lib `libeta_pty.so`, Xposed metadata, DB/backup IDs, `design_draft.md:172-183`); Stage 2 is five new screens plus navigation-stack surgery and a theme token set; Stage 3 is a root IPC stack plus migration of ≥6 distinct `su`/`app_process` launch families (grep: `BoundedRootCommandExecutor.kt:35`, `ShellProcessSupervisor.kt:91,481`, `DetachedTaskSupervisor.kt:490`, `VirtualDisplayController.kt:719`, `VirtualDisplaySessionResources.kt:89`, `PhoneAppTools.kt:50`) plus architecture tests, plus the resumed list (Robolectric transport rework, registry/state-machine hardening, identity wiring, UI fixes). Stage 3 Task 7 in the plan alone is "migrate one caller family at a time" across the whole codebase. Rename churn will fight the Stage 3 work for the same files (e.g. `RootCommandEnvelope` marker rename touches the executor being gutted).
- **Mitigation requirement:** Sequence by mergeable gates: (1) rename freeze + residual scan green, (2) navigation/theme independent of root work, (3) worker vertical slice with *one* migrated caller family before mass migration. Do not run rename and gateway migration in parallel branches over the same files. Treat "all call sites migrated" as its own gate with the architecture test as the exit criterion.

### M6. Inlined stdout/stderr in results contradicts the design's FD/streaming rule and the Binder transaction ceiling
- **Dimension:** Resource limit / correctness.
- **Affected:** `RootWorkerContract.kt` (`RootWorkerResult(… exitCode, stdout, stderr, … truncated)`), plan Task 2 interface; `design_draft.md:106` ("Binder 大结果不内联，沿用现有文件描述符/流式数据方式").
- **Finding:** The plan and the current contract put output in the result DTO. The design explicitly forbids inlining large results. Binder's shared-buffer ceiling (~1 MB per transaction, shared across the process at that moment) means even "bounded" per-operation limits can fail transactions in bursts and can be trivially exhausted by a `TERMINAL_SESSION_*` flood.
- **Mitigation requirement:** Define a hard inline threshold (well under transaction limits, e.g. tens of KB) with the FD/streaming fallback for anything above, per-operation output caps, and a stable `RESULT_TOO_LARGE`-class reason code. Terminal session output must never ride in one-shot result bundles.

### M7. The deadline model has no semantics for long-lived interactive sessions
- **Dimension:** Architectural gap.
- **Affected:** `RootWorkerContract.kt` (`TERMINAL_SESSION_*` operations; every request carries `deadlineElapsedRealtimeMs`); `design_draft.md:100` (unified timeouts/reaping).
- **Finding:** `deadlineElapsedRealtimeMs` on a request is a one-shot deadline. A root terminal session is open-ended; if the deadline binds the session, terminals die at deadline; if it binds only setup, "deadline" in the protocol is ambiguous and validation tests ("expired deadline", plan Task 2) can't pin behavior. Idle-kill vs absolute-kill is also unseparated.
- **Mitigation requirement:** Split the deadline into `dispatchDeadline` (per call) and session `idleTimeout`/`maxLifetime` (per owned task), and state cancellation behavior when each fires.

### M8. The most security-critical dependency in the product is fetched from JitPack
- **Dimension:** Cost & trust economics (supply chain).
- **Affected:** `gradle/libs.versions.toml:32,73` (`com.github.topjohnwu.libsu:service:5.2.2`), `settings.gradle.kts:23-25`, `app/build.gradle.kts:208`.
- **Finding:** JitPack builds artifacts on demand from source; the artifact backing the root-privileged bootstrap is not reproducible-pinned and is not covered by any of the integrity machinery the product itself mandates for far less critical payloads (`design_draft.md:110-118`: signed manifests, pinned digests, no same-source hash trust). The trust model of Stage 4 implicitly admits JitPack-grade provenance is insufficient.
- **Mitigation requirement:** Pin the resolved AAR by SHA-256 (Gradle dependency verification / `expected checksums`), or vendor the small `service` module source under the project's own license audit. Record the chosen provenance policy in `docs/XIAOLE_ARCHITECTURE.md` alongside the component-trust section.

### M9. Identity verifier has no trust anchor and the request DTO carries identity as spoofable fields
- **Dimension:** Unmitigated risk (identity).
- **Affected:** `RootWorkerIdentityVerifier.kt` (compares `trusted` vs `peer`; intersection of signer SHA-256 sets); `RootWorkerContract.kt:51-52` (`RootWorkerRequest.ownerUid`, `androidUserId` as payload fields); `RootWorkerTaskRegistry.kt` keys built from caller-supplied `ownerUid`/`androidUserId` parameters.
- **Finding:** (a) The verifier is a pure comparator — nothing says who produces `RootWorkerTrustedIdentity`. The worker must independently derive the expected signer; deriving it "from the app it loaded" is circular unless the loaded APK's own signing cert is measured at bootstrap. (b) `signingCertificateSha256` set-intersection accepts any currently-installed signer; the design requires rotation **history** checks (`design_draft.md:98`). (c) Putting `ownerUid`/`androidUserId` in the request and registry keys invites trusting payload over `Binder.getCallingUid()`; if any admission path uses the fields, the per-call verification is decorative. The resumed work ("wiring the identity verifier to PackageManager") acknowledges (a) but not (b)/(c).
- **Mitigation requirement:** Registry admission keys derive exclusively from `Binder.getCallingUid()`/`UserHandle`, never from request fields (mark fields informational or delete them); pin the expected signer set from the worker's own loaded APK digest at bootstrap and define rotation-history verification; add tests that a request whose declared `ownerUid` mismatches the binder caller is rejected.

---

## MINOR

### N1. The case-insensitive `eta` residual scan will drown in false positives
- **Dimension:** Cost (Stage 1 exit criterion usability).
- **Affected:** Concept §Stage 1 ("case-insensitive residual scan for old names 'eta'/'mangi'"); `design_draft.md:182`.
- **Finding:** "eta" is a substring of "metadata", "beta", "veta"-style identifiers — `metadata` alone will match everywhere in this Android/Kotlin codebase. As specified, the scan cannot reach a clean state and the "residual scan green" gate is unachievable or gets hand-waived.
- **Mitigation requirement:** Token/word-boundary matching (`\beta\b` style on identifiers and paths) plus a checked-in allowlist (license files per `design_draft.md:182`, `metadata`, upstream attributions), with the allowlist itself reviewed.

### N2. The architecture test is a lint, not a boundary — scope its claim
- **Dimension:** Unmitigated risk (overstated control).
- **Affected:** Concept §Stage 3 ("architecture tests forbid direct privileged launches outside the gateway"); plan Task 7 Step 1.
- **Finding:** A source scan for `ProcessBuilder("su"…)` misses `Runtime.exec`, string-built commands, `sh -c` indirection, reflection. It is valuable regression protection but cannot enforce "the only path".
- **Mitigation requirement:** Describe it as a guardrail in docs; combine with runtime instrumentation assertion (in debug builds) that privileged process launches originate from `RootExecutionGateway`, so the claim matches the mechanism.

### N3. Binder-object-in-broadcast handoff has unlisted verification needs
- **Dimension:** Faulty assumption (minor, verification gap).
- **Affected:** Concept §proposed fix (broadcast + `Bundle.putBinder`).
- **Finding:** Handle translation through an AMS-relayed broadcast does work, but relayed binder extras have edge cases: queued/ordered re-delivery, extras persistence in AMS, `DeathRecipient` semantics across the relay, and behavior under process death between broadcast send and receipt. None appear in the verification checklist.
- **Mitigation requirement:** Add checklist items: duplicate/out-of-order handoff delivery, app death between send and receive, and "worker registers but app never receives" timeout path.

### N4. "Unobtainable permission `BROADCAST_PACKAGE_REMOVED`" is a claim that needs per-API-level evidence
- **Dimension:** Faulty assumption.
- **Affected:** Concept §proposed fix.
- **Finding:** Its protection level and grantability vary across API levels and OEM builds; `RECEIVER_NOT_EXPORTED` is the actual control. If the permission turns out grantable to a privileged app on some build, the guard silently weakens.
- **Mitigation requirement:** Record it as defense-in-depth only; verify protection level on the API 34–37 matrix; never treat it as the primary exclusion.

### N5. Plan's state enum has drifted from the contract and the design
- **Dimension:** Documentation drift.
- **Affected:** `2026-12-04-root-worker.md:81` (`RootWorkerTaskState`: no `CANCEL_REQUESTED`, no `OUTCOME_UNKNOWN`) vs `RootWorkerContract.kt:37-46` (has both) vs `design_draft.md:102` (has `CANCEL_REQUESTED` + `RECONNECTING` app projection).
- **Finding:** Executing the plan literally would delete two states the design mandates.
- **Mitigation requirement:** Re-sync the plan's Task 2 interface text with the implemented enum and add `RECONNECTING` (app-side projection) to the status vocabulary doc.

### N6. Test-infrastructure split silently shrinks this cycle's verification
- **Dimension:** Cost / verification honesty.
- **Affected:** Resumed work ("moving transport tests to Robolectric"); plan Task 3 Step 4 and Task 8 (instrumentation on Android 14+ device).
- **Finding:** Binder-enforced UID/signature boundaries cannot be exercised in Robolectric; the cycle excludes real-device certification. So the identity-critical acceptance items of Task 3/8 cannot pass this cycle — consistent with the stated policy only if explicitly recorded.
- **Mitigation requirement:** Maintain the "unverified items" register with the exact deferred plan steps (Task 3 Step 4, Task 8 Steps 2–4) named, so "stage 3 complete" cannot be claimed over them.

---

## QUESTIONS

### Q1. What is the worker's memory and idle budget? (Dimension: resource cost)
A daemon-mode `app_process` JVM loading the app package context is not cheap on low-RAM devices, and "idle exit via `stopSelf()`" has no stated timeout value. If the timeout is long, this cycle's architecture re-introduces a permanent root resident process the design explicitly rejected ("不要求开机常驻", `design_draft.md:202`); if short, reconnect bursts re-pay startup cost (reflection bootstrap, package context creation) on every dashboard refresh. Propose a default idle timeout, a measured RSS ceiling from a debug build, and a rule that health polling never keeps the daemon alive.

### Q2. Multi-user daemon reuse: is it actually needed this cycle?
"Reused across Android users of the same package" (`concept` daemon bullet) buys little for a first release but adds the `(androidUserId, uid, signing identity)` namespace and cross-user identity edge cases to every test. Consider per-user workers with a plain `(sourceType, sourceTaskId)` key unless a concrete work-profile requirement exists.

### Q3. Where is the `generation`/`workerInstanceId` in the Stage 2 projection contract?
The Stage 2 projection stores only `(sourceType, sourceTaskId)`; `design_draft.md:102` requires stale-response rejection via `workerTaskId`/`generation`/`workerInstanceId`. Confirm these are resolved at query time against the worker (not persisted in the projection), or the projection silently loses the misassociation protection the design mandates.

---

## Cost / quota summary (BRAINSTORM economics)

- **LLM token budgets, cloud QPS, storage:** unaffected this cycle — no chat/BYOK/registry changes, task history reuses existing persistence. No quota ceilings to set.
- **Real costs:** (1) engineering scope per M5 — the dominant cost; (2) persistent root-process RAM (Q1); (3) build/test wall-time growth from rename churn plus Robolectric/lint/arch-test surface; (4) supply-chain provenance work (M8).
- **Recommendation to orchestrator:** carry B1/B2 as explicit Concept-Brief blockers (evidence table + design amendment before Stage 3 task 3), M1/M3/M4 as mandatory semantics sections in the PRD (reconnect mapping, revocation lease, stale-daemon kill), and demote the mass call-site migration behind a gated vertical slice.

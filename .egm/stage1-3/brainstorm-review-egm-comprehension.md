# Goldfish 头脑风暴评审报告 — egm-comprehension（理解与可用性）

* **Persona:** agents/comprehension.md（egm-comprehension）
* **Mode:** BRAINSTORM
* **Date:** 2026-12-04
* **报告原文如下（由 Goldfish 评审员产出，未改动）**

---

**BRAINSTORM review — lens: egm-comprehension (naive reader: UX, developer ergonomics, cognitive friction).** Reviewed from primary sources only: `design_draft.md`, `docs/superpowers/plans/2026-12-04-root-worker.md`, `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/`, `agent/device/`. The libsu bootstrap fix itself is coherent with the code that exists; every finding below is about the concept as a *specification that a fresh implementer must act on*. The recurring failure mode: the concept fixes the contradiction in prose but leaves the project's executable specs (approved design text, implementation plan, contract code) speaking three different dialects about the same interfaces.

---

## Blockers

### B1. The "fix" does not include fixing the documents; the cycle ships an implementation that contradicts its own approved design and plan
- **Severity:** Blocker
- **Dimension:** Comprehension / Spec Clarity (single source of truth)
- **Affected scope:** Concept §"Design contradiction being fixed" / scope boundaries; `design_draft.md:98` and `design_draft.md:201`; `docs/superpowers/plans/2026-12-04-root-worker.md` Task 3 Step 2 (lines 112–114) and Global Constraint (line 17).
- **Friction & rationale:** The concept correctly identifies that `design_draft.md:98`/`:201` ("通过本地 socket/继承 FD 完成一次性握手并交换 Binder", "握手 secret 通过继承 FD/stdin 传递") is not implementable, yet neither the stage 1–3 deliverables, the scope boundaries, nor the interrupted-work list contain an item "amend `design_draft.md` §独立 Root worker 与 Binder and revise the plan." Meanwhile the plan — which declares itself the execution driver (`REQUIRED SUB-SKILL: executing-plans`, line 3) — still instructs implementers to write tests for a secret the fix deletes ("Assert the handshake secret is absent from argv, environment…", lines 112–114) and to spec "bootstrap secrets never enter argv…" (line 17). A fresh implementer who reads the approved design first will build the impossible path or waste a cycle reconciling prose; one who reads the plan first will pin tests to deleted behavior.
- **Ergonomic requirement:** Make doc reconciliation the first, explicit deliverable of the cycle: rewrite `design_draft.md:98`/`:201` to the libsu-bounded bootstrap (library owns bootstrap; we own launch policy, identity re-verification, registry, fail-closed gateway), and update plan Task 2/3/4 in the same pass (see B2/M4). One document set, one truth.

### B2. The state machine has states nobody can observe: memory-only registry vs `INTERRUPTED`/`OUTCOME_UNKNOWN` is underivable
- **Severity:** Blocker
- **Dimension:** Developer Ergonomics — contract semantics
- **Affected scope:** Concept §Stage 3 bullets ("task registry lives in worker memory only"; "worker process death marks unfinished tasks INTERRUPTED"; "lost acknowledgements yield OUTCOME_UNKNOWN"); `RootWorkerTaskRegistry.kt:6` (doc comment), `RootWorkerTaskRegistry.kt:117–131` (`onWorkerRestart`), `RootWorkerContract.kt:46` (`OUTCOME_UNKNOWN`).
- **Friction & rationale:** From the four stated rules a reader cannot derive the observation protocol. If the registry is worker-memory-only, worker death erases the record: a later `query` returns null, which is indistinguishable across "never accepted", "wrong key", "worker restarted with empty state" — yet the concept requires the app to surface `INTERRUPTED` (and separately `OUTCOME_UNKNOWN` for lost ACKs). The code confirms the gap rather than closing it: `onWorkerRestart()` only makes sense if records survive a restart (with in-memory storage it is a no-op — its own comment admits "Durable metadata storage is added with the worker process lifecycle"), and nothing in the registry ever transitions anything to `OUTCOME_UNKNOWN`; it exists only as an enum constant. A fresh implementer of `RootWorkerClient` must invent the missing rule and each implementer will invent a different one.
- **Ergonomic requirement:** Specify the observation protocol in the contract: e.g. the app mirrors active tasks keyed by `(sourceType, sourceTaskId)` holding `workerInstanceId` + `generation`; `query → null` with a changed `workerInstanceId` ⇒ `INTERRUPTED`; submit-ACK lost + inconclusive query ⇒ `OUTCOME_UNKNOWN`; same-instance null ⇒ never-accepted. Include a transition table (from-state, to-state, cause, who records it, what the user sees) covering all nine states.

---

## Majors

### M1. The task identity key has at least three competing definitions
- **Severity:** Major
- **Dimension:** Developer Ergonomics — API contract
- **Affected scope:** Concept §Stage 3 ("keyed by (sourceType, sourceTaskId)" vs "namespaces by (androidUserId, uid, signing identity)"); `design_draft.md:102` ("全局键为 `(sourceType, sourceTaskId)`" … "重连后按四元标识查询" — the four-part identity is never enumerated); `RootWorkerTaskRegistry.kt:152–157` (`TaskKey(ownerUid, androidUserId, sourceType, sourceTaskId)`, no signing identity); plan Task 2/4 (`query(taskId)`, `RootWorkerRequest(..., taskId, ...)`, lines 79–82, 128–130).
- **Friction & rationale:** Everything user-visible routes through this key (Workbench `TaskDetail(sourceType, sourceTaskId)`, reconnect queries, dedup) and the concept itself lists "task keys including sourceType" as still-to-do. Whether signing-certificate rotation partitions tasks, and whether `ownerUid` adds anything beyond `androidUserId` (Android UIDs already encode the user), is unspecified — those choices change dedup and reconnect behavior.
- **Ergonomic requirement:** Pin one canonical key (fields, semantics per field, rotation policy) in `RootWorkerContract`, and mirror it verbatim in the plan DTOs and the `TaskDetail` route.

### M2. `sourceType` has no closed set of values
- **Severity:** Major
- **Dimension:** Comprehension — undefined vocabulary
- **Affected scope:** Concept §Stage 2 ("one unified read-only task projection (sourceType + sourceTaskId only)"); `RootWorkerContract.kt:14` (format-only regex `[a-z][a-z0-9_]{0,31}`); `design_draft.md:187` (task families named only in prose: "Runtime、终端、安装和分析").
- **Friction & rationale:** The projection, the detail route, the worker key, and cancellation semantics all dispatch on `sourceType`, but no document lists the canonical strings. A fresh reader implementing the Workbench cannot know whether terminal sessions, detached tasks, scheduled tasks, and installers are four types or two.
- **Ergonomic requirement:** A source-type registry in the contract: stable ID, owning subsystem, lifecycle/cancel semantics, and which types are root-backed. Closed set, versioned with the protocol.

### M3. Reason codes are scattered string literals with no user-facing mapping — the promised "修复入口" has nothing to render
- **Severity:** Major
- **Dimension:** UX & Developer Ergonomics — actionable errors
- **Affected scope:** `RootWorkerContract.kt:11–21` (`WORKER_*`), `RootWorkerTransport.kt:60`, `RootWorkerIdentityVerifier.kt:26–31` (`ROOT_WORKER_CALLER_*`), `RootWorkerTaskRegistry.kt` (`TASK_*`, `WORKER_RESTART_INTERRUPTED`), `RootWorkerStatus.kt:22–34` (`ROOT_WORKER_*`), `design_draft.md:104` (`ROOT_WORKER_UNAVAILABLE`, `ROOT_ACCESS_LOST`).
- **Friction & rationale:** The product promise (CUJ 2: "失败不静默降级…给出明确结果"; design `:104` "提供修复入口") requires each failure to render as a comprehensible message with a next step. Today the codes are ad-hoc literals across five files with two naming prefixes and no glossary; some are internal-validation codes (`WORKER_MAGIC_INVALID`) that should never reach a user, others are the entire UX of fail-closed. Nothing defines which code maps to which repair action (re-grant root? restart worker? update app?).
- **Ergonomic requirement:** One reason-code table owned by the contract: code, meaning, detection point, audience (user/log/audit), user-visible message, next-step action, retry-permitted flag. Tests assert against the table, not ad-hoc strings.

### M4. The implementation plan is stale in exactly the places the concept changed
- **Severity:** Major
- **Dimension:** Developer Ergonomics — executable spec drift
- **Affected scope:** Plan Task 2 Interfaces (lines 79–82): `RootWorkerRequest(..., taskId, ...)` with no `sourceType`/identity fields; states list (line 81) has 7 states, missing `CANCEL_REQUESTED` and `OUTCOME_UNKNOWN` vs the concept's 9; Task 3 Step 2 (lines 112–114) tests the deleted handshake secret.
- **Friction & rationale:** The plan is the step-by-step driver with TDD gates ("run focused tests and confirm expected failures"). Followed literally, it produces tests pinning a single-`taskId` API and secret-handling behavior the fix removed, then the concept's interrupted-work list has to re-fix them. Two specs for one interface is the highest-overhead state for an implementer.
- **Ergonomic requirement:** Regenerate or patch the plan from the concept before execution begins; the diff (DTO fields, nine-state list, secret tests → nonce/identity tests) should be explicit in the cycle's first deliverable (ties to B1).

### M5. The identity verifier's trust anchor is unspecified — the DTO invites the wrong wiring
- **Severity:** Major
- **Dimension:** Developer Ergonomics — security-critical API shape
- **Affected scope:** Concept §Stage 3 ("per-call caller identity re-verification (Binder.getCallingUid, Android user ID, signing certificate chain)"); `RootWorkerIdentityVerifier.kt:20–34` (pure comparison of caller-supplied `trusted`/`peer` sets, intersection semantics); `RootWorkerRequest.ownerUid/androidUserId` (`RootWorkerContract.kt:53–54`) duplicated from Binder identity.
- **Friction & rationale:** The concept says verification happens but never says *who vouches for the trusted signing set*. The existing verifier accepts two value objects and compares them; nothing constrains `trusted` to come from the worker's own `PackageManager` lookup rather than from the client over the wire. A fresh implementer given only this concept can wire it client-side and every "verification" passes trivially. Carrying `ownerUid`/`androidUserId` in the request payload (already cross-checked in `RootWorkerTransport.kt:63–67`) doubles the identity surface for no stated benefit.
- **Ergonomic requirement:** State explicitly: the trusted tuple is captured worker-side from package info resolved from `Binder.getCallingUid()` at first contact and never accepted from the peer; request identity fields are advisory asserts. Consider removing them from the DTO or documenting them as test-only.

---

## Minor

### M6. Stage 1's case-insensitive "eta"/"mangi" residual scan is specified so loosely it cannot be run as acceptance
- **Severity:** Minor (Nit)
- **Dimension:** Developer Ergonomics — runnable acceptance criteria
- **Affected scope:** Concept §Stage 1 ("a case-insensitive residual scan for old names"); `design_draft.md:182` ("大小写不敏感的 `eta`/`mangi` 残留扫描；许可证中的上游名称除外").
- **Friction & rationale:** A case-insensitive substring scan for "eta" matches every `metadata` (`app/src/main/kotlin/ai/xiaole/app/agent/device/ScreenObservationMetadata.kt`, and ~10 more Kotlin files contain the word), plus `beta`, `vendetta`, etc. No match semantics (word-boundary? identifier-aware? binary files? allowlist format) are given, so the check produces either hundreds of false positives or an unreviewable hand-tuned allowlist — and "licenses excepted" is the only stated exemption.
- **Ergonomic requirement:** Define the scan as a scriptable check: match semantics, file-type scope, allowlist rules (upstream attribution strings, third-party notices), and the expected zero-hit criterion.

### M7. Bundle-inside-AIDL double marshalling is unexplained; the AIDL build path is unverified
- **Severity:** Minor (Nit)
- **Dimension:** Developer Ergonomics — transport API design
- **Affected scope:** Plan Tech Stack + Task 3 ("Android AIDL `Bundle` transport", `IRootWorker.aidl`); `RootWorkerTransport.kt:23–62` (hand-encoded Bundle keys, silent defaults like `getInt(KEY_PROTOCOL, -1)`); `app/build.gradle.kts:91–94` (`buildFeatures` enables only `buildConfig` and `compose`).
- **Friction & rationale:** The plan mandates both a typed AIDL interface and a hand-rolled Bundle envelope inside it — two marshalling layers, with the Bundle layer discarding type safety and hiding missing fields behind defaults. Neither document says why (version tolerance? transport reuse?) or why "magic" is needed over a Binder channel that already has an interface token. Additionally, whether AIDL compilation works without `buildFeatures.aidl` under the current AGP is unverified; if it doesn't, the plan's file map breaks late.
- **Ergonomic requirement:** Decide one transport (typed AIDL parcels, or Bundle envelope with a stated rationale), document it in the contract, and confirm the AIDL build feature in the same task that creates `IRootWorker.aidl` — or drop AIDL and hand-write the interface the way libsu does.

### M8. Result bounds contradict the design's "large results not inlined" rule
- **Severity:** Minor (Nit)
- **Dimension:** Developer Ergonomics — bounded contracts
- **Affected scope:** Concept §Stage 3 ("bounded results"); `RootWorkerContract.kt:6–7, 77–80` (`MAX_RESULT_BYTES = 256 * 1024` per stream, inlined `ByteArray`s, `require` in `init`); `design_draft.md:106` ("Binder 大结果不内联，沿用现有文件描述符/流式数据方式").
- **Friction & rationale:** A result can carry 512 KiB of inline bytes, close to the per-transaction Binder budget, and the registry copies results on every state change (`RootWorkerTaskRegistry.kt` `copy`) — but the design says large results go over FDs/streams. Which operations use which path, and what "truncated" means for the Workbench display, is undefined.
- **Ergonomic requirement:** State per-operation-class the result channel (inline vs FD/stream), the truncation rule (which stream survives, how truncation is shown), and keep the inlined bound well under the Binder transaction limit.

---

## Questions

### Q1. "Android 17 + BakaSU" is never defined or linked anywhere in the project
- **Severity:** Question
- **Dimension:** Comprehension — undefined vocabulary
- **Evidence:** `design_draft.md:38, 128, 160, 264, 271` and the concept treat BakaSU as a root manager alongside Magisk/KernelSU/APatch; `grep -ri bakasu docs/` returns zero hits. A fresh reader cannot know what it is or why it is the P0 certification matrix item.
- **Requirement:** One-line definition plus link at first use in the design (e.g. "BakaSU — <root manager, repo/URL>").

### Q2. What does cancelling a terminal session actually kill?
- **Severity:** Question
- **Dimension:** UX — cancellation blast radius
- **Evidence:** Concept §Stage 3 ("cancellation by task ID terminating the owned process group"); `RootWorkerContract.kt:29–35` has separate `TERMINAL_SESSION_CANCEL` and `TASK_CANCEL` ops, but the concept treats cancellation as one mechanism. Terminating the process group of a user's root shell kills everything the user started inside it — the "停止入口" UX differs sharply between a bounded command and an interactive session.
- **Requirement:** Per-`sourceType` cancellation semantics in the contract (what is terminated, what survives, what the user is warned about).

### Q3. Where do root task results live for Workbench history once the worker's memory-only registry is gone?
- **Severity:** Question
- **Dimension:** Comprehension — data ownership
- **Evidence:** Concept §Stage 2 ("no second copy of executable state") + §Stage 3 ("registry lives in worker memory only"); `design_draft.md:193` says history comes from "已有持久化结果" held by Runtime/terminal/installer supervisors — subsystems that don't yet exist for worker-owned root tasks. After idle `stopSelf()`, is a completed root task's result reachable at all?
- **Requirement:** Name the durable results store per sourceType; if none, state that Workbench history for root tasks is session-scoped in this cycle.

### Q4. How is mid-task root revocation detected, and what state results?
- **Severity:** Question
- **Dimension:** UX — failure semantics
- **Evidence:** Concept §Stage 3 ("root revocation mid-task terminates the task") vs `design_draft.md:104` ("以 `ROOT_ACCESS_LOST` 终止或进入结果未知") — the two documents already disagree on the outcome. No detection mechanism (poll cadence? failed call?) is specified.
- **Requirement:** Pin detection method and the state mapping per phase (before accept / running / write in flight), including the `ROOT_ACCESS_LOST` → state-table row.

### Q5. What is `generation` scoped to?
- **Severity:** Question
- **Dimension:** Comprehension — contract vocabulary
- **Evidence:** `design_draft.md:102` ("单调 `generation`… 防止…旧响应误配"); `RootWorkerTaskRegistry.kt:11,40` uses a registry-global counter assigned at acceptance. Per-task sequence? Per-worker-instance? Monotonic across worker restarts? What makes a response "stale" is the entire purpose of the field and it is unstated.
- **Requirement:** Define generation scope, monotonicity domain, and the exact staleness check at the client.

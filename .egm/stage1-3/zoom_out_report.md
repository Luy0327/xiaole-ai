# Stage 5（初始 Zoom Out 评审）报告

* **Target:** `.egm/stage1-3/design_draft.md`（全文）
* **Standard:** `resources/document_standards/zoom-out-standard.md`
* **Date:** 2026-12-04
* **评审员:** egm-zoom-out（下录）、egm-inventive-catalyst（随后附录）

---

# Part 1 — egm-zoom-out（原文未改动）

# EGM Goldfish Review — egm-zoom-out (REVIEW / Document Audit)

**Target:** `.egm/stage1-3/design_draft.md` (lines 1–336)
**Rubric:** `resources/document_standards/zoom-out-standard.md`
**Baseline read:** `.egm/xiaole-ai/design_draft.md` (approved parent), `docs/superpowers/plans/2026-12-04-root-worker.md`, repo at `/data/user/0/ai.antigem/files/home/xiaole-ai` (read-only)

---

## Verdict

**Fails as drafted.** Context sufficiency passes (§0 of the standard) and the core architectural fix is sound, but the document's own first deliverable — the "single source of truth" write-back — is incomplete in a way that leaves live contradictions in the approved parent design, and the task-lifecycle semantics it claims to close still contain two unsound rules. The architecture sections (§0–§4 of the Technical Plan) are at the right altitude; the Detailed Implementation Plan (lines 236–324) drops altitude and re-creates the exact multi-document divergence problem the amendment exists to eliminate.

**Corroborated facts** (checked against the repo, for grounding — not praise): parent line refs `:98/:150/:201/:219` are accurate; `AGP 9.5.2` and `libsu 5.2.2` match `gradle/libs.versions.toml:3,32`; `versionCode 2026112501` / `versionName "4.0.0"` match `app/build.gradle.kts:46-47`; `XiaoleDatabase` `version = 31` and backup `FORMAT = "xiaole-backup"` are real (`data/db/XiaoleDatabase.kt:31`, `XiaoleBackupRepository.kt:56`); all named residual identifiers exist at the cited files (`AgentOverlayVisibilityPolicy.kt:38,47`, `AgentRuntimeService.kt:980,995,1185`, `AgentRuntimeRunExecutor.kt:112`, `EntrySurfaceGuard.kt:123,130`, `strings.xml:296/287/275`, `AgentOverlayContent.kt:511`); call-site refs `RootAccess:159`, `VirtualDisplayController` six construction points (:224/:289/:460/:502/:771/:797), `AgentFileReferenceGateway:29,48`, `AgentAppRoot:744`, `DmpQueryTransport:38-40`, `ShellProcessSupervisor:91,481` all check out; the five `agent/rootworker/` files exist, so the "Modify" tags are honest. The core technical claim (Binder handles only materialize inside a Binder transaction; SCM_RIGHTS passes FDs only) is correct, and Alternative A's rejection is justified.

---

## Findings

### Blocker

**B1 — The "single source of truth" write-back omits clauses this same document redefines.**
*Affected scope:* Goals line 28; 废止清单 lines 105–113; WP0 item 1 (line 244); vs. Technical Plan §2 (lines 132, 143–146, 154) and parent design `:102/:104/:200`.
*Rationale:* The 废止清单 and Goal 1 list only `:98/:150/:201/:219`. But this document also: (a) redefines the task key from the parent's "任务的全局键为 `(sourceType, sourceTaskId)`" (`:102`) to a four-part key `(ownerUid, androidUserId, sourceType, sourceTaskId)` (line 132); (b) splits the parent's "worker 进程死亡后其未完成任务统一为 `INTERRUPTED`" (`:102`) into `INTERRUPTED`/`OUTCOME_UNKNOWN` by idempotency class (lines 143–144); (c) explicitly amends the parent's revocation wording — "设计 `:104` 的'撤权终止任务'改为'请求终止并如实上报'" (line 154) — yet `:104` is not in the 废止清单 or WP0 item 1; (d) replaces the parent's `RootWorkerProcess` component (`:200`) with `RootWorkerRootService` + `RootWorkerSupervisor` (items 30/35, lines 282/287) without listing `:200`. Executing WP0 exactly as written leaves the parent "approved" document contradicting the amendment on task keys, terminal-state attribution, and revocation semantics — i.e. the amendment fixes Problem #2 ("三套文档三种口径") by producing a fourth partial account. Since Goal 1 / WP0 is declared the *first deliverable* and the root problem of this document, this is a scope-completeness failure at the root-problem level (standard §1). Fix: extend the 废止清单 rows (and Goal 1 / WP0 item 1) to `:102/:104/:200`, or state explicitly which parent clauses remain authoritative despite §2 redefinitions.

### Major

**M1 — `OUTCOME_UNKNOWN` has two contradictory producers.**
*Affected scope:* state table lines 143–144 vs. §2 line 154.
*Rationale:* The nine-state table marks `INTERRUPTED` and `OUTCOME_UNKNOWN` as "**App 对账派生**" (derived by App-side reconciliation only). Line 154's revocation fallback (c) says the worker "无法确认时如实报 `OUTCOME_UNKNOWN`" — the worker producing that state. Producer attribution for terminal states is precisely the gap Problem #3 says this document closes ("任务终态的判定归属"). One table must own it: e.g. the worker reports a distinct non-terminal reason (`CANCEL_UNCONFIRMED`) and the App derives `OUTCOME_UNKNOWN`, or the table gains a second producer. As written, two implementers will diverge again.

**M2 — Registry eviction breaks the reconnection classification rules.**
*Affected scope:* line 152 (bounded registry, LRU/TTL, `TASK_EVICTED`) vs. line 146 (reconciliation: "`query → null` … 同实例 `null` ⇒ 从未入册（提交失败）").
*Rationale:* A task evicted by LU/TTL *within the same worker instance* — or whose spool result was TTL-cleaned before delivery — queries `null`, and the stated rule misclassifies it as "never registered (submission failed)" (or, across restarts, as `INTERRUPTED`/`OUTCOME_UNKNOWN`). The `TASK_EVICTED` reason code has no specified query-visible path. This is a fresh instance of the exact "注册表随进程消失，无人能标记任何状态" defect the amendment diagnoses (line 22). Fix: require `query` to return an eviction tombstone (distinct from `null`) for evicted-but-known keys, or drop eviction of non-terminal entries.

**M3 — Reinvented FD/Bulk-result transport; existing module not referenced.**
*Affected scope:* §1 line 124 (Bundle envelope), item 34 `RootWorkerResultSpool.kt` (line 286); codebase `app/src/main/kotlin/ai/xiaole/app/agent/runtime/ipc/AgentWireText.kt` and `AgentRuntimeWire.kt`.
*Rationale:* The codebase already implements "structured fields via `Bundle`, bulk bytes via `ParcelFileDescriptor`, avoid the Binder transaction buffer" — including FD dup/close/`AutoCloseInputStream` discipline (`AgentWireText.kt:29-84`, `AgentRuntimeWire.kt:40` explicitly documents this convention). The amendment builds a second, parallel FD-handoff stack without naming the existing one. Per standard §4 (codebase reuse / pattern consistency), either adapt/reuse that transport layer or state why the cross-UID root boundary forces a separate implementation. Relatedly, `AgentRuntimeWire.kt:40` records an explicit project convention "不引入 AIDL" which the amendment silently overrides with typed AIDL (item 29); the divergence is defensible (kernel identity boundary) but must be stated as a deliberate pattern decision, not left for implementers to trip over.

**M4 — `RootTaskSubmissionLedger` may duplicate existing task-ownership/checkpoint persistence.**
*Affected scope:* item 24 (line 273), Goal 3 (line 30), §5 line 172; codebase `agent/runtime/archive/AgentRunCheckpointStore.kt`, `AgentRuntimeResultStore.kt`, parent `:193` `RuntimeRunRegistry`.
*Rationale:* The repo already has crash-safe in-flight run records (`replaceInFlightRun`, `appendInFlightEvent`) and per-owner result ownership (`ownedResult(runId, owner)`, `pendingResultHeaders`) used for restart recovery, and `RuntimeRunRegistry` is the designated active-task source for the workbench. The amendment adds a third task-journal concept (ledger) alongside `DeviceTaskProjection` and `RuntimeRunRegistry`, with "复用现有 DataStore 惯例" covering only storage *style*. Before building item 24, the document must show the single data flow (who records what, and that no second state source emerges — the doc's own rule at Goal 3/§5) or justify the split by task families.

**M5 — Altitude drop and fourth source of per-file truth.**
*Affected scope:* Detailed Implementation Plan lines 236–324 (63 numbered items with file paths and line numbers), esp. WP4 header line 294 vs. items 41–47.
*Rationale:* The amendment's job is architectural correction plus stage exit criteria; per-file/line detail is the execution driver's job (`docs/superpowers/plans/2026-12-04-root-worker.md`, which WP0 itself edits). Keeping a second hardcoded file/line inventory (":980/:995/:1185", ":224/:289/:460/:502/:771/:797"…) beside the plan's File Maps is exactly the "three documents, three accounts" failure mode, and line 294 contradicts items 41–47 by admitting "权威清单以 grep 落地". Line-number pins rot on every edit (one is already stale — see N2). Keep the decision/interface content and exit criteria in the design; keep the file lists only in the plan, generated by the grep step.

**M6 — Plan-side revision list is also incomplete.**
*Affected scope:* 废止清单 row for the plan (line 113), WP0 item 2 (line 245); plan lines 17, 99, 129, 137.
*Rationale:* "删除握手 secret 及其传递条款" requires touching more than Task 3 Step 2: the plan's Global Constraints line 17 ("bootstrap secrets never enter argv, environment, logs or disk") and Task 3 File Map line 99 ("Create `RootWorkerProcess.kt` and the private Service/Binder implementation… Modify `AndroidManifest.xml`") still assert the deleted mechanism and a component the amendment replaces; Task 4's interface lists `onWorkerRestart(): Unit` (line 129) which item 17 deletes as dead code; Task 4 Step 2's "unfinished tasks become `INTERRUPTED`" (line 137) predates the `INTERRUPTED`/`OUTCOME_UNKNOWN` split. WP0 item 2's enumeration ("Task 1–4 接口块…Task 3 Step 2…File Map…验收") misses these. Same defect class as B1, on the second document.

### Minor

**N1 — Boundary rule contradicted by its own text.** Line 74 states libsu internals are "作为实现事实记录，**不写成项目需求**", then the design records them at length (lines 74, 118, 126, 128). Since `docs/XIAOLE_ARCHITECTURE.md` is already planned (item 3) as the home for "libsu 边界与内部假设", move the mechanism catalogue there and keep the design at the library-boundary statement plus the trust-chain requirements.

**N2 — Stale line pin.** Item 42 (line 297) cites `DetachedTaskSupervisor.kt:399/:490` as "两处 `su` 启动"; `:399` is the `ProcessBuilder("sh", …)` non-root branch (the `su` start is `:490`). A hardcoded citation that is already wrong in a document dated today is evidence for M5.

**N3 — §4 observability implies a protocol operation that the interface list does not declare.** Line 166 requires the worker's bounded memory ring to be "经协议可取", but item 29's `IRootWorker.aidl` surface (line 281) lists only `execute/query/cancel/health` + session ops — no diagnostics fetch. Either add the op (and its boundedness/identity rules) or drop the fetch and keep logcat-only.

**N4 — `LibsuInternalsSmokeTest` (item 39, line 291) pins library internals by name** while line 74 declares internals out of contract. The guard is reasonable, but its coupling is a documented trade-off: a libsu refactor that legitimately removes those classes fails the suite. One sentence acknowledging this is enough.

### Questions

**Q-a — Load-bearing security assertions lack an evidence location.** The trust chain's rings 2–3 rest on claims such as "`addService` 对普通应用被 SELinux 拒绝", "`BROADCAST_PACKAGE_REMOVED`（普通应用不可获取）", and the registration name `libsu-<pkg>` (lines 118–119), recorded as "已逐条对着 5.2.2 源码核实过" (line 74) with the hidden-API evidence table deferred to "随实施产出" (line 128). Where is that verification recorded (libsu commit/URL/permission constant)? Note ring 1 ("每调用身份复核覆盖全部操作", line 117) correctly backstops ring-2/3 weakness, so this is provenance, not a design hole — but a security argument that says "verified" should point at the verification. Also cite the exact platform permission behind `BROADCAST_PACKAGE_REMOVED`.

**Q-b — Goal 2 cannot be fully delivered before Q1 closes.** Goal 2 (line 29) requires the version baseline "口径写明" while §6 (line 176) and item 13 defer the versionName sequence to Q1. Acceptable as an open question, but the exit criteria for WP1 should say which part is gated on Q1 so "验收诚实" (Goal 6) applies to the document's own goals.

**Q-c — Session lifetime end-state is unspecified.** Line 148 gives terminal sessions `idleTimeout`/`maxLifetime` (defaults "实施计划定") while `TIMED_OUT` is defined as deadline-driven and "仅执行类操作" (line 142). When a session hits `maxLifetime`, what terminal state is observed — `TIMED_OUT`, `CANCELLED`, or `SUCCEEDED`? The nine-state table is claimed "权威…逐格测试" (line 134); this cell is empty.

---

# Part 2 — egm-inventive-catalyst（原文未改动）

# REVIEW Report — egm-inventive-catalyst (Contradiction Elimination & Inventive Transforms)

**Target**: `.egm/stage1-3/design_draft.md` (full file)
**Rubric**: `zoom-out-standard.md`
**Result**: False compromises detected. 3 blockers, 3 major, 4 minor, 2 questions.

## Rubric pass (zoom-out standard)

- **§0 Context Sufficiency**: Pass. Objective, motivation, and scope are unambiguous.
- **§1 Root Problem Focus**: Partial fail. The document names doc-divergence as root problem #2 (lines 20, 28) but its fix (WP0, lines 242–246) has an incomplete edit scope, so the divergence survives the fix (Blocker 3).
- **§2 Simplicity / YAGNI**: Pass with notes. `generation` is correctly scoped (line 132), Alternative F correctly deferred (lines 210–214). But bounded-registry/spool/idle-exit were layered on without reconciling with the observation protocol (Blocker 2).
- **§3 Anti-Weeds**: Minor violations only (finding 9/10). Kernel Binder handle-translation limits are correctly treated as an immutable system bound (line 18), not a contradiction to solve — no finding there.
- **§4 Leverage Existing**: Pass. libsu delegation, `BoundedRootCommandExecutor` reuse, `PermissionHealthStore` reuse, dependency verification are all reuse-correct.

---

## BLOCKER 1 — Task final-state classification is unimplementable as specified: the ledger schema lacks the state the classification rules consume

**Severity**: Blocker
**Dimension**: Contradiction Elimination & Inventive Transforms
**Affected Scope**: Technical Plan §2 task model (lines 143–146), CUJ 2 (line 62), WP2 item 24 (lines 273–274)

**False Compromise**: The document accepts "台账只存键" (keys-only purity: `(sourceType, sourceTaskId, 提交时间, 预期 workerInstanceId)`, line 146/273) as sufficient for the reconciliation semantics it promises. It is not. The classification rule at line 146 requires, per task, (a) the operation's idempotency class ("幂等读 vs 写", decided by the operation-code registry per line 146/265) and (b) the last observed state (`ACCEPTED` vs `RUNNING`) — plus the fact *whether a state was ever observed*. None of these four items is in the ledger schema, and the ledger is only written "在提交时" (at submit time, line 146/273), never at transition time. The contradiction: **parameter X (privacy/minimality of persisted keys) versus parameter Y (post-restart classifiability of terminal outcomes)**. After an App crash + worker restart — the exact CUJ 2 scenario (line 62) — every task collapses into one bucket because the classifier cannot distinguish `INTERRUPTED` (never started / idempotent read) from `OUTCOME_UNKNOWN` (write seen `RUNNING`). CUJ 2's promised user-visible distinction is thus fictional. The worker cannot compensate: its registry is memory-only by design (line 146).

**Proposed Resolution**: Extraction ("taking out"): separate *volatile run-state* from *durable terminal facts*. Extend the ledger schema with exactly two metadata fields — `opClass` (idempotent-read / write / session, derived from the operation-code registry at submit) and `lastObservedState` (updated crash-safely on each observed transition, not only at submit). Still zero command text; the privacy invariant "绝不含命令正文" is untouched. This is metadata the design already computes and throws away.

**Secondary Liabilities**: One extra append per observed transition (write amplification, trivial at task granularity); ledger schema needs a version field and a migration rule for entries written by the old 4-field format; `opClass` must be recorded at submit time, so the operation-code registry must be consulted before enrollment.

---

## BLOCKER 2 — "Memory-only bounded registry + spool TTL + idle exit" is a false compromise against the query-based reconciliation and cancel-by-ID guarantees

**Severity**: Blocker
**Dimension**: Contradiction Elimination & Inventive Transforms
**Affected Scope**: §2 registry/result policy (line 152), NFR Performance (line 233), CUJ 1/2 (lines 56, 62), reconciliation rules (line 146)

**False Compromise**: Three accepted "inevitable" resource bounds — `LRU/TTL 淘汰` with `TASK_EVICTED` (line 152), spool `交付后删除或按 TTL 清理` (lines 152/232), and idle `stopSelf()` conditioned on "无未交付结果" (line 152) — are each individually reasonable but jointly contradict the document's own observation protocol:

1. The reconciliation table (line 146) has exactly two query outcomes: `null` and a value. It never mentions `TASK_EVICTED`, which line 152 defines as a stable reason code. Under the stated rule "同实例 `null` ⇒ 从未入册（提交失败）", an evicted terminal task (result delivered-or-TTL'd while the App was dead) is classified as *submission failed* — silently discarding a possibly successful root task. This is a correctness and safety error in a write-ownership subsystem.
2. LRU on registry entries is unbounded with respect to *liveness*: if an active entry can be evicted, CUJ 1's "任务可按 ID 停止（终止其进程组）" (line 56) and line 148's "任何时刻可取消、可查询" become unenforceable. The document never states "non-terminal entries are never evicted".
3. The idle-exit condition "无未交付结果" (line 152) prevents a UID 0 daemon from exiting whenever the App dies with a pending result — contradicting NFR line 233 ("daemon 空闲自退") and parent `:202` ("不要求开机常驻"). Letting the spool TTL delete the result restores exitability but re-creates (1).

Contradiction: **parameter X (bounded memory / no always-on root daemon) versus parameter Y (task outcome accountability)**. The document trades Y away silently in three places while promising it in CUJ 1/2.

**Proposed Resolution**:
- (a) **Segmentation / admission control**: bound *active* entries by a concurrency limit with a stable rejection code (`TASK_REJECTED_CAPACITY`); never evict non-terminal entries. LRU/TTL then applies only to terminal metadata.
- (b) **Extraction**: move terminal facts (state, exit code, reason, timestamps) to a per-task spool sidecar written at termination; the in-memory registry becomes a cache. Eviction = cache drop; the sidecar survives until spool TTL.
- (c) Add explicit reconciliation outcomes `TASK_EVICTED` and `RESULT_EXPIRED` to the line-146 decision table, distinct from `null`.
- (d) Redefine idle exit as "no active tasks and all terminal sidecars durably written" — delivery is not an exit precondition.

**Secondary Liabilities**: Sidecar read path on `TASK_QUERY` (I/O in a root daemon) and sidecar format versioning; one new rejection code plus two new reconciliation outcomes need user-facing copy and tests; spool directory becomes the durability carrier and therefore needs the same no-command-text guarantee stated for the ledger (spool *content* is output, so its TTL/permission policy must be spelled out, not left to "或").

---

## BLOCKER 3 — The "single source of truth" fix has an incomplete edit scope: contradicted clauses in the parent design and the plan are left standing

**Severity**: Blocker
**Dimension**: Contradiction Elimination & Inventive Transforms
**Affected Scope**: Goals 1 (line 28), §1 废止清单 (lines 105–113), WP0 (lines 242–246), §2 (line 154), §1 (line 128)

**False Compromise**: The document's stated root problem is "三套文档三种口径" (line 20), and its first deliverable is a "带废止清单的修订回写" (line 28). But the 废止清单 and WP0 item 1 restrict the parent-design edit to `:98/:150/:201/:219`, while the amendment body *also* amends clauses it never lists for editing:

- Parent `:102` — "worker 进程死亡后其未完成任务统一为 `INTERRUPTED`" is directly superseded by the `INTERRUPTED`/`OUTCOME_UNKNOWN` split (lines 143–144); parent `:102`'s state list lacks `TIMED_OUT`, and its "全局键为 `(sourceType, sourceTaskId)`" conflicts with the 4-part key (line 132). No 废止清单 row.
- Parent `:104` — "撤权终止任务" is revised at line 154 ("设计 `:104` …改为'请求终止并如实上报'") but `:104` is absent from the edit list at line 244.
- Parent `:200` — file list names `RootWorkerProcess`, which the WP3 work breakdown never creates (items 29–40 create `RootWorkerRootService`/`RootWorkerSupervisor`). The amendment itself drifts: line 88 and item 31 call `RootWorkerBootstrap` "唯一允许触碰 libsu 内部/隐藏 API 的类", while line 128 says internals are isolated in "`RootWorkerBootstrap`/`RootWorkerProcess`" — a class that exists in no work package.
- Plan `docs/superpowers/plans/2026-12-04-root-worker.md:17` ("bootstrap secrets never enter argv…") and `:19`/`:28` ("incomplete work becomes `INTERRUPTED`…", "queryable as `INTERRUPTED` or as the proven terminal result") keep the deleted secret and the pre-split terminal semantics; `:129` requires `onWorkerRestart(): Unit` and `:137` tests "After restart, unfinished tasks become `INTERRUPTED`" worker-side — the amendment deletes `onWorkerRestart` as dead code (item 17) and moves interruption derivation to the App (line 143). WP0 item 2's stated scope ("Task 1–4 接口块改多部键与九状态") covers none of these lines.

Contradiction: **parameter X (minimal, surgical amendment) versus parameter Y (actually eliminating document divergence)**. The compromise — surgical scope — is false because the omitted clauses are precisely the ones the amendment contradicts; an implementer following WP0 literally reproduces the three-versions disease in a new configuration.

**Proposed Resolution**: Treat the 废止清单 as an exhaustive delta, not an illustrative one. Add rows for parent `:102` (state machine, key tuple, interruption split), `:104` (revocation wording), `:200` (file names); widen WP0 item 2 to plan `:17`, `:19`, `:28`, `:129`, `:137` (and File Map `:38` "interruption recovery" if the worker no longer owns it); unify the worker class name (`RootWorkerProcess` → `RootWorkerSupervisor`/`RootWorkerRootService`) in line 128, parent `:200`, and plan `:99` in one pass. Mechanically: a checkable invariant — "every line of the parent/plan that this amendment contradicts appears in the 废止清单" — reviewable as a diff, matching the document's own "验收可执行" style (line 170).

**Secondary Liabilities**: WP0 diff grows and requires re-approval of more parent clauses (that is what the amendment mechanism is for; the cost is review surface, not code risk).

---

## MAJOR 1 — "deadline" is one parameter doing two contradictory jobs (execution kill-bound vs per-call timeout vs session lifetime)

**Severity**: Major
**Dimension**: Contradiction Elimination & Inventive Transforms
**Affected Scope**: Technical Plan §2 deadline semantics (lines 148–150)

**False Compromise**: Line 148 says deadline constrains "`FIXED_COMMAND`、终端会话建立/输入" and that at expiry "worker 杀进程组产生 `TIMED_OUT`"; the same line says terminal session lifetime is governed by `idleTimeout`/`maxLifetime` "与请求 deadline 分离". Line 150 says `TERMINAL_SESSION_INPUT/RESIZE` are channel calls that "不占注册表条目". These three clauses cannot hold together: (a) a deadline on session *input* that kills the process group would kill the long-lived session the same line promises to keep alive; (b) `TIMED_OUT` is a registry state, but input has no registry entry to record it in. Contradiction: **parameter X (deadline as hard per-task kill bound) versus parameter Y (long-lived interactive sessions)** — currently resolved by writing both promises into the same paragraph.

**Proposed Resolution**: Segmentation: split the single `deadline` into (i) a per-call operation timeout for channel calls (input/resize/query) — fails the call only, never touches the process group; (ii) a task deadline for registry execution ops — the only trigger for kill-group + `TIMED_OUT`; (iii) session `idleTimeout`/`maxLifetime` as the session's own kill bound, producing a terminal state on the session's registry entry. Update the deadline-exemption clause (line 148) to exempt all channel calls, not just QUERY/CANCEL/HEALTH.

**Secondary Liabilities**: Three timeout knobs to name, default, and test; the contract test matrix (item 16) grows by the interaction cases (input timeout racing session maxLifetime).

---

## MAJOR 2 — Terminal sessions have no declared lifecycle owner outside the registry (App-death, cancel-by-ID, projection)

**Severity**: Major
**Dimension**: Contradiction Elimination & Inventive Transforms
**Affected Scope**: §2 line 150; CUJ 1 (line 56); parent `:100/:202/:216`

**False Compromise**: Sessions are half-in, half-out of the task model: "会话建立" is a registry task (line 150), but the session's life after establishment runs outside the registry as "通道调用". Meanwhile the document (and parent `:216`) promise "所有任务…支持按 ID 取消进程组" and parent `:102` promises disconnect semantics ("断连标记受影响任务为未知/中断"). Nothing states what happens to a live root session when the Binder client dies: killed (then who records the terminal state), or surviving until `maxLifetime` (then it is an ownerless UID 0 shell visible nowhere in the workbench projection). Contradiction: **parameter X (registry is bounded and only for discrete tasks) versus parameter Y (every privileged process group is owned, cancellable, and classifiable)**.

**Proposed Resolution**: Make the session a registry task that remains `RUNNING` for the session's lifetime (input/resize stay channel calls keyed to that task), and declare one explicit death policy — recommended: `DeathRecipient` on the client triggers best-effort group kill with an honest terminal report (consistent with the line-154 revocation wording). Decide explicitly whether a session should be reattachable after App restart; if not, say so.

**Secondary Liabilities**: Long-lived registry entries (bounded by concurrent session count, acceptable under Blocker 2's admission control); the projection must distinguish "session running" from "task running" states.

---

## MAJOR 3 — Two reconciliation rules collide: ACK-lost vs same-instance-`null`

**Severity**: Major
**Dimension**: Contradiction Elimination & Inventive Transforms
**Affected Scope**: §2 observation protocol (line 146)

**False Compromise**: Line 146 states both "提交 ACK 丢失且查询无果 ⇒ `OUTCOME_UNKNOWN`" and "同实例 `null` ⇒ 从未入册（提交失败）". A lost ACK followed by a `null` query on the *same* worker instance satisfies both rules with opposite verdicts — and for a write, the wrong verdict ("提交失败") invites user resubmission of a write that may have run. Contradiction: **parameter X (conservative unknown for writes) versus parameter Y (precise failure diagnosis)**, resolved in the text by writing both rules without precedence.

**Proposed Resolution**: Decision-table precedence keyed on a durable "ACK recorded" bit (one field in the extended ledger from Blocker 1): "同实例 `null` ⇒ 提交失败" applies **only** when the ACK was durably recorded; ACK-lost ⇒ `OUTCOME_UNKNOWN` for writes, re-sendable for idempotent reads. Table the rules as an ordered, pairwise-exclusive decision list — the same "逐格测试" discipline the document already mandates for the state machine (line 134).

**Secondary Liabilities**: One more ledger bit and its crash-safety semantics; the reconciliation unit test matrix grows by the race cases.

---

## MINOR 1 — NFR's claim "不引入新决策" is false

**Affected Scope**: Non-Functional Requirements (lines 230–234)
**False Compromise**: Line 230 states the section only aggregates approved decisions. But spool delivery/TTL deletion (232–233), "健康轮询不得保活 daemon" (233), `SELF_SUPERSEDED` bounded retry (234), and libsu SHA-256 pinning (232) are new decisions absent from the approved parent. In an amendment whose whole job is revision bookkeeping, unlabeled new decisions are exactly the drift channel the document claims to close.
**Proposed Resolution**: Either drop the claim or list these items as additional amendment clauses and add them to the 废止/修订 bookkeeping (parent has no clauses to revoke for spool/TTL; they become parent *additions*).
**Secondary Liabilities**: Slightly longer WP0 diff.

## MINOR 2 — Spool lifecycle wording is non-normative

**Affected Scope**: lines 152, 232, 286 (item 34)
**False Compromise**: "交付后删除或按 TTL 清理" leaves "或" unresolved — delivery-then-delete and TTL-then-delete are different policies with different failure behavior (Blocker 2 depends on the answer). Also a typo at line 286: "交付/TT L 清理".
**Proposed Resolution**: One normative sentence: delete on delivery; TTL as the only fallback for undelivered files; name the TTL owner and default.
**Secondary Liabilities**: None beyond the chosen TTL's retention window.

## MINOR 3 — "四环缺一不可" overclaims ring 2

**Affected Scope**: §1 trust chain (lines 115–120)
**False Compromise**: Line 155 declares all four rings indispensable; line 118 immediately concedes ring 2 (root-only registration) cannot be relied on ("名字可被猜中…第 1 环必须覆盖全部操作"). A control that contributes nothing independently cannot be "缺一不可"; the honest statement is defense-in-depth with ring 1 as the sole authentication guarantee.
**Proposed Resolution**: Reword to per-ring role ("ring 2 prevents registration hijack only; ring 1 authenticates every transaction").
**Secondary Liabilities**: None.

## MINOR 4 — Line-number citations will rot inside their own change set

**Affected Scope**: WP1 items 7–9 (lines 253–255)
**False Compromise**: Citations like "约 :980/:995/:1185" and ":123/:130" refer to files that items 6/10 edit in the same work package; the identifiers at those lines are what item 6 renames. Precise-looking but self-invalidating references.
**Proposed Resolution**: Reference symbols (`etaUiInForeground` parameter sites), not line numbers, in any work package that edits the same file.
**Secondary Liabilities**: None.

---

## QUESTION 1 — Why is the audit ring retrieval acceptable when `TASK_LIST` was rejected for attack surface?

**Affected Scope**: §4 observability (line 166) vs Alternative F (lines 210–214)
Alternative F is rejected because it "新增查询攻击面（必须严格按身份限定并有界）", yet line 166 adds "worker 有界内存环经协议可取" — a protocol retrieval surface with the same profile (identity-scoped, bounded). Both are same-app-only under signature pinning, so the risk calculus appears asymmetric. If the ring retrieval is acceptable, state the criterion that distinguishes it from `TASK_LIST` (e.g., no key enumeration capability); if not, defer it to the same "后续对账兜底" shelf.

## QUESTION 2 — No falsification gate for the "已核实" libsu 5.2.2 internal-mechanism claims

**Affected Scope**: §0/§1 (lines 74, 128); Alternative D (lines 198–202)
The entire bootstrap resolution rests on factual claims about libsu internals ("逐条对着 5.2.2 源码核实过", line 74), with the evidence table deferred to implementation ("随实施产出", line 128) and the only structural fallback (Alternative D) rejected wholesale as "风险敞口反而更大". If verification at WP3 falsifies a claim (e.g., `dumpPriority`, `AppObserver` behavior on a target ROM), the plan has no declared decision gate or fallback. Suggest an explicit WP3 checkpoint: "if any listed internal assumption fails, re-open Alternative D or re-plan" — otherwise the amendment converts an unverified dependency into an unstated single point of failure.

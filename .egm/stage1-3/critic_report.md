# Stage 7（批评评审）报告

* **Target:** `.egm/stage1-3/design_draft.md`，FeatureRange = "## Detailed Implementation Plan" 之前的全部内容
* **Standard:** `feature-spec-standard.md`（egm-design、egm-structural）；egm-style 用其人格自带规范
* **Date:** 2026-12-04
* **评审员:** egm-structural（下录 Part 1）、egm-design（待附录）、egm-style（待附录）

---

# Part 1 — egm-structural（原文未改动）

# EGM Structural Review — `egm-structural`, Mode: REVIEW (Document Audit)

**Target:** `.egm/stage1-3/design_draft.md`, FeatureRange lines 1–235 (see Q-A on range boundary)
**Rubric:** `feature-spec-standard.md` (+ structural vectors: hierarchy, formatting, symmetry)
**Lenses applied:** brittle state machines, hidden coupling, unbounded resources, document/concept asymmetry vs. parent design and root-worker plan

---

## BLOCKER

### B1. The "精确修订" deprecation list is incomplete against the amendment's own semantic changes — the single-source-of-truth deliverable reproduces the contradiction it exists to fix

- **Affected scope:** 废止清单 table (lines 105–113); Goal 1 (line 28); §2 (lines 143–146, 154); line 162.
- **Discrepancy & rationale:**
  - The table amends parent `design_draft.md:98/:150/:201/:219` and plan Task 2/3/4 only. But §2's terminal-semantics split directly contradicts parent `:102` ("worker 进程死亡后其未完成任务**统一为** `INTERRUPTED`") and parent `:202` ("worker 进程死亡后未完成任务标记为 INTERRUPTED"): the amendment makes `ACCEPTED`-seen tasks `INTERRUPTED` but `RUNNING`-seen write tasks `OUTCOME_UNKNOWN` (lines 143–144, 146). Neither `:102` nor `:202` is in the revision list, and Goal 1 (line 28) enumerates only "`:98/:150/:201/:219`".
  - The task key also changes silently: line 132 makes `(ownerUid, androidUserId, sourceType, sourceTaskId)` the唯一规范, while parent `:102` states "任务的全局键为 `(sourceType, sourceTaskId)`" and shows a different state string (`ACCEPTED → RUNNING → SUCCEEDED | FAILED | CANCEL_REQUESTED → CANCELLED`, no `TIMED_OUT`/`OUTCOME_UNKNOWN`/`INTERRUPTED` as states). `:102` again unlisted.
  - Line 154 explicitly amends parent `:104` ("撤权终止任务" → "请求终止并如实上报") and line 162 says the `:209` migration-table rows are corrected "随修订一并修正" — but neither `:104` nor `:209` appears in the 废止清单 or Goal 1's write-back list.
  - The amendment's own Problem #2 is "三套文档三种口径" and Goal 1 makes the revision write-back the first deliverable. Executing the list as written leaves the parent's `:102/:202` "统一为 INTERRUPTED" and `:104` revocation wording standing next to the new authority table — the exact defect class the amendment was written to eliminate. This is a document/concept asymmetry defect in the amendment's core mechanism, not a wording nit.
  - **Required fix:** add revision rows for parent `:102` (key + state machine + INTERRUPTED/OUTCOME_UNKNOWN split), `:104` (revocation wording), `:202` (same split), `:209` (migration-table row correction), and make Goal 1's line enumeration match the table exactly.

### B2. Bounded-registry eviction breaks the reconnect classification rules: evicted write tasks are misclassified as "提交失败", inviting non-idempotent replay

- **Affected scope:** §2 observation protocol (line 146) vs. 注册表有界 (line 152); NFR line 233.
- **Discrepancy & rationale:** The reconciliation rule handles exactly one negative query outcome: "`query → null` 且 workerInstanceId 变化 ⇒ …；同实例 `null` ⇒ 从未入册（提交失败）" (line 146). But the registry is memory-only and bounded with LRU/TTL eviction and reason code `TASK_EVICTED` (line 152), and spool results are "交付后删除或按 TTL 清理". A write task that **ran** and was then evicted (or whose result TTL-expired) returns `null` on the *same* instance → classified "从未入册（提交失败）" → the caller is invited to resubmit a non-idempotent write, violating the amendment's own hard invariant "**永不重放写操作**" (lines 144, 146). `query → TASK_EVICTED` is a third outcome that must map to `OUTCOME_UNKNOWN` (write) / re-runnable (idempotent read), but the rule table does not pin it. This is a brittle state machine with a silent misclassification path — the exact failure class this amendment is supposed to close. **Required fix:** pin the classification for `TASK_EVICTED` / result-TTL-expired explicitly, and make eviction observable (e.g., retained tombstone or stable reason) rather than indistinguishable from never-registered.

---

## MAJOR

### M1. Terminal-session lifecycle is underspecified across three interacting mechanisms (deadline kill, registry membership, daemon idle-exit)

- **Affected scope:** lines 148–150, 152; NFR line 233.
- **Discrepancy & rationale:** Line 148 places "终端会话建立/输入" inside deadline-constrained execution ops where "到点由 worker 杀进程组产生 `TIMED_OUT`", yet the same line says session lifetime is governed by `idleTimeout`/`maxLifetime` "与请求 deadline 分离". Line 150 makes session establishment a registry task while INPUT/RESIZE are channel ops. The idle-exit gate is "无活动任务且无未交付结果" (line 152). Two readings, both broken: (a) if the establishment task holds the shell process group and stays `RUNNING` for the session's life, its deadline eventually kills a live interactive session; (b) if establishment completes at handshake, an open session has no registry presence and the daemon can `stopSelf()` under a live session. Neither reading is pinned, and "活动任务" is never defined against open sessions. **Required fix:** state the registry state of an open session's establishment task, whether it counts as 活动任务 for idle-exit, and which bound (deadline vs. maxLifetime) constrains which phase.

### M2. Unbounded resources: result spool + undelivered results vs. idle-exit have no pinned bounds

- **Affected scope:** line 152 (spool/inline tail, "交付后删除或按 TTL 清理"; idle-exit requires 无未交付结果); NFR lines 232–233.
- **Discrepancy & rationale:** If the App never returns (cleared, crash-looping, user abandons), undelivered results keep the daemon resident — idle-exit cannot fire while 未交付结果 exist — until a TTL with **no stated default** deletes them ("实施计划定默认值" is stated only for session timeouts, line 148). Worst cases: daemon pinned for an unbounded TTL, or spool files accumulating per task with no disk cap. TTL-deleted results also need a state/reason mapping (ties into B2). The amendment carefully bounds the registry and the inline tail but leaves the spool volume, TTL default, and their coupling to idle-exit unpinned. **Required fix:** cap total spool bytes, pin TTL default ownership, and define that TTL deletion converts to `TASK_EVICTED`/`OUTCOME_UNKNOWN` semantics rather than silent loss.

### M3. 提交台账 is append-only with no retention or compaction rule

- **Affected scope:** line 146 ("崩溃安全追加"); line 232 (NFR); cross-ref. WP2 item 24 (out of range, for context).
- **Discrepancy & rationale:** Every submission persists `(sourceType, sourceTaskId, 提交时间, 预期 workerInstanceId)` "崩溃安全追加" — a crash-safe append with no pruning-on-terminal-state, no cap, no rotation specified anywhere in the in-range text. The NFR bounds the registry (line 233) but is silent on the ledger. Over the app's lifetime this grows without bound (one entry per task, forever), and long retention also extends the privacy surface the same section tries to minimize. **Required fix:** pin pruning (e.g., entries dropped once a terminal classification is recorded) and a retention cap/rotation.

### M4. The 废止清单's plan row is imprecise about which plan text actually changes — Task 4's contradicting semantics and Task 1's status model are left out of the "精确修订"

- **Affected scope:** line 113 (plan row); line 126, 166 (status additions); plan `2026-12-04-root-worker.md` lines 56, 129–130, 137.
- **Discrepancy & rationale:** The row's 现文 cites only "DTO 单 taskId、7 状态、'secret 不进 argv'测试" (Tasks 2–3). But plan Task 4 contains three claims this amendment invalidates and the row does not enumerate: "Registry **persists** only task identifiers…" (plan:130) contradicts "注册表只存内存" (line 146); "After restart, unfinished tasks become `INTERRUPTED`; terminal tasks remain queryable" (plan:137) contradicts memory-only registry + App-derived classification (a restarted worker has nothing queryable); `onWorkerRestart()` (plan:129) is only flagged later as "死代码" to delete (WP2 item 17), outside the revision table. Also `SELF_SUPERSEDED` and staged bootstrap codes (lines 126, 166) modify the Task 1 status model (plan:56), but the row says "Task 2/3/4" while the WP0 item (line 245) says "Task 1–4" — the two enumerations disagree. A "精确修订" table whose rows paraphrase rather than quote the exact invalid text will be patched inconsistently.

### M5. Alternative C's rejection rationale applies verbatim to the chosen design — Alternatives Rule compliance and self-contradiction

- **Affected scope:** Alternative C (lines 192–196) vs. trust-chain ring 2 (line 118).
- **Discrepancy & rationale:** Alternative C is rejected because "服务名全局可查（违背'不导出给其他应用'意图）" and "暴露面大于受保护会合点方案". But ring 2 admits the libsu registration name `libsu-<pkg>` "可被猜中查询" — the adopted mechanism has the same exposure class (a queryable ServiceManager entry), defended instead by per-call UID verification and signer pinning. As written, the document simultaneously claims the chosen path closes what it rejects C for. The genuine differentiators are daemon lifecycle management and upstream OEM compatibility (lines 195–196 partially say this). Per the standard's Alternatives Rule ("rejection rationales must state concrete technical trade-offs"), rewrite C's Cons to the true delta; otherwise a future security review convicts the chosen design using this document's own words.

### M6. The "九状态权威转换表" is not a transition table — the state machine it authorizes is under-pinned

- **Affected scope:** lines 134–145.
- **Discrepancy & rationale:** The table lists states with producers, not legal edges; "逐格测试" (line 134) has no grid to iterate. Unpinned edges/races: `ACCEPTED → CANCELLED` (cancel before start — only `CANCEL_REQUESTED → CANCELLED` is shown, line 141); `TIMED_OUT` vs `CANCEL_REQUESTED` precedence when the deadline fires mid-cancel; `TIMED_OUT` for an `ACCEPTED` task with no process group to kill (line 142 assumes one exists); `FAILED` vs `TIMED_OUT` when the kill races natural exit; and whether the App-derived values `INTERRUPTED`/`OUTCOME_UNKNOWN` (lines 143–144) are legal in the worker-side `RootWorkerResult.state` field at all. For the document whose centerpiece is repairing a brittle state machine, the authority artifact must be edge-complete (from × event × to) or backed by an explicit invariant list covering these races.

---

## MINOR

### m1. NFR disclaimer is false
Line 230 claims "本节汇总已批准章节中的既有决策，不引入新决策", but the bullets introduce decisions absent from the parent design: "健康轮询不得保活 daemon" (233), "spool 文件交付即删或 TTL 清理" (232), "libsu 构件 SHA-256 钉扎" (232), "`SELF_SUPERSEDED` 有界重试" (234). Either cite the approving section for each or drop the disclaimer; as written it licenses future readers to skip the section.

### m2. Library-touchpoint isolation boundary has three names and two contradictions
Line 88 (diagram): `RootWorkerBootstrap` is "唯一允许触碰 libsu 内部/隐藏 API 的类". Line 128: touches "全部隔离在 `RootWorkerBootstrap`/`RootWorkerProcess`" — two classes, and `RootWorkerProcess` appears in no create/modify list of this amendment (WP3 creates `RootWorkerRootService`/`RootWorkerSupervisor`; the plan's File Map names `RootWorkerProcess.kt`). The isolation invariant — a core security property — must name exactly one class consistently across both documents.

### m3. `INTERRUPTED` name overload
Worker *status* `INTERRUPTED` (plan Task 1 status model, retained per line 269) vs. task *state* `INTERRUPTED` (line 143): two enums, one token, different meanings (worker liveness vs. task classification). Guaranteed log/support confusion; rename one.

### m4. Quotation fidelity in the revision text
Line 154 quotes the parent as saying "撤权终止任务"; parent `:104` actually reads "任务以 `ROOT_ACCESS_LOST` 终止或进入结果未知" — a paraphrase inside quote marks in a document whose first deliverable is textual patching invites wrong patches. Similarly line 112 collapses `:201` to "同 :98 口径" although `:201`'s wording differs (it adds "握手 secret 不进入 argv/环境、日志或磁盘"); the patcher must diff both texts independently.

### m5. Standard gap: no explicit Risks & Mitigations section
The rubric ("Risks & Limits" + Requirements list) demands failure modes, security implications and mitigations be explicitly called out. They exist but are scattered across §1 (HyperOS handoff failure, hidden-API degradation), §2 (best-effort cancel), Q3, and NFR. A short risk register with pointers would satisfy the standard; the scattered form makes completeness unverifiable.

### m6. Alternatives attribution labels
A–D, H close with "Rejected by author:", E with "Rejected（Goldfish 收敛）", G with "Rejected by author（用户裁决 2026-12-04）". The standard forbids attributing rejection to a maintainer without linking the issue/discussion/PR; "用户裁决 2026-12-04" is an unverifiable internal event. The Cons paragraphs carry concrete trade-offs (which the standard does require), so this is a labeling defect: either link the decision record or phrase the closures purely as trade-offs.

### m7. Deadline-exempt operations have no transport bound
Line 148 exempts `TASK_QUERY`/`TASK_CANCEL`/`HEALTH_CHECK` from deadlines ("任何时刻可取消、可查询"), with no caller-side transport timeout specified. A hung query can block a caller indefinitely; one clause fixing a transport-level call timeout (distinct from task deadline) closes it.

### m8. Formatting/hierarchy vectors (in-range)
Heading hierarchy is clean (H1 → H2 sections → H3 subsections, no skipped levels); the 废止清单 and state tables are well-formed; the ASCII architecture block (76–101) is closed; metadata block complete. Two residual format points: (a) the authority state table merges two states per row ("SUCCEEDED / FAILED", "CANCEL_REQUESTED → CANCELLED", 140–141), undercutting the "逐格测试" claim; (b) CUJ 1 promises results "显示为可证终态（成功/失败/取消/超时）" (line 56) while the design itself makes `OUTCOME_UNKNOWN` a reachable outcome — the user-facing promise should acknowledge it.

---

## QUESTIONS

### Q-A. Review-range boundary discrepancy (caller spec vs. file)
The FeatureRange was given as "lines 1–231 … everything BEFORE the '## Detailed Implementation Plan' header at line 232", but in the actual file the header is at **line 236**, and lines 232–234 are the Non-Functional Requirements bullets. I audited lines 1–235 (everything before the header, per the stated intent). If the literal 1–231 cutoff governs, findings m1 and the NFR references in M2 fall (partly) outside scope — confirm which boundary is authoritative.

### Q-B. `workerInstanceId` recording on lost ACK
Line 146 stores "预期 workerInstanceId" in the ledger at submit time and classifies on "workerInstanceId 变化". For the very case the protocol exists to handle — the submit ACK is lost — the App may have no recorded instance to compare against when later querying a fresh instance. Confirm the classification rule for "no recorded expected instance + `query → null`" (presumably `OUTCOME_UNKNOWN` for writes, but the text does not say).

### Q-C. `sourceType` closed-set placement
Line 132 puts the `sourceType` registry (稳定 ID、归属子系统、取消语义、是否 root 承载) inside `RootWorkerContract`, coupling the privileged contract to the App's UI/feature taxonomy: every new subsystem edits a file on the root trust boundary. Should the closed set live in a neutral module with the contract consuming it, or is the coupling accepted?

### Q-D. Stale-response rejection key
Line 132: `generation` is per-worker-instance and "仅用于陈旧响应拒绝", `workerInstanceId` 变化 = 重启信号. Since `generation` resets per instance, stale-response rejection presumably compares the `(workerInstanceId, generation)` pair. Confirm the pair (not `generation` alone) is the comparison key, or a response from a restarted worker with recycled low `generation` values passes the "stale" filter.

---

# Part 2 — egm-design（原文未改动）

# Design Review — `egm-design` (REVIEW / Document Audit)

**Target:** `/data/user/0/ai.antigem/files/home/xiaole-ai/.egm/stage1-3/design_draft.md`
**Rubric:** `feature-spec-standard.md` (Problem / Goals / Architecture / Alternatives / Risks & Mitigations)
**Parent cross-check:** `.egm/xiaole-ai/design_draft.md` (Approved), `docs/superpowers/plans/2026-12-04-root-worker.md`

**Scope note (administrative):** the caller bounded the review at "lines 1–231, before the `## Detailed Implementation Plan` header at line 232". In the file on disk that header is at **line 236** (the text has shifted +4 lines from the caller's revision). I audited **lines 1–235**, i.e. everything before that header, which includes the Non-Functional Requirements bullets at 232–234. Nothing from the implementation plan was reviewed.

---

## BLOCKER

### B1. The 废止清单 is incomplete: the amendment silently rewrites parent clauses `:102`, `:104`, and `:202` that it never lists for revision
**Affected scope:** amendment lines 14, 28, 105–113 (废止清单), 132, 134–146, 154; parent `design_draft.md:100/:102/:104/:202`

Cross-checking every parent clause the amendment touches against the 废止清单 (lines 107–113) and Goal 1 (line 28: "回写上位设计 `:98/:150/:201/:219`"):

- Parent `:102` "任务的全局键为 `(sourceType, sourceTaskId)`" is replaced by a 4-tuple key `(ownerUid, androidUserId, sourceType, sourceTaskId)` declared "唯一规范" (line 132). Not in the 废止清单.
- Parent `:102` "worker 状态为 `ACCEPTED → RUNNING → SUCCEEDED | FAILED | CANCEL_REQUESTED → CANCELLED`" is replaced by a nine-state table adding `TIMED_OUT`, `INTERRUPTED`, `OUTCOME_UNKNOWN` as formal states (lines 134–145). Not in the 废止清单.
- Parent `:102` / `:202` "worker 进程死亡后其未完成任务统一为 `INTERRUPTED`" is replaced by an INTERRUPTED/OUTCOME_UNKNOWN split keyed on op class (lines 143–146). Not in the 废止清单.
- Parent `:104` "Root 在任务中撤销时任务以 `ROOT_ACCESS_LOST` 终止" is rewritten to "请求终止并如实上报" — the amendment does this **explicitly** at line 154 ("设计 `:104` 的'撤权终止任务'改为…") yet `:104` is absent from the 废止清单 and from WP0's rewrite set.

This violates the amendment's own standard (line 18): a clause change "必须正式修订该条款并重新批准，不能作为实现细节绕过". After WP0 ships as specified, the Approved parent will still contradict this document on the task key, the state machine, death semantics, and revocation semantics — i.e., WP0 reproduces the exact "三套文档三种口径" failure (Problem #2) that the amendment exists to eliminate, and Goal 1 ("第一交付物") is not achievable as scoped. **Fix:** add `:100/:102/:104/:202` to the 废止清单, Goal 1, and WP0's rewrite targets.

### B2. The reconciliation classification rule (CUJ 2) cannot be implemented from the data the ledger is specified to persist
**Affected scope:** lines 132, 143–146 (observation protocol), 62 (CUJ 2)

The classification (line 146) requires, per task, (a) whether it was ever observed in `ACCEPTED` vs `RUNNING`, and (b) its idempotency class ("幂等读" vs 写/非幂等读). But the submission ledger is specified to store only `(sourceType, sourceTaskId, 提交时间, 预期 workerInstanceId)`, written at submit time, "只存键、绝不含命令正文". After app death:
- The last-observed state is gone (worker registry was memory-only; worker is dead — that is the very scenario being classified).
- The idempotency class is not recoverable from `(sourceType, sourceTaskId)` alone: `sourceType` is a closed set of subsystems, not opcodes, and the op-class registry lives in `RootWorkerContract` keyed by operation code.

Without an opcode/idempotency marker and an observed-state field in the ledger (updated as transitions are observed), `INTERRUPTED` vs `OUTCOME_UNKNOWN` is undecidable, so CUJ 2 and the "App 对账派生" rows of the "九状态权威转换表" (lines 143–144) are not implementable or verifiable as written. **Fix:** extend the ledger schema to persist at least `(op class or opcode, last observed state)` — which does not violate "no command bodies" — or state explicitly where reconciliation re-derives these from, and add it to the per-row update protocol.

---

## MAJOR

### M1. The architecture-test whitelist contradicts the chosen migration form ("薄监督者 + 子进程入口")
**Affected scope:** lines 31, 160, 162

The whitelist for `su`/`app_process` startup is "`RootAccess` 探测 + `RootWorkerBootstrap`" (lines 31, 162). But the migration form (line 160) runs `VirtualDisplayCommandMain` / `PhoneCommandMain` as "worker 所有进程组内的子进程入口" — Kotlin/Java mains that can only be launched via `app_process`, spawned by the worker-side supervisor (`RootWorkerSupervisor` in the plan). Worker code lives in the same source set the `PrivilegedLaunchGuardTest` scans. As written, either the supervisor cannot launch its own subprocess entries, or the architecture test fails on the design's own worker. Additionally, line 88 says `RootWorkerBootstrap` is "唯一允许触碰 libsu 内部/隐藏 API 的类", while line 128 allows "`RootWorkerBootstrap`/`RootWorkerProcess`". **Fix:** state whether the guard covers only the app-UID process (and how it detects it) or whitelist the worker-side supervisor explicitly; reconcile the one-class vs two-class boundary wording.

### M2. No finalization path when the worker can never be reached — unbounded `RECONNECTING`
**Affected scope:** lines 62 (CUJ 2), 146

Classification requires `query → null` **and** `workerInstanceId` 变化 — i.e., a live, reachable new daemon that can answer "no such task". If bootstrap keeps failing (revoked Root, HyperOS handoff failure `ROOT_WORKER_HANDOFF_FAILED`, `ROOT_WORKER_BOOTSTRAP_FAILED`, protocol mismatch), the query never returns `null`, and no rule says when a task leaves `RECONNECTING`. Tasks can remain in a non-terminal display state indefinitely. **Fix:** define a terminal fallback (e.g., classify per the same op rules after N failed reconciliations, or immediately on confirmed Root revocation), and bound the `RECONNECTING` window.

### M3. Two-live-daemon window causes false terminal classification of possibly-running writes
**Affected scope:** lines 126 (`SELF_SUPERSEDED` 有界重试), 132 (`workerInstanceId` 变化 = 重启信号), 146 (classification on instance change)

During `SELF_SUPERSEDED` recovery (old daemon draining, new daemon answering), and in any bind-failure-then-restart sequence, an old instance may still execute write tasks while a new `workerInstanceId` answers queries. The rule "workerInstanceId 变化 ⇒ 分类为 `INTERRUPTED`/`OUTCOME_UNKNOWN`" then declares tasks dead — and per the design "永不重放" there is no way to reach or cancel the old instance — while the write is still in flight on the device. The design needs an explicit takeover invariant: on `SELF_SUPERSEDED` the old daemon must refuse new work and either finish/kill its process groups before the new daemon registers, and the app must not reclassify until the old instance is proven gone (or the classification must carry an "old instance may still be draining" caveat). `OUTCOME_UNKNOWN` is honest only if the outcome is *actually* still unknown; here it is unknowable **and unobservable**.

### M4. Deadline semantics for terminal session input is contradictory as written
**Affected scope:** lines 142, 148, 150

Line 148 bounds deadlines to "执行类操作（`FIXED_COMMAND`、终端会话建立/输入）" and says expiry means "杀进程组产生 `TIMED_OUT`" (line 142), while simultaneously declaring session lifetime "由会话 `idleTimeout`/`maxLifetime` 管理…与请求 deadline 分离" and exempting `TERMINAL_SESSION_INPUT/RESIZE` from the registry entirely (line 150). If an input RPC's deadline expires and the only `TIMED_OUT` producer is "杀进程组", the session's process group dies on a slow consumer — contradicting long-lived sessions. **Fix:** specify per deadline which object it bounds (RPC acknowledgement vs. session vs. task) and what process group, if any, an input-call expiry terminates; `TIMED_OUT` for a registry-exempt channel call needs a defined representation.

### M5. Load-bearing security assertions are asserted without recorded evidence and without a falsification gate
**Affected scope:** lines 74, 115–122, 128

Trust-chain rings 2–3 depend on claims about libsu/platform internals: "`addService` 对普通应用被 SELinux 拒绝" (118), "`BROADCAST_PACKAGE_REMOVED`（普通应用不可获取）+ `RECEIVER_NOT_EXPORTED` 收口，仅本包可收" (119), registration name `libsu-<pkg>`, `AppObserver` behavior (126). These are declared "已经逐条对着 5.2.2 源码核实过" (74) but the evidence is deferred ("隐藏 API 证据表…随实施产出", 128) and no citation (libsu commit/URL, framework constant) is given. Under the rubric's "unproven assertions" bar this is a gap: a security argument that says "verified" must point at the verification — in particular the exact platform protection behind `BROADCAST_PACKAGE_REMOVED` (protected-broadcast enforcement? custom signature permission?) and evidence that a UID-0 sender passes the `RECEIVER_NOT_EXPORTED` filter on API 34–37. Second, there is no decision gate: Alternative D is rejected wholesale, so if WP3 falsifies any listed internal assumption (e.g., `dumpPriority`, `AppObserver` on a target ROM), the plan has no pre-agreed fallback. **Fix:** record the evidence now (or cite where it is recorded), and add an explicit WP3 checkpoint: "if any listed internal assumption fails, re-open Alternative D / pin libsu and stop upgrading". Note also that `LibsuInternalsSmokeTest` ("固定构件仍含预期内部类") verifies class *presence*, not the security semantics the trust chain relies on — do not present it as the safeguard for rings 2–3.

---

## MINOR

### m1. "四环缺一不可" (line 115) contradicts the design's own defense analysis
Line 118 states ring 1 must cover all operations and "绝不假设'binder 只经私有广播获得'", and Alternative E (208) argues the handle is unforgeable and delivery root-only — i.e., rings 2–3 are exposure reduction, while rings 1+4 carry authentication. If a libsu upgrade silently weakens rings 2–3, the design claims "缺一不可" is violated while the security posture is actually unchanged. Restate the invariant as a per-ring failure analysis ("if ring N breaks, what is lost").

### m2. Reconciliation outcomes and `RECONNECTING` are not representable in the "九状态权威转换表" (134–146)
"同实例 `null` ⇒ 从未入册（提交失败）" (146) has no state in the nine-state table (is it `FAILED` + reason code? a tenth state?), and `RECONNECTING` (62, 146) is undefined as contract state vs. projection-only overlay. Pin both, or the "逐格测试" claim (134) has untestable cells.

### m3. Registry eviction scope and `TASK_EVICTED` semantics underspecified (152)
LRU/TTL eviction must be restricted to terminal/unclaimed entries; evicting a `RUNNING` entry destroys the cancellation and `TIMED_OUT` target and breaks the "取消终态不被晚到完成覆盖" invariant. Also, without an eviction tombstone TTL, a later query cannot distinguish `TASK_EVICTED` (result existed and was dropped) from `TASK_NOT_FOUND` / "从未入册" — which feeds directly into B2's classification ("提交失败" vs "结果已被淘汰" are different outcomes).

### m4. Signature-pinning anchor lifecycle is ambiguous (120)
"worker 侧签名钉扎…轮换 lineage 连续才接受，离场钥拒绝" only has operational meaning if the worker holds a cached anchor. If it re-resolves the signer set from `PackageManager` per call (as "按 uid 解析" implies), the per-call accept/reject of rotation lineage is vacuous — the caller presents no certs; if it caches, the anchor's refresh point (daemon boot? `SELF_SUPERSEDED`?) and the shared-UID case (uid → multiple packages: union or intersection of signer sets?) must be specified. As written, the requirement cannot be verified.

### m5. Alternatives Rule compliance (184, 190, 208, 220)
Rejection rationales attribute decisions to "Rejected by author", "用户裁决 2026-12-04", and "Rejected（Goldfish 收敛）" without linking a decision record, issue, discussion, or PR. The target standard explicitly forbids attributing rejection to a maintainer without such a link. The technical Cons are stated and sufficient — either drop the attribution or link the 裁决 record.

### m6. NFR provenance claim is inaccurate (230)
"本节汇总已批准章节中的既有决策，不引入新决策" is false for its own bullets (232–234): the trust chain, nine-state model, submission ledger, spool/TTL, and idle-exit are new decisions of this *Proposed* amendment — the Approved parent states the opposite on several of them (secret, uniform `INTERRUPTED`, inline-free results without the spool policy). Relabel as this amendment's decisions with section pointers.

### m7. Spool storage policy lacks bounds and permissions (152, 233)
Spool files hold raw command output, which can contain user data — the NFR (232) excludes user data from logs/ledger/audit events but says nothing about spool at rest beyond "交付即删或按 TTL 清理". Specify location, ownership/permissions (root-owned 0600 in app-private storage?), TTL cap, total footprint cap for undelivered results while the app is gone, and the interplay with the idle-exit gate "无未交付结果": TTL expiry must release the daemon and the app's later query must map to a defined code (`TASK_EVICTED`).

### m8. Line-ref error in the "权威清单" (162)
`DetachedTaskSupervisor:399` is not a privileged launch site: line 399 is `ProcessBuilder("sh", "-c", launcher)` inside `startUserDaemon` (the App-UID daemon path); the `su` launch is at :490, with a `sh` fallback at :492. Verified against source. Since this list is declared the single authoritative inventory shared by the design table and the architecture test, a false entry risks migrating/arch-testing an App-UID path (contradicting Non-Goal "不改变…终端的功能行为") and obscures the `su`/`sh` fallback at :492. Correct to `:490` and note the :492 fallback.

---

## QUESTIONS

### q1. Completion vs. cancel vs. timeout precedence (141–142)
If the process exits 0 before the kill lands while `CANCEL_REQUESTED` is set (or a deadline expires concurrently with natural completion), which terminal wins? The stated invariant only protects one direction ("取消终态不被晚到完成覆盖"). `SUCCEEDED` vs `CANCELLED` vs `TIMED_OUT` needs one total-precedence rule to make the promised "逐格测试" well-defined.

### q2. Is resubmission of a provably-unregistered write allowed? (146)
"同实例 `null` ⇒ 从未入册（提交失败）" proves the write never ran. Does "永不重放写操作" forbid retrying it under the same `(sourceType, sourceTaskId)`, or does "重放" mean only re-execution of a task that was actually registered/observed? Either reading is defensible; the text must pick one.

### q3. Ledger pruning and stale "预期 workerInstanceId" (146)
Rows for completed tasks must be pruned at some point (else the ledger grows without bound and every reclassification rescans history), and a row written before a daemon restart carries an expected instance ID that is stale for *all* rows — including ones whose tasks completed normally before the app died. Confirm that reconciliation skips rows whose tasks were already observed terminal (which requires the m2/B2 state additions).

### q4. `BROADCAST_PACKAGE_REMOVED` identity (119)
Is this a libsu constant, an Android protected-broadcast action, or a custom signature-level permission? The answer determines what exactly prevents a spoofed handoff from a non-root app and must appear in the WP3 evidence table with the source line.

---

## Grounding confirmed (no action needed)

Checked against the repository and the parent document, the following in-range claims are accurate: parent clause citations `:98/:150/:201/:219/:104/:106` point at the quoted text; the core technical diagnosis (Binder handles translate only inside a Binder transaction; SCM_RIGHTS passes FDs only) is correct; `AGP 9.5.2` and `libsu service 5.2.2` match `gradle/libs.versions.toml`; `versionCode 2026112501`, `xiaole.db` / `xiaole-backup` schema v1 are real; all named Stage-1 residuals exist at the cited files (`AgentOverlayVisibilityPolicy.kt:38,47`, `AgentRuntimeService.kt:980,995,1185`, `AgentRuntimeRunExecutor.kt:112`, `EntrySurfaceGuard.kt:123,130`, `strings.xml:296/287/275`, `AgentOverlayContent.kt:511`); `ShellProcessSupervisor:91,481`, `VirtualDisplaySessionResources:89`, `PhoneAppTools:50`, `RootAccess:159` match `su`/`app_process` sites; the correction that `AgentRuntimeService` / `ScheduledTaskRunner` do not directly invoke `BoundedRootCommandExecutor` is true; and the "already-written code" claim is honest — `RootWorkerContract`/`TaskRegistry`/`Transport` exist while `RootWorkerBootstrap`/`Client`/`IRootWorker.aidl`/gateway do not.

# Part 3 — egm-style（原文未改动）

# EGM Review Report — Style Goldfish (egm-style), Mode: REVIEW (Document Audit)

**Target:** `/data/user/0/ai.antigem/files/home/xiaole-ai/.egm/stage1-3/design_draft.md`
**Scope:** All content before `## Detailed Implementation Plan` (lines 1–235). The implementation-plan section (lines 236–336) is excluded.
**Lens:** egm-style persona rubric (no document standard assigned). Severities: Blocker / Major / Minor / Question.

---

## BLOCKER

### B1. 废止清单 omits the parent-design clauses that §2 actually revises, defeating the doc's own "single source of truth" deliverable
**Affected Scope:** Goals item 1 (line 28); §1 废止清单 table (lines 105–113); §2 (lines 143–146, 154).

The 废止清单 is billed as "对上位设计与计划的精确修订，实施第一交付物" and lists only `design_draft.md:98/:150/:201/:219` plus plan Task 2/3/4. But the body of this amendment revises at least three more baseline clauses:

- Parent `:102` defines the task key as "`(sourceType, sourceTaskId)`" and states "worker 进程死亡后其未完成任务统一为 `INTERRUPTED`". §2 (line 132) redefines the key as a four-part tuple and (lines 143–144) narrows `INTERRUPTED` and reroutes writes/non-idempotent reads to `OUTCOME_UNKNOWN`. Neither the table (rows 109–113) nor Goals line 28 mentions `:102`.
- §2 line 154 explicitly mandates "设计 `:104` 的'撤权终止任务'改为'请求终止并如实上报'", yet `:104` is absent from both the table and the Goals line list ("回写上位设计 `:98/:150/:201/:219`").
- Plan Task 4 states "Registry persists only task identifiers, … and bounded terminal metadata" and "After restart, … terminal tasks remain queryable", plus an `onWorkerRestart()` interface. §2 line 146 instead mandates a memory-only registry ("worker 死亡即任务归属丢失") with App-side reconciliation. The table's plan row (line 113) covers only the DTO/state-count/secret-test edits, not this semantic reversal.

Since Goal 1 makes this table the implementation's first deliverable, an incomplete table ships the three-way contradiction described in The Problem (line 20) right back into the "single source of truth". Extend the table rows for `:102`, `:104`, and plan Task 4 restart/registry semantics (and update the Goals line list to match).

---

## MAJOR

### M1. Task-state vocabulary is inconsistent between CUJs and the "authoritative" nine-state table
**Affected Scope:** CUJ 1 (line 56), CUJ 2 (line 62), §2 table (lines 134–146).

1. Line 56 promises "结果显示为可证终态（成功/失败/取消/超时）" as the unconditional `Then` of every Root task. CUJ 2 and the model itself introduce `OUTCOME_UNKNOWN` and `INTERRUPTED` as legitimate outcomes, i.e. results that are explicitly *not* provable terminal states. The CUJ over-promises; calibrate to "多数任务显示可证终态…无法证明时显示 `INTERRUPTED`/`OUTCOME_UNKNOWN`". The coined term "可证终态" is also used without definition.
2. Line 62 glosses `INTERRUPTED` as "（未启动）". The table row at line 143 defines `INTERRUPTED` as "曾见 `ACCEPTED` 的任务，**及**曾见 `RUNNING` 的幂等读任务" — a running idempotent read is not "未启动". The same line's gloss of `OUTCOME_UNKNOWN` as "（写任务已运行，不重放）" silently drops the "非幂等读同规则" case from line 144. The glosses contradict the normative table.
3. `RECONNECTING` (lines 62, 146) is presented as something "任务详情显示", but it does not appear in the "九状态权威转换表" and is never declared UI-only. A fresh reader cannot tell whether it is a tenth state or a display overlay. State it explicitly (e.g. "`RECONNECTING` 为展示层瞬态标记，非任务状态").

### M2. Registry membership, deadline scope, and `TIMED_OUT` attribution contradict each other
**Affected Scope:** §2 lines 148, 150 (and table row line 142).

- Line 150's heading says "会话类操作不进注册表", but the same line's enumeration makes "会话建立" a registry task ("注册表任务 = `FIXED_COMMAND`、会话建立、安装操作、取消/查询"). The heading contradicts its own list.
- Line 148 puts "终端会话建立/输入" under deadline enforcement where expiry "由 worker 杀进程组产生 `TIMED_OUT`", yet line 150 says `TERMINAL_SESSION_INPUT/RESIZE` never occupy registry entries. If input ops are unregistered, where is their `TIMED_OUT` recorded — on the session-establishment task? Undefined.
- Listing "取消/查询" as 注册表任务 (line 150) conflicts with their treatment as deadline-exempt control operations (line 148) and with line 152's description of the registry as holding task metadata. Clarify whether a query/cancel creates a registry entry at all.

### M3. "Public-API-only / single adapter" contradicts "touching libsu internal / hidden APIs", and the adapter count drifts
**Affected Scope:** Non-Goal (line 40), §0 (line 74), diagram (line 88), §1 (line 128).

- Line 40: "引导与 Binder 交付全部走 libsu `RootService` 公共 API". Lines 74/88/128 simultaneously authorize touching "libsu 内部/隐藏 API" and plan hidden-API evidence tables (`systemMain`, `createPackageContextAsUser`, `addService` fallback, line 128). Both claims cannot be literally true; state the exception precisely ("除适配器内的隐藏 API 触点外，全部走公共 API").
- Line 74: "内部触点隔离在单一适配器"; line 88: `RootWorkerBootstrap` is "唯一允许触碰…的类"; line 128: touchpoints are isolated in "`RootWorkerBootstrap`/`RootWorkerProcess`" — two classes. Pick one and use it everywhere (also relevant to the arch-test whitelist wording at line 162, which names only `RootWorkerBootstrap`).

### M4. Two different definitions of the Stage 3 exit criterion
**Affected Scope:** Goal 4 (line 31), Goal 6 (line 33), Non-Goal 2 (line 38), Q2 (line 47), NFR Rollout (line 234).

Line 31: "出口 = 代码完成 + JVM/Robolectric 全绿 + 架构测试就位". Line 234: "阶段 3 出口 = 自动化绿 + 真机发布门槛清单（未验证项如实登记）". A reader cannot tell whether the P0 on-device smoke items are exit-blocking, merely checklist-blocking (checklist exists with items marked 未验证), or release-blocking only — especially since Non-Goal 2 (line 38) says "本轮不做真机认证" while Q2 (line 47) contemplates running the P0 smoke in the implementation phase ("是否由本机承担、何时执行，实施阶段与作者确认"). Reconcile into one definition and define whether "真机认证" excludes or includes "P0 冒烟".

### M5. NFR section disclaimer is factually wrong for its own content
**Affected Scope:** §Non-Functional Requirements, line 230 vs 233.

"（本节汇总已批准章节中的既有决策，不引入新决策。）" — but line 233 contains "健康轮询不得保活 daemon", which appears nowhere in this document's earlier sections or in either baseline document. The disclaimer invites reviewers to skip a section that introduces a new behavioral rule. Either move that rule into Technical Plan §2/§3 or drop the disclaimer. (`CALIBRATE`.)

---

## MINOR

### m1. Uncalibrated capability adjective
Line 14 "libsu `RootService`（daemon 模式）这一**经过验证的**机制" — "verified" is not a quality scale. Line 74 gives the actual evidence ("已经逐条对着 5.2.2 源码核实过"); carry that into the claim ("已对照 5.2.2 源码核实的机制") or state the verification basis. (`CALIBRATE`.) Same applies to the bare "已核实事实" in line 28.

### m2. Universal security claim without a threat model
Lines 115 and 207: "secret 不再防御任何现实攻击者" / "防不住任何现实攻击者" — "realistic attacker" is unmeasurable. The argument itself (line 115) already shows the precise claim: the secret adds nothing beyond kernel Binder identity on this channel. Say exactly that. (`CALIBRATE`.)

### m3. Result-transfer terminology drift
Line 14 says "有界注册表与**流式结果**"; line 31 says "spool/FD 结果"; line 152 describes "每任务 spool 文件 + `ParcelFileDescriptor` + 小段内联尾". "流式" (streaming) describes none of the mechanism actually specified (FD transfer of a spool file). Pick one term — "spool/FD 结果传输" — and use it consistently. Related: "小段内联尾" (lines 152, 233) never states a bound; every other limit in the doc is explicitly bounded.

### m4. Undefined or inaccurate coined terms
- Line 113 "DTO **多部键**" — the doc's own normative term is "任务键" (line 132, four-part). Use one term.
- Line 132 "身份**后缀**由查询隐式解析" — the identity fields `(ownerUid, androidUserId)` are the *first* components of the key tuple at line 132, so "后缀" is geometrically wrong. Use "身份部分" or reorder the tuple.
- Line 124 "不引入**第三层**自定义序列化" — layers one and two are never named. Drop the ordinal.
- Line 158 "有界执行语义作为 worker 内**执行核**", line 128 "libsu **豁免路径**的失败形态与**探测钩子**" — invented labels with no referent; use plain descriptions.
- Line 176 "改名前的 `ai.xiaole.app` 构建声明为不支持的**净室版本**" — "净室" has no established meaning here (clean-room? clean-install?). Define or replace. Also "不低于**已出现的** 2026112501" — "已出现" where? The value is in `app/build.gradle.kts:46`; say so.

### m5. Paraphrases presented as quotations
- Line 22 attributes "注册表只存 worker 内存" and "撤权'自动终止任务'" to the baseline in quotes; neither phrase occurs verbatim in `design_draft.md` or the root-worker plan (the parent's `:104` text is "任务以 `ROOT_ACCESS_LOST` 终止或进入结果未知", which already hedges). Mark these as paraphrase or quote the actual text.
- 废止清单 row for `:219` (line 112) says the现文 contains "隐含握手/secret 项"; parent `:219` lists acceptance items (错误签名/UID、旧/新协议、ACK 丢失…) with no handshake or secret item. Describe the actual edit ("验收拆为自动化/真机两节并新增冒烟行") instead of asserting an implied clause.
- Line 22's "在 UID 0 守护进程上不可实现" is stronger than the argument supports (revocation has no notification path to a running UID 0 daemon, so termination cannot be *guaranteed*). `CALIBRATE` to "无法保证".

### m6. Terminology and language consistency
- "握手" (line 122) vs "handshake" (line 126) in the same subsection; "守护进程" (line 22) vs "daemon" (throughout); "Root worker" (line 12) / "Root Worker" (diagram line 94) / "RootWorker" (class names).
- "用户裁决" (lines 31, 220) — adjudication connotation; "用户决定（2026-12-04）" is plainer.
- Reason-code prefixes span at least four schemes in-scope (`ROOT_WORKER_*`, `TASK_*`, `WORKER_OPERATION_UNSUPPORTED`, `ROOT_ACCESS_LOST`, `SELF_SUPERSEDED`) while line 166 promises a "原因码统一命名空间"; line 158's "熔断码" is the only code left unnamed. State the prefix convention when the mapping table is introduced.
- "书面信任链" (lines 14, 115) reads as "trust chain on paper only"; "文档化信任链" or "信任链条款" matches the intent.

### m7. Colloquial and filler phrasing (plain-language standard)
- "以适配器内的冒烟测试**兜住**" (74); "不**拉垮**整个 daemon" (160); "`setsid`/`setpgid` **纪律**归 worker" (160); "（重试上限**防启动风暴**）" (126); "任务为何没跑" (166); "**短保留历史**" (166, garbled — "短期保留的历史" or "保留少量历史"); "并过宽限期才 `stopSelf()`" (152, "且经过宽限期").
- Metaphor pile-up in Alternative E: "补足…**仪式感**" (206), "**安全剧场**" (208), NFR "无 nonce **仪式**" (232). One precise sentence ("不增加无威胁可防的协议状态") replaces all three.
- Meta-commentary about the document itself: "（措辞如实）" (154), "文档不夸大" (162) — drop; the surrounding text either is precise or is not.
- Alternative F line 214 "零新增攻击面" — absolute; the argument is only that no new *worker-side query* surface exists. `CALIBRATE`.

### m8. Markdown / punctuation well-formedness
- Diagram (lines 81–100): the frame lines are 43 display columns wide while the bordered content lines run 44–49 columns (e.g. lines 82, 83, 89, 94–99), so the right `│` never aligns with `┐`/`┘` in monospace rendering. Fix the padding.
- Line 168 heading suffix "（概要，逐文件见实施计划)" mixes full-width `（` with half-width `)`.
- Line 6 metadata bullet puts the colon outside the bold (`**前置上下文**:`) while all other metadata bullets put it inside (`**Author:**`).
- Quote marks mix curly `“…”` (e.g. line 22) with straight `"…"` (e.g. table cells at lines 109, 113); brackets mix `（）` and `[ ]` (line 166).
- Diagram line 97–98 use half-width colon ("子进程入口:") where the rest of the document uses "：" (e.g. line 95 "薄监督者：").
- Alternative rejection labels are inconsistent: "Rejected by author:" (A–D, G, H), "Rejected（Goldfish 收敛）:" (E, line 208), "Rejected for this cycle:" (F, line 214). Standardize; "Goldfish 收敛" is also process-internal jargon (like "七视角 Goldfish 合并稿", line 6) unexplained to a standalone reader.

### m9. Q2 wording
Line 47: "Android 17 + BakaSU **为理想**" — unmeasurable preference ("优先组合"); "是否由本机承担、何时执行，**实施阶段与作者确认**" is a sentence fragment ("留待实施阶段与作者确认").

---

## QUESTIONS

### Q-A. Reconciliation classification for evicted tasks is missing
§2 line 152 introduces `TASK_EVICTED` (LRU/TTL eviction of the bounded registry), but the reconciliation rules (line 146) only classify "`query → null`" and "同实例 `null` ⇒ 从未入册（提交失败）". If an evicted task's query returns `TASK_EVICTED` rather than `null`, which ledger class does it map to (`INTERRUPTED` vs `OUTCOME_UNKNOWN`)? If it returns `null`, the "从未入册" rule is wrong. The "观察协议" as written is not total over the query outcomes it defines.

### Q-B. Which list is "重新核定清单"?
Goal 5 (line 32) closes "中断项全部关闭（按重新核定清单）", but "中断项" and the re-confirmed list are defined nowhere in this document or in either baseline document. Where is the list recorded, and does it include exactly the nine items enumerated in the same bullet?

### Q-C. Line-number pinning of baseline edits
The 废止清单 targets bare line numbers (`design_draft.md:98/:150/:201/:219`). Any edit to the parent file shifts these. Is the quoted 现文 (which the table does provide) the anchor, with line numbers advisory only? If so, say so in the table header; if not, pin by section heading instead.

### Q-D. Deadline scope for `TASK_QUERY`/`TASK_CANCEL` vs registry dedup
Line 150 lists "取消/查询" among 注册表任务 while line 148 exempts them from deadline. Are `TASK_QUERY`/`TASK_CANCEL` calls themselves tracked as tasks (occupying bounded registry entries and subject to LRU eviction), or are they stateless control calls? The answer changes both registry sizing and the meaning of "注册表任务".

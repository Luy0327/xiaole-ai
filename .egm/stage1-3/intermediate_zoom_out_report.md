# Stage 8（中间 Zoom Out）报告

* **Target:** `.egm/stage1-3/design_draft.md`（全文，修复后）
* **Standard:** `zoom-out-standard.md`（重点：Comprehension/Critic 修复引入的新增内容）
* **Date:** 2026-12-04
* **评审员:** egm-zoom-out（原文未改动）
* **处置:** 见 `goldfish_review_report.md` 的"Stage 8 复审处置"附录（B1/M1–M5/m1–m7 修复，Q1–Q3 并入）

---

# EGM Goldfish Review — egm-zoom-out (REVIEW / Document Audit) — INTERMEDIATE Zoom-Out

**Target:** `.egm/stage1-3/design_draft.md` (full file, 370 lines)
**Rubric:** `resources/document_standards/zoom-out-standard.md`
**Baseline read:** `.egm/xiaole-ai/design_draft.md` (approved parent), `docs/superpowers/plans/2026-12-04-root-worker.md`, `.egm/stage1-3/zoom_out_report.md` (prior stage), repo at `/data/user/0/ai.antigem/files/home/xiaole-ai` (read-only)

---

## Verdict

**Conditional pass at altitude.** Context sufficiency, root-problem framing, and the architectural core (library-boundary bootstrap, trust chain, thin supervisor, spool/FD transport) are sound and at the right altitude. All Stage 5 / comprehension / critic blockers except one are genuinely resolved (list below). What remains: (1) the "exhaustive" deprecation list still misses at least one contradicted parent line, so the document's own checkable invariant is false as written; (2) three of the new mitigations relocate complexity or unsoundness rather than eliminate it — tombstone lifetime, write-classification at `ACCEPTED`, and the `SELF_SUPERSEDED` takeover vs. bounded-`RECONNECTING` collision. These are fixable at the text level; none requires redesign.

**Corroborated this round (grounding, not praise):** the `:209` correction is accurate — `AgentRuntimeService.kt:455` and `ScheduledTaskRunner.kt:195,574,595` only read `RootAccess.isGranted`, never construct `BoundedRootCommandExecutor` (unlike `VirtualDisplayController`'s six construction points :224/:289/:460/:502/:771/:797 and ~10 injection holders, all matching line 194's family list). `AgentRuntimeWire`/`AgentWireText` exist (`agent/runtime/ipc/`) so the M3 reuse clause is real; `SettingsDataStore` and `AgentRunCheckpointStore` exist, grounding item 24's "复用现有 DataStore 惯例" and §5's data-flow split; `libxiaole_pty.so` is already the shipped name (`ShellProcessSupervisor.kt:531`, `app/build.gradle.kts:106`), so item 35's assumption holds; the five `agent/rootworker/` main files exist, so WP2 "Modify" tags are honest. `ShellProcessSupervisor`'s "两处 `su` 启动" is exact (:91, :481).

---

## Previously reported issues — resolved (one line each)

- zoom-out **B1** — resolved except one residual line (see Blocker 1): rows now exist for `:102/:104` and the `RootWorkerProcess` file list, plus the plan rows and the diff-checkable invariant.
- zoom-out **M1** — resolved: worker reports non-terminal `CANCEL_UNCONFIRMED`, `OUTCOME_UNKNOWN` is App-derived only (lines 161–162, 186).
- zoom-out **M2** — resolved in principle (tombstones distinct from `null`, non-terminal entries never evicted); residual lifetime gap in Major 2.
- zoom-out **M3** — resolved: reuse of `AgentRuntimeWire`/`AgentWireText` FD discipline stated, typed AIDL declared an explicit, justified deviation (line 140).
- zoom-out **M4** — resolved: §5 "任务数据流（唯一分工）" (line 206) scopes the ledger to root-worker keys only.
- zoom-out **M5** — largely resolved (grep-authoritative list, line numbers dropped, "本文只列文件名族"); residual in Minor 7.
- zoom-out **M6** — resolved except plan interface rows (Major 1).
- zoom-out **N1** — mostly resolved; residue in Minor 4. **N2** resolved (no line pins remain in WP1). **N3** resolved (`fetchAuditRing` declared, item 29). **N4** resolved (coupling cost stated, item 39).
- zoom-out **Q-a/Q-b/Q-c** — resolved (证据指针 + WP3 evidence table + falsification gate; Q1 gating explicit in Goal 2; session end-states defined at lines 160/180).
- critic **B1** — resolved (schema now has `opClass`/`lastObservedState`/`ackRecorded`/`schemaVersion`, crash-safe transition updates).
- critic **B2** — resolved (admission control, non-terminal never evicted, terminal sidecar, tombstones in the decision table, idle exit redefined as "sidecars written + grace", delivery not an exit precondition).
- critic **B3** — resolved except `:215` and two plan rows (Blocker 1, Major 1).
- critic **M1/M2/M3** — resolved (three-tier timeouts line 180; session = registry task + `DeathRecipient` + no reattach line 182; `ackRecorded` + ordered decision table lines 170–176).
- critic **m1–m4, Q1, Q2** — resolved (NFR re-labeled as new decisions; "交付即删，TTL 仅兜未交付文件"; per-ring roles line 129; no-key-enumeration criterion for `fetchAuditRing` in Alternative F; WP3 falsification gate reopening Alternative D).

---

## Findings

### Blocker

**B1 — The exhaustive deprecation list still misses a contradicted parent clause, so the document's own invariant is false as written.**
*Affected scope:* 废止清单 (lines 107–126), Goal 1 (line 29), WP0 item 1 (line 278) vs. Technical Plan §3/§4 (lines 190, 198), CUJ 3 (line 69) and parent `design_draft.md:215` (also `:104`'s code-mapping half).
*Simplicity rationale:* The invariant (line 107) is "凡本修正案与父文档/计划矛盾的每一行，都必须出现在本清单" — declared checkable. But parent `:215` asserts one uniform mapping ("worker 未安装、启动失败、握手失败、协议不兼容或熔断时…给 `ROOT_WORKER_UNAVAILABLE` 与修复入口"), while the amendment explicitly negates it ("引导失败分阶段细分（`ROOT_WORKER_BOOTSTRAP_FAILED` ≠ `ROOT_WORKER_UNAVAILABLE` ≠ `ROOT_WORKER_PROTOCOL_MISMATCH` ≠ `ROOT_WORKER_HANDOFF_FAILED`）", line 198; CUJ 3 line 69). The `≠` makes this a direct contradiction, and `:215` appears in no list row. Executing WP0 literally leaves the approved parent asserting a reason-code taxonomy the amendment declares wrong — the exact "fourth partial account" failure mode of prior B1/critic B3, narrowed to one clause but not closed. Parent `:104`'s first half ("以 `ROOT_WORKER_UNAVAILABLE` 等稳定原因码") survives because of "等" but its code mapping deserves the same treatment in the existing `:104` row. Fix: one row for `:215` (map each failure class to its code), and the invariant becomes satisfiable again.

### Major

**M1 — Plan-side contradicted lines are reached only by a catch-all, not by the "per-line" list.**
*Affected scope:* 废止清单 plan rows (lines 120–125), catch-all line 127, WP0 item 2 (line 279) vs. plan `:79/:80/:105` (`docs/superpowers/plans/2026-12-04-root-worker.md`).
*Rationale:* Enumerated plan rows cover `:17/:19/:28/:38/:56/:99/:129/:130/:137`. Still contradicted and unnamed: `:80`'s `RootWorkerResult(taskId, workerTaskId, generation, state, exitCode, stdout, stderr, …)` (inline output vs. spool/FD + "小段内联尾", line 184 / item 34); `:105`'s `RootWorkerIdentityVerifier.verify(uid, androidUser, signingCertificate)` (replaced wholesale by the `(uid) → (user, signer set)` resolver, item 18); `:79`'s single `deadlineElapsedRealtime` (three-tier model, line 180). "（计划侧修订统一覆盖 Task 1–4。）" (line 127) and "接口块改四元键与九状态" (line 279) gesture at these but neither satisfies a "每一行都必须出现在本清单" check — a diff reviewer will flag them. Either add three rows or downgrade the invariant to type-level ("每类矛盾") and make the exhaustive check part of WP0's diff self-check.

**M2 — The bounded-registry mitigations push unboundedness into the tombstone store and silent loss into ledger rotation, re-opening rule 3's resubmission hazard.**
*Affected scope:* §2 line 184 (sidecar / tombstone / TTL / "禁止静默丢失"), line 168 (台账 "保留上限与轮转"), decision table rule 3 (line 174), "永不重放写操作" (line 178).
*Rationale:* Rule 3 is the *only* sanctioned path back to "允许重新提交", and its premise is "证明未入册" — inferred from `query → null` + `ackRecorded=true` + same instance. That inference is sound only if every enrolled key keeps answering with a record or a tombstone for as long as any ledger entry can consult it. But sidecars die at "结果 TTL", tombstones have **no stated lifetime or bound** (so "有界注册表" is achieved by moving unbounded state into the tombstone index), and the ledger itself rotates ("保留上限与轮转") — and "禁止静默丢失" (line 184) covers spool TTL only, not ledger rotation dropping an unclassified entry. Sequence that breaks it: App dead past sidecar TTL and tombstone expiry → `query → null` → rule 3 → a completed write is declared "从未入册（提交失败）,允许重新提交" — the precise write-replay hazard this whole section exists to prevent (same defect class as critic B2.1). Also pin "交付即删" (line 184) to the **output file only**: if it covers the terminal sidecar, rule 3 loses its last witness immediately after delivery. Fix: state the retention ordering (tombstone ≥ ledger ≥ sidecar TTL), give tombstones an explicit lifetime with its own mapped decision-table outcome, and base rule 3 on a positive never-enrolled proof (worker-side enrollment sequence), not on null-inference.

**M3 — Write classification at `lastObservedState=ACCEPTED` is unsound and contradicts the document's own conservative rule.**
*Affected scope:* nine-state table `INTERRUPTED` row (line 161), decision table rule 4 (line 175), CUJ 2 (line 63) vs. lines 142 and 186 ("写 ⇒ `OUTCOME_UNKNOWN`").
*Rationale:* `lastObservedState` is updated "在每次观测到迁移时" (line 168) — observations lag transitions. A short write can go `ACCEPTED → RUNNING → SUCCEEDED` entirely between observations, die with the worker, and still be classified `INTERRUPTED` by rule 4 ("`=ACCEPTED` ⇒ `INTERRUPTED`"). Two consequences: (i) a completed write is mislabeled, violating CUJ 1's "可证终态…如实显示"; (ii) the same lost write gets `OUTCOME_UNKNOWN` if reconciliation fails N times (line 142) or revocation is confirmed (line 186), but `INTERRUPTED` if a `null` answer happens to arrive with an instance change — two verdicts for one truth, exactly the divergence class this document exists to kill. `ACCEPTED`-seen does not prove non-execution. Fix: for writes and non-idempotent reads, apply the document's own rule ("写 ⇒ `OUTCOME_UNKNOWN`", lines 142/186) whenever ownership is lost without a terminal record, regardless of `lastObservedState`; reserve `INTERRUPTED` + resend rights for registered idempotent reads (and, if desired, writes with positive proof of non-dispatch).

**M4 — `opClass` vocabulary is inconsistent between the ledger schema and every classification clause, and the declared "会话" class has no cell anywhere.**
*Affected scope:* line 168 ("opClass（幂等读/写/会话）") vs. lines 161–162, 173–176 ("写/非幂等读" vs. "幂等读") and line 182 ("会话不支持 App 重启后重挂（台账按决策表分类）").
*Rationale:* The schema registers three classes; the rules classify into "幂等读" vs "写/非幂等读" — "非幂等读" is not a registered class, and "会话" is given no decision-table cell despite sessions being explicitly routed to that table (line 182) and the table claiming "有序、两两互斥，逐格测试" (line 170). A cell-by-cell test cannot close against a class domain the table never enumerates. Fix: one class domain used everywhere (e.g., 幂等读 / 非幂等读 / 写, with 会话 classified explicitly — presumably as write-like, never reattached), and add the session cells to rules 2/4/5.

**M5 — `SELF_SUPERSEDED` takeover invariant collides with the bounded `RECONNECTING` endpoint and asserts a proof ("旧实例被证明消失") with no proof mechanism.**
*Affected scope:* line 142 ("新 daemon 在旧实例退出（或其全部任务已落终态）前不注册…；App 在旧实例被证明消失前不重分类（保持 `RECONNECTING`）") vs. same line ("`RECONNECTING` 终点：连续 N 次对账失败或确认 Root 撤权后按 opClass 终定…窗口有界").
*Rationale:* During a slow or hung takeover the old daemon is alive (so nothing is "proven gone") and unresponsive (so reconciliation fails). Either `RECONNECTING` never ends — violating "窗口有界" — or the N-failure rule terminal-izes (`写 ⇒ OUTCOME_UNKNOWN`) and the old daemon then finishes and the new daemon serves a real terminal record that contradicts the already-final classification. Both rules were introduced by the same fix batch and have no precedence. Separately, "被证明消失" is asserted without defining the proof (old-binder `DEAD_OBJECT`? instance probe by the new daemon? `DeathRecipient`?). Fix: one precedence rule (e.g., during a pending takeover the N-counter pauses or "proven gone" reduces to a defined binder-liveness check) and one sentence defining the proof and its owner.

### Minor

**m1 — `:100` row is mislabeled.** The row "`design_draft.md:100`（阶段 3 文件清单）" (line 112) quotes text that lives at parent `:200`; parent `:100` is the lifecycle paragraph ("worker 独立于界面生命周期运行…"). The quote anchor works and the document says line numbers are reference-only (line 107), but Goal 1 (line 29) and WP0 item 1 (line 278) propagate the wrong number into the edit list. Rename to `:200` in all three places.

**m2 — Reason-code namespace violates its own prefix convention.** §4 (line 198) declares `ROOT_WORKER_*` for connection/bootstrap and `ROOT_WORKER_CALLER_*` for identity — the latter is indistinguishable by prefix from the former; `CANCEL_UNCONFIRMED`, `RESULT_EXPIRED`, `STALE_GENERATION` (items 16–17) match no declared prefix. The mapping table will paper over this, but the "统一命名空间（前缀约定…）" claim is self-inconsistent as written.

**m3 — `SELF_SUPERSEDED` is both a worker state and a reason code.** Plan `:56` row (line 123) and item 20 add it to `RootWorkerStatus`; §4 (line 198) calls it a "独立语义码". Pick one, or state explicitly that status carries a reason field and which carries it.

**m4 — N1 residue in §0.** Line 75 declares "机制细目…整理在 `docs/XIAOLE_ARCHITECTURE.md`，此处只保留边界原则与信任链要求" and then enumerates the mechanism catalogue (`RootServerMain`、`systemMain`、注册名、`AppObserver`…) in the same sentence, again in 证据指针 (line 136). Either say the inline enumeration *is* the evidence pointer (and drop the "此处只保留" claim) or move it.

**m5 — Residual-scan gate ambiguity.** Goal 2 (line 30) gates on "已知残留清零" while line 202 mandates three-way output "而非零命中门槛". If the scan finds true residuals beyond the known three, is 阶段 1 blocked? State the gate explicitly (recommended: true residuals must reach zero regardless of origin; the allowlist is the only exemption).

**m6 — `DetachedTaskSupervisor` `sh` count will drift.** Line 194 / item 42 say "`sh` 回退一处"; the repo has two `sh` starts (`:399` launcher, `:492` the `su`-pair fallback at `:490/:492`). The substance is right (both `sh` paths are non-privileged and correctly excluded), but a hand count beside a "grep 权威清单" rule is the rot pattern m1/N2 already demonstrated.

**m7 — Two work breakdowns persist (M5 residue).** WP0–WP6 in this document and Task 1–8 File Maps in the plan both enumerate files; the grep-authoritative rule (line 194) covers call sites only. §5's "逐文件见实施计划" (line 200) is ambiguous — the superpowers plan covers only root-worker work, not WP1/WP5. One inventory per concern (design = decisions/exits; plan = files) would finish what the grep rule started.

### Questions

**Q1 — How is "旧实例被证明消失" established and by whom?** (Feeds M5.) Candidate proofs: `DEAD_OBJECT` on the old binder, a pid/lock handshake between daemons, or `AppObserver`-driven exit. The takeover invariant is unimplementable until one is named.

**Q2 — Where do tombstones live (memory or sidecar dir) and how long do they outlive the ledger's rotation?** (Feeds M2.) If a daemon instance idles out, its in-memory tombstones vanish; the next instance is a new `workerInstanceId` (rule 4), which is fine — but only if rule 3 is never reached against stale keys with expired tombstones.

**Q3 — Is user-initiated resubmission intended for a write seen only `ACCEPTED`?** (Feeds M3.) If `INTERRUPTED` on a write is meant to be manually retryable (it is provably safe only if non-dispatch is proven), that collides with "永不重放写操作" unless the proof is specified; if not retryable, say so in the mapping table's "可否重试" column so UX copy cannot drift.

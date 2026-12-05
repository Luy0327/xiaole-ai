# Stage 6（理解测试）报告

* **Target:** `.egm/stage1-3/design_draft.md`（FeatureRange 1–231 + DetailedRange 232–End）
* **Mode:** REVIEW（自足性测试，无文档标准、无 GoldfishContext）
* **Date:** 2026-12-04
* **评审员:** egm-comprehension（原文未改动）

---

#### What this proposes

A design amendment ("设计修正案") that does two things in one development cycle. First it fixes an unimplementable clause in the approved upper design: bootstrap and Binder handoff of a UID-0 root worker daemon are delegated to libsu `RootService` (daemon mode, pinned to `com.github.topjohnwu.libsu:service:5.2.2`), and the deleted "handshake secret" is replaced by a written four-link trust chain (kernel Binder identity, root-only registration, root-only delivery via protected broadcast rendezvous, worker-side signature pinning). Second it completes Phases 1–3 of the 小乐 AI first release: Phase 1 rename-residual cleanup (identifier-aware scan script + allowlist + zero known residuals), Phase 2 five-tab navigation (仪表盘/工作台/工具/安全/我的) with unified `TaskDetail` routing and `DeviceTaskProjection`, and Phase 3 the worker itself — nine-state task lifecycle, App-side submission ledger with reconnect reconciliation (`INTERRUPTED` vs `OUTCOME_UNKNOWN`), bounded in-memory registry with spool/FD results, deadline semantics, revocation fallback, fail-closed reason codes, and full migration of every privileged call site behind a single `RootExecutionGateway` (thin supervisor + subprocess entry points for virtual-display and phone tools). The Detailed Implementation Plan lays out work packages WP0–WP6 with per-file create/modify items, WP0 (document correction) being the first deliverable before any code.

#### How the existing system works, per this document

As described here, the approved upper design (`​.egm/xiaole-ai/design_draft.md`, cited at :98/:150/:201/:219) specifies a one-time handshake over a local socket / inherited FD that exchanges a Binder object, with a handshake secret passed via inherited FD/stdin, and forbids any declared public Service, Intent action or broadcast entry; the amendment argues this path is unimplementable because Binder handles are only translated inside a Binder transaction and SCM_RIGHTS only passes file descriptors. The document also states the three sources of truth disagree: the upper design (socket/FD + secret), the root-worker implementation plan (still testing "secret not in argv"), and the already-written code (Bundle transport, no secret). Today's task semantics are described as broken (registry lives only in worker memory yet "worker death ⇒ INTERRUPTED" is claimed; `TIMED_OUT`/`OUTCOME_UNKNOWN` have no producing code path; no recovery after App restart), and today's privileged execution is a spread of `su`/`app_process` call sites (terminal supervisors, virtual display, phone tools, installers, injection holders) going through `BoundedRootCommandExecutor`, with brand-rename residuals (`etaUiInForeground` etc.) still present and four top-level screens unbuilt.

---

### Findings

**1. Severity: Major**
**Affected Scope**: Lines 62, 146 vs. nine-state table lines 134–145 (`RECONNECTING`)
**Discrepancy**: `RECONNECTING` appears as a task state the user sees ("任务详情显示 `RECONNECTING` 至确认状态", "（`RECONNECTING` 期间显示）") but is absent from the "九状态权威转换表" declared authoritative at line 134. A fresh reader cannot tell whether it is a tenth protocol state, a UI-only display marker over an existing state, or a transient reconciliation phase, nor what state the task is *in* while it is shown. Since the document's core semantic contribution is the state machine ("逐格测试"), an undefined state token inside it is a genuine comprehension gap.

**2. Severity: Minor**
**Affected Scope**: Lines 208, 250, 260, 267, 273, 283, 285, 287, 308, 323 (review citations)
**Discrepancy**: Rationale columns cite review artifacts by opaque IDs — "评审 M8", "M8/评审一致", "评审 B2/M1 收敛解", "评审 M1/inventive #12", "评审 codebase #5", "设计批评 M2", "评审 zoom-out m2", "评审 B1 收敛", "六份评审一致", "Goldfish 收敛" — none of which are defined or linked anywhere in the document. A reader cannot know which reviews these are, where their findings are recorded, or what "M8" or "inventive #12" actually said. The decisions themselves are stated, so comprehension of the plan survives, but every justification referencing them is unverifiable.

**3. Severity: Minor**
**Affected Scope**: Lines 1, 24, 42, 46, 170 (`Eta`)
**Discrepancy**: "Eta" is used as a well-known referent ("不导入 Eta 私有数据、密钥、Root 授权或系统角色", "沿用了 Eta 发布准备的编号", "旧品牌", exemption of `docs/WHY_ETA.md`), but the document never says what Eta is — the predecessor product/brand from which 小乐 AI is renamed/forked can only be inferred from the phrase "独立改名收尾". The mention of `docs/WHY_ETA.md` is a partial pointer, but the nature of Eta (upstream app? prior internal product?) and the relationship "改名" implies are never stated.

**4. Severity: Minor**
**Affected Scope**: Line 158 (`BoundedRootCommandExecutor` "有界执行语义")
**Discrepancy**: The gateway is said to "沿用 `BoundedRootCommandExecutor` 的有界执行语义作为 worker 内执行核", and line 289 retains that semantics after removing `su` startup. The bounds themselves ("统一超时/回收/输出上限") are named but not defined (what timeout, what output cap, what "回收" covers), and the component is an existing-code concept the document never introduces. A reader cannot evaluate what is being preserved.

**5. Severity: Minor**
**Affected Scope**: Line 150 ("注册表任务 = `FIXED_COMMAND`、会话建立、安装操作、取消/查询")
**Discrepancy**: The registry task set includes "取消/查询" (cancel/query), which elsewhere are deadline-exempt *operations* (`TASK_CANCEL`/`TASK_QUERY`, line 148) and control-plane calls, not work items. Whether `TASK_CANCEL`/`TASK_QUERY` themselves occupy registry entries (and if so, with what lifecycle) contradicts or at least blurs the immediately preceding sentence that session ops "不占注册表条目". Ambiguous as written.

**6. Severity: Minor**
**Affected Scope**: Lines 148–150 (deadline vs. terminal session lifetime)
**Discrepancy**: Deadline is said to constrain "执行类操作（`FIXED_COMMAND`、终端会话建立/输入）" and to kill the process group at expiry, yet the very next paragraph says terminal long-session lifetime is governed by `idleTimeout`/`maxLifetime` "与请求 deadline 分离". What a per-request deadline on `TERMINAL_SESSION_INPUT` means (kills the whole session group? just the input call?) and how the two timers interact is not explained.

**7. Severity: Minor**
**Affected Scope**: Lines 172, 314 (`PermissionHealthStore`); line 30, 308 (`ScheduledTaskDetail`)
**Discrepancy**: `PermissionHealthStore` is invoked as the source of "事实" the Security page must reuse ("不造第二份状态源") but what facts it holds is never described; `ScheduledTaskDetail` is to be "吸收" into unified `TaskDetail` without saying what it is (a route? a screen? a model?). Both are project-specific components assumed known.

**8. Severity: Minor**
**Affected Scope**: Lines 132, 316 ("身份后缀"); line 176 ("净室版本"); line 154 (`ROOT_ACCESS_LOST` "语义据此收紧")
**Discrepancy**: Three usages presuppose unstated definitions: "身份后缀" (identity suffix — presumably the `(ownerUid, androidUserId)` portion of the 4-part key, but never shown or named as such, yet made a code-level invariant); "不支持的净室版本" (what "净室版本" means for pre-rename builds of `ai.xiaole.app` is not explained); and `ROOT_ACCESS_LOST` whose semantics are "收紧" relative to a prior definition that exists only in the external upper design (`:104` is cited, but the old meaning is not restated).

**9. Severity: Minor**
**Affected Scope**: Lines 160, 287 (`libxiaole_pty.so`)
**Discrepancy**: The worker "定位 `libxiaole_pty.so` 供 Root 终端会话使用" — the native library's role (PTY allocation? shell bridging?) is never stated; a reader only learns that terminal sessions need it and where it is looked up.

**10. Severity: Question**
**Affected Scope**: Lines 38, 47, 271 (`BakaSU`)
**Discrepancy**: "Android 17 + BakaSU 为理想"、"BakaSU 形态需要" assume the reader knows what BakaSU is (a root manager/su implementation? a KernelSU variant — line 47 says the local environment is "疑似 KernelSU", implying both are comparable backends). Unlike KernelSU/Magisk, the name carries no self-evident meaning and is neither defined nor linked; it is unclear why it is the "ideal" P0 smoke target.

**11. Severity: Question**
**Affected Scope**: Line 259 vs. line 176 (version sequence vs. open Q1)
**Discrepancy**: WP1 item 13 says "versionName/versionCode 口径按 Q1 结论写定", but Q1 (line 46) is explicitly "待作者回答" and Goal 6 (line 33) demands verified honesty. If Q1 is unanswered at execution time, item 13 cannot be completed as written; the plan does not say what to do in that case (block? provisional value?).

No Blocker findings: both ranges are paraphrasable above, the trust chain, state machine, reconnect protocol and migration shape are each explained within the document, and external materials (upper design, root-worker plan) are cited by path as prior context, which satisfies linking.

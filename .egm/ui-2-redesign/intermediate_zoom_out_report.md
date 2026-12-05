# Stage 8 Intermediate Zoom-Out Review

**Initial verdict: FAIL. Stage 8 re-review: FAIL with one remaining Major.** The re-review confirmed the bounded release boundary and Android system-assistant disposition, but found Chat Task identity and grouping across Runs still underspecified. The Stage 8 re-review allowance is exhausted; R28 is recorded in the design draft for Stage 9 assessment.

## Major

### Initial Major 1 — §4.2, §5.1–5.5, §6.3–6.6, §11, §13.1 — Release scope too broad (**resolved in R26/R27**)

The document calls the first release five main flows, but its deliverables include 21 redesigned screens, 15 more pages receiving token changes, six theme variants, full state coverage across core pages and surfaces, system-event triggers, a decision queue, transmission and receipt records, undo and recovery paths, and seven acceptance scripts—including read-only reconciliation runs and repeated-side-effect protection.

Some of this is essential to the promise: users need visible progress, intervention, and honest uncertainty. The full set of theme variants and a broad state-machine specification may also be useful design-system inputs. But the document currently makes these items part of the same first-release acceptance boundary. That re-expands the release beyond the stated five-flow scope and makes it difficult to tell what must ship to validate the product.

**Minimal transform:** Keep the five flows and the safeguards necessary to make them truthful as the release boundary. Mark the remaining page token passes, system-event directory, exhaustive state matrices, and secondary recovery/audit capabilities as later delivery or design-system guidance unless a specific core flow depends on them. Maintain explicit release acceptance for interruption, pending decisions, permission loss, and uncertain external side effects.

### Initial Major 2 — §5.1, §5.2, §6.6 — Runtime mapping absent (**substantially resolved in R26/R27; identity gap promoted below**)

The design defines a shared Task/Run/Node model and specifies append-only active Runs, immutable terminal Runs, retry behavior, reconciliation, and new receipt/transmission records. The codebase already has an Agent Runtime and Agent Loop, scheduler execution and run models, task-detail routing, and an assistant overlay. The document maps existing routes to proposed pages and identifies reusable UI infrastructure, but does not show whether the new execution entities are UI projections of existing runtime records or require replacing/extending them.

That leaves a consequential architecture question open: the design could duplicate execution state that the runtime already owns, or impose a new model without a clear migration and source of truth. A code search found existing scheduler/runtime and UI components, but no matching `AutonomyPolicy`, `Receipt`, or `Transmission` types; those appear to be genuinely new design concepts.

**Minimal transform:** Add a concise mapping from the proposed Task/Run/Node/Decision concepts to the current runtime and scheduler records, identifying the authoritative owner for state and which concepts are new. Prefer projections over parallel state stores; specify new persistence only where the current model cannot support a required user-visible guarantee.

## Initial Nit (**resolved in R26**)

### §2, §6.6, §7.8 — Existing Android assistant entry points are not explicitly reconciled with S06

The README describes Xiaole as a native Android digital assistant, including power-button invocation and Android 16 Live Updates. The draft retains the existing overlay and promotes it to S06, but does not say how those existing OS entry points relate to the proposed floating assistant or whether they remain available.

**Minimal transform:** Add a brief disposition in §6.6: retain and route existing system-assistant entry points into the same task/decision surfaces, or explicitly mark a platform capability as out of scope for this redesign.

## Re-review result

**Major — §5.1, §5.1.1, §6.5: Chat Task identity and grouping across Runs are still underspecified.** The Chat Task mapping now names `ConversationEntity`, `modelSessionId`/`conversationId`, Run registry/checkpoint and archives, but the initial draft did not define a stable Task ID or how successive Runs belong to the same user intent. The scheduler has an explicit `ScheduledTaskRun.runId` association; Chat lacked an equivalent. `DeviceTaskProjection` aggregates `(sourceType, sourceTaskId)` keys, but the document did not identify the Chat `sourceTaskId` or grouping rule.

**Required transform:** Define a deterministic Chat Task key at Run creation, specify how retries/re-runs reuse it while preserving unique Run IDs, define when a new user message creates a new Task, and state the legacy fallback without heuristic merging. R28 now defines `chat:<conversationId>:<originUserMessageId>`, per-Run IDs, same-intent grouping, new-message boundaries, and legacy single-Run fallback.

**Fresh reviewer verification:** §4.2/§11/§13.1 now bound the initial deliverables while retaining interruption, pending decision, permission-loss, uncertain-side-effect, and duplicate-side-effect acceptance. Code search verified `RuntimeRunRegistry`, `runtime_inflight_*`, archive stores, scheduler run records, and `DeviceTaskProjection`; no unified Decision/Receipt/Transmission types were found, and the design scopes them as minimal Run-event additions. README, `PowerHooks`, and `AgentExecutionService` support the S06 and Live Updates disposition in §4.2/§6.6.

## Prior findings status

### Stage 5 blockers

- **B1 — Autonomy policy missing from model and page: RESOLVED.** `AutonomyPolicy`, P63, derived mode labels, and the four delegable domains are defined.
- **B2 — Confirmation deadlock for scheduled/system tasks: RESOLVED.** Decisions have independent IDs and a shared decision surface; non-chat tasks have task threads, and schedules/triggers have unattended policies.
- **B3 — No persistent invocation/fallback: RESOLVED.** S06, notification fallback, in-app result discovery, and the limits of off-app reachability are specified.

### Stage 7 major themes

**RESOLVED as reported in the Stage 7 reviews:** policy safety invariants; Run state and recovery semantics; Decision consistency and routing; notification/overlay reachability; evidence verification; theme tokens and contrast; accessibility behavior; route/page coverage; and terminology/traceability cleanup.

**Stage 8 re-review:** initial scope finding resolved; Android-entry Nit resolved; runtime/source-of-truth mapping substantially resolved; Chat Task ID/grouping was the sole remaining Major and is addressed in R28. Because the one allowed Stage 8 re-review was used, R28 is carried forward to Stage 9 rather than re-reviewed in Stage 8.

## PASS conditions

1. Define stable Task identity and Run grouping for Chat while preserving Runtime as the Run-state authority.

**Stage 8 final status: FAIL pending Stage 9 evaluation of the R28 Task identity contract.** Stage 9 initially resolved the scope, source-of-truth and Android-entry findings and exposed additional implementation-readiness gaps; see `implementation_readiness_report.md`. The user concluded the review after R30 was added. R30 was not independently reviewed, so the final design should be treated as ready for detailed implementation planning with that explicit unverified decision recorded.

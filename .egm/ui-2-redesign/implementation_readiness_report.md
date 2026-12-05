# Stage 9 — Implementation Readiness Review

**Target:** `.egm/ui-2-redesign/design_draft.md` (DetailedRange; full design)

## Reviewer status

| Reviewer | Status |
|---|---|
| egm-implementation-readiness | completed |
| egm-codebase-details | completed |
| egm-style | completed |

## Findings

### Major — Chat Task identity needed a one-message boundary and explicit acceptance

**Scope:** §5.1.1 and §13.1.

One origin message could otherwise be interpreted as creating multiple Tasks. The acceptance criteria also needed to verify identity reuse and legacy grouping. R28 now defines one Chat Task per persisted user message, keeps decomposed/parallel work within its Nodes, distinguishes edits to the saved message from sending a new message, and tests same-message reruns, edited submissions, equal-content new messages, and legacy single-Run fallback.

### Blocker — Scheduled Task policy was incorrectly described as existing

**Scope:** §4.2, §6.6, §7.4.

`ScheduledTask` has schedule, delivery, session, capability and failure-related fields, but no policy for waiting on a Decision versus skipping an occurrence. Existing `SKIPPED` applies to schedule/misfire behavior. R29 now describes the policy as a new `ScheduledTask` field with an old-record migration default of “wait and remind,” and explicitly separates it from misfire handling.

### Major — Existing Runtime checkpoint does not cover scheduled handoffs

**Scope:** §5.1.1, §5.2, §6.5, §7.4, §13.1.

`AgentRunCheckpointStore.start` currently rejects handoffs whose source is not Agent UI; scheduled handoffs use a different source. Merely storing a Decision ID on `ScheduledTaskRun` would not let Runtime continue the original Run at the correct point. R29/R30 now require extending the existing Runtime checkpoint for scheduled handoffs, atomically persisting the Decision event and continuation cursor before notifying UI/Scheduler, and resolving a decision idempotently. `ScheduledTaskRun` stores only waiting state and a Decision ID reference. On restart, Scheduler requests continuation of the same runId; a missing or invalid checkpoint becomes “result unknown” and must not replay the occurrence. Acceptance now covers process restart, same-run continuation, no duplicate dispatch, later distinct occurrences, and checkpoint-loss behavior.

### Major — Projection sample had no production integration

**Scope:** §5.1.1.

`DeviceTaskProjection` exists but repository search found no production construction or call site. R29 now describes it as an unused projection example; connecting an inbox to it is new integration work.

### Nits — Task edit wording and schedule test timing

**Scope:** §5.1.1, §13.1.

The existing chat edit path replaces message content while retaining its persisted message ID; R28 now states that exact behavior and tests it. The schedule acceptance now uses the current minimum 5-minute interval and a 15-minute observation window with explicit device/network conditions.

## Codebase evidence

- `AgentAppState.dispatchMessageToConversation` assigns persistent user message IDs; the normal edit path preserves the original ID, and response regeneration creates a new Run ID for the existing user turn.
- `AgentRuntimeWire.RunRequest` currently carries runId and conversation/session information but no Task ID or origin user-message ID; checkpoint/result/archive propagation is therefore new implementation work.
- `AgentRunCheckpointStore.start` accepts Agent UI handoffs only; scheduled handoffs are separate.
- `ScheduledTask` and `ScheduledTaskRun` have no unattended Decision policy or pending Decision fields; migration defaults and pending-state handling are new work.
- `DeviceTaskProjection` stores/deduplicates source keys, but currently has no production call site.

## Disposition

R28–R30 resolve the reported design gaps in the current draft. The review is **not an implementation plan**: exact code file allowlists, migration SQL/versioning, method signatures, test names and phase-by-phase build checkpoints belong in the detailed implementation plan after the design document is approved.

**Stage 9 review verdict: PASS after the first remediation pass (R28/R29).** A subsequent reviewer follow-up identified one remaining Major on durable scheduled-Run continuation and restart acceptance. R30 was incorporated into the final draft at the user's direction, but was not independently re-reviewed. The user chose to conclude the review; implementation planning should treat the scheduled checkpoint/continuation contract as a required, not yet independently validated design decision.

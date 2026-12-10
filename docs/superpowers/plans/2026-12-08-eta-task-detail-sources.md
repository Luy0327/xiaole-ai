# Eta Task Detail Sources Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let scheduled, chat, and system inbox tasks open one source-aware task detail screen backed only by their existing runtime facts.

**Architecture:** Add a focused detail-state loader that resolves one `(sourceType, sourceTaskId[, runId])` against existing repositories and stores, producing a UI projection without creating another task store. Keep the current scheduled detail behavior and render chat/system tasks through the shared quiet detail structure as read-only content; route related pending decisions to the existing `DecisionDetail`.

**Tech Stack:** Kotlin, Jetpack Compose, AndroidX Navigation Compose, Room-backed existing runtime stores, JUnit/Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-08-eta-task-detail-sources-design.md`; visual constraints: `docs/superpowers/specs/2026-12-08-eta-ui-visual-motion-spec.md`.

## Global Constraints

- Do not extend the pending-decision persistence contract; show only the existing six fields and use existing checkpoint authority.
- Do not add a task table, parallel run/task state, task report route, or invented status/progress.
- Scheduled details retain current controls; chat/system details are read-only and have no schedule edit, delete, enable/disable, stop, or rerun controls.
- Use existing `ScheduledTaskRepository`, `AgentRunCheckpointStore`, `AgentRuntimeResultStore`, `AgentRunArchiveStore`, `AgentRuntimeClient`, and `AgentActionReceiptStore` facts/APIs.
- Preserve result acknowledgement semantics; opening a detail must not acknowledge/remove a result or archive.
- Follow `2026-12-08-eta-ui-visual-motion-spec.md`: muted existing tokens, regular spacing/radius/type tokens, aligned grouped rows, no neon, decorative glow, card piles, or ungrounded animation.
- Reuse `ScaffoldPage`, shared detail layout and existing Miuix controls; preserve font scaling and 48dp interactive targets.
- Do not stage or commit changes unless separately requested.

## Review Focus

- Same `sourceTaskId` may exist in different source types; source type and optional run identity must prevent cross-source collisions. Pin with a detail-loader collision test.
- Chat task IDs may group multiple runs; select and order only records belonging to the requested task, and honor an explicit runId when present. Pin grouped and explicit-run resolution in loader tests.
- Active, completed-but-unacknowledged, and archived forms of one run may overlap; choose the authoritative current fact without losing pending decisions or completion result. Pin merge precedence and checkpoint lookup behavior.
- Missing/corrupt checkpoint or archive must become a visible unavailable/missing state, not a false empty success or guessed state. Pin missing/corrupt source fixtures in loader tests.
- Scheduled details have established destructive and execution controls; conditionalizing the page must leave these intact while removing them from chat/system. Pin existing scheduled detail interaction and read-only semantic checks.

---

## File Map

- Create `app/src/main/kotlin/ai/xiaole/app/ui/state/TaskDetailLoader.kt`: resolve existing source records into a detail-specific projection and related decision identity.
- Create `app/src/main/kotlin/ai/xiaole/app/ui/model/TaskDetailUiState.kt`: stable UI states (`Loading`, `Ready`, `Missing`, `Unavailable`) and common summary/timeline/receipt data; no repository references.
- Modify `app/src/main/kotlin/ai/xiaole/app/ui/navigation/AppRoute.kt`: add an optional run identity only if required by collision tests; keep defaults for current route callers and serialization.
- Modify `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt`: route all non-decision inbox tasks to `TaskDetail`; pass route identity and detail actions.
- Modify `app/src/main/kotlin/ai/xiaole/app/ui/screens/taskdetail/TaskDetailScreen.kt`: preserve scheduled behavior; render shared read-only chat/system state and handle loading/missing/unavailable states.
- Modify `app/src/main/kotlin/ai/xiaole/app/ui/screens/inbox/TaskInboxScreen.kt` only if the current click contract needs to distinguish direct decision opening from opening the task detail; default behavior remains direct-to-decision for waiting decisions.
- Create `app/src/test/kotlin/ai/xiaole/app/ui/state/TaskDetailLoaderTest.kt`: source selection, collisions, active/completed/archive, checkpoint, receipts, and missing/corrupt state.
- Extend route serialization tests and existing UI smoke tests (or add a focused TaskDetail Compose test in the nearest existing test package) for scheduled preservation and read-only source actions.

## Task 1: Define and Test the Source-Aware Detail Projection

**Files:**
- Create: `app/src/main/kotlin/ai/xiaole/app/ui/model/TaskDetailUiState.kt`
- Create: `app/src/main/kotlin/ai/xiaole/app/ui/state/TaskDetailLoader.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/state/TaskDetailLoaderTest.kt`

**Interfaces:**
- Consumes: `TaskInboxSource`, `TaskInboxTask`, `AgentRunCheckpointStore.Checkpoint`, `AgentRuntimeWire.CompletedRun`, `AgentRunArchiveStore.ArchivedRun`, `AgentActionReceipt`.
- Produces: `TaskDetailUiState` with `Loading`, `Ready`, `Missing`, and `Unavailable`; a pure resolver accepting source type, source task ID, optional run ID, and supplied fact lists for unit testing.

- [x] **Step 1: Write failing resolver tests**
  - `chatSourceDoesNotResolveSameIdFromSystemOrScheduledSource`: only the `chat` record is considered for a `chat` request even if scheduled/system records have the same ID.
  - `explicitRunIdSelectsRequestedRunInsideGroupedChatTask`: for two chat runs sharing the task ID, an explicit runId selects that run; no explicit ID selects the latest `createdAt` record deterministically.
  - `activeRunProjectsRunningWithoutInventedProgress`: maps active phase and timestamp; does not invent percentage or step count.
  - `completedResultTakesPrecedenceOverArchivedSummaryForSameRun`: carries real completion result and preserves unacknowledged acknowledgement metadata.
  - `pendingCheckpointSuppliesOnlyExistingDecisionFields`: related unresolved checkpoint decision is exposed by ID, task/run IDs, action scope, reject behavior; absent fields remain absent.
  - `missingArchiveAndCorruptCheckpointAreNotReportedAsSuccessfulEmptyDetail`: missing data maps to missing/unavailable respectively, never a fabricated successful detail.
  - `receiptsAreScopedByTaskAndOrderedNewestFirst`: only task-associated receipts are included and order is deterministic.
- [x] **Step 2: Run the tests and verify they fail**

Run: `scripts/proot-gradle.sh --no-daemon :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.state.TaskDetailLoaderTest'`

Expected: compilation/test failure because the detail projection and resolver are not implemented.

- [x] **Step 3: Implement the pure state and resolver**

Define the resolver in `TaskDetailLoader.kt` over explicit input collections so precedence and source isolation are deterministic and independently testable. Keep Android I/O out of the pure resolver; add only a small context-loading wrapper if the root cannot call existing synchronous stores safely.

- [x] **Step 4: Run the resolver tests and verify they pass**

Run: `scripts/proot-gradle.sh --no-daemon :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.state.TaskDetailLoaderTest'`

Expected: all `TaskDetailLoaderTest` tests pass, zero failures.

## Task 2: Route Inbox Tasks to Source-Aware Detail

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/navigation/AppRoute.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/screens/inbox/TaskInboxScreen.kt` only when necessary for click semantics.
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/navigation/AppRouteSerializationTest.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/app/TaskDetailNavigationTest.kt` (create if no existing root navigation test can assert this behavior).

**Interfaces:**
- Consumes: Task 1 `TaskDetailUiState` and pure resolver; existing route `TaskDetail(sourceType, sourceTaskId)`.
- Produces: route identity sufficient to open the correct task/run, preserving old serialized route data and call sites through an optional defaulted property if required.

- [x] **Step 1: Add failing route/callback tests**
  - `taskDetailRouteRoundTripsOptionalRunId`: old route payload without runId still decodes; a route with runId round-trips exactly.
  - `nonDecisionInboxChatAndSystemTasksNavigateToTaskDetail`: chat/system ordinary tasks push source-aware detail, rather than switching to conversation/archive.
  - `waitingDecisionInboxItemStillOpensDecisionDetail`: a waiting decision remains a direct route to the existing decision screen.
  - `scheduledInboxTaskKeepsScheduledDetailRoute`: scheduled tasks keep the existing scheduled task detail entry.
- [x] **Step 2: Run focused tests and verify failure**

Run: `scripts/proot-gradle.sh --no-daemon :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.navigation.AppRouteSerializationTest' --tests 'ai.xiaole.app.ui.app.TaskDetailNavigationTest'`

Expected: new navigation behavior assertions fail before wiring.

- [x] **Step 3: Wire the task-detail route in `AgentAppRoot.kt`**

Preserve the explicit pending-decision branch. For ordinary chat/system inbox records, push `AppRoute.TaskDetail` with source and task identity, and include runId only when needed to disambiguate grouped runs. Keep existing scheduled task routing unchanged. Do not ACK results or alter archive/result records merely because the detail opens.

- [x] **Step 4: Run navigation tests and verify pass**

Run: `scripts/proot-gradle.sh --no-daemon :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.navigation.AppRouteSerializationTest' --tests 'ai.xiaole.app.ui.app.TaskDetailNavigationTest'`

Expected: all route and inbox-to-detail navigation tests pass, zero failures.

## Task 3: Render the Shared Detail Structure and Verify UI Boundaries

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/screens/taskdetail/TaskDetailScreen.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt` to supply detail state/load/retry/decision callbacks.
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/screens/taskdetail/TaskDetailScreenTest.kt` (or extend existing `AppThemeAndScreensTest` if that is the established test boundary).
- Modify: `docs/superpowers/specs/2026-12-08-eta-task-detail-sources-design.md` only if implementation narrows an already specified optional behavior; do not widen scope silently.

**Interfaces:**
- Consumes: Task 1 state model; Task 2 route; existing `TaskDetailScreen` scheduled callbacks and `DecisionDetail` route.
- Produces: one visual task detail with scheduled controls retained and chat/system source content read-only.

- [x] **Step 1: Add failing UI behavior tests**
  - `scheduledDetailStillShowsExistingControlAndEditActions`: scheduled route keeps the existing run/stop, edit, enable and history behavior.
  - `chatDetailShowsSummaryTimelineReceiptsAndPendingDecision`: only the projection’s actual fields are rendered; decision action opens the existing decision route.
  - `systemDetailIsReadOnly`: no schedule edit/delete/enable/run/stop/rerun controls are present.
  - `missingAndUnavailableDetailsKeepBackActionVisible`: source failure states explain missing/unavailable and preserve a visible back action.
  - `detailLayoutUsesGroupedRowsWithoutNestedCardPiles`: shared summary, timeline and receipts maintain one page margin, consistent row rhythm and no card-within-card stack.
- [x] **Step 2: Run UI tests and verify they fail**

Run: `scripts/proot-gradle.sh --no-daemon :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.screens.taskdetail.TaskDetailScreenTest'`

Expected: the new source-specific UI assertions fail before the screen is source-aware.

- [x] **Step 3: Render the shared detail structure**

Use the project’s existing `ScaffoldPage`, Miuix rows/cards and the long-term visual spec. Keep scheduled-only configuration and controls under an explicit scheduled source branch. For chat/system render status and metadata, timeline, available checkpoint decision and associated receipts only when present. Keep the detail read-only; let its decision action navigate to the existing decision detail. Model missing/unavailable states explicitly; do not turn absent data into an empty successful state.

- [x] **Step 4: Run screen tests and verify pass**

Run: `scripts/proot-gradle.sh --no-daemon :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.screens.taskdetail.TaskDetailScreenTest'`

Expected: all source-specific detail UI tests pass, zero failures.

## Task 4: Final Verification

**Files:** no additional files; verify the Task 1–3 changes.

- [x] Run Kotlin compilation.

Run: `scripts/proot-gradle.sh --no-daemon :app:compileDebugKotlin`

Expected: `BUILD SUCCESSFUL`.

- [x] Run combined regression tests serially, including navigation, TaskDetailLoader, scheduled task detail, and Compose screen tests.

Run: `scripts/proot-gradle.sh --no-daemon :app:testDebugUnitTest --tests 'ai.xiaole.app.ui.navigation.*' --tests 'ai.xiaole.app.ui.state.TaskDetailLoaderTest' --tests 'ai.xiaole.app.ui.screens.taskdetail.TaskDetailScreenTest' --tests 'ai.xiaole.app.ui.app.AppThemeAndScreensTest'`

Expected: `BUILD SUCCESSFUL`, all selected XML suites have zero failures/errors.

- [x] Run `git diff --check` and scan modified product/UI files for forbidden route fallthrough, schedule controls on chat/system, hard-coded color values, and obsolete five-tab/dashboard symbols. Report the exact verification outcome; leave the workspace uncommitted.

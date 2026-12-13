# Global UI Unification Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Align the first high-visibility Xiaole screens with the Lumen Glass v2 visual system while preserving behavior and navigation.

**Architecture:** Keep Miuix as the low-level glass and platform integration layer, but move page-level typography, surfaces, spacing, controls, and responsive geometry behind Lumen semantic components. Stabilize the shared page shell first, then migrate the screenshot-mapped screens and side pane.

**Tech Stack:** Kotlin, Jetpack Compose, Miuix Glass, Robolectric, JUnit.

**Spec:** `docs/design-new/UI_GLOBAL_UNIFICATION_SPEC.md`

## Global Constraints

- Preserve all routes, actions, state models, persistence, permissions, and user-facing copy.
- Use `Lumen.colors`, `LumenType`, `LumenSpace`, `LumenRadius`, and `LumenZ` for page-level visual decisions.
- Keep MiuiX only at the glass/platform boundary; do not delete legacy components in this plan.
- Use `apply_patch` for source edits and add focused tests before production changes.
- Do not touch unrelated DSH worktree changes.

### Task 1: Establish Shared Page Primitives

**Files:**
- Create: `app/src/main/kotlin/ai/xiaole/app/ui/design/LumenPagePrimitives.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/design/LumenTokens.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/design/LumenPagePrimitivesTest.kt`

**Interfaces:**
- Consumes: `Lumen.colors`, `LumenType`, `LumenSpace`, `LumenRadius`, existing Compose `Modifier` and `RowScope`.
- Produces: `LumenPageSection`, `LumenSettingRow`, `LumenActionRow`, `LumenSectionLabel`, and `LumenPageContentPadding` for the first-batch screens.

- [ ] **Step 1: Write failing tests**

  Add tests that prove the shared spacing and row semantics expose a stable title, summary, and action slot, and that the page padding resolves to the compact/medium/expanded token values without negative widths.

- [ ] **Step 2: Run the focused tests and confirm the expected failure**

  Run `scripts/full-test.sh --tests "ai.xiaole.app.ui.design.LumenPagePrimitivesTest"`.

  Expected: compilation or unresolved-reference failure because the new primitives do not exist yet.

- [ ] **Step 3: Implement the minimal primitives**

  Add the shared composables with stable minimum heights, Lumen text styles, semantic colors, tokenized padding, and explicit `contentDescription`/role behavior for action controls. Keep them page-level and avoid exposing MiuiX visual types in their signatures.

- [ ] **Step 4: Run the focused tests and confirm they pass**

  Run `scripts/full-test.sh --tests "ai.xiaole.app.ui.design.LumenPagePrimitivesTest"`.

- [ ] **Step 5: Review the diff for scope**

  Confirm only the new primitives, token additions, and their tests changed; leave the existing legacy components untouched.

### Task 2: Normalize the Shared Page Shell

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/components/ScaffoldPage.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/components/AdaptiveTopAppBar.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/components/TopBarButtons.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/layout/AdaptivePageLayout.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/layout/AdaptivePageLayoutTest.kt`

**Interfaces:**
- Consumes: Task 1 page padding and surface tokens, existing `ScaffoldPage` callers, and existing Miuix backdrop support.
- Produces: One consistent secondary-page shell with a stable top-bar height, title transition, horizontal content boundary, and bottom inset behavior.

- [ ] **Step 1: Add failing geometry tests**

  Extend `AdaptivePageLayoutTest` with compact/medium/expanded content-boundary cases and a bottom-padding case that proves the last row remains above navigation insets.

- [ ] **Step 2: Run the focused layout tests and confirm the expected failure**

  Run `scripts/full-test.sh --tests "ai.xiaole.app.ui.layout.AdaptivePageLayoutTest"`.

  Expected: the new assertions fail against the current page-boundary behavior.

- [ ] **Step 3: Implement shell normalization**

  Route `ScaffoldPage` content through the shared Lumen page padding, make the back button and action buttons use the same touch target and tint, and ensure top-bar backdrop activation follows list scroll state without drawing an extra opaque band over the first content item.

- [ ] **Step 4: Run the focused layout tests and confirm they pass**

  Run `scripts/full-test.sh --tests "ai.xiaole.app.ui.layout.AdaptivePageLayoutTest"`.

- [ ] **Step 5: Compile the app module**

  Run `./gradlew :app:compileDebugKotlin` and inspect the complete output for Compose or Miuix API errors.

### Task 3: Migrate Screenshot-Mapped Settings Screens

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/screens/settings/SettingsScreen.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/screens/dashboard/AutonomyPolicyScreen.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/screens/memory/AgentMemoryScreen.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/screens/settings/SettingsGroupingTest.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/screens/memory/AgentMemoryScreenScopeTest.kt`

**Interfaces:**
- Consumes: Task 1 primitives and Task 2 shell; existing state/action callbacks remain unchanged.
- Produces: Tokenized settings, autonomy, and memory pages with explicit section surfaces, stable row layout, and no direct page-level MiuiX preference styling.

- [ ] **Step 1: Add failing semantic assertions**

  Extend the existing settings and memory tests to assert the section labels remain present, the action labels remain discoverable, and long summaries do not remove their control semantics.

- [ ] **Step 2: Run the focused screen tests and confirm the expected failure**

  Run `scripts/full-test.sh --tests "ai.xiaole.app.ui.screens.settings.SettingsGroupingTest" --tests "ai.xiaole.app.ui.screens.memory.AgentMemoryScreenScopeTest"`.

  Expected: the new semantics fail before migration because the current preference components do not expose the required row structure consistently.

- [ ] **Step 3: Migrate the screen visuals**

  Replace direct page-level MiuiX text/card/preference visuals with `LumenPageSection`, `LumenSettingRow`, `LumenActionRow`, `LumenCard`, and existing Lumen controls. Preserve all action callbacks, dialogs, and state branching.

- [ ] **Step 4: Run the focused screen tests and confirm they pass**

  Run `scripts/full-test.sh --tests "ai.xiaole.app.ui.screens.settings.SettingsGroupingTest" --tests "ai.xiaole.app.ui.screens.memory.AgentMemoryScreenScopeTest"`.

- [ ] **Step 5: Compile and review direct legacy imports**

  Run `rg -n "MiuixTheme\.textStyles|top\.yukonga\.miuix\.kmp\.basic\.(Card|BasicComponent|ArrowPreference|SwitchPreference)"` on the three migrated files and confirm no page-level visual imports remain.

### Task 4: Migrate Companion Screens

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/screens/companion/CompanionOverviewScreen.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/screens/companion/CompanionRelationshipScreen.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/screens/companion/CompanionPersonMemoryScreen.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/screens/companion/CompanionOverviewScreenTest.kt`

**Interfaces:**
- Consumes: Task 1 primitives and Task 2 shell; existing companion UI states and navigation callbacks.
- Produces: Consistent overview, relationship, and person-memory cards/rows that handle empty state, long labels, search chips, and action buttons without clipping.

- [ ] **Step 1: Add failing semantic checks for empty and populated states**

  Extend `CompanionOverviewScreenTest` to assert the overview title, each navigation target label, and the empty-state message remain visible in the same composition.

- [ ] **Step 2: Run the focused companion test and confirm the expected failure**

  Run `scripts/full-test.sh --tests "ai.xiaole.app.ui.screens.companion.CompanionOverviewScreenTest"`.

  Expected: the added semantic checks fail against the current scattered preference/card hierarchy.

- [ ] **Step 3: Migrate companion page visuals**

  Use the shared section and row primitives, replace hardcoded page padding and MiuiX text styles, constrain chip rows to available width, and give recall/test/save actions stable minimum sizes.

- [ ] **Step 4: Run the focused companion test and confirm it passes**

  Run `scripts/full-test.sh --tests "ai.xiaole.app.ui.screens.companion.CompanionOverviewScreenTest"`.

- [ ] **Step 5: Run the settings/memory screen regression set**

  Run `scripts/full-test.sh --tests "ai.xiaole.app.ui.screens.settings.*" --tests "ai.xiaole.app.ui.screens.memory.*"`.

### Task 5: Fix the Conversation Side Pane Geometry

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppShell.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/components/pane/ConversationSidePaneScaffold.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/ui/components/pane/ConversationPanePanel.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/components/pane/ConversationPaneMotionTest.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/ui/components/pane/ConversationPanePanelTest.kt`

**Interfaces:**
- Consumes: existing `conversationPaneMotion`, `AdaptiveLayoutMetrics`, and pane state callbacks.
- Produces: A side pane that respects the measured viewport, keeps the foreground content within bounds, and never exposes an accidental hard vertical crop during open/close transitions.

- [ ] **Step 1: Add failing width and clipping regression assertions**

  Extend the pane tests for a compact viewport and a medium viewport to assert the opened pane width never exceeds the available width and the foreground page starts at the pane boundary.

- [ ] **Step 2: Run the focused pane tests and confirm the expected failure**

  Run `scripts/full-test.sh --tests "ai.xiaole.app.ui.components.pane.ConversationPaneMotionTest" --tests "ai.xiaole.app.ui.components.pane.ConversationPanePanelTest"`.

  Expected: the new viewport assertions fail with the current fixed-width placement behavior.

- [ ] **Step 3: Implement bounded pane measurement**

  Derive the pane width from the current constraints and the existing metrics, clamp it to the viewport minus the minimum visible content width, and use one measured width for anchors, drag progress, and placement. Preserve the existing gesture and navigation callbacks.

- [ ] **Step 4: Run the focused pane tests and confirm they pass**

  Run `scripts/full-test.sh --tests "ai.xiaole.app.ui.components.pane.ConversationPaneMotionTest" --tests "ai.xiaole.app.ui.components.pane.ConversationPanePanelTest"`.

- [ ] **Step 5: Compile the app module**

  Run `./gradlew :app:compileDebugKotlin`.

### Task 6: Regression, Audit, and Handoff

**Files:**
- Modify: `docs/design-new/UI_COMPONENT_GUIDELINES.md` if the shared primitive API changes.
- Modify: `docs/design-new/UI_GLOBAL_UNIFICATION_SPEC.md` with completed scope and any remaining gaps.

**Interfaces:**
- Consumes: all completed tasks and their focused tests.
- Produces: Verified build/test evidence and a non-destructive cleanup inventory for a later approval.

- [ ] **Step 1: Run the targeted UI regression suite**

  Run `scripts/full-test.sh --tests "ai.xiaole.app.ui.design.*" --tests "ai.xiaole.app.ui.layout.*" --tests "ai.xiaole.app.ui.screens.settings.*" --tests "ai.xiaole.app.ui.screens.memory.*" --tests "ai.xiaole.app.ui.screens.companion.*" --tests "ai.xiaole.app.ui.components.pane.*"`.

- [ ] **Step 2: Run the complete unit-test suite**

  Run `scripts/full-test.sh` and record the exit status and failure count.

- [ ] **Step 3: Run the release artifact contract check if the build output changed**

  Run `python3 scripts/check_release_artifact_contract.py` and report any pre-existing environment failure separately from UI changes.

- [ ] **Step 4: Audit legacy visual references without deleting them**

  Run `rg -n "MiuixTheme\.textStyles|top\.yukonga\.miuix\.kmp\.basic\.(Card|BasicComponent|ArrowPreference|SwitchPreference)|\.padding\([^)]*[0-9]+\.dp" app/src/main/kotlin/ai/xiaole/app/ui/screens app/src/main/kotlin/ai/xiaole/app/ui/components` and save the remaining candidate list for user review.

- [ ] **Step 5: Review the final diff and report evidence**

  Run `git status --short`, `git diff --stat`, and the relevant test commands again before claiming completion. Do not commit or delete unrelated worktree changes.

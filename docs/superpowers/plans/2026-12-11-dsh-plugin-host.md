# DSH Plugin Host Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a UI-independent DSH plugin host core that validates plugin packages, manages private profiles, and runs DSH Node plugins through Linux/PRoot.

**Architecture:** Keep third-party code outside the Android process. Parse DSH package metadata in Kotlin, persist profile state under app-private storage, and emit a structured Linux command plan consumed by the existing terminal execution boundary. Keep UI integration out of this phase.

**Tech Stack:** Kotlin, Android app-private files, `org.json`, JUnit 4, existing Linux/PRoot command builder.

**Spec:** `docs/superpowers/specs/2026-12-11-dsh-plugin-host-design.md`

## Global Constraints

- No UI changes in this phase.
- No `.toolpkg` or `.txplugin` support in this phase.
- Never execute third-party plugin code in the Android process.
- Preserve existing user changes and do not delete legacy code without explicit approval.
- Keep DSH profile operations testable without a live Linux rootfs.

### Task 1: Define DSH Plugin Models and Manifest Parser

**Files:**
- Create: `app/src/main/kotlin/ai/xiaole/app/agent/plugin/dsh/DshPluginModels.kt`
- Create: `app/src/main/kotlin/ai/xiaole/app/agent/plugin/dsh/DshPluginManifestParser.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/agent/plugin/dsh/DshPluginManifestParserTest.kt`

**Interfaces:**
- Produces `DshPluginManifest`, `DshPluginClientDeclaration`, `DshPluginBundleDeclaration`, and structured validation failures.
- Consumes a package root and its `package.json`; does not access Android services.

- [x] Write failing tests for valid DSH bundle/client manifests.
- [x] Write failing tests for missing entry, unsafe relative path, malformed `dsh` declaration, and unsupported engine.
- [x] Run the focused test and confirm it fails for missing production types.
- [x] Implement the parser and path/manifest validation.
- [x] Run the isolated parser tests and confirm they pass.

### Task 2: Add Private Profile Store

**Files:**
- Create: `app/src/main/kotlin/ai/xiaole/app/agent/plugin/dsh/DshPluginProfileStore.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/agent/plugin/dsh/DshPluginProfileStoreTest.kt`

**Interfaces:**
- Produces profile metadata and installed plugin records with install/enable/disable/remove operations.
- Consumes a caller-provided private root directory and parsed manifests.

- [x] Write failing tests for install, enable, disable, remove, and restart-safe persistence.
- [x] Run the focused test and confirm it fails.
- [x] Implement atomic JSON state persistence with safe profile directories.
- [x] Run the isolated profile-store/editor tests and confirm they pass.

### Task 3: Build DSH Linux Command Plan

**Files:**
- Create: `app/src/main/kotlin/ai/xiaole/app/agent/plugin/dsh/DshPluginRuntime.kt`
- Create: `app/src/main/kotlin/ai/xiaole/app/agent/plugin/dsh/DshPluginCommandPlan.kt`
- Create: `app/src/main/kotlin/ai/xiaole/app/agent/plugin/dsh/DshPluginProfileManifestEditor.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/agent/plugin/dsh/DshPluginRuntimeTest.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/agent/plugin/dsh/DshPluginCommandPlanTest.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/agent/plugin/dsh/DshPluginProfileManifestEditorTest.kt`

**Interfaces:**
- Produces structured install/list/enable/disable/remove/start command plans and execution results.
- Consumes `TerminalExecutionContext` and profile paths; delegates Linux wrapping to `ProotCommandBuilder`.

- [x] Write failing tests for quoted profile paths, isolated `DSH_HOME`, and lifecycle command plans.
- [x] Run the focused tests and confirm they fail.
- [x] Implement command-plan generation with fixed executable arguments and shell quoting through existing helpers.
- [x] Add the smallest existing terminal hook required to execute a plan without adding UI.
- [x] Run isolated command-plan tests and confirm they pass.

### Task 4: Provision the DSH Linux Profile

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/agent/terminal/linux/LinuxPackageProfiles.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/agent/terminal/linux/AlpineEnvironmentPaths.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/agent/terminal/linux/AlpineEnvironmentInstallerTest.kt`

**Interfaces:**
- Produces a `dsh` Linux package profile depending on the existing Node profile.
- Installs a pinned pnpm and DSH CLI version inside the Linux rootfs, never on Android PATH.

- [x] Write failing tests for the DSH profile dependency, packages, and marker revision.
- [x] Run the focused test and confirm it fails.
- [x] Implement the profile and activation script.
- [ ] Run the focused Linux profile tests; blocked by the pre-existing `Ui2TypeScale` unit-test compilation failure.

### Task 5: Wire Application-Private Runtime Access

**Files:**
- Create: `app/src/main/kotlin/ai/xiaole/app/agent/plugin/dsh/DshPluginRuntimeFactory.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/agent/plugin/dsh/DshPluginRuntimeFactoryTest.kt`

**Interfaces:**
- Produces an application-scoped DSH plugin runtime rooted in `Context.filesDir`.
- Consumes the selected Linux distribution/backend without changing existing terminal defaults.

- [x] Write failing tests for deterministic private paths and missing Linux environment reporting.
- [x] Run the focused test and confirm it fails.
- [x] Implement factory/path wiring.
- [ ] Run the factory test; Android unit-test compilation is blocked by the pre-existing `Ui2TypeScale` failure.

### Task 6: Document and Verify the Core

**Files:**
- Modify: `docs/TECHNICAL.md`
- Modify: `README.md`
- Modify: `README_EN.md`

- [x] Add a concise architecture note describing DSH plugin runtime prerequisites and boundaries.
- [x] Run isolated core tests and the debug APK build.
- [ ] Run the full unit-test task; blocked by the pre-existing `Ui2TypeScale` failure.
- [x] Inspect the final diff for unintended cleanup or stale design references.

**Validation note:** `scripts/proot-gradle.sh :app:assembleDebug` passes. The isolated pure-JVM DSH tests pass (`12/12` core tests and `2/2` command-plan tests). The full Android unit-test compilation remains blocked by `app/src/test/kotlin/ai/xiaole/app/ui/components/Ui2TypeAndDensityTest.kt` referencing the already-deleted `Ui2TypeScale`; those unrelated user changes were preserved.


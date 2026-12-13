# Unified Memory and Reflect Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Reuse authorized event sources and verified facts for an explicit, single-call `memory_reflect` answer, while preserving lightweight recall; the local rules router is shadow-only in v1 and generated conclusions are never persisted.

**Architecture:** Domain stores remain authoritative. Existing sources/policy provide bounded event candidates; atoms provide fact candidates. A local classifier records shadow-only routing metrics; it has no automatic Reflect path in v1. An explicit `memory_reflect` call performs one no-tools Provider completion, validates cited candidate references and current source state, then returns an ephemeral answer.

**Tech Stack:** Kotlin, Room, Coroutines, existing `MemoryRecallService`, `MemorySummaryModel`, `AgentProviderClient`, structured memory tools, Robolectric/JUnit.

**Spec:** `docs/superpowers/specs/2026-12-12-unified-memory-and-reflect-design.md`

**Execution:** Native inline in the current workspace, as selected for the preceding implementation work.

## Global Constraints

- Preserve existing owner, source, evidence, revision, retention, consent, RRF, embedding, MMR and recall-budget behavior.
- Events remain EVENT candidates, not user facts. Reflect output is not written to atoms, proposals, summaries, observations, injection logs or other persistent memory.
- V1 explicitly exposes `memory_reflect`; `MemoryReflectRouter` is shadow-only and cannot auto-upgrade a request or trigger Provider requests. This is a real release-mode product behavior: automatic rule routing remains disabled unless separately approved in a future release.
- The Reflect service makes at most one Provider completion per invocation; this budget excludes the Agent's normal model calls that decide to invoke the tool and render its result. Reflect completion has no tools and no retry.
- Existing domain consent does not permit remote event transmission. Implement a separate per-owner `reflect_remote_events` consent, default false, with explicit localized controls.
- When Reflect is remote and this consent is off, it may include only active, valid facts whose current revision has valid direct evidence from a non-event `xiaole_conversation` source with `speaker=user` and matching owner. Exclude event sources and atoms with event evidence; this is a direct-evidence check, not a semantic/causal independence claim.
- Required authorization-revocation/retention cleanup may run before candidate selection, as an existing memory-policy side effect. Distinguish it from `memory_reflect` storage writes: the Reflect executor itself never writes generated answer/claims or invokes unrelated memory mutation APIs.
- Final validation rechecks owner/scope, atom revision/state, source identity/version, consent and expiry; stale or unsupported claims are removed.
- If remote-event consent is off, allow only atom references with current direct non-event `xiaole_conversation`/user evidence; omit every event-supported claim. If consent is revoked mid-completion, discard any affected event-backed claim; if all claims are affected, return insufficient-evidence status.
- Long-term observation is out of scope and its exclusive experiment has been removed. Preserve shared recall/source/revision fixes, local embedding, pre-existing UI work and attachments.
- Mixed uncommitted changes are present. Never revert whole files, stage unrelated changes or clean user work.
- Follow the project cleanup rule: inspect deprecated/dead code, list candidates, and do not remove unrelated candidates without confirmation.

## Review Focus

- Event-derived facts cannot bypass remote-event consent through a FACT type label (Task 2/4 provenance tests).
- Authorization/source expiry during Provider completion removes affected claims and text (Task 4 race test).
- Duplicate explicit Reflect calls in one turn do not issue a second Provider request; normal `memory_search` remains lightweight (Task 5 call-count test).
- Invalid JSON, forged references, prompt-injection text, oversized input, timeout and cancellation fail closed without persisting results (Task 4 parser tests).
- Scheduled/background/compact runs, absent current user intent, owner switch, and read-only character scope cannot invoke Reflect or leak results (Task 5 invocation tests).

## File Responsibilities

- **Cleanup only:** remove observation-only files/strings/migration/actions, and observation fragments from shared files. Preserve `activeSnapshot`, stale atom filtering, embedding fixes, RRF and unrelated UI changes.
- Add the explicit remote-event consent control in the existing Memory Workbench source-consent group, not a new route; local event-domain consent remains independent.
- Modify `data/db/memory/MemoryDao.kt` and `MemoryRepository.kt`: bounded source/fact query and validation helpers; do not create a general event journal without Phase 1 proving it necessary.
- Add `agent/memory/reflect/ReflectTypes.kt`, `MemoryReflectRouter.kt`, `MemoryReflectService.kt` for candidates, shadow route, claim schema and single-call orchestration.
- Add `"memory_reflect"` to `StructuredMemoryToolCatalog.TOOL_NAMES`, executor dispatch, its explicit memory write-classification/read-only guard, and `AgentToolCatalog.appendTo` schema tests; modify `StructuredMemoryToolExecutor.kt`, `AgentLocalTools.kt`, `AgentRuntimeRunExecutor.kt`, `StructuredMemoryToolContext.kt` for explicit tool and current-user/turn context. It does not perform DB writes, but the tool is owner/read-only gated as a high-impact memory action.
- Consent UI/action belongs beside existing per-owner domain toggles in `AgentMemoryScreen.kt`, `AgentMemoryStore.kt`, `AgentMemoryUiState.kt`, `AgentUiActions.kt`, `AgentAppRoot.kt` and the three locale resource files. Default false; update per owner; no new route.
- Modify `agent/model/provider/AgentProvider.kt` only if a request purpose is needed to enforce tools/web/custom-body disabled; test all supported request builders.
- Tests are synthetic and live beside router/service/tool/repository/provider code. No production user memory is loaded in test fixtures.

下列源代码路径均相对于 `app/src/main/kotlin/ai/xiaole/app/`；测试路径相对于 `app/src/test/kotlin/ai/xiaole/app/`。

### Task 1: Remove cancelled observation experiment

**Files:** Delete `agent/memory/observations/MemoryObservationTypes.kt`, `MemoryObservationIdentity.kt`, `MemoryObservationService.kt`, `data/db/memory/MemoryObservationEntities.kt`, `MemoryObservationDao.kt`, `data/repository/memory/MemoryObservationRepository.kt`, `ui/screens/memory/MemoryObservationsCard.kt`, their dedicated tests/resources/docs/plans. Edit mixed `XiaoleDatabase.kt`, `MemoryTypes.kt`, `MemoryRecallService.kt`, `StructuredMemoryPrompt.kt`, `MemoryRepository.kt`, `AgentMemoryUiState.kt`, `AgentUiActions.kt`, `AgentMemoryStore.kt`, `AgentAppRoot.kt`, screen/scope tests to remove observation-only hunks. Preserve embedding entity/41→42 migration and generic recall concurrency fixes.

- [x] Add/retain tests proving shared atom revision recheck after inference and all existing local embedding fallback behavior; confirm these tests do not mention observation DTOs.
- [x] Run the affected `MemoryRecallServiceTest` and local embedding repository tests before cleanup; pre-cleanup compile was blocked because `activeSnapshot` was missing after observation cleanup, and observations remained in `StructuredMemoryToolExecutor`. The failure was repaired without deleting the shared revision recheck; the clean re-run is recorded under Task 1 final verification.
- [x] Remove only the observation-owned hunk from each mixed file; Room remains version 42 with 41→42 embedding migration and no observation tables.
- [x] Search production/tests/resources/docs for `MemoryObservation`, `memory_observations`, the canceled actions and `MIGRATION_42_43`; allowed exceptions are cancellation/history documentation and unrelated Android screen-observation APIs.
- [x] Run recall, embedding, memory store scope and migration tests; expected unchanged behavior and no observation references in product code.

### Task 2: Candidate source contract and remote-event exclusion

**Files:** `MemoryDao.kt`, `MemoryRepository.kt`, `CompanionMemoryPolicyRepository.kt`; new `ReflectTypes.kt`; tests `MemoryReflectCandidateRepositoryTest.kt`.

**Produces:**
- `ReflectRef` sealed/data representation for `Fact(atomId, revision)` and `Event(sourceId, sourceType, sourceKey, versionHash)`.
- `ReflectCandidateSnapshot(owner, facts, events, remoteEventsConsented, providerLocal, fingerprint)`; `remoteEventsConsented` is per-owner explicit user consent and `providerLocal` is a fail-closed classification derived from `ModelConfig` (`providerSourceType`/`authMode` plus supported local-runtime registry), never inferred merely from host-looking URL text.
- `suspend candidates(owner, query, remoteEventsConsented, providerLocal): ReflectCandidateSnapshot` and `suspend revalidate(snapshot, refs): Set<ReflectRef>`.
- `suspend setRemoteEventConsent(owner, enabled)`; UI action updates only this per-owner consent.

- [x] RED tests: remote consent defaults false and is isolated per owner; when false, remote candidate set contains no event sources; local provider candidate set includes only currently enabled/unexpired owner events.
- [x] RED tests for remote fact provenance: an atom with companion_event evidence in its current revision is excluded even if `memory_kind=fact`; a fact with direct evidence from a current matching-owner `xiaole_conversation`/`speaker=user` source and no event evidence is allowed. This proves source typing, not semantic causation.
- [x] RED tests for consent revocation between snapshot and validation, changed conversation owner binding, and a real but out-of-snapshot fact ref; existing source/policy suites cover domain opt-out, retention expiry, superseded/forgotten sources, source identity/owner scoping, content versions and corrected atom revisions.
- [x] Implement per-owner consent get/set (default false), save only when the user changes the setting, expose through the existing memory source-consent panel, and keep it independent of domain enable/auto-accept. Implement provenance-aware candidate queries. Reuse `CompanionMemoryPolicyRepository.maintain` for required revocation/expiry cleanup before candidate selection; never log source bodies.
- [x] Revalidate candidate refs after model completion against DB and current policy; provider-local classification is fail-closed if unknown.
- [ ] Run candidate/source/policy tests and existing source deletion/owner tests; expected no changes to `memory_atoms` or source authority beyond existing cleanup.

### Task 3: Shadow router and explicit tool contract

**Files:** new `agent/memory/reflect/MemoryReflectRouter.kt`; modify `StructuredMemoryToolCatalog.kt`, `StructuredMemoryToolExecutor.kt`, `AgentLocalTools.kt`, `AgentRuntimeRunExecutor.kt`; tests router/catalog/invocation.

**Consumes:** Task 2 `ReflectCandidateSnapshot` and `ReflectRef`.
**Produces:** `MemoryReflectRouter.classify(prompt): ReflectRouteDecision` where decisions are `LIGHT_RECALL`, `REFLECT`, or `EXPLICIT_REFLECT_REQUIRED`; shadow observation has a redacted reason/category and no execution side effect.

- [x] RED pure tests for broad/time-span/synthesis queries vs direct fact/source questions and ambiguous prompts; shadow classification must never call a Provider or alter ordinary recall output.
- [x] RED catalog tests: `memory_reflect` only exists for writable chat; schema bounds query/focus/time range and additionalProperties=false.
- [x] Trace current `originUserPrompt`, operation, conversation and owner to the tool executor; tool checks current chat + addressed user message + origin intent; scheduled/compact/tool-result/background callers have no writable chat context and cannot invoke it.
- [x] Implement explicit tool in `TOOL_NAMES`, `WRITE_TOOLS`, executor dispatch and JSON schema; do not add an internal `memory_reflect` alias. No automatic router execution in v1.
- [x] Deduplicate per logical chat task by `(conversationId, AgentUiHandoffPayload.taskIdOrFallback(runId), ownerKey)` in active in-memory run/session state. Duplicate tool calls return a deterministic already-used result; no DB/cache persistence or result text. Distinct origin user message has a distinct task ID. Scheduled/non-UI runs cannot invoke Reflect.
- [x] Run router/catalog/invocation tests and existing tool catalog/permission tests; memory_search tests remain unchanged.

### Task 4: Single-call Reflect service and citation validation

**Files:** new `agent/memory/reflect/MemoryReflectService.kt`; modify Provider request purpose only as needed; tests service and each Provider request builder.

**Consumes:** Task 2 snapshot/revalidation; Task 3 explicit current-turn invocation context.
**Produces:** `suspend reflect(snapshot, query, focus, turnKey): ReflectResult`, containing answer and only claims with validated refs. Result is ephemeral; this service performs at most one completion and the Agent's normal pre/post-tool model calls are outside its budget.

- [x] RED tests: exactly one completion; no tools, hosted web search, custom body or arbitrary provider options; valid JSON/ref projection; malformed JSON, unknown ref, unsupported personal claim, oversized input/output rejected.
- [x] RED race tests: remote event consent revoked, event expires/deletes, or fact revision changes while the completion is blocked, covered by candidate repository revalidation tests; invalid refs and ungrounded claims do not appear in returned output.
- [x] RED cancellation/timeout behavior is handled by `withTimeout`, cancellation propagates, failures return an explicit typed failure, and service contains no DB write API.
- [x] Build a bounded prompt from selected candidates with stable request-scoped `F:<atom>:<revision>` and `E:<source>:<version>` tokens; source content is delimited as untrusted data. Model cannot choose owner/ref IDs or invoke tools.
- [x] Parse strict JSON `{answer, claims:[{text,support_refs,confidence_label,time_scope?}]}`. Only keep references present in the snapshot and still valid after final recheck. If claims have no remaining support, return insufficient-evidence status; never return raw unvalidated completion text. Returned answer is constructed only from validated claim texts.
- [x] Use existing `MemorySummaryModel`/current Provider no-tools completion once. No dedicated Provider purpose required; title-purpose policy test proves no tools, hosted search, custom body, or extra body are inherited.
- [x] Run service, source and Provider tests; expected one completion max and zero generated-content persistence.

### Task 5: Turn projection, shadow metrics, regression and delivery

**Files:** modify tool result projection / Agent result formatting as required; add Reflect invocation/format tests; update Reflect documentation.

- [x] Project validated claims/references locally to the current tool result; answer text is synthesized only from validated claim text. No second model call; unknown/invalid claims omitted and insufficient evidence returns local memory-search fallback plus explanation.
- [x] Router output is coarse route class/reason only; no persistent metrics, full query, event body or personal fact text are recorded.
- [x] Test duplicate task invocation is deduped in run memory; distinct origin messages use distinct task IDs. Consent revocation and owner binding change reject stale refs. No result text persists.
- [x] Add tool tests for no-current-user prompt, ordinary direct-fact intent, scheduled operation and read-only scope; explicit tool requires chat + nonblank current-user intent.
- [x] Run the focused memory/source/provider/tool/runtime/owner-scope/migration regression set, `git diff --check`, and `:app:assembleDebug`. The review-fix run passed (18 named test classes; `BUILD SUCCESSFUL`, 34 actionable tasks); debug assembly passed (`BUILD SUCCESSFUL`, 40 actionable tasks). This is not a full-suite claim. The review fallback RED test failed first as expected and then passed in the post-fix suite.
- [x] Produce a manual device acceptance checklist for explicit invocation, remote-consent off/on, source withdrawal, provider failure, latency/token usage and confirming no Reflect output survives restart: `docs/MEMORY_REFLECT_ACCEPTANCE.md`.
- [x] Final cleanup audit: no cancelled observation symbols in production, tests or resources; Room remains v42 with only the shared 41→42 embedding migration; preserved RRF/embedding/shared recall fixes, unrelated UI redesign changes and all attachments. Other modified UI/audit files were intentionally not changed by this plan.

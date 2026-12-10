# Unified Memory Phase 1 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Persist role life/growth/journal/dream events as traceable, idempotent `experience` memories that appear in the existing owner-scoped recall path without replacing domain storage.

**Architecture:** Reuse `memory_sources` as evidence storage by adding a dedicated `companion_event` source type and an atomic source-ingestion method. A narrow event-memory repository writes an `experience` atom linked to that source with a deterministic operation key. Companion domain repositories remain authoritative and call the memory bridge best-effort only after their domain write succeeds; event speaker/type keeps these sources out of the external-user assertion extractor.

**Tech Stack:** Kotlin, Room, existing `MemorySourceRepository`/`MemoryRepository`, coroutines, Robolectric/JUnit, Gradle.

**Spec:** `docs/superpowers/specs/2026-12-09-unified-cognitive-memory-design.md`

## Global Constraints

- Owner keys remain `assistant` or `character:<id>`; an event and its source/atom must have the same owner.
- Existing companion domain rows/files stay authoritative; memory stores a sourced, recallable projection, not a replacement.
- Event IDs are deterministic and retries must not create duplicate sources, atoms, or changes.
- No raw screen/image/audio data, exact location, credentials, or device/health payloads enter this Phase 1 adapter.
- `companion_event` sources must not be accepted by the current `MemorySourceBatchExtractor`, which only accepts `speaker == "external"`.
- Memory ingestion is best-effort after a successful domain write; failure to index memory must not roll back a journal, plan completion, or growth event.
- All verification uses the repository’s glibc/proot test path: `scripts/full-test.sh --tests '<class>'`.

## Review Focus

- Same event retried after process interruption — pin to stable source ID, operation ID, and one active experience atom.
- Same immutable event ID arrives with changed content — reject it without changing the original source or atom; corrections require a new source event.
- Owner mismatch — pin to rejection before any source or atom is written.
- Assistant-authored diary/event data — pin attribution to the current role, never `subject=user` or `speaker=user`.
- Sensitive or oversized event summary — pin fail-closed rejection while the authoritative domain write remains successful.

## Files and Responsibilities

- Modify `app/src/main/kotlin/ai/xiaole/app/data/db/memory/MemoryEntities.kt`: register the `companion_event` source type.
- Modify `app/src/main/kotlin/ai/xiaole/app/data/repository/memory/MemorySourceRepository.kt`: create bounded, idempotent companion-event evidence sources.
- Create `app/src/main/kotlin/ai/xiaole/app/data/repository/memory/CompanionMemoryEventRepository.kt`: capture source evidence and write the linked experience atom.
- Modify `app/src/main/kotlin/ai/xiaole/app/data/repository/companion/CompanionGrowthRepository.kt`: best-effort indexing for committed life/growth events.
- Modify `app/src/main/kotlin/ai/xiaole/app/data/repository/companion/CompanionLifeRepository.kt`: best-effort indexing after diary/dream persistence.
- Test source ingestion in `app/src/test/kotlin/ai/xiaole/app/data/repository/memory/MemorySourceRepositoryTest.kt`.
- Create `app/src/test/kotlin/ai/xiaole/app/data/repository/memory/CompanionMemoryEventRepositoryTest.kt`.
- Extend `app/src/test/kotlin/ai/xiaole/app/data/repository/companion/CompanionLifeRepositoryTest.kt` for domain-write independence and role attribution.
- Extend `app/src/test/kotlin/ai/xiaole/app/agent/memory/core/MemoryRecallServiceTest.kt` to prove an ingested experience is recallable only for its owner.

## Roadmap After Phase 1

1. Phase 2: connect together-session end/progress and creative-project milestones through the same event repository; add stable event IDs and ownership tests for file-backed project data.
2. Phase 3: add query-intent/layer routing and recall traces while preserving the common permission, freshness, confidence, and budget gates.
3. Phase 4: redesign the memory workbench around event timeline, source evidence, layer, confidence, conflicts, correction, confirmation, and forgetting.
4. Phase 5: evaluate consent/retention separately before any screen/image/device/location/health persistence; until approved, keep these sources temporary and non-persistent.

---

### Task 1: Add typed companion-event evidence ingestion

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/db/memory/MemoryEntities.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/repository/memory/MemorySourceRepository.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/data/repository/memory/MemorySourceRepositoryTest.kt`

**Interfaces:**
- Produces: `suspend fun captureCompanionEvent(owner: MemoryOwnerKey, eventId: String, eventType: String, content: String, occurredAt: Long): String?` on `MemorySourceRepository`; returns stable active source ID, or `null` when invalid/sensitive.
- Source row contract: `sourceType = companion_event`, `speaker = companion_event`, `sourceKey = sha256(eventId)`, metadata includes bounded `event_type`; content is trimmed and bounded to 4,000 characters. Event IDs are immutable: identical retries are idempotent; changed content under an existing event ID is rejected, so corrections require a new source event.

- [ ] **Step 1: Write failing repository tests**

Add tests asserting: first capture returns a source; repeated identical capture returns the same source with one row; changed content under the same ID is rejected and leaves the original unchanged; different owner yields isolated source rows; blank/oversized/sensitive content returns null; stored speaker/type are `companion_event`.

- [ ] **Step 2: Run RED**

Run: `scripts/full-test.sh --tests 'ai.xiaole.app.data.repository.memory.MemorySourceRepositoryTest'`
Expected: new API is unresolved and the targeted suite fails to compile.

- [ ] **Step 3: Implement the source type and idempotent capture**

In `MemorySourceRepository`, validate event type against a fixed allowlist (`plan_completed`, `journal`, `diary`, `dream`, `anniversary`, `relationship_change`, `together`, `game`, `milestone`, `creative_progress`); reject invalid input. Under one Room transaction, hash the event ID, check forgotten-source state, return the existing source for identical content, reject a changed content hash for an existing immutable event ID, otherwise insert a deterministic `MemorySourceEntity`. Do not change the general external-source extractor contract.

- [ ] **Step 4: Run GREEN**

Run: `scripts/full-test.sh --tests 'ai.xiaole.app.data.repository.memory.MemorySourceRepositoryTest'`
Expected: all source repository tests pass.

- [ ] **Step 5: Commit the independently testable source-ingestion slice**

```bash
git add app/src/main/kotlin/ai/xiaole/app/data/db/memory/MemoryEntities.kt app/src/main/kotlin/ai/xiaole/app/data/repository/memory/MemorySourceRepository.kt app/src/test/kotlin/ai/xiaole/app/data/repository/memory/MemorySourceRepositoryTest.kt
git commit -m "feat(memory): capture companion events as evidence sources"
```

### Task 2: Write owner-scoped experience memories from events

**Files:**
- Create: `app/src/main/kotlin/ai/xiaole/app/data/repository/memory/CompanionMemoryEventRepository.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/data/repository/memory/CompanionMemoryEventRepositoryTest.kt`

**Interfaces:**
- Consumes: Task 1 `MemorySourceRepository.captureCompanionEvent(...)`.
- Produces: `suspend fun record(owner: MemoryOwnerKey, eventId: String, eventType: String, content: String, occurredAt: Long, importance: Int = 30): MemoryWriteResult?`.
- The written atom uses `memoryKind = "experience"`, `subject = "character"`, `predicate = eventType`, `dimension = eventType`, `sourceIds = listOf(sourceId)`, `evidence = [full bounded source span]`, and deterministic `operationKey = "companion-event:<eventId>"`. It never uses `subject = "user"`.

- [ ] **Step 1: Write failing tests**

Cover committed experience with evidence/source linkage; same event replay does not duplicate active atoms; the resulting atom is searchable/recallable under the same owner; a different owner cannot read it; rejected source does not create an atom; `speaker == companion_event` is not passed into `MemorySourceBatchExtractor`.

- [ ] **Step 2: Run RED**

Run: `scripts/full-test.sh --tests 'ai.xiaole.app.data.repository.memory.CompanionMemoryEventRepositoryTest'`
Expected: class/method is not defined and test compilation fails.

- [ ] **Step 3: Implement `CompanionMemoryEventRepository`**

Inject `MemoryRepository` and `MemorySourceRepository` for tests; provide a `get(context)` factory for production. Capture the event source, then write one `experience` atom with confidence `1.0`, clamped importance, event type as predicate/dimension, and source-span evidence. Return null if the source is rejected; otherwise return the `MemoryWriteResult` so callers can observe indexing without coupling it to their domain transaction.

- [ ] **Step 4: Run GREEN**

Run: `scripts/full-test.sh --tests 'ai.xiaole.app.data.repository.memory.CompanionMemoryEventRepositoryTest'`
Expected: all event-memory repository tests pass.

- [ ] **Step 5: Commit the event-to-memory slice**

```bash
git add app/src/main/kotlin/ai/xiaole/app/data/repository/memory/CompanionMemoryEventRepository.kt app/src/test/kotlin/ai/xiaole/app/data/repository/memory/CompanionMemoryEventRepositoryTest.kt
git commit -m "feat(memory): persist companion events as experiences"
```

### Task 3: Connect committed life and growth events

**Files:**
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/repository/companion/CompanionGrowthRepository.kt`
- Modify: `app/src/main/kotlin/ai/xiaole/app/data/repository/companion/CompanionLifeRepository.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/data/repository/companion/CompanionGrowthRepositoryTest.kt`
- Test: `app/src/test/kotlin/ai/xiaole/app/data/repository/companion/CompanionLifeRepositoryTest.kt`

**Interfaces:**
- Consumes: Task 2 `CompanionMemoryEventRepository.record(...)`.
- Produces: each successfully persisted growth event and diary/dream entry attempts exactly one memory event using the same owner and stable domain ID. Add a final injectable `suspend (MemoryOwnerKey, String, String, String, Long, Int) -> Unit` indexing callback with a default that delegates to `CompanionMemoryEventRepository.record`; the callback is best-effort after domain persistence, and Room/domain success must not depend on indexing.

- [ ] **Step 1: Write failing integration tests**

For growth `add`, assert the domain row remains committed and a same-owner `experience` atom cites the generated growth event ID when indexing succeeds. Replay that event ID through the event recorder and assert no duplicate atom. For diary and dream, assert their memory event type is distinct (`diary`/`dream`), owner is the role owner, and the atom subject is not `user`. Inject a callback that throws and assert the original domain write still succeeds.

- [ ] **Step 2: Run RED**

Run: `scripts/full-test.sh --tests 'ai.xiaole.app.data.repository.companion.CompanionGrowthRepositoryTest' --tests 'ai.xiaole.app.data.repository.companion.CompanionLifeRepositoryTest'`.
Expected: integration assertions fail because domain writes do not yet create experience memories.

- [ ] **Step 3: Wire best-effort adapters**

Add a final callback parameter to both constructors with a default that delegates to `CompanionMemoryEventRepository.get(context).record(...)`, preserving current call sites. In `CompanionGrowthRepository.add`, persist the life event first, then invoke the callback with `eventId`, `kind`, `summary`, `occurredAt`, and `importance`; catch/log indexing failure without changing the returned domain event. In `CompanionLifeRepository.addJournal`, persist the journal first, map `CompanionLifeService.KIND_DIARY` to `diary` and `KIND_DREAM` to `dream`, then invoke the callback with stable `journalId`, bounded content, `occurredAt`, and importance 30; catch indexing failure while returning the stored journal. Do not catch coroutine cancellation.

- [ ] **Step 4: Run GREEN and recall regression**

Run the repository tests and `scripts/full-test.sh --tests 'ai.xiaole.app.agent.memory.core.MemoryRecallServiceTest'`.
Expected: domain writes and memory indexing assertions pass; experience events are recallable through the existing FTS/vector/MMR service only for their owner.

- [ ] **Step 5: Commit the life-event vertical slice**

```bash
git add app/src/main/kotlin/ai/xiaole/app/data/repository/companion/CompanionGrowthRepository.kt app/src/main/kotlin/ai/xiaole/app/data/repository/companion/CompanionLifeRepository.kt app/src/test/kotlin/ai/xiaole/app/data/repository/companion
git commit -m "feat(memory): link life events and journals to recall"
```

### Task 4: Integration verification and safe rollout

**Files:**
- Modify only if required: `app/src/test/kotlin/ai/xiaole/app/agent/memory/core/MemoryRecallServiceTest.kt`
- Modify only if required: `app/src/test/kotlin/ai/xiaole/app/data/db/XiaoleDatabaseMigrationTest.kt`

- [ ] Verify Room schema/build after adding the new `MemorySourceType`; it is a wire value, not a Room column/entity, so this change should not require a DB migration. If Room reports a schema change, add the explicit migration and migration test before proceeding.
- [ ] Verify that external adapter disable/forget behavior does not treat `companion_event` as a ColorOS source; companion events have no external sync state and are removed through source/atom forget semantics only.
- [ ] Run: `scripts/full-test.sh --tests 'ai.xiaole.app.data.repository.memory.MemorySourceRepositoryTest' --tests 'ai.xiaole.app.data.repository.memory.CompanionMemoryEventRepositoryTest' --tests 'ai.xiaole.app.data.repository.companion.CompanionGrowthRepositoryTest' --tests 'ai.xiaole.app.data.repository.companion.CompanionLifeRepositoryTest' --tests 'ai.xiaole.app.agent.memory.core.MemoryRecallServiceTest'`
Expected: all targeted tests pass with no owner crossing, duplicate event, orphan evidence, or external-extractor regression.
- [ ] Run: `export JAVA_HOME=/data/user/0/ai.antigem/files/usr/lib/jvm/java-25-openjdk && ./gradlew --no-daemon --no-configuration-cache :app:compileDebugKotlin :app:compileDebugUnitTestKotlin`
Expected: exit 0.

## Phase 1 Exit Criteria

- Life/growth/diary/dream events are queryable as sourced experience memories through the existing recall path.
- Domain repositories remain authoritative and succeed even if memory indexing fails.
- Retry is idempotent; immutable event IDs reject content changes; corrections use a new domain event/source; owner isolation is tested.
- No screen/device/media raw data is persisted and no new permission is introduced.
- Phase 2 can reuse the same event repository for Together and creative progress without changing the memory core contract.

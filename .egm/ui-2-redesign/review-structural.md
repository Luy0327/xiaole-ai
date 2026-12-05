# Structural review — UI/UX 2.0 hypothesis

The document is currently a collection of strong principles and feature wishes, not yet one coherent system. Its central concepts—tasks, capabilities, autonomy, risk, confirmation, background execution, and artifacts—have no shared model or precedence rules. The seven-section specification and six deliverables also do not fully cover one another.

## 1. Blocker — No shared task/domain model connects the sections
The AGI task system introduces tasks, nodes, decisions, timelines, artifacts, versions, confidence, and failures, while the background facts introduce conversations, sessions, scheduled jobs, subagents, skills, providers, browser sessions, terminals, and generated media. No section defines how these entities relate. The page map cannot be derived deterministically: designers may independently invent separate task models for chat, schedules, subagents, and tools. Add a domain-model layer before IA and page design: user request → conversation/task → run → node/subtask → decision → artifact/version, plus schedules, capabilities, and autonomy policy. Every subsequent page and state specification must reference these entities.

## 2. Blocker — Capability unlock, task classification, autonomy, and confirmation form an unresolved dependency cycle
Capabilities unlock according to task type, but task type is likely inferred from the capabilities required. Meanwhile high-risk confirmation / allow-all / full automation / auto-detected decision pauses / simple-complex classification have no precedence rule. Requirements: (1) task intent and risk classification must not depend on current UI unlock state; (2) required capabilities resolved from execution plan; (3) unlock state determines availability, not task meaning; (4) precedence matrix risk × autonomy × capability grant × confirmation × allow-all; (5) scope/duration/revocation/exceptions of every grant. No page implements its own interpretation.

## 3. Blocker — The background-first positioning has no notification or ambient-system layer
"Runs in the background without competing for the phone" is the core interaction philosophy, yet the system is centered on an in-app task canvas. The notification→progress→canvas progression is not an optional visual question; it is a missing architectural layer. Add an ambient execution layer between the domain/state model and IA: notification/status surfaces, urgency, aggregation, actions, deep links, approval expiry, background-denied behavior, reconciliation on resume. The canvas is one consumer of this state, not its owner.

## 4. Blocker — The four displayed statuses are not a viable execution state machine
"Running / awaiting confirmation / completed / risk warning" mixes execution states with presentation semantics. Missing: queued, paused, waiting for input/resources, retrying, failed, canceled, partially completed, permission-blocked, offline, background-suspended. "Risk warning" is an attribute coexisting with states, not a state. No distinction among task/run/node/decision/artifact states. Re-execution from a historical node is dangerous without explicit transitions and versioning. Add a hierarchical state-machine layer; keep risk/confidence/health as orthogonal attributes; define branching re-execution preserving immutable history and which run/artifact version is current.

## 5. Major — Task simplicity and decision criticality are undefined, unstable classifications
No criterion distinguishes simple from complex; no rule for a task becoming complex mid-execution. Define initial classification, reclassification events, user override, upgrade/downgrade independently of presentation. Any running task retains a minimal progress+intervention entry even if process initially hidden. Decision criticality policy-driven and recorded in run model.

## 6. Major — Deliverable order puts visual components ahead of the architecture they must express
Reorder the dependency chain: (1) product principles/experience posture; (2) domain object model; (3) task/run state machines and trust policy; (4) IA/navigation/ambient architecture; (5) content/information hierarchy; (6) design tokens/components; (7) pages/overlays; (8) interaction/gesture/motion; (9) cross-cutting states/accessibility/performance/acceptance. Brand exploration parallel with principles.

## 7. Major — The seven-section spec and deliverables leave orphan requirements
Coverage problems: readability/material principles (no acceptance deliverable); status semantics (no cross-page state matrix); AGI task system (no lifecycle/policy deliverable); technical constraints (no architecture/performance/virtualization deliverable); accessibility (no audit deliverable); prohibitions (no compliance checklist); existing capabilities (no capability→task/navigation/permission/state mapping). Add a traceability matrix linking every requirement to layer/pages/states/deliverable/acceptance criterion.

## 8. Major — Progressive capability unlock has no lifecycle or information architecture
Define capability lifecycle and centralized catalog: unavailable, discoverable, offered, enabled, suspended, revoked, unhealthy. Specify how tasks request capabilities and how users inspect/revoke. Keep product capability unlocks distinct from OS/root permission grants while showing relationship.

## 9. Major — Confidence, reasoning, sources, and uncertainty lack a common content model
Define a content/provenance model before disclosure behavior: claims, evidence, uncertainty, confidence scope, artifact association, available execution explanation. Presentation rules consume this model consistently across chat/canvas/timeline/artifacts.

## 10. Major — The document lacks a unified navigation and object-entry model
Users must enter the same run from chat, notification, schedule, artifact, or subagent and see the same state. Define IA around canonical user intents and entities before enumerating pages: global run access, artifact access, approval access, deep links, back behavior, state restoration.

## 11. Nit — Normative constraints are not separated from open hypotheses
Separate fixed constraints, explicit decisions, open questions, rejected alternatives. Promote structural questions (ambient execution, policy precedence) to required decision records.

## Required structural additions before this becomes a coherent design brief
1. **Domain model:** tasks, runs, nodes, decisions, artifacts, versions, capabilities, schedules, sessions.
2. **State model:** hierarchical lifecycle, events, branching, recovery, persistence, cross-surface synchronization.
3. **Trust model:** risk, autonomy, capability unlock, permissions, confirmations, policy precedence.
4. **Ambient layer:** background status, notifications, approvals, deep links, interruption, resume.

Until those exist, the seven-section specification and six deliverables can produce polished but mutually inconsistent screens rather than a maintainable UI system.

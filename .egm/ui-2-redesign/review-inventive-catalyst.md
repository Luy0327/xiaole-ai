# Inventive Catalyst Review — UI/UX 2.0 Hypothesis

The central flaw is that the hypothesis treats several **state-model and authorization problems as visual-hierarchy problems**. Progressive disclosure can reduce clutter, but it cannot reconcile contradictory permission semantics, manufacture reliable confidence, or explain hidden changes in autonomy. Resolve those semantics before designing pixels.

## 1. Warm companion vs. restrained minimalism — Major
- Wrong: warmth "in the persona" under-specified; persistent avatar/greetings compete with content; "ASI 生命体" risks implying sentience.
- Contradiction: emotional presence/continuity vs. visual restraint/content dominance — only if both occupy the same surface at once.
- **Transform — Extraction + Dynamics**: persona expressed through voice, timing, memory, follow-through, error repair, explanation quality (not ornament). Distinct phases: idle/social warmer; focused reading contracts to identity affordance; executing → concise updates; failure → accountable recovery. Work surface visually invariant.
- Strongest companion signal = behavioral continuity (remember context, keep commitments, admit limits).
- IFR: zero ornamental companionship overhead during work; warmth supplied by relationship, not screen space.

## 2. Full canvas visibility vs. "never takes over the phone" — Major
- Wrong: notification→progress→canvas only reduces interruption; full visibility ≠ continuous visual exposure.
- **Transform — Extraction + Inversion + Intermediary**: canonical task-state store separate from renderers; **user pulls detail** instead of agent pushing progress (push only decision-required/exhausted-recovery/user-selected events); canvas/compact view/notification/widget are independent projections, none owns execution. High-risk requests arrive as actionable system notifications, not automatic app launch.
- IFR: task runs start→finish without opening the app; one intentional action reconstructs complete state and permits intervention. **Canvas always complete, never compulsory.**

## 3. Mandatory high-risk confirmation vs. allow-all — Blocker
- Wrong: directly incompatible if referring to same operation; global allow-all either nullifies mandatory confirmation or isn't allow-all. Repeated confirmation creates habituation (weaker safety).
- **Transform — Beforehand Cushioning + Intermediary + Dynamics**: replace "allow everything forever" with a **standing delegation envelope**: permitted action classes, targets, spending/resource limits, time window, environment, revocation. Confirmation when envelope created/expanded. Policy engine checks every action. Crossing boundary → immediate `awaiting_authorization`. Dry runs/diffs/snapshots/rollback/scoped credentials. Narrow non-delegable class stated explicitly. Label "允许此范围内全部执行", not unqualified "全部允许".
- IFR: one meaningful authorization decision instead of many reflexive confirmations. Safety from enforceable boundaries, not dialog count.

## 4. Confidence/hallucination display vs. readability/honesty — Blocker
- Wrong: "高置信不标注" makes absence imply verification (dishonest unless verified); model self-confidence uncalibrated; auto hallucination detection can't guarantee unmarked = clean.
- **Transform — Intermediary + Extraction + Blessing in Disguise**: claim/evidence ledger independent of rendering (claims: source_verified / inferred / unsupported / conflicting / not_applicable); primary answer clean with compact provenance affordance; sources/alternatives/assumptions/uncertainty in evidence drawer; uncertainty gets more visual weight but never "no badge = safe"; detected uncertainty triggers retrieval/cross-check/alternative (self-correction before display); only mark verified after actual verification.
- IFR: every consequential claim has inspectable provenance; main answer clean; UI never presents unexamined output as certain merely because no warning was generated.

## 5. Progressive unlock vs. autonomy confusion — Major
- Wrong: conflates discovery / authorization / per-task autonomy; silent task-type unlock = implicit permission escalation.
- **Transform — Extraction + Dynamics + Intermediary**: separate state machines for discovery, grants, autonomy. Presentation progressive; authorization never progressive by implication. Just-in-time offers preview/simulation, not silent enabling. Task-scoped delegation grants (what/without-asking/always-approve/forbidden/expiry). Stable inspectable capability map; phases discovered→available→authorized→active→suspended/revoked. Autonomy changes produce delegation summary: "现在能做什么 / 何时会问你 / 如何立即撤销".
- IFR: users always answer three questions without hunting: What can it do now? What may it do next without me? How do I stop/revoke?

## Unifying Inventive Direction
Maintain a **rich canonical model with minimal situational projections**: one task-state model, one delegation/policy model, one evidence/provenance model, multiple surface-specific renderers. Minimalism = **minimal attention demanded at this moment**, not minimal information/weaker safeguards/hidden state. First deliverable should define semantics of "visibility", "allow all", "confidence", "unlock", "autonomy" before any pixels.

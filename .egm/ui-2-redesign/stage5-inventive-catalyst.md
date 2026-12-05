# Stage 5 · Inventive Catalyst Review（design_draft.md）

## 1. Major — R2 creates a policy matrix while calling it simplicity
- R2 replaces one coarse binary with six domain switches + per-app subdivision + payment exception, but `AutonomyMode` stays binary while effective mode is derived/mixed. "全部允许" misleading (payments excluded). Domain not a reliable risk proxy (rename file vs. delete directory both "本地文件").
- **Resolution**: intermediary policy compiler + extraction of risk from domain. Three user presets（每步确认 / 自动处理低风险 / 尽可能自动，支付仍确认）compiled into domain rules; individual overrides under "高级例外". Plain-language delegation contract per task plan. "允许此方案" authorizes only that Run; reuse requires "保存为以后同类任务的规则". Homepage label derived from effective policy ("4 域自动 · 2 域确认 · 支付必问"). Payment restriction immutable invariant.

## 2. Major — R3 makes honesty visually indistinguishable from annotation noise
- Pale dot for "推断" is a private icon language; source icon ≠ verified. Revision says "三态" but model has four states.
- **Resolution**: language and document structure carry evidence state. Verified claims end with linked citation [官方文档] (citation = persistent marker). Inferred claims use explicit wording "小乐推测…/可能…" styled as subtle inline evidence link. Unsupported/conflicting keep prominent warnings. Group adjacent same-provenance claims into one evidence block. Evidence summary per paragraph/report with accessible metadata. Claim-to-evidence graph; "已验证" requires verification event.

## 3. Major — R1 reserves pixels for presence instead of preserving presence itself
- Fixed 30% region + aggregate card: "3 件事在忙" doesn't tell what they are; one visible decision + count hides queue R13 requires individually. Fixed height conflicts with small screens/font scaling/landscape.
- **Resolution**: Dynamics + Extraction. Presence = persistent semantic object, not fixed region. Idle → expressive hero; high density → morph into compact persistent presence header. Merge presence and task status into one scene. Attention broker selects most consequential current fact (blocked decision > failure > external action > progress). Decision card = head of sequential review queue: after each individual choice next appears without navigating back. Invariant = "identity and next action remain perceptible", not "hero never shrinks".

## 4. Major — R5 discovers capabilities by adding more promotional channels
- Full catalogs + unsolicited proposals + history recommendations = interruption/complexity/privacy costs; organized around implementation objects (Root/Linux/MCP) not user outcomes.
- **Resolution**: intent-to-capability broker + cheap safe previews. Index capabilities by outcome/example request/prerequisites/risk/reversible preview. Conversation as primary discovery surface ("我可以做到 X；需要 Y 能力"). Nonexecuting preview/sample before granting. Catalog gets outcome search ("整理照片"). History suggestions in opt-in idle "可以试试" area, never injected into active tasks. Enablement stays explicit.

## 5. Major — R13 prohibits batch assent but accepts decision fatigue and navigation overhead
- "No batch" isn't the safety mechanism; invariant = no uninformed/bundled assent. Repeated navigation breaks ≤2-steps goal. Homepage card shows one decision + undefined "稍后".
- **Resolution**: reduce decisions upstream (domain grants/scopes); stable sequential review queue with position/risk/consequence/recommendation; after each choice advance to next decision directly; prefetch evidence; "稍后" = leave Run waiting + show next decision; queue overview always available without bulk actions. Consequential decisions may need deliberate transition to prevent rapid accidental approvals.

## 6. Major — R10's "night comfort" transformation can defeat its own accessibility invariant
- Reducing foreground luminance on dark backgrounds reduces contrast — contradicts WCAG AA claim.
- **Resolution**: contrast-constrained token generator. Colors defined by semantic role + required contrast pair; clamp every token against actual background to AA; reduce nighttime glare via background/surface luminance and warmth, not by dimming small functional text. Automated contrast checks across all theme/mode/density/state combos. Tokens that can't meet contrast floor are invalid.

## 7. Major — R14 solves cold-start navigation by breaking existing navigation context
- "All notification entries return to P10" discards existing stack when app already open; contradicts source-aware principle.
- **Resolution**: explicit entry-provenance route graph. Warm entry: push destination, Back returns to interrupted page. Cold entry: construct logical parent stack P10 → P20/P30. Store entryOrigin/returnRoute/Run/Conversation ids in deep link. "回到对话" stays explicit shortcut. Define behavior when original Run deleted/completed.

## 8. Nit — R13's absolute "no multi-select" contradicts retained bulk operations
- R13 cancels all batch ops but document retains stop-all / batch export / gallery multi-select.
- **Resolution**: three separate policies: (1) Authorization — no bundled allow/reject; (2) Safety control — stop-all stays as emergency brake with scope clarity; (3) Content management — batch export/delete with selection/preview/undo per reversibility.

## 9. Nit — R16 specifies homepage voice interaction that P10 does not contain
- Voice "prioritized" but P10 has no voice control.
- **Resolution**: lifeform itself = homepage voice affordance (press-and-hold transcription layer, slide-up cancel, release creates draft for confirmation) + visible microphone button equivalent. Reuse P20 voice state machine. Separate tap (personality settings) from press-hold (voice). Recording indicators, accidental-touch protection, lock-screen privacy.

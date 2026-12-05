# Design Critic Goldfish Report — UI/UX 2.0 Redesign Hypothesis

**Mode:** BRAINSTORM | **Target:** hypothesis.md

I lead with what is wrong. This hypothesis is a *requirements collage*, not a design hypothesis: it aggregates the user's seven-section spec verbatim and calls it an anchored position, but takes almost no positions of its own. The three "tensions" are the only places where actual design decisions are needed — and they are listed as open questions, not resolutions. Below, ordered by severity.

---

## A. Structural / Frame-Level Flaws

### 1. [Blocker] No information architecture decisions — the hypothesis punts everything to the deliverables
The entire deliverable list (page map, per-screen design, interactions) is exactly where every hard decision lives. The hypothesis has zero stance on the single most consequential question: **what is the home screen?** A chat thread? A dashboard of running tasks? A companion presence screen? The spec claims "AGI 属性前置" and rejects "传统工具 App 线性交互，" yet every feature in the background facts (multi-session chat, provider management, scheduled tasks, skills, image gallery, browser sessions, root terminal, Linux installer) is a classic tool-app surface. Nothing reconciles the "ASI lifeform" first impression with the reality that ~80% of the existing surface area is settings/ops plumbing. Where do those screens live in the new architecture? Unanswered — and if they're simply re-shelved into a settings drawer, the redesign is a reskin, not a redesign, contradicting "推翻旧版全部 UI."

### 2. [Blocker] "后台运行不抢手机" directly contradicts mandatory 二次确认 and 全人工兜底 autonomy
The core philosophy says the agent never fights the user for the phone. But decision nodes "暂停进入待确认" and the all-manual autonomy tier require foreground, attention-demanding interaction — on the very phone the user is holding. The hypothesis never defines the channel. Notification shade? A floating overlay (which literally takes over the phone)? Waiting silently in a queue, stalling the task for hours? There is a real contradiction here: **the higher the stakes of an operation, the more the design forces phone-grabbing.** No position is taken on confirmation latency, confirmation batching, timeout behavior (what happens if the user doesn't confirm for 6 hours — abort, retry, escalate?), or whether the user can answer confirmations from the lock screen. This is the central interaction problem of the product and it is unaddressed.

### 3. [Blocker] "Progressively unlocked capabilities" is asserted with zero mechanics
What triggers an unlock — task type detection is mentioned once ("随用户任务类型逐步启用") and never elaborated. Who classifies the task? What if misclassification denies a capability mid-task? Is there an unlock UI, a capabilities page, a relock path? Does "高阶能力默认关闭" include root/terminal features that existing users already use daily — i.e., is this a regression for power users on upgrade? Migration path for existing users is completely absent: the hypothesis is written as if all users are new users. There is no stance on onboarding either, despite "首印象" being an explicit goal — the single most important screen for a companion-positioned product (first-launch persona establishment) is nowhere in scope.

---

## B. Surface Coverage Gaps

### 4. [Major] The foreground chat/conversation surface — the actual primary UI — is undescribed
Streaming output, tool-call rendering mid-stream, artifacts inline vs. canvas, message actions, attachments, voice input, model/provider switching per conversation, error-in-stream — none of this appears anywhere. The spec obsesses over task canvas but the chat thread is where users spend most time. No tension is even raised about it.

### 5. [Major] Background execution's ambient surfaces are unenumerated
The product's differentiator — agent acts while user does other things — implies surfaces the spec never names: persistent notification design, ongoing-task indicator, lockscreen/bubbles, interruption/scope-permission prompts when the agent manipulates the phone underneath a different foreground app, "what is it doing right now" glanceability. An agent operating the phone via accessibility/root while the user watches YouTube is a deeply strange UX problem (cursor moving, apps opening) with zero treatment. There should be a "spectator mode" concept or explicit scoping of what background operation looks like; nothing.

### 6. [Major] System-mandated states are missing wholesale
Required by the spec itself ("异常展示原因/已尝试方案/可重试选项") but never enumerated: empty states (no sessions, no tasks, no gallery images, no memory), loading states (first stream token latency, model cold start), error taxonomy (provider auth failure, rate limit, offline, root not available, accessibility permission revoked mid-task), permission flows (Android runtime permissions, Shizuku/ADB/root access tiers — each with different grant UX), the destructive-confirm dialogs, toast/snackbar system, badge semantics (unread tasks? pending confirmations count?), empty canvas, offline behavior. None exist in the hypothesis. The deliverable ordering (page map third) means these will be improvised downstream rather than designed as a system.

### 7. [Major] Multi-agent / parallel-task concurrency is invisible
Sub-agents, scheduled tasks, and automations mean multiple concurrent execution trees. The task canvas describes a single task. What does 3 parallel tasks + 1 awaiting confirmation + 1 scheduled firing look like? Is there a task list/inbox? Cross-task resource conflicts (two agents both driving the UI — literally impossible on one screen) are a product-defining constraint, unmentioned.

### 8. [Major] Dialog/sheet/toast/badge layer unaddressed at system level
The spec mentions 16px radius for dialogs as atoms but there is no modal hierarchy policy: when does a confirmation use a bottom sheet vs. a dialog vs. a full-screen takeover vs. a notification? The hypothesis needs a decision framework for interruption cost, since confirmations are its core loop. Absent.

---

## C. The Three Tensions — Risk Analysis

### Tension 1: Warm companion × restrained minimalism [Major]
The hypothesis hopes the warmth lands "in the persona, not the chrome." Risk: this is a cop-out that produces a *warm chat bubble inside a cold productivity shell* — indistinguishable from every AI chat app, defeating the ASI-lifeform differentiator. Worse, nothing defines what companion-ness concretely means: avatar? name usage? proactive initiation (does 小乐 speak first, and where?)? memory references? emotional tone in copy? Proactivity is the actual differentiator of a "lifeform" and it collides head-on with "不抢手机" and with minimalism. Also unexamined: warmth in error copy, in confirmation dialogs ("我要删除你的照片，可以吗？"), in empty states — the copy voice system is completely absent from a redesign whose positioning is fundamentally tonal. **Verdict: the tension is real, the hypothesized resolution is unfalsifiable as stated, and the highest-risk surface (proactive companion behavior) isn't even named.**

### Tension 2: Canvas visualization × background-first [Blocker-adjacent Major]
The proposed tiering (notification → progress → canvas, canvas as opt-in depth) is directionally right but underspecified where it matters: **what is the default for complex tasks?** The spec mandates 禁止黑盒执行 — "复杂任务必须有过程感知与干预入口." "干预入口" (intervention entry point) must therefore be *persistently visible somewhere* for every complex task, even in the collapsed tiers. If a notification satisfies this, then notifications become the primary task UI — a system surface the design spec doesn't control (OEM notification styling varies wildly; MIUI/ColorOS on the target Android market will mangle it). Risk: the design's most important real-time surface is owned by the OS, not the app. Nothing addresses notification-channel design, ongoing-notification rank, or the降级 path when users swipe it away (then the intervention entry is gone — black box by accident). Also missing: does the canvas even function when the task is running on the phone's own screen (virtual display)? Can you spectate live? The most cinematic possible feature — watching your agent work — is unmentioned.

### Tension 3: Reasoning chain visibility × readability [Major, hidden contradiction]
The hypothesized resolution — collapse by default, only annotate mid/low confidence — is reasonable, but the hypothesis itself notices the trap and doesn't resolve it: "只标高置信不标" means **absence of a marker implies high confidence**, which is exactly the failure mode of every confidence-UI ever shipped: users read unmarked wrong answers as trustworthy. "禁止隐瞒不确定性" + implicit-high-confidence are in direct logical conflict unless high confidence also gets a marker (making the display noisy again) or the implied-confidence failure is explicitly accepted as a product risk. No resolution proposed. Additionally: confidence is asserted as model-output metadata, but nothing asks whether the underlying models even *produce* reliable calibrated confidence — a faulty assumption about external system capability. Hallucination auto-tagging ("幻觉风险自动标注") is asserted as a feature with zero mechanism — hallucination detection is an unsolved research problem; this line item needs either a concrete heuristic design or deletion, otherwise it's vaporware that will silently fail in production.

---

## D. Smaller but Real Gaps

### 9. [Major] No success metrics, no cost/quota economics
Per the BRAINSTORM mandate: the redesign's economics are untouched. Streaming reasoning chains, confidence annotation, hallucination tagging, auto decision-point detection — *each of these is additional LLM inference per task*. Decision-node "自动识别" implies a classifier pass over the execution trace; confidence labeling implies either self-report (unreliable) or a verification pass (2x tokens). Token budget implications of the full observability spec are significant and unbudgeted. No success criteria for the redesign either: how do we know 2.0 works? Retention? Task completion? Confirmation-response latency? Nothing measurable exists in the hypothesis.

### 10. [Major] Accessibility is a compliance bullet, not a design input
"键盘导航/屏幕阅读器/字体缩放" on Android is dubious as stated — Android is TalkBack, not keyboard navigation (that's desktop/web vocabulary leaking in). More importantly, three-tier state signaling (icon+color+text) and breathing animations have real a11y implications (color blindness across the 4-state system, motion sensitivity), and the canvas — the flagship surface — is exactly the kind of spatial, dense visualization that screen readers handle worst. The canvas needs an explicit non-visual equivalent (linear narrative view), unmentioned.

### 11. [Major] Dark/light dual-mode "完全连贯" collides with glassmorphism and low-saturation guidance colors
微阴影/低透明毛玻璃 behave fundamentally differently across light/dark; "low-saturation attention colors" meeting WCAG AA in both themes is a known hard constraint (desaturated colors rarely hit 4.5:1 on both light and dark surfaces). Not impossible, but the spec treats it as a checkbox when it's a genuine design problem requiring token-level proof. No mention of dynamic color / Material You — a glaring omission for a 2026 Android app whose positioning is warm/personal; users will notice its absence.

### 12. [Nit] Motion budget contradicts glanceability needs
"长进度 ≤800ms" caps progress animation, but breathing state animations run indefinitely by definition — unaddressed which rule wins. Minor, but symptomatic: the spec is a wishlist, not yet a system with conflict resolution.

### 13. [Nit] Localization absent
The entire hypothesis is written in Chinese for a product whose copy voice is core to positioning. Text expansion in other languages (German +40%) breaks carefully tuned 5-level typography systems; unconsidered.

### 14. [Nit] "用户可设置全部允许" for high-risk operations undermines the whole confirmation architecture
If a global allow-all exists, then the decision-node machinery needs a bypass policy, audit trail, and revocation story — and the safety positioning becomes contractual-fine-print rather than design. Needs an explicit stance on whether this is per-operation-class, time-boxed, or truly global, plus what the undo/compensation story is when an auto-approved operation goes wrong. Relatedly: **no undo/rollback design exists anywhere in the hypothesis** — for an agent that takes real-world actions, rollback/compensation UX is arguably more important than confirmation UX, and it's entirely missing.

---

## Summary of Blockers

| # | Blocker |
|---|---|
| 1 | No stance on home/IA; risk the "redesign" is a reskin over tool-app structure |
| 2 | 后台不抢手机 × mandatory confirmations is an unresolved core contradiction — no channel, no timeout, no batching design |
| 3 | Progressive unlock has no mechanics, no migration path for existing users, no onboarding design |

The strongest available move before any deliverable work: resolve the confirmation-channel architecture (notification vs. overlay vs. queue) and the default-tier behavior for complex tasks, because those two decisions determine the shape of every screen downstream. The canvas — which currently dominates the spec's attention — is actually the *least* risky surface; the risky surfaces are the ambient, OS-mediated, attention-interrupting ones the spec barely names.

# UI 2.0 实施任务清单（施工用，随做随更新，不走评审）

* **设计依据：** `design_draft.md`（R1–R30，已批准）
* **执行方式：** native（本会话直接实现；完成后按 §13.1 验收 + 整体评审）
* **基线：** 设计产物提交 `766e0cf9`；后续代码工作按包推进，每包独立可测、独立提交

## 包 1 设计系统基座（先做，包 3 依赖它）

- [x] T1.1 六变体语义令牌常量（§9.1 全表：面/边框/遮罩/态层/阴影/分割线，温暖/专业 × 浅/深/夜间）→ `ui/app/Ui2Tokens.kt`（2026-12-05 完成）
- [x] T1.2 `AgentAppTheme` 接入主题族（温暖/专业）× 深浅 × 夜间舒适档；夜间只降背景与大面积面亮度（R10）→ `AgentAppTheme.kt`、`AppearanceThemeLocals.kt`、`Ui2ThemeVariant.kt`、`AppearanceSettings.kt`（新增 `themeFamily`/`nightComfort`，旧数据默认值兼容）、P52 选择器 + 三语字符串（2026-12-05 完成）
- [x] T1.3 `StatusColors` 统一 schema：运行态 13+1 / 证据 4 / 风险 3 / 健康 3，形状（三重标识之一）+ 常驻文字 → `ui/components/StatusColors.kt`（StatusMatrix/StatusShape/StatusTokenRole + 三语常驻文字，2026-12-05 完成；形状绘制组件随 T3 落地）
- [x] T1.4 字体 T1–T5 + 等宽映射、密度令牌（一槽一值，8dp 网格）→ `XiaoleFonts.kt`（Ui2TypeScale）+ `ui/app/Ui2Metrics.kt`（圆角/间距/密度表，2026-12-05 完成；P52 密度切换控件随 T3 接线）
- [x] T1.5 对比度测试：六变体逐令牌 ≥4.5:1（文字）/ ≥3:1（非文本），bg-page 与 surface-1 两层实测 + §9.1 锚点值 → `Ui2TokensContrastTest`（2026-12-05 完成）
- [x] 包 1 验收：对比度测试全过、assembleDebug 通过（2026-12-05）；主题切换链路（P52 → Prefs → AgentAppTheme → 六变体）代码全通，真机视觉走查与既有界面破版检查待首次安装包人工核对

**环境基建（随做）**：修复 `app/build.gradle.kts` 宿主测试排除失效（`exclude()` 模式失配 → `filter.excludeTestsMatching` 按全限定类名），`XiaoleWaveShaderTest` 等 SIGSEGV 类不再拖死测试 JVM（2026-12-05 验证：显式指定该类已"找不到测试"）。宿主全量套件仍有大量 Robolectric native/SQLite 环境性失败（`UnsatisfiedLinkError`），已用 stash 基线判别确认与本分支无关；全量真验证走 `scripts/proot-gradle.sh -PfullSuite=true`。

## 包 2 执行模型（与包 1 可并行，包 3 依赖它）

- [x] T2.1 Chat Task ID 传播：`chat:<conversationId>:<originUserMessageId>` 随 handoff payload JSON 传播（checkpoint/result/archive 已有 payload 列，**无需 Room 迁移**）；派发=新消息新 Task、重生成=同消息同 Task、补充回合=新消息新 Task、旧记录回退 `(conversationId, runId)` → `ChatTaskId.kt`、`AgentUiHandoffPayload.kt`、`AgentContinuationBuilder.kt`、`AgentAppState.kt`（2026-12-05 完成；Robolectric 派发集成测试归 proot 批次）
- [x] T2.2 Decision 事件 + 幂等裁决：`PendingDecision`（六字段最小元数据 + OnReject 二选一）、`DecisionResolutionLedger`（decisionId 幂等）、`PendingDecisionGate`（先持久化成功才发布）；`AgentEvent.DecisionRequired/DecisionResolved` 进既有事件通道（wire 编解码 + checkpoint/恢复投影 + 消息/浮层投影分支）；顺带修复 codec 的 Int/Long 往返缺陷（`resolvedAt` 等时间戳丢失）→ `decision/` 包、`AgentEvent.kt`、`AgentRuntimeWire.kt`（2026-12-05 完成。宿主定向运行下 Robolectric 类首方法必吃 setup 阶段 native 加载失败，属 glibc 环境墙，断言验证以 proot 门为准）
- [ ] T2.3 scheduled checkpoint 扩展：接受 `SCHEDULED_TASK_HANDOFF_SOURCE`，保存 Decision + cursor → 改 `AgentRunCheckpointStore.kt`
- [ ] T2.4 无人值守决策策略字段（等待并提醒/跳过本次）+ 旧记录迁移默认"等待"；misfire 策略保持独立 → 改 `ScheduledTaskModels.kt`、`ScheduledTaskEntities.kt`、`XiaoleDatabase.kt`（migration）、`ScheduledTaskEditorScreen.kt`
- [ ] T2.5 `ScheduledTaskRun` 增 `WAITING_FOR_DECISION` + `pending_decision_id`；Scheduler 等待/恢复/防重复派发 → 改 `ScheduledTaskEntities.kt`、`ScheduledTaskRunner.kt`
- [ ] T2.6 任务投影接入：`DeviceTaskProjection` 从 Runtime/Scheduler/归档取键，inbox 数据源统一 → 改 `ui/state/DeviceTaskProjection.kt` 及调用点
- [ ] 包 2 验收：Task ID 稳定/新消息区分/旧记录回退、Decision 跨进程恢复同 runId 续行、无重复派发、后续 occurrence 独立（对应 §13.1 脚本的自动化测试）

## 包 3 核心界面与五条主流程（依赖包 1、2）

- [ ] T3.1 P10 主页：在场区 + 聚合卡（可见停止）+ 待确认卡（队头）+ 未读完成堆叠
- [ ] T3.2 P20 对话核心 + P21 内联决策卡（同一 Decision 契约）
- [ ] T3.3 P30 任务详情（时间线/决策区/最小回执/结果未知核对视图）+ P32 决策详情（唯一权威）
- [ ] T3.4 P35 任务收件箱（需要处理/进行中/历史 + 待确认队列区 + 定时计划入口）
- [ ] T3.5 P40/P41 能力目录与详情、P63 自主与授权（AutonomyPolicy 单一事实源）
- [ ] T3.6 系统表面：S02 待确认通知、S05 常驻聚合（Live Updates 沿用）、S06 悬浮助手汇入、D12 通知兜底条
- [ ] 包 3 验收：五条主流程端到端走通 + §13.1 全部安全断言（支付/不可逆逐次确认、停止语义、防重复副作用）

## 已知风险

* R30（scheduled Decision 续行契约）未独立复审：由 T2.2/T2.3/T2.5 的测试钉死行为。
* Robolectric 环境性失败需 stash 基线判别；全量构建走 `scripts/proot-gradle.sh -PfullSuite=true`。

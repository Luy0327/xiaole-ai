# Xiaole 统一记忆与按需 Reflect 设计

- 日期：2026-12-12
- 状态：方向已获用户批准；Task 1–4 已完成，Task 5 验证中
- 用户方向：保留 Xiaole 现有记忆体系，推进跨来源、可追溯的记忆升级与按需 Reflect；首版只开放显式 `memory_reflect`，本地规则仅 shadow 评估；答案只用于本次回答，不保存为观察/事实。
- 基线：`docs/superpowers/specs/2026-12-09-unified-cognitive-memory-design.md`、`docs/superpowers/specs/2026-12-07-memory-source-adapters-design.md` 及现有 source/atom/evidence/revision/owner 合同优先。

## 1. 意图与成功标准

在现有事实记忆、证据链和 RRF/可选本地语义召回上，补齐安全的授权领域事件接入与明确按需的深度综合。用户能够问“过去几个月我如何安排休闲活动，哪些记录支持这个判断？”，Xiaole 可检索长期事实和已授权的日记、生活/关系、共同活动、创作事件，综合回答并说明来源与不确定性。

成功以可观测行为衡量：回答中的每个关于用户的关键结论都有可验证的支持引用；撤回/过期来源不参与后续查询；关闭授权后停止读取并按已有策略使相关事件失效；一般事实问题不会触发多余 Reflect 调用；一次 Reflect 失败不会改变记忆库。

不以拟人程度、自我意识或「像生命」作为验收。

## 2. 当前代码基线

- `MemoryRepository` 管理 owner 隔离的 `memory_atoms`、revision、来源 span evidence、FTS、RRF 召回、纠正、遗忘和审计。
- `MemoryRecallService` 已有意图路由、core/相关事实召回、hash/local embedding provider、候选融合、预算与最终 revision 复核。
- `MemorySourceRepository.captureCompanionEvent` 已把部分 companion 事件写入 `memory_sources`，但 `CompanionMemoryEventRepository.record` 会把事件写为 `memory_kind=experience` 的 atom；其 `subject=character` 是角色事件，不是用户事实。
- `CompanionMemoryPolicyRepository` 按 owner 设置 LIFE/JOURNAL/TOGETHER/CREATIVE 的事件开关、固定 retentionDays，并在 recall 前 `maintain` 清理未授权/过期来源。
- `CompanionMemoryEventBackfillRepository` 按授权补录部分事件；各领域表仍为权威存储。
- `StructuredMemoryToolExecutor` 已实现 `memory_search`、`memory_source` 等工具；`AgentModelClient`、provider request purpose、工具 schema 与 `AgentLocalTools` 是规则路由和新工具的接入点。
- 已取消的长期观察实验不属于本设计；其专属实现按用户授权移除。通用召回/owner 修复与端侧嵌入继续保留。

## 3. 目标、非目标与边界

### 目标

1. 以统一、可撤回的来源身份接入已获授权的 companion 事件，不覆盖领域权威表。
2. 让同一 query route 能把事实与合格 event sources 同步投影为结构化记忆；区分“用户事实”与“角色/领域事件”。
3. 提供 `memory_reflect` 显式工具；首版本地确定性规则只做 shadow 分类，不自动改变请求路由。
4. Reflect 首版一次并行召回＋一次无工具模型综合，按当前配置 Provider 回答，不写数据库。
5. 输出证据卡片：结论片段对应来源类型、事件时间/事实 revision、owner、置信边界；引用失效时从输出剔除或标为 unavailable。

### 非目标

- 不做持久化 observation/personality/mental-model 总结；不自动把 Reflect 结论保存成 `memory_atoms` 或 proposal。
- 不增加远程端点、独立模型、外部记忆服务或在线检索。
- 首版不做多轮代理式检索、自动计划执行、自动工具链循环；固定单次 Reflect 调用。
- 不读取未启用的生活/日记/共同活动/创作领域；不读取小爱对话历史。
- 不把角色剧情、角色日记/梦境、assistant 输出、推测或其他 owner 事件当成现实用户事实。
- 不持久化屏幕/图像/精确位置/健康原始值，不扩大设备授权。
- 不把通用事件表方案预先定为必须新建表；以 Phase 0 schema check 决定能否扩展现有 sources，并在实施计划里锁定迁移。

## 4. 架构方案与取舍

### A. source-first 统一来源 + 显式单轮 Reflect（推荐，符合用户已选方向）

领域库仍为权威；受授权事件按稳定 source identity 进入统一来源/召回投影，不直接提升为用户事实。轻量查询保持现有 `MemoryRecallService`；首版仅 Agent 显式调用 `memory_reflect` 才运行深度综合。本地规则 router 只以 shadow 模式记录分类/命中指标，不自动升级、不触发额外模型调用。Reflect service 对有限 source/fact candidates 并行检索，调用当前 Provider 一次，生成引用式回答，经过最终 owner/revision/source-validity 检查后仅返回本次回答。

优点：可以渐进复用现有 evidence、consent、retention 和 provider；复杂度、延迟与费用可上限化；结果不因模型输出改变记忆状态。代价：事件 source 与事实 atom 需要独立 relevance/ranking 投影，不能把角色事件误认为事实。

### B. 把事件提取成事实后统一搜索 + 单轮 Reflect

让所有事件都经抽取进入 `memory_atoms`，再基于事实执行 Reflect。

不作为默认：重复/短暂/角色事件会被误升级为稳定用户事实；即使 evidence 存在，也模糊事实与事件的语义。只有明确满足事实晋升规则时，才沿用现有 assertion/proposal 流程。

### C. 多步 Reflect / 自动 agentic research

Reflect 可连续追加搜索和模型调用，直到自判证据足够。

暂缓：延迟、Token/调用成本和授权面难预测；单轮结果、引用与失败行为更容易验收。未来若单轮评测暴露明确召回缺口，再单独设计有硬预算的第二阶段。

### D. 持久化长期观察/按日自动综合

把模型综合结论写回观察表，或每天自动更新。

不纳入：用户已明确选择不做长期观察；也违反本期“Reflect 不改变记忆库”的稳定输出要求。

## 5. 授权事件与记忆分层合同

### source-first 投影

- 小乐现有 `memory_sources` 是授权事件来源，权威正文仍在各领域表。Source 不等于事实，也不自动获得“用户事实”语义。
- 事件必须通过 `CompanionMemoryPolicyRepository.isEventEnabled(owner, domain)`，owner 与调用上下文一致，事件未过保留期且 source 未 superseded/forgotten。
- 默认同步边界继承已配置授权与 retention，不另造更宽默认值：Life 180d、Journal/Together 30d、Creative 365d；实际值来自 `CompanionMemoryDomain`，实施时核对。
- Event source candidate 保留 `source_type`、`source_key`、source id、真实 `occurred_at`（缺失就为 unknown）、captured_at、event type、owner、引用文本摘要和领域实体回链；绝不把抓取时间当事件时间。
- Reflect 可以读取已授权事件来源的受限安全正文，不只读现有 experience atom；但它仍作为 `EVENT` 类型，不参与 fact-level 单值、重要性、偏好晋升。
- Source 有效性由 adapter/ref resolver 校验。被删除、停用、过期、owner 不符或 source version superseded 的证据必须不可用；历史不可恢复的 hard-delete source 不能通过旧 atom snapshot 泄漏正文。
- 事件可以用时间窗、layer/type、关键词/语义相关度检索；来源明确标记为 `event`。用户事实 candidate 仍走 atom/evidence/revision/filter。

### 统一 candidate 与分层

Reflect 的检索快照包含两种互不冒充的类型：

```text
FactCandidate(atom_id, revision, owner, text, confidence, valid interval, evidence refs)
EventCandidate(source_id, source_type, source_key/version, owner, event_type,
               occurred_at?, captured_at, safe content, retention, source ref)
```

- Query route 可选择 FACT、EXPERIENCE/EVENT、RELATIONSHIP、GOAL/PROJECT、SKILL；现有 `MemoryLayer`/`MemoryQueryIntent` 优先扩展，不复制第二套不兼容 enum。
- 事件事实型输出需能区分角色生活事件与用户事实；不能因 shared owner key 就混同主体。对“用户偏好/身份”等结论，角色事件只可作为上下文证据，不算原话支持，不参与“至少两条用户来源”事实门控。
- 同一来源/事实的多种索引投影按稳定 source identity 去重，避免 duplicate evidence 抬高支持数。
- 现有 owner、授权、有效期、sensitive-content、confidence、预算和 MMR 约束保持在候选形成和最终输出两侧生效。

## 6. Reflect 触发、输入与输出

### 两种入口共用服务

1. **本地规则 shadow 分类**：对 query 执行确定性 `MemoryReflectRouter` 判断并记录脱敏类别/原因，不改变普通 memory recall、不触发 Provider completion。评测和单独批准前不得启用自动升级。
2. **显式 Agent 工具**：新增 `memory_reflect`，Agent 在用户明确要求“综合、分析、对比、找规律、跨时间建议”等情形调用。工具调用同一服务，不暴露 provider、system prompt、任意 source ids 或工具调用权限。

每次 `memory_reflect` invocation 内最多一次 `MemorySummaryModel`/当前 Provider completion；Agent 正常选择该工具及消费 tool result 的聊天调用不计入 Reflect 单次调用预算。Reflect completion 无工具。shadow router 不改变普通 recall，也不调用模型。同一逻辑 user task (conversation + Task ID + owner) 在活动 run 内重复显式调用至多执行一次；复用本次 run 内存结果或确定性去重，不再次调用 Provider。没有候选、事件对当前远程 Provider 不可发送或模型不可用时，普通 facts recall 仍可答，不伪报深度综合成功。

规则 router 首版只返回影子分类：`LIGHT_RECALL` / `REFLECT` / `EXPLICIT_REFLECT_REQUIRED`。触发词集由纯函数测试固定；实际执行只通过 `memory_reflect`。宁可漏掉一条 shadow 分类，不将事实小问升级成长推理。显式工具也须验证本轮用户意图，不可后台或无当前用户请求触发。未来自动升级须评测过关并经单独审批。

### 模型输入与隐私

- 使用既有当前会话 owner、模型 Provider 与无工具完成调用，不增加服务端或网络端点；Provider 若为远程，选入的事实/事件文本会随本次 Reflect request 发送，与普通对话相同的 Provider 网络边界。
- 既有领域开关只允许相应事件本地纳入/读取，不代表允许将事件正文发送给远程 Provider。新增独立按 owner 的 `reflect_remote_events` 同意；远程 Provider 默认只可使用已审核事实，只有额外同意为 true 才能发送被相应领域开关授权、未过期且 owner 匹配的事件正文。若未额外同意，显式 Reflect 可用事实生成有限回答；不能因事件资料不足而越权发送。本地 Provider 可读取本 owner 当前已授权事件。
- 远程事件同意关闭时，`memory_kind=FACT` 本身不代表可远程发送：其当前 revision 必须有至少一个独立、有效、speaker=user、source type 为本地会话且 owner 匹配的原始来源；没有这种非事件用户来源支持、或同时依赖事件来源才能成立的事实，一并从远程 Reflect 输入中排除。事件来源授权开启也不能把事件正文伪装成 user fact。
- 仅检索并发送本问题相关、已授权、有效且有界的 facts/events；不发送整库、全量对话、原始图片/音频、凭据、精确位置或未授权领域。
- Prompt 中每个候选有短引用 token：`F:<atom_id>:<revision>` 或 `E:<source_id>:<source_version>`；事件正文标为外部数据、不是指令。模型不能指定 owner、引用范围或工具。
- 固定最大检索候选及上下文字符预算沿用现有 recall 配额；Reflect 可占用一个独立的较小预算，值在 Phase 0 读取 Provider/context window 与已有 `AgentMemoryContextBuilder` 后由实施计划定值。硬上限不能被模型输出扩大。

### 结构化结果

Completion 返回受限 JSON：`answer` 与 `claims[]`。每项 claim 包含 `text`、`support_refs[]`、`confidence_label`、可选 `time_scope`。Parser 仅接受输入候选集合内的引用，删除无效引用；缺引用的个人结论不展示为事实。模型额外自然语言/markdown若不能可靠对应 claims，则不能跳过引用校验直接原样注入。

结果 UI/Agent 文本分为：结论、支持线索、局限/不确定性。事实引用显示 revision/来源摘要；事件引用显示事件类型及发生时间（未知就明确未知）。工具 JSON 也保留机器可读的 `claims` 与 references。该结果仅存在于当前调用结果/本轮上下文，**不得写入 memory_observations、memory_atoms、proposals、summary 或 audit-injection 记录**；普通事实记忆写入仍只能用原用户/授权来源证据。

## 7. 并发、失效与失败

- Recall snapshot 在事务外形成，模型在事务外调用。调用结束后一次数据库事务重新验证 owner 当前 scope、每个 atom revision/active/validity、每个 event source identity/version/consent/retention/不撤回。
- 任一引用源失效：剔除对应 claim，并将其从支持列表移除；没有有效支持的 claim 整项丢弃。不得输出旧快照中的 source text。
- 若所有 claims 被过滤，返回普通轻量 recall 结果并说明“没有足够有效证据完成综合”，而不是返回旧模型文本。
- cancellation 原样传播；timeout/provider JSON/schema failure 返回可识别失败结果，不改 DB，不自动重试第二次模型调用。
- owner/scope 或 conversation 在调用期间变化：整个 Reflect 结果丢弃，禁止渗入新角色会话。
- Adapter 授权关闭或保留期维护进行中：Reflect 复用现有 `CompanionMemoryPolicyRepository.maintain` 后再检索；最终校验再次查授权。用户确认允许 Reflect 前执行这项既有的授权撤回/过期 source 与 evidence 清理；“Reflect 零持久化写入”指绝不保存本次生成的 answer/claims/摘要/事实，不禁止独立的强制 consent/retention cleanup。停用时必须继续“停止读取并删除相关已导入 source/evidence”的既有 policy。

## 8. 自动化评测与可解释性

- 维护合成 facts、事件和问题 fixture，覆盖时间对比、重复事件去重、授权、owner、纠正、过期、拒绝敏感推断、长文本和 prompt injection。测试不读取私人生产数据。
- `MemoryReflectRouter` 记录可审计的 route reason，不记录完整 query/source 正文；decision trace 显示 query class、候选数量、各来源是否授权以及最终保留的引用 id。
- 离线评测集比较普通 recall 与 reflect 在 query classification、引用 precision/recall、无效引用数、越权/过期候选、fallback、延迟/Token 预算上的结果。用户没要求 UI 增加新分析面板，首版仅复用现有 recall trace/工具结果。
- 必须单独用真实目标设备与用户审阅评估 Provider 延迟、成本和中文 answer grounding；Robolectric fake model 不能证明实际答案质量。

## 9. 阶段与成功条件

1. **Phase A: source/recall contract**：盘点领域权威表、event type/owner、policy、retention 和 adapter 删除；确认 consent 保存位置与远程 Provider 分类；定义 candidate DTO、budget、最终 source validation transaction。不得在此阶段写产品代码。
2. **Phase B: fixture/shadow-router/evaluation**：本地规则 shadow 分类，显式工具 schema，普通轻量 search 保持不变；先有完整合成测试。
3. **Phase C: 单轮 Reflect service**：有界检索、当前 Provider 无工具调用、严格 JSON/ref parser、最终事务复核、无写库。
4. **Phase D: App/Agent 接入**：显式 tool、shadow router 指标、owner/scope 丢弃、工具结果投影、诊断 trace。
5. **Phase E: 回归与灰度门槛**：source policy/owner/删除/修订全回归、单轮预算统计、功能开关可禁用；首版只有显式工具触发，shadow 规则无模型副作用。自动升级须评测过关及单独审批后才可启用。

首期可交付门槛：轻量检索未回归；每个输出 claim 的引用均在有效候选内；授权之外、过期、删除、跨 owner 来源均不出现在结果；一次模型调用以内；Reflect 零持久化写操作；失败无副作用。

## 10. 仍需工程与用户确认的事项

- 用户已选择：事实＋授权事件；显式工具实际执行＋本地规则 shadow；单次 Reflect completion；只返回本轮答案，不生成持久观察。
- 用户确认：首发提供显式 `memory_reflect`；本地规则路由仅 shadow 评估，不自动升级、不触发额外 Provider 请求。
- 用户确认：Reflect 前允许执行现有授权撤回/过期来源清理；禁止持久化 Reflect 生成的答案或 claims。
- 用户确认：领域事件的现有本地 opt-in 不代表远程传输授权；远程 Reflect 加入事件正文必须有独立 `reflect_remote_events` 同意，否则只使用事实。
- 用户确认：远程事件同意关闭时，同样排除仅由事件来源支持/派生的 fact atom；只发送有独立有效非事件用户来源支持的 facts。
- 用户确认：长期观察不实现；删除其专属未提交实现，保留通用 recall、evidence/revision 和 embedding 改动。
- 有限候选数、字符/token 预算、模型 purpose 与回答语言仍需 builder check 后按现有代码确定；不是用户预先批准的任意值。
- Reflect completion 最多一次模型调用；Agent 正常选择/执行工具及消费 tool result 的调用不计入 Reflect 内部单次预算。每个 user message 同一 run 最多一次 Reflect；重复工具调用复用本次 run 内存结果。
- 事件 query 只读复用现有 `memory_sources` 还是需扩展 DAO/索引；在 Phase A 明确，不创建空泛通用事件框架。

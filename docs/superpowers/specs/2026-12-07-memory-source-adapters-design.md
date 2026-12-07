# 统一记忆来源适配器设计

- 日期：2026-12-07
- 状态：设计已确认，实施进入回归验证
- 范围：扩展现有结构化记忆 source ingestion；第一阶段恢复小布只读 adapter；保留当前小爱一圈即搜入口，不读取小爱对话记录。

## 意图

让厂商记忆成为 Xiaole 独立记忆系统的可选来源之一，而不是记忆系统本身。长期事实继续由 `MemoryRepository` 去重、校正、评分、检索和遗忘；每条事实仍能回到来源证据。小布适配恢复为第一个 adapter；后续华为、荣耀、vivo 或第三方 App 只有在存在明确且用户授权的读取接口后逐个接入。

## 当前状态

- `memory_sources` 已保存来源正文，但 schema 强绑定 `conversation_id` 与 `message_id`。
- `MemorySourceRepository` 只从 Xiaole 本地 conversation/message 捕获并做 owner/hash 幂等。
- 事实、revision、evidence、FTS/向量召回、敏感内容过滤和 owner 隔离已经存在。
- 小布记忆仍有专用 `ColorOsMemoryHooks`、Root 快照读取与 `AgentColorOsMemoryTools`；新 Run 目录已移除 `search_system_memories` 和 `search_saved_places`。
- `search_personal_orders` 已改为通知历史来源，不再查询小布订单记忆。
- 小爱代码仅提供 HyperOS 一圈即搜/屏幕入口，不读取小爱对话或记忆。

## 方案

### 方案 A：逐个厂商 API，来源直接转事实

每个 adapter 查询后直接调用记忆写入。

- 优点：实现短，能快速出结果。
- 代价：来源格式、去重和权限容易散落到各 adapter；无法稳定审计“事实从哪条原文来”。
- 不选：破坏现有 evidence/revision 作为统一事实来源的设计。

### 方案 B：统一 `MemorySource` 合同，adapter 只采集来源（推荐）

各 adapter 返回规范化、有界、只读的来源记录；统一 repository 幂等入库来源，现有抽取/提案管线再从来源生成事实。记忆写入策略由每个 source policy 决定：默认待确认，用户对可信 adapter/数据类型开启自动吸收。

- 优点：跨品牌复用 owner、敏感过滤、revision、证据、审计和遗忘。
- 代价：需把现有 source schema 从 conversation-only 扩展为通用 source identity，并迁移数据库。
- 选择理由：已经有统一记忆数据库与证据链；新数据源应复用它，不另建一套事实库。

### 方案 C：通用无障碍/后台监听所有 App

持续监听页面文本、通知或 UI 变化，自动当作记忆来源。

- 优点：不依赖厂商私有数据库。
- 代价：没有历史回填、内容不完整、噪声和权限风险高；Android 后台限制、应用加密/Canvas/登录态都造成不可预测覆盖。
- 不选为第一阶段：不能把“监听一切”当作可靠或默认的数据合同。后续只作为明确 opt-in 的独立 adapter。

## 目标合同

把 `MemorySourceEntity` 的身份从必填 `conversation_id/message_id` 扩展为通用来源键，同时保留本地会话回链：

- `source_type`：`xiaole_conversation`、`xiaobu_memory`、`xiaobu_order`、`xiaobu_place`，后续可加 `notification` / `user_import` 等；`xiaobu_order/place` detail rows grouped per `memory_id` source record。
- `source_key`：该 adapter 内稳定且不含秘密的原始记录 ID。
- `owner_key`、`content`、`content_hash`、`occurred_at`、`superseded_at`、`metadata_json`。
- `conversation_id/message_id` 对 Xiaole 本地对话来源必填，对外部 adapter 来源为空；不把厂商账号 ID 用作 owner，不跨助手/角色合并。
- 唯一性按 `(owner_key, source_type, source_key, content_hash)`；编辑后的来源追加新版本并 supersede 旧来源。
- 所有来源先过 `MemorySensitiveContent`、大小/数量限制和用户授权策略；query 返回只读的规范来源记录，不直接写 `memory_atoms`。
- `memory_atom_evidence` 仍引用 source ID 与原文 span；`memory_source` 可返回来源类型、发生时间与安全片段。
- 现有对话来源迁移为 `source_type=xiaole_conversation`，保留已有 `source_id`、evidence 和 revision。新增 source sync state 保存每个 owner/source type 的 `enabled`、`auto_accept`、adapter cursor、最近同步时间、状态和错误码。
- `orphanSources()` 只清理失去本地 message 的 `xiaole_conversation` 来源；外部来源只由 adapter 遗忘/删除事务清理。
- Room 从当前 version 40 升到 41。由于旧 `conversation_id/message_id` 是 `NOT NULL`，迁移需重建 `memory_sources`，旧行用稳定的 length-prefixed tuple 生成 `source_key` 并保留 `source_id`；`memory_atom_evidence` 继续引用原 source ID，不重写事实 evidence。
- `memory_source_sync_state` 用 `(owner_key, source_type)` 复合主键保存 `enabled/auto_accept/cursor_json/last_sync_at/status/error_code/updated_at`。`auto_accept` 默认 false。cursor 只在该页 sources 与 cursor 同一事务提交后前进；失败保持旧 cursor。
- DAO 的 conversation 扫描、source ID 回链和 orphan 清理都限定 `source_type=xiaole_conversation`；外部 source 的幂等、分页和删除不能误匹配同名本地 message ID。
- 新增独立 source setting，默认禁用 `xiaobu_memory` adapter；用户启用时说明 Root、LSPosed 增强和采集范围，并允许随时停用或遗忘导入来源。

### 小布 adapter（第一阶段唯一厂商来源）

- 恢复现有 `ColorOsMemoryHooks` 与固定只读查询，不新增任意 URI、表名或 SQL 接口。
- 在原有固定查询合同上增加有界分页导出，将小布记忆、关联订单/行程和收藏地点分别存为 `xiaobu_memory` / `xiaobu_order` / `xiaobu_place` source；不向模型暴露任意 URI、表名或 SQL。沿用已有 `memory_id`、有界选列与 detail specs 生成 source 内容；发生时间只取真实数据库时间字段，抓取时间单独写 metadata。
- 同步在 Xiaole App 回到前台时检查，默认间隔 30 分钟。记忆页提供手动同步。每次最多读取三页，下一次从已提交的 `memory_id` 游标继续。扫完整个来源后，下一次从头核对内容哈希，以发现旧记录更新。小布缺少经过验证的变更流，因此这个流程采用分页复扫。
- Root 是读取前提；LSPosed Hook 桥优先读取加密库。Hook 不可用时，仅允许对 Root 可读且确认是明文 SQLite 的数据库做有界只读快照。
- 同步用稳定记录 ID + 内容 hash 幂等；内容变化时 supersede 旧 source 并重新处理。
- 用户必须单独启用小布 adapter；不将 Root 快照路径、Cookie 或框架内部对象写入 source 元数据。
- adapter 不可用、数据库加密或 schema 不支持时明确报告，不静默切换成假数据。
- 停用只停止未来同步并保留已导入 sources。用户执行“遗忘此来源”时，在事务中删除 source 与 evidence；仅撤回没有其它有效 evidence 支撑的 atom，多来源事实保留并更新证据/修订。

### 其它品牌与小爱

- 华为/荣耀/vivo：先支持 Xiaole 自有结构化记忆和 Android 标准授权源；厂商 adapter 逐个验证真实接口后再加。
- 小爱：保持现有一圈即搜/系统入口；本设计不读取小爱对话历史或私有记忆库。
- 第三方“监听一切”不作为默认实现；以后按每个 App 单独授权、明确数据类型与停止/删除语义。

## 写入策略

- 来源进入 `memory_sources` 不等于事实自动入库。
- 小布来源先进入 `memory_sources`，再由现有抽取/断言管线生成 `memory_proposals`；用户在记忆面板审阅/批准。只有用户对可信 adapter/data kind 明确开启自动吸收时，才允许高置信事实直接提交。
- 历史小布记录不能伪装成 Xiaole 用户对话或直接写入单条事实。adapter 先产出有稳定 source identity、发生时间、原文和安全元数据的 source record；提案必须引用 source 与 span。
- 若小布记录无真实发生时间或版本号，adapter 显式记录缺失字段和抓取时间，不能把抓取时间冒充事件时间。第一阶段不自动把厂商 tombstone 或列表缺席映射成删除；只有用户显式“遗忘此来源/此 adapter 数据”才撤回 source。
- 现有 `MemorySummaryService.summarizeConversation()` 只能扫描本地会话，不能假传小布 source 为某个 conversation。实现须新增 source-batch ingestion/extraction 入口，直接接收有界 `MemorySourceEntity` 列表；按 `source_type` 选择提示模板，保留字段标签与 source span，解析 assertion 后仍调用同一个 `MemoryRepository.write()` 和 proposal/证据合同。
- 小布记忆、订单、地点按数据类型单独形成 source batch；不将整库拼成单个 prompt，也不因“可信来源”跳过敏感过滤、证据校验、重复/冲突检测。
- 纠正、单值冲突、重复内容与来源删除继续使用现有 revision、operation idempotency 和 evidence 清理合同。
- 禁止厂商来源绕过事实校验直接写 `memory_atoms`。

## 目标与非目标

目标：统一来源模型、恢复小布只读导入、来源可审计/可停用/可遗忘、现有 Xiaole 对话来源不丢、同一事实跨来源去重。

非目标：读取小爱对话、对所有 App 做后台无差别监听、恢复 `search_system_memories` 作为每轮实时查询工具、自动把未经确认的厂商内容直接变成高置信事实、把任何厂商账号当作用户 owner。

## 分阶段实现

1. **Schema 与合同**：通用 `MemorySourceInput` / source identity / sync state；Room migration；将已有 conversation sources 迁移为 `xiaole_conversation`，保留 source ID、evidence、owner 和删除清理行为。
2. **小布只读 adapter**：在 App foreground transition 调用 `MemorySourceSyncCoordinator.onForeground()`；先检查 source opt-in、Root 和 cooldown，再恢复固定查询 Hook/Root 边界；App 前台按 30 分钟节流自动同步，记忆页可手动触发；导入 memory/order/place sources；实现增量 cursor、hash 幂等、授权撤销、停用保留与遗忘清理；不暴露旧的模型实时查询工具。
3. **Source batch extraction**：增加通用 source-batch summary/assertion 入口，不能伪造 conversation ID；复用 assertion parser、evidence spans 与 `MemoryRepository.write()`。默认待确认；按 source policy 允许用户对可信类型开启自动吸收。
4. **产品与其它来源**：记忆面板显示 source type、时间、授权与同步状态；再评估标准通知/导入 adapter。小爱/华为/荣耀/vivo 以真实 API 调研结果单独排期。

## 验收

- 旧 `xiaole_conversation` 来源可迁移并保持 owner、evidence、source ID 可解析；删除对话仍按现有规则清理来源。
- 相同 source identity + hash 重跑不重复插入；内容更新生成新来源版本并 supersede 旧版本。
- vendor source 不可作为其它 owner 的证据；角色 owner 与默认助手 owner 隔离。
- 超限、敏感、无权限、厂商 schema 变更均有确定错误，不写入部分 source 或 atom。
- 默认同步只生成提案；可信来源策略可单独开启自动吸收，并支持撤销/禁用。
- 小布 Hook、Root snapshot、source 导入和删除清理都有独立测试；全量验证使用 `scripts/full-test.sh`。

## 用户已确认

- 使用混合 source adapter 方向：小布第一阶段恢复为只读 adapter，小爱保留现有入口但不读取记忆。
- 默认“先提案、可信 source 可自动吸收”。
- 停用 adapter 只停止未来同步并保留已导入 source；显式遗忘会删除 source/evidence，仅撤回没有其它有效 evidence 支撑的事实。
- 小布同步采用 App 前台检查、30 分钟节流并保留手动同步；Root 为必需条件，LSPosed Hook 是增强路径。
- 不做跨品牌假设；没有可验证接口时先使用 Xiaole 自有记忆与标准 Android 来源。

## 独立检查结论

- 厂商记录内容变化时保留 `source_key`、supersede 旧 source 并新增新 hash 版本。第一阶段不按厂商 tombstone、查询结果缺席或全量列表缺席自动撤回 source，避免将分页/权限问题误作删除。
- adapter 停用只冻结同步，不级联删除；用户执行“遗忘此来源”才做 evidence-aware 清理。
- “遗忘单条来源”删除 source 与关联 evidence；仅撤回没有其它有效 evidence 支撑的 atom，多来源事实保留并更新 revision/evidence。“遗忘此适配器导入数据”对该 `owner_key + source_type` 执行同一事务规则。
- 不使用后台定时拉取。App 前台以 30 分钟节流自动检查并保存 cursor；记忆页可手动立即同步。分页未成功提交时不推进 cursor，进程退出后下次前台继续。
- 第一版只提供单来源与整 adapter 的显式遗忘；不导入或推断厂商数据删除标记。

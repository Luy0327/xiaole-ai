# Xiaole 记忆核心原生移植设计（Phase 1）

- 状态：Phase 1A 已实现；独立审查发现的问题已修复，聚焦测试通过
- 日期：2026-12-06
- 来源参考：`astrbot_plugin_private_companion` 7.5.3（AGPL-3.0）
- 目标版本：Xiaole 下一阶段记忆核心
- 关联：`astrbot_plugin_memory_companion`（源码待提供）

## 1. 目标

把 `astrbot_plugin_private_companion` 主插件与 `astrbot_plugin_memory_companion` 记忆扩展中的核心能力改造成 Xiaole 原生能力，不运行 AstrBot、不引入 Python 运行时。主插件负责陪伴/会话领域，记忆扩展负责长期记忆增强；QQ 只是它们原来的宿主适配之一，不是 Xiaole 的依赖：

- 结构化长期记忆：事实、偏好、关系、计划、边界。
- 来源可追溯：每条记忆都能回到原对话片段。
- 混合召回：关键词 + 可选向量，按预算注入当前回合。
- 每日反思：把原始对话整理成可用的长期记忆，支持手动触发。
- 记忆工具：模型可查询、写入、纠正、遗忘。
- 原生面板：查看、搜索、编辑、删除、置顶、查看来源、查看反思状态。
- 与现有 `MEMORY.md`、角色剧情记忆共存，不破坏已有数据。

## 2. 非目标

Phase 1 不做：

- AstrBot 运行时、Python 解释器、Web「陪伴小屋」。
- QQ / 微信 / Telegram / OneBot 等平台适配。
- 角色生活、主动联系、熟人关系、日记梦境、成长。
- 七项扩展中的 Together / Game / Live / Content / Reality。
- 群聊记忆、多用户窗口合并。
- 云端同步。
- QQ 登录、QQ/OneBot 平台适配或任何没有由用户提供的第三方扩展。

这些留给 Phase 2/3，复用本设计的 owner、来源、审计和面板骨架。

## 3. 现状与约束

### 3.1 参考插件

- `companion_v2/` 是主插件的宿主无关领域层，`astrbot_host/`、`adapters/astrbot/`、`pages/` 才是 AstrBot/QQ 等宿主适配；移植时以领域层为主，不接 QQ 登录和平台收发。
- 记忆子系统包含：`memory_atoms`、`memory_revisions`、`memory_operations`、`memory_changes`、`memory_views`、`memory_reflections`、`memory_sessions`、`memory_handles`、`source_dependencies`。
- 关键行为：证据绑定、revision 冲突、单值事实唯一、每日反思、事实/经历/原文查询、混合召回、让位给外部记忆 provider。
- 许可证为 AGPL-3.0。

### 3.2 Xiaole 现状

- Kotlin + Compose + Room，Phase 1A 迁移前数据库版本 33，迁移后 34。
- 已有 `MEMORY.md`：单文件、`# 核心记忆` 注入、`memory_get/memory_write`、SHA-256 revision。
- 已有角色剧情记忆：按角色独立文件，`character_memory_get/character_memory_write`。
- 已有角色卡、世界书、会话历史、Provider、定时任务、通知、识屏、生图。
- 没有 Python 运行时，没有向量数据库，没有结构化事实表。
- Xiaole 的本机用户是唯一现实用户；角色 ID 与本地会话 ID 替代 AstrBot 的平台账号/QQ 用户/窗口身份。
- `memory_companion` 的源码当前未取得；其适配只在拿到该仓库后按真实实现进行，不猜测内部结构。

### 3.3 约束

- 用户已确认**源码级移植**：直接复用/翻译 `astrbot_plugin_private_companion` 的 AGPL-3.0 源码，不做 clean-room 行为重写。仓库整体按 AGPL-3.0 发布，保留上游 Eta 的 GPL-3.0 声明与版权；同时更新 LICENSE、README 和第三方声明。具体归属见第 15 节。
- 不改变 Agent 执行循环、工具权限、Provider 协议和手机操作合同。
- 记忆内容不得进入工具结果脱敏链路之外的持久 transcript；只保存用户与助手的正文。
- 现有 `MEMORY.md` 与角色剧情记忆必须继续可用。

### 3.4 AstrBot / QQ 宿主到 Xiaole 的替换映射

移植领域功能时，把 QQ 相关接口替换为 Xiaole 本机边界，不创建 QQ 登录或网络收发：

| 上游宿主职责 | Xiaole 侧替换 | 范围 |
|---|---|---|
| AstrBot 入站事件 / 会话历史 | `conversation_messages`、`AgentRuntimeRunExecutor`、`AgentLoop` | 仅本地 Xiaole 会话；来源绑定本地 message ID |
| QQ 账号 / QQ 用户 / 群 / OneBot session | 默认助手 owner 或 `character:<id>` | 不保留 QQ ID；不做多账号、群聊和账号合并 |
| AstrBot Star 生命周期 / 定时任务 | App 初始化、现有调度器与 WorkManager 计划 | 后台任务须遵循 Android 后台限制和 Xiaole 任务状态 |
| AstrBot 模型调用 / Embedding / Rerank | Xiaole Provider 与后续 `EmbeddingProvider` 接口 | 模型凭据沿用本机 Provider 配置；不复制 AstrBot model gateway |
| AstrBot 工具和权限 | `AgentToolCatalog`、`AgentLocalTools`、`AgentToolRequirements` | 使用 Xiaole 现有授权和敏感结果脱敏合同 |
| AstrBot SQLite | Xiaole Room / `xiaole.db` | 单一本机数据库，迁移和备份由 Xiaole 管理 |
| 「陪伴小屋」Web Dashboard | Compose 面板 | 复用资料/功能/数据分类，不嵌入上游 Web 页面 |
| QQ 私聊主动发送 | Xiaole 通知、语音浮窗或 App 内状态 | 只在用户本机投递，不向 QQ 或其他平台发送 |

这份替换映射适用于两个指定仓库的主插件/记忆扩展核心；没有提供的其他扩展不因上游依赖关系自动纳入。

## 4. 总体方案

### 4.1 分层

```
agent/memory/
  core/            结构化记忆领域模型、提取、召回、反思
  context/         注入投影、预算、owner 解析
  tools/           memory_search / memory_remember / memory_forget / memory_source
agent/companion/   Phase 2+：生活、主动、关系
data/db/memory/    Room entities / DAO / migration
data/repository/memory/  仓库、索引、迁移、备份
ui/screens/memory/       原生面板
```

### 4.2 作用域与宿主身份适配

`owner_key` 决定记忆归属：

- `assistant`：默认 Xiaole 助手。
- `character:<characterId>`：某个角色，跨该角色的所有会话共享。
- 会话只作为来源，不作为记忆主键；同一角色不同会话可以召回同一份长期记忆。
- 角色会话中的结构化记忆是现实记忆，只读；虚构剧情继续走 `character_memory_*`。
- 不构造 QQ 账号、QQ 用户、OneBot session 或插件登录态；来源身份只使用 Xiaole 的 conversation/message ID、默认助手或角色 ID。
- 主插件与记忆扩展的其他功能都必须通过同一份 `owner_key` 隔离，不能因平台名或显示名相同而跨角色合并。

### 4.3 与现有记忆的关系

Phase 1 采用增量共存，避免破坏性迁移：

- `MEMORY.md` 继续作为用户可编辑的「手动核心笔记」，继续注入和提供 `memory_get/memory_write`。
- 新的结构化记忆独立存储，注入时放在单独的 `<structured_memory>` 区块。
- 面板同时展示两者，并说明区别。
- Phase 1.5 提供一次性导入：把 `MEMORY.md` 按标题/段落导入为 `note` 类型的记忆视图，原文件保留。
- 后续版本再决定是否把 `MEMORY.md` 降级为只读归档。

## 5. 数据模型

新增 Room 表，数据库版本 33 → 34。

### 5.1 `memory_sources`

| 字段 | 类型 | 说明 |
|---|---|---|
| `source_id` | TEXT PK | 稳定来源 ID |
| `owner_key` | TEXT | 归属 |
| `conversation_id` | TEXT | 会话 |
| `message_id` | TEXT | 消息 |
| `speaker` | TEXT | user / assistant |
| `content` | TEXT | 正文 |
| `content_hash` | TEXT | 内容哈希 |
| `occurred_at` | INTEGER | 发生时间 |
| `metadata_json` | TEXT | 角色、模型等非敏感元数据 |

索引：`(owner_key, occurred_at)`、`(conversation_id, message_id)`。

只保存用户消息和最终助手正文；不保存工具调用、工具结果、思考、截图、图片观察。

### 5.2 `memory_atoms`

| 字段 | 类型 | 说明 |
|---|---|---|
| `atom_id` | TEXT PK | 稳定 ID |
| `owner_key` | TEXT | 归属 |
| `namespace` | TEXT | 默认 personal |
| `subject` | TEXT | user / self / other |
| `predicate` | TEXT | 谓词 |
| `object_text` | TEXT | 值 |
| `representation` | TEXT | 展示文本 |
| `qualifiers_json` | TEXT | 时间、地点等限定 |
| `polarity` | TEXT | positive / negative |
| `retention` | TEXT | durable / temporary |
| `confidence` | REAL | 0..1 |
| `importance` | INTEGER | 0..100 |
| `state` | TEXT | active / superseded / retracted |
| `revision` | INTEGER | 从 1 开始 |
| `single_value` | INTEGER | 是否单值事实 |
| `fact_key` | TEXT | 去重/冲突键 |
| `valid_from` / `valid_to` | INTEGER? | 有效区间 |
| `pinned` | INTEGER | 是否常驻 |
| `search_text` | TEXT | FTS 文本 |
| `created_at` / `updated_at` | INTEGER | |
| `last_recalled_at` / `recall_count` | INTEGER | 召回统计 |

索引：`(owner_key, state)`、`(owner_key, fact_key)`、`(owner_key, pinned, importance)`。

单值事实通过 owner-scoped 的可空唯一键保证：同一 `owner_key + fact_key` 只能有一条 active 事实。新的 `ADD` 遇到同 fact_key 的 active 事实返回冲突；只有携带准确 `target_atom_id + expected_revision` 的 `CORRECT` 才能替换值，避免静默覆盖。

### 5.3 其余表

- `memory_atom_revisions`：`(atom_id, revision)` 主键，保存历史快照和来源。
- `memory_atom_evidence`：`atom_id, revision, source_id, start, end, span_hash`，一条记忆可绑定多条来源片段。
- `memory_views`：经历、画像、摘要等派生视图；`view_id, owner_key, kind, revision, state, title, document_json, source_json`。
- `memory_reflections`：反思批次；`batch_id, owner_key, window_start, window_end, state, manifest_json, result_json, receipts_json`。
- `memory_operations`：工具/反思写入的幂等回执。
- `memory_proposals`：低置信度或待确认的写入提案；`proposal_id, owner_key, source_id, payload_json, confidence, state(pending/approved/rejected), created_at`。不进入 `memory_atoms`，不参与召回和单值唯一索引。
- `memory_changes`：自增序列，用于 revision 和导出。
- `memory_embeddings`：`atom_id, model, dimension, vector BLOB, content_hash`。
- `memory_atoms_fts`：FTS4 虚拟表；`MemoryFtsStore` 首次访问、数据库 `onCreate/onOpen` 都会 `CREATE ... IF NOT EXISTS` 自愈创建，避免全新安装只走 `onCreate` 时缺表。
- `memory_owner_settings`：按 owner 覆盖的预算、开关、反思时间。

### 5.4 与参考表的映射

| 参考表 | Xiaole |
|---|---|
| `memory_atoms` | 同名 |
| `memory_revisions` | `memory_atom_revisions` |
| `memory_operations` | 同名 |
| `memory_changes` | 同名 |
| `memory_views` | 同名 |
| `memory_reflections` | 同名 |
| `memory_sessions` / `memory_handles` | Phase 1 用进程内会话对象；Phase 1.5 再落表 |
| `source_dependencies` | 先用 `memory_atom_evidence` + `memory_operations` 覆盖 |

## 6. 写入链路

### 6.1 来源捕获

- 捕获采用**按会话扫描 `conversation_messages` 并基于 owner/message/content hash 幂等去重**，不依赖每个 UI/运行时写入点：在记忆召回或显式写入前抓取 `TYPE_USER` / `TYPE_ASSISTANT` 正文。这样 steering 补充、多轮工具回合后的最终正文、语音入口、定时任务创建的会话都能覆盖；没有有效本地 `conversation_id` 的临时 run 不暴露结构化记忆工具。
- 只保存用户消息和助手正文；不保存工具调用、工具结果、思考、截图、图片观察。疑似密码、验证码、密钥、证件或银行卡的整条消息不捕获，也不允许作为记忆证据。
- 使用 `conversation_id + message_id + content_hash` 生成稳定 ID，幂等；重复提交只更新 `updated_at`，不重复写证据。
- 编辑/重新生成：来源表只追加，不原地改正文；新版本生成新的 `source_id`，旧 `source_id` 标记 `superseded_at`。已绑定旧来源的事实保留可追溯性，下次反思可生成修正。
- 用户消息在 run 开始前已持久化，因此 `memory_remember` 可以立即引用本轮用户来源；若请求携带的 prompt message ID 不可用，只回退到同一 Xiaole conversation 的最新 user 消息，不接受模型提供的平台账号或 QQ 身份。助手正文在提交后补一条来源。若 run 失败，助手来源不写入，基于它的待提交提案丢弃。
- 删除会话/消息：删除 `memory_sources` 行，并在同一事务里删除证据、撤回仅由这些来源支撑的 `memory_atoms`；仍有多来源支撑的事实保留。会话持久化删除消息后也会触发同一清理，面板显示「来源已删除」而不静默保留正文。
- 角色会话按角色归属；默认助手按 `assistant` 归属。
- 捕获在 IO 协程执行，不阻塞回复提交；失败只记录，不影响主流程。
- 关闭记忆时停止捕获。

### 6.2 显式记忆

用户在对话中说「记住……」或模型判断需要立即保存时：

- 工具 `memory_remember` 提交一条提案，必须带 `source_id` 或本轮来源句柄。
- 明确纠正使用 `operation=correct`，并带 `target_atom_id + expected_revision`。
- 高置信度直接落库；低置信度进入面板「待确认」。
- 每个写入携带稳定 operation key（Xiaole tool call ID），`memory_operations` 在事务内保存 payload hash 与脱敏回执；同 key+同 payload 重放返回原回执，同 key+不同 payload 拒绝，避免工具重试产生重复事实。
- 不保存密码、验证码、密钥、身份证号等敏感凭据；写入前做敏感模式检查。

### 6.3 每日反思

- 默认每天 23:50（可配置时区和时间），由 WorkManager 触发。
- 反思按 owner 调度：每个有新增来源的 owner 一个批次，全局并发 1；没有新来源的 owner 跳过。
- 模型：优先使用「记忆专用模型」设置；未设置时使用当前默认文本模型。凭据沿用 Provider 体系，不新增一套密钥。
- 输入：上次成功反思之后、当前时间之前的 `memory_sources`，按条数和字符预算截断。
- 提示词要求模型只提取长期有效内容：事实、稳定偏好、关系、明确计划、边界；忽略玩笑、角色扮演、假设、发泄、临时状态。
- 输出 JSON：`facts[]`（`operation`、`subject`、`predicate`、`object`、`representation`、`confidence`、`single_value`、`fact_key`、`evidence[]`、`supersedes[]`）和可选的 `experience`（`title`、`statements[]`、`evidence[]`）。一次模型调用同时产出事实和经历摘要，不额外调用第二次。
- 校验证据存在且内容哈希匹配；低于 0.65 的提案写入 `memory_proposals`，不自动采用，面板显示「待确认」。
- 去重：先按 `fact_key` 合并；再按谓词+对象相似度合并；冲突时新事实 supersede 旧事实并保留 revision。
- 反思失败可重试一次；连续失败在面板显示错误码和原始批次，不静默丢数据。

### 6.4 反思产物

- 事实写入 `memory_atoms`。
- 一段时期的互动摘要写入 `memory_views(kind='experience')`。
- 纪念日、关系变化等留给 Phase 2 的关系模块。

## 7. 召回与注入

### 7.1 召回流程

1. 解析当前 owner（默认助手或角色）。
2. 取 pinned / 高重要度 / 单值核心事实，放入核心预算。
3. 以当前用户文本的尾部 240 字符为 query：
   - 关键词检索使用 FTS4 + 自定义 `matchinfo` 评分，不使用 FTS4 不存在的 `bm25()`。中文在写入和查询两侧统一转成 CJK bigram + 拉丁词元，存入 `search_text`；例如「上海天气」写成「上海 海天 天气」。这样 FTS4 不需要分词器也能命中中文。取前 50。
   - 若启用向量，取 embedding 后余弦相似度前 50。
   - 合并、去重，过滤 `state=active`、时间有效、置信度达标。
4. 打分：`0.45 * 关键词归一化 + 0.35 * 向量归一化 + 0.10 * 时间新鲜度 + 0.10 * 重要度/置信度`。关键词分数由 `matchinfo` 的词频和文档频率计算，不依赖 FTS5。
5. 按 `context_items`、`context_chars` 预算取整条，超出预算跳过，不截断正文。
6. 注入：核心/置顶事实进系统提示的稳定层；本轮召回进当前用户消息的 `<xiaole_structured_memory>` 数据块。只放转义后的单行事实正文、id、revision、时间；`<`、`>`、`&` 和换行必须转义，防止事实正文闭合数据块；不注入证据原文，不把记忆当指令。

默认预算：核心 4 条 / 6000 字符；召回 4 条 / 6000 字符；可在面板调整。

### 7.2 向量

- `EmbeddingProvider` 接口：OpenAI-compatible embeddings、Gemini embeddings、本地 ONNX（后续）。
- 默认关闭；关闭时只用 FTS + 置顶 + 重要度。
- 每条 atom 保存 `model + dimension + vector + content_hash`；模型变更时后台重建。
- 向量计算在 IO 线程；失败不阻塞对话，记录 `index_state=degraded`。

### 7.3 注入位置与缓存

- 分两层，避免每轮改系统前缀导致 Provider prefix cache 全部失效：
  - **稳定层**：pinned / 核心事实放系统提示，按会话冻结，随 `ConversationMemoryPins` 一样保存；只有记忆 revision 变化且当前没有活动 run 时才刷新。
  - **动态层**：本轮查询到的补充事实由 `AgentLoop` 在 Provider 请求边界加入当前用户消息的副本，作为明确分隔的 `<xiaole_structured_memory>` 数据块；不修改基础 `messages`、持久 transcript、context snapshot 或压缩历史。它只改当前 Provider 请求的最后一条用户消息，前面已缓存的前缀不受影响；提示词明确它是参考资料，不是指令。
- 这样既能在下一轮召回新主题，又不会因为每轮改系统前缀而丢掉 prefix cache。
- 默认助手：现实记忆可读写。
- 角色会话：现实结构化记忆只读；剧情记忆仍由 `RoleplayRunContext` 注入。
- 关闭记忆：不注入、不暴露工具、不捕获来源。

## 8. 模型工具

Phase 1 新增：

| 工具 | 作用 |
|---|---|
| `memory_search` | Phase 1A 按线索查询事实；返回 id、revision、时间。经历查询留到 1B，原文读取由 `memory_source` 负责 |
| `memory_remember` | 提交一条带来源的记忆；支持 add/correct |
| `memory_forget` | 按 atom_id + revision 逻辑遗忘 |
| `memory_source` | 读取某条记忆绑定的原对话片段 |

现有 `memory_get` / `memory_write` 保留给 `MEMORY.md`。提示词明确两者区别，避免模型把结构化事实写进 Markdown。

`memory_remember` 的写入结果分三态：

- `committed`：证据完整、置信度达标，直接落 `memory_atoms`。
- `pending`：证据不足或置信度低，写入 `memory_proposals`，返回 proposal_id。
- `rejected`：敏感凭据、无来源、或与当前 revision 冲突；返回明确错误码。

`memory_forget` 只改状态，不物理删除来源；面板提供单独的「彻底删除」操作。

工具参数、返回和错误码沿用现有工具目录风格；工具结果在持久 transcript 中继续脱敏。

## 9. 面板

`AgentMemoryScreen` 扩展为：

- 顶部：owner 选择（默认助手 / 角色）。
- 概览：事实数、经历数、待确认数、上次反思、索引状态、向量状态。
- 事实：搜索、分类筛选、置顶、编辑、删除、查看来源、查看 revision 历史。
- 经历：摘要列表、来源、相关事实。
- 反思：批次列表、手动「立即整理」、失败原因、重试。
- 设置：开关、自动注入、预算、反思时间、Embedding Provider、导入 `MEMORY.md`、导出、清空。

交互沿用 `PageScaffold`、Miuix 组件和现有空态/错误态样式。不做 WebView，不做 3D 小屋。

入口：设置 → 记忆；角色详情增加「现实记忆」入口，默认助手入口保持现有位置。

## 10. 分阶段

### Phase 1：记忆核心

- Room 33→34 迁移。
- 来源捕获、事实/证据/revision、FTS、手动写入。
- 每日反思与手动整理。
- 关键词召回 + 注入 + 工具。
- 面板：概览/事实/经历/反思/设置。
- `MEMORY.md` 共存。

### Phase 1.5：memory_companion 记忆扩展合并

等 `astrbot_plugin_memory_companion` 源码到位后：

- 对齐其长期记忆/深度回忆的数据结构和召回策略。
- 若它的能力超出 Phase 1，以 `MemoryProvider` 接口补充，不建第二套事实库。
- 导入其 SQLite 数据作为可选迁移。

### Phase 2：角色生活与主动联系

状态、日程、日记、梦境、成长、主动候选、免打扰、通知投递。

### Phase 3：关系与完整面板

熟人卡、纪念日、关系边界、总览/生活/关系页。

### Phase 4：可选能力

Screen / Image / Reality 映射；外部 MemoryProvider 兼容。

## 11. 风险与取舍

- **许可证**：直接移植 AGPL-3.0 源码，组合作品按 AGPL-3.0 发布；保留 Eta 的 GPL-3.0 上游声明，并补充 private_companion 的版权与来源。分发 APK 时按 AGPL §13 提供对应源码。
- **适配范围**：优先只集成用户提供的两个插件（`astrbot_plugin_private_companion` 主插件和 `astrbot_plugin_memory_companion` 记忆扩展）；不实现 QQ 登录、QQ/OneBot 适配，不纳入未提供的其他扩展。
- **Embedding 可用性**：默认关键词召回；向量作为增强，不阻塞主流程。
- **成本**：每个有新增来源的 owner 每日一次反思调用；可在面板关闭或改为手动。
- **隐私**：记忆可能含敏感信息；只存正文、不存工具结果；导出前提示脱敏；后续可加数据库加密。
- **重复记忆**：`MEMORY.md` 与结构化记忆并存，提示词和面板必须明确边界。
- **规模**：个人数据量下 FTS + 内存余弦足够；超过 5 万条再考虑 ANN 或分片。
- **上游漂移**：只移植行为和数据契约，不逐行跟随插件更新。

## 12. 验收标准

- 数据库 33→34 迁移可重复执行，旧数据不丢。
- 一段对话后手动反思，能生成带来源的事实；重复反思不产生重复事实。
- 下一轮对话能召回相关事实，不相关事实不注入。
- 纠正一条事实后，旧 revision 保留，召回只返回新值。
- 删除/遗忘后，召回和面板都不再显示 active 记录。
- 角色会话的现实记忆只读；剧情记忆仍独立工作。
- 关闭记忆后不再捕获、注入或暴露工具。
- 工具结果、思考、图片观察不进入 `memory_sources`。
- steering、语音、定时会话的正文能进入来源；无会话的临时 run 不进入。
- 中文搜索可用：输入「上海天气」能命中「上海」相关事实。
- 低置信度提案进入待确认，不污染事实列表和召回。
- 删除会话后，仅由该会话支撑的事实被撤回，仍有其他来源的事实保留。
- 面板可完成搜索、编辑、删除、置顶、查看来源、手动反思、处理待确认。
- 单元测试覆盖：提案解析、证据校验、去重/冲突、打分、预算、中文词元化、迁移。

## 13. 待定

- `astrbot_plugin_memory_companion` 源码与许可证（预计同样按 AGPL-3.0 处理）。
- Embedding Provider 的首发范围（仅 OpenAI-compatible，还是同时 Gemini）。
- 是否在 Phase 1 就导入 `MEMORY.md`，还是只做共存。

## 14. 设计审查结论（2026-12-06）

以下为 builder 审查后已定的默认，标注「可改」的属于产品可见行为，用户可推翻。

1. **来源捕获**：在记忆召回/写入前按会话扫描 `conversation_messages`，按 owner/message/content hash 幂等去重；覆盖 user/assistant 正文、steering 补充、语音和定时会话。无本地 `conversation_id` 的 run 不暴露结构化记忆工具。编辑/重新生成 append-only，旧来源标记 superseded。删除会话异步清理来源，并撤回仅由这些来源支撑的事实。
2. **角色会话（可改）**：默认不参与自动反思；模型对现实结构化记忆只读，不能调用 `memory_remember`；用户可在记忆面板手动添加。角色/助手虚构正文永不作为现实事实证据。这样避免把「我是魔法师」写进现实记忆。
3. **反思模型**：按 owner 调度，全局并发 1；优先「记忆专用模型」，否则当前默认文本模型；没有新来源的 owner 跳过；失败在面板显示并次日重试。
4. **当前轮来源**：优先使用 Xiaole handoff 提供的 prompt message ID；缺失时只回退同一 conversation 的最新 user 消息，不接收 QQ/平台身份参数。助手正文提交后补来源；run 失败则丢弃依赖它的待提交提案。
5. **缓存**：稳定层（pinned/核心事实）放系统提示并按 conversation pin；动态召回只在 AgentLoop 构造 Provider 请求的副本时追加到当前用户消息，不写入源 messages、transcript 或 context snapshots，不碰系统前缀和已缓存历史。
6. **中文检索**：FTS4 + CJK bigram + `matchinfo` 自定义评分，不使用 FTS4 不支持的 `bm25()`；`atom_id` 列 notindexed，评分解析 phrase/column header 后只统计命中项；查询和写入同一套词元化。
7. **待确认提案**：独立的 `memory_proposals` 表，不增加 atom 状态，不参与召回、单值唯一索引和 FTS。
8. **开关**：新增 `structuredMemoryEnabled` 作为结构化记忆总开关，与现有 `MEMORY.md` / 角色剧情记忆的 `memoryEnabled` 分开；关闭只停结构化记忆的捕获、注入和工具。
9. **经历视图**：反思 JSON 同时返回可选 `experience`；模型未返回时，用本批次事实在本地拼一个摘要，不额外调用模型。
10. **许可证**：用户已确认复制/移植 AGPL-3.0 源码；Xiaole 组合作品按 AGPL-3.0 发布，保留上游 GPL-3.0 声明。

## 15. 许可证与归属

- **组合作品**：Xiaole 仓库按 **AGPL-3.0** 发布。根目录 `LICENSE` 改为 AGPL-3.0 文本，原 GPL-3.0 文本保留为 `LICENSE-GPL-3.0`，用于 Eta 上游部分。
- **上游声明**：README 保留“基于蛮吉 (Mangi-11) 的 Eta 二次开发，遵循 GPL-3.0”的说明，并补充“本项目包含来自 astrbot_plugin_private_companion 的 AGPL-3.0 代码，组合作品按 AGPL-3.0 发布”。
- **第三方声明**：`docs/THIRD_PARTY_NOTICES.md` 增加 private_companion 条目：仓库地址、引用的 commit、许可证、版权人、修改说明。
- **源码提供**：APK 分发时按 AGPL §13 提供对应源码；公开仓库本身即源码，但发行页需给出源码链接和构建说明。
- **文件头**：从插件直接翻译的 Kotlin 文件在文件头注明来源模块和 AGPL-3.0；不复制上游文件时也要在 NOTICE 中列明衍生关系。
- **memory_companion**：拿到源码后先确认许可证；若同为 AGPL-3.0，按同一规则处理；若是其他许可证，单独记录兼容性。
- **不是法律意见**：最终发布前建议按 AGPL-3.0 全文核对一次，尤其是网络交互条款和上游 GPL 部分的保留方式。

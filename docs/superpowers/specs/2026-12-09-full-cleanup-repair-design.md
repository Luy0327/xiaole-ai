# 全量清理与缺陷修复设计（2026-12-09）

## 意图

以当前工作树为基线，修复二轮审计确认的行为缺陷，清理已证实的内部死代码、重复逻辑、失效文档/CI 与未使用资源，并在每个修复单元中执行“先写失败测试、确认失败原因、实现、运行定向测试和关联回归测试”。实现过程中重新核实审计判断，遇到反证就撤销该条清理，不为了清单数量删除仍有用途的代码。

## 目标

1. 修复角色记忆 scope 解析、记忆操作异步竞态、诊断页面权限导航/本地化、Subagent `update_plan` 泄漏、Root worker stdout 缺失、人物 band 不一致和 CI 参数/产物名失配。
2. 清理上轮 A 类中在当前树仍成立的 app-internal 零消费者符号、测试、未接线 UI 链、失效重复逻辑与未使用资源；逐个证明无生产消费者后再删。
3. 修正文档、发布说明、脚本和配置，使其符合当前代码、工具目录、仓库结构与构建产物。
4. 保留有效的外部协议、数据库向前迁移、用户既有数据与用户文件语义；只移除被推翻的内部方案和纯内部兼容垫片。外部兼容未能证明过期时保留，不按“旧”字样机械删除。
5. 保留当前工作树已有的全部用户改动；不重置、不覆盖、不提交。

## 非目标

- 不重做 UI 视觉设计，不改变业务语义，除明确列出的缺陷修复。
- 不删除有效 MCP 旧协议协商、Xposed/Hook 运行入口、Room 数据迁移或对用户文件/归档的恢复能力。
- 不运行 Root/su/adb 操作，不在真机执行需要授权的动作。
- 不把静态审计包装成真机或发布验证；无法在当前环境运行的检查明确标记。

## 方法比较

### 方案 A：一次性并发修改所有审计项

速度快，但共享文件和交叉依赖多；Root worker 输出、IPC、任务注册表和 Binder 合同尤其容易产生互相覆盖和未经验证的协议变化。

### 方案 B：按风险与依赖分批修复（采用）

先修高风险行为与 CI，再清理内部死路径，再修文档资源并做全树回归。每个子问题独立做 TDD，组内并行只安排不重叠文件的任务；协调者持有集成与全量测试。代价是步骤较多，优点是可以逐条确认审计结论，没有必要的清理随时停下。

### 方案 C：只修功能缺陷

冲突面最小，但会留下已确认的旧内部实现、未使用资源和错误文档，不满足“全量修复”。

## 架构与实施决定

### 第一批：行为缺陷和构建故障

- 角色记忆入口从 `RoleplayBinding` JSON 恢复角色 ID/名称，再构建 `MemoryScopeUi`；拒绝损坏 JSON 和无效 ID。读取失败不能将 scope 错配给别的角色。
- 记忆页所有异步写操作在主线程冻结 owner/scope revision/目标 conversation/表单快照。异步完成或失败只有在 scope revision 仍相同且 conversation 仍匹配时更新当前 UI；旧请求的错误不能清掉新 scope 的 loading。
- `summarizeNow` 必须使用点击时冻结的 conversation 与 owner，并验证 owner 与该 conversation 的 roleplay binding 一致；角色只读 scope 不允许触发总结。
- 诊断权限行按权限 ID 打开现有 `AppRoute.Permissions`/对应系统设置，不再 push 回诊断页。Root、worker 标题、状态和版本格式用已有或新增资源，不输出原始枚举名。
- `SubagentProfile.FORBIDDEN_TOOLS` 禁止 `update_plan`，覆盖 wildcard、显式指定与预设/缺省 profile；保持父 run 的工具执行链不变。
- 人物 band 使用 `MemoryWeightCalculator` 的唯一阈值与 canonical band 值。既有已存 band 作为展示回退时显式处理已知旧值，不做 schema migration，不改变已有 weight 数值。
- CI 的 Gradle property、APK 名称、artifact 名称、发版文档统一到 `xiaole.buildMetadata` 和实际 `XiaoleAI-v$versionName.apk` 产物。

### Root worker 输出链（第一批，单独设计评审重点）

输出修复必须连通进程采集、bounded drain、注册表结果、Root 侧 spool 生命周期、Binder 读取和 App 侧 `BoundedRootCommandExecutor.Result`，不能只填 `inlineTail`。

- stdout/stderr 以现行接口承诺的合并输出流采集。必须并发 drain 子进程输出与 wait，避免管道填满导致子进程卡死；即使达到保留上限，也继续 drain/discard 到 EOF。
- 每任务所有 retained bytes（spooled prefix + inline suffix）合计不超过 1 MiB；内联尾不超过现行 16 KiB，spooled prefix 必须占用 `min(retainedBytes, 1 MiB) - inlineTail.size`，不能在 1 MiB spool 之外额外再加 16 KiB。capture 保留真实输出开头的前 1 MiB：spool 存该窗口除最后 inline tail 外的 prefix，inline tail 是该窗口的 suffix；超过窗口的数据继续 drain/discard 并置截断。系统 spool 总预算 256 MiB，spool reservation 保守占用 1 MiB 磁盘预算以便并发时可先承诺后写入。若 reservation 失败，整个任务退化为只保留全流滚动 inline tail、`spooledByteCount=0/outputTruncated=true`，且不留部分 spool 文件。所有路径均有明确清理语义。
- submit metadata 的 `outputByteCount` 表示本次可交付的 retained bytes（不含已丢弃的真实进程输出）；`spooledByteCount` 是可经 Binder offset 读取的 spool prefix 长度；inline tail 是不重叠 suffix，满足 `outputByteCount == spooledByteCount + inlineTail.size`。超单任务 1 MiB 只保留 bounded prefix/inline suffix，`outputTruncated=true`。预算拒绝 spool 或 capture 文件失败时仅保留 inline tail，`spooledByteCount=0`、`outputByteCount=inlineTail.size`、`outputTruncated=true`。
- 分块输出读取以 `(binderCallerUid, androidUserId, sourceType, sourceTaskId, workerInstanceId, workerTaskId, generation, offset)` 为身份；请求另带 maxBytes，单 Binder 响应完整 Bundle/Parcel encoded size（含 metadata、identity 和 payload bytes）不超过 `MAX_RESULT_BYTES`。新增 `MAX_RESULT_CHUNK_BYTES = MAX_RESULT_BYTES - 16 KiB` 作为 payload 上限，并在服务端编码后验证实际 Parcel size；超限拒绝而不发送 oversized response。offset 范围仅覆盖 `[0, spooledByteCount)`。同一 offset 的重复请求返回相同字节；客户端完整收齐 spool prefix 后拼接不重叠 inline tail，再以最终 spool offset 显式 ACK。ACK 前保留 spool，断连/重试不得删除；ACK 只删除输出文件，sidecar 保留原 TTL。Root spool 路径/内部 token 不暴露给 App，也不接受调用者提供 UID、绝对路径或 spool token。
- 256 MiB 总预算通过 spool manager 原子 reservation：超过 16 KiB 且开始 spool 时，为该 capture 保守预留最多 1 MiB；并发 capture 计入 reservations。预算不足不创建 spool，不驱逐任何未 ACK 数据，不拒绝已开始任务；保留滚动 inline tail 并令 `outputTruncated=true`。文件写/rename/取消失败删除临时文件并释放 reservation；成功 finish 将 reservation 收缩到实际文件字节数；ACK/TTL 删除文件并在同一锁内释放已用预算。
- TTL 到期处理先将对应 registry task 转为 `TASK_RESULT_EXPIRED` tombstone，再删 spool/sidecar；tombstone TTL 不短于 sidecar TTL。RootService 在启动以及 submit/query/read/ack 入口运行有界清理，避免只留 sidecar 清理器却无 registry 状态转换调用点。
- Root worker Binder 协议升级为 v2。App 连接后先通过 health 确认协议版本和 `workerInstanceId`；旧 daemon 不支持 v2 时 fail-closed 并提供“重启服务/设备”提示，不回退旧 Bundle、不降级 App UID，也不尝试无证据的强制 daemon 重启。新旧协议共用的原 Binder 事务码不重编号，v2 增加新事务码。
- **任何不确定的 submit reply 都不得盲目重放命令。** Client 断连后先连接并读取 v2 health，再用原始 `(sourceType, sourceTaskId)` 查询 registry：同一个 `workerInstanceId` 且明确 `NotFound` 时，证明该实例未登记任务，可使用完全相同 request 重试；同实例 `Found` 且非终态时，在原 task deadline 内以 query 有界等待终态，终态后读结果；`Found` 终态直接读；`Tombstone`、`Unreachable`、daemon instance 变化或无法确认时，fail-closed 报结果未知，由 App reconciliation / 用户核对，不在新 daemon 上重放可能有副作用的命令。duplicate submit 若返回 ACCEPTED/RUNNING 只触发 query 等待，绝不重新 start。
- 相同请求的 duplicate 不重复执行，也不得重复删除/交付输出；结果拉取与取消、TTL 清理并发时结果状态一致。
- 如果在设计评审或实现分析中发现当前 Binder/生命周期无法保证以上约束，先调整这部分设计并重新评审，不退化成无界内存缓冲或 Root 文件直读。

### 第二批：已证实内部遗留

- 清除旧 ColorOS 每轮 search/orders/places 工具实现与只为这些入口存在的应用内测试、alias、权限/UI 映射；保留 `export_page`、Hook-first 查询、Root 明文 SQLite 有界快照 fallback。因为 Hook operation 属跨进程协议，在未确认所有调用者同版本前保留 decoder/白名单；若实现经测试证明 operation 处理端与调用端无独立版本语义，报告具体证据后再决定。
- 清除无生产调用方的旧单条 active-run IPC、`drainCompletedRuns()`、已证实无消费者的 DAO/repository 方法、harness 不可达分支和零散死方法。测试只为被推翻实现存活的，一并删除；有效外部格式与数据回放测试保留。
- D12 通知兜底目前无生产 UI 宿主。采用删除整条未交付链的方案：fallback signal/projection/component、专属字符串和只服务该链的服务查询口；保留真正用于通知/执行控制的事实源与其他消费者。删除前逐项查重调用，确保 `isExecutionActive`/dismissed 状态若有其他消费者则保留。
- 清理 `TaskDetailUi` 未读取身份字段，修复诊断模型写-only 局部变量，删除低风险单符号候选；对测试/反射/Room/Manifest/DI 字符串调用进行全仓验证。
- unused resources 以源码、测试、所有 values 变体、XML、Manifest、动态资源查找交叉确认后按 locale 成套删除。只删除能证明无消费者的资源，不因 lint 报告单独删除。
- 对重复 band/停止状态/tool schema 等只抽取无语义变化的公用逻辑；阈值和值的行为变化由第一批 band 单独测试，不做广义代码风格重排。

### 第三批：文档、配置与验证

- 修正 `AGENT_RUNTIME.md` 提示结构和 catalog 路径、工具合同与测试列表；同步 README 中英文结构化记忆口径；修正 `TECHNICAL.md` 终端工具名称、DexKit 版本、当前 Settings 导航口径、角色记忆面板状态等已验证差异。
- 修正 `.github/RELEASING.md`、workflows 和 Gradle 的一致命名；修正可移植脚本入口和真实引用。空 `tools/`、忽略日志与 `.egm`/plans/specs 历史归档不做自动删除，除非有确定引用/基线证据；不为“整洁”删过程材料。
- 用 `git diff --check`、完整单元测试/项目规定全量测试和 debug 构建验证。若 Android 环境阻止构建，保留完整错误和替代静态验证记录，不声称通过。

## 保留与删除判据

- 保留：MCP 真实外部协议兼容、Hook 跨进程已登记 operation 的接收边界、Room schema/data migrations、旧用户文件/rootfs 路径、可导入归档/备份和历史 transcript 的用户数据恢复、Manifest 声明入口、来源许可证注释。
- 删除：只有确定属于 app 内被推翻方案或没有生产/外部消费者的私有实现、兼容 alias、死 UI/资源、死测试与过期说明时。
- `toLegacyBundle()` 等旧写入测试 helper 与旧格式读取分别判定；如读取只保护持久化用户数据则保留读取但停止生产写入；若只保护已经废弃的 app-internal 临时 IPC 且不含用户数据，删除读写和只验证旧方案的测试。
- 审计条目不因上轮编号自动成为需求。实现前重扫当前符号和调用边，发现基线变化就更新计划。

## 验收

1. 每个行为缺陷都有先失败后通过的回归测试。每个独立修复单元完成后先跑针对性测试，再跑完整项目测试、lint 和 debug assemble；修复失败后分析是否为修复引入/暴露、误报或既有基线问题，修正并重跑完整验证后再进入下一修复单元。
2. Root worker 输出具备有界采集、无死锁、身份隔离、截断（任务字节上限与 spool 预算拒绝均验证 `outputTruncated=true`）、offset 重试、ACK、超时/取消/duplicate 幂等、spool 预算和清理测试。
3. 三语言新增 UI 字符串键保持一致；被删除资源在全仓不存在动态/静态消费者。
4. CI Gradle property 与 APK/artifact 路径统一，并至少由可本地验证的 Gradle 配置/任务或 workflow 静态检查覆盖。
5. 最终清理清单说明修复、删除、保留及其证据；没有修改审计范围以外的用户工作。
6. 所有验证结果从当前最终工作树新鲜运行，明确未运行/无法运行的检查。每轮验证后复核 `git diff`，确保变更只涉及本轮目标且没有丢失已有工作。

## 当前工作树基线

开始实现前记录 `git status` 和 `git diff` 快照。既有未提交改动属于其他智能体的用户工作，本项目采用原地分批修复，只在计划列出的行/文件上做精确增量编辑；每批开始和结束重新检查状态，任何超出预期的外部变化立即停止该批并重新分析。

# Root worker v2 有界输出实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development. Root worker Tasks 1–5 严格串行，每任务 test-first，fresh reviewer 再进入下一任务。Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让 Root worker 一次性命令安全提供完整的有界 stdout，同时不死锁、不泄露 Root 路径、不丢失 ACK 前结果。

**Architecture:** worker 用合并输出 pipe 并发 drain 与 wait；流式 collector 维护 ≤16 KiB inline tail 和 ≤1 MiB per-task 保留预算，需完整输出时写 Root-private spool。App 经 v2 Binder health 握手，以任务身份和 offset 重试读取，读完 ACK；Binder 不传 path 或 spool ID。全局预算满时不逐出未交付数据，当前任务继续但 `outputTruncated=true`。

**Tech Stack:** Kotlin/JVM, Android Bundle/Parcel/Binder, libsu RootService, JUnit/Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-09-full-cleanup-repair-design.md`

## Global Constraints
- 保留当前 dirty worktree，不 reset/stash/commit。
- protocol v2；所有旧 transaction code 不重编号；旧 daemon health 版本不符即 fail-closed，无旧协议/App UID fallback。
- App UID 从不打开 Root spool，不接收任意文件路径或内部 spool ID。
- 每 task 所有 retained bytes 合计 ≤1 MiB（spooled prefix + inline suffix；inline ≤16 KiB 且必须从每任务总额中扣除）、全局 spool ≤256 MiB、完整 Binder Bundle/Parcel response ≤`RootWorkerContract.MAX_RESULT_BYTES`。
- complete output 不可取回时复用 `outputTruncated=true`；不新增 `outputUnavailable`。
- ACK 前 spool 可按相同 offset 重试；同 instance `Found` 非终态时有界 query 到终态；duplicate submit 返回 ACCEPTED/RUNNING 只 query，不重新 start。只有同一 worker instance 明确 query `NotFound` 才能 exact-request 重试；不同 worker instance/Tombstone/Unreachable/查询不确定一律 fail-closed，绝不盲目重放副作用命令；预算不驱逐未 ACK 输出。

## Review Focus
1. stdout/stderr 并发写超管道容量、任务 timeout/kill 时无死锁。Task 2。
2. 1 MiB 与 256 MiB 限制、预算拒绝 spool 的截断语义。Task 2/3。
3. ACK 前断连和重复 offset 保留同一内容；ACK 后不再交付。Task 3/4。
4. caller UID/user、source identity、generation 交叉读取保护。Task 4。
5. v1 daemon 不支持 v2 health/transactions 时明确 fail-closed。Task 5。

---

### Task 1：v2 结果合同、Bundle codec 与 Binder transaction

**Files:** `RootWorkerContract.kt`、`RootWorkerTransport.kt`、`IRootWorker.kt`、contract/transport tests。

**Interfaces:**
- `CURRENT_PROTOCOL_VERSION = 2`。
- result metadata 含 `outputByteCount: Long`（可交付 retained bytes）、`spooledByteCount: Long`、`inlineTail: ByteArray`、`outputTruncated: Boolean`。满足 `outputByteCount == spooledByteCount + inlineTail.size ≤ 1 MiB`；保留真实进程输出开头的前 1 MiB：spool prefix + 该窗口末尾 inline suffix 不重叠，超过窗口的真实输出 drain/discard；reservation 失败时丢弃本任务所有已写临时 spool，只返回全流滚动 inline tail 并置 truncated=true。不得含 spool token/path。
- `readOutput(sourceType, sourceTaskId, workerInstanceId, workerTaskId, generation, offset, maxBytes)` returns matching task identity + chunk offset/end + bytes + eof + truncation；offset 只覆盖 spool prefix `[0, spooledByteCount)`；`maxBytes ≤ MAX_RESULT_CHUNK_BYTES = MAX_RESULT_BYTES - 16 KiB`，服务端还须验证完整编码响应 ≤ MAX_RESULT_BYTES。
- `ackOutput(sourceType, sourceTaskId, workerInstanceId, workerTaskId, generation, expectedSpoolByteCount)` returns acknowledged/known 状态；服务端验证当前 registry generation。
- 服务端必须在实际 `Parcel` 响应编码后检查 parcel data size ≤ `MAX_RESULT_BYTES`；若 metadata 仍导致超限则返回稳定 `OUTPUT_RESPONSE_TOO_LARGE` 错误，不发送大 Bundle。
- 新 Binder transaction 使用空闲新编号，既有事务码不动。

- [ ] 为 metadata/accounting/codec/Bundle roundtrip、retained accounting ≤1MiB、首1MiB spool-prefix+inline-suffix 非重叠、超过1MiB丢弃、inline-only、预算拒绝时清除 partial spool 且仅保留全流 inline tail、encoded Parcel 响应大小、路径/token 不暴露写 failing tests，运行确认失败。
- [ ] 为 protocol 2、chunk response DTO 与 codec 增加实现。
- [ ] 为新增 Binder 方法增加 Stub/Proxy dispatch，保留原事务码。
- [ ] 测试 invalid offsets/maxBytes、oversized chunks、缺字段/未知 query 状态。

### Task 2：并发 drain 与流式 bounded spool capture

**Files:** `RootWorkerSupervisor.kt`、`RootWorkerResultSpool.kt`、supervisor/spool tests。

**Interfaces:** `RunOutcome.Exited(exitCode, output: CapturedOutput)`；capture 给 prefix spool ref、retained byteCount、inline tail suffix 和 truncation，且 prefix+tail 总计 ≤1 MiB。Supervisor 使用 `ProcessBuilder.redirectErrorStream(true)` 合并 stderr 与 stdout。

- [ ] 为 fake LaunchedProcess 可控 stream 写失败测试：输出超过 pipe 容量的情况下 concurrent wait/drain 完成；超时 kill 后 drain 线程结束；UTF-8 多字节跨 chunk 仍保留原始 bytes。
- [ ] 增加 `beginCapture(taskKey, maxBytes)` writer API：`append(ByteArray)`、`finish()`；stream 中前1 MiB先写临时 spool，inline tail 从该窗口切下末尾 ≤16KiB，finish 将 spool 截成不重叠 prefix，满足 aggregate retained ≤1 MiB。
- [ ] 实现合并 stream 的并发 drain/wait；达到保留上限后仍 drain/discard 到 EOF，正确设置 truncation。
- [ ] spool 文件写临时文件并 atomic rename；canonicalized root 下拒绝 symlink/out-of-root；文件 owner-only；write/rename 失败删除临时文件并释放 reservation。
- [ ] 全局预算预留：首次需要 spool 时在 spool manager 同一 monitor 原子 reservation 1 MiB 磁盘额度；并发 capture 计入 reservations。预算不足则不建立/保留 partial spool，继续维护全流滚动 inline tail 且 truncated=true。finish 原子将额度收缩到实际 prefix 文件大小；cancel/timeout/write failure 删除临时文件并退款；ACK/TTL 删除文件和扣减预算同锁完成。禁止驱逐未 ACK 文件。
- [ ] 覆盖字节边界 0/16KiB/16KiB+1/`1MiB-16KiB`/1MiB/1MiB+1、预算 exact/full、并行 capture、write failure、timeout、ACK/TTL 清理。

### Task 3：offset read/ACK spool 状态机

**Files:** `RootWorkerResultSpool.kt`、`RootWorkerTaskRegistry.kt`、spool/registry tests。

- [ ] 为 same offset retry、连续 spool-prefix offsets、offset gap、wrong worker identity/task/generation、ACK wrong length、double ACK、ACK 后重试、TTL/read race 写失败测试。
- [ ] 实现按完整 task key + worker instance/task/generation/expected offset 读取有限 block；同一 offset 在 ACK 前可重读；read 只覆盖 spool prefix。
- [ ] ACK 前确认 final offset 等于 `spooledByteCount` 且全部 identity 匹配，再 transition 到 ACKED 并清 spool；重复 ACK idempotent。
- [ ] registry task record 保存 Root-only artifact ref/byte counts/delivery state；artifact filename 使用完整 task key+generation 的 SHA-256（或随机 token registry mapping），不可仅 replace/truncate task string；Binder callers 不能提交 UID 或 spool ref。
- [ ] 终态 inline-only result 无 spool/无需 ACK；spool quota rejection 为 inline fallback + `outputTruncated=true`。

### Task 4：RootService caller isolation 与终态集成

**Files:** `RootWorkerRootService.kt`、`RootWorkerTaskRegistry.kt`、`RootWorkerTransport.kt`、Service tests。

- [ ] 注入 fake supervisor/spool 并写失败测试：submit metadata；owner A/B 不可串读；worker instance/task ID/generation 任一不匹配拒绝；同 task duplicate 不重跑、不删除 ACK 前输出；cancel/timeout/launch failure 正确结束 collector。
- [ ] RootService 每个事务使用 `Binder.getCallingUid()` 计算 user 并建 key；read/ack 同样检查 source identity 和 registry generation。
- [ ] submit 只在 capture finish 后发布 terminal result；spool write failure 保留 exit status 与 inline tail，`spooledByteCount=0`、`outputByteCount=tail.size` 且 truncated=true。
- [ ] ACK 和 TTL 在 spool/state lock 下串行；已 ACK output 删除，terminal sidecar 按既有 TTL 保留；sidecar 到期先 registry 写 `TASK_RESULT_EXPIRED` tombstone 再删除文件；tombstone TTL 不早于 sidecar TTL；服务 startup 及 submit/query/read/ack 入口执行有界 expiry maintenance。
- [ ] 增加 concurrent read/ack/cleanup tests 与 caller mismatch tests。

### Task 5：Client v2 握手、完整读取与 gateway 输出

**Files:** `RootWorkerClient.kt`、`RootWorkerRuntime.kt`、`RootExecutionGateway.kt`、runtime/caller tests、resource strings。

- [ ] 为 health protocol v2 ready、v1/unknown/null incompatible fail-closed 写测试；确认旧 daemon 失败不会发送 v2 read transaction、不走 App UID fallback。
- [ ] 写 submit reply 丢失的状态机测试：同实例 `Found` 非终态→在原 task deadline 内 query 等待；同实例 `Found` 终态→读取原结果；duplicate submit 回 ACCEPTED/RUNNING→只 query/wait、不再 start；只有同 worker instance 明确 query `NotFound`→exact request 重试一次；instance 变化、Tombstone、Unreachable、health/query 不确定→标结果未知 fail-closed，assert execute/submission retry count 为 0。
- [ ] client 捕获不可变 task key + worker instance/task/generation；submit 后校验 response identity/accounting；按连续 offset 拉取 `[0, spooledByteCount)` bounded chunks；Binder 失败重试同 offset，EOF 后追加不重叠 inline suffix。服务端 duplicate submit 必须返回同一 retained result，包括全局预算拒绝时保存的原 inline tail，不能重新截取/重执行。
- [ ] 对所有歧义执行状态的 fail-closed，通过既有 `AgentActionReceipt` / unknown-result runtime 语义报告 outcome unknown；不得把连接失败冒充 `WORKER_UNAVAILABLE` 后重新自动执行，也不得丢失注册表对应 run 身份。
- [ ] 校验 `outputByteCount == spooledByteCount + inlineTail.size` 和 chunk identity/start/end/length/eof；收齐 spool prefix 才 ACK(expectedSpoolByteCount)；拼接失败/协议错误不 ACK并保留 spool。
- [ ] 完整读取后一次 decode UTF-8 到 `BoundedRootCommandExecutor.Result.stdout`；`outputTruncated` 传播到 truncated/error semantics。
- [ ] 将 v2 incompatible 原因映射为本地化 Root worker 协议不兼容/重启提示。
- [ ] 跑全部 rootworker/gateway/caller tests 与 architecture tests。

### Task 6：端到端验证和 reviewer gate

- [ ] JVM service→Binder codec→client integration 测试覆盖小输出、spooled prefix + inline suffix、quota failure、task cap、offset retry、ACK、duplicate、foreign owner、timeout、cancel、v1 daemon。
- [ ] 测试 output accounting 等式与 truncation 标志；TTL 到期先写 `TASK_RESULT_EXPIRED` tombstone 再删除数据；确认 pending spool 不会被预算算法删除。
- [ ] 跑 Root worker 全测试和项目全量测试；独立 reviewer 检查 binder identity、文件系统 containment、并发和输出边界。
- [ ] 修复 review/测试发现的问题并重跑相应全量验证。

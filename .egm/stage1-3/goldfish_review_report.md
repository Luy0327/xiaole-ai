# Goldfish Annotated Review Report

**Status:** resolved（2026-12-04：PROPOSE FIX 20 项已全部应用；CONTEST 1 项维持并吸收行号整改；DECLINE 2 项跳过；作者授权逐条代决）

**Target:** `/data/user/0/ai.antigem/files/home/xiaole-ai/.egm/stage1-3/design_draft.md` (`full file`)
**FindingsList 来源:** `.egm/stage1-3/zoom_out_report.md`（Stage 5）、`.egm/stage1-3/comprehension_report.md`（Stage 6）、`.egm/stage1-3/critic_report.md`（Stage 7）
**Status:** 待批准（未应用任何编辑）

说明：多份报告高度重叠的发现合并为一条处置项，条目内标注全部来源；Severity 沿用评审员的最高评级，不降级。

---

## Prioritized Findings & AI Suggestions

### 1. 废止清单穷尽化 [`zoom-out B1`/`inventive B3`/`structural B1`/`design B1`/`style B1`] - Severity: Blocker
*   **Affected Scope:** Goals §1；§1 废止清单表；WP0 条目 1/2（全文）
*   **Discrepancy Description:** 修正案正文重新定义了上位设计 `:100/:102/:104/:202/:209` 的任务键、状态机、终态归属、撤权措辞与迁移表，且计划侧 `:17/:19/:28/:99/:129/:130/:137` 的 secret、Registry persists、onWorkerRestart、"unfinished tasks become INTERRUPTED" 语义均被本修正案推翻，但废止清单只列 `:98/:150/:201/:219` 与"Task 2/3/4"。照单执行会制造第四套口径。
*   **Rationale:** Goal 1 把回写钉为第一交付物；清单不穷尽 = 根问题（三套口径）在修复中复现。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 五位评审员独立得出同一结论，且逐条给出被矛盾的父文档原文；无从抗辩。
*   ***Proposed Edit:***
    *   Location: §1 废止清单表 + Goal 1 + WP0 条目 1/2
    *   Change: 表格改为**穷尽式 delta**并新增行——父文档 `:100`（组件命名 RootWorkerProcess→RootWorkerRootService/RootWorkerSupervisor）、`:102`（任务键四元化 + 九状态 + INTERRUPTED/OUTCOME_UNKNOWN 拆分 + TIMED_OUT）、`:104`（"任务以 ROOT_ACCESS_LOST 终止或进入结果未知"→"请求终止并如实上报"）、`:202`（同 :102 的死亡语义）、`:209`（迁移表 AgentRuntimeService/ScheduledTaskRunner 错误行修正）；计划行精确到 `:17`（bootstrap secrets 条款）、`:19/:28`（INTERRUPTED 旧语义）、`:38`（File Map interruption recovery）、`:56`（Task 1 状态模型补 SELF_SUPERSEDED/引导分码）、`:99`（RootWorkerProcess 改名）、`:129`（删 onWorkerRestart）、`:130`（"Registry persists"→内存语义）、`:137`（重启语义改为 App 对账）。Goal 1 的行号枚举与表格完全一致。表头加一行注："现文引用为锚点，行号仅作参考；执行时以引文 diff 定位"。加可检查不变式："凡本修正案与父文档/计划矛盾的每一行，都必须出现在本清单"。

### 2. 提交台账 schema 与对账决策表可实现化 [`inventive B1`/`design B2`/`inventive M3`/`structural Q-B`] - Severity: Blocker
*   **Affected Scope:** §2 观察协议与台账；CUJ 2；WP2 条目 24/25
*   **Discrepancy Description:** 分类规则要消费幂等类别、最后观测态与"是否观测过"，台账却只有 4 个提交时键字段；ACK 丢失与"同实例 null"两条规则相撞；无记录期望实例时无规则。
*   **Rationale:** 分类不可实现 ⇒ CUJ 2 的用户可见区分是虚构的；且"提交失败"误判会诱导重提非幂等写。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 机制缺口真实；扩展的字段全是设计已计算又丢弃的元数据，不触碰"绝不含命令正文"不变式。
*   ***Proposed Edit:***
    *   Location: §2 观察协议段 + WP2 条目 24
    *   Change: 台账 schema 定为 `(sourceType, sourceTaskId, 提交时间, 预期 workerInstanceId, opClass, lastObservedState, ackRecorded, schemaVersion)`：`opClass`（幂等读/写/会话）在提交时从操作码注册表取得；`lastObservedState` 每次观测到迁移即崩溃安全追加更新；`ackRecorded` 记录提交 ACK 是否落盘。对账规则改为**有序、两两互斥决策表**：
      1) query 有记录 → 投影当前态；
      2) query 返回墓碑 `TASK_EVICTED`/`RESULT_EXPIRED` → 写与非幂等读 ⇒ `OUTCOME_UNKNOWN`，幂等读 ⇒ `INTERRUPTED`（可重发）；
      3) query → null 且 ackRecorded=true 且 workerInstanceId 同 → 从未入册（提交失败），允许重新提交（重新提交是全新任务，不属"重放"）；
      4) query → null 且 ackRecorded=true 且 workerInstanceId 变 → lastObservedState=ACCEPTED ⇒ `INTERRUPTED`；=RUNNING 且幂等读 ⇒ `INTERRUPTED`（可重发）；=RUNNING 且写/非幂等读 ⇒ `OUTCOME_UNKNOWN`；
      5) query → null 且 ackRecorded=false（含无期望实例记录）→ 写/非幂等读 ⇒ `OUTCOME_UNKNOWN`，幂等读 ⇒ `INTERRUPTED`（可重发）。
      "永不重放写操作"定义为：对已入册或可能已执行的任务不自动重复执行；证明未入册的提交可由用户重新提交。台账清理：记录到终态分类后即剪除，保留上限与轮转（默认值实施钉定并测试）。

### 3. 注册表淘汰、spool 与 idle-exit 的一致性 [`inventive B2`/`zoom-out M2`/`structural B2,M2`/`design m3,m7`/`style Q-A`] - Severity: Blocker
*   **Affected Scope:** §2 注册表/结果策略；NFR 性能；CUJ 1/2
*   **Discrepancy Description:** 淘汰/结果 TTL/idle-exit 三处资源约束联合推翻查询与按 ID 取消保证：被淘汰任务的 null 会被误判"从未入册"；活动条目可被淘汰则取消无目标；"无未交付结果才退出"会让 daemon 永久驻留。
*   **Rationale:** 这是本修正案自己诊断的"无人能标记状态"缺陷的复现路径。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 三个方向的修法（准入控制、终态 sidecar、墓碑化）互洽且不扩大隐私面。
*   ***Proposed Edit:***
    *   Location: §2 注册表段 + NFR
    *   Change: (a) **准入控制**：活动条目并发上限，满则拒收并回稳定码 `TASK_REJECTED_CAPACITY`；**非终态条目永不淘汰**。(b) **终态 sidecar**：终态事实（状态/退出码/原因/时间戳）在终止时落每任务 spool sidecar，内存注册表降级为缓存；淘汰=缓存清除，sidecar 存活至结果 TTL。(c) **墓碑**：query 对已淘汰键返回 `TASK_EVICTED`/`RESULT_EXPIRED` 墓碑（区别于 null），按第 2 项决策表分类。(d) **spool 策略规范化**：交付即删；TTL 仅兜未交付文件（默认值与总量上限实施钉定，owner=worker，root 0600 于应用私有目录）；TTL 过期释放 daemon（idle-exit 前置改为"无活动任务且终态 sidecar 已落盘"，交付不是退出前置）。(e) TTL 删除一律经墓碑映射到决策表，禁止静默丢失。

### 4. 终态产生者唯一化与 RECONNECTING 定义 [`zoom-out M1`/`design m2`/`style M1`/`comprehension #1`] - Severity: Major
*   **Affected Scope:** §2 九状态表；CUJ 1/2；§2 撤权段
*   **Discrepancy Description:** 表格说 `INTERRUPTED`/`OUTCOME_UNKNOWN` 为"App 对账派生"，撤权段却写 worker"如实报 `OUTCOME_UNKNOWN`"；`RECONNECTING` 用户可见却不在表内；CUJ 1 承诺"可证终态"无视 `OUTCOME_UNKNOWN`。
*   **Rationale:** 终态判定归属正是本修正案宣称要关闭的缺口。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 产生者必须唯一；撤权场景给 worker 一个非终态原因码即可闭合。
*   ***Proposed Edit:***
    *   Location: §2 状态表 + 撤权条 + CUJ 1/2
    *   Change: worker 撤权兜底改为报非终态原因 `CANCEL_UNCONFIRMED`，`OUTCOME_UNKNOWN` 仍由 App 对账派生（产生者=App，唯一）。新增一段："`RECONNECTING` 是展示层瞬态标记（投影期间覆盖在任务当前态上显示），不是协议/任务状态。"CUJ 1 的 Then 改为"多数任务显示可证终态（成功/失败/取消/超时）；无法证明时如实显示 `INTERRUPTED`/`OUTCOME_UNKNOWN`"；CUJ 2 的括号注释与权威表逐字一致（INTERRUPTED=曾见 ACCEPTED 或 RUNNING 幂等读；OUTCOME_UNKNOWN=RUNNING 写/非幂等读或 ACK 丢失）。定义"可证终态"=有 worker 终态记录或退出码佐证的终态。

### 5. 状态转换表边完备与终态优先级 [`structural M6`/`design q1`/`zoom-out Q-c`/`comprehension #5`] - Severity: Major
*   **Affected Scope:** §2 九状态表与 deadline/会话段
*   **Discrepancy Description:** 表格只有状态+产生者没有边；`ACCEPTED→CANCELLED`、TIMED_OUT 与 CANCEL_REQUESTED 竞态、无进程组时的 TIMED_OUT、SUCCEEDED vs CANCELLED vs TIMED_OUT 优先级、会话 maxLifetime 终态全部未定义；"取消/查询"被误列为注册表任务。
*   **Rationale:** "逐格测试"没有格；终态归属规则必须全序。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 边规则与优先级是纯机械决策（事件序 + 取消粘滞），无第二解。
*   ***Proposed Edit:***
    *   Location: §2 状态表（改为 from×event→to 边表）
    *   Change: 边与优先级规则：终态按**事件序**——首个成立的终态事件获胜；`CANCELLED` 一经确认即粘滞（不被晚到完成/超时覆盖）。`ACCEPTED` 无进程组：cancel 确认即 `CANCELLED`；deadline 到即 `TIMED_OUT`。自然退出与 deadline 竞态：先到者胜（退出先到 ⇒ SUCCEEDED/FAILED 按退出码；deadline 先到 ⇒ TIMED_OUT）。取消确认前 deadline 到 ⇒ `TIMED_OUT`；确认后 ⇒ `CANCELLED`。会话终态：idleTimeout/maxLifetime 到期 ⇒ `TIMED_OUT`（reason `SESSION_IDLE_TIMEOUT`/`SESSION_MAX_LIFETIME`）；用户 stop ⇒ `CANCELLED`；shell 自退出 ⇒ 按退出码。`TASK_QUERY`/`TASK_CANCEL`/`HEALTH_CHECK` 为无状态控制调用，不入注册表、不产生任务态（修正"注册表任务"枚举）。

### 6. deadline 三职拆分 [`inventive M1`/`design M4`/`structural M1,m7`/`style M2`/`comprehension #6`] - Severity: Major
*   **Affected Scope:** §2 deadline 段
*   **Discrepancy Description:** 一个 deadline 同时扮演 RPC 超时、任务杀组上限、会话寿命三种角色；输入调用超时会杀长会话；豁免操作无传输超时。
*   **Rationale:** 三职合一使任何一职都不可测。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 分层是唯一自洽解；每层有独立触发对象与终态表达。
*   ***Proposed Edit:***
    *   Location: §2 deadline 段（整段替换）
    *   Change: 三个独立时限：(i) **调用超时**（per-RPC，作用于所有调用含豁免项，只失败该调用、不碰进程组）；(ii) **任务 deadline**（仅注册表执行类操作，唯一触发杀进程组 ⇒ `TIMED_OUT`）；(iii) **会话寿命** idleTimeout/maxLifetime（作用于会话任务本身）。通道调用（INPUT/RESIZE/QUERY/CANCEL/HEALTH）全部豁免任务 deadline。

### 7. 会话生命周期归属 [`inventive M2`/`structural M1`] - Severity: Major
*   **Affected Scope:** §2 会话段；CUJ 1
*   **Discrepancy Description:** 会话建立入册、输入出册，断连后无归属声明：杀组谁记录终态？不杀则是无主 UID 0 shell。
*   **Rationale:** "每个特权进程组都有归属、可取消、可分类"是设计不变式。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 会话=贯穿生命周期的 RUNNING 任务是与注册表/取消模型唯一兼容的读法。
*   ***Proposed Edit:**
    *   Location: §2 会话段
    *   Change: 会话建立的任务条目在会话存续期间保持 `RUNNING`（输入/调整大小是键定到该任务的通道调用，不占条目）；客户端 `DeathRecipient` 触发尽力杀进程组并如实报终态（`CANCEL_UNCONFIRMED`→App 分类）；**会话不支持 App 重启后重挂**（明示；台账对会话的分类规则同第 2 项）。

### 8. SELF_SUPERSEDED 接管不变式与 RECONNECTING 终点 [`design M2,M3`] - Severity: Major
*   **Affected Scope:** §1 升级段；§2 对账段
*   **Discrepancy Description:** 双 daemon 窗口内新实例应答查询会把在飞写任务误判死；bootstrap 持续失败时任务永远挂在 RECONNECTING。
*   **Rationale:** 误判死 + 永不重放 = 在飞写被永久丢失且不可观测。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 需要一条接管不变式和一个有界终点，二者都是缺口而非偏好。
*   ***Proposed Edit:***
    *   Location: §1 升级段 + §2 对账段
    *   Change: 接管不变式：`SELF_SUPERSEDED` 时旧 daemon 立即拒绝新工作，杀掉或排空其进程组并落终态 sidecar 后退出；新 daemon 在旧实例退出（或全部任务已落终态）前不注册为该包实例；App 在旧实例被证明消失前**不重分类**（标记 `RECONNECTING`）。RECONNECTING 终点：连续 N 次对账失败或确认 Root 撤权后按 opClass 终定（写 ⇒ OUTCOME_UNKNOWN，幂等读 ⇒ INTERRUPTED 可重发），窗口有界（N 默认值实施钉定）。

### 9. 架构测试白名单与适配器命名 [`design M1`/`structural m2`/`style M3`] - Severity: Major
*   **Affected Scope:** Goals §4；§0/§1 边界表述；WP3/§4 白名单
*   **Discrepancy Description:** 白名单只列 `RootAccess`+`RootWorkerBootstrap`，但 worker 自己要用 app_process 启动子进程入口，测试会打自己；隔离边界在 88/128 行分别为一类/两类（`RootWorkerProcess` 无出处）；"全部走公共 API"与"触隐藏 API"字面互斥。
*   **Rationale:** 边界属性的命名必须唯一且白名单要自洽。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 机械统一：适配器只留 `RootWorkerBootstrap`；白名单补 worker 侧唯一启动点。
*   ***Proposed Edit:***
    *   Location: §0 图示、§1 边界句、Goals §4、§3 白名单、WP3 条目
    *   Change: 全文统一：隐藏 API/libsu 内部触点**仅** `RootWorkerBootstrap`（删除 `RootWorkerProcess`，同步计划 File Map 与父文档 `:200` 改名行）。白名单 = `RootAccess` 探测 + `RootWorkerBootstrap`（app 侧引导）+ `RootWorkerSupervisor`（worker 侧唯一子进程启动点）。Non-Goal 改为"除 `RootWorkerBootstrap` 适配器内的隐藏 API 触点外，引导与 Binder 交付走 libsu 公共 API"。

### 10. libsu 证据指针与 WP3 证伪门槛 [`design M5`/`zoom-out Q-a`/`inventive Q2`/`design q4`] - Severity: Major
*   **Affected Scope:** §0/§1 信任链与证据表；WP3
*   **Discrepancy Description:** 承重安全断言（addService SELinux、BROADCAST_PACKAGE_REMOVED 不可获取、AppObserver）称"已核实"但无处可查；无证伪后的决策门槛；冒烟测试只证类存在不证安全语义。
*   **Rationale:** "verified"必须指向验证物；假设被证伪时要有预设出口。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 证据物确实存在（libsu 5.2.2 源码文件与框架常量），只是没写。
*   ***Proposed Edit:***
    *   Location: §1 证据段 + WP3 新检查点
    *   Change: 证据指针写明：libsu 5.2.2 `RootServiceManager.java`（启动命令/受保护广播+Bundle.putBinder）、`RootServerMain.java`（systemMain/createPackageContextAsUser）、`HiddenAPIs.java`（addService dumpPriority=0）、`Constants.java`（`libsu-<pkg>`）、`RootServiceServer.java`（AppObserver/APK FileObserver 终止）——由本次评审两名独立评审员对照源码核实；`BROADCAST_PACKAGE_REMOVED` = `android.Manifest.permission.BROADCAST_PACKAGE_REMOVED`（框架 signature 级权限，系统/特权持有者可发）。API 34–37 逐项证据表仍按计划随 WP3 产出。WP3 新增证伪检查点："任一列明的内部假设在验证中被证伪 ⇒ 停止该路径，重开 Alternative D 或钉死 libsu 版本停止升级，重新过设计评审后才继续"。注明 `LibsuInternalsSmokeTest` 只证类存在，不证信任链语义（信任链语义靠 WP3 instrumentation 断言）。

### 11. 传输复用声明与 AIDL 显式偏离 [`zoom-out M3`] - Severity: Major
*   **Affected Scope:** §1 传输形态；WP3 条目 34
*   **Discrepancy Description:** 仓库已有 FD/Bulk 传输约定（`AgentRuntimeWire.kt`/`AgentWireText.kt`），且其注释明文"不引入 AIDL"；修正案另起炉灶且未声明偏离。
*   **Rationale:** 复用/偏离必须写成显式决策，否则实现者会踩两个坑。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 偏离可辩护（内核身份边界需要 Binder 事务语义），但必须留痕。
*   ***Proposed Edit:***
    *   Location: §1 传输段 + WP3 条目 34
    *   Change: 加一段："结果传输复用 `AgentRuntimeWire`/`AgentWireText` 的既有约定（结构字段走 Bundle、批量字节走 ParcelFileDescriptor、显式 FD dup/close 纪律），spool 传输按同一纪律实现；typed AIDL 是对'不引入 AIDL'工程约定的**显式偏离**，理由：root 边界需要 Binder 事务内的内核身份（getCallingUid）与 DeathRecipient 语义，纯 FD/流无法承载。"

### 12. 任务数据流单一化与台账清理 [`zoom-out M4`/`structural M3`/`design q3`] - Severity: Major
*   **Affected Scope:** §2/§5；WP2 条目 24
*   **Discrepancy Description:** 台账、`RuntimeRunRegistry`、`AgentRunCheckpointStore` 等既有崩溃安全存储与投影之间的"谁记什么"没有唯一数据流声明；台账无清理规则。
*   **Rationale:** 本设计自己的规则是"不建第二份状态源"。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 分工按任务族切分即可闭合，不需要新组件。
*   ***Proposed Edit:***
    *   Location: §5 前加"任务数据流"小节
    *   Change: 声明唯一分工：RuntimeRunRegistry/AgentRunCheckpointStore 继续持有 runtime 任务与其崩溃恢复（不动）；终端/安装 supervisor 各自持有其结果持久化（不动）；**提交台账只记 root worker 任务的键与对账元数据**（不含正文、不复制结果）；`DeviceTaskProjection` 为只读汇聚层。台账清理规则并入第 2 项。

### 13. 计划侧修订精确化 [`structural M4`/`zoom-out M6`] - Severity: Major
*   **Affected Scope:** 废止清单计划行；WP0 条目 2
*   **Discrepancy Description:** 计划行只覆盖 Task 2/3，遗漏 Task 4 的"Registry persists"/重启语义与 Task 1 状态模型；表格说 Task 2/3/4、WP0 说 Task 1–4，两处不一致。
*   **Rationale:** 修订表引文不精确会打错补丁。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 并入第 1 项的穷尽清单后逐行引用原文即可。
*   ***Proposed Edit:***
    *   Location: 废止清单计划行 + WP0 条目 2
    *   Change: 按第 1 项逐行列出计划 `:17/:19/:28/:38/:56/:99/:129/:130/:137` 的现文与替换文；两处枚举统一为"Task 1–4"。

### 14. Alternative C 否决理由重写 [`structural M5`] - Severity: Major
*   **Affected Scope:** Alternatives C
*   **Discrepancy Description:** 否决理由"服务名全局可查"原样适用于所选方案（`libsu-<pkg>` 同样可查）。
*   **Rationale:** 未来安全评审会用本文档自己的话定罪所选设计。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 真实差异是 daemon 生命周期与上游兼容，不是暴露面。
*   ***Proposed Edit:***
    *   Location: Alternative C 的 Cons/Reason
    *   Change: Cons 改为："暴露面与所选方案同类（ServiceManager 名可查），真正差异在：放弃现成 daemon 生命周期管理（存活、跨重启复用、更新/卸载终止），并自担隐藏 API 兼容面、失去上游 OEM 兼容修复。"拒绝理由据此重写；ring 2 的表述同步为"防注册劫持，不承担认证"（见第 17 项）。

### 15. 出口判据唯一化 [`style M4`] - Severity: Major
*   **Affected Scope:** Goals §4/§6；Non-Goal 2；Q2；NFR Rollout
*   **Discrepancy Description:** "出口=代码完成+自动化绿+架构测试就位"与"出口=自动化绿+真机发布门槛清单"两套定义并存；"真机认证"与"P0 冒烟"关系不明。
*   **Rationale:** 出口判据不唯一则"完成"不可判定。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 机械归一。
*   ***Proposed Edit:***
    *   Location: Goals §4 与 NFR Rollout
    *   Change: 唯一定义："阶段 3 出口 = 代码完成 + JVM/Robolectric 全绿 + 架构测试就位；**真机项（含 P0 冒烟）是发布门槛，不阻塞本轮出口**，逐项登记'未验证+待跑命令'"。明确"真机认证"包含 P0 冒烟，均属发布门槛清单；Q2 的本机执行选项只影响门槛何时销项，不影响出口。

### 16. 签名锚生命周期 [`design m4`] - Severity: Major
*   **Affected Scope:** §1 信任链环 4
*   **Discrepancy Description:** "按 uid 解析+轮换 lineage"若每调用都重解析则 lineage 判定空转；若缓存则刷新点未定；共享 UID 多包情形未定。
*   **Rationale:** 现表述不可验证。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 锚定策略是唯一缺失的机械细节。
*   ***Proposed Edit:***
    *   Location: §1 环 4
    *   Change: 锚按 `(uid, packageName)` 一对：首次接触时 worker 以 root 查 `GET_SIGNING_CERTIFICATES` 钉扎当前 signer 集与 lineage 结论，缓存于 worker；包变更/`SELF_SUPERSEDED` 时刷新并重验 lineage（轮换连续才接受、离场钥拒绝）；共享 UID 多包按包逐一钉扎，不做并集。

### 17. NFR 声明修正与信任链措辞 [`inventive Minor 1`/`structural m1`/`design m6,m1`/`style M5`] - Severity: Nit
*   **Affected Scope:** NFR 节；§1 信任链
*   **Discrepancy Description:** "不引入新决策"为假（spool/TTL/健康轮询/SELF_SUPERSEDED/钉扎均为新增）；"四环缺一不可"与环 2 自述矛盾。
*   **Rationale:** 修正案的记账纪律不允许无标注新决策。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 改标签 + 分环职责句即可。
*   ***Proposed Edit:***
    *   Location: NFR 首句 + §1 环列表
    *   Change: NFR 首句改为"本节为本修正案新增或收紧的非功能决策，条目后括注来源章节"；"四环缺一不可"改为分环职责："环 1（每调用内核身份）承担全部认证；环 4 承担签名信任；环 2/3 为暴露面收敛（防注册劫持/防交付劫持），任一失效不改变认证结论但扩大暴露面"。

### 18. 术语、引证、措辞与格式统一整改 [`comprehension #2,3,7,8,9,10`/`style m1–m9`/`zoom-out N1,N2,N4`/`design m5,m8`/`inventive Minor 4`] - Severity: Nit
*   **Affected Scope:** 全文
*   **Discrepancy Description:** 评审引证（M8/inventive #12 等）无处可查；Eta/BakaSU 未定义；自造词（身份后缀、净室版本、执行核、多部键、流式结果）；引文改写当引用；口语（兜住/拉垮/仪式感/安全剧场）；图框不对齐、引号冒号混用；`DetachedTaskSupervisor:399` 引用错误；"经过验证的/现实攻击者/已出现"等未校准断言。
*   **Rationale:** Plain-language 与可验证性是 EGM 硬标准；行号引用已证会腐烂。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 批量文本整改，机械执行。
*   ***Proposed Edit:***
    *   Location: 全文
    *   Change: (a) 评审引证统一改为指向 `.egm/stage1-3/` 的报告文件（文件头加一行"评审依据"注）；(b) 定义 Eta=上游开源应用（本项目改名来源，见 `docs/WHY_ETA.md`）、BakaSU=KernelSU 系 Root 管理器（包名 `com.resukisu.resukisu`，设计 P0 重点实测组合）；(c) 术语统一：任务键/身份部分（原"后缀"）/spool-FD 结果传输（原"流式"）/文档化信任链/`RootTaskSourceTypes`（sourceType 闭集移出 `RootWorkerContract` 到中立模块，契约消费它）；(d) 引文改为逐字或标"意译"，`:219` 行描述改为实际编辑内容，"撤权终止任务"引文换成 `:104` 原文；(e) 校准断言："已对照 5.2.2 源码核实"、"无法保证自动终止"、"不增加无威胁可防的协议状态"（替代仪式/剧场比喻）；(f) `DetachedTaskSupervisor` 引用改 `:490`（注明 :492 `sh` 回退）；行号引用改符号引用（实施计划内的行号标注全部删除，权威清单以 grep 结果落计划）；(g) 图框对齐、全角标点统一、"用户裁决"→"作者决定（见 goldfish_review_report.md）"、Rejected 标签统一"Rejected by author:"；(h) `INTERRUPTED` 双枚举重名：worker 状态 `INTERRUPTED` 改 `CRASHED`（任务态 INTERRUPTED 保留，属上位设计词表）；(i) `LibsuInternalsSmokeTest` 条目补一句"该测试只证类存在，类改名属可接受耦合代价"。

### 19. 审计环获取操作声明 [`zoom-out N3`/`inventive Q1`] - Severity: Nit
*   **Affected Scope:** §4 观测性；WP3 条目 29
*   **Discrepancy Description:** "环经协议可取"但接口列表无该操作；与被拒的 TASK_LIST 攻击面判据不对称。
*   **Rationale:** 接口面必须与描述一致，判据不对称会挨咬。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 一个操作 + 一句判据即可闭合。
*   ***Proposed Edit:**
    *   Location: §4 + WP3 条目 29
    *   Change: 接口列表加 `fetchAuditRing`（按调用身份取**自己的**、有界、仅含关联 ID/操作类/时间/终态/原因码的事件尾部，无键枚举能力）；在 Alternative F 与 §4 各加一句判据："审计环只返回固定尾部事件、不能枚举任务键，故不构成 `TASK_LIST` 式查询面；若未来需要键枚举，重新走设计。"

### 20. WP1 版本项阻塞规则 [`zoom-out Q-b`/`comprehension #11`] - Severity: Nit
*   **Affected Scope:** Goals §2/§6；WP1 条目 13；Open Questions Q1
*   **Discrepancy Description:** Goal 2 要求版本口径写明，但 Q1 未答则 WP1-13 无法执行，无阻塞规则。
*   **Rationale:** "验收诚实"要适用于文档自己的目标。
*   ***AI Suggestion:*** PROPOSE FIX
*   ***Justification:*** 一条阻塞规则即可。
*   ***Proposed Edit:***
    *   Location: WP1 条目 13 + Q1
    *   Change: 加："Q1 未决时本项阻塞，其余阶段 1 收尾不受影响；Q1 未决期间 versionCode 保持单调（不低于 `app/build.gradle.kts:46` 的 2026112501），versionName 不变更。"Goal 2 的版本口径子句标注"（Q1 后生效）"。

---

## CONTEST / DECLINE

### 21. "实施计划删掉逐文件清单" [`zoom-out M5`] - Severity: Major
*   **AI Suggestion:*** CONTEST
*   ***Justification:*** EGM 设计文档模板的 Detailed Implementation Plan 明文要求"Specify exactly which files must be created or modified"，逐文件清单是模板强制件，不是第四份真理。但该发现的**行号腐烂**部分成立，已并入第 18 项（行号改符号、迁移清单以 grep 落计划为权威）与第 1 项（引文锚点）。`DetachedTaskSupervisor:399` 的具体错误也已按第 18 项修正。
*   ***Proposed Edit:*** 无（见 1/18）。

### 22. 评审行号边界 [`structural Q-A`] - Severity: Question
*   **AI Suggestion:*** DECLINE
*   ***Justification:*** 边界意图以节标题为准（"## Detailed Implementation Plan"之前），三位评审员均按此执行且处理正确；后续阶段改用标题表述，不再给行号。
*   ***Proposed Edit:*** 无。

### 23. 有界执行语义的具体数值 [`comprehension #4`] - Severity: Nit
*   **AI Suggestion:*** DECLINE
*   ***Justification:*** 超时/输出上限的数值属于随代码迁移钉定的实施细节，文档给代码指针即可（已并入第 18 项术语整改）；在设计里提前定数值反而制造第二处漂移点。
*   ***Proposed Edit:*** 无。

---

## 汇总

* PROPOSE FIX：20 项（blocker 3、major 13、nit 4）
* CONTEST：1 项（部分被 1/18 吸收）
* DECLINE：2 项
* ESCALATE：0 项
* 未处置：0 项

---

## Stage 8 复审处置（附录，2026-12-04）

来源：`.egm/stage1-3/intermediate_zoom_out_report.md`（条件性通过；1 blocker + 5 major + 7 minor + 3 问题，均文本级）。按既定授权代决：

* **B1** PROPOSE FIX — 废止清单补 `:215` 行（fail-closed 原因码一码兜底 → 显式映射表）；`:104` 行补其原因码半句的修订说明；Goal 1/WP0 枚举同步。
* **M1** PROPOSE FIX — 计划补 `:79/:80/:105` 一行（deadline 字段、Result 内联输出、验证器签名）；清单尾注改为"不变式优先于清单现状"。
* **M2** PROPOSE FIX — 规则 3 改**显式 `TASK_NOT_FOUND` 正向证明**（禁止 null 推断）；定保留顺序（墓碑 ≥ 台账 ≥ sidecar/结果 TTL）与墓碑寿命；"交付即删"钉为仅输出文件；台账未分类条目不得因轮转丢失（超限先保守终定再剪）。
* **M3** PROPOSE FIX — 写/非幂等读/会话失去归属一律 `OUTCOME_UNKNOWN`（不论 lastObservedState）；`INTERRUPTED` 仅授予注册幂等读；映射表"可否重试"列钉死（OUTCOME_UNKNOWN 不自动重试，用户重开=新任务）。
* **M4** PROPOSE FIX — opClass 定义域统一为`幂等读/非幂等读/写/会话`并给出会话格（按写规则、不可重挂、开新会话=新任务）。
* **M5/Q1** PROPOSE FIX — "旧实例消失"判定归属 App，证据 = 旧 binder `DEAD_OBJECT`/`DeathRecipient` 或退出确认；接管挂起期 N 计数暂停，总窗口 M 兜底；终定粘滞（晚到终态只入审计）。
* **m1** PROPOSE FIX — `:100` 行更正为 `:200`（三处）。
* **m2/m3** PROPOSE FIX — 前缀约定自洽化（`TASK_RESULT_EXPIRED`/`TASK_STALE_GENERATION`/`TASK_CANCEL_UNCONFIRMED` 归 `TASK_*`）；`SELF_SUPERSEDED` 定为状态、原因码 `ROOT_WORKER_SELF_SUPERSEDED`。
* **m4** PROPOSE FIX — §0 改"本段枚举即证据指针"。
* **m5** PROPOSE FIX — 扫描门槛明示"真残留清零（无论是否已知），豁免清单唯一例外"。
* **m6** PROPOSE FIX — 删除 `sh` 路径手数，处所以 grep 为准。
* **m7** PARTIAL CONTEST + PROPOSE FIX — 保留设计文档逐文件清单（模板强制，沿用前次抗辩），但明示清单归属分工（设计=阶段 1–3 清单；计划=root-worker 专项步骤，不重复扩张）。
* **Q2/Q3** — 经 M2/M3 的保留顺序与"可否重试"列闭合，无独立处置。

处置后文本级复核由 Stage 9 与最终批准环节覆盖；如需对 Stage 8 本阶段重审（上限 1 次）请说明。

---

## Stage 9 复审处置（附录 2，2026-12-04）

来源：`implementation_readiness_report.md`（三评审员；1 blocker×2 + 11 major + 10 minor + 6 问题，全部文本级）。按既定授权代决，处置如下：

* **impl B1 / style B1（顺序与枚举）** PROPOSE FIX — 条目 37（BoundedRootCommandExecutor 去 su）钉为"WP4 条目 41–46 完成后的迁移收尾步"；废止清单新增计划 Task 5 Step 4 过渡契约行；WP0 条目 2 补 `:79/:80/:105` 三行接口修订并写明"以废止清单表为唯一执行依据"。
* **codebase B1（WP5 与活代码冲突）** PROPOSE FIX — 处置钉死：`AgentToolsScreen.kt`+`ToolCard.kt` **改名迁移**为 `ToolCatalogScreen.kt`（不并存）；`ScheduledTaskDetailScreen.kt` **改名迁移**为 `taskdetail/TaskDetailScreen.kt`（三调用点改路由）；`CapabilityHubScreen.kt` 动作列表吸收进三页后**删除**；`PermissionHealthScreen.kt` **保留为下钻页**；五栏壳已在树中 → 条目 52/53 改"核对+补齐"。
* **impl M1 / codebase M1（条目 22/23 基线漂移）** PROPOSE FIX — 合并为条目 14：`shouldProbeRoot` 与"识别≠授权"已在树中并被 `RootAccessPolicyTest` 钉住，真实剩余缺口 = "su 不在 PATH 时按管理器 su 路径探测"，只补这一窄缺口。
* **impl M2 / codebase Q2（信任链测试归属）** PROPOSE FIX — instrumentation 明确为**发布门槛**（androidTest 基建不在本轮，缺省命令入 `XIAOLE_RELEASE.md`）；API 34–37 证据表落点 = `XIAOLE_ARCHITECTURE.md`（条目 30 追加）。
* **impl M3 / codebase N4（数值未钉）** PROPOSE FIX — 新增"行为常数表"：调用超时 10s/5s、任务 deadline 10min/上限 2h、会话 10min/24h、内联尾 16KiB、spool 1MiB/256MiB、准入 64、idle 宽限 60s、重试 3、N=5/M=30min、台账 7 天/200 条、TTL 7 天。
* **impl M4 / style M5 / style Q1（接口与命名）** PROPOSE FIX — 新增"接口签名块"（Request/Result/QueryResult/Resolver 字段级签名、IRootWorker 九方法命名互异 `cancelTask`/`cancelSession`）；"内容摘要相等性"定义为内容 SHA-256 摘要比等，与构造期拷贝分工。
* **impl M5（原因码表有列无行）** PROPOSE FIX — 新增"原因码映射表"行集（15+ 码 × 文案/动作/可重试）。
* **impl M6 / codebase M5 / style m10（清单粒度）** PROPOSE FIX — 条目 47 全路径化（grep 核准 12 文件）、条目 49/54–57/60/61 命名路径化、条目 24 存储落位钉 `data/datastore/RootTaskLedgerDataStore.kt` + 写序规则；条目 60 精确到 `XiaoleTheme.kt`（Create）+ 5 个玻璃组件文件。
* **impl M7 / codebase M2 / style M1（残留文件漏列）** PROPOSE FIX — 条目 12 补 `EntrySurfaceGuardTest.kt`、`AgentRuntimeRequestConfigResolverTest.kt`。
* **impl M8（不存在的测试文件）** PROPOSE FIX — 并入条目 14（真实目标 `RootAccessPolicyTest.kt`）。
* **impl M9 / codebase Q1（缺条目）** PROPOSE FIX — 明示 **AndroidManifest 无变更**（libsu 反射加载，AAR 核实）；`ScheduledTaskDetailScreen` 去向入条目 50；`DashboardScreen` 投影接入并入条目 59 职责；报告路由类名钉 `TaskReport`；Manifest 检查落 `scripts/check-manifest.sh`。
* **impl M10（v1 升级测试无主）** PROPOSE FIX — 条目 63 新增 `XiaoleDatabaseUpgradeTest.kt` 并入验证计划。
* **impl M11 / codebase M5（台账落位）** PROPOSE FIX — 钉 `RootTaskLedgerDataStore.kt` + `ackRecorded` 先落/`lastObservedState` 后落写序。
* **codebase M3 / style m1（已完成项与命名）** PROPOSE FIX — 条目 27/38 改"核对项"（树中已完成）；WP 名称统一"WP2 中断项与协议加固"；Goals 九项映射钉到条目号。
* **codebase M4（安装族 3/5）** PROPOSE FIX — 条目 46 补 `LinuxPackageProfiles.kt`、`PinnedLinuxToolInstaller.kt`、`InstallerShellRunner`。
* **codebase N1（扫描规格）** PROPOSE FIX — 扫描范围明示（排 `build/`/`.git/`/二进制）；豁免清单补 README/docs 散文指称五文件。
* **codebase N2 / style M2 / style m2 / codebase N3** PROPOSE FIX — 条目 13 拆 13a/13b/13c（AIDL 开关不受 Q1 阻塞；依赖校验仅建文件）；原因码全名化（`TASK_*` 系归前缀）；`INTERRUPTED→CRASHED` 与 `protocolVersion` 补入条目 21。
* **style M3（RootAccess 矛盾）** PROPOSE FIX — 条目 47 明示"唯一例外：RootAccess 探测路径保留（白名单成员），任务执行路径照迁"。
* **style M4（零字节定义）** PROPOSE FIX — 统一为"冲突响应零执行负载"（不含既有任务 stdout/stderr/exitCode）。
* **style m3–m9（措辞与格式）** PROPOSE FIX — 引用体例收敛（头部"评审依据"锚点）、"爆炸半径"→"故障影响范围"、"玻璃回退"统一两档定义、标题改"Target Files & Steps"、Verification 口径化（覆盖面列面、`onWorkerRestart` 无可调用入口）。
* **style Q2** PROPOSE FIX — 资源键钉死 `overlay_result_open_app`。
* **impl Q1（RootShellDeviceController）** PROPOSE FIX — 条目 45 注明传递覆盖、清单闭合。
* **impl Q4** PROPOSE FIX — 与 13b 合并（版本子句口径）。

处置后经全文结构校验；残余风险 = 真机验证项（发布门槛）与 Q1 版本序列（安全默认执行中）。

# 阶段 1–3 完成与 Root Worker 引导修正

* **Author:** Luy0327
* **Status:** 已合并 Goldfish 评审（7 视角），范围分歧已裁决（全量迁移），待交接起草
* **Date:** 2026-12-04

## Overview

本轮开发周期在已批准的《小乐 AI 首发版》设计（`.egm/xiaole-ai/design_draft.md`）之上完成三件事：完成阶段 1（独立改名）、阶段 2（五栏导航与仪表盘）、阶段 3（Root worker 与 Root 任务收口）的实现；接续上次会话中断的收尾项；修正设计中 Root worker 引导机制的自相矛盾表述。七个 Goldfish 视角（design、codebase-details、zoom-out、comprehension、implementation-readiness、structural、inventive-catalyst）已全部评审完毕，本简报为合并去重后的结论。

## The Problem（设计矛盾的具体位置）

设计文档架构节与阶段 3 写："Root 进程由当前 Root 后端受控启动，通过本地 socket/继承 FD 完成一次性握手并交换 Binder"，并要求"启动握手 secret 通过继承 FD/stdin 传递，绝不进入 su/app_process 的 argv 或环境"。

矛盾：Binder 对象只能在一次 Binder 事务里由内核驱动翻译成对端 handle。Unix socket、管道、继承 FD 传的是字节或文件描述符（SCM_RIGHTS 只能传 FD，不是 binder node）；把 Parcel 序列化后的 binder 字节写进 socket，对端 readStrongBinder 得到的不是可用 handle。"经本地 socket/继承 FD 交换 Binder"不可实现，原文必须修。**七个评审员一致确认此诊断正确**；inventive-catalyst 独立复核了 libsu 5.2.2 源码，确认下述修正方向的全部机制描述属实（RootServiceManager/RootServerMain/HiddenAPIs/RootServiceServer 逐条核对通过）。

## Analysis（Goldfish 合并去重）

### A. 评审收敛的五个关键问题与采纳解法

**1. 孤儿修正案：三套文档三种引导模型（design B2、codebase #2、comprehension B1、structural B1、readiness M1、inventive #6 一致）**
修正若只存在于本简报，则设计 `:98/:201`（socket/FD 交换 Binder）、`:150`（"不声明公开 Service、Intent action 或广播入口"的否决条款）与计划 Task 3 Step 2（验证已删除的握手 secret 不进 argv）会与实现直接冲突。修法用了受保护广播会合点，实质上修订了 `:150` 的否决理由——这是对已批准文本的变更，必须正式回写并重新批准。
**采纳**：文档修正列为本轮**第一个交付物**——带废止清单精确修改 `design_draft.md:98/:150/:201` 与验收节 `:219`，同步修订计划 Task 2/3/4（删 secret 测试、更新状态枚举与 DTO）；设计只写在**库边界**（"引导与 Binder 交付归 libsu RootService daemon 模式"），libsu 内部机制（trampoline、ServiceManager 注册名、广播会合）作为已核实的事实记录在实现说明，不写成项目需求。"不导出组件、无公开 Intent action"的不变式原文保留；变的是"私有通道"的定义。

**2. 终态语义不可推导 + 重连无机制（design M1、codebase #1、comprehension B2、readiness B2/M2、structural B2/M4、inventive #1/#3 一致）**
"注册表只存 worker 内存"与"worker 死亡 ⇒ INTERRUPTED"互相矛盾：注册表随进程消失，无人能"标记"任何状态；`onWorkerRestart()` 是死代码；`TIMED_OUT`/`OUTCOME_UNKNOWN` 无任何代码路径产生；App 重启后没有任何机制拿到活动任务键（协议无枚举操作，投影只存指针），worker 里的任务变孤儿。
**采纳**：
- **App 侧提交台账**：提交时持久化 `(sourceType, sourceTaskId, 提交时间, 预期 workerInstanceId)`，只存键、绝不含命令正文（符合设计"不持久化命令正文"）；这不违反"不存第二份可执行状态"——键不是状态。
- **分类归属**：终态判定归 App 侧对账：`query→null` 且 workerInstanceId 变化 ⇒ 已见 ACCEPTED/RUNNING 的为 `INTERRUPTED`；提交 ACK 丢失且查询无果 ⇒ `OUTCOME_UNKNOWN`；写任务在 RUNNING 中死亡一律 `OUTCOME_UNKNOWN`（不可重放），未启动（ACCEPTED）的为 `INTERRUPTED`。worker 以 workerInstanceId 变化作为重启信号。
- **一张权威转换表**（state × event → state）放进 `RootWorkerContract`，逐格测试；`TASK_NOT_FOUND` 与 `STALE_GENERATION` 分开原因码；"取消终态不被晚到完成覆盖"作为已测不变式。
- **deadline 语义修正**：deadline 只约束执行类操作（FIXED_COMMAND、终端会话），到点杀进程组产生 `TIMED_OUT`；QUERY/CANCEL/HEALTH_CHECK 豁免 deadline，任何时刻可取消。

**3. 撤权"自动终止任务"不可实现（design M3、readiness M4、structural M5、inventive #5 一致）**
UID 0 守护进程不受 Root 管理器撤权影响；App 已死时无人探测。原表述"撤权即终止任务"是无法兑现的保证，属于设计非目标自己禁止的过度承诺类型。
**采纳**：改为三层兜底 + 如实措辞——(a) worker 内 per-task deadline 是硬上限；(b) App 的 `RootAccess` 探测到撤权后发 `TASK_CANCEL`；(c) worker 的取消是尽力终止进程组，无法确认终止时如实报 `OUTCOME_UNKNOWN`。措辞从"终止任务"改为"请求终止并如实上报结果"。设计 `:104` 的 `ROOT_ACCESS_LOST` 语义按此收紧。

**4. 认证模型：删掉 nonce 仪式，写清信任链（zoom-out m3、readiness Q2、inventive #4 一致；codebase #2 补充暴露面）**
首调用 nonce 在 Binder 通道上防不住任何该通道未排除的攻击者（handle 不可伪造、广播发送方须持 root/system 权限、`addService` 仅 root 可达），属于安慰性协议字段。而 `ServiceManager.getService("libsu-<pkg>")` 对任何猜到名字的应用**不可拒绝访问**（dumpPriority=0 只是不可列举），libsu 的 `RootServiceServer.connect()` 对任意 UID 无验证——身份强制必须覆盖**每一个**事务（含 HEALTH_CHECK/TASK_QUERY），不能假设"binder 只经私有广播获得"。
**采纳**：删除 nonce；写明信任链 = 内核 Binder 身份（每调用 `getCallingUid` + worker 侧 `PackageManager` 签名钉扎，按 uid 解析、含轮换历史政策）+ root-only 注册 + root-only 广播交付；magic/version 保留为存活与兼容握手。worker→app 交付失败（OEM 广播加固差异，如 HyperOS）列为独立稳定原因码并进 P0 矩阵行。若未来引入导出通道，再重新引入真互认证。

**5. 验收口径："完成"必须诚实（design B1/M5、zoom-out B1、readiness B1、structural M8、inventive #11 一致）**
引导机制的承重假设（app_process 下的隐藏 API、跨 Android user 的 daemon 复用、RECEIVER_NOT_EXPORTED 广播交付、dumpPriority 语义）只有真机能证明；Robolectric 全部表达不了。上一版设计正是"只推理不执行"才批准了不可实现的握手。
**采纳**：阶段 3 本轮出口 = **代码完成 + JVM/Robolectric 全绿 + 架构测试就位**；真机验收明确列为**发布门槛**（至少一次 P0 冒烟：启动 worker、一次 FIXED_COMMAND、一次错误 UID 拒绝），逐项记录"已验证/未验证+待跑命令"。验收清单拆成"自动化门槛"与"真机延后"两节，禁止用"完成"覆盖未验证项。

### B. 其余采纳要点（去重后）

* **注册表有界化 + 结果不内联**（design M6、structural M2、readventive #2、comprehension M8）：注册表只存元数据（状态/退出码/原因/摘要/时间戳），LRU/TTL 淘汰，稳定原因码 `TASK_EVICTED`；完整输出走每任务 spool 文件 + `ParcelFileDescriptor` + 小段内联尾（远低于 Binder 事务上限），交付后删除或按 TTL 清理；`TERMINAL_SESSION_INPUT/RESIZE` 是会话通道调用，不进任务注册表（避免按键去重冲突与无界增长）。idle 退出自实现：无活动任务且无未交付结果并经过宽限期才 `stopSelf()`（libsu daemon 模式本身无 idle 退出，这是自定义逻辑）。
* **TASK_ID_CONFLICT 不泄漏**（structural M3、inventive #9）：冲突响应只含调用方身份键与原因码的最小信封（`workerTaskId` 空、`generation=0`），不继承他人结果字段；加"冲突响应零字节来自既有任务"测试。
* **任务键与身份锚定**（comprehension M1、codebase #12、structural Q1、inventive #10）：唯一规范键 = `(ownerUid, androidUserId, sourceType, sourceTaskId)`，全部派生自 `Binder.getCallingUid()`/UserHandle，**永不信任请求字段**（请求内 identity 字段降级为断言/测试用）；`generation` 语义定为 worker 实例内单调，仅用于陈旧响应拒绝；签名信任锚 = worker 侧按 uid 查 `GET_SIGNING_CERTIFICATES`，轮换按 lineage 连续性接受、轮换离场钥拒绝。投影只用 `(sourceType, sourceTaskId)`，身份后缀由查询隐式解析（不变式写明）。
* **sourceType 闭集 + 原因码表**（comprehension M2/M3、structural N2、codebase #6）：`RootWorkerContract` 内定义 sourceType 注册表（稳定 ID、归属子系统、取消语义、是否 root 承载）；统一原因码命名空间 + 映射表（码、含义、检测点、受众、用户文案、下一步动作、可否重试）；引导失败分阶段码（`ROOT_WORKER_BOOTSTRAP_FAILED` ≠ `ROOT_WORKER_UNAVAILABLE` ≠ `ROOT_WORKER_PROTOCOL_MISMATCH`）+ 每阶段耗时。
* **调用点清单与迁移处置**（codebase #3、structural M7、zoom-out M2、design M5）：以 grep 产出**一份**权威清单（已知：`BoundedRootCommandExecutor`、`ShellProcessSupervisor:91,481`、`DetachedTaskSupervisor:399,490`、`VirtualDisplayController` 六处构造点、`VirtualDisplaySessionResources:89`、`PhoneAppTools:50`、`AgentLocalTools:117`、`AgentAppRoot:744`、`AgentFileReferenceGateway:29,48`、`RootAccess:159` 及注入持有者十余个；设计表里 `AgentRuntimeService`/`ScheduledTaskRunner` 并不直接调用执行器，需修正）；迁移按家族逐个进行，"完成"的定义 = 架构测试通过（白名单仅 `RootAccess` 探测 + `RootWorkerBootstrap`）。**处置已裁决（用户，2026-12-04）：虚拟显示与 PhoneAppTools 全量迁入 worker 操作码，不留旁路。**迁移实现取设计批评 M2 的防爆炸半径形态：worker 是薄监督者，`VirtualDisplayCommandMain`/`PhoneCommandMain` 等工具入口作为 worker 所有进程组内的子进程入口执行（取消即杀进程组），不在 worker 主线程加载工具代码；`VirtualDisplayCommandMain` 的 Android 16/17 WindowManagerGlobal workaround 随迁移保留。
* **AIDL/传输**（readiness M6、codebase #13、comprehension M7）：AGP 9.5.2 下 `buildFeatures.aidl` 默认关闭——计划文件图补 `buildFeatures { aidl = true }`；保留 Bundle 信封作为传输层并写明理由（版本容忍、未知字段与稳定原因码解码），不做双层自定义序列化之外的第三层。
* **libsu 边界与供应链**（zoom-out M1、structural M1、design M8、inventive #12）：`RootWorkerBootstrap`/`RootWorkerProcess` 做薄 `RootService` 子类（`CATEGORY_DAEMON_MODE`），全部 libsu 内部触点隔离在一个适配器；加"固定构件内含预期内部类"的冒烟测试 + `libs.versions.toml` 升级触发重审清单；JitPack 构件以 Gradle dependency verification 钉 SHA-256（或 vendor 源码），策略记入 `docs/XIAOLE_ARCHITECTURE.md`。
* **隐藏 API 证据表**（design B1、readventive #8）：API 34–37 逐项列出 `systemMain`/`createPackageContextAsUser`/`addService`/libsu 豁免路径的失败形态与探测钩子；`createPackageContextAsUser` 静默降级到非 user 上下文时多用户语义降级为"每 user 独立任务命名空间仍成立但共享 daemon 不保证"。
* **升级/陈旧 daemon**（design M4、readiness M5、inventive #7）：handshake 校验 `appVersion` 与已载代码路径，不匹配回 `SELF_SUPERSEDED` → worker `stopSelf()` → 客户端有界重试新 daemon；libsu `AppObserver`（APK 路径 FileObserver）覆盖更新/卸载终止，写入验证清单。
* **可观测性**（codebase #5/#6/#7）：两侧发结构化无正文审计事件（任务键、workerTaskId/generation/workerInstanceId、操作类、已验证 UID/user/签名指纹、时间、终态、原因码）；worker 侧 logcat 标签 + 有界内存环经协议可取；健康 DTO 定字段（checked-at、后端、双协议版本、workerInstanceId、上次迁移、下一步提示）+ 短历史；相关 ID 上任务详情页。
* **阶段 1 残留扫描**（六份报告均点名）：词边界/标识符感知模式（`eta[A-Z_]`、`_eta`、`Eta[A-Z]`、`overlay_result_open_eta` 等）+ 显式豁免清单（LICENSE、`THIRD_PARTY_NOTICES.md`、上游署名"蛮吉 (Mangi-11)"、`docs/WHY_ETA.md` 历史文档）；已知真残留：`etaUiInForeground`（AgentOverlayVisibilityPolicy 及调用点）、`etaVoiceSurfaceDismissal`（RuntimeRunExecutor/EntrySurfaceGuard）、`overlay_result_open_eta`（三处 strings.xml + AgentOverlayContent）、对应测试命名。扫描产出为三段式报告（真残留/豁免/误报），不是零命中门槛。
* **版本与数据基线**（readiness M7、codebase #14）：versionCode 保持单调（不低于已出现过的 2026112501），versionName 序列起点与文档口径一致并写明；`xiaole.db` v31 与 `xiaole-backup` 格式冻结为 v1 基线，声明改名前的 `ai.xiaole.app` 构建为不支持的净室版本，验收含"从 v1 基线升级测试"。
* **中断清单重新核定**（codebase #8、zoom-out M3、readiness N5）：`RootWorkerTransportTest` 已是 Robolectric（已核实）——该项完成；任务键已含 sourceType 且 `@Synchronized`——部分完成，余下并发状态机；保留真待办：结果不可变（构造期防御拷贝 + 内容摘要相等性）、操作码级校验（先 validate 再入 registry）、IdentityVerifier 接 PackageManager、AgentAppRoot 初始值、dashboard 助手可见性、导航保存栈测试、管理器已识别但 su 不在 PATH 时仍真实探测、全量重跑。
* **杂项**：worker 解析 `applicationInfo.nativeLibraryDir` 以执行 `libxiaole_pty.so`，进程组纪律归 worker（readiness N4）；`TaskDetail` 统一路由吸收/映射 `ScheduledTaskDetail`（zoom-out m2）；多用户 daemon 复用保留键命名空间（近乎免费）但不追加多用户测试预算（design Q2、zoom-out m4）；未知操作码给独立稳定原因码（`WORKER_OPERATION_UNSUPPORTED`）以区分"旧 worker"与"损坏请求"（structural N5）。

### C. 理想终态（Ideal Final Result）

worker 用 libsu 公共 API 零自研引导代码交付特权执行；结果零不可证（FD 结果 + 终态日志 + 键台账）；恢复零死角（重启后按台账重挂/取消/分类）；认证零仪式（写明的内核级信任链）；其余终态全部诚实——只在平台本身给不出保证的地方降级，并给稳定原因码。

## Goals vs. Non-Goals

**In-Scope Goals**

1. **文档修正（第一交付物）**：`design_draft.md:98/:150/:201/:219` + root-worker 计划 Task 2/3/4 按上述采纳解法回写，带废止清单；单一事实源。
2. 阶段 1 收尾：标识符感知残留扫描（含已知残留清单）、构建验证（`testDebugUnitTest`/`lintDebug`/`assembleDebug`）、版本与数据基线口径统一。
3. 阶段 2 完成：工作台/工具/安全/我的四页 + 底部五栏 + 统一 `TaskDetail`/报告路由 + `DeviceTaskProjection`（只存 `(sourceType, sourceTaskId)`）+ 深蓝玻璃主题与回退；导航/深链/横竖屏/字体放大验收。
4. 阶段 3 完成（出口 = 代码完成 + 自动化绿 + 架构测试就位）：Root worker（libsu daemon + AIDL + 每调用身份复核 + 有界注册表 + 台账重连语义 + spool 结果）、`RootExecutionGateway` 唯一收口、fail-closed 原因码体系、自检与审计事件；迁移范围按用户拍板的处置执行。
5. 中断项（按重新核定清单）全部关闭。
6. 验收：自动化全绿；真机项逐条列入"发布门槛清单"（含 P0 冒烟与 HyperOS 广播行），标注未验证与待跑命令。

**Out-of-Scope Non-Goals**

* 阶段 4–6（组件目录、授权分析、发布）不在本轮。
* 本轮不做真机认证（Android 17 + BakaSU 等为发布门槛，不写"已验证"）。
* 不扩 Root 后端面；除 Root 执行路由与可用性语义外不改聊天/BYOK/终端功能行为（据此修正原表述）。
* 不自动 commit/push（沿用此前约定，如需提交由你明确要求）。

## Alternatives Weighed

* 保留 nonce 互认证：Rejected（inventive #4、zoom-out m3）: 在内核身份之上防不住任何现实攻击者，纯仪式字段；以书面信任链替代。
* 自研 Binder 会合点（复刻 libsu 内部）：Rejected by author: 与 libsu 等价但自担隐藏 API 兼容面，且失去上游 OEM 兼容修复（LG 资源 hack、addService 回退）。
* ServiceManager 直接注册 `IRootWorker`：Rejected by author: 名字全局可查、违背"不导出"意图，且失去 daemon 生命周期管理。
* 放弃 Binder 改 Unix socket 协议：Rejected by author: 需重写 DeathRecipient/断连/任务所有权语义，改动面大于修复本身。
* 保留"socket 交换 Binder"原文实现时绕过：Rejected by author: 不可实现，绕过会留下不可实施的设计。
* `TASK_LIST` 枚举操作 vs App 侧提交台账：采台账（inventive #1 的 (b)）：协议面更小、无新增查询攻击面；TASK_LIST 留作后续对账兜底选项。
* 全量迁移调用点 vs 垂直切片+下线分支：采**全量迁移**（用户裁决 2026-12-04）：虚拟显示与 PhoneAppTools 迁入 worker 操作码，首发不留旁路；"垂直切片+下线入口"被拒（理由：用户要求按设计主分支把阶段 3 做完）。爆炸半径风险以"薄监督者 + 子进程入口"的迁移形态缓解。
* 结果内联上限收紧 vs FD/spool 流式：采 FD/spool（设计 `:106` 本就要求），内联只留小尾。

## Key Decisions & Staging for Next Steps

* **第一交付物 = 文档修正**（设计 + 计划 + 废止清单）；之后才动代码。
* 引导机制 = libsu `RootService` daemon 模式（库边界表述）；信任链书面化，无 nonce；每调用身份复核覆盖全部操作。
* 终态分类归 App 侧台账 + 对账；注册表有界、结果走 spool/FD；deadline 只绑执行操作。
* 版本/数据基线：versionCode 单调不回退；`xiaole.db` v31 / `xiaole-backup` 冻结为 v1。
* 实施顺序：文档修正 → 阶段 1 收尾 → 中断项（协议/注册表/身份加固）→ 阶段 3（worker→gateway→按家族迁移，含虚拟显示与 PhoneAppTools）→ 阶段 2（四页+五栏，接真实投影）→ 全量验证 + 真机发布门槛清单。
* 迁移处置（已裁决）：虚拟显示、PhoneCommandMain/PhoneAppTools 全量迁入 worker 操作码；worker 薄监督者 + 子进程入口形态防单一 root 进程爆炸半径。

## 评审报告存档

* `.egm/stage1-3/brainstorm-review-egm-design.md`
* `.egm/stage1-3/brainstorm-review-egm-codebase-details.md`
* `.egm/stage1-3/brainstorm-review-egm-zoom-out.md`
* `.egm/stage1-3/brainstorm-review-egm-comprehension.md`
* `.egm/stage1-3/brainstorm-review-egm-implementation-readiness.md`
* `.egm/stage1-3/brainstorm-review-egm-structural.md`
* `.egm/stage1-3/brainstorm-review-egm-inventive-catalyst.md`

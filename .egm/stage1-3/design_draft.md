# 小乐 AI 阶段 1–3 完成与 Root Worker 引导修正（设计修正案）

* **Author:** Luy0327
* **Status:** Approved
* **Date:** 2026-12-04
* **前置上下文:** `.egm/stage1-3/concepts_brief.md`（七视角 Goldfish 合并稿）；上位设计 `.egm/xiaole-ai/design_draft.md`（已批准，本修正案修订其部分条款）
* **评审依据:** `.egm/stage1-3/` 下的 `zoom_out_report.md`、`comprehension_report.md`、`critic_report.md`、`goldfish_review_report.md`（文中"评审 Bx/My"等编号均指这些文件内的条目）

---

## Overview

本设计修正案覆盖一个开发周期的全部工作：完成《小乐 AI 首发版》已批准设计的阶段 1（独立改名收尾）、阶段 2（五栏导航与仪表盘）和阶段 3（Root worker 与 Root 任务收口），并修正该设计 Root worker 引导机制中一处不可实现的表述。

修正案的核心变更：Root 进程的启动与 Binder 交付委托给 libsu `RootService`（daemon 模式）这一已对照 5.2.2 源码核实的机制；本项目自己的策略层负责启动加固、每次调用的身份复核、任务注册表与 fail-closed 网关。原设计的"握手 secret"由文档化信任链（内核 Binder 身份 + root-only 注册/交付 + worker 侧签名钉扎）替代。同时，本修正案补齐评审发现的语义缺口：任务终态的判定归属与重连观察协议、有界注册表与 spool/FD 结果传输、deadline 语义、撤权兜底、原因码体系，并枚举阶段 1–3 的逐文件实施清单。

## The Problem

**1. 已批准设计包含一处不可实现的机制。** 上位设计 `design_draft.md:98/:201` 要求"通过本地 socket/继承 FD 完成一次性握手并交换 Binder"，`:150` 以"不声明公开 Service、Intent action 或广播入口"为由否决了服务化方案。Binder 对象只能在一次 Binder 事务里由内核驱动翻译成对端 handle：SCM_RIGHTS 只传文件描述符，Parcel 序列化的 binder 字节写进 socket 后对端拿不到可用 handle。该路径无法实现，原文必须修；而可行的修法（受保护广播会合交付）恰好落在 `:150` 否决条款的字面范围内，所以修正必须正式修订该条款并重新批准，不能作为实现细节绕过。

**2. 三套文档三种口径。** 上位设计（socket/FD + secret）、root-worker 实施计划（Task 3 Step 2 仍在验证已删除的 secret 不进 argv）、已写代码（Bundle 传输 + 无 secret）互相矛盾。任何新实现者按不同文档会写出不同的系统。

**3. 任务生命周期语义存在缺口。** 上位设计 `:102` 要求"worker 进程死亡后其未完成任务统一为 `INTERRUPTED`"，同时又把任务注册表放在 worker 内存里——注册表随进程消失，无人能标记任何状态；`TIMED_OUT`/`OUTCOME_UNKNOWN` 无代码路径产生；App 重启后没有任何机制拿到活动任务键，worker 中的任务变孤儿。撤权场景同理：上位设计 `:104` 原文"任务以 `ROOT_ACCESS_LOST` 终止或进入结果未知"中的"终止"在 UID 0 守护进程上无法保证（撤权无法触达已在运行的 root 进程）。

**4. 阶段 1–3 尚未完成。** 阶段 1 有已知标识符残留（`etaUiInForeground`、`etaVoiceSurfaceDismissal`、`overlay_result_open_eta` 等）且扫描规则未定义；阶段 2 缺工作台/工具/安全/我的四页与统一任务投影；阶段 3 缺 worker 本体（RootService/AIDL/客户端/gateway）与全部 su/app_process 调用点迁移。

## Goals

1. **单一事实源（第一交付物）**：以带**穷尽式**废止清单的修订回写上位设计（`:98/:102/:104/:150/:200/:201/:202/:209/:215/:219`）与 root-worker 计划（Task 1–4 中 secret、状态模型、Registry 持久化与重启语义、接口签名条目）；清单带可检查不变式"凡本修正案与父文档/计划矛盾的每一行都必须在清单内"（diff 自检发现新矛盾行时先补表再动手）。设计文本只写库边界（"引导与 Binder 交付归 libsu RootService daemon 模式"），libsu 内部机制作为已核实事实记录在实现说明而非需求条款。
2. **阶段 1 收尾**：标识符感知的残留扫描通过（词边界模式 + 已评审豁免清单；**门槛 = 真残留清零，无论是否在已知清单内**，豁免清单是唯一例外）；`testDebugUnitTest`、`lintDebug`、`assembleDebug` 全绿；版本/数据基线口径写明（versionCode 单调不回退；`xiaole.db` v31 与 `xiaole-backup` 格式冻结为 v1 基线）。版本序列子句待 Q1 后生效（Q1 未决时该子句阻塞，其余不受影响）。
3. **阶段 2 完成**：底部五栏（仪表盘/工作台/工具/安全/我的）+ 四个顶层页 + 统一 `TaskDetail`/报告路由（吸收 `ScheduledTaskDetail`）+ `DeviceTaskProjection`（只存 `(sourceType, sourceTaskId)`）+ 深蓝玻璃主题 token 与不透明回退；导航/深链/横竖屏/字体放大验收通过。
4. **阶段 3 完成（唯一出口定义）**：Root worker（libsu daemon + AIDL + 每调用身份复核 + 有界注册表 + spool/FD 结果 + 台账重连语义 + idle 退出）；`RootExecutionGateway` 为唯一特权执行路径；**全部**调用点迁移（含虚拟显示与 PhoneAppTools，作者决定 2026-12-04，薄监督者 + 子进程入口形态）；fail-closed 原因码体系（含引导阶段细分码）；自检与双侧审计事件；架构测试通过（白名单：`RootAccess` 探测 + `RootWorkerBootstrap` + worker 侧唯一子进程启动点 `RootWorkerSupervisor`）。**出口 = 代码完成 + JVM/Robolectric 全绿 + 架构测试就位；真机项（含 P0 冒烟）为发布门槛，不阻塞本轮出口。**
5. **中断项全部关闭**（重新核定清单即本条九项，映射到 WP2 条目 14/17/19/23–27 与 WP6 条目 63，"全量测试重跑"落在条目 63）：结果不可变（构造期防御拷贝 + 内容摘要相等性）、操作码级校验（先 validate 再入 registry）、IdentityVerifier 接 PackageManager（按 uid 解析 + 轮换历史政策）、`TASK_ID_CONFLICT` 最小信封、AgentAppRoot 初始值、dashboard 助手可见性、导航保存栈测试、管理器已识别但 su 不在 PATH 时仍真实探测、全量测试重跑。
6. **验收诚实**：自动化门槛全绿；真机项列入发布门槛清单（P0 冒烟：启动 worker、一次 FIXED_COMMAND、一次错误 UID 拒绝；HyperOS 类 ROM 广播交付行），逐项标注"已验证/未验证 + 待跑命令"，不以"完成"覆盖未验证项。

## Non-Goals

* 阶段 4（签名组件目录）、阶段 5（授权分析工作流）、阶段 6（发布工程）不在本轮。
* 本轮不做真机认证：Android 17 + BakaSU 等矩阵项是发布门槛，不是本轮交付物（真机认证包含 P0 冒烟，均属发布门槛清单；由谁执行只影响门槛销项时间）。
* 不新增 Root 后端支持面；除 Root 执行路由与可用性语义外，不改变聊天、BYOK Provider、终端的功能行为。
* 不实现任何自研 Binder 引导代码：引导与 Binder 交付走 libsu `RootService` 公共 API；唯一例外是 `RootWorkerBootstrap` 适配器内的隐藏 API 触点（见 Technical Plan §1 证据指针），内部触点仅限该类。
* 不自动 commit/push（沿用既定约定，提交由用户明确要求）。
* 不导入 Eta（上游开源应用，本项目的改名来源，见 `docs/WHY_ETA.md`）的私有数据、密钥、Root 授权或系统角色。

## Open Questions

* **Q1 版本序列起点**：`versionName 4.0.0` / `versionCode 2026112501`（`app/build.gradle.kts` 现值）沿用了 Eta 发布准备的编号。是否有任何带 `ai.xiaole.app`（或旧品牌）的构建已经对外分发？若无，独立序列从何值起（沿用 4.0.0 连续编号，或另起 1.0.0）需要作者确认；若已有测试构建流出，序列必须从其上继续。**待作者回答。**（未决期间：versionCode 保持单调不低于 2026112501，versionName 不变更，WP1 版本项阻塞。）
* **Q2 真机冒烟资源**：发布门槛清单的 P0 冒烟需要一台 Root 设备（Android 17 + BakaSU 为优先组合；BakaSU 是 KernelSU 系 Root 管理器，包名 `com.resukisu.resukisu`）。本机环境疑似 KernelSU，是否由本机承担、何时执行，留待实施阶段与作者确认。
* **Q3 libsu daemon 跨 Android user 复用**：多用户共享 daemon 是 libsu 行为而非本项目可控；降级路径已设计（每 user 任务命名空间仍成立、共享不保证），但各 ROM 实测未做，列入未验证清单。

## Critical User Journeys (CUJ)

### CUJ 1: Root 任务经 worker 执行

* **Given**: 用户已在 Root 管理器授权，worker 就绪（daemon 已启动、协议兼容、身份校验通过）。
* **When**: 用户通过聊天、工作台或终端发起需要 Root 的任务。
* **Then**: 任务显示实际 UID 0 与后端；执行前 worker 复核 `getCallingUid`/Android user/签名；任务可按 ID 停止（终止其进程组）；多数任务显示可证终态（成功/失败/取消/超时；"可证终态"= 有 worker 终态记录或退出码佐证的终态），无法证明时如实显示 `INTERRUPTED`/`OUTCOME_UNKNOWN`。

### CUJ 2: App 重启后重挂活动任务

* **Given**: worker 存活且有活动任务，App 进程随后死亡。
* **When**: 用户重新打开应用。
* **Then**: 应用按提交台账逐个查询 worker（键 `(sourceType, sourceTaskId)`）；任务详情显示 `RECONNECTING`（展示层瞬态标记，覆盖在任务当前态上，非任务状态）至确认状态；按重连决策表分类：注册幂等读失去归属 ⇒ `INTERRUPTED`（可重发）；写/非幂等读/会话失去归属或 ACK 丢失 ⇒ `OUTCOME_UNKNOWN`（不重放；用户重开为新任务）；台账不含命令正文。

### CUJ 3: worker 不可用时 fail-closed

* **Given**: Root 已授权，但 worker 未安装/启动失败/协议不兼容/熔断。
* **When**: 用户发起 Root 任务。
* **Then**: 任务被拒绝并给出稳定原因码（如 `ROOT_WORKER_UNAVAILABLE`、`ROOT_WORKER_BOOTSTRAP_FAILED`、`ROOT_WORKER_PROTOCOL_MISMATCH`）与对应修复入口；绝不静默改走 App UID；无 Root 的功能不受影响。

## Technical Plan (Architecture)

### 0. 边界原则：写在库边界，不抄库内部

引导与 Binder 交付整体委托给 **libsu `RootService`（daemon 模式，`com.github.topjohnwu.libsu:service:5.2.2`）** 的公共 API。项目自己的策略层只负责四件事：启动加固、身份复核、任务注册表、fail-closed 网关。libsu 的内部机制（trampoline `RootServerMain`、`ActivityThread.systemMain`/`createPackageContextAsUser`、`ServiceManager` 注册名 `libsu-<pkg>` 与 dumpPriority=0、受保护广播 + `Bundle.putBinder` 交付、`AppObserver` 更新/卸载终止）已逐条对照 5.2.2 源码核实——**本段枚举即证据指针**（细目另行整理在 `docs/XIAOLE_ARCHITECTURE.md`），作为实现事实记录，不写成项目需求。升级 libsu 时以 `RootWorkerBootstrap` 适配器内的冒烟测试与 WP3 证伪门槛收敛风险，不以文档约束库。

```text
 仪表盘 / 聊天 / 工作台 / 工具 / 安全
              |
      现有 Agent Runtime 与任务状态
              |
   ┌────────────────────────────────────────┐
   │  RootExecutionGateway（唯一特权入口）    │
   │  fail-closed + 原因码 + 身份选择        │
   └──────────────┬─────────────────────────┘
                  │ RootWorkerClient（AIDL，Bundle 信封）
                  │ 每调用身份复核（worker 侧）
   ┌──────────────▼─────────────────────────┐
   │  RootWorkerBootstrap（libsu 适配器）     │ ← 唯一允许触碰 libsu 内部/隐藏 API 的类
   │  daemon 模式 · idle 退出 · SELF_SUPERSEDED │
   └──────────────┬─────────────────────────┘
                  │ libsu RootService 公共 API（root shell stdin 启动、
                  │ 受保护广播会合、daemon 复用、AppObserver 终止）
   ┌──────────────▼─────────────────────────┐
   │  Root Worker 进程（UID 0，daemon）       │
   │  RootWorkerSupervisor（薄监督者）：      │
   │  任务注册表(有界) + 进程组管理           │
   │   ├─ FIXED_COMMAND / 终端会话            │
   │   ├─ 子进程入口：VirtualDisplayCommandMain│
   │   ├─ 子进程入口：PhoneCommandMain         │
   │   └─ Root 安装操作                       │
   └────────────────────────────────────────┘
```

### 1. 引导与传输（本次修正案的核心）

**废止清单（对上位设计与计划的穷尽式 delta，实施第一交付物。现文引文为锚点、行号仅作参考，执行时以引文 diff 定位。不变式：凡本修正案与父文档/计划矛盾的每一行，都必须出现在本清单。）**

| 位置 | 现文（锚点引文） | 修订为 |
| --- | --- | --- |
| `design_draft.md:98`（架构节握手段） | "通过本地 socket/继承 FD 完成一次性握手并交换 Binder"；"启动握手 secret 通过继承 FD/stdin 传递…" | 引导与 Binder 交付归 libsu RootService daemon 模式（库边界表述）；启动命令经 Root shell stdin、绝对 `app_process`、argv 仅组件名/客户端 UID/动作；私有性由"包内受保护广播会合 + root-only 注册 + 每调用身份复核"构成；删除握手 secret 及其传递条款 |
| `design_draft.md:200`（阶段 3 文件清单，原行号误标 :100） | "`RootWorkerContract`、`RootWorkerBootstrap`、`RootWorkerClient`、`RootWorkerProcess`、`RootWorkerTaskRegistry` 与协议 DTO" | `RootWorkerProcess` 拆分并更名为 `RootWorkerSupervisor`（薄监督者）+ `RootWorkerRootService`（libsu 子类）；新增 `RootTaskSubmissionLedger`、`RootWorkerResultSpool`、`RootWorkerAudit`、`RootTaskSourceTypes` |
| `design_draft.md:102`（任务键/状态机/死亡语义） | "任务的全局键为 `(sourceType, sourceTaskId)`"；"worker 状态为 `ACCEPTED → RUNNING → SUCCEEDED \| FAILED \| CANCEL_REQUESTED → CANCELLED`"；"worker 进程死亡后其未完成任务统一为 `INTERRUPTED`" | 任务键四元化为 `(ownerUid, androidUserId, sourceType, sourceTaskId)`（派生自 `getCallingUid`）；状态机扩为九状态（含 `TIMED_OUT`/`INTERRUPTED`/`OUTCOME_UNKNOWN`）并以边规则定义；死亡语义拆分：`ACCEPTED` 与 `RUNNING` 幂等读 ⇒ `INTERRUPTED`，`RUNNING` 写/非幂等读与 ACK 丢失 ⇒ `OUTCOME_UNKNOWN`（不重放），分类由 App 对账派生 |
| `design_draft.md:104`（撤权语义） | "任务以 `ROOT_ACCESS_LOST` 终止或进入结果未知" | "请求终止并如实上报"：撤权由 App 探测后发取消，worker 尽力杀进程组、无法确认时报 `TASK_CANCEL_UNCONFIRMED`，终态由 App 分类；不承诺自动终止。其前半句原因码表述（"以 `ROOT_WORKER_UNAVAILABLE` 等稳定原因码"）随 `:215` 行一并改为显式映射表 |
| `design_draft.md:150`（Alternatives 否决条款） | "拒绝；…不声明公开 Service、Intent action 或广播入口" | 否决理由修订：仍拒绝导出 Service/公开 Intent action/公开广播；但"私有通道"定义更新为"非导出、权限收口、root-only 交付的受保护会合点"（libsu 机制），并注明这是对原条款的实质修订 |
| `design_draft.md:201`（阶段 3 握手/secret 表述） | 同 :98 口径（含"握手 secret 不进入 argv/环境、日志或磁盘"） | 同 :98 修订口径；保留客观事实表述"启动过程无秘密经 argv/环境/日志/磁盘" |
| `design_draft.md:202`（worker 生命周期） | "worker 进程死亡后未完成任务标记为 INTERRUPTED" | 同 :102 的死亡语义拆分 |
| `design_draft.md:209`（阶段 3 迁移表） | 表中 `AgentRuntimeService`、`ScheduledTaskRunner` 列为 `BoundedRootCommandExecutor` 直接调用者 | 修正：二者仅读 `RootAccess.isGranted` 做回退判断，非直接调用者；实际调用点以 grep 权威清单为准 |
| `design_draft.md:215`（fail-closed 原因码映射） | "worker 未安装、启动失败、握手失败、协议不兼容或熔断时，`RootExecutionGateway` 以 `ROOT_WORKER_UNAVAILABLE` 等稳定原因码拒绝启动并提供修复入口" | 改为显式映射表：未安装/启动失败 ⇒ `ROOT_WORKER_UNAVAILABLE`；引导反射/环境失败 ⇒ `ROOT_WORKER_BOOTSTRAP_FAILED`；会合交付失败 ⇒ `ROOT_WORKER_HANDOFF_FAILED`；协议不兼容 ⇒ `ROOT_WORKER_PROTOCOL_MISMATCH`；熔断 ⇒ 独立熔断码——各码配各自修复入口，不再"一码兜底" |
| `design_draft.md:219`（阶段 3 验收） | 验收单列表（错误签名/UID、旧/新协议、ACK 丢失、撤权、worker 崩溃、Binder 死亡、超时、输出超限、取消和重连） | 验收拆为"自动化门槛"与"真机发布门槛"两节；新增 P0 冒烟与 HyperOS 广播交付行；ACK 丢失/崩溃类项改按重连决策表断言 |
| 计划 `:17`（Global Constraints） | "bootstrap secrets never enter argv, environment, logs or disk" | 删除 secret 约束，改为"启动过程无秘密经 argv/环境/日志/磁盘；身份由内核 Binder + 每调用复核承担" |
| 计划 `:19/:28`（Review Focus 死亡语义） | "incomplete work becomes `INTERRUPTED`…"；"queryable as `INTERRUPTED` or as the proven terminal result" | 按 :102 死亡语义拆分改写（INTERRUPTED/OUTCOME_UNKNOWN 按 opClass，分类归 App 对账） |
| 计划 `:38`（File Map interruption recovery） | 中断恢复归 worker 注册表 | 改归 App 台账对账；注册表只存内存元数据 |
| 计划 `:56`（Task 1 状态模型） | `RootWorkerStatus(...)` 六态 | 补 `SELF_SUPERSEDED` 与引导阶段细分码；worker 状态 `INTERRUPTED` 改 `CRASHED`（避免与任务态重名） |
| 计划 `:99`（Task 3 File Map） | "Create `RootWorkerProcess.kt` and the private Service/Binder implementation… Modify `AndroidManifest.xml`" | 组件更名同 `:100`；AIDL 方案补 `buildFeatures { aidl = true }` |
| 计划 Task 5 Step 4（过渡条款） | "Remove app-process command execution from `BoundedRootCommandExecutor`; retain only transitional probe behavior until Task 7 migrates its callers" | 过渡契约明确化：app 进程 su 执行保留至 WP4 全部调用点迁移完成（条目 37 为迁移收尾步，置于条目 41–46 之后）；期间既有测试保持绿；之后移除 app 进程执行，仅留 worker 内执行语义 |
| 计划 `:79/:80/:105`（Task 2/3 接口签名） | `RootWorkerRequest(..., deadlineElapsedRealtime, ...)` 单一 deadline；`RootWorkerResult(..., stdout, stderr, ...)` 输出内联；`RootWorkerIdentityVerifier.verify(uid, androidUser, signingCertificate)` 静态元组比较 | deadline 字段拆三层语义（调用超时/任务 deadline/会话寿命）；结果改 spool/FD + 小内联尾；验证器改 `(uid) → (user, signer set)` 解析器接口 + lineage 实现（具体签名见实施计划"接口签名块"） |
| 计划 `:129/:130/:137`（Task 4） | "`onWorkerRestart(): Unit`"；"Registry **persists** only task identifiers…"；"After restart, unfinished tasks become `INTERRUPTED`; terminal tasks remain queryable" | 删除 `onWorkerRestart`（死代码）；Registry 明确只存内存元数据（不持久化）；重启语义改为 App 台账对账（决策表） |

（计划侧修订统一覆盖 Task 1–4；本表之外若 diff 自检发现新的矛盾行，先补表再动手——不变式优先于清单现状。）

**信任链（替代握手 secret）。** 原 secret 保护的是一条无认证 socket 通道；Binder 通道由内核提供身份——secret 在该通道上不增加内核身份之外的防御，故删除，以文档化信任链替代。各环职责（环 1 承担全部认证，环 2/3 是暴露面收敛，环 4 承担签名信任；环 2/3 任一失效不改变认证结论，但扩大暴露面）：

1. **内核 Binder 身份**（认证）：worker 每个事务（含 `HEALTH_CHECK`、`TASK_QUERY`）复核 `Binder.getCallingUid()` 与 Android user；
2. **root-only 注册**（防注册劫持）：`ServiceManager` 注册仅 root 可达（`addService` 对普通应用被 SELinux 拒绝），但名字 `libsu-<pkg>` 可被猜中查询——故第 1 环必须覆盖全部操作，绝不假设"binder 只经私有广播获得"；
3. **root-only 交付**（防交付劫持）：会合广播由 `android.Manifest.permission.BROADCAST_PACKAGE_REMOVED`（框架 signature 级权限，系统/特权持有者可发，普通应用不可获取）+ `RECEIVER_NOT_EXPORTED` 收口，仅本包可收；OEM 广播加固差异（HyperOS 等）导致的交付失败 = 独立稳定原因码 `ROOT_WORKER_HANDOFF_FAILED`，列入 P0 矩阵；
4. **worker 侧签名钉扎**（签名信任）：信任锚按 `(uid, packageName)` 一对——首次接触时 worker 以 root 查 `GET_SIGNING_CERTIFICATES` 钉扎当前 signer 集与 lineage 结论并缓存；包变更或 `SELF_SUPERSEDED` 时刷新重验（轮换 lineage 连续才接受，离场钥拒绝）；共享 UID 多包按包逐一钉扎，不做并集；永不接受对端报来的身份。

**证据指针。** 上述机制断言已对照 libsu 5.2.2 源码核实（两名独立评审员各自复核）：`RootServiceManager.java`（启动命令经 root shell stdin、受保护广播 + `Bundle.putBinder` 交付）、`RootServerMain.java`（`ActivityThread.systemMain`/`createPackageContextAsUser`）、`HiddenAPIs.java`（`addService` dumpPriority=0 不可列举）、`Constants.java`（注册名 `libsu-<pkg>`）、`RootServiceServer.java`（`AppObserver` APK FileObserver 更新/卸载终止）；权限常量为 Android 框架 `Manifest.permission.BROADCAST_PACKAGE_REMOVED`。API 34–37 逐项证据表由 WP3 追加进 `docs/XIAOLE_ARCHITECTURE.md`（条目 30 为落点）。`LibsuInternalsSmokeTest` 只证类存在，不证信任链语义——**语义断言属发布门槛的 instrumentation 工作**（androidTest 基建不在本轮，缺省命令记入 `docs/XIAOLE_RELEASE.md` 待跑清单）。**证伪门槛（WP3 检查点）**：任一列明假设在验证中被证伪 ⇒ 停止该路径，重开 Alternative D 或钉死 libsu 版本停止升级，重新过设计评审后才继续。

请求 DTO 内的 `ownerUid`/`androidUserId` 字段降级为断言/测试用；registry 键一律派生自 `Binder.getCallingUid()`。magic + 协议版本保留为存活/兼容握手，不做额外互认证。若未来引入任何导出通道，必须重新引入真互认证（写入设计不变式）。

**传输形态。** `IRootWorker.aidl`（typed AIDL，`buildFeatures { aidl = true }` 显式开启——AGP 9.5.2 默认关闭）承载 Bundle 信封；保留信封的理由：版本容忍（旧 worker 遇新字段稳定降级）、未知操作码得独立原因码 `WORKER_OPERATION_UNSUPPORTED`（区分"旧 worker"与"损坏请求"）、解码失败映射稳定原因码。不引入额外自定义序列化层。**复用与显式偏离**：结果传输复用 `AgentRuntimeWire`/`AgentWireText` 的既有约定（结构字段走 Bundle、批量字节走 `ParcelFileDescriptor`、显式 FD dup/close 生命周期约定），spool 传输按同一约定实现；typed AIDL 是对工程注释"不引入 AIDL"约定的**显式偏离**，理由：root 边界需要 Binder 事务内的内核身份（`getCallingUid`）与 `DeathRecipient` 语义，纯 FD/流无法承载。

**升级与陈旧 daemon。** 握手校验 `appVersion` 与 worker 已载代码路径；不匹配回 `SELF_SUPERSEDED`（`RootWorkerStatus` 状态，携带原因码 `ROOT_WORKER_SELF_SUPERSEDED`）→ 客户端有界重试新 daemon（重试上限防启动风暴）。**接管不变式**：`SELF_SUPERSEDED` 时旧 daemon 立即拒绝新工作，杀掉或排空其进程组并落终态 sidecar 后退出；新 daemon 在旧实例退出（或其全部任务已落终态）前不注册为该包实例。**"旧实例消失"的判定与归属**：由 App（`RootWorkerClient`）判定，证据为旧 binder 的 `DEAD_OBJECT`/`DeathRecipient` 触发、或旧实例退出确认；**接管挂起期间 `RECONNECTING` 的 N 计数暂停**，总窗口由上限 M 兜底（M 超时即按保守规则终定）——即"连续 N 次对账失败**或**总窗口 M 到期，先到者触发终定"，窗口有界。**终定粘滞**：旧实例随后产出的真实终态记录只入审计（标注"晚到终态"），不改写已终定分类（与取消粘滞同类规则）。libsu `AppObserver`（APK 路径 FileObserver）在更新/卸载时终止 daemon，列入验证清单。`INCOMPATIBLE` 不再是死胡同：有修复入口与恢复转换。

**供应链与兼容。** libsu 内部触点全部隔离在 `RootWorkerBootstrap`（唯一类，全文一致；计划中旧名 `RootWorkerProcess` 随废止清单更名）；加"固定构件仍含预期内部类"冒烟测试（该测试只证类存在，libsu 重构导致类更名会失败——这是已接受的耦合代价）与 `libs.versions.toml` 升级触发的重审清单；JitPack 构件以 Gradle dependency verification 钉 SHA-256，策略记入 `docs/XIAOLE_ARCHITECTURE.md`。隐藏 API 证据表（API 34–37：`systemMain`、`createPackageContextAsUser`、`addService` 回退，及各自失败形态与探测钩子）随 WP3 产出；`createPackageContextAsUser` 静默降级时多用户语义降级为"每 user 命名空间仍成立、daemon 共享不保证"。证伪门槛见上方证据指针。

### 2. 任务模型、重连与终态语义

**任务键（唯一规范）**：`(ownerUid, androidUserId, sourceType, sourceTaskId)`，身份部分（`ownerUid`/`androidUserId`）与业务键一起全部派生自 `Binder.getCallingUid()`/UserHandle；`sourceType` 为闭集，注册在中立模块 `RootTaskSourceTypes`（稳定 ID、归属子系统、取消语义、是否 root 承载），`RootWorkerContract` 消费它——新增子系统不触碰信任边界代码。`generation` = worker 实例内单调计数，仅用于陈旧响应拒绝，比较键是 `(workerInstanceId, generation)` 对（`generation` 每实例重置，单用会误放行重启后的低值响应）；`workerInstanceId` 变化 = worker 重启信号。投影侧只用 `(sourceType, sourceTaskId)`，身份部分由查询隐式解析（不变式：投影代码不得复制身份部分）。

**九状态权威转换表**（`RootWorkerContract` 持有；产生者唯一，边规则逐格测试）：

| 状态 | 产生者 | 说明 |
| --- | --- | --- |
| `ACCEPTED` | worker | 已入册未开跑 |
| `RUNNING` | worker | 执行中（会话任务在整个会话期保持 `RUNNING`） |
| `SUCCEEDED` | worker | 终态：自然退出且退出码 0 |
| `FAILED` | worker | 终态：自然退出且退出码非 0，或执行错误 |
| `CANCEL_REQUESTED` | worker | 非终态：取消已受理未完成 |
| `CANCELLED` | worker | 终态：取消确认（粘滞，不被晚到完成/超时覆盖） |
| `TIMED_OUT` | worker | 终态：任务 deadline 或会话 `idleTimeout`/`maxLifetime` 到点杀进程组 |
| `INTERRUPTED` | **App 对账派生** | **仅**注册幂等读任务失去归属且无终态记录时（协议登记幂等的操作，允许重发/重查）；写/非幂等读/会话不适用 |
| `OUTCOME_UNKNOWN` | **App 对账派生** | 写/非幂等读/会话任务失去归属且无终态记录（**不论最后观测到 ACCEPTED 还是 RUNNING**——观测滞后，ACCEPTED 不构成未执行证明）、ACK 丢失且查询无果；**永不重放写操作** |

`RECONNECTING` 不是任务状态：它是展示层瞬态标记，对账期间覆盖在任务当前态上显示。"从未入册（提交失败）"也不是任务状态：它是提交未被受理的结果（无任务存在，允许重新提交）。

**边规则与终态优先级**（逐格测试）：终态按**事件序**——首个成立的终态事件获胜；`CANCELLED` 一经确认即粘滞。`ACCEPTED` 无进程组：取消确认即 `CANCELLED`，deadline 到即 `TIMED_OUT`；自然退出与 deadline 竞态先到者胜（退出先到 ⇒ `SUCCEEDED`/`FAILED` 按退出码，deadline 先到 ⇒ `TIMED_OUT`）；取消确认前 deadline 到 ⇒ `TIMED_OUT`，确认后 ⇒ `CANCELLED`。

**观察协议**：worker 注册表只存内存（语义 = worker 死亡即任务归属丢失，设备重启不恢复）；App 侧**提交台账**持久化 `(sourceType, sourceTaskId, 提交时间, 预期 workerInstanceId, opClass, lastObservedState, ackRecorded, schemaVersion)`。**opClass 唯一定义域**：`幂等读 / 非幂等读 / 写 / 会话`（全文一致；会话按写规则处理、不可重挂，用户开新会话 = 新任务）。`opClass` 提交时取自操作码注册表；`lastObservedState` 在每次观测到迁移时崩溃安全追加更新；`ackRecorded` 记录提交 ACK 是否落盘；**绝不含命令正文**。**保留顺序（防止误分类的关键约束）**：墓碑 ≥ 台账条目 ≥ 终态 sidecar/结果 TTL；墓碑寿命 = 终态 sidecar TTL 起算、且在任何在册台账条目剪除前不得消失；台账只剪除**已终态分类**的条目，未分类条目永不因轮转静默丢失（超上限时最老未分类条目按规则 5 保守终定后再剪）。"交付即删"仅指**输出文件**；终态 sidecar 保留至 TTL（它是决策表的证据）。

**重连对账决策表**（有序、两两互斥，逐格测试）：

1. query 有记录 → 投影当前态（`RECONNECTING` 标记期间照常显示）；
2. query 返回墓碑 `TASK_EVICTED`/`TASK_RESULT_EXPIRED` → 写/非幂等读/会话 ⇒ `OUTCOME_UNKNOWN`，幂等读 ⇒ `INTERRUPTED`（可重发）；
3. query 返回**显式** `TASK_NOT_FOUND`（worker 对本实例确认该键从未入册）且 ackRecorded=true → 从未入册（提交失败），允许重新提交（属全新提交，不属"重放"）；**禁止用 null 推断未入册**；
4. query → null 且 ackRecorded=true 且 workerInstanceId 变 → 幂等读且曾见 `RUNNING` ⇒ `INTERRUPTED`（可重发）；其余（写/非幂等读/会话，或幂等读但只见过 `ACCEPTED`）⇒ 见规则 5 的保守处理；
5. 保守规则（query → null 且 ackRecorded=false、无期望实例记录、或规则 4 落入"其余"）→ 写/非幂等读/会话 ⇒ `OUTCOME_UNKNOWN`，幂等读 ⇒ `INTERRUPTED`（可重发）。

**"永不重放写操作"定义**：对已入册或可能已执行的任务不自动重复执行；仅"显式 `TASK_NOT_FOUND` + ackRecorded"（决策表第 3 条）才允许重新提交。`OUTCOME_UNKNOWN` 的写/非幂等读/会话**不可自动重试**（映射表"可否重试"列=否；用户手动重开/重提 = 新任务）；`INTERRUPTED` 的幂等读可重发。**幂等性登记**：操作码注册表为每个操作标注 opClass（幂等读才允许失联后重发），未标注者按写规则处理。

**三层时限**：(i) **调用超时**（per-RPC，作用于所有调用含 `TASK_QUERY`/`TASK_CANCEL`/`HEALTH_CHECK`，只失败该调用、不碰进程组）；(ii) **任务 deadline**（仅注册表执行类操作，唯一触发杀进程组 ⇒ `TIMED_OUT`）；(iii) **会话寿命** `idleTimeout`/`maxLifetime`（作用于会话任务本身；到期 ⇒ `TIMED_OUT`，reason `SESSION_IDLE_TIMEOUT`/`SESSION_MAX_LIFETIME`；用户 stop ⇒ `CANCELLED`；shell 自退出 ⇒ 按退出码）。通道调用（`TERMINAL_SESSION_INPUT/RESIZE` 与 QUERY/CANCEL/HEALTH）全部豁免任务 deadline。

**会话归属**：会话建立的任务条目在会话存续期间保持 `RUNNING`（输入/调整大小是键定到该任务的通道调用，不占注册表条目、不参与按键去重；`TASK_QUERY`/`TASK_CANCEL`/`HEALTH_CHECK` 为无状态控制调用，不入册）；客户端 `DeathRecipient` 触发尽力杀进程组并如实报终态；**会话不支持 App 重启后重挂**（台账按决策表分类）。

**注册表有界 + 结果不内联**：**准入控制**——活动条目并发上限，满则拒收并回稳定码 `TASK_REJECTED_CAPACITY`，**非终态条目永不淘汰**；终态事实（状态/退出码/原因/时间戳）在终止时落每任务 spool sidecar，内存注册表降级为缓存（淘汰 = 清缓存，sidecar 存活至结果 TTL）；query 对已淘汰键返回墓碑 `TASK_EVICTED`/`RESULT_EXPIRED`（区别于 null）。完整输出写每任务 spool 文件（root 0600、应用私有目录、总量上限），结果回传 `ParcelFileDescriptor` + 小段内联尾（上限实施钉定，远低于 Binder 事务共享缓冲）；**交付即删，TTL 仅兜未交付文件**（默认值与 owner=worker 随实施钉定并测试），TTL 过期一律经墓碑映射决策表，禁止静默丢失。`TASK_ID_CONFLICT` 返回最小信封（仅调用方身份键 + 原因码，`workerTaskId` 空、`generation=0`），不继承他人结果字段。idle 退出为自实现逻辑（libsu daemon 无内建 idle 退出）：**无活动任务且终态 sidecar 全部落盘**并经过宽限期才 `stopSelf()`（交付不是退出前置；健康轮询不得保活 daemon）。

**撤权三层兜底**：(a) per-task deadline 是硬上限；(b) App `RootAccess` 探测到撤权后发 `TASK_CANCEL`；(c) worker 的取消为尽力终止进程组，无法确认时**报非终态原因 `TASK_CANCEL_UNCONFIRMED`**，终态由 App 分类（写 ⇒ `OUTCOME_UNKNOWN`）。上位设计 `:104` 原文"任务以 `ROOT_ACCESS_LOST` 终止或进入结果未知"修订为"请求终止并如实上报"；`ROOT_ACCESS_LOST` 仅在 App 已确认撤权时标注；不承诺自动终止。

### 3. RootExecutionGateway 与迁移形态

`RootExecutionGateway` 是唯一特权执行入口：身份选择（Root 已授权且 worker 可用 ⇒ UID 0；未授权 ⇒ 既有 App UID 能力；已选 Root 失败**不**静默降级）、fail-closed（`ROOT_WORKER_UNAVAILABLE`/`ROOT_WORKER_BOOTSTRAP_FAILED`/`ROOT_WORKER_PROTOCOL_MISMATCH`/`ROOT_WORKER_HANDOFF_FAILED`/熔断码 + 修复入口）、统一超时/回收/输出上限（沿用 `BoundedRootCommandExecutor` 的有界执行语义：超时、输出上限、进程组回收；具体数值随代码迁移在实施中钉定）。

**迁移形态：薄监督者 + 子进程入口**（作者决定 2026-12-04 全量迁移，含虚拟显示与 PhoneAppTools；见 `goldfish_review_report.md`）。worker 主进程只做监督（`RootWorkerSupervisor`）：任务以独立进程组 fork 执行，取消 = 杀进程组（`setsid`/`setpgid` 进程组语义由 worker 负责）；`VirtualDisplayCommandMain`、`PhoneCommandMain` 作为 worker 所有进程组内的子进程入口执行，**不在 worker 主线程加载工具代码**——工具崩溃只影响单任务，不影响整个 daemon。`VirtualDisplayCommandMain` 的 Android 16/17 `WindowManagerGlobal` workaround 随迁移保留。worker 解析 `applicationInfo.nativeLibraryDir` 定位 `libxiaole_pty.so`（Root 终端会话的 PTY 分配原生执行体）使用。

调用点以 grep 产出**一份**权威清单（设计表与架构测试共用；**清单以 grep 结果落地到实施计划为准，本文只列文件名族**）：`BoundedRootCommandExecutor`、`ShellProcessSupervisor`（两处 `su` 启动）、`DetachedTaskSupervisor`（`su` 启动与 `sh` 启动路径均为已核实清单内容——`sh` 路径非特权，不迁移，具体处所以 grep 为准）、`VirtualDisplayController` 六处构造点、`VirtualDisplaySessionResources`、`PhoneAppTools`、`AgentLocalTools`、`AgentAppRoot`、`AgentFileReferenceGateway`、`RootAccess` 及十余个注入持有者；上位设计表中的 `AgentRuntimeService`/`ScheduledTaskRunner` 并不直接调用执行器，随修订一并修正。架构测试禁止 gateway/白名单之外启动 `su`/`app_process`（白名单：`RootAccess` 探测 + `RootWorkerBootstrap`（app 侧引导）+ `RootWorkerSupervisor`（worker 侧唯一子进程启动点））；静态扫描只能算护栏，边界保证来自 gateway 收口本身。

### 4. 可观测性

两侧发结构化**无正文**审计事件：任务键、`workerTaskId`/`generation`/`workerInstanceId`、操作类、已验证 UID/user/签名指纹、时间戳、终态、原因码。worker 侧 logcat 标签 + 有界内存环，经 `fetchAuditRing` 操作取回（只返回调用方自己的、有界的事件尾部——仅关联 ID/操作类/时间/终态/原因码，**无键枚举能力**，故不构成 `TASK_LIST` 式查询面；若未来需要键枚举，重新走设计），用于重连后诊断任务未执行的原因；相关 ID 上任务详情页。健康 DTO 定字段：checked-at、后端、App/worker 协议版本、`workerInstanceId`、上次状态迁移时间、下一步提示 + 短期保留的历史。原因码统一命名空间（前缀约定：连接/引导类 `ROOT_WORKER_*`；任务与注册表类 `TASK_*`（`TASK_EVICTED`/`TASK_RESULT_EXPIRED`/`TASK_NOT_FOUND`/`TASK_STALE_GENERATION`/`TASK_CANCEL_UNCONFIRMED`/`TASK_REJECTED_CAPACITY`）；协议与身份校验类 `WORKER_*`（`WORKER_CALLER_UID_MISMATCH` 等）；`ROOT_ACCESS_LOST` 为独立语义码；`SELF_SUPERSEDED` 是 `RootWorkerStatus` 状态而非原因码，其原因字段取 `ROOT_WORKER_SELF_SUPERSEDED`）+ 映射表（码、含义、检测点、受众[用户/日志/审计]、用户文案、下一步动作、可否重试），引导失败分阶段细分（`ROOT_WORKER_BOOTSTRAP_FAILED` ≠ `ROOT_WORKER_UNAVAILABLE` ≠ `ROOT_WORKER_PROTOCOL_MISMATCH` ≠ `ROOT_WORKER_HANDOFF_FAILED`），每阶段带耗时。

### 5. 阶段 1 收尾与阶段 2 结构（概要，逐文件见实施计划）

**残留扫描规格**：词边界/标识符感知模式（`eta[A-Z_]`、`_eta`、`Eta[A-Z]`、`overlay_result_open_eta` 等），豁免清单显式入库（LICENSE、`THIRD_PARTY_NOTICES.md`、上游署名"蛮吉 (Mangi-11)"、`docs/WHY_ETA.md` 历史文档）；输出三段式（真残留/豁免/误报）而非零命中门槛。**门槛 = 真残留清零（无论是否在已知清单内），豁免清单是唯一例外**；已知真残留清单（`etaUiInForeground`、`etaVoiceSurfaceDismissal`、`overlay_result_open_eta` 及其调用点与测试命名）是必清项。

**阶段 2**：底部五栏 + 四个顶层页（工作台/工具/安全/我的）+ 统一 `TaskDetail(sourceType, sourceTaskId)`/报告路由（吸收 `ScheduledTaskDetail`：现有定时任务详情路由，映射进统一详情页）+ `DeviceTaskProjection`（只存键，历史来自既有持久化结果）+ 深蓝玻璃主题 token（配对比度检查与不透明回退）。安全页复用 `PermissionHealthStore`（现有权限/Root 事实存储）事实，不造第二份状态源。**清单归属**：本文 Detailed Implementation Plan 是阶段 1–3 的逐文件清单（含 WP1/WP5）；`docs/superpowers/plans/2026-12-04-root-worker.md` 只承载 root-worker 专项的执行步骤，其 File Map 以本设计为准修订，不重复扩张范围。

**任务数据流（唯一分工，禁止第二份状态源）**：`RuntimeRunRegistry`/`AgentRunCheckpointStore` 继续持有 runtime 任务与其崩溃恢复（不动）；终端/安装 supervisor 各自持有其结果持久化（不动）；**提交台账只记 root worker 任务的键与对账元数据**（不含正文、不复制结果）；`DeviceTaskProjection` 为只读汇聚层。

### 6. 版本与数据基线

versionCode 单调不回退（不低于 `app/build.gradle.kts` 现值 2026112501）；versionName 序列起点待 Q1 确认后写入构建文件与文档（口径一致；Q1 未决时该项阻塞，versionName 不变更）；`xiaole.db` v31 与 `xiaole-backup` 格式冻结为 v1 基线，改名前的 `ai.xiaole.app` 构建声明为未经支持的旧测试构建（全新安装基线，不做迁移承诺）；验收含"从 v1 基线升级测试"。

## Alternatives Considered

### Alternative A: 保留"socket/继承 FD 交换 Binder"原文，实现时绕过

* **Pros**: 不动已批准文本，零文档成本。
* **Cons**: 该路径在内核语义上不可实现（binder handle 只在 Binder 事务内翻译；SCM_RIGHTS 只传 FD）；实现只能造假象或留旁路。
* **Reason for Rejection**: Rejected by author: 不可实现的条款留在"已批准"文档里，会持续误导实现者与后续评审；绕过等于把矛盾固化进代码。

### Alternative B: 自研 Binder 会合点（复刻 libsu 的广播 + ServiceManager 组合）

* **Pros**: 不依赖第三方构件；机制完全自控。
* **Cons**: 与 libsu 等价但自担 Android 14–17 隐藏 API 兼容面；失去上游 OEM 兼容修复（LG 资源 hack、`addService` 双签名回退）；代码量与审计面大增。
* **Reason for Rejection**: Rejected by author: 同等效果下自研无增益，且把兼容风险从"升级库"变成"自己维护库"。

### Alternative C: 在 ServiceManager 直接注册 `IRootWorker`

* **Pros**: 实现直白，客户端取用简单。
* **Cons**: 服务名可查的暴露面与所选方案同类（`libsu-<pkg>` 同样可查，认证都由每调用身份复核承担）；真正差异在放弃现成 daemon 生命周期管理（存活、跨重启复用、更新/卸载终止），并自担隐藏 API 兼容面、失去上游 OEM 兼容修复。
* **Reason for Rejection**: Rejected by author: 功能更少、维护面更大，而暴露面没有改善；所选方案的注册暴露面由每调用身份复核收敛（见信任链环 2 职责说明）。

### Alternative D: 放弃 Binder，改 Unix socket 协议（SO_PEERCRED + 握手 secret + SCM_RIGHTS 传流）

* **Pros**: 不碰隐藏 API；身份用内核 socket 凭证；大结果 FD 传递天然可行。
* **Cons**: 需重写设计中 DeathRecipient、断连语义、任务所有权与重连整套机制；daemon 生命周期管理要全部自研；改动面大于修复本身。
* **Reason for Rejection**: Rejected by author: 修一个矛盾换来一次重设计，风险敞口反而更大；libsu 已满足全部生命周期要求。

### Alternative E: 保留首调用 nonce 作为互认证

* **Pros**: 在 secret 被删除后保留一个协议级互证字段；未来若通道变弱有现成字段可用。
* **Cons**: 该 nonce 只能经同一 Binder 通道交换，不增加内核身份之外的防御（handle 不可伪造、广播交付 root-only、注册 root-only）；为不存在的威胁增加协议状态与失败模式。
* **Reason for Rejection**: Rejected by author: 不增加无威胁可防的协议状态；改为文档化信任链，若未来引入导出通道再重新引入真互认证。

### Alternative F: worker 侧 `TASK_LIST` 枚举操作用于重连恢复

* **Pros**: App 重启后无需任何本地记录即可发现孤儿任务；对账最完整。
* **Cons**: 新增 worker 侧查询面（必须严格按身份限定并有界），核心风险是可枚举活动任务键；协议多一个操作族。
* **Reason for Rejection**: Rejected by author: 采 App 侧提交台账（只存键）已覆盖"重挂/取消/分类"语义，无新增 worker 侧查询面。判据：可接受的查询操作（如 `fetchAuditRing`）只返回固定尾部事件、不能枚举任务键；`TASK_LIST` 恰好提供键枚举，故留作后续对账兜底选项，启用前重新走设计。

### Alternative G: 垂直切片——虚拟显示与 PhoneAppTools 本轮"明确下线入口"

* **Pros**: 本轮范围最小；用设计自己留的"下线入口"分支，风险面最小。
* **Cons**: 阶段 3 不按主分支完成；两能力首发缺席。
* **Reason for Rejection**: Rejected by author: 作者决定（2026-12-04，记录于 `goldfish_review_report.md`）首发按设计主分支全量迁入 worker 操作码，不留旁路；故障影响范围风险以"薄监督者 + 子进程入口"形态缓解。

### Alternative H: 收紧内联结果上限（继续用结果 DTO 内联输出）

* **Pros**: 实现最简单；无 spool 文件生命周期。
* **Cons**: 违反上位设计 `:106`"大结果不内联"；Binder 共享缓冲上限下批量任务会撑爆事务；长终端输出无处安放。
* **Reason for Rejection**: Rejected by author: 采 FD/spool + 小内联尾，内存与 Binder 缓冲不随输出增长。

## Non-Functional Requirements

（本节为本修正案**新增或收紧**的非功能决策，条目括注来源章节。）

* **Security & Privacy**（Technical Plan §1）：文档化信任链（内核 Binder 身份承担认证、root-only 注册/交付收敛暴露面、worker 侧签名钉扎）替代共享秘密，不增加无威胁可防的协议状态；每调用身份复核覆盖全部操作；fail-closed 无 App-UID 降级；日志、台账、审计事件均不含命令正文/密钥/用户数据；spool 文件（root 0600，应用私有目录，总量上限）**交付即删，TTL 仅兜未交付文件**；libsu 构件 SHA-256 钉扎；无导出组件。
* **Performance & Latency**（Technical Plan §2）：注册表有界（准入上限 + 非终态不淘汰 + 终态 sidecar）且只存元数据；结果经 spool/FD 传输，内联尾有明确上限、远低于 Binder 事务上限；daemon 空闲自退（无活动任务且 sidecar 已落盘 + 宽限期），健康轮询不得保活 daemon；三层时限（调用超时/任务 deadline/会话寿命）分离，默认值在实施中钉定并测试。
* **Rollout & Rollback**（Technical Plan §1、§6）：引导失败按阶段细分原因码并给修复入口；`SELF_SUPERSEDED` 有界重试恢复 + 接管不变式；阶段 3 出口 = 代码完成 + 自动化绿 + 架构测试就位，真机项（含 P0 冒烟）为发布门槛（未验证项如实登记）；`xiaole.db` v31 / `xiaole-backup` 冻结为 v1 基线，升级测试从 v1 起；versionCode 单调不回退。

## Detailed Implementation Plan

实施顺序：WP0 文档修正 → WP1 阶段 1 收尾 → WP2 中断项与协议加固 → WP3 worker 本体与网关 → WP4 调用点迁移（条目 37 为最后一步）→ WP5 阶段 2 → WP6 验证。WP0 未完成前不动代码。本清单是阶段 1–3 的**唯一逐文件清单**（写白名单依据）；`docs/superpowers/plans/2026-12-04-root-worker.md` 只承载 root-worker 专项执行步骤，File Map 以本清单为准修订。

### 行为常数表（实施即取值，不再临场决定）

| 常数 | 值 | 说明 |
| --- | --- | --- |
| 调用超时（per-RPC） | 10s（`TERMINAL_SESSION_INPUT/RESIZE` 5s） | 只失败该调用，不碰进程组 |
| 任务 deadline 默认 / 上限 | 10 min / 2h | 调用方可指定，默认不可超上限；到点杀进程组 ⇒ `TIMED_OUT` |
| 会话 `idleTimeout` / `maxLifetime` | 10 min / 24h | 到期 ⇒ `TIMED_OUT`（`SESSION_IDLE_TIMEOUT`/`SESSION_MAX_LIFETIME`） |
| 结果内联尾上限 | 16 KiB | 超出部分走 spool FD |
| spool 单流上限 / 总量上限 | 1 MiB（超出截断 `truncated`）/ 256 MiB | root 0600，应用私有目录 |
| 注册表活动条目上限 | 64 | 满则 `TASK_REJECTED_CAPACITY` |
| idle-exit 宽限期 | 60s | 无活动任务且 sidecar 落盘后计时 |
| `SELF_SUPERSEDED` 重试上限 | 3 次 | 防启动风暴 |
| 对账失败阈值 N / 总窗口 M | 5 次 / 30 min | 先到者触发保守终定；接管挂起期 N 暂停、M 照计 |
| 台账已终态条目保留 | 7 天或 200 条轮转 | 未分类条目不因轮转丢失（超限先保守终定再剪） |
| 墓碑 / 终态 sidecar TTL | 7 天 | 墓碑 ≥ 台账 ≥ sidecar 的保留顺序不可倒置 |

### 接口签名块（替换计划旧签名，实施照此实现）

* `RootWorkerRequest(magic, protocolVersion, appVersion, ownerUid, androidUserId, sourceType, sourceTaskId, operation, callTimeoutMs, taskDeadlineElapsedRealtimeMs?, payload)` —— `taskDeadlineElapsedRealtimeMs` 仅执行类操作携带；会话/控制调用不带。
* `RootWorkerResult(ownerUid, androidUserId, sourceType, sourceTaskId, workerInstanceId, workerTaskId, generation, state, exitCode, inlineTail: ByteArray(≤16KiB), outputFd: ParcelFileDescriptor?, outputTruncated: Boolean, reasonCode)`；终态事实同步落 sidecar。
* `RootWorkerQueryResult`：`Found(record)` / `Tombstone(code)` / `NotFound` / `Unreachable(reason)` —— `NotFound`（显式）与 `Unreachable` 严格区分，供决策表使用。
* `RootWorkerSignerResolver`：`fun interface { fun resolve(uid: Int): ResolvedPeerIdentity(androidUserId, packageName, signerSha256Set, lineageContinuous) }`；实现侧以 root 查 `GET_SIGNING_CERTIFICATES`，按 `(uid, packageName)` 缓存并随包变更/`SELF_SUPERSEDED` 刷新。
* `IRootWorker.aidl` 方法（命名互异）：`submit(requestBundle): resultBundle`、`query(sourceType, sourceTaskId): queryBundle`、`cancelTask(sourceType, sourceTaskId)`、`health(): bundle`、`fetchAuditRing(maxEvents): bundle`、`startSession(...): resultBundle`、`sessionInput(sessionTaskId, bytes)`、`sessionResize(sessionTaskId, cols, rows)`、`cancelSession(sessionTaskId)`。
* "内容摘要相等性"定义：`RootWorkerRequest/Result` 的 `equals`/`hashCode` 基于字段内容的 SHA-256 摘要而非 `ByteArray` 引用；构造期防御拷贝负责不可变性，二者分工不同。

### 原因码映射表（行集；文案/动作/可重试以此为准）

| 码 | 含义/检测点 | 用户文案要点 | 下一步动作 | 可否重试 |
| --- | --- | --- | --- | --- |
| `ROOT_WORKER_UNAVAILABLE` | worker 未装/启动失败 | Root 任务暂不可用 | 启动 worker / 检查 Root 授权 | 修复后重试 |
| `ROOT_WORKER_BOOTSTRAP_FAILED` | 引导反射/环境失败 | 引导受阻（附证据表指针） | 查证据表 / 反馈设备 | 可重试 |
| `ROOT_WORKER_HANDOFF_FAILED` | 会合广播交付失败（OEM） | 连接建立失败 | 重试绑定 / 反馈 ROM | 可重试 |
| `ROOT_WORKER_PROTOCOL_MISMATCH` | 协议不兼容 | 版本不匹配 | 更新 App 或 worker | 修复后重试 |
| `ROOT_WORKER_SELF_SUPERSEDED` | 旧实例被替换 | 正在切换（非错误） | 无需动作 | 自动 |
| `ROOT_WORKER_CIRCUITED` | 熔断 | 连续失败已暂停 | 等冷却 / 手动复位 | 冷却后 |
| `ROOT_ACCESS_LOST` | 撤权已确认 | Root 授权已撤销 | 重新授权 | 修复后重试 |
| `TASK_EVICTED` / `TASK_RESULT_EXPIRED` | 终态证据过期（墓碑） | 结果已过期无法证明 | 查看审计/接受未知 | 写否 / 幂等读是 |
| `TASK_NOT_FOUND` | 显式确认从未入册 | 提交未受理 | 重新提交（新任务） | 是 |
| `TASK_STALE_GENERATION` | 陈旧响应 | 过期响应已丢弃 | 重新查询 | 是（查询） |
| `TASK_ID_CONFLICT` | 任务键冲突 | 任务键已被占用 | 换新任务键 | 否（原任务不重放） |
| `TASK_REJECTED_CAPACITY` | 活动任务满 | 任务数已满 | 等待 / 取消旧任务 | 是 |
| `TASK_CANCEL_UNCONFIRMED` | 取消未能确认 | 结果无法确认 | 查询最终态 | 视查询结果 |
| `WORKER_*`（REQUEST_MALFORMED/MAGIC_INVALID/TASK_ID_INVALID/DEADLINE_EXPIRED/INPUT_LIMIT/APP_VERSION_INVALID/OPERATION_UNSUPPORTED/CALLER_UID_MISMATCH/CALLER_USER_MISMATCH） | 协议与身份校验 | 请求被拒绝（附码） | 按码修请求/升级 | 否（修正请求后新提交） |

### Target Files & Steps（逐文件清单与步骤）

#### WP0 文档修正（第一交付物）

1. `.egm/xiaole-ai/design_draft.md`（Modify）— 按 Technical Plan §1 废止清单**穷尽式**修订 `:98/:102/:104/:150/:200/:201/:202/:209/:215/:219`（引文锚点定位，行号仅参考）；修正阶段 3 表中 `AgentRuntimeService`/`ScheduledTaskRunner` 错误行。执行前先对照清单不变式做一遍 diff 自检（凡被矛盾的行都在清单内；发现新行先补表）。理由：单一事实源，防止实现者按不可实现的原文施工。
2. `docs/superpowers/plans/2026-12-04-root-worker.md`（Modify）— **以废止清单表为唯一执行依据**，逐条修订 Task 1–4（含 Task 5 Step 4 过渡条款）：`:17` secret 约束删除、`:19/:28` 死亡语义拆分、`:38` 中断恢复归台账、`:56` 状态模型补 `SELF_SUPERSEDED`/细分码并把 worker 状态 `INTERRUPTED` 改 `CRASHED`、`:79` deadline 拆三层、`:80` Result 输出改 spool/FD + 内联尾、`:99` 组件更名 + `buildFeatures { aidl = true }`、`:105` 验证器改解析器接口、`:129` 删 `onWorkerRestart`、`:130` Registry 只存内存、`:137` 重启语义改 App 对账、Task 5 Step 4 过渡条款改为"app 进程 su 执行保留至 WP4 全部调用点迁移完成（条目 37 为最后一步），之后移除"；接口块换成本文"接口签名块"；secret 测试替换为信任链/身份测试；File Map 与本清单对齐（补台账、spool、审计环、Manifest 无变更说明）；验收拆自动化/真机。理由：计划是执行驱动器，不能保留已删除行为的测试步骤或与本设计矛盾的条款。
3. `docs/XIAOLE_ARCHITECTURE.md`（Create）— 能力边界、信任链各环职责、libsu 边界与内部机制细目、依赖校验策略、原因码表（引用本设计映射表）、**WP3 追加 API 34–37 证据表附录**、未验证项登记。理由：设计阶段 0 要求该文档，供应链与隐藏 API 假设须落文档；证据表随 WP3 补入（条目 31 负责）。

#### WP1 阶段 1 收尾

4. `scripts/scan-brand-residuals.sh`（Create）— 词边界/标识符感知扫描（`eta[A-Z_]`、`_eta`、`Eta[A-Z]`、`overlay_result_open_eta`，散文体 `Eta` 品牌指称经豁免清单放行）；扫描范围 = 仓库文本文件，**排除 `build/`、`.git/` 与二进制**；三段式输出（真残留/豁免/误报）。理由：验收门槛必须可执行，子串扫描不可用（各轮评审一致）。
5. `scripts/brand-residuals-allowlist.txt`（Create）— 豁免清单：LICENSE、`THIRD_PARTY_NOTICES.md`、上游署名"蛮吉 (Mangi-11)"、`docs/WHY_ETA.md`，及散文指称文件 `README.md`、`README_EN.md`、`docs/TECHNICAL.md`、`docs/AGENT_RUNTIME.md`、`docs/WHY_XIAOLE_EN.md`。理由：上游归属保留是设计要求。
6. `app/src/main/kotlin/ai/xiaole/app/agent/overlay/AgentOverlayVisibilityPolicy.kt`（Modify）— `etaUiInForeground` 等标识符改名。理由：已知真残留清零。
7. `app/src/main/kotlin/ai/xiaole/app/agent/runtime/AgentRuntimeService.kt`（Modify）— `etaUiInForeground` 参数调用点同步（行号以 grep 为准）。同理由。
8. `app/src/main/kotlin/ai/xiaole/app/agent/runtime/AgentRuntimeRunExecutor.kt`（Modify）— `etaVoiceSurfaceDismissal` 改名。同理由。
9. `app/src/main/kotlin/ai/xiaole/app/agent/runtime/EntrySurfaceGuard.kt`（Modify）— 同上参数改名。同理由。
10. `app/src/main/res/values/strings.xml`、`app/src/main/res/values-b+zh+Hans/strings.xml`、`app/src/main/res/values-b+zh+Hant/strings.xml`（Modify）— `overlay_result_open_eta` 键改名为 **`overlay_result_open_app`（名称钉死）**，三语言同步。同理由。
11. `app/src/main/kotlin/ai/xiaole/app/agent/overlay/ui/AgentOverlayContent.kt`（Modify）— 引用新资源键。同理由。
12. `app/src/test/kotlin/ai/xiaole/app/agent/overlay/AgentOverlayVisibilityPolicyTest.kt`、`app/src/test/kotlin/ai/xiaole/app/agent/runtime/EntrySurfaceGuardTest.kt`、`app/src/test/kotlin/ai/xiaole/app/agent/runtime/AgentRuntimeRequestConfigResolverTest.kt`（Modify）— 测试命名与参数同步（后两文件含 `etaVoice*` 残留，必清）。同理由。
13a. `app/build.gradle.kts`（Modify）— `buildFeatures { aidl = true }`（WP3 条目 29 的前置，**不受 Q1 阻塞**）。理由：AIDL 编译在 AGP 9.5.2 默认关闭。
13b. `app/build.gradle.kts`（Modify）— versionName/versionCode 口径按 Q1 结论写定（**版本子句**待 Q1；Q1 未决期间 versionCode 单调不低于现值 2026112501、versionName 不变，其余条目不受阻）。理由：版本口径必须与文档一致。
13c. `gradle/verification-metadata.xml`（Create）— libsu `service:5.2.2` AAR 的 SHA-256 钉扎（Gradle 自动检测该文件，无需 build.gradle 改动）。理由：特权引导依赖不能裸用 JitPack。
14. `app/src/test/kotlin/ai/xiaole/app/agent/device/RootAccessPolicyTest.kt`（Modify）— 补"管理器已知但 su 不在 PATH 时按管理器 su 路径探测"的窄缺口用例（`shouldProbeRoot` 与"识别≠授权"已在树中实现并被本测试钉住，勿重做）。理由：中断项的真实剩余缺口。
15. 执行 `scripts/scan-brand-residuals.sh` 并清零真残留（无论是否在已知清单内）；`./gradlew testDebugUnitTest lintDebug assembleDebug` 全绿。理由：阶段 1 验收（版本子句未决不计入失败）。

#### WP2 中断项与协议加固

16. `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootTaskSourceTypes.kt`（Create，中立模块）— `sourceType` 闭集注册表（稳定 ID、归属子系统、取消语义、是否 root 承载），`RootWorkerContract` 消费它（本条先于 17 执行）。理由：新增子系统不触碰信任边界代码。
17. `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerContract.kt`（Modify）— 九状态边规则与终态优先级（逐格测试）；操作码级校验（per-op payload 上限/形状，先 validate 再入册）；`opClass` 唯一定义域登记（幂等读/非幂等读/写/会话）；三层时限与通道调用豁免（取值见"行为常数表"）；`WORKER_OPERATION_UNSUPPORTED`；原因码命名空间 + 映射表（引用"原因码映射表"）；消费 `RootTaskSourceTypes`；`RootWorkerRequest/Result` 按"接口签名块"改造并不可变（构造期防御拷贝 + 内容摘要相等性，定义见签名块）；`TASK_ID_CONFLICT` 最小信封构造器；`truncated` 语义与墓碑码（`TASK_EVICTED`/`TASK_RESULT_EXPIRED`）。理由：评审收敛的契约缺口全在此文件。
18. `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerTaskRegistry.kt`（Modify）— 有界注册表：准入上限 64（`TASK_REJECTED_CAPACITY`）+ **非终态不淘汰** + 终态 sidecar + 墓碑返回（显式 `TASK_NOT_FOUND` 与 null 严格区分）；删除 `onWorkerRestart` 死代码；`TASK_NOT_FOUND` 与 `TASK_STALE_GENERATION` 分码；终态优先级固化为已测不变式；会话类/控制类调用不入册；冲突响应**零执行负载**（仅调用方身份键 + 原因码，`workerTaskId` 空、`generation=0`，无 stdout/stderr/exitCode——测试断言"不含既有任务的任何执行负载"）。理由：内存注册表只存元数据，语义归属移 App 侧（见 23）。
19. `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerIdentityVerifier.kt`（Modify）— 按"接口签名块"改造为 `RootWorkerSignerResolver` 解析器接口 + `SigningInfo` lineage 轮换实现（轮换连续才接受、离场钥拒绝）；信任锚 worker 侧自查。理由：身份永不来自对端字段。
20. `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerTransport.kt`（Modify）— decode 防御拷贝；未知操作码独立稳定码；请求身份字段断言化。理由：不可变与解码诚实性。
21. `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerStatus.kt`（Modify）— 补 `lastTransitionAt`、`protocolVersion` 字段；worker 状态 `INTERRUPTED` 改 **`CRASHED`**（消除与任务态重名）；`SELF_SUPERSEDED` 状态（原因码 `ROOT_WORKER_SELF_SUPERSEDED`）与恢复转换；引导阶段细分码全名（`ROOT_WORKER_BOOTSTRAP_FAILED`/`ROOT_WORKER_HANDOFF_FAILED`/`ROOT_WORKER_PROTOCOL_MISMATCH`/`ROOT_WORKER_UNAVAILABLE`）。理由：修复入口要按码定动作。
22. `app/src/test/kotlin/ai/xiaole/app/agent/rootworker/`（Modify/Create）— `RootWorkerContractTest`（边规则逐格、三层时限、per-op 校验）、`RootWorkerTaskRegistryTest`（准入/不淘汰非终态/墓碑/冲突零执行负载/取消粘滞、`onWorkerRestart` 无可调用入口）、`RootWorkerIdentityVerifierTest`（轮换拒绝、解析器注入）、`RootWorkerTransportTest`、`RootWorkerStatusTest` 同步。理由：TDD，行为随契约钉死。
23. `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootTaskSubmissionLedger.kt`（Create）+ `app/src/main/kotlin/ai/xiaole/app/data/datastore/RootTaskLedgerDataStore.kt`（Create，复用 `SettingsDataStore` 原子整文件模式）— 台账 schema 八字段（见 §2），写序规则：`ackRecorded` 先落、`lastObservedState` 后落，单键原子更新、崩溃后以较保守记录为准；剪除规则（终态分类后剪，7 天/200 条轮转，未分类不丢）。理由：重连决策表的唯一数据源。
24. `app/src/test/kotlin/ai/xiaole/app/agent/rootworker/RootTaskSubmissionLedgerTest.kt`（Create）— 决策表逐格（墓碑/显式 NotFound/ACK 丢失/无期望实例/剪除）、崩溃恢复、写死亡 ⇒ `OUTCOME_UNKNOWN`。同理由。
25. `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt`（Modify）— `RootAccessState` 初始值修复（`AgentAppRoot.kt:183` 现为 `initialValue = RootAccessState()`）。理由：中断项（本条只修初始值，导航挂载归条目 51）。
26. `app/src/main/kotlin/ai/xiaole/app/ui/screens/dashboard/DashboardScreen.kt`（核对项）— active-task helper 可见性已在树中为 `internal`（`dashboardActiveTaskCount`/`dashboardRootCapability`），核对即毕，无改动除非回归。理由：基线重定，避免重做已完成工作。
27. `app/src/test/kotlin/ai/xiaole/app/ui/navigation/AgentNavigatorTest.kt`（Modify）— 保存栈边界用例补齐（重建后活跃栈与保存映射不同步的场景）。理由：中断项。

#### WP3 worker 本体与网关

29. `app/src/main/aidl/ai/xiaole/app/agent/rootworker/IRootWorker.aidl`（Create）— 方法集按"接口签名块"（`submit/query/cancelTask/health/fetchAuditRing/startSession/sessionInput/sessionResize/cancelSession`，命名互异），Bundle 信封入参/出参。理由：传输形态已定（typed AIDL + Bundle 信封，`buildFeatures { aidl = true }`）。
30. `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerRootService.kt`（Create）— libsu `RootService` 子类：daemon 模式、idle 退出（无活动任务且终态 sidecar 落盘 + 60s 宽限）、`SELF_SUPERSEDED` 接管不变式（拒绝新工作、排空/杀组、落盘后退出）。理由：worker 生命周期承载者。
31. `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerBootstrap.kt`（Create）— libsu 适配器：**唯一**允许触碰 libsu 内部/隐藏 API 的类；启动加固与信任链装配（含签名锚缓存/刷新）；`RootService.bind` daemon 复用即重连通道（app 侧永不直触 `ServiceManager`）；**WP3 证伪检查点产物 = 在 `docs/XIAOLE_ARCHITECTURE.md` 追加 API 34–37 证据表附录**（假设被证伪 ⇒ 停止该路径、重开 Alternative D 或钉死 libsu 版本停止升级，重新过设计评审后才继续）。理由：库边界隔离。
32. `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerClient.kt`（Create）— 客户端：execute/query/cancel/close；台账联动对账与终态分类；`DeathRecipient`/重连只查询不重放写。理由：重连与不重放语义的实现点。
33. `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerAudit.kt`（Create）— 双侧无正文审计事件 + worker 有界环形缓冲（经 `fetchAuditRing` 取回，仅事件尾部、无键枚举）。理由：可观测性缺口。
34. `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerResultSpool.kt`（Create）— 每任务 spool 文件 + 终态 sidecar + `ParcelFileDescriptor` + 内联尾 16 KiB（单流 1 MiB 截断、总量 256 MiB，root 0600）；交付即删仅指输出文件，sidecar 留 TTL 7 天；复用 `AgentRuntimeWire`/`AgentWireText` 的 FD 生命周期约定。理由：大结果不内联（设计 `:106`）。
35. `app/src/main/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerSupervisor.kt`（Create）— 薄监督者执行模型：进程组 fork、`setsid`/`setpgid` 进程组语义、deadline 杀组、子进程入口调度（VirtualDisplay/Phone mains）、`nativeLibraryDir` 定位 `libxiaole_pty.so`；**worker 侧唯一 `app_process` 启动点**（架构测试白名单成员）。理由：全量迁移的故障影响范围控制。
36. `app/src/main/kotlin/ai/xiaole/app/agent/device/RootExecutionGateway.kt`（Create）— 唯一特权入口：身份选择、fail-closed 原因码 + 修复入口、超时/回收/输出上限收口。理由：设计核心不变式。
37. `app/src/main/kotlin/ai/xiaole/app/agent/device/BoundedRootCommandExecutor.kt`（Modify）— app 进程内 `su` 启动移除，有界执行语义（超时/输出上限/进程组回收）保留为 worker 内执行路径。**执行顺序：置于 WP4 条目 41–46 全部完成之后（迁移收尾步）**——过渡期保留 app 进程 su 执行（计划 Task 5 Step 4 修订文），期间既有测试保持绿。理由：迁移表首行，但调用点未迁完前不得拆除执行路径。
38. `app/src/main/kotlin/ai/xiaole/app/agent/device/RootCommandEnvelope.kt`（核对项）— marker 改名与"只判授权不判成功"语义已在树中完成（`XIAOLE_ROOT_GRANTED_`），核对即毕，无改动除非回归。理由：基线重定，避免重做已完成工作。
39. 测试族（Create）— `LibsuInternalsSmokeTest.kt`（断言固定构件仍含预期内部类；升级护栏，只证类存在不证信任链语义——类更名导致的失败属可接受耦合代价，随 libsu 升级重审清单处理。理由：升级护栏）、`RootWorkerRootServiceTest.kt`（idle-exit、`SELF_SUPERSEDED` 接管的 JVM 可测部分）、`RootWorkerSupervisorTest.kt`（进程组/杀组语义的 JVM 可测部分）、`RootExecutionGatewayTest.kt`（身份选择、fail-closed 路由、无 App-UID 降级）、`RootWorkerResultSpoolTest.kt`（交付即删、TTL、墓碑映射、保留顺序）、`RootWorkerAuditTest.kt`（无正文保证、`fetchAuditRing` 有界无枚举）。**AndroidManifest 明示：无变更**（libsu 反射 `loadClass` 加载服务类，无需 manifest 注册，已对 5.2.2 AAR 核实）；信任链语义的 instrumentation 断言属**发布门槛**（androidTest 基建不在本轮，缺省命令记入 `docs/XIAOLE_RELEASE.md` 待跑清单）。理由：补齐测试计划缺口，验收断言有落点。
40. `app/src/test/kotlin/ai/xiaole/app/agent/rootworker/RootWorkerClientTest.kt`（Create）— 对账分类、不重放、重连查询语义。理由：TDD。

#### WP4 调用点迁移（条目 41–46 全部完成后才执行条目 37；权威清单以 grep 结果为唯一准绳并回写 root-worker 计划）

41. `app/src/main/kotlin/ai/xiaole/app/agent/terminal/ShellProcessSupervisor.kt`（Modify）— 两处 `su` 启动改经 gateway/worker 会话操作。理由：迁移表。
42. `app/src/main/kotlin/ai/xiaole/app/agent/terminal/DetachedTaskSupervisor.kt`（Modify）— `su` 启动路径改经 gateway/worker；**`sh` 启动路径为非特权，不迁移（处所以 grep 为准）**；清理语义改进程组。同理由。
43. `app/src/main/kotlin/ai/xiaole/app/agent/terminal/RootShellTerminalController.kt`、`UserTerminalController.kt`、`ConsoleSessionController.kt`（Modify）— Root 会话经 worker，显式用户输入与内部命令分操作码。同理由 + 设计"不同操作码"要求。
44. `app/src/main/kotlin/ai/xiaole/app/agent/phone/PhoneCommandMain.kt`、`PhoneAppTools.kt`（Modify）— 迁为 worker 子进程入口（对应操作码），删除独立启动入口。理由：作者决定全量迁移。
45. `app/src/main/kotlin/ai/xiaole/app/agent/virtualdisplay/VirtualDisplayCommandMain.kt`、`VirtualDisplayController.kt`（六处构造点）、`VirtualDisplaySessionResources.kt`（Modify）— 迁为 worker 子进程入口，Android 16/17 workaround 保留。`RootShellDeviceController.kt` 无直接启动点（经 `VirtualDisplayController` 传递覆盖），grep 清单以此闭合，不另设条目。同理由。
46. `app/src/main/kotlin/ai/xiaole/app/agent/terminal/linux/AlpineEnvironmentInstaller.kt`、`DebianEnvironmentInstaller.kt`、`LinuxApkAnalysisInstaller.kt`、`LinuxPackageProfiles.kt`、`PinnedLinuxToolInstaller.kt`（Modify）— Root 安装操作经 gateway（`InstallerShellRunner` 定义于 `AlpineEnvironmentInstaller.kt`，一并收口）。理由：迁移表。
47. 注入持有者族（Modify，全路径）：`agent/tool/AgentLocalTools.kt`、`agent/device/AgentFileReferenceGateway.kt`、`agent/tool/chat/AgentImageTools.kt`、`agent/tool/device/AgentStructuredDeviceTools.kt`、`agent/context/DmpQueryTransport.kt`、`agent/tool/chat/ChatImageSearchTools.kt`、`agent/tool/personal/AgentColorOsMemoryTools.kt`、`agent/tool/personal/AgentPrivateDatabaseTools.kt`、`agent/tool/device/DeviceStateMutations.kt`、`agent/tool/device/DisplaySoundControls.kt`、`agent/tool/device/LogcatQuery.kt`、`agent/tool/device/SystemStateControls.kt`、`ui/app/AgentAppRoot.kt`、`agent/device/RootAccess.kt` — 改调 `RootExecutionGateway`，**唯一例外：`RootAccess` 的授权探测路径保留直接探测（白名单成员），其任务执行路径照迁**；分工：本条只改调用点，行为修复归条目 25。理由：唯一入口。
48. `app/src/test/kotlin/ai/xiaole/app/arch/PrivilegedLaunchGuardTest.kt`（Create）— 架构扫描（`su`/`app_process` 启动仅限白名单：`RootAccess` 探测 + `RootWorkerBootstrap` + `RootWorkerSupervisor`；探测例外与条目 47 一致）。理由：完成定义的退出判据。
49. 调用方测试（Create，命名路径）：`app/src/test/kotlin/ai/xiaole/app/agent/terminal/ShellProcessSupervisorTest.kt`、`app/src/test/kotlin/ai/xiaole/app/agent/terminal/DetachedTaskSupervisorTest.kt`、`app/src/test/kotlin/ai/xiaole/app/agent/device/RootExecutionGatewayCallerTest.kt` — Root 成功/worker 不可用 fail-closed/撤权三态。理由：迁移不改变调用方可见契约，以测试钉住。

#### WP5 阶段 2 导航与页面

50. `app/src/main/kotlin/ai/xiaole/app/ui/navigation/AppRoute.kt`（Modify）— `TaskDetail(sourceType, sourceTaskId)` + 报告路由 `TaskReport(sourceType, sourceTaskId)`（路由类名钉死）；`ScheduledTaskDetail`（`AppRoute.kt:52`）映射进统一详情；`ui/screens/scheduled/ScheduledTaskDetailScreen.kt` **改名迁移**为 `ui/screens/taskdetail/TaskDetailScreen.kt`，其三个调用点（`ui/app/AgentAppRoot.kt`、`ui/app/AgentAppShell.kt`、`ui/screens/scheduled/ScheduledTasksScreen.kt`）改指新路由。理由：统一投影规则延伸到路由，不并存两套详情页。
51. `app/src/main/kotlin/ai/xiaole/app/ui/navigation/AgentNavigator.kt`（Modify）— 五栏返回栈保存/恢复、深链落位、`snapshotFlow` 同步保存映射。理由：中断项 + 设计验收。
52. `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppShell.kt`（Modify/核对）— 底部五栏壳已在树中（`TopLevelNavigationBar`），本条核对并补齐：聊天顶栏/侧栏限定聊天路由、宽屏等价布局、深链落位。理由：基线重定，不重做已完成工作。
53. `app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppRoot.kt`（Modify）— 初始路由仪表盘、五页挂载收口（与条目 25 分工：本条只改导航挂载，初始值归 25）。同理由。
54. `app/src/main/kotlin/ai/xiaole/app/ui/screens/workbench/WorkbenchScreen.kt`、`WorkbenchViewModel.kt`、`WorkbenchUiState.kt`（Create）— 活动/历史任务、详情、身份、进度、停止、报告入口。同理由。
55. `app/src/main/kotlin/ai/xiaole/app/ui/screens/catalog/ToolCatalogScreen.kt`、`ToolCatalogViewModel.kt`、`ToolCatalogUiState.kt`（Create）— 组件目录（阶段 4 前为能力/下载现状投影，单一状态源）；**改造自 `ui/screens/tools/AgentToolsScreen.kt` + `ui/screens/tools/ToolCard.kt`（改名迁移，保留 `toolsState`/`AgentToolsAction` 线路；两旧文件随迁更名，不与新页并存）**。同理由。
56. `app/src/main/kotlin/ai/xiaole/app/ui/screens/security/SecurityScreen.kt`、`SecurityViewModel.kt`、`SecurityUiState.kt`（Create）— 权限/Root/授权目标事实（复用 `PermissionHealthStore`，单一状态源），无"整机安全"评分；`ui/screens/permissions/PermissionHealthScreen.kt` **保留为下钻页**。同理由。
57. `app/src/main/kotlin/ai/xiaole/app/ui/screens/profile/ProfileScreen.kt`、`ProfileViewModel.kt`、`ProfileUiState.kt`（Create）— Provider/密钥/外观/备份/版本/更新；`ui/screens/dashboard/CapabilityHubScreen.kt` 的动作列表吸收进 Workbench/Security/Profile 三页后**删除该文件**（挂载点随条目 53 清理）。同理由。
58. `app/src/main/kotlin/ai/xiaole/app/ui/state/DeviceTaskProjection.kt`（Create）— 只读统一任务投影（只存 `(sourceType, sourceTaskId)`，历史来自既有持久化结果；身份部分由查询隐式解析，投影不复制身份）。理由：设计 + 不变式。
59. `app/src/main/kotlin/ai/xiaole/app/ui/state/DeviceCapabilitiesUi.kt`（Modify）— 接 worker 状态/台账/安装状态（单一状态源原则）。理由：不建第二份状态。
60. `app/src/main/kotlin/ai/xiaole/app/ui/theme/XiaoleTheme.kt`（Create）+ `ui/components/GlassBackdrop.kt`、`ui/components/TopBarBackdrop.kt`、`ui/components/ScaffoldPage.kt`、`ui/components/StatusColors.kt`、`ui/components/AdaptiveTopAppBar.kt`（Modify）— 深蓝/玻璃 token、对比度检查；**玻璃回退 = 同一开关两档（关闭模糊、关闭半透明），全文统一称"玻璃回退"**。理由：主题验收，文件精确到白名单粒度。
61. Robolectric/Compose 测试（Create/Modify，命名路径）：`ui/screens/workbench/WorkbenchScreenTest.kt`、`ui/screens/catalog/ToolCatalogScreenTest.kt`、`ui/screens/security/SecurityScreenTest.kt`、`ui/screens/profile/ProfileScreenTest.kt`（Create）、`ui/state/ToolCatalogUiTest.kt`（Modify，同步）— 五栏切换/返回/深链/空态/错误态/字体放大/宽屏/**横竖屏**/玻璃回退。理由：阶段 2 验收。

#### WP6 验证与发布门槛

62. `docs/XIAOLE_RELEASE.md`（Create）— 发布门槛清单：P0 冒烟命令（启动 worker、一次 FIXED_COMMAND、一次错误 UID 拒绝）、HyperOS 广播交付行、`SELF_SUPERSEDED`/更新终止行、**androidTest 基建缺省命令**（信任链语义 instrumentation 断言待跑项）、未验证项登记（含 plan Task 3 Step 4、Task 8 及其待跑命令）。理由：验收诚实。
63. 全量自动化（执行）+ `scripts/check-manifest.sh`（Create，Manifest/导出组件检查落地为可执行检查）+ `app/src/test/kotlin/ai/xiaole/app/data/db/XiaoleDatabaseUpgradeTest.kt`（Create，`xiaole.db` v31 / `xiaole-backup` v1 基线升级断言，NFR"升级测试从 v1 起"的落点）— `./gradlew testDebugUnitTest lintDebug assembleDebug`；`scripts/scan-brand-residuals.sh`；`PrivilegedLaunchGuardTest`；`check-manifest.sh`。理由：阶段 3 出口定义。

### Verification Plan

* **Compilation/Build**: `./gradlew testDebugUnitTest lintDebug assembleDebug` 全绿（发布前 `testReleaseUnitTest lintRelease assembleRelease`）。
* **Unit Tests**: 九状态边规则与终态优先级逐格（含取消粘滞、deadline 竞态）；重连决策表逐格（墓碑/显式 `TASK_NOT_FOUND`/ACK 丢失/无期望实例/剪除）；三层时限与通道豁免；**冲突响应零执行负载**（不含既有任务的任何 stdout/stderr/exitCode）；注册表准入/不淘汰非终态/墓碑；台账崩溃恢复与写序（`ackRecorded` 先于 `lastObservedState`）；身份轮换拒绝与 UID 派生；解码防御拷贝；gateway 路由与 fail-closed（`RootExecutionGatewayTest`）；spool 生命周期（`RootWorkerResultSpoolTest`）；审计无正文与有界环（`RootWorkerAuditTest`）；idle-exit 与接管（`RootWorkerRootServiceTest`）；进程组/杀组（`RootWorkerSupervisorTest`）；v1 基线升级（`XiaoleDatabaseUpgradeTest`）；`LibsuInternalsSmokeTest`。
* **Static Analysis & Linting**: `PrivilegedLaunchGuardTest`（su/app_process 白名单）；`scripts/check-manifest.sh`；残留扫描三段式输出**真残留归零**；lintDebug。
* **Test Coverage Requirement**: 覆盖面口径 = 契约边规则全格、决策表全格、gateway 每个 fail-closed 码、台账每条写序规则、spool 每条生命周期规则；不设整体百分比（沿用项目现状）。
* **E2E/Integration（发布门槛，本轮不执行）**: P0 冒烟三件套、错误 UID/签名拒绝、worker 崩溃/重连/撤权、Android 17 + BakaSU 组合——命令与步骤写入 `docs/XIAOLE_RELEASE.md`，状态记"未验证"直至实测。

<!-- Provenance: Indicates initial structural drafting via EGM. -->

*Drafted with EGM*

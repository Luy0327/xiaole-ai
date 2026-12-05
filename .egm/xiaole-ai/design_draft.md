# 小乐 AI 首发版

* **Author:** Luy0327
* **Status:** Approved
* **Date:** 2026-12-04
* **修订记录:** 2026-12-04 设计修正案（`.egm/stage1-3/design_draft.md`，已批准）修订本文 `:98/:102/:104/:150/:200/:201/:202/:209/:215/:219` 各段（Root worker 引导机制、任务键与状态机、撤权与原因码映射、迁移表与验收拆分）；完整 delta 见修正案"废止清单"。

## Overview

小乐 AI 是基于 Eta 的独立首发 Android 应用，发布到 https://github.com/Luy0327/xiaole-ai。目标用户是极客、个人用户、团队和 AI 玩家。应用将聊天、Linux 开发、Root 执行、设备自检与授权安全分析组织为设备工作台；APK 保持精简，大型环境和分析组件由用户按需下载。

## The Problem

当前项目已有 Agent Runtime、工具编排、Android/PRoot/chroot 终端、Root Shell、权限状态、校验下载器与 APK 分析安装器，但主要入口围绕聊天和设置。小乐 AI 需要把已有能力组织为可观察的设备任务产品，并补充独立 Root worker 与工具分发的明确边界。设备架构、Android 版本、Root 管理器或单次自检都不能证明全部系统接口可用。

## Goals

* 用户可见品牌、应用图标、发布产物和项目链接统一为小乐 AI；首发作为独立应用，不承诺覆盖升级 Eta。
* 首页是设备状态仪表盘，提供聊天、终端、设备自检、能力状态和活动任务入口。
* UI 采用深蓝背景、半透明蓝灰卡片、青蓝高光的紧凑玻璃风格；底部五栏为仪表盘、工作台、工具、安全、我的。
* 复用现有聊天、运行时、终端、权限与安装能力；仪表盘投影真实状态，不新建重复的权限或安装数据源。
* 用户通过 Root 管理器授权后，已启用的终端、文件与 Agent 工具默认优先使用 Root 身份，不增加应用内逐次确认；每次任务显示实际身份并提供停止入口。
* 提供可取消、可校验、可恢复的 Linux 环境与分析组件下载，明确来源、版本、兼容性、体积与失败原因。
* 首批逆向与安全分析工作流用于用户明确配置的自有/获授权目标或隔离靶场，具有任务状态、停止入口和报告位置。

## Non-Goals

* 不实现或宣传 ASI，不将“完全控制手机”作为未经验证的产品承诺。
* 不替换 ROM，不要求预装系统应用，不承诺普通 Root APK 获得系统签名、内核或 HAL 权限。
* 不承诺所有 Root 手机的 Binder、驱动、HAL、Zygote 或虚拟化能力相同。
* 首版不自行开发内核驱动，不提供未经授权目标的扫描或攻击工具。
* 不自动导入 Eta 私有数据、密钥、Root 授权或系统角色。

## Open Questions

* applicationId 已确定为 `ai.xiaole.app`，namespace 与源码包路径采用同一标识；首发独立，不覆盖升级 Eta。
* Release 签名密钥采用本地安全保管，通过环境变量注入构建；仓库不提交私钥。签名公钥、构建说明与 Release 校验和可公开，首个 Release 的创建/发布负责人为 Luy0327。
* 默认组件源的实际发布地址、签名清单密钥保管和构建来源证明；首发测试可使用本地签名测试源，但不能把测试源当正式发布源。
* Release APK 的体积预算以当前已构建 Release 为基线，在实施前记录基线并审核增量；Android 17 + BakaSU 真机与其他 Root 管理器的测试设备由谁提供。

## Critical User Journeys (CUJs)

### CUJ 1: 首次自检与组件准备

* **Given**: 用户安装小乐 AI，设备为 ARM64；Root、权限、网络和存储状态以检测为准。
* **When**: 用户从仪表盘运行自检并选择需要的组件。
* **Then**: 页面显示每项能力的依据、结果和下一步；下载前展示来源、版本与体积，失败不破坏基础聊天或已有组件。

### CUJ 2: Root 优先的设备任务

* **Given**: 用户已在 Root 管理器向小乐 AI 授权，相关能力检测可用。
* **When**: 用户通过聊天、工作台或终端执行任务。
* **Then**: 任务显示 Root 身份；执行前重新检查身份与能力，失败不静默降级；断连、撤权和执行错误给出明确结果。

### CUJ 3: 授权 APK 分析

* **Given**: 用户选择自己拥有或获准分析的 APK、授权目标与工作目录，所需组件已固定版本并通过校验。
* **When**: 用户从工作台或聊天启动静态分析。
* **Then**: 应用在指定 Linux 工作区执行任务，展示任务来源键、进度、实际身份、停止入口与报告位置；不自动执行被分析文件，缺少目标或组件时拒绝启动。

## Technical Plan (Architecture)

### 应用与界面壳层

保留现有 `MainActivity`、`AgentAppRoot`、`AgentAppShell`、运行时与设置存储，把主入口从聊天首页改为设备仪表盘。采用单 Activity + Compose/Miuix，不引入第二套 UI 框架。新五栏主导航只在顶层展示；子页继续沿用统一返回与页面骨架。

* **仪表盘**：设备/ABI/Android 版本、最近自检时间、对话与终端快捷入口、Root/Linux/APK 分析/网络审计状态、活动任务摘要。
* **工作台**：活动与历史任务、任务详情、身份、进度、停止入口、报告/日志入口；新建任务进入聊天。
* **工具**：环境/分析/网络/高级组件目录、搜索、分类、下载进度、版本/来源/体积/兼容状态与更新。
* **安全**：Android 权限、无障碍、IME、Root、Shizuku、VPN、通知监听与授权目标；权限组合只显示事实与风险提示，不生成“整机安全”结论。
* **我的**：模型 Provider、密钥存储入口、外观、备份、许可证、版本和更新检查。

深蓝背景、蓝灰玻璃卡片与青蓝高光是全局主题；颜色同时配文字/图标，不能只用红绿表示状态。玻璃效果提供不透明回退，低性能设备与横屏保持可读性。现有聊天、终端、Provider、权限和备份页面复用业务逻辑，只调整导航与主题。

### 能力状态与自检

扩展 `AgentToolCapabilities`、`AgentToolRequirements`、`PermissionHealthStore` 和 `DeviceCapabilitiesUi`，形成按 capability ID 查询的只读状态投影。状态至少区分：设备不支持、缺少权限/授权、组件未安装、可下载、就绪、暂不可用、未知。每次结果带检查时间、后端/版本、稳定原因码与下一步；不得把“Binder 可连接”推断为 Hook 生效，也不得把 Root 授权推断为所有系统接口可用。

自检默认只读；使用时对动态条件重新检查。仪表盘不持久化第二份状态，运行任务和安装状态由现有 Runtime/终端/安装器持有。

### 独立 Root worker 与 Binder

新增小乐 AI 独立 Root worker。应用 UI/Runtime 保持 App UID，worker 通过 Root 管理器启动并以 UID 0 执行明确授权的宿主操作；Linux/PRoot/chroot 环境与 worker 是不同执行环境。

```text
仪表盘 / 聊天 / 工作台 / 工具
             |
      现有 Agent Runtime 与任务状态
             |
   本地 Root Binder 客户端（签名与 UID 校验）
             |
      独立 Root worker（UID 0）
       |             |
   Android 系统接口   有界 Root 命令/文件操作
       |             |
   Linux 环境与安全分析组件（独立安装配置）
```

worker 提供带版本的本地 Binder 协议，不导出给其他应用。私有通道的定义为"非导出、权限收口、root-only 交付的受保护会合点"：Root 进程的启动与 Binder 交付委托给 libsu `RootService`（daemon 模式）——启动命令经 Root shell stdin 传递、使用绝对 `app_process`，argv 仅含组件名/客户端 UID/动作，启动过程无秘密经 `su`/`app_process` 的 argv 或环境、日志或磁盘。对端校验包括 Binder peer UID、精确 App UID 与 Android user ID、`PackageManager` 签名证书链和轮换历史（信任锚按 `(uid, packageName)` 由 worker 侧钉扎，轮换 lineage 连续才接受）；每个 Binder 调用重新检查 `getCallingUid` 是否仍等于预期应用（含控制类调用）。请求包含协议版本、操作类型、任务 ID、身份与有界参数。协议承载明确的任务操作，不开放任意外部 Intent/广播入口。Shell 能力仍按现有 Agent 工具开关与 Root 授权执行，调用时显示实际身份。

worker 独立于界面生命周期运行；断连标记受影响任务为未知/中断，不自动重放写操作。任务停止通过任务 ID 请求取消，终止其拥有的进程组；进程回收、超时和输出大小使用统一限制。冷启动按“检查 Root 授权 → 启动 worker → 校验协议版本 → 健康检查 → 接受任务”进行。看门狗只负责报告和受控重连，不无限重启异常 worker；连续失败进入熔断并显示恢复入口。

任务的全局键为 `(ownerUid, androidUserId, sourceType, sourceTaskId)`（身份部分派生自 `Binder.getCallingUid()`），worker 接受时另发不可预测的 `workerTaskId`、单调 `generation` 与 `workerInstanceId`（陈旧响应拒绝以 `(workerInstanceId, generation)` 对比较），防止 Runtime、终端和安装器的本地 ID 冲突及旧响应误配。worker 状态为九状态：`ACCEPTED → RUNNING → SUCCEEDED | FAILED | CANCEL_REQUESTED → CANCELLED`，另有 `TIMED_OUT`（deadline/会话寿命到点）；`INTERRUPTED` 与 `OUTCOME_UNKNOWN` 由 **App 侧对账派生**（worker 侧不产生）：失去归属且无终态记录时，注册幂等读 ⇒ `INTERRUPTED`（可重发），写/非幂等读/会话 ⇒ `OUTCOME_UNKNOWN`（不论最后观测态）；取消幂等并返回最后状态，晚到完成不得覆盖取消终态。App 断连但 worker 存活时任务仍在 worker 中运行，App 投影为 `RECONNECTING`（展示层瞬态标记），重连后按四元标识查询并对账分类；worker 进程死亡后设备重启不恢复执行，终态判定由 App 提交台账对账完成（台账只存键与对账元数据，绝不含命令正文）。任何完成 ACK 丢失、身份不匹配或状态无法确认均为 `OUTCOME_UNKNOWN`，写操作不得重放；只有协议登记为幂等的只读查询可重连重发。

Root 已授予、操作支持 Root、但 worker 不可用时，`RootExecutionGateway` 按失败类别给稳定原因码与对应修复入口（显式映射：未安装/启动失败 ⇒ `ROOT_WORKER_UNAVAILABLE`；引导反射/环境失败 ⇒ `ROOT_WORKER_BOOTSTRAP_FAILED`；会合交付失败 ⇒ `ROOT_WORKER_HANDOFF_FAILED`；协议不兼容 ⇒ `ROOT_WORKER_PROTOCOL_MISMATCH`；熔断 ⇒ 独立熔断码），不再一码兜底；绝不静默改走 App UID。只有用户事先明确选择 App UID 的非 Root 任务才走 App UID。Root 在任务中撤销时**请求终止并如实上报**：App 探测到撤权后发取消，worker 尽力终止其进程组、无法确认时报 `TASK_CANCEL_UNCONFIRMED` 由 App 分类（写 ⇒ `OUTCOME_UNKNOWN`），`ROOT_ACCESS_LOST` 仅在 App 已确认撤权时标注；不承诺自动终止，禁止降级继续。

Binder 大结果不内联，沿用现有文件描述符/流式数据方式。worker 与应用各自记录不含命令正文、密钥和原始用户数据的任务关联 ID、操作类别、身份、时间和结果。

### 组件目录与安装

新增“组件目录”作为现有 Linux 安装器和 `VerifiedArtifactDownloader` 的上层呈现，不重复实现下载与解包。默认组件源为小乐 AI 发布源；用户可以添加自选源。默认源清单用与下载主机分离的签名密钥签名，应用内置公钥。外部源需要用户明确信任来源与其签名/校验信息，未通过校验不得执行。

每个组件定义稳定 ID、版本、用途、下载与安装体积、支持 ABI/Android/Root 后端、最低/最高应用版本、依赖、来源、摘要和许可证。目录内所有可安装内容都必须解析到签名清单内的固定版本制品，包括 Linux 包依赖；不允许把 `apk`/`apt` 实时镜像安装当作目录组件。环境内部的非目录系统包由环境自身维护，只能显示“环境内部/未签名镜像”状态，不参与目录的已就绪判断。组件按环境、APK 分析、网络审计、实验性适配分组；首批接入 Alpine/Debian 固定版本环境束、基础工具束与 APK 分析束，Frida 等动态分析作为明确版本的可选组件。KernelDriver/ioctl、HAL 或 Zygote 适配只提供设备检测与说明入口，不发布通用可用承诺。

安装为不可变版本目录加事务日志：`INTENT → STAGED → PRE_ACTIVATION_CHECK → ACTIVATING → ACTIVE_HEALTH_CHECK → COMMITTED → CLEANUP`。预检通过后原子切换版本目录/symlink/marker，再做激活后健康检查；失败自动回切到上一 `ACTIVE` 版本。上一版本在用户明确删除前保留并计入体积提示，回滚只切换到本地保留版本，不从网络重下旧版本。崩溃后启动先按日志把 `STAGING`/`ACTIVATING` 清理或完成，不保留未校验内容。Linux rootfs、工具束和分析束分别有版本目录，不在当前活动环境内原地 `rm -rf` 后覆盖；用户 Shell 内自行执行的包管理操作标记环境为“用户修改/目录状态未知”，不据此报告目录组件就绪。

下载采用暂存目录、大小与摘要校验、签名验证、原子启用、失败清理与重试；显示可用空间和网络要求。已有组件在新版本校验通过前保持可用；可取消、删除与回滚。外部源更新不自动扩大权限或更换 Root 后端。

清单格式使用确定性 canonical JSON（JCS/RFC 8785）作为签名字节，Ed25519 + `keyId`，解析器拒绝重复键、未知必需字段和超限清单（首发上限 1 MiB）。默认源采用“内置根公钥 + 离线根签发/轮换的操作公钥”链；操作密钥轮换和吊销由根签名或应用更新承载，不依赖被轮换密钥自签。自选源更换公钥时旧源立即停用，需用户重新显式信任。清单带单调 `sequence`；客户端按源持久化已见最高值，自动更新只接受更高序列。过期时间仅在可信时间下用于更新提示，设备时钟不可信时不因过期自动降级已有组件。制品 URL 仅允许 HTTPS（环回测试源除外），重定向保持 HTTPS 且最终响应仍过大小/摘要校验。取消、断网或失败即删除未校验暂存文件；首发恢复定义为整文件重试，不做字节区间续传。

### 模型、网络与数据流

沿用现有 BYOK Provider、Android Keystore 加密凭据、聊天与 Runtime 协议。默认模型流量直接发往用户选择的 Provider，不新增小乐 AI 云端中转。局域网、VPN、DNS/PCAP、MITM 与网络分流按独立能力和授权目标配置，未实现前显示不可用，不能将 MITM 标为默认开启。

敏感数据按现有规则在当前回合使用、持久化时脱敏；日志不记录原始命令、工具参数、密钥、文件正文或完整路径。网络分析结果和分析报告落在用户选择的工作区，删除任务不隐式删除用户文件；显式删除操作列明范围。端侧离线模型作为后续 Provider 后端，不与首发的云端 Provider 混为同一能力承诺。

### 发布身份与兼容

小乐 AI 使用独立 applicationId、应用名称、图标、输出 APK 文件名和 `xiaole-ai` Release 链。内部源码包名、类名、Manifest 自定义权限、Provider authority、Xposed 元数据、资源名、持久化键、数据库/备份标识、原生库名与协议标识一并迁移为小乐 AI 命名。这是独立首发，不提供 Eta 数据或包内升级迁移，但必须为小乐 AI 后续版本保留稳定的数据库版本、备份格式与升级测试。上游版权和许可证归属继续保留，不将法律归属说明误当产品品牌残留。现有 Android 14+ ARM64 保留，Magisk/KernelSU/APatch/BakaSU 通过运行时能力适配；Android 17 + BakaSU 是重点实测组合。旧 Eta 数据不自动迁移，Root 授权、密钥、系统角色需用户重新授予。

## Alternatives Considered

### 保留聊天首页，仅增加状态入口

复用成本最低，但设备状态仍从属于聊天，不能满足设备工作台定位。拒绝；选择独立仪表盘首页，聊天保留为完整子功能。

### 重写 Agent Runtime、终端与安装器

可获得全新的领域模型，但会重复实现会话、权限、取消、下载校验与恢复，首发回归面过大。拒绝；选择现有实现之上的状态投影与导航重组。

### 扩展现有 Root 执行器代替独立 worker

改动较小，但无法独立管理 Root 进程生命周期、协议升级和断连后的任务归属。拒绝；选择独立 worker。`BoundedRootCommandExecutor` 的进程有界执行与输出限制可以迁移/复用，不另写一套无约束 Shell。

### 由 Root 管理器直接提供所有任务接口

减少小乐 AI 组件，但不同管理器接口与 SELinux 策略不统一，无法提供一致的任务状态、停止和版本协商。拒绝；管理器只负责授权和启动能力，任务协议归小乐 AI。

### 把 Root worker 做成导出的 Android Service

接入直观，但会增加其他应用绑定、权限和 Root 身份误用的风险。拒绝；Root 进程经非导出、权限收口、root-only 交付的受保护会合点获得私有 Binder，不声明公开 Service、公开 Intent action 或公开广播入口。（否决理由已按 2026-12-04 设计修正案修订："私有通道"的定义更新为受保护会合点，注册名可被猜中查询的暴露面由每调用身份复核收敛。）

### 仅使用 GitHub Releases 与同源 SHA-256

实现快，但下载主机与摘要同时被修改时无法提供独立信任根。拒绝作为默认源方案；默认源采用独立签名清单，下载文件再由清单中的摘要与大小约束。用户自选源是显式扩展信任，不削弱默认源验证。

### 将全部环境与安全工具打进 APK

离线使用方便，但包体、更新频率与攻击面都会增加。拒绝；APK 只含基础运行与 worker 启动所需代码，大型 rootfs、逆向和网络工具按需安装。

### 仅适配 Android 17 + BakaSU

验证矩阵最小，但会破坏现有 Android 14–16 和其他 Root 管理器用户的基础能力。拒绝；保留运行时多后端检测，并把未实测组合标为未知而非成功。

## Detailed Implementation Plan

### 阶段 0：建立基线与测试约束

* 记录当前 Release APK 大小、构建命令、单元测试与真机基线；不在未构建时虚构 APK 体积。
* 在 `app/src/test` 与后续 `app/src/androidTest` 建立身份、导航、协议、组件清单和状态投影的测试骨架。每个功能先写失败测试，再实现。
* 新增 `docs/XIAOLE_ARCHITECTURE.md` 与 `docs/XIAOLE_RELEASE.md`，记录能力边界、组件信任、签名环境和升级流程；保留 `docs/AGENT_RUNTIME.md`、`docs/ROOTLESS_SUPPORT.md` 中有效的底层约束并更新命名。

### 阶段 1：独立身份与全量内部改名

* `settings.gradle.kts`：根项目名改为小乐 AI 对应工程名。
* `app/build.gradle.kts`：修改 `namespace`、`applicationId`、签名环境变量、Gradle 属性、APK 输出名与 `libeta_pty.so` 引用；versionCode/versionName 进入小乐 AI 独立序列。applicationId 精确值批准后再写入。
* `app/src/main/kotlin/io/github/mangi/eta/**`：迁移目录与 package/import；`EtaApp`、Eta 前缀服务/Provider 等类型统一改名。`app/src/test/kotlin/**`、测试 fixture 与序列化样例同步迁移。
* `app/src/main/AndroidManifest.xml`：更新 Application/Activity/Service 类名、签名级自定义权限、accessibility health authority、主题与文件路径资源；`${applicationId}.fileprovider` 继续保持与 applicationId 同源。检查所有显式 Intent、跨进程引用和通知 PendingIntent。
* `app/src/main/resources/META-INF/xposed/*`、`res/xml/voice_interaction_service.xml`、`res/xml/recognition_service.xml`：更新入口类和服务类全名；`module.prop`、scope 与模块描述改为小乐 AI，验证 Release 裁剪后入口仍存在。
* `res/values*`、图标、主题和 XML：替换产品名称、说明、主题名、`eta_file_paths` 等资源；翻译保持语义，不做只改默认语言的品牌替换。
* 数据层：SharedPreferences/DataStore 文件名、Room 数据库名、备份 envelope/format ID、RemotePreferences 键、文件目录和 worker 协议标记统一改名。首个小乐 AI 格式明确版本号，不读取 Eta 私有数据；后续小乐 AI 升级通过显式 migration 保证兼容。
* `app/src/main/cpp/eta_pty.c`、JNI 注册与 CMake 配置：原生库、JNI 符号、错误标识改为小乐 AI，并同步打包白名单。不能仅改 Kotlin 加载名而漏掉二进制输出名。
* 构建、脚本与文档：更新签名变量、构建元数据属性、更新检查仓库、项目链接和文档示例。对仓库、`.github/` 工作流、ProGuard 规则、测试 fixture、原生二进制和 APK 元数据做大小写不敏感的 `eta`/`mangi` 残留扫描；许可证中的上游名称除外。
* 验收：与 Eta 可同时安装；小乐 AI 全新安装能创建数据库、备份/恢复、重新安装自身新版后读取数据；系统语音、无障碍、FileProvider 和 Xposed 元数据指向新类。

### 阶段 2：主题、五栏导航与仪表盘

* `ui/navigation/AppRoute.kt`：新增 `Dashboard`、`Workbench`、`ToolCatalog`、`Security`、`Profile` 顶层路由；现有 `Home` 改为聊天子路由或明确重命名，避免“Home”同时表示聊天与仪表盘。新增可序列化 `TaskDetail(sourceType, sourceTaskId)` 与报告路由，映射 Runtime、终端、安装和分析任务到工作台详情。
* `ui/navigation/AgentNavigator.kt`：顶层切换保存各栏返回栈/状态，系统返回先处理子页再处理顶层；通知、分享和助手深链显式落到聊天或任务详情，不被 `popToDashboard` 吞掉。
* `ui/app/AgentAppRoot.kt`：初始路由改为仪表盘，接入五个顶层页面和既有聊天/设置子页；现有权限刷新和运行时生命周期只保留一份。
* `ui/app/AgentAppShell.kt`：把聊天专用顶栏和会话侧栏限定到聊天路由；新增顶层底部五栏，子页保持统一返回，宽屏使用等价自适应布局而非压缩五栏文字。
* 新增 `ui/screens/dashboard/DashboardScreen.kt`、`ui/screens/workbench/WorkbenchScreen.kt`、`ui/screens/catalog/ToolCatalogScreen.kt`、`ui/screens/security/SecurityScreen.kt`、`ui/screens/profile/ProfileScreen.kt` 及对应 ViewModel/State；不为静态原型复制硬编码状态。
* `ui/state/DeviceCapabilitiesUi.kt`：扩展为组合真实 Root、工具、权限、环境和 worker 状态的只读投影。`ui/state/PermissionHealthStore.kt` 继续提供权限事实，安全页复用它。
* `agent/runtime/RuntimeRunRegistry.kt` 与现有终端/安装任务 supervisor：通过只读快照/Flow 向工作台提供活动任务，历史记录来自已有持久化结果；新增统一 `DeviceTaskProjection`，只保存来源类型与来源任务 ID，不复制可执行状态。
* `ui/theme/**`、`ui/components/**`：新增深蓝、玻璃卡片和状态色 token，提供不透明回退与对比度检查；复用现有 Miuix blur，不引入大型图片背景。
* 验收：冷启动和进程恢复进入正确页面；五栏切换、返回、深链、横竖屏、字体放大和玻璃回退可用；无任务、无 Root、无网络和未安装环境均不显示虚假“在线/就绪”。

### 阶段 3：自检与独立 Root Binder worker

* `agent/device/RootAccess.kt`：继续作为 Root 授权状态来源，补充可识别的管理器/后端与稳定原因码；不能仅通过 `su` 文件存在判定授权。
* 新增 `agent/rootworker/RootWorkerContract`、`RootWorkerClient`、`RootWorkerBootstrap`（唯一 libsu 内部/隐藏 API 触点）、`RootWorkerSupervisor`（薄监督者，worker 侧唯一子进程启动点）、`RootWorkerRootService`（libsu RootService 子类）、`RootWorkerTaskRegistry`、`RootTaskSubmissionLedger`、`RootWorkerResultSpool`、`RootWorkerAudit`、`RootTaskSourceTypes` 与协议 DTO。协议包含 magic、协议版本、应用版本、任务 ID、操作码、三层时限、有界输入和结果原因码；任务键、状态机、workerTaskId/generation 与 ACK 丢失语义按架构节实现。**无需 AndroidManifest 变更**（libsu 反射加载服务类）。
* Root 进程由当前 Root 后端受控启动，启动与 Binder 交付委托给 libsu `RootService` daemon 模式（受保护广播会合 + `Bundle.putBinder`，机制见修正案证据指针）；对端 App UID、Android user 与签名证书由系统包信息校验，启动过程无秘密经 argv/环境、日志或磁盘。Binder `getCallingUid` 在每次调用复核（含控制类调用），服务不导出。
* worker 按需启动并跨 Activity 与 App 进程重启保持任务，不要求开机常驻；空闲超时退出。连接死亡通过 `DeathRecipient` 和任务所有权表处理，重连仅查询状态，不自动重放写操作；worker 进程死亡后未完成任务由 App 对账分类（幂等读 ⇒ `INTERRUPTED` 可重发；写/非幂等读/会话 ⇒ `OUTCOME_UNKNOWN` 不重放）。
* `agent/device/BoundedRootCommandExecutor.kt`：保留超时、输入/输出上限、进程回收与授权错误识别，将执行所有权收敛到 worker。`RootCommandEnvelope.kt` 等 marker 改为小乐 AI 命名，marker 只判断授权不判断任务成功。
* 迁移现有特权执行路径，形成唯一 `RootExecutionGateway`。首发决策如下：

| 现有路径 | 处理 |
| --- | --- |
| `RootAccess` 的 `su` 探测/授权确认 | 保留为检测与 worker 启动前置，不承载任务 |
| `BoundedRootCommandExecutor` 及直接调用（`AgentAppRoot`、`AgentFileReferenceGateway`、`AgentImageTools`、`AgentStructuredDeviceTools`、`RootAccess` 等注入持有者族，以 grep 权威清单为准；`AgentRuntimeService`/`ScheduledTaskRunner` 仅读 `RootAccess.isGranted` 做回退判断，非直接调用者） | 改为 gateway/worker 操作或仅保留已登记的固定自检命令；不允许 UI/工具继续各自启动 su；`RootAccess` 探测路径保留（白名单成员） |
| `RootShellTerminalController` / `DetachedTaskSupervisor` Root Shell | 迁移到 worker 的 shell 会话操作，保留用户显式终端输入边界 |
| `agent/phone/PhoneCommandMain` 与 `PhoneAppTools` app_process | 合并进 worker 或改为 worker 操作码，删除独立启动入口 |
| `agent/virtualdisplay/VirtualDisplayCommandMain`、`VirtualDisplaySessionResources`、`VirtualDisplayController` | 迁移到 worker；首发若不提供虚拟显示能力则明确下线入口，不保留旁路 |
| Root 终端安装器/安装操作 | 经 worker 执行，并受阶段 4 目录组件模型约束 |

* `RootShellDeviceController.kt`、终端 supervisor、文件 backend 与 Agent Root 工具：支持 Root 的操作经统一 `RootExecutionGateway` 选择身份。Root 已授权且 worker 可用时默认 UID 0；未授权时按原 App UID 能力运行；已选 Root 的任务失败时不静默降级。worker 未安装、启动失败、引导失败、协议不兼容或熔断时，Root 任务 fail-closed 拒绝并按失败类别给稳定原因码（`ROOT_WORKER_UNAVAILABLE`/`ROOT_WORKER_BOOTSTRAP_FAILED`/`ROOT_WORKER_HANDOFF_FAILED`/`ROOT_WORKER_PROTOCOL_MISMATCH`/熔断码）与对应修复入口。
* 用户终端的显式 Shell 输入与内部固定设备命令采用不同操作码和校验路径；模型生成的参数不能绕过既有工具策略变成任意特权 RPC。所有任务显示实际 UID/backend，支持按 ID 取消进程组。
* 协议大结果通过 FD/流式传输；只记录关联 ID、操作类别、UID、时间与结果，不记录命令正文、密钥或报告内容。
* 自检 worker 只验证授权、握手、协议和健康检查；Hook、ioctl、HAL、Zygote 等分别检测，健康检查不能代表这些能力可用。
* 验收（自动化门槛）：覆盖重复任务 ID、超时、输出超限、取消与终态优先级、重连决策表逐格、ACK 丢失分类、写操作在未知状态不重放；架构测试禁止 gateway/白名单之外启动 `su`/`app_process`。
* 验收（真机发布门槛，未实测项记"未验证"）：错误签名/UID 拒绝、旧/新协议、撤权、worker 崩溃、Binder 死亡、重连、P0 冒烟三件套、HyperOS 类 ROM 广播交付；错误签名/UID 连接被拒绝并记录可审计原因。

### 阶段 4：签名组件目录与按需安装

* 新增 `agent/components/ComponentManifest`、`ComponentSourceRepository`、`ComponentTrustManager`、`ComponentCompatibilityEvaluator`、`ComponentInstallCoordinator` 与持久化安装记录。安装流程采用统一事务状态 `INTENT → STAGED → PRE_ACTIVATION_CHECK → ACTIVATING → ACTIVE_HEALTH_CHECK → COMMITTED → CLEANUP`，激活后失败自动回切。
* `agent/terminal/linux/VerifiedArtifactDownloader.kt`：继续负责固定大小/SHA-256、候选 URL、取消、进度和暂存清理；新增清单签名校验，不把同源哈希当签名。取消、断网或失败删除未校验暂存文件，首发恢复为整文件重试。
* `AlpineEnvironmentInstaller.kt`、`DebianEnvironmentInstaller.kt`、`LinuxPackageProfiles.kt`、`LinuxApkAnalysisInstaller.kt`：重构为不可变版本目录与事务日志 `INTENT → STAGED → PRE_ACTIVATION_CHECK → ACTIVATING → ACTIVE_HEALTH_CHECK → COMMITTED → CLEANUP`；激活后健康检查失败自动回切上一版本，保留已验证旧版本供显式回滚，启动时清理或恢复中断事务。不得在活动 rootfs 内原地 `rm -rf` 覆盖。
* 目录中的基础工具、Java、APK 分析等组件必须打包为固定版本/哈希束；禁止目录安装路径调用未固定版本的 `eta-apk`/`eta-apt`。任何仍使用在线包管理器的环境内部能力标为“环境内部/未签名镜像”，不参与目录“就绪”判定。用户 Shell 内自行安装包后标记环境为“用户修改/目录状态未知”。
* 默认源清单使用 Ed25519 签名，签名字节为 canonical JSON 并带 `keyId`；客户端只内置根公钥与源 ID，操作密钥由离线根签名或应用更新轮换/吊销。清单含签发/过期时间、单调 `sequence`、组件版本、应用协议范围、ABI/Android/Root 条件、URL、大小、摘要和许可证。自动更新只接受每源已见最高 `sequence`；回滚不从网络重下旧清单，只切换本地保留版本。私钥离线/发布环境保管，不进 APK 或仓库。
* 自选源按源保存用户显式信任的公钥和地址；首次添加显示来源与权限范围，不信任只有 URL 的源。公钥变更时旧源停用并要求重新信任，未通过校验不得执行。撤销信任后禁止新增/更新执行，已安装组件按用户选择保留或删除。
* 清单解析拒绝重复键、未知必需字段和超限内容（首发 1 MiB 上限）；制品 URL 仅允许 HTTPS（环回测试源除外），重定向保持 HTTPS，最终文件仍做大小/摘要校验。设备时钟不可信时不用过期时间自动禁用已有组件，只提示待确认。
* 安装流程为兼容检查 → 空间检查 → 暂存下载 → 大小/摘要校验 → 原子启用 → 激活后健康检查 → 事务提交。取消、断网和升级失败不破坏上一可用版本；回滚只回到已验证组件，不回滚应用数据格式。
* 工具页列出组件真实状态和依赖；Linux rootfs、Frida 等大二进制不入 APK。默认关闭自动更新和后台下载，用户显式触发。
* 验收：篡改签名、哈希、大小、重放过期清单、ABI/API/协议不兼容、空间不足、断网、取消和升级中断均产生确定结果；恶意归档路径不能逃逸暂存目录。

### 阶段 5：授权分析与安全工作流

* 新增授权目标模型，至少区分本地 APK、用户明确声明的自有/授权网络目标和隔离靶场。记录显示名、范围、创建时间和声明；UI 明示这只是用户声明而非授权证明。
* 新增 APK 静态分析任务编排，复用 Linux 工作区与安装器；输入作为文件参数传递，不执行被分析 APK。报告保存到用户选择的工作区，展示任务 ID、实际身份、组件版本和结果位置。
* 网络审计仅接入已实现且已检测的能力；VPN、DNS/PCAP、MITM 等未实现项显示不可用/后续能力，不放置可点击的假开关。执行任务必须携带明确目标范围，禁止无目标扫描。
* 安全页展示权限和 Root 事实、目标列表及风险提示，不生成“整机绝对安全”评分；停止任务与删除报告是不同操作。
* 验收：本地授权 APK 可完成静态分析并停止；缺少目标、组件或兼容条件时拒绝启动；任务日志和导出报告不泄露 Provider 密钥。

### 阶段 6：发布与仓库

* 使用获批 applicationId 生成独立图标与 Release APK，APK 名统一为 `XiaoleAI-v<version>.apk`；配置小乐 AI 签名环境变量与 GitHub Release 更新元数据。
* 签名私钥和默认组件清单私钥分离保管；仓库只包含公钥、校验和、构建说明和 Release 配置，不包含密码或私钥。
* 推送前检查 `https://github.com/Luy0327/xiaole-ai` 的提交内容、差异和敏感信息，保留 Eta 上游许可证/归属；首个 Release 附 APK 摘要、测试范围、已知限制和组件源版本。
* 验收：Release 构建、安装、自身后续版本升级和全新安装通过；与 Eta 共存；APK 中不含 rootfs、Frida 等按需组件及任何私钥。

## Verification Plan

### 自动化

* 执行 `./gradlew testDebugUnitTest lintDebug assembleDebug`；发布前执行 `./gradlew testReleaseUnitTest lintRelease assembleRelease` 与现有静态扫描。若当前工具链不支持某个 task，记录实际失败并修复，不把未运行写成通过。
* 单元测试覆盖路由恢复、状态原因码、Root 身份选择与 worker 不可用 fail-closed、任务 ID/generation 幂等/取消、每个完成 ACK 边界的故障注入、协议协商、清单 canonical bytes/签名/过期/序列回滚/密钥轮换与撤销、兼容判断、归档路径与下载恢复。验证目录安装不会路由到未固定版本的 apk/apt，活动 rootfs 不被原地覆盖，取消与失败会清理暂存文件。
* 新增静态/架构测试：扫描并阻止 `ShellProcessSupervisor`、`AgentLocalTools`、`AgentPrivateDatabaseTools`、`AgentColorOsMemoryTools`、`ChatImageSearchTools`、`DmpQueryTransport` 及所有其他调用点在 gateway/bootstrap 之外直接启动 `su` 或 `app_process`。
* Robolectric/Compose 测试覆盖五栏导航、深链、各空态/错误态、字体放大、宽屏、深色主题与无模糊回退；所有状态断言来自 fake provider，不在测试中硬编码“在线”。
* Manifest/构建检查确认非导出组件、authority、权限、Xposed 入口、原生库、ARM64 过滤与 APK 文件名；扫描源码和 APK 元数据中的旧品牌及秘密。
* 备份/升级测试从小乐 AI 前一版本开始，验证数据库、Provider 凭据、组件安装记录与目标配置的显式迁移；不测或承诺 Eta 原地升级。

### 真机矩阵

| 优先级 | 系统/后端 | 必测内容 |
| --- | --- | --- |
| P0 | Android 17 + BakaSU | 授权、worker 启动/Binder、默认 Root、撤权/断连、任务停止、错误签名/UID 拒绝、旧协议/旧 worker、Linux/chroot、组件安装 |
| P0 | Android 17 无 Root | 聊天、PRoot、权限自检、组件下载、明确的不支持状态 |
| P1 | Android 14–16 + Magisk/KernelSU/APatch | 基础兼容与后端检测；逐项记录而非推断能力一致 |
| P1 | Android 14–16 无 Root | 基础聊天、终端、文件与权限路径 |
| P1 | 组件源攻击样例 | 清单降级、过期、重复/未知字段、超限、密钥变更、HTTP/跨域重定向、哈希/大小篡改 |
| P2 | 横屏/大字体/低性能设备 | 导航、对比度、玻璃回退、任务控制可用性 |

真机报告记录设备型号、Android build、Root 管理器与版本、SELinux 状态、应用/worker 协议版本和组件版本。无法取得的设备明确列为未验证，不将模拟器结果代替 BakaSU 实测。

### 首发通过条件

* 五个主入口与现有聊天/终端工作流可用，所有展示状态有真实来源。
* Root 管理器授权后支持的任务默认使用 UID 0，无应用内逐次确认；失败不静默降级，任务可停止。
* 默认源与自选源均不能绕过已配置的信任、摘要、单调序列与兼容检查；目录组件不经过未固定版本的包管理器，失败安装不破坏旧版本。
* 不包含虚假的内核、HAL、MITM 或通用驱动能力声明；安全任务有明确授权目标。
* 所有自动化测试通过，P0 真机项完成或有明确发布阻断记录，Release 无密钥、无大型按需组件、与 Eta 可共存。

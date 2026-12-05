# 小乐 AI 架构说明（XIAOLE_ARCHITECTURE）

* **Status:** 随 2026-12-04 设计修正案建立；API 34–37 证据表附录由 WP3 追加
* **关联文档:** `.egm/xiaole-ai/design_draft.md`（上位设计，已按修正案修订）、`.egm/stage1-3/design_draft.md`（设计修正案，已批准）、`docs/superpowers/plans/2026-12-04-root-worker.md`（root-worker 实施计划）

## 1. 能力边界

* 小乐 AI 的 Root 能力 = 用户在 Root 管理器授权后的**有界任务执行**：固定命令、Root 终端会话、安装操作、虚拟显示/Phone 工具子进程入口。不是"完全控制手机"，不承诺 Hook/ioctl/HAL/Zygote/内核能力。
* 特权执行唯一入口：`RootExecutionGateway`。白名单外禁止启动 `su`/`app_process`（白名单：`RootAccess` 探测、`RootWorkerBootstrap`、`RootWorkerSupervisor`）。
* 无 Root 时全部功能走既有 App UID 能力；Root 任务 fail-closed，不静默降级。

## 2. 信任链（替代握手 secret）

| 环 | 职责 | 失效后果 |
| --- | --- | --- |
| 1. 内核 Binder 身份 | 每个事务（含 `HEALTH_CHECK`/`TASK_QUERY`）复核 `Binder.getCallingUid()` + Android user | 认证失效 = 全链失效（唯一认证环） |
| 2. root-only 注册 | `ServiceManager` 注册仅 root 可达（`addService` 对普通应用被 SELinux 拒绝） | 失效 = 注册劫持风险上升，认证结论不变 |
| 3. root-only 交付 | 受保护广播会合（`android.Manifest.permission.BROADCAST_PACKAGE_REMOVED` + `RECEIVER_NOT_EXPORTED`） | 失效 = 交付劫持风险上升，认证结论不变 |
| 4. worker 侧签名钉扎 | 按 `(uid, packageName)` 钉扎 signer 集 + lineage 校验（轮换连续才接受、离场钥拒绝） | 失效 = 签名信任失效 |

若未来引入任何导出通道，必须重新引入真互认证（设计不变式）。

## 3. libsu 边界与内部机制细目

引导与 Binder 交付委托 libsu `RootService`（`com.github.topjohnwu.libsu:service:5.2.2`，JitPack + dependency verification 钉 SHA-256）。唯一内部触点：`RootWorkerBootstrap`。内部机制（已对照 5.2.2 源码核实，属实现事实而非项目需求）：

* `RootServiceManager.startRootProcess`：启动命令写 root shell stdin，绝对 `/system/bin/app_process64/32` + `CLASSPATH=main.jar`，trampoline argv = 组件名/客户端 UID/动作，无秘密；`--nice-name` 标识进程。
* `RootServerMain`：`ActivityThread.systemMain` + `createPackageContextAsUser`（降级 `createPackageContext` 时多用户语义降级）建 app 包上下文，反射加载服务类。
* `HiddenAPIs.addService("libsu-<pkg>", …, dumpPriority=0)`：注册名可被猜中查询但不可列举；认证不依赖此环。
* 受保护广播 + `Bundle.putBinder` 交付（handle 翻译发生在 Binder 事务内）。
* `RootServiceServer$AppObserver`：APK 路径 FileObserver，更新/卸载时终止 daemon。
* daemon 模式：per-package root daemon，跨 App 重启存活（跨 Android user 共用进程 ⇒ 任务命名空间按 (uid, user) 隔离）；idle 退出为项目自实现（`stopSelf()`）。

**升级护栏**：`LibsuInternalsSmokeTest` 断言固定构件含上述内部类（只证存在，不证语义；类更名失败属已接受耦合代价，触发重审）。**证伪门槛**：任一机制假设在验证中被证伪 ⇒ 停止该路径，重开 Alternative D 或钉死 libsu 版本停止升级，重新过设计评审后才继续。

## 4. 依赖校验策略

* `gradle/verification-metadata.xml` 钉 `com.github.topjohnwu.libsu:service:5.2.2` AAR 的 SHA-256。
* 升级 libsu 必须：更新校验和 → 重审本节机制细目 → 跑 `LibsuInternalsSmokeTest` 与信任链测试。

## 5. 原因码表

引用设计修正案"原因码映射表"（码/含义/检测点/用户文案/下一步/可否重试）。前缀约定：连接/引导 `ROOT_WORKER_*`；任务/注册表 `TASK_*`；协议与身份校验 `WORKER_*`；`ROOT_ACCESS_LOST` 独立语义码；`SELF_SUPERSEDED` 是状态（原因码 `ROOT_WORKER_SELF_SUPERSEDED`）。

## 6. API 34–37 证据表（WP3 追加附录）

| API | 机制假设 | 失败形态 | 探测钩子 | 核实结果 |
| --- | --- | --- | --- | --- |
| 34 | `ActivityThread.systemMain`/`createPackageContextAsUser` 可用 | 反射失败/降级 | Bootstrap 健康检查 | （WP3 填） |
| 35 | 同上 | 同上 | 同上 | （WP3 填） |
| 36 | 同上 + `addService` 双签名回退 | 同上 | 同上 | （WP3 填） |
| 37 | 同上 + 广播交付行为 | 会合失败 `ROOT_WORKER_HANDOFF_FAILED` | 绑定超时探测 | （WP3 填） |

## 7. 未验证项登记（发布门槛）

| 项 | 状态 | 待跑命令/说明 |
| --- | --- | --- |
| P0 冒烟三件套（启动 worker、一次 FIXED_COMMAND、一次错误 UID 拒绝） | 未验证 | 见 `docs/XIAOLE_RELEASE.md` |
| HyperOS 类 ROM 广播交付 | 未验证 | 真机矩阵行 |
| 信任链语义 instrumentation 断言 | 未验证 | androidTest 基建缺省，命令见 `XIAOLE_RELEASE.md` |
| libsu daemon 跨 Android user 复用 | 未验证 | 降级路径已设计（每 user 命名空间仍成立） |
| `SELF_SUPERSEDED`/App 更新终止实测 | 未验证 | `AppObserver` 行为真机确认 |

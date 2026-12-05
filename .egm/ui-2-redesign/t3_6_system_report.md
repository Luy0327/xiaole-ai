# T3.6 系统表面实现报告

范围：S02 待确认通知、S05 常驻聚合（沿用 `AgentExecutionService` / Live Updates）、S06 悬浮助手汇入、D12 通知不可用兜底条。未新增平行后台服务、Task/Run 状态库或导航路由。

## RED → GREEN

### RED

先写纯 JVM 投影测试、Lease 停止语义测试、Robolectric 通知测试与 service 聚合/停止中测试，实际运行：

```text
./gradlew testDebugUnitTest --tests ...SystemSurfaceProjectionTest ...ExecutionLeaseRegistryTest \
  ...SystemSurfaceNotificationsTest ...AgentExecutionServiceTest
```

失败为预期缺失：

```text
e: Unresolved reference 'ui2_system_s05_title_multi'
   app/src/test/.../AgentExecutionServiceTest.kt:74
e: Unresolved reference 'SystemSurfaceText'/'BusyAggregateUi'/'DecisionNotificationProjection'...
```

即资源、纯投影、通知中心、Lease stop 状态均尚不存在。并行任务当时也在改同仓测试，编译阶段出现过其他域的未完成引用；等其落定后重跑目标用例。

### GREEN

```text
./gradlew testDebugUnitTest \
  --tests 'ai.xiaole.app.agent.runtime.SystemSurfaceProjectionTest' \
  --tests 'ai.xiaole.app.agent.runtime.ExecutionLeaseRegistryTest' \
  --tests 'ai.xiaole.app.agent.runtime.SystemSurfaceNotificationsTest' \
  --tests 'ai.xiaole.app.agent.runtime.AgentExecutionServiceTest.explicitStopKeepsForegroundNotificationInStoppingStateUntilWorkerReleases' \
  --tests 'ai.xiaole.app.agent.runtime.AgentExecutionServiceTest.multipleRunsUseOneAggregateNotificationWithPerRunAndStopAllActions'
```

结果：23 个目标用例全部通过。`assembleDebug` 通过。

全量 `AgentExecutionServiceTest`：5/6 通过；既有 `agentRunPromotionEndsWhileTerminalSessionRemains` 在 Robolectric 下报环境签名 `java.lang.UnsatisfiedLinkError at NativeLibraries.java:-2`（SDK 36 分支），与本改动无关，按约定保留签名。

## 修改文件（均在允许域）

生产：

- `app/src/main/kotlin/ai/xiaole/app/agent/runtime/SystemSurfaceProjection.kt`（新增，纯投影）
- `app/src/main/kotlin/ai/xiaole/app/agent/runtime/SystemSurfaceNotifications.kt`（新增，S02 通知 + D12 实时状态入口）
- `app/src/main/kotlin/ai/xiaole/app/agent/runtime/AgentExecutionService.kt`
- `app/src/main/kotlin/ai/xiaole/app/agent/runtime/ExecutionLeaseRegistry.kt`
- `app/src/main/kotlin/ai/xiaole/app/agent/voice/XiaoleAssistantOverlayService.kt`
- `app/src/main/kotlin/ai/xiaole/app/ui/components/ui2/SystemSurfaces.kt`（新增，D12 条 + S06 区块）

测试：

- `app/src/test/kotlin/ai/xiaole/app/agent/runtime/SystemSurfaceProjectionTest.kt`（新增，13）
- `app/src/test/kotlin/ai/xiaole/app/agent/runtime/SystemSurfaceNotificationsTest.kt`（新增，3）
- `app/src/test/kotlin/ai/xiaole/app/agent/runtime/ExecutionLeaseRegistryTest.kt`（+2）
- `app/src/test/kotlin/ai/xiaole/app/agent/runtime/AgentExecutionServiceTest.kt`（+2）

资源（只新增）：

- `app/src/main/res/values/ui2_system_strings.xml`
- `app/src/main/res/values-en/ui2_system_strings.xml`
- `app/src/main/res/values-zh-rTW/ui2_system_strings.xml`

## 生产接线

- **S02**：`PendingDecisionNotificationCenter.present/resolve` 是唯一发布入口。接线点在 `AgentRunCheckpointStore.requestPendingDecision(..., publish = ...)` 的持久化成功回调，以及裁决完成/恢复对账处。当前 Decision 实时生产源尚不可订阅，因此**没有启动时扫库、轮询或假数据**；调用方必须把已持久化的 `PendingDecisionNotice` 传入。聊天决策用 `CONVERSATION` 深链（现有 `ACTION_OPEN_CONVERSATION_ID`），定时决策用现有 `ACTION_OPEN_SCHEDULED_TASK_DETAIL`；`decisionId` 作为 extra 交给后续 P32/P21 宿主。通知只有“去处理”，没有允许/通过/自动批准动作，支付与不可逆风险额外显示逐次核对提示。
- **S05**：仍由 `AgentExecutionService` 唯一常驻通知承担。`ExecutionLeaseRegistry.requestStop(id)` / `requestStopAll()` 只把租约标记为停止中并调用执行端回调，**租约保留到执行端 `release`**；期间通知标题显示“正在停止…”，不会提前显示“已停止”。单 Run 停止该 Run，多 Run 生成逐 Run 停止动作和“停止全部（N 项）”，展开文本明确影响范围（全部任务及在途动作）。Live Updates 提升条件与 GUI 顶部占用抑制保持原逻辑。
- **S06**：`XiaoleAssistantOverlayService` 只复用现有悬浮窗/助手入口，新增当前真实运行任务行、命令反馈（发送中/已创建/等待处理/失败）与权限健康。Decision 源未接线时显式传 `pendingDecisionsAvailable = false`，不把“源不可用”伪装为“暂无待确认”。拿到 S02 同一投影后直接填充 `AssistantSurfaceInput.pendingDecisions` 即可。
- **D12**：`SystemSurfaceFallbackSignal.current(context)` 读取真实 `areNotificationsEnabled()`、`AgentExecutionService.isExecutionActive()`、S05 是否被划掉，输出 `FallbackBarUi`；`NotificationFallbackBar` 是独立应用内组件，不占 AppRoute。主页顶部/底栏徽标宿主只需放置组件并处理 `OPEN_NOTIFICATION_SETTINGS` / `OPEN_APP`。本任务未改 Home/导航宿主。

## 风险与边界

1. **Android 通知动作上限**：S05 会为每个 Run 生成停止动作并保证“停止全部”排在前面；系统通知通常只展示约 3 个动作，超过时部分逐 Run 动作可能折叠。多 Run 的完整逐个停止仍以应用内运行列表为准；通知至少保留紧急“停止全部”，内容点击回到应用。
2. **S05 标签粒度**：Lease 当前拿不到用户任务标题，未传 `label` 时显示“任务 1/2…”而非伪造标题。后续 `AgentRuntimeService`/scheduler 可在 `AgentExecutionService.acquire(..., label = ...)` 传入真实标题，无需改通知结构。
3. **S02 生产源未接线**：目前不会自动产生待确认通知；必须在 checkpoint publish 与裁决路径调用中心。未接线期间首页/P35 的决策队列仍是唯一事实入口。
4. **S06 待决策行**：同一原因，悬浮助手默认不展示待决列表，只展示真实当前任务与权限健康；接线后行会直达同一 Decision。
5. **D12 S05 被划掉检测**：依赖前台通知 `deleteIntent` 回调；进程被系统杀死后该标记丢失，此时以通知权限与真实租约重新计算，不会伪造“已关闭”。
6. **通知失败重试**：`pending` 在系统关闭通知或发布失败时不会记为已发；下次同步会重试，同时 D12 保证应用内可发现。
7. **Robolectric 环境**：既有 SDK 36 Live Update 用例报 `UnsatisfiedLinkError at NativeLibraries`，需 proot/glibc 通道复核；本次目标用例与 assembleDebug 均通过。

## 自检

- 未改 `AppRoute`、导航宿主、`AndroidManifest.xml`、Home 页面、shared `AppState` 或其他资源目录。
- 未新增后台服务、Task/Run 状态库，未 commit/push，未派子代理。
- 资源三语键集合一致（38/38/38）。

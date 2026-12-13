# 全量验证发现（2026-12-12）

在本地语义记忆第二期修复后运行：

```sh
scripts/proot-gradle.sh --no-daemon \
  -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" \
  -PfullSuite=true --continue :app:testDebugUnitTest :app:assembleDebug
```

结果：2766 项测试，4 失败、1 跳过、0 errors，460 个测试类。耗时 32m 7s。命令因测试失败退出非零，不能报告全量通过。

APK 已生成：`app/build/outputs/apk/debug/XiaoleAI-v4.0.0-debug.apk`，53913738 bytes；该产物是观察层实施之前、Room 42 的工作区快照。

## 记忆页任务生命周期

`AgentMemoryStoreScopeTest`：

- `staleClearAuditCompletionDoesNotRefreshOrReplaceCurrentConversationState`
- `staleProposalFailureDoesNotRefreshOrReplaceCurrentConversationState`
- `readOnlyCharacterScopeRejectsMemoryMutations`

前两例为 `memory store jobs did not complete`，第三例为 `read-only actions must not schedule work`。新加的 embedding status collector 在 Store 构造时创建永久子协程，令测试使用的写操作 scope 永远不空；不是应通过缩短等待或跳过测试解决的问题。应把 UI 状态订阅交由 UI 生命周期持有，Store 的写任务 scope 不自动启动永久订阅，再重跑这三例。

## 浏览器进程测试

`AgentBrowserActivityTest.browserWindowIsPrivateAndSharesTheSessionProcess`：

```text
expected:<null> but was:<ai.xiaole.app>
```

失败在比较 ApplicationInfo.processName 与 ActivityInfo.processName。manifest 的 browser Activity 为 `exported=false`、未设置独立 `process`；本会话没有改浏览器 manifest、生产代码或该测试。此处先保留测试环境默认进程字段的差异，不改变浏览器运行进程或降低隐私断言。

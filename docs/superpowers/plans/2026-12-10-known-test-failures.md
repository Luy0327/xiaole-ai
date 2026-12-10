# 已知测试失败记录（2026-12-10）

运行 `:app:testDebugUnitTest --tests 'ai.xiaole.app.ui.*'`：561 个用例，3 个失败。
失败均在记忆模块，与本轮的新手引导、长按菜单改动无关。

## 失败用例

### 1. AgentMemoryScreenScopeTest > roleScopeShowsFactsWithoutLeakingCharacterStoryMemory
- 期望：角色范围的记忆页不显示角色剧情记忆。
- 实际：页面中出现了包含 "Character story memory" 的文本。
- 怀疑原因：`AgentMemoryScreen` 或 `AgentMemoryStore` 的角色范围过滤没有排除剧情类记忆。

### 2–3. AgentMemoryStoreScopeTest（两个用例）
- 场景：会话切换后，旧会话的「清空审计」完成，或「接受提议」失败。
- 期望：旧会话的回调不再触发刷新，读取会话 2 次。
- 实际：仍然触发了刷新，读取会话 4 次。
- 怀疑原因：异步回调完成时没有检查会话是否已过期（stale session guard 缺失或判断有漏洞）。

## 背景
- `AgentMemoryStore.kt`、`AgentMemoryScreen.kt` 在工作区中约有 1000 行未提交改动，不是本轮会话所做。
- 失败可能来自这批改动尚未完成，或测试未同步更新。
- 未用 `git stash` 回退对比，因为工作区未提交改动过多，回退有风险。

## 后续
- 读 `AgentMemoryStore` 的会话过期判断和角色范围过滤，从代码定位原因并修复。

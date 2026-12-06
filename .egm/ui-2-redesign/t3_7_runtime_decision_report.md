# T3.7 运行时决策续行闭环报告

日期：2026-12-06

## 交付

1. **动作边界消费 AutonomyPolicy**：`RuntimeToolDecisionPolicy` 按工具身份与参数给出域/风险/可逆性；支付关键词恒确认；只读工具不产生 Decision。
2. **同一 runId 续行**：工具执行前把 DecisionRequired 与 transcript/context 原子写入 checkpoint，阻塞等待 UI 裁决；允许后原工具继续执行，不新建 runId、不重放 prompt。
3. **幂等与覆盖保护**：Decision 写入后同步 recorder 事件序号，裁决后再次同步，防止后续事件覆盖 DecisionRequired/DecisionResolved。
4. **定时任务**：动作决策调用 `onDecisionRequested`；WAIT 标记等待并推进排期，SKIP_OCCURRENCE 结束本次且保留 SKIPPED；裁决后续行，终态提交禁止二次推进排期。
5. **停止清理**：等待中被用户停止时，写入拒绝终态并撤销通知，避免 Run 已结束但 P35 仍挂待确认。
6. **S02 深链**：通知直接打开 P32，携带 decision/task/run/conversation；MainActivity 冷热启动均恢复同一路由。
7. **S06**：悬浮助手读取同一 checkpoint 待决源，不再显示假空态。
8. **统一策略实例**：UI 与 Runtime 经 `AutonomyPolicyStoreProvider` 共享同一 Repository。

## 验证

- `compileDebugKotlin`、`assembleDebug`：通过。
- 决策/投影/通知/授权定向用例：全部通过。
- proot Room/归档门：42 例通过，覆盖 checkpoint 原子写、幂等裁决、续行材料和未知结果。
- proot SQLite 修复：脚本从依赖 jar 提取 glibc aarch64 原生库，避免 Android-only `libandroid.so` 依赖链；不再提交二进制。

## 边界

- 进程死亡后的“自动续跑”仍走既有恢复语义（活跃 Run 重附着，死亡转中断/未知）；本次修复的是 Runtime 存活期间裁决后同一 runId 继续。

## 后续补齐（2026-12-06）

- **重启对账**：定时 Run 在 WAITING 时 checkpoint 丢失/不匹配 → `UNKNOWN_RESULT` 并保留 Decision 引用；进程在已裁决后死亡且 checkpoint 留有 Decision → 转 `UNKNOWN_RESULT`，不再降级为可重跑的普通失败。缺失 checkpoint 的未知态不二次推进排期。
- **P32 顺序队列**：P10/P35/P21/P30 入口把当前顺序带入 P32，显示第 N/M 件；处理后自动带出下一条，不批量通过。
- **动作回执**：成功的对外动作、支付和不可逆动作写入追加式本地回执；P30 再跑前展示回执并要求确认重复范围。
- **验证**：回执纯 JVM 2/2；宿主编译、assembleDebug 通过；决策/通知/投影定向用例通过。
- **裁决后执行端缺席**：P32 写入裁决后查询同一 runId 是否仍活跃；不在活跃集合时不保留 RUNNING 假状态，直接转 `UNKNOWN_RESULT` 并提示人工核对、禁止重跑。
- Decision 视图只含 Runtime 现有最小字段；风险/影响/证据缺省仍诚实显示“未提供”。
- 全量测试运行会受同时存在的 terminal/harness 在途改动影响；本次以决策域、DB 归档域和构建为验收门。

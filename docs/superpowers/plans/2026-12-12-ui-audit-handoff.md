# UI 整改收尾交接（2026-12-12）

## 交付状态

本轮按“保留实现、归档证据、交接编译阻塞”收尾。当前不能标记全量 UI 验收完成，也没有匹配最终 UI 修改的新 APK。

- 工作分支：`fix/ui-full-audit-20261212`。代码保留在原工作区，未自动提交、合并或推送。
- 工作区同时包含其他任务的记忆改动；不能将 `git diff HEAD` 的全部内容归为 UI 成果。
- 用户已明确选择“交给记忆任务修复”；UI 任务不接管记忆语义调整，不恢复已移除观察层。
- [完整推进台账](2026-12-12-ui-full-audit-progress.md) 为逐项状态依据。
- [阶段截图目录](../../../app/build/reports/ui-audit-checkpoint-20261212/index.html) 包含 123 张可审阅初始态截图；这份检查点不代表最终修改。

## 已取得的证据

| 项目 | 实际结果 | 限制 |
|---|---|---|
| 接续基线 | 12 项测试、5 项失败 | 已重新复现原始问题 |
| AGSL 原生光栅绘制 | 独立像素用例通过 | 不等于 GPU 玻璃验收 |
| Markdown 可读性 | 扩展后的 2 项主题测试通过 | 后续最终工作区仍需统一重跑 |
| 内容回归 | 角色第 9 条事实展开、纪念日布局、短窗口引导 3 项通过 | 实机输入法和完整设备矩阵未验收 |
| 第一轮目录 | 129 项配置生成 126 张截图 | 3 张 Chat 宿主不匹配，已排除；Workspace 3 张未生成 |
| 删除确认回归 | 已复现关闭动画导致过早确认 | 独立 700ms 延迟修复已写入，最终回归未执行 |
| 600dp 导航菜单回归 | 已复现菜单无法在活动窗口到达 | 同窗口导航覆盖层修复已写入，最终回归未执行 |

安全字段已补未聚焦边框；截图确认边界存在，旧断言取到边框下一行的问题也已校正。截图宿主已补生产顶层弹层宿主，Chat 目录已接入 AppShell；这几项均需编译恢复后重新验证。

## 记忆任务需要衔接的两处接口

1. `app/src/main/kotlin/ai/xiaole/app/agent/memory/core/MemoryRecallService.kt:132` 调用 `MemoryRepository.activeSnapshot(owner)`，但仓库没有该接口。
2. `app/src/main/kotlin/ai/xiaole/app/agent/tool/StructuredMemoryToolExecutor.kt:81` 及 JSON 拼装仍引用已移除的 `MemoryRecallResult.observations`。

两处问题会产生其他类型推断错误；先修接口源头。观察层遗留输出的处理遵循记忆任务当前基线，不因编译报错恢复废弃方案。

## 编译恢复后的接续命令

从项目根目录执行；`--tests` 紧随测试任务：

```sh
scripts/proot-gradle.sh --no-daemon \
  -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" \
  -PfullSuite=true --continue :app:testDebugUnitTest \
  --tests 'ai.xiaole.app.ui.design.LumenControlsAuditTest' \
  --tests 'ai.xiaole.app.ui.app.MediumNavigationAuditTest' \
  --tests 'ai.xiaole.app.ui.screens.ChatLayoutAuditTest' \
  --tests 'ai.xiaole.app.ui.screens.UiRouteRenderCatalogTest' \
  :app:assembleDebug
```

通过后按推进台账第 9 节运行受影响 UI 回归，审阅重新生成的截图与颜色估计，记录 APK SHA-256 和截图对应身份；GPU 玻璃、真实键盘、TalkBack、系统浮窗仍单独验收。未执行的项目不勾选通过。

## 保留项与清理清单

- 暂缓的 Minor：根身份色动画在 `LocalMotionLevel` 生效前读取外层默认值，关闭动效时切换主题仍可能出现较长颜色过渡。
- Ui2 与 Lumen 重复 token、组件展示页、重复玻璃封装、无生产调用的滑块／进度组件沿用台账第 10.2 节清单，未经确认不删除。
- 原始附件、历史截图及其他任务改动保留。

## 收尾验证

本次运行日志：`.superpowers/sdd/2026-12-12-ui-full-audit-progress/closeout-verification.log`。实际结果为 `BUILD FAILED`（1m24s）：`compileDebugKotlin` 仍被上述两处记忆接口及其级联诊断阻塞，UI 测试及 APK 打包没有执行。没有生成可标记为本次交付的新 APK。

`git diff --check` 通过，阶段截图目录 129 项记录引用的已生成截图均存在。已在同一日志目录记录 13 个接续相关文件的 SHA-256（`closeout-file-hashes.json`），并记录 45 个相对原 UI 快照变化的文件（`closeout-ui-baseline-differences.json`）；它们用于后续核对归属，不代表全部均由本轮修改。

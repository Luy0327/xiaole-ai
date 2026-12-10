# 内部死代码清理与全量验证实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 清理当前基线下已证明不可达的内部方案/死符号/UI 链，修正文档、资源与脚本，并以完整回归确认无误删或遗留。

**Architecture:** 先重新扫描每个候选的 main/test/res/Manifest/DI/反射消费者，再按无交叉文件的领域分批清理。用户数据、Hook/MCP/Binder 外部协议、数据库迁移、归档恢复和许可证材料从删除候选排除。

**Tech Stack:** Kotlin, Android resources, XML, Markdown, shell, Gradle, JUnit/Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-09-full-cleanup-repair-design.md`

## Global Constraints
- 当前工作树未提交内容全部保留；不重置、不暂存、不提交。
- 死代码判定须包括 main/test/res/Manifest/DI/反射字符串/路由全仓搜索；测试-only 符号需识别测试保护的是什么合同。
- 保留 Hook legacy operation decoder、MCP legacy protocol、Room/data migrations、old archive/transcript/settings/rootfs data、Manifest 注册组件和许可证归属。
- 不删除 `.egm` / plans/specs 历史档案、根日志或空目录作为附带整洁动作；除用户已有明确决定外只列档案状态。
- 所有资源按 locale 成套变更；动态资源访问也检查。

## Review Focus
1. 代码仅测试调用可能保护外部/用户数据格式。逐条识别该测试语义，Task 1/2。
2. ColorOS query branches 是 Hook 跨进程处理方，不能只因 app catalog 不可达就删除。Task 1。
3. D12 UI 无 host 不代表 projection tests 无用；只有整链确认无生产 host 后删除。Task 2。
4. 多语言资源和 theme/Manifest 间接引用。Task 3。
5. 文档安全/发布事实不能由源码推演代替设备实测。Task 3。

---

### Task 1：工具/模型/数据/runtime 内部死符号与旧应用入口

**Files:** 从当前 exact-name 调用扫描选定的 `agent/context/tool/harness/plan/subagent/runtime/scheduler/data/repository/dao/ModuleMain` 文件和各自专属测试。

- [ ] 输出候选清单：符号→所有生产调用者/测试调用者/反射或资源命中；逐项标“内部 dead / 用户数据兼容 / 外部协议 / 有消费者”，reviewer 先核准删除集。
- [ ] 针对内部死符号，先更新/删除只测试已废弃行为的测试，再删除 production symbol；修改前确认不存在外部公开 API、数据库映射、Android framework 入口。
- [ ] ColorOS 只删当前模型目录无法触达的 App tool wrappers/requirement；Hook 作为 operation consumer 的 query handler/decoder 保留，除非生产链测试证明无 Hook 调用方。
- [ ] 保留 `AgentRuntimeResultStore.legacyCompatibleTranscript`、旧 GUI tool replay 若有历史调用合同、旧 checkpoint null success、Prefs migrations、MCP legacy、archive/rootfs compatibility。
- [ ] 禁止将 `AgentPlanStore` 整体判死；只对 `clear/current` 独立校验并调整测试。
- [ ] 每个目录组运行定向 tests 与对应 runtime/data integration tests；完整 grep 确认没有 dangling symbol。

### Task 2：未接线 D12 chain 和其他 UI 内部死模型

**Files:** `SystemSurfaceNotifications.kt`、`SystemSurfaceProjection.kt`、`SystemSurfaces.kt`、D12-only resources/tests；`AgentRuntimeSummaryUi.kt` / `StatusColors.kt` 等重新核验条目。

- [ ] 先写 D12 host/reference regression scan 或测试，确认 Android main source 没有 `NotificationFallbackBar` host；识别 `isExecutionActive` / dismiss signal 是否还有非 D12 消费者。
- [ ] 删除仅为 D12 兜底条存在的组件、projection/signal 和 D12-only resource/test；保留仍服务通知、执行租约或其它 UI 的共享 source facts/helpers。
- [ ] 对 `AgentRuntimeSummaryUi` / `RunStatusUi` 互相关联符号和 `TaskDetailUi.sourceType/sourceTaskId` 分别跑全仓使用检查；测试若仅保护新但无消费者设计，按当前 spec 修订或删除。
- [ ] 验证 UI routes、Android resources、Compose preview、Manifest 没有悬空引用；运行 runtime projection/UI tests。

### Task 3：重复逻辑、资源、文档、脚本

**Files:** 当前复核的重复 helper、`docs/*.md`、README、scripts、Gradle catalogs/config、unused Android resources。

- [ ] 对每个 unused resource 生成名字清单并比对 Kotlin/Java/XML/Manifest/tests、`getIdentifier`/反射；按 values/default/zh-Hans/zh-Hant 做成套移除，遗漏语言键需区分历史缺失与本轮新增。
- [ ] 只合并参数合同一致的 duplicate helpers；不同 `minLength`/schema constraints 保持不同，除非行为测试证明等价。
- [ ] 更新 `AGENT_RUNTIME.md`、`TECHNICAL.md`、README_EN、THIRD_PARTY_NOTICES 与实际代码；修改 root safety evidence 文档时只标明未验证，不编造设备结果。
- [ ] 修复已确认过期脚本 shebang/机器路径时，参数化或明确本机脚本合同并补静态 shell validation；不改与此无关的路径或构建环境。
- [ ] 删除空 `colors.xml`/data extraction/style resources 仅在本轮全仓二次确认引用 0 后；保留已使用 drawable/font/mipmap。
- [ ] 跑 XML parse、shellcheck（若已安装）、资源 locale parity、文档死链/路径检查和相关单元测试。

### Task 4：全项目验证与误报复核

- [ ] 跑 `scripts/full-test.sh` 全量测试。
- [ ] 跑 `scripts/proot-gradle.sh --no-daemon -PfullSuite=true :app:lintDebug :app:assembleDebug`。
- [ ] 每项失败按完整日志归因；修复后重跑失败项和完整套件，环境限制明确标注。
- [ ] 独立 reviewer 按最初审计报告重新核验误报：保留 Hook handler、数据兼容、测试合同、Manifest/DI/资源入口；查新死代码。
- [ ] 最终 diff review、`git diff --check` 和精确文件清单；不得提交。


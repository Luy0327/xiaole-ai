# Stage 6 · Comprehension Test 报告

## What this proposes

This document proposes a complete UI/UX redesign of the Xiaole AI Android app around the idea of a visible, controllable companion rather than a collection of separate tools. A new home dashboard, conversation interface, unified task inbox, capability catalog, and settings area share one execution model based on Tasks, Runs, Nodes, Decisions, Artifacts, and Receipts. Users can inspect progress, stop work, review evidence, and grant autonomy separately for different action domains, while payments and high-risk irreversible actions still require individual confirmation. The first release concentrates on five core flows and a shared design-token/component system, with deeper redesigns of secondary configuration pages deferred.

## How the existing system works, per this document

The existing app organizes chat, scheduled tasks, terminal, gallery, and settings as separate tools, leaving background execution, results, intervention points, and capability boundaries scattered and difficult to understand. Its current `AgentNavigator` maintains independent back stacks for each tab, with `TaskDetail` belonging to the Dashboard stack, so returning from a task can lose the user's original entry context. The document inventories the existing routes and maps them onto the proposed pages, sometimes merging or splitting them. It also identifies existing implementation assets to retain, including `AgentAppTheme`, `ScaffoldPage`, `StatusColors`, `GlassBackdrop`, `XiaoleFonts`, Miuix, and the existing assistant overlay.

**复述核对（作者）：准确，无理解偏差。**

## Findings & 处置

| # | 严重度 | 发现 | 处置 |
|---|---|---|---|
| 1 | Major | "任务线程"未定义：非对话任务的修改指令流程无法追溯 | ✅ §5.1 明确定义 = 系统创建的任务型会话（`Conversation.kind = task`），呈现在 P30 的"任务线程"区（指令补充+决策+时间线），默认不进 P28 会话列表 |
| 2 | Major | worker / Root worker / 虚拟屏未定义，但它们决定排队、中断、健康与对账 | ✅ §5.1 新增"执行底座"定义：Root worker（常驻执行进程，死亡→已中断）、虚拟屏（同时仅一个 Run 占用→排队原因）、前台服务（保活+S05，被终止→对账） |
| 3 | Nit | Miuix 未说明 | ✅ 术语表 + 仓库链接 |
| 4 | Nit | Lottie 未说明 | ✅ 术语表：JSON 矢量动画格式，预渲染播放 |
| 5 | Nit | MCP / 世界书 / OSS 未解释 | ✅ 术语表逐条解释（外部工具协议 / 关键词注入背景资料库 / 语音云端对象存储配置） |

**结论**：无 Blocker；两段复述准确；2 Major + 3 Nit 全部为术语自包含缺口，已通过 §5.1 内联定义 + 新增 §14 术语表（20 条）闭合。

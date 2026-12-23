# 小乐 AI 个人 AGI 方案 V1.0 · 现状差距与落地顺序

**依据**：`docs/XIAOLE_AI_AGI_PLAN.md`（《小乐 AI 个人 AGI 总体架构与演进方案》V1.0，2026-12-15）
**盘点日期**：2026-12-23
**对照仓库**：xiaole-ai（Maple_Code 3.1.1 二开，`io.github.luy.xiaoleai`）

> 本文只记录仓库里可核对的事实，以及按方案验收目标拆出的实施顺序。实现状态以测试记录为准。

## 1. 两个基线之间的差异

| 项 | 方案文档 | 当前仓库 |
| --- | --- | --- |
| 代码入口 | `小乐Ai/app/src/main/kotlin/ai/xiaole/app/...` | `app/src/main/kotlin/io/github/luy/xiaoleai/...` |
| Aether 源码 | `Aether/aether/...` | 仓库内无 |
| 版本 | 4.0.0，构建号 2026112501 | 3.1.1，versionCode 2026121901 |
| 包名 | `ai.xiaole.app` | `io.github.luy.xiaoleai` |

方案中的入口路径来自旧的小乐 AI 实现（本机 `~/xiaole-ai.zip` 内有 `ai/xiaole/app/agent/memory/reflect/` 等源码，可作参考，但不是当前工程）。**今后以本文第 2 节的当前模块为落点，不按旧路径施工。**

## 2. 当前已具备、可直接复用的能力

| 方案要素 | 现有实现 | 可复用/局限 |
| --- | --- | --- |
| 对话与运行链路 | `agent/runtime/AgentRuntimeService.kt`、`AgentRunController.kt`；`data/db/Conversation*`；`data/repository/ConversationBranchRepository.kt`、`ConversationSearchRepository.kt` | 主干完整：回合、分支、搜索、断线恢复沿用 |
| 任务/目标/计划 | `agent/goal/AgentTaskModels.kt`（`AgentGoal`、`AgentPlanStep`、`ConversationTaskState`）、`ConversationTaskStore.kt`、`AgentGoalContinuationController.kt`；`agent/scheduler`、`ui/screens/scheduled` | 目前是会话级任务状态 + 定时任务；缺跨入口统一任务标识、执行设备、待确认事项汇总 |
| 长期记忆 | `data/repository/AgentMemoryRepository.kt`（快照、revision、ReplaceRange/Append）、`agent/memory/AgentMemoryContext.kt`、`MemoryAutoUpdatePrompt.kt`、`ui/screens/memory` | 单一文本库；缺来源/证据/版本、纠错与遗忘、多类记忆区分 |
| 模型接入 | `agent/model/provider/ProviderClientFactory.kt` 等、`data/model/Model.kt`、`ui/screens/providers` | 沿用现有 Provider 链路，不动 |
| 技能 | `agent/skill/*`、`data/db/SkillDao`、`ui/screens/skills` | 已有安装/解析/启用；缺自生成、隔离测试、版本回退与授权策略 |
| 子代理 | `agent/subagent`、`ui/screens/subagent` | 可作方案里“临时组织专业智能体”的基础 |
| 内联 HTML/CSS/JS | `agent/widget/*`（`show_widget` 工具）、`ui/components/chat/InlineWidget*` | 能运行交互片段；**不持久化**，没有作品库、版本、数据保存、侧栏入口 |
| 页面导航 | `ui/navigation/AppRoute.kt`、`ui/app/AgentAppShell` | 没有「作品」「成长」「进化」入口 |
| 设备与手机能力 | `agent/phone`、`agent/accessibility`、`agent/device`、`ui/screens/permissions`、`agent/root`、`agent/virtualdisplay` | 本机能力完整；缺设备实体、小乐 Link 配对、授权撤销、远程连接 |
| 云同步 | `data/sync/CloudSyncEngine.kt`、`SyncCrypto.kt`、`SyncMerge.kt` | 账号云端加密同步，不是端到端设备同步，不能直接当主脑↔Link 通道 |
| 本地服务 | `agent/localserver/LocalChatServer.kt` | 本机 OpenAI 兼容聊天服务，不是设备配对 |
| 审批基础 | `agent/approval/AgentApprovalGate.kt`、`ApprovalPolicy.kt` | 可承载方案里的“单独授权”规则 |
| 备份 | `data/repository/backup/EtaBackupRepository.kt` | 可作为“主脑换机先备份”的基础 |

## 3. 差距清单（按方案条目）

| 方案条目 | 现状 | 缺失 |
| --- | --- | --- |
| 身份与人格（自我认识、关系、局限、目标） | 角色卡/人设/lore 已有 | 小乐自身身份模型、用户可查看纠正的“自我”页面 |
| 统一记忆（七类记忆、来源区分、版本、纠错、遗忘） | 单文本 MEMORY.md 类存储 | 分类、来源（用户陈述/工具观测/模型推断）、版本、纠错、遗忘、角色私有记忆隔离 |
| 长期目标（验收条件、已完成、未解决、下一步） | 会话内 `AgentGoal`/`AgentPlanStep` | 跨会话长期目标、验收条件字段、进度汇总入口 |
| 作品空间（项目、版本、试玩、源码、导出、恢复旧版、作品数据保留） | 内联 widget | 作品模型、版本存储、作品库页面、对话卡片、作品数据存储与升级保留 |
| 对话流中的作品/任务/成长 | 无 | 三类事件的对话卡片与状态联动 |
| 侧栏「作品」「任务」「成长」 | 无（`AppRoute` 无对应项） | 三个常驻入口及页面；与对话流共用同一数据源 |
| 三端（主脑 / 小乐 Link / 电脑扩展） | 无 | Link 客户端、设备注册与配对、端到端加密连接、缓存与待发消息、重连按任务标识核对 |
| 多会话与并发、冲突规则 | 分支与并行会话已有部分 | 任务标识、基于版本的提交、保留两份成果与冲突界面、禁止静默覆盖 |
| 主脑换机交接 | 备份 | 验证新机、交接主脑权、旧机停用调度 |
| Aether 机制（任务复盘、经验筛选、反思、设备选择、治理） | 无（关键词零命中） | 全部需在 Kotlin 中重新实现；每项先定义输入、预期结果、失败样例 |
| 成长空间（来源、适用条件、证据、复用记录、版本、撤销） | 无 | 经验记录模型、任务结束时写入、验证与复用统计、撤销在对话/后续任务生效 |
| 技能自生成（脚本/工作流/插件、隔离测试、授权启用、上一可用版本） | 技能安装已有 | 生成、隔离测试、启用授权、版本与回退 |
| 核心系统自改 + 进化实验室 | 无 | 隔离副本、对照样例、反例、预算、差异展示、确认替换、失败恢复 |
| 行为模式与资源模式（助手/伙伴/自主、节能/日常/自主） | 审批与权限基础 | 模式设置、费用/电量/流量/时长上限、免打扰与频率限制、隐私对话限制 |
| 三端验收组合（单手机、双手机、手机+电脑、多设备） | 无 | 验收脚本、设备环境记录、真机复测记录 |
| 升级继承（旧数据升级到新版本并核对、兼容回退） | 备份/恢复基础 | 版本化数据迁移、兼容检查、升级后新数据保全 |

## 4. 单手机优先的实施顺序

方案第 7 节：先完成主脑、创作、学习和对话交互，再开发小乐 Link；先定对话流与侧栏结构，单手机跑通后再统一视觉。

| 阶段 | 内容 | 落点 |
| --- | --- | --- |
| S0 基线与映射 | 把本文入口映射补进文档；建立能力清单与验收记录模板；确定版本序列（3.1.x 续编或按方案另起） | 本文件、`docs/XIAOLE_AI_AGI_PLAN.md` 入口表 |
| S1 作品空间 | 作品模型与版本存储；`show_widget` 升级为可保存的作品；对话卡片（标题/版本/打开）；侧栏「作品」（试玩、源码、导出、恢复旧版、回到原对话）；作品数据持久化 | `agent/widget`、新 `data` 作品库、`ui/components/chat`、`AppRoute` |
| S2 任务空间 | 统一任务标识与状态；执行设备（单机=本机）；进度、详情、补充要求、待确认、停止、失败恢复；侧栏「任务」 | `agent/goal`、`ConversationTaskStore`、`AgentRuntimeService` |
| S3 成长空间 | 经验记录（来源、适用条件、证据、复用、版本、撤销）；任务结束写入记录；对话内提示（待验证/已验证/已撤回）；侧栏「成长」 | 新 `agent/learning`、`data` 经验库、`AppRoute` |
| S4 单手机验收 | 原创跳跃游戏全流程：生成 → 自动运行 → 检查触控与画面 → 修复 → 试玩 → 改关卡 → 回退版本 → 重启 → 新会话继续 → 断网打开缓存作品；记录实际输出、版本历史、任务记录 | 验收脚本与记录 |
| S5 进化实验室（单机）+ 升级继承 | 记忆召回对照实验：隔离副本、对照样例、反例、预算、确认替换、失败恢复；旧数据升级核对与回退 | 新 `agent/evolution`、备份/迁移 |

完成 S0–S4 后才进入：S6 小乐 Link（双手机）、S7 电脑扩展（手机+电脑）、S8 多设备（并发/掉线/冲突/主脑换机），最后用四组合复核。

## 5. 待定事项

1. **版本序列**：方案写 4.0.0 / 2026112501，当前是 3.1.1 / 2026121901，且 `versionCode` 规则是 yyyyMMdd+序号；需要确定“V1.0 产品版本”与 Android 工程版本如何对应。
2. **Aether**：方案要求“逐项在 Kotlin 中实现”，Aether 源码不在本仓库，需确认是否作为参考实现放入工作区。
3. **旧实现参考**：本机 `~/xiaole-ai.zip` 含 `ai/xiaole/app/...` 旧源码（含 `MemoryReflectService`、`ProviderClientFactory`、备份 Aether 依据等）。是否允许解压对照参考。
4. **品牌**：方案正文称「小乐 AI / 小乐 Link」，当前 `AGENTS.md` 产品文案基线是 `xiaole-ai`；最终对外名称以哪份为准。

## 6. 实现进度（2026-12-23）

按 S1 → S2 → S3 → S5（首项实验）的顺序推进，全部代码已通过 `:app:compileDebugKotlin` 编译，`scripts/check-i18n.py` 0 错误。尚未真机验收。

| 阶段 | 已实现 | 尚未实现 |
| --- | --- | --- |
| S1 作品空间 | 作品/版本/作品数据存储；`show_work`、`works_list`、`work_read`、`check_work`；作品卡片；侧栏「作品」列表（显示当前版本）；WebView 播放器（独立子域、离线）；源码查看、恢复旧版、切换到最新版、ZIP 导出、继续修改；`base_version` 冲突保护且保留冲突候选为独立作品；localStorage 镜像到 `work_data` 并随备份恢复 | 无（检查脚本直接改 localStorage 不镜像） |
| S2 任务空间 | 侧栏「任务」：会话目标/计划、一次性请求记录（runId 即任务标识）、待审批与接管；任务详情页（目标、计划步骤、暂停/恢复/清除、回到对话）；失败请求点按把原请求填回输入框；记录结果预览与耗时 | 自动重跑；远程设备任务执行 |
| S3 成长空间 | 经验库（候选/已验证/已撤回、条件、依据、复用、版本）；`experience_write`/`experience_list`；侧栏「成长」管理页；已验证经验按条件注入上下文 | 对话内的成长提示卡片 |
| S5 进化实验室 + 升级继承 | 记忆召回排序实验：隔离副本、构造样例、反例、held-out、基线/候选对照、确认采用与恢复基线；整库备份已含作品与作品数据、经验、结构化记忆、任务记录、会话目标、定时任务、技能注册表与技能文件 | 主脑换机交接；权限与外观等偏好备份 |
| 其它 | 身份与人格（自我认识，用户编辑并注入）；行为/资源模式；隐私对话（不学/不记/不同步 + 服务商范围限制）；结构化记忆七类/三来源/纠错/遗忘 + 管理页 + 备份；设备登记与离线配对码（邀请二维码 + 确认码、逐项授权、撤销） | 多端传输与执行（Link 客户端、加密连接、电脑扩展、多设备调度、主脑换机交接）；主动行为；模型费用/电量/流量/时长数值上限 |

单手机验收步骤见 `docs/XIAOLE_AI_SINGLE_PHONE_ACCEPTANCE.md`。

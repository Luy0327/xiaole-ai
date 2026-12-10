# 小乐 UI 深度升级改造方案

- 日期：2026-12-10
- 输入：`XIAOLE_UI_INVENTORY.md`（当前 48 路由盘点 + §9 缺口）、`XIAOLE_VISUAL_MOTION_SPEC.md`（琉光 Lumen Glass v2，唯一视觉基线）
- 性质：改造方案，不是代码。涉及删除的路由/文件在 §8 列清单，**确认后再动代码**。
- 原则：不做向下兼容——被合并的旧路由、旧页面、旧字符串直接删除，所有调用点（含通知 PendingIntent、快捷入口）改指新路由。

---

## 0. 结论速览

| 维度 | 现状 | 改造后 |
| --- | --- | --- |
| 主导航路由 | 48 | **28**（删 30、增 10；27 个页面实现，`ModelProviderNew` 与 Detail 共用） |
| 一级入口 | 侧栏工作台 6 项 + 设置内十余项，分散 | 侧栏 **6 个枢纽**：任务 / 角色与陪伴 / 记忆 / 能力与扩展 / 工作台(Linux) / 设置 |
| 确认对话框 | 47 个 `GlassDialog` | 可撤销操作改为「灵动提示 + 撤销」，预计剩 **≤20 个**（仅不可逆或有填写内容的） |
| Toast | 67 处 `Toast.makeText` | 全部替换为 v2 §9.13 灵动提示，0 处系统 Toast |
| 新增关键功能 | — | 首启引导、全局搜索、模型分配中心、消息/任务分享、备份向导、用量统计、系统入口（磁贴/快捷方式/小部件） |
| 动效 | 有玻璃、渐进顶栏、流光、Orb（仅语音） | 全局 Orb、共享元素转场、液态分段、数字滚动、骨架屏、完成/批准反馈等 **24 项**，带三档动效等级与降级 |

---

## 1. 合并：相同功能两个界面 → 一个

### 1.1 人物记忆重复：`Memory` 结构化人物 ⟷ `CompanionPersonMemory`

- **问题**：`Memory` 已有「结构化人物事实、来源/更新时间、结构化人物编辑」；`CompanionPersonMemory` 又做一遍人物搜索、排序、人物卡、编辑/移除。同一份人物数据两个入口、两套编辑器。
- **方案**：`Memory` 增加「人物」分段，吸收人物卡、权重条、纪念日、排序、回忆测试；人物详情统一用一个底部面板。删除 `CompanionPersonMemory` 路由。
- 陪伴页只保留「最近被提起的人」横向卡片，点开即同一人物面板。

### 1.2 角色记忆重复：`CharacterMemory` ⟷ `Memory` 的角色范围

- **问题**：`Memory` 已支持「助手/角色记忆范围」切换，`CharacterMemory` 又是单角色记忆纯文本编辑。
- **核实**：角色记忆是独立存储（`CharacterMemoryRepository`，每角色一份 Markdown，供角色扮演上下文与 `CharacterMemoryTools` 使用），但 `AgentMemoryStore.kt:544` 已能在 `Memory` 的角色范围内调用 `CharacterMemoryRepository.replaceAll` 编辑它——两页编辑的是同一份数据。
- **方案**：不迁移数据。`Memory` 角色范围内以「角色笔记」卡片原地编辑该 Markdown（沿用 `replaceAllIfRevision` 防并发覆盖）；角色详情的「记忆」入口改为跳 `Memory(scope = character:{id})`。删除 `CharacterMemory` 路由与 `CharacterMemoryScreen`。

### 1.3 模型选择分散 5 处 → 「模型分配」中心

- **问题**：`ConversationTitleSettings`、`AssistantOverlaySettings` 两个整页只为选一个模型+推理力度；计划任务、子代理、主对话又各有一套选择器（`GlassBottomSheet` 10 个里有 6 个是模型选择）。
- **方案**：新页 `ModelAssignment`：一张列表列出所有「用模型的角色」——主对话、对话标题、助理浮窗、计划任务默认、子代理默认、生图——每行显示当前模型/力度/「跟随主模型」，点开统一的 `AgentModelPicker` 面板。
- 删除 `ConversationTitleSettings`、`AssistantOverlaySettings` 两个路由；浮窗的外观/预览项并入 §2.3 的浮窗设置区。

### 1.4 权限三处 → 「系统健康」

- **问题**：`Permissions`（权限清单）、`SystemDiagnostics`（又一份权限诊断+运行时）、`SystemEnhance`（Root/Xposed），三页内容大量交叉，且设置首页、能力详情还各显示一部分权限状态。
- **方案**：单页 `SystemHealth`，顶部健康环（正常/需处理/不可用 三数，带图标+文字+颜色三重编码），下分三段：权限、运行时与执行器、Root/Xposed 增强。每项「修复」直达系统设置页，返回后自动重检并以数字滚动更新。
- 删除 `Permissions`、`SystemDiagnostics`、`SystemEnhance` 三路由，新增 1 个。

### 1.5 Provider 添加两套入口

- **问题**：`ModelProviders` 有「新增兼容 OpenAI/Anthropic/Gemini」，`CommunityCatalog` 又是一个独立目录页，用户需要先理解两者区别。
- **方案**：`ModelProviders` 的「添加」改为一个底部面板：上方三种协议模板，下方内嵌社区目录搜索结果（同一搜索框）。点目录条目时，面板内部推进到条目详情与导入确认（同一面板内页切换，不叠第二层面板），返回键退回列表。删除 `CommunityCatalog` 与 `CommunityCatalogProvider` 两个路由。

---

## 2. 合并：一个功能被拆成多个界面 → 一个

### 2.1 任务：`TaskInbox` + `ScheduledTasks` → 「任务」

- 一个 `Tasks` 页，液态分段：**进行中 · 待决定 · 计划 · 历史**。计划分段即原 `ScheduledTasks`（含快速开始预设、权限修复条）。
- 「新建」统一一个按钮：底部面板选「立即执行 / 定时 / 周期」，后两者进入 `ScheduledTaskEditor`。
- 侧栏只留一个「任务」入口，角标 = 待决定数（数字滚动）。

### 2.2 任务详情 + 决策详情 → 一个详情

- **问题**：`DecisionDetail` 是独立页，处理后返回聊天而非任务详情（返回链路断）。
- **方案**：决策作为 `TaskDetail` 内的置顶「待你决定」卡；允许/拒绝/理由/修改指令都在原地展开完成。队列有多个决定时卡片可左右滑切换（带页码点）。聊天内的决策卡「查看详情」也打开 `TaskDetail` 并滚动定位到该决定。
- 删除 `DecisionDetail` 路由，返回链路问题随之消失。

### 2.3 语音 4 页 → 1 页

- `SpeechSettings`（只是两个入口+一个开关）、`SpeechRecognition`、`SpeechSynthesis`、`SpeechOss` 合为 `Speech`：分组卡片「识别」「朗读」「浮窗与唤醒」，对象存储放在「识别」组的高级折叠区，仅当所选 ASR 为文件识别模式时显示（已核实：OSS 只被 `agent/voice/asr/` 下的 `SpeechOssUpload`、`FileSpeechRecognition` 使用，TTS 不用）。
- 试听按钮常驻在朗读组标题右侧，播放时变波形。
- 删除 3 个路由。

### 2.4 生图 2 页 → 「图像工作室」

- `ImageGenGallery` 为主页面（网格 + 底部输入条，直接在图库里生成新图——当前图库不能生成是缺口），`ImageGenSettings` 降为右上齿轮进入的子页（保留独立页面：693 行、服务/连接/默认值多组表单，放面板会过长）；删除其中「本地图片」分组，图库已是主页面。已核实图库目前只有浏览/删除，没有生成入口。
- 预览采用共享元素放大；长按多选批量删除/分享。

### 2.5 角色：详情 / 编辑 / Persona 分散

- `CharacterDetail` 与 `CharacterEditor` 合为一页，顶部 Hero（头像取色→身份色极光），分段「资料 · 世界书 · 记忆」；右上「编辑」切换为原地编辑态（字段从文本变输入框，液态过渡），保存/放弃在悬浮条。新建角色 = 空白详情直接进入编辑态。
- `CharacterPersona`（几个文本框）改为 `Characters` 页顶部「我」卡片点开的底部面板。
- 删除 `CharacterEditor`、`CharacterPersona` 两路由。

### 2.6 陪伴 4 页 → 1 页

- `CompanionOverview`（只是跳转卡片）、`CompanionLife`、`CompanionRelationships` 合为 `Companion`，分段「今天 · 关系 · 回忆」：
  - 今天：状态环（睡眠/精神/情绪/疲劳）、今日计划勾选、日记/梦境时间线
  - 关系：资料、主动联系策略、安静时段、纪念日、联系记录
  - 回忆：最近人物（点开 §1.1 人物面板）、创作与一起完成入口
- 删除 3 个旧路由，新增 1 个（`CompanionPersonMemory` 已在 §1.1 删除）。

### 2.7 Linux 5 页 → 「工作台」3 页

- `LinuxFiles`（只读）与 `Workspace`（工作区）是同一种文件浏览，合为 `Files`：顶部根切换「工作区 · Linux · 共享目录」，共享目录映射管理（原 `SharedFolders`）在「共享目录」根下以列表头操作出现。
- `LinuxEnvironment` 保留，但入口从终端顶栏的状态胶囊进入（显示发行版+就绪状态）。
- 结果：`Terminal`、`Files`、`LinuxEnvironment`；删除 `LinuxFiles`、`Workspace`、`SharedFolders`。

### 2.8 扩展：`Skills` / `McpServers` / `Subagents` / `WebToolsSettings` → 「扩展」

- 四者都是「给 Agent 加能力的外挂」，合为 `Extensions`，分段「Skills · MCP · 子代理 · 网络工具」。
- `McpServerDetail` 保留为详情页；子代理编辑沿用底部面板。
- 删除 `Skills`、`McpServers`、`Subagents`、`WebToolsSettings` 四路由，新增 1 个。

### 2.9 能力：`Capabilities` + `Autonomy`

- 自治策略是能力的「授权维度」，单独成页导致用户要在两页间来回。`Capabilities` 顶部放 §3.3 的三档总控和健康环，每张能力卡右侧显示该域「自动/确认」状态；逐域规则和例外进入 `CapabilityDetail` 的「授权」区。
- 删除 `Autonomy` 路由。

---

## 3. 升级：功能差点火候

| # | 对象 | 现状问题 | 升级 |
| --- | --- | --- | --- |
| 3.1 | 删除/清空类操作 | 47 个确认对话框，打断感强 | 可恢复操作（删会话、删消息、删单张图、移除技能、移除人物）改为立即执行 + 灵动提示「已删除 · 撤销」5 秒；只有不可逆（清空记忆、清空图库、删 provider、导入覆盖）保留对话框 |
| 3.2 | Toast | 系统 Toast 样式不可控，67 处 | 统一 `DynamicToast`：从顶部灵动岛位置展开，图标+文字+可选动作，状态色编码；支持排队合并 |
| 3.3 | 自治策略 | 只有逐域开关 + 三个快捷按钮 | 三档总控「每次确认 · 智能判断 · 完全自主」，有逐域自定义时显示第四态「自定义」；切换前若会覆盖例外，列出受影响项再确认 |
| 3.4 | 任务收件箱状态 | 只有颜色圆点 | 状态图标 + 文字 + 颜色三重编码；运行中行带细进度光带；待决定行左侧身份色竖条 |
| 3.5 | 终端命令块 | 复制/重输只能长按 | 每块右上可见「⋯」；长按保留；退出码非 0 时块边缘裂纹光（v2 §7.15） |
| 3.6 | 能力中心 | 无总览、无示例 | 健康环 + 每卡「你可以这样说」示例，点示例直接带入聊天输入框 |
| 3.7 | 外观设置 | 无预览、无动效/玻璃控制 | 顶部实时迷你聊天预览；新增 动效（完整/简化/关闭）、玻璃强度、降低透明度、字号；不支持的项显示原因 |
| 3.8 | 数据备份 | 直接导出/导入，结果只有 Toast | 三步向导：选范围（会话/记忆/角色/任务/设置，显示条数）→ 导入时预览清单与冲突 → 进度环 + 结果页（条数、文件位置、打开/分享） |
| 3.9 | MCP 添加 | 填完即存，无连接反馈 | 保存前自动测试连接，成功后展示发现的工具数（数字滚动）；失败原地显示错误 |
| 3.10 | 首页空态 | 固定 4 条建议 | 按时间问候 + 下一计划任务卡 + 最近未完成任务 + 能力示例轮换；无数据时保持极简 |
| 3.11 | 聊天输入胶囊 | 外沿点击不聚焦 | 整个胶囊点击即聚焦输入 |
| 3.12 | 会话侧栏 | 工作台入口 6 项 + 会话混排 | 顶部 6 枢纽图标网格（2×3，带角标），下方会话；会话支持左滑置顶/删除（删除走撤销） |

---

## 4. 新增：缺少的关键功能

| 优先级 | 功能 | 说明 |
| --- | --- | --- |
| P1 | **首次启动引导** | 冷启动 Logo 动画衔接 → 三页能力介绍（看屏、代操作、记忆），视差卡片 → 模型配置（直达 provider 添加面板，可跳过）→ 权限一次性体检 → 进入首页。仅首启出现，设置中可重看。 |
| P1 | **全局搜索** | 侧栏顶部搜索升级为全局：会话、消息内容、任务、记忆事实、角色、设置项、能力，一个结果列表按类型分组；设置项结果点击直达并高亮脉冲定位。顺带解决「设置无搜索」。 |
| P1 | **模型分配中心** | 见 §1.3。 |
| P1 | **消息分享与更多菜单** | 助手回复操作行加「分享」（文本/长图）和「⋯」菜单（复制 Markdown、朗读、分支、删除、统计）；长按消息打开同一菜单（v2 §9.11 上下文菜单）。 |
| P2 | **任务报告分享** | 完成态任务 Hero 下「分享报告」：结果 + 时间线摘要生成 Markdown/长图。 |
| P2 | **用量统计** | 已有逐条 token/缓存/耗时数据，缺汇总：设置 → 用量，按日/模型/provider 的 token 与费用估算，柱状图 + 数字滚动。 |
| P2 | **系统入口** | 快捷设置磁贴（唤起浮窗）、App Shortcuts（新对话/终端/任务）、桌面小部件（待决定数 + 下一计划任务）。均跳新路由。 |
| P2 | **Agent 快速切换** | 点击顶栏头像弹出角色列表（最近使用置顶）；首页 Orb 左右滑动切换为快捷方式。不做长按环形切换器（隐藏手势，发现性差）。 |
| P3 | **离线/网络状态** | 顶栏下方细条提示离线，恢复时极光涌动一次后消失；离线时发送的消息进入队列并标记。 |

---

## 5. 新增：动画与动效

所有动效只用 v2 §6 的 Spring/时长 Token，不新增私有参数；受 §5.4 动效等级控制。

### 5.1 全局

| # | 动效 | 场景 | v2 依据 |
| --- | --- | --- | --- |
| M1 | **全局 Orb** | 首页空态大号、任务 Hero 中号、语音浮窗（已有），同一 `OrbState`（空闲/聆听/思考/执行/等待决定/完成/错误）。消息头不放 Orb，改为头像外圈状态环，避免长列表多实例渲染 | §8 |
| M2 | **容器变形转场** | 列表卡片 → 详情（任务、角色、能力、MCP、provider），卡片展开为页面，返回收回原位 | §11.2、§7.1 |
| M3 | **预测性返回** | 所有页面跟手缩小+圆角增大，松手景深后退 | §11.5、§7.12 |
| M4 | **液态分段指示器** | 本方案新增的 10 处分段控件统一使用；切换时指示器拉伸融合 | §9.3、§7.1 |
| M5 | **数字滚动** | 角标、健康环数、工具数、token 数、备份条数 | §7.9 |
| M6 | **骨架屏 + 模糊入场** | 所有列表首屏加载；数据到达后逐行模糊入场（错峰 30ms，最多 8 行） | §9.16、§7.10 |
| M7 | **灵动提示** | 替代 Toast，从顶部展开/收回，撤销按钮带倒计时环 | §9.13 |
| M8 | **弹性边缘** | 所有滚动列表过度滚动 | §7.14 |
| M9 | **锚定变形弹层** | 底部面板与菜单从触发元素位置变形而出 | §7.1、§9.9 |
| M10 | **触摸光 + 按压回弹** | 所有玻璃按钮与卡片 | §7.4 |

### 5.2 聊天

| # | 动效 | 说明 |
| --- | --- | --- |
| M11 | 发送变形 | 输入胶囊中的文字收缩飞入新消息气泡，气泡从胶囊位置液态生成 |
| M12 | 流式文字 | 已有流光文字；补「段落模糊入场」，代码块出现时镜面扫光一次 |
| M13 | 工作过程时间线 | 步骤逐个点亮，连接线随进度生长；工具成功打勾描边动画，失败裂纹光 |
| M14 | 决策卡 | 出现时极光涌动提醒；允许 → 粒子火花 + 卡片收起为一行回执；拒绝 → 灰化下沉 |
| M15 | 图片 | 生成中折射涟漪占位，完成圆形揭示；点击共享元素放大到查看器 |

### 5.3 各枢纽

| # | 动效 | 说明 |
| --- | --- | --- |
| M16 | 任务行状态切换 | 运行中 → 完成：进度光带填满后转为对勾，行高度平滑变化 |
| M17 | 撤销删除 | 行左滑删除时折叠收起，撤销时反向展开回原位 |
| M18 | 角色卡 | 网格卡片倾斜视差（陀螺仪，可关闭）；详情 Hero 身份色极光缓慢流动 |
| M19 | 编辑态切换 | 角色/记忆原地编辑：文本 → 输入框液态变形，保存悬浮条从底部弹出 |
| M20 | 健康环 | 进入时三段弧依次生长；修复成功后对应段颜色过渡 + 数字滚动 |
| M21 | 陪伴状态环 | 睡眠/精神/情绪/疲劳四环呼吸式微动，数值变化时弹簧过渡 |
| M22 | 终端 | 光标呼吸闪烁；新输出淡入；命令结束时块边缘按退出码一次性扫光（成功）或裂纹光（失败） |
| M23 | 设置搜索定位 | 跳转后目标设置项背景身份色脉冲 2 次 |
| M24 | 首启引导 | Logo 由光点融合成形 → 页间视差滑动 → 完成时圆形揭示进入首页 |

### 5.4 动效等级与降级

- 外观设置新增「动效」：**完整 / 简化 / 关闭**。简化：保留转场和状态反馈，去掉倾斜视差、粒子、极光流动、扫光；关闭：所有位移动效改为 ≤150ms 透明度过渡。
- 跟随系统「移除动画」与「降低透明度」；低端机（v2 §14.2 预算判定）默认简化。
- 每项动效必须有静态等价信息（状态不能只靠动画表达）。

---

## 6. 改造后信息架构（26 路由）

```
对话
└── Chat（+ 独立浏览器 Activity）
任务
├── Tasks（进行中 · 待决定 · 计划 · 历史）
├── TaskDetail（含决策）
└── ScheduledTaskEditor
角色与陪伴
├── Characters（含「我」Persona 面板）
├── CharacterDetail（资料 · 世界书 · 记忆入口；编辑态内嵌）
└── Companion（今天 · 关系 · 回忆）
记忆
└── Memory（事实 · 人物 · 来源 · 审计；范围：助手/各角色）
能力与扩展
├── Capabilities（三档总控 + 健康环）
├── CapabilityDetail（含授权规则）
├── Extensions（Skills · MCP · 子代理 · 网络工具）
├── McpServerDetail
├── ImageStudio
└── ImageGenSettings
工作台
├── Terminal
├── Files（工作区 · Linux · 共享目录）
└── LinuxEnvironment
设置
├── Settings（+ 设置搜索并入全局搜索）
├── AppearanceSettings（预览 + 动效/玻璃）
├── ModelAssignment
├── Speech
├── DataBackup（向导）
├── Usage（新增）
├── SystemHealth
├── ModelProviders（添加面板内含社区目录）
├── ModelProviderDetail
└── ModelProviderNew（与 Detail 共用页面）
新增：Onboarding（首启，不在侧栏）
```

计数：1+3+3+1+6+3+10 = 27，加 Onboarding = **28 路由**。

---

## 7. 分期

| 期 | 内容 | 理由 |
| --- | --- | --- |
| P0 | `DynamicToast` 与撤销机制、液态分段组件、骨架屏、数字滚动（基础组件）；§1.3 模型分配、§2.3 语音、§1.4 系统健康 | 先有组件，后面合并页都复用；这三组合并纯设置类，风险最低 |
| P1 | §2.1/2.2 任务与决策合并、§3.4 收件箱三重编码、§4 首启引导、全局搜索、消息分享菜单、全局 Orb（M1） | 主路径体验；修复决策返回链路 |
| P2 | §2.5/2.6/1.1/1.2 角色·陪伴·记忆合并；§2.8/2.9 扩展与能力；§3.3 三档总控；§3.6、§3.9 | 数据模型交叉多，需先确认存储归属 |
| P3 | §2.7 工作台、§2.4 图像工作室、§1.5 provider 添加；§3.7 外观预览、§3.8 备份向导、用量统计、系统入口 | 独立模块，可并行 |
| 持续 | M2–M24 动效随各期页面落地；每期结束做设备截图复核（三种尺寸 × 亮/暗 × 字体 1.0/1.3 × 动效三档） | v2 §15.3 验收 |

每期验收：被合并路由在全仓库无引用（含通知 Intent、字符串资源三语言）；无系统 Toast 残留；新页面满足 v2 §14 无障碍（触控 ≥48dp、TalkBack 标签、状态三重编码）。

---

## 8. 待删除清单（需确认后执行）

| 删除路由 | 并入 | 需同步清理 |
| --- | --- | --- |
| `CompanionPersonMemory` | `Memory` 人物分段 | 页面文件、人物详情面板去重、相关字符串 |
| `CharacterMemory` | `Memory` 角色范围 | 若为独立存储需迁移数据（**待确认存储结构**） |
| `ConversationTitleSettings`、`AssistantOverlaySettings` | `ModelAssignment` | 两套模型面板宿主 |
| `Permissions`、`SystemDiagnostics`、`SystemEnhance` | `SystemHealth` | 设置首页、能力详情中重复的权限状态块 |
| `CommunityCatalog`、`CommunityCatalogProvider` | `ModelProviders` 添加面板（面板内二级页） | `CommunityCatalogScreens.kt` 改为面板内容 |
| `ScheduledTasks`、`TaskInbox` | `Tasks` | 侧栏两个入口、计划任务通知 Intent |
| `DecisionDetail` | `TaskDetail` | 聊天决策卡跳转、决策通知 Intent |
| `SpeechSettings`、`SpeechRecognition`、`SpeechSynthesis`、`SpeechOss` | `Speech` | — |
| `ImageGenGallery` | `ImageStudio` | — |
| `CharacterEditor`、`CharacterPersona` | `CharacterDetail` / `Characters` | — |
| `CompanionOverview`、`CompanionLife`、`CompanionRelationships` | `Companion` | 陪伴主动联系通知 Intent |
| `LinuxFiles`、`Workspace`、`SharedFolders` | `Files` | — |
| `Skills`、`McpServers`、`Subagents`、`WebToolsSettings` | `Extensions` | — |
| `Autonomy` | `Capabilities` / `CapabilityDetail` | — |

另随改造删除：被撤销机制替代的确认对话框、所有 `Toast.makeText` 调用、合并后不再使用的字符串资源（三语言成套）。

### 已定决策（2026-12-10）

1. **语音对象存储**：只服务文件式语音识别 → 放「识别」高级折叠区，按识别模式显隐（§2.3）。
2. **角色记忆**：独立 Markdown 存储，但 `Memory` 已能编辑同一份 → 不迁移数据，直接删重复页（§1.2）。
3. **首启引导**：做。压到 3 步以内、全程可跳过：能力介绍 1 页 → 模型配置（可跳过）→ 权限体检（只列不强求）。理由：没配模型时首页无法工作，这是新用户第一道坎。
4. **全局 Orb**：做，限定 3 处（首页空态、任务 Hero、语音浮窗）；消息头用头像状态环；切换角色用可见列表，不做长按环（§5 M1、§4）。
5. **社区目录导入**：改为「添加服务商」面板内的二级页，删两个路由（§1.5）。
6. **生图设置**：保留独立页，去掉其中的本地图片分组（§2.4）。

确认删除后按 §7 从 P0 开始改代码。

### 已知测试失败（2026-12-10 记录，待修）

`:app:testDebugUnitTest --tests 'ai.xiaole.app.ui.*'`：561 个用例，3 个失败，均在记忆模块（`AgentMemoryStore.kt` / `AgentMemoryScreen.kt` 未提交改动范围内），与首启引导、长按菜单无关：

1. `AgentMemoryScreenScopeTest > roleScopeShowsFactsWithoutLeakingCharacterStoryMemory`（:101）：角色范围页面出现含 "Character story memory" 的文本，角色剧情记忆泄漏到事实列表。
2. `AgentMemoryStoreScopeTest > staleClearAuditCompletionDoesNotRefreshOrReplaceCurrentConversationState`（:61）：会话切换后旧的清空审计完成仍触发刷新，会话读取期望 2 次实际 4 次。
3. `AgentMemoryStoreScopeTest > staleProposalFailureDoesNotRefreshOrReplaceCurrentConversationState`（:83）：旧的接受提议失败仍触发刷新，期望 2 次实际 4 次。

推测：过期完成判断（`memoryWriteCompletionIsCurrent`）之外仍有无条件 refresh 路径；角色范围过滤未排除剧情记忆。P2 记忆合并时一并修复。

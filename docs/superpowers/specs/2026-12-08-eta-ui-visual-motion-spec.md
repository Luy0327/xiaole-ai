# 小乐 AI（Eta 基底）长期界面视觉、UI 与动效规范

- 状态：长期约束（与主设计稿 `2026-12-06-eta-ui-deep-rework-design.md` 并行生效）
- 日期：2026-12-08
- 适用范围：小乐 AI（Jetpack Compose + Miuix + HyperOS 4 玻璃架构）所有新增、深改与重构页面及组件。
- 对应源码：`Ui2Tokens.kt`、`Ui2Metrics.kt`、`Ui2ThemeVariant.kt`、`AgentAppTheme.kt`、`XiaoleFonts.kt`、`StatusColors.kt`、`GlassBackdrop.kt`、`docs/UI_COMPONENTS.md`。

## 1. 核心审美基调与严格反模式（红线禁令）

### 目标气质
- **原生系统级克制（System Utility + Editorial Calm）**：像精心打磨的系统工具与私人工作台，而不是营销落地页或 AI 概念演示。
- **靠排版与留白建立层级，不靠装饰**：主次关系通过字号、字重、对比度、间距与对齐建立，而不是靠投影、描边、渐变底色或多重卡片嵌套。
- **安静、整齐、可预测**：同屏元素对齐同一网格与基线；同一类条目保持一致高度、内边距、圆角与信息槽位。

### 严禁出现以下视觉反模式（发现即视为不合格）
1. **禁止廉价网红 APP 风格**：禁止大面积彩虹渐变、紫蓝赛博霓虹、炫光 AI 边框、悬浮流光徽章、呼吸光晕装饰、营销 banner 式头图。
2. **禁止五颜六色**：禁止给每个功能/分组/标签分配不同高饱和彩色底板；严禁同屏出现超过 2 种高饱和强调色。
3. **禁止到处发光与滥用毛玻璃**：禁止给普通卡片加外发光、彩色阴影、渐变描边或全屏实时模糊。玻璃材质仅限规定浮层与顶栏过渡。
4. **禁止卡片堆成一团**：禁止「卡片套卡片」（嵌套上限为 1 层）；禁止把本该属于同一分组的列表项拆成十几张互不相连的独立悬浮小卡片；禁止无逻辑地塞满圆角药丸（Chip/Badge）造成视觉噪音。
5. **禁止大小参差不齐**：禁止同排按钮高度不一、同组卡片宽窄错位、左右边距不统一、随意写死 `10.dp` / `13.dp` / `15.dp` 等非网格数值。
6. **禁止虚假信息与过度设计**：禁止没有数据源的进度百分比、假“正常”状态、装饰性假开关、无意义的图标堆砌与自嗨式动效。

## 2. 色彩与材质纪律（绑定 `Ui2Tokens.kt` 与 `AgentAppTheme.kt`）

### 2.1 严格使用既有六变体令牌，禁止页面内硬编码色值
所有非动态取色界面必须从 `LocalUi2ColorTokens.current`（或映射到它的 `MiuixTheme.colorScheme`）取色，覆盖 6 套变体：
- **温暖族（Warm）**：
  - 浅色：`bgPage #FAF7F4` / `surface1 #FFFFFF` / `primary #B44A2E` / `textPrimary #292524` / `textSecondary #6E6560`
  - 深色：`bgPage #1C1917` / `surface1 #252120` / `primary #F09077` / `textPrimary #F5F0EB` / `textSecondary #A8A29E`
  - 夜间舒适档：`bgPage #141210` / `surface1 #171413`（仅压低背景与表面亮度，文字与功能色不变）
- **专业族（Professional）**：
  - 浅色：`bgPage #F5F6F7` / `surface1 #FFFFFF` / `primary #356B6A`
  - 深色：`bgPage #16181B` / `surface1 #1E2226` / `primary #6BA8A6`
  - 夜间舒适档：`bgPage #101214` / `surface1 #14181B`
- **功能色（克制低饱和）**：
  - 浅色：`success #3F6B47` / `warning #8A5A12` / `danger #A03A32` / `info #3A5A75`
  - 深色：`success #7FA88A` / `warning #D4A852` / `danger #E07868` / `info #8AA5BF`

### 2.2 色彩使用比例与角色铁律
- **90 / 8 / 2 配比**：90% 以上为中性底色与表面（`bgPage` / `surface1`），8% 为文字与细微结构（`textPrimary` / `textSecondary` / `borderSubtle`），≤ 2% 为主强调色与状态色。
- **三类色分离**：填充用 `primaryFill`，压在填充上的文字用 `onPrimary`，文字/图标/描边用 `primaryContent`；`brand` 与 `accentWarm` 严禁用于任何正文或功能文字。
- **交互态透明叠加**：按压 `statePressed`（12%）、选中 `stateSelected`（8%）、错误底 `stateError`（12%）、禁用图形 `stateDisabledGraphic`（38%，禁用文字必须用不透明 `textSecondary`）。
- **语义色仅在状态异常或关键动作时出现**：常规完成/空闲状态用中性色，不把整屏标绿；危险操作（删除、清空、撤销、停止全部）确认按钮必须使用 `danger`。

### 2.3 玻璃与模糊材质边界（绑定 `GlassBackdrop.kt`）
- 玻璃效果由根部 `DemandSceneBackdrop` 按需捕获，**只允许用于**：
  1. 对话页与侧边抽屉顶栏的渐进模糊/渐隐过渡（`TopBarBackdrop`）
  2. 模态浮层：`GlassDialog`、`GlassBottomSheet`、`GlassPopup`、`GlassTransformPopup`
  3. 顶栏与浮层图标按钮：`GlassIconButton`、`GlassSegmentedTabRow`、`GlassFloatingToolbar`
- **禁止**在滚动列表的常规内容卡上叠加实时模糊或半透明叠加层，确保列表清晰锐利、滚动掉帧为零。

## 3. 网格、圆角、排版与密度规范（绑定 `Ui2Metrics.kt` 与 `XiaoleFonts.kt`）

### 3.1 严格 8dp 基准网格（`Ui2Spacing`）
页面与组件间距**只能**使用以下 5 档，禁止自造零散像素：
- `Xs = 8.dp`（元素内部紧凑间距、图标与文字间距）
- `Sm = 16.dp`（卡片内边距、标准组件间距、紧凑档页边距）
- `Md = 24.dp`（分组间距、舒适档页边距）
- `Lg = 32.dp`（大区块分隔、舒适档分组间距）
- `Xl = 48.dp`（最小触控热区、大留白区）

### 3.2 三级圆角体系（`Ui2Radius`）
- `Small = 8.dp`：标签、小控件、内嵌代码/摘要块
- `Medium = 16.dp`：卡片、输入框、标准弹窗
- `Large = 24.dp`：底部抽屉、全屏面板、大容器
- 同级相邻元素的圆角必须完全一致；连续分组列表仅在首项顶部与末项底部呈现外圆角，中间项平齐衔接。

### 3.3 五级字体层级 + 等宽字体（`Ui2TypeScale`）
- `T1`：28sp / 1.4x / Medium（大展示、空态标题）
- `T2`：20sp / 1.5x / Medium（页面标题、核心区块标题）
- `T3`：16sp / 1.6x / Normal（正文、对话内容、主列表标题）
- `T4`：14sp / 1.5x / Normal（摘要、说明、时间戳、辅助信息）
- `T5`：12sp / 1.4x / Medium（状态标签、徽标、分组小标）
- `Mono`：14sp / 1.4x / `XiaoleMonospace`（JetBrains Mono 无连字，仅用于命令、路径、日志、终端与 ID）
- 必须完整兼容系统 100%–200% 字体缩放：禁止给文字容器写死固定高度（使用 `heightIn(min = ...)`），允许关键标题最多 2 行折行再省略，避免大字号裁切。

### 3.4 两档密度（`Ui2DensityTable`）与触控基线
- **Compact（紧凑）**：`cardPadding 16dp` / `cardGap 8dp` / `pageMargin 16dp` / `groupGap 24dp` / `listRowMinHeight 48dp`
- **Comfortable（舒适，长浏览页默认）**：`cardPadding 16dp` / `cardGap 16dp` / `pageMargin 24dp` / `groupGap 32dp` / `listRowMinHeight 56dp`
- 所有可交互控件热区 **≥ 48dp × 48dp**，具备清晰焦点态与无障碍 `contentDescription`。

## 4. 布局纪律与组件选型（防“卡片堆成一团”与“大小参差不齐”）

### 4.1 优先用「分组容器 + 连续行」，克制独立卡片数量
- **同一语义域的条目合并进同一分组**：使用 `SmallTitle` + `PreferenceGroupItem`（或单个 `Card` 内按细线分隔的 `BasicComponent` / `ArrowPreference` / `SwitchPreference`），绝不把同组设置项或时间线拆成互不相连的悬浮小卡片。
- **信息块对齐规则**：
  - 全宽模块统一左右页边距（`pageMargin`），禁止同一页面内上下模块左右边距不统一。
  - 列表项统一为「左：可选状态图标/圆点 → 中：标题（1 行）+ 摘要（最多 2 行）→ 右：时间戳/单一状态或操作」，严禁每行塞入 3 个以上胶囊标签。
  - 按钮组统一主次层级：主操作（1 个）+ 次操作（1 个），同排按钮等高、等圆角、等间距（`8.dp`）。

### 4.2 必须复用项目统一组件（`docs/UI_COMPONENTS.md`）
- 二级列表页：`ScaffoldPage`（自带 `AdaptiveTopAppBar` / `GlassTopAppBar` + 回弹滚动）
- 自定义容器二级页：`PageScaffold`
- 顶栏操作：`TopBarBackButton`、`TopBarActionButton`、`TextButton`（右上角仅在有页面级操作时出现）
- 分组与行：`SmallTitle`、`Card`、`PreferenceGroupItem`、`ArrowPreference`、`BasicComponent`、`SwitchPreference`、`FooterHint`
- 选择与筛选：`GlassSegmentedTabRow`、`ChoiceChip`、`GlassDropdownPreference`、`GlassSpinnerPreference`
- 搜索与输入：`SearchBar` + `InputField`、`TextField`、`SettingsTextField`、`SecureTextField`
- 弹窗与菜单：`GlassDialog`（配 `DialogActions`）、`GlassBottomSheet`、`TopLayer` + `GlassPopup`
- 空态：统一 `ListEmptyState`，说明真实原因并提供明确下一步动作。

## 5. 状态矩阵与诚实表达（绑定 `StatusColors.kt`）

- **三重编码原则**：任何运行态（13+1）、证据态（4）、风险级（3）、健康态（3）都必须通过 `StatusMatrix` 渲染「**唯一形状（16dp 可辨）+ 对应语义色令牌 + 常驻短文字**」，确保色弱用户不依赖颜色也能准确分辨。
- **诚实呈现规则**：
  - 缺失字段明确写「未提供」，不编造默认值、备选方案或猜测标签。
  - 无真实来源的健康项显示「未检查」或「未知」，严禁默认显示绿色「正常」。
  - 进度只展示从在途事件派生的真实已执行步数；不可得时不显示，不伪造百分比。
  - 停止操作在执行端确认前持续显示「停止中」并禁用重复点击；在途动作状态不明时明确转为「结果未知」并给出人工核对选项。

## 6. 动效体系与物理手感规范

### 6.1 动效总原则
- **有因才有动**：动效只用于解释空间关系（页面进出、抽屉跟随）、提供触觉般的即时反馈（按压、展开）、消除生硬跳变（列表增删、状态切换）。
- **绝不炫技**：禁止空闲循环呼吸光、大面积粒子、弹性过冲晃动（overshoot 抖动）、超过 400ms 的拖沓过渡。
- **低开销与可降级**：只对 `translation`、`alpha`、`scale`、布局展开做动画；尊重系统「减弱动态效果 / 移除动画」设置，开启时降级为直接切换或极短淡入淡出（≤ 100ms）。

### 6.2 分层动效参数标准（对齐仓库现有实现）
- **手势跟随与面板滑动**（抽屉 `ConversationSidePaneScaffold`、大图查看器 `ChatImageViewer`）：
  - 拖动时 1:1 实时跟手（无延迟）；
  - 释放回弹使用高阻尼弹簧：`spring(dampingRatio = 0.85f..0.90f, stiffness = 360f..520f)`，利落停稳、无明显回弹抖动。
- **微交互与控件状态切换**（`ChoiceChip`、开关、地址栏、按钮态）：
  - 颜色与透明度变化：`tween(durationMillis = 150..180, easing = FastOutSlowInEasing)`；
  - 轻触按压回弹（如语音键）：按下快（`stiffness = 860f, dampingRatio = 0.78f`），抬起稳（`stiffness = 520f, dampingRatio = 0.72f`）。
- **内容展开 / 收起与状态条出现**（对话内待确认卡、运行中任务条、折叠高级项、工作过程步骤）：
  - `AnimatedVisibility`：`expandVertically + fadeIn` / `shrinkVertically + fadeOut`，时长 `220..300ms`，展开锚点与视觉流方向一致（顶部或底部）。
- **列表项重排与消失**（附件条、收件箱/队列条目）：
  - 位移用克制 `spring(dampingRatio = 0.88f, stiffness = 420f)`，淡出 `tween(120ms)`，避免整屏内容剧烈跳动。
- **页面转场与预测性返回**：
  - 遵循单栈导航方向（推进 / 返回），接入 `PredictiveBackController`，保持背景连续与稳定帧率。

## 7. 重点页面的具体视觉落点

1. **对话首页（唯一根路由）**：
   - 顶栏固定不折叠，下方通过 `TopBarBackdrop` 与消息流柔和衔接；不额外增加常驻图标按钮，设置收入更多菜单与左侧抽屉。
   - 对话内状态区位于输入栏正上方，**只显示当前会话**，同一时刻最多突出最高优先级槽位（待确认卡 → 运行中任务条含可见停止 → 通知不可用兜底条），结构紧凑，不遮挡阅读区。
   - 左侧会话抽屉按「搜索 → 分组会话 → 快捷入口（模型/角色/任务含角标/能力/Skills/定时）→ 底部（权限/设置）」清晰分段，行高与图标尺寸完全统一。
2. **任务收件箱 & 统一任务详情（定时 / 聊天 / 系统三来源）**：
   - 收件箱按「需要处理 → 进行中 → 历史」分区，卡片信息槽位严格对齐：来源标记 + 标题 + 状态（三重编码）+ 真实时间 + 1–2 行摘要。
   - 任务详情共用同一页面骨架：**状态与控制 → 概要 → 待确认或结果核对 → 时间线 → 动作回执**。定时来源展示完整计划控制与配置；聊天与系统来源保持纯净只读，不出现编辑、删除或重跑按钮；缺失或归档暂缺时展示统一空/失效态并保留返回收件箱入口。
3. **决策详情（唯一权威决策页）**：
   - 自上而下按「动作与目标 → 风险/可逆性/支付/影响 → 策略依据与证据 → 顺序位置与逐条允许/拒绝」排列。
   - 允许与拒绝按钮语义清晰、视觉等重但色彩分明（拒绝/高风险明确区分），提交中锁定防连点；禁止批量允许。
4. **能力目录、状态与诊断、记忆与陪伴**：
   - 能力目录保持唯一入口，按目标搜索 + 常用/高阶分组，每项只展示真实可用状态与不可用原因，无假开关。
   - 状态与诊断采用单页分组折叠（异常分组默认展开、正常分组默认折叠），信息像体检报告一样整齐扫读。
   - 记忆与陪伴顶部统一使用简洁的「默认助手 / 当前会话角色」双项归属切换，角色只读边界用温和但明确的行内提示标出，不喧宾夺主。

## 8. 交付前强制自检清单

每次交付界面设计、重构建议或 Compose 代码前，逐条核对：
- [ ] 是否全部使用 `LocalUi2ColorTokens` / `MiuixTheme.colorScheme`，无硬编码色值？
- [ ] 间距是否严格落在 `8 / 16 / 24 / 32 / 48dp` 网格，圆角是否落在 `8 / 16 / 24dp`？
- [ ] 是否避免了卡片套卡片、碎卡片堆叠、彩色渐变与装饰性发光？
- [ ] 同级条目高度、左右边距、对齐基线与按钮规格是否完全一致？
- [ ] 状态展示是否遵循「形状 + 令牌色 + 文字」三重编码，且无编造数据或假“正常”？
- [ ] 动效是否克制、无过冲抖动，并仅用于空间连续性与即时反馈？
- [ ] 大字体缩放（100%–200%）与 48dp 最小触控热区是否满足？

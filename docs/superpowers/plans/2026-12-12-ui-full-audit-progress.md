# 全量 UI 诊断与整改推进文档

> 建立日期：2026-12-12。状态：用户已授权全量推进，A–F 整改与渲染回归执行中；实机最终验收尚未完成。
>
> 后续执行者：逐项执行时使用 `executing-plans` 技能；本文件的复选框用于持续记录证据与进度。用户随后以“全量推进”授权执行整改。保留已有工作区改动，本次在 `fix/ui-full-audit-20261212` 本地分支推进，不自动提交或合并。

**Goal：** 覆盖每个页面、组件、背景、文字、按钮及其状态，解决不可读、布局拥挤、输入区域难辨认、内容截断和主题不统一，并以实际渲染证据验收。

**Architecture：** 以 Lumen Glass v2 和当前全局统一规范为视觉基线，先修共享 token、输入与操作组件，再处理页面和响应式布局。将静态扫描、源码颜色计算、截图采样、交互验证分别记录，不把一种证据替代另一种。

**Tech Stack：** Kotlin、Jetpack Compose、MiuiX 0.9.5-rc01、JUnit、Robolectric；截图检查需要匹配当前代码的 Android 渲染环境。

**Spec：** [全局 UI 统一规范](../../design-new/UI_GLOBAL_UNIFICATION_SPEC.md)、[Lumen Glass v2 视觉动效规范](../../design-new/XIAOLE_VISUAL_MOTION_SPEC.md)。本文件补充本轮审计发现、推进顺序和验收门槛，不将历史缺陷恢复为实现基线。

## 1. 状态与完成判定

### 1.1 复选框含义

- `[x]`：该小项已经有对应证据；只说明这一小项完成。
- `[ ]`：尚未完成，或证据不足，或尚未执行。
- **待修复**：当前源码仍存在已定位的问题。
- **代码已改，待验收**：工作区存在对应实现变化，但没有匹配当前版本的完整验证。
- **待复现**：静态规则命中风险，尚未取得对应状态的实际渲染或交互结果。
- **组件潜在缺陷**：组件实现有问题，但未确认生产页面调用到该能力。
- **验收通过**：修复、相关检查、匹配版本截图和交互结果均满足要求。

不能以“文件存在”“控件存在”“语义树非空”“编译成功”“测试名称包含 UI”直接勾选页面验收。`不适用` 必须写原因，不等于漏测。

### 1.2 当前真实进度

| 工作项 | 当前状态 | 证据与限制 |
|---|---|---|
| 43 个路由目录盘点 | 已完成 | 来自当前 `AppRoute.kt`，见第 7 节逐路由表 |
| UI 相关源码静态规则扫描 | 已完成 | 280 个 Kotlin 文件、78,242 行；包括主 UI 和路由外浮窗等代码，不代表逐行人工审查或逐态渲染 |
| 历史应用截图查看 | 已完成 | 12 张，主要为浅色；不是当前 APK 全量截图 |
| 当前路由视口前景／背景对比度 | 已建立自动门禁 | 首屏 1,349 个样本含 20 个禁用样本，最低约 4.79:1。详见第 11.11 节 |
| 现有测试漏检原因核查 | 已完成 | 组合测试只检查有限语义、密度和返回动作，见第 3 节 |
| 历史问题对应当前代码变化核对 | 已完成 | H01–H04；实现变化不等于视觉修复验收完成 |
| 当前版本路由初始态截图 | 阶段完成 | 当前代码生成 129/129 张（43 路由 × 浅色 360dp、深色 360dp、窄屏 320dp/130% 字号）；不是全交互状态矩阵或设备实机截图 |
| 全量状态／设备矩阵 | 未完成 | 主题、键盘、大字号、窄屏、横屏、分屏等仍需覆盖 |
| 本轮新增整改实现 | 部分完成 | 共享颜色、按钮、输入、侧栏、宽屏、内容展开已有实现；另修复主动联系选中态／大字换行、服务商输入边界、记忆页按钮溢出与标题布局，见第 11.7–11.9 节 |
| 本轮整改后构建及回归测试 | 部分通过 | 25 类 85 项定向通过，`assembleDebug` 成功。另测 `SettingsAboutTest` 失败，见 11.11 |
| 当前版本页面最终验收 | 未完成 | 归档 129 张首屏、84 张滚动、10 张窗口及 38 张交互和组件截图。超长列表、异常分支、GPU 玻璃、真实键盘、TalkBack 与实机待验收 |

### 1.3 已完成工作清单

- [x] 盘点当前全部 43 个路由。
- [x] 将原生浏览器、引导、Toast、语音面板、执行浮窗和虚拟显示卡片纳入范围。
- [x] 检查 MiuiX、Ui2、Lumen 三套视觉入口及其混用问题。
- [x] 识别历史截图中的黑底深字、空输入区域和灰白文字。
- [x] 计算本文件 C01–C12 所列关键颜色组合或记录对应一致性问题。
- [x] 定位宽屏三栏宽度、辅助栏 Tab、输入反馈、内容截断与文案问题。
- [x] 核对工作区已有修正，区分历史问题与当前仍存在的问题。
- [ ] 完成第 6 节各整改任务。
- [ ] 完成第 7、8 节逐页逐态验收并记录证据。
- [ ] 完成相关构建、测试及最终检查。

## 2. 全局约束

1. Lumen Glass v2 为当前视觉基线，不恢复已废弃的固定人格配色方案。
2. 页面视觉语义遵循 `Lumen.colors`、`LumenType`、`LumenSpace`、`LumenRadius`、`LumenZ`；MiuiX 保留必要的底层能力。
3. 终端、浏览器、Markdown、语音浮窗保留其专用交互，不改造成普通设置列表。
4. 不擅自修改导航、权限、持久化格式、记忆作用域和业务语义。涉及标题区分或完整内容入口时，明确记录文案／业务影响。
5. 当前工作区已有大量修改与未跟踪文件，不覆盖、回退或归并为本轮成果。
6. 废弃项、死代码、重复入口先列清单，确认后再清理；仍有引用的 token 或组件不能直接认定为死代码。
7. 对比度通过不等于排版、交互、内容完整性或主题一致性通过。
8. 截图必须绑定构建身份；动态背景需记录采样区域、状态和底图，不能虚构一个通用最终颜色。
9. 不通过 Root、ADB 或 Shizuku 自行操作手机；如后续需要这些方式，按用户授权范围执行。

## 3. 扫描规则与现有漏检原因

### 3.1 本轮扫描规则

| 规则 | 检查内容 | 通过条件 |
|---|---|---|
| R01 颜色来源 | 字面色、MiuiX、Ui2、Lumen、身份色及局部覆盖 | 可追溯语义角色，页面内不无故出现多套强调色 |
| R02 透明合成 | token 自带 alpha、禁用／选中／按压状态、多层 surface | 保留原透明度；按实际层级合成后计算 |
| R03 普通文字 | 正文、占位、辅助说明、状态消息、计数、链接 | 前景／最终背景至少 4.5:1 |
| R04 大字 | 满足大字条件的标题 | 至少 3:1；不能因字重较粗就把普通小字按大字处理 |
| R05 非文本 | 必要图标、焦点、控件识别边界与状态指示 | 按其用途检查至少 3:1；装饰与非必要分隔线单独标注 |
| R06 特殊状态 | 禁用、只读、加载、选中、错误、聚焦、按压 | 可区分；禁用态豁免与产品可读性分别记录 |
| R07 输入区域 | 空值、占位、已填、错误、前后图标、计数、键盘 | 输入位置可发现，文字与图标不重叠，错误说明可见 |
| R08 布局 | 固定宽高、Row 测量、换行、裁切、窗口断点、安全区 | 无重叠、不可达按钮或过窄内容区 |
| R09 完整性 | `take`、`maxLines`、省略、分页、展开入口 | 摘要有明确身份，完整内容有可达路径或符合明确需求 |
| R10 一致性 | 字体、圆角、间距、表面层级、状态色与主题设置 | 与当前全局规范一致；专用页面例外有明确原因 |
| R11 操作与语义 | 短按、长按、拖动、读屏、焦点、状态切换 | 可操作且反馈与界面提示一致 |
| R12 动态背景 | 图片、玻璃、渐变、滚动采样、降透明回退 | 检查最不利局部背景，保留实际截图证据 |

### 3.2 漏检定位

- [x] [AppThemeAndScreensTest](../../../app/src/test/kotlin/ai/xiaole/app/ui/app/AppThemeAndScreensTest.kt) 遍历 25 个入口，主要检查密度、语义树非空及一个返回动作，没有逐像素或完整性验收。
- [x] [Ui2TokensContrastTest](../../../app/src/test/kotlin/ai/xiaole/app/ui/app/Ui2TokensContrastTest.kt) 检查指定 Ui2 token 组合，不代表实际页面使用这些组合。
- [x] [LumenFoundationTest](../../../app/src/test/kotlin/ai/xiaole/app/ui/design/LumenFoundationTest.kt) 只覆盖有限 `label1/label2 + fill1 + canvas` 组合，没有穷尽 `label3`、状态、按钮和玻璃背景。
- [x] [AdaptivePageLayoutTest](../../../app/src/test/kotlin/ai/xiaole/app/ui/layout/AdaptivePageLayoutTest.kt) 的现有检查不能证明三栏后聊天区宽度足够。
- [ ] 按整改任务补充能揭示实际问题的检查；不以仅匹配实现的断言替代视觉验收。

### 3.3 颜色证据等级

- **S：截图采样。** 记录截图文件、像素区域与代表色；JPEG 会造成偏差，不能假装等于源码色值。
- **D：源码确定值。** 不透明颜色或已知底色上的合成计算；不是实机最终像素采样。
- **R：待渲染验证。** 玻璃、图片、动画或布局缺少当前实测；记录名义 token，最终颜色留待采样。
- **I：一致性问题。** 记录多套颜色入口及触发条件，不能以对比度通过关闭此类问题。

普通字门槛 4.5:1，符合条件的大字和必要非文本门槛 3:1。计算使用 WCAG sRGB 相对亮度公式，先合成 alpha；数值按显示精度四舍五入，临界合格不能按四舍五入结果放行。

## 4. 颜色问题与历史问题台账

### 4.1 历史渲染问题：已有变化，仍需当前版本复验

| ID | 问题、触发状态与截图证据 | 实际颜色／对比度 | 当前代码状态 | 下一步 |
|---|---|---|---|---|
| H01 | 浅色人物页，未选中排序 Chip 黑底深字；[截图](../../../.gemini/attachments/874_1797033435162.jpg) | S：字形代表色约 `#060608`，底 `#000000`，约 1.04:1 | `LumenChip` 已用 `scaledAlpha` 保留底色透明度，并调整选中文字 | 复验选中／未选中／禁用与横向滚动 |
| H02 | 浅色侧栏，选中会话深底深字；[截图](../../../.gemini/attachments/877_1797033435165.jpg) | S：字形核心约 `#0B0B0D`，底 `#181818`，约 1.11:1 | `ConversationPanePanel` 选中底已由覆盖 alpha 改为乘算 | 复验普通／角色会话、选中／悬停、浅深色 |
| H03 | 关系页及人物召回，空输入区难以辨认；[关系截图](../../../.gemini/attachments/875_1797033435159.jpg)／[召回截图](../../../.gemini/attachments/874_1797033435162.jpg) | S：空输入区域与白卡均为 `#FFFFFF`；区域差异 1:1；没有输入字符，文字前景不适用 | 当前已接入 `LumenTextField`，并调整其底与占位颜色 | 检查输入边界、聚焦、填写、窄屏、错误与键盘 |
| H04 | DSH 环境未就绪，名称灰白且明显断行；[截图](../../../.gemini/attachments/878_1797044783209.jpg) | S：名称核心约 `#C6C5C4`，白底，约 1.72:1；禁用态不直接判为 WCAG AA 失败 | 当前市场列表已使用新的行结构；历史表现不能直接套用当前代码 | 检查未就绪状态下内容仍可读、详情可查看、安装状态明确 |

- [x] H01–H04 历史图片异常已识别，当前相关实现变化已核对。
- [ ] H01 当前版本视觉验收。
- [ ] H02 当前版本视觉验收。
- [ ] H03 当前版本视觉与输入交互验收。
- [ ] H04 当前版本布局、禁用态及详情操作验收。

### 4.2 当前源码颜色问题

表内 C01–C11 数值为 D 级证据或其明确输入条件下的计算，均不是新 APK 的像素采样；修复后还需 S 级证据。C12 是一致性问题。

| ID | 优先级／状态 | 页面或组件、触发状态 | token → 前景／背景 | 对比度与问题 |
|---|---|---|---|---|
| C01 | P1／待修复 | 浅色侧栏日期、聊天编辑标记、输入提示等普通小字 | `label3 = #0B0B12 × 50%`；对 `canvas #F3F3F7` 合成约 `#7F7F84`；对白卡约 `#858588` | 约 3.62:1／3.70:1，低于 4.5 |
| C02 | P1／待修复 | 深色人物页 notice 等普通小字 | `identity.solid #6A55FF`；页面 `#07070B`，抬升底 `#1A1A22` | 约 4.17:1／3.59:1；填充／身份色不能自动当文字色 |
| C03 | P1／待修复 | 浅色生图成功反馈 | `status.done #0FB57E`；其 12% 底叠页面后约 `#D7EBE8` | 约 2.14:1 |
| C04 | P1／待修复 | 浅色生图模型弃用说明 | `status.waiting #D98E00`；`canvas #F3F3F7` | 约 2.43:1 |
| C05 | P1／待修复 | 浅色生图错误反馈及白卡错误文字 | `status.error #E0393E`；着色底约 `#F1DCE1` 或白色 | 约 3.33:1／4.35:1 |
| C06 | P1／待修复 | 模型、联网、语音设置等成功消息 | `StatusSuccess #34A853`；页面 `#F3F3F7` 或白卡 | 约 2.76:1／3.06:1；还存在另一套状态色入口 |
| C07 | P1／待修复 | 深色星期与快捷选项选中 | 白字；MiuiX primary：WarmDark `#F09077`、ProDark `#6BA8A6`、MonetDark `#52D6FF`、纯黑分支 `#8C7BFF` | 约 2.34／2.70／1.69／3.29:1；13sp 文字均不合格 |
| C08 | P1／待修复 | 删除或高风险确认按钮启用 | 白字；深色 error `#FF6468`，浅色 error `#E0393E` | 约 2.89:1／4.35:1；16sp 普通文字不合格 |
| C09 | P1／待修复 | LumenSwitch 可用、关闭 | `fill2` 被 `copy(alpha = 1)` 覆盖；浅色轨道纯黑、深色轨道纯白，拇指白 | 深色拇指对轨道 1:1；浅色纯黑虽对比高但违背全局表面语义 |
| C10 | P1／待复现并调整 | 白卡上输入为空且未聚焦 | `fill1` 黑 4% 合成约 `#F5F5F5`；承载白卡 `#FFFFFF` | 约 1.09:1；须结合标签与边界判定必要识别条件，不能只凭底色比值下 WCAG 结论 |
| C11 | P1／待修复 | 角色头像亮色，右上收藏按钮 | 白星或 `FavoriteColor #FFC94D`；黑 28% 遮罩叠白图后约 `#B8B8B8` | 白星约 1.98:1、黄星约 1.30:1；必要图标低于 3 |
| C12 | P1／待统一 | Monet 关闭、WarmLight，混用两类控件 | `Lumen.identity.solid #6A55FF` 与 `Miuix.primary #B44A2E` 同页出现 | I：紫色标签与暖橙按钮分裂；对比度通过不代表一致性通过 |

**来源文件：** [LumenTokens][tokens]、[LumenButton][button]、[LumenSwitch][switch]、[AgentAppTheme][theme]、[LumenTheme][lumen-theme]、[StatusColors][status]、[生图设置][image-settings]、[计划编辑][scheduled]、[角色卡][portrait]、[人物页][people]。

**仅限指定组合的合格对照：** 浅色 `label1` 对 `canvas` 约 17.72:1；浅色 `label2` 合成后对 `canvas` 约 5.37:1。这不代表使用它们的整页已通过。

## 5. 布局、输入、内容与操作问题台账

以下几何／行为问题没有独立的文字颜色判定；已知名义颜色来源一并列出。除引用第 4 节确定组合外，实际像素统一记为“未采样”。

| ID | 优先级／当前状态 | 触发与根因 | 颜色来源／验收重点 |
|---|---|---|---|
| L01 | P1／待修复 | 三栏从 840dp 开启，固定左 320dp、右 360dp；聊天只剩 160dp；900dp 时为 220dp | Lumen 画布；未采样。先保证聊天最小可用宽度，再决定是否显示辅助栏 |
| L02 | P1／待复现 | Medium 将完整侧栏从 320dp 压至 76dp，仍渲染标题、尾值、搜索及底部双按钮 | 侧栏 Lumen／MiuiX 玻璃；未采样。折叠态需可用的紧凑内容，而非硬压缩 |
| L03 | P1／待修复 | 外层传 Process 内容；AuxiliaryPane 每次重组按内容覆盖 selectedTab，手动选择被重置 | Ui2 分段色；未采样。用户选项保持，外部内容变更时才按约定切换 |
| L04 | P1／待修复 | LumenTextField 的 errorMessage 未被消费；错误 Rim 又依赖聚焦展开 | `status.error`、`label1/2`、`fill1/2`。错误且未聚焦也须显示说明与错误状态 |
| L05 | P2／组件潜在缺陷 | 输入正文全宽，前后图标叠放，没有保留正文空间；未确认生产调用传图标 | `label1`、`fill1/2`；未采样。实际使用前须覆盖双图标、长输入与计数 |
| L06 | P1／待复现并调整 | 纪念日一行同时放名称、weight(0.4f) 日期、添加按钮，输入各有 32dp 水平内边距 | `fill1`、`label1/2`。窄屏和大字号下日期可编辑、格式可读、按钮可达 |
| L07 | P1／待修复 | 生活、关系、主动联系页忽略 PageScaffold 的 sidePadding 与滚动行为，自写固定 12dp 边距 | Lumen 表面混用 MiuiX 文字；未采样。宽屏居中、安全区和顶栏滚动一致 |
| L08 | P1／待补完整查看路径 | CharacterMemoryFactsCard 只取前 8 条，该卡无展开／查看全部入口 | `label2`。明确摘要条数，完整内容可达且保留角色只读与作用域隔离 |
| L09 | P1／待文案修订 | 关系设置与人物记忆的资源标题在简中、繁中、英文均同名 | 主题文字；未采样。名称区分两个目的，导航语义不变 |
| L10 | P2／待修复 | LumenDialogActions 默认 Cancel，44 处显示取消按钮但未覆盖默认英文 | `fill1/label1`。简中、繁中、英文随语言正确切换 |
| L11 | P1／待修复 | Destructive 分支只有长按，无短按动作和长按提示，缺少普通按钮点击语义；正常释放时的填充取消也需核验 | 同 C08。手势与提示一致，释放不误触发，读屏可完成确认 |
| L12 | P2／待渲染复验并修正 | Button／IconButton 背景 drawRect；pressable 的 shape 仅约束触摸光，未裁掉外层矩形底 | `identity.solid/onSolid` 或 `fill1/label1`。胶囊／圆形边缘、禁用与按压状态正确 |
| L13 | P1／待复现 | 首启引导固定纵向内容和底部操作，无小高度滚动兜底 | `canvas/label1/label2`。横屏、大字号、短窗口仍能完成／跳过引导 |

**来源文件：** [AppShell][shell]、[侧栏][pane]、[侧栏外壳][pane-scaffold]、[辅助栏][aux]、[输入框][field]、[关系页][relationship]、[生活页][life]、[主动联系页][proactive]、[记忆页][memory]、[通用弹窗操作][actions]、[引导页][onboarding]。

**继续调查、不提前认定为缺陷：** 陪伴创作摘要只显示前 5 项、任务详情的行数／历史条数限制、Toast 的两行省略、缺少局部 imePadding 的页面。必须沿调用链检查完整查看入口、系统 adjustResize、父级 Insets 与产品约定，再决定是否立项；不能通过搜索到 take/maxLines 就判故障。

## 6. 推进顺序与执行任务

任务完成条件：相关实现、必要回归、当前版本截图及交互验收均完成。每个任务先用失败案例证明问题，再修根因；文案等低影响变更不要求为实现本身新增无意义测试。任务内不自动提交、合并或清理无关工作。

### Task A：文字、状态色与主题语义统一

**关联：** C01–C06、C12。**依赖：** 先于各页面颜色复验。

**文件／职责：** `ui/design/LumenTokens.kt` 定义文字／状态角色；`ui/app/AgentAppTheme.kt` 与 `ui/design/LumenTheme.kt` 负责主题注入；`ui/components/StatusColors.kt` 处理状态入口；`ImageGenSettingsScreen.kt` 等调用方使用正确语义。测试以现有 `LumenFoundationTest.kt`、`Ui2TokensContrastTest.kt` 为基础。

**接口约束：** 保留现有公开调用；状态填充与文字角色分开，深浅色与主题设置有明确解析路径；不要直接删除仍在使用的 Ui2 token。

- [x] 已定位三套入口、低对比度角色和代表性页面调用。
- [x] 添加 label3 和主题一致性的失败用例，已观察到预期断言失败；状态／身份色着色底覆盖已补充。
- [x] 明确文字／填充／图标角色，新增 `statusContent`、`identityContent`，保留装饰色并修正已定位调用方；后续渲染发现继续处理。
- [x] 运行定向颜色测试，记录实际通过／失败数，见第 11.10 节。
- [ ] 采集浅深色、Monet、纯黑及降低透明度的代表页面，确认普通字至少 4.5:1、必要图标至少 3:1。
- [ ] 记录主题一致性验收，方可关闭对应 C 项。

### Task B：按钮、开关、计划选项与图片按钮

**关联：** C07–C09、C11，L10–L12。**依赖：** Task A 确立的语义色。

**文件／职责：** `LumenButton.kt`、`LumenSwitch.kt`、`LumenDialogActions.kt` 负责绘制与交互；`ScheduledTaskEditorScreen.kt` 负责选中项；`CharacterPortraitCard.kt` 负责图片上的必要操作。涉及文案时使用现有 `action_cancel` 资源。

**接口约束：** 保留调用方回调语义；删除确认必须有可见的操作方式及等价无障碍动作；图标按钮不能依赖任意头像都足够暗的假设。

- [x] 已核对 alpha 覆盖、强制白字、44 处英文取消、删除分支和背景绘制。
- [ ] 覆盖关闭轨道保留 token alpha、深色 on-color 和图片最亮背景的失败案例。
- [x] 修复开关／滑块底色透明合成、删除 on-color、计划选项前景、按钮裁切、收藏图标遮罩与取消文案本地化。
- [ ] 验证删除短按／长按规则、提前释放、取消、读屏动作与禁用态，防止误触发。
- [ ] 检查星期、快捷选项、取消／确认按钮在窄屏和大字号下完整可操作。
- [ ] 浅深色截图及交互证据齐全，关闭对应问题。

### Task C：输入区域、错误反馈与纪念日布局

**关联：** H03、C10、L04–L06。

**文件／职责：** `LumenTextField.kt` 负责标签、输入、图标、计数、错误说明；`SecureTextField.kt` 与 `SettingsTextField.kt` 负责普通／安全字段一致性；`CompanionRelationshipScreen.kt`、`CompanionPersonMemoryScreen.kt`、`AgentMemoryScreen.kt` 为现有调用方。

**接口约束：** 保留 `value/onValueChange`、密码隐藏和长度约束；错误态显示不依赖当前焦点；为图标与计数分配独立空间，避免覆盖正文。

- [x] 已确认当前输入底透明度和占位用色已有改动，errorMessage 未渲染。
- [x] 已复现未聚焦错误说明缺失及窄屏日期输入过窄；空输入边界、图标与计数继续通过截图核验。
- [x] 修复错误说明、必要边界与内容槽位；纪念日表单改为纵向组合，测试验证中。
- [ ] 核对键盘弹出、焦点切换、清空、保存、错误恢复、密码显隐和光标可见性。
- [ ] 320／360dp、大字号及横屏截图通过，关闭对应问题。

### Task D：响应式聊天、侧栏与辅助栏

**关联：** H02、L01–L03。

**文件／职责：** `AgentAppShell.kt` 分配栏宽；`AdaptivePageLayout.kt` 定义窗口与布局决策；`ConversationPanePanel.kt`、`ConversationPaneChrome.kt`、`ConversationSidePaneScaffold.kt` 负责侧栏；`AuxiliaryPane.kt` 负责 Tab 状态。现有测试包括 `AdaptivePageLayoutTest.kt`、`ConversationPaneMotionTest.kt`、`ConversationPanePanelTest.kt`。

**接口约束：** 根据容器实际可用宽度分配空间；折叠态使用紧凑内容；Tab 的用户选择与外部内容变更分开处理。聊天最小可用宽度先通过真实输入栏和内容验证确定，再写入布局策略，不把当前 840dp 三栏阈值直接当正确答案。

- [x] 已计算 600dp→280dp、840dp→160dp、900dp→220dp 的当前聊天宽度。
- [x] 已确认侧栏选中底已有 alpha 修正，Tab 覆盖路径仍存在。
- [x] 已添加 840／900／1024dp 不应挤入三栏的失败案例并复现；其余边界与折叠态继续补齐。
- [x] 修复三栏显示策略（1040dp 起）、76dp 独立导航栏和 Tab 更新时机；窄窗口完整导航以模态方式可达。
- [ ] 验证打开、关闭、拖拽、键盘、搜索、路由返回与转场，无硬裁切和焦点抢占。
- [ ] 在对应窗口截图中核对聊天输入按钮、标题、侧栏操作及全部辅助 Tab。
- [ ] 相关回归与实机证据通过，关闭对应问题。

### Task E：陪伴与记忆的排版、文案及完整性

**关联：** H01、H04，L07–L09；调查陪伴前 5 项摘要。

**文件／职责：** `CompanionLifeScreen.kt`、`CompanionRelationshipScreen.kt`、`CompanionProactiveScreen.kt` 接入统一骨架；`CompanionOverviewScreen.kt` 区分入口与摘要；`AgentMemoryScreen.kt` 提供角色记忆完整查看路径；简中、繁中、英文资源负责标题。DSH 当前列表在 Task F 单独验证。

**接口约束：** 角色现实记忆仍只读；完整查看不能跨作用域；标题区分关系设置与人物列表，不改变导航目的；页面遵循骨架的内容宽度、安全区与滚动行为。

- [x] 已定位忽略 sidePadding、前 8 条截断和三种语言同名标题。
- [x] 关系页标题区分为“关系与边界／關係與界線／Relationship and boundaries”，沿用 `companion_relationship_title`，人物记忆标题保留。
- [x] 三个陪伴页面接入宽屏边距、安全区及嵌套滚动；角色事实超过 8 项和创作项目超过 5 项增加展开／收起入口。
- [ ] 验证 0／1／8／9 条事实、超过 5 个项目、长人物名、长日期与空数据。
- [ ] 检查只读范围、助手范围、切换角色后状态与内容一致。
- [ ] 完成浅深色、宽窄屏与完整查看路径验收。

### Task F：逐页迁移与专用界面验收

**关联：** 第 7 节全部路由及第 8 节路由外界面；H04、L13。

**文件／职责：** 以逐路由表的 Screen 及其子组件为单位，保留浏览器、终端、Markdown、语音浮窗的专用布局。不要只迁移首屏而遗漏对话框、菜单、子页、加载和异常分支。

**接口约束：** 全局语义入口一致，专用渲染保留必要例外并记录原因；触控目标、输入、可读性与内容路径按用途验收。

- [x] 已建立全路由与额外界面清单。
- [ ] 按第 7 节逐路由核对内部组件、对话框、菜单和状态分支。
- [ ] 处理 DSH 未就绪但内容需要阅读的状态，核对大字号、名称断行与详情入口。
- [x] 已复现短窗口大字号下缺少滚动入口并增加滚动容器；全部步骤及最终截图仍待核验。
- [ ] 核验玻璃回退、图片亮暗底、Markdown／ANSI 的实际前景背景，逐项记录例外。
- [ ] 每个路由记录覆盖状态、截图、测试与遗留问题，不能批量勾选正常。

### Task G：回归、证据归档与最终验收

**关联：** 所有问题；依赖 A–F 的相应整改完成。

**文件／职责：** 本推进文档记录结果；已有测试扩展及必要渲染检查随对应实现落地。新增测试文件应明确归属任务，不把所有验证塞入一个仅检查控件存在的大测试。

- [x] 已建立视觉验收与代码测试分开的门槛。
- [x] 运行第 9 节定向检查并记录新结果，见第 11.10 节。
- [x] 对共享 token／组件改动执行受影响页面回归，见第 11.10 节。
- [ ] 记录构建、当前截图、主题和窗口配置，确认截图与代码一致。
- [ ] 审查全部未完成项；待复现、未采样或测试失败的项目不转为通过。
- [ ] 完成第 10 节更新记录并给出剩余风险；再决定是否需要全套测试和集成。

## 7. 全部 43 个路由推进表

`静态` 表示已纳入本轮静态规则扫描，不代表该页所有内部组件已人工逐项验收。所有行的“实机／最终”当前均未完成；后续完成时只更新对应行。

| 序号 | 路由 | 页面入口（`ui/screens/` 下） | 静态 | 当前问题／关键待测 | 实机／最终 |
|---|---|---|---|---|---|
| 01 | Chat | `home/AgentHomeScreen.kt` 及聊天组件、AppShell | [x] | C01/C02/C12、H02、L01–L03；流式、编辑、附件、输入、玻璃背景 | [ ] |
| 02 | Autonomy | `dashboard/AutonomyPolicyScreen.kt` | [x] | 窄屏三个批量操作已分隔。范围、到期、只读规则、确认弹窗待验 | [ ] |
| 03 | Tasks | `inbox/TaskInboxScreen.kt`、`scheduled/ScheduledTasksSection.kt` | [x] | 四分段、计数、长状态／日期、搜索、空态 | [ ] |
| 04 | Capabilities | `dashboard/CapabilityCatalogScreen.kt` | [x] | 搜索、长说明、授权状态、空结果 | [ ] |
| 05 | Terminal | `terminal/ConsoleScreen.kt`、`UserTerminalScreen.kt` | [x] | ANSI 组合、键盘、会话、工具栏、长输出 | [ ] |
| 06 | WebToolsSettings | `tools/WebToolsSettingsScreen.kt` | [x] | C06；各后端字段、长连接参数、保存结果 | [ ] |
| 07 | ImageGenSettings | `imagegen/ImageGenSettingsScreen.kt` | [x] | 已等待内容加载并核对说明与可见输入边界。服务切换、密钥、预览、错误待验 | [ ] |
| 08 | ImageGenGallery | `imagegen/ImageGenGalleryScreen.kt` | [x] | 图片按钮、长名称、加载失败、删除、预览 | [ ] |
| 09 | Skills | `skills/AgentSkillsScreen.kt` | [x] | 禁用说明、长名称、安装失败、删除确认 | [ ] |
| 10 | CapabilityDetail | `dashboard/CapabilityDetailScreen.kt` | [x] | C09；授权／撤销、不可用状态、长参数 | [ ] |
| 11 | TaskDetail | `taskdetail/TaskDetailScreen.kt`、`DecisionSheet.kt` | [x] | 未知结果、待决定、时间线、输出完整入口、删除 | [ ] |
| 12 | ScheduledTaskEditor | `scheduled/ScheduledTaskEditorScreen.kt` | [x] | C07；星期、快捷项、长表单、键盘和保存 | [ ] |
| 13 | Subagents | `subagent/SubagentSettingsScreen.kt` | [x] | 新建／编辑、模型选择、长提示、禁用／删除 | [ ] |
| 14 | ModelAssignment | `settings/ModelAssignmentScreen.kt` | [x] | 未配置、不可用、长模型名及选择弹窗 | [ ] |
| 15 | Characters | `characters/CharacterLibraryScreen.kt` | [x] | C11；收藏、亮暗图片、长标签、空库 | [ ] |
| 16 | CharacterDetail | `characters/CharacterDetailScreen.kt` | [x] | 窄屏长简介弹层已滚动到底并关闭。开场白、图片、删除／导出待验 | [ ] |
| 17 | CharacterEditor | `characters/CharacterEditorScreen.kt`、`CharacterWorldbookEditor.kt` | [x] | 多行表单、世界书、折叠区、键盘、保存 | [ ] |
| 18 | CharacterPersona | `characters/CharacterContextScreens.kt` | [x] | 空值、长设定、键盘与保存状态 | [ ] |
| 19 | CharacterMemory | `characters/CharacterContextScreens.kt` | [x] | 角色卡记忆编辑／保存；与 Memory 页的角色只读事实区分别验收 | [ ] |
| 20 | SystemHealth | `diagnostics/SystemHealthScreen.kt` | [x] | C12；健康环、状态尾标、长原因、权限缺失／检查中 | [ ] |
| 21 | Settings | `settings/SettingsScreen.kt` | [x] | 关于区版本可达。独立的打赏、QQ群入口及弹窗用例失败，见 11.11 | [ ] |
| 22 | AppearanceSettings | `settings/AppearanceSettingsScreen.kt` | [x] | C12；主题、Monet、纯黑、密度、透明度、动效切换 | [ ] |
| 23 | SpeechSettings | `voice/SpeechScreen.kt` 及各厂商字段 | [x] | C06；厂商切换、录音／识别／合成／播放、错误与密钥 | [ ] |
| 24 | DataBackup | `backup/DataBackupScreen.kt` | [x] | C08、L10/L11；导入确认、忙碌、失败、成功反馈 | [ ] |
| 25 | Memory | `memory/AgentMemoryScreen.kt`、`MemoryObservationsCard.kt` | [x] | H01/H03、L04/L08；作用域、长事实、编辑预览、键盘、观察卡 | [ ] |
| 26 | CompanionOverview | `companion/CompanionOverviewScreen.kt` | [x] | L09；加载／错误摘要、同名入口、项目摘要完整路径 | [ ] |
| 27 | CompanionLife | `companion/CompanionLifeScreen.kt` | [x] | L07；计划、长日记、历史展开、通知、宽屏 | [ ] |
| 28 | CompanionRelationships | `companion/CompanionRelationshipScreen.kt` | [x] | H03、L06/L07/L09；五个输入、纪念日、保存与键盘 | [ ] |
| 29 | CompanionPersonMemory | `companion/CompanionPersonMemoryScreen.kt` | [x] | H01/H03；搜索排序、双列人物、详情面板、召回、总结 | [ ] |
| 30 | CompanionProactive | `companion/CompanionProactiveScreen.kt` | [x] | L07；启用、预设、免打扰、频次、测试联系 | [ ] |
| 31 | LinuxEnvironment | `terminal/LinuxEnvironmentScreen.kt`、`LinuxEnvironmentSections.kt` | [x] | 未安装、安装中、失败、长日志与配置 | [ ] |
| 32 | SharedFolders | `terminal/SharedFoldersScreen.kt` | [x] | 长路径、目录选择、输入、挂载失败及删除 | [ ] |
| 33 | Workspace | `terminal/WorkspaceScreen.kt` | [x] | 导入导出、长文件名、读写错误、提示 | [ ] |
| 34 | LinuxFiles | `terminal/LinuxFilesScreen.kt` | [x] | 路径栏、深目录、文件内容、加载／权限错误 | [ ] |
| 35 | ModelProviders | `providers/ModelProviderListScreen.kt` | [x] | 长提供商名、空态、删除、模型摘要 | [ ] |
| 36 | CommunityCatalog | `providers/CommunityCatalogScreens.kt` | [x] | 本地／远程加载、无数据、失败、长摘要 | [ ] |
| 37 | CommunityCatalogProvider | `providers/CommunityCatalogScreens.kt` | [x] | 长模型名、语言回退、导入与失败 | [ ] |
| 38 | McpServers | `mcp/McpServersScreen.kt` | [x] | 新建、密钥、连接异常、空态和确认 | [ ] |
| 39 | McpServerDetail | `mcp/McpServersScreen.kt` | [x] | 长工具名换行，窄屏描述展开／收起已验证。参数、连接状态、移除待验 | [ ] |
| 40 | DshPlugins | `dsh/DshPluginsScreen.kt`、`DshPluginSwitchRow.kt` | [x] | H04；环境未就绪、安装／更新／运行／卸载状态 | [ ] |
| 41 | DshPluginMarket | `dsh/DshPluginMarketScreen.kt` | [x] | H04；搜索、分类、长名称、禁用安装、详情、分页 | [ ] |
| 42 | ModelProviderDetail | `providers/ModelProviderDetailScreen.kt` 及字段／模型 Tab | [x] | 窄屏端点菜单与 API 切换已验证。凭据、连接测试、模型列表、批量操作、删除待验 | [ ] |
| 43 | ModelProviderNew | `providers/ModelProviderDetailScreen.kt` 的新建分支 | [x] | 三种 NewProviderType 分别核对字段、验证、保存、键盘与返回 | [ ] |

通用弹窗的 C08、L10–L12 按实际调用附加到每页，不因表内未重复列出就视为无影响。

## 8. 路由外组件与验收矩阵

### 8.1 额外界面推进表

| 界面／组件 | 静态 | 必测状态 | 当前渲染验收 |
|---|---|---|---|
| 浏览器 Activity／地址栏／网页容器 | [x] | 地址编辑、加载、前进后退、网页明暗、错误、键盘、菜单 | [ ] |
| 首启／重看引导 | [x] | 全部三步、跳过、返回、横屏、大字号与短窗口；L13 | [ ] |
| DynamicToast | [x] | 四类消息、长文字、动作、倒计时、关闭与安全区 | [ ] |
| 语音唤起面板／输入胶囊 | [x] | 空闲、按住说话、识别、处理、结果、错误、壁纸亮暗、键盘 | [ ] |
| 执行浮窗／胶囊／结果卡 | [x] | 运行、暂停、待确认、成功、失败、长结果、覆盖其他 App | [ ] |
| 虚拟显示舞台卡片 | [x] | 预览、无画面、连接失败、长状态、缩放与操作 | [ ] |
| 聊天 Markdown／代码／表格／公式 | [x] | 正文、思考、引用、提示块、链接、代码、超宽表格、流式更新 | [ ] |
| 模型选择／来源／子代理面板／菜单 | [x] | 长名称、多组、空态、加载失败、滚动、关闭及读屏焦点 | [ ] |
| Chip／分段／徽标／开关／按钮／输入 | [x] | 默认、禁用、选中、聚焦、错误、加载、按压、计数、动画过渡 | [ ] |
| LumenSlider／线性及环形进度 | [x] | 当前未发现设计目录外生产调用；滑块仍有 alpha 覆盖缺陷 | [ ] 组件潜在缺陷，不计为现用页面已复现 |

### 8.2 状态覆盖规则

| 维度 | 必测组合或边界 | 记录要求 |
|---|---|---|
| 主题 | 浅色、深色；Monet 开关；启用条件满足时的纯黑；现有 Warm／Professional／夜间设置 | 写实际生效配置，确认三套入口是否解析一致 |
| 表面 | 画布、实卡、抬升面、玻璃、图片、渐变、降低透明度回退 | 记录层级与最不利局部颜色 |
| 状态 | 默认、选中、禁用、只读、加载、错误、聚焦、按压、空态 | 页面不存在的状态写不适用原因 |
| 窗口 | 320／360dp 窄屏；599／600／839／840dp 断点两侧；900／1024dp；横屏和分屏 | 记录容器宽高及最终各栏尺寸，不以物理像素代替 dp |
| 字体 | 系统 1.0、1.3、2.0 字号；系统字体回退 | 如设备不支持目标比例，记录实际比例与限制 |
| 输入法 | 收起、弹出、切换焦点、多行输入、底部保存操作 | 确认可编辑区域、焦点、错误和保存操作可达 |
| 数据 | 空值、长中文、长英文、无空格长串、长路径、长名字、超过摘要阈值的数据 | 不只检查一条演示数据 |
| 动态与交互 | 动效完整／简化／关闭；滚动、拖拽、Tab 切换、返回、弹窗、读屏 | 动态背景取关键帧；状态变化不丢失用户选择 |

先对共享组件覆盖其有效组合，再对每个路由覆盖实际可达状态与高风险交叉组合。不能用一个页面通过代替全部页面；也不宣称未实际跑过的完整笛卡尔积已覆盖。

### 8.3 单项证据记录模板

```text
问题 ID／路由：
日期／执行者：
代码版本：commit + 工作区差异说明
构建：APK 文件、SHA-256、包版本；必要时记录设备已装版本
配置：主题、Monet、透明度、动效、语言
设备／窗口：Android 版本、窗口 dp、density、fontScale、导航方式
数据与触发：起始状态、操作步骤、输入内容、最终状态
前景：token → 源码色与 alpha → 最终颜色或实测代表色
背景：层级、token、底图／采样区域 → 最终颜色
对比度：计算方式、结果、适用门槛；不适用则写原因
排版：边界、重叠、裁切、换行、安全区、完整内容入口
交互：点击／长按／拖拽／键盘／读屏结果
证据：截图链接、测试名称、命令、退出码、失败数
结论：通过／不通过／待复现／不适用（原因）
遗留问题与下一步：
```

## 9. 验证命令与执行记录

以下是后续执行命令，不是本轮运行结果。当前机器完整 Robolectric／Room 验证使用已有 `scripts/proot-gradle.sh`；不得把宿主环境不支持的测试跳过后报告全量通过。

### 9.1 定向 UI 回归

```sh
scripts/proot-gradle.sh --no-daemon \
  -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" \
  -PfullSuite=true :app:testDebugUnitTest \
  --tests 'ai.xiaole.app.ui.design.*' \
  --tests 'ai.xiaole.app.ui.app.Ui2TokensContrastTest' \
  --tests 'ai.xiaole.app.ui.layout.*' \
  --tests 'ai.xiaole.app.ui.components.pane.*' \
  --tests 'ai.xiaole.app.ui.screens.companion.*' \
  --tests 'ai.xiaole.app.ui.screens.memory.*' \
  --tests 'ai.xiaole.app.ui.screens.settings.*'
```

Task B/C/F 新增或修改的专门测试应追加实际类名；现有集合通过仍不等于缺失的渲染检查通过。

### 9.2 构建与必要时的完整回归

```sh
scripts/proot-gradle.sh --no-daemon \
  -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" \
  :app:assembleDebug
```

共享主题、组件或状态变更影响广泛时，在定向结果明确后执行：

```sh
scripts/proot-gradle.sh --no-daemon \
  -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" \
  -PfullSuite=true --continue :app:testDebugUnitTest :app:assembleDebug
```

- [x] 记录实际构建产物与 SHA-256，见第 11.10 节。
- [x] 记录定向测试命令、退出码、用例数、失败与跳过，见第 11.10 节。
- [ ] 如执行完整回归，单独记录新结果及失败归属。
- [ ] 确认所有截图来自本轮已标识构建。
- [ ] 单独记录截图／交互验收，不以构建或单元测试代替。

历史 [2026-12-12 全量验证发现](2026-12-12-full-verification-findings.md) 记录过测试失败；它不是本轮 UI 修改后的结果，也不能据此推断当前同样失败或已经修复。

## 10. 更新规则、清理候选与推进日志

### 10.1 每完成一项如何标记

1. 在对应 Task 内勾选已完成的小步骤，保留未完成的测试／截图步骤。
2. 在问题台账更新状态及证据链接，不删除历史问题；H 项保留历史图片与新版本复验结果。
3. 在逐路由表只勾选已达到验收门槛的行；存在未关闭问题时写明限制，不填正常。
4. 在推进日志追加日期、ID、修改范围、验证结果与遗留项。
5. 如果当前代码已变化，重新检查旧问题再更新；本文件的颜色、行数和调用计数均为 2026-12-12 快照，后续不能未经复核沿用。

### 10.2 清理候选（本次不删除）

| 候选 | 当前判断 | 处理门槛 |
|---|---|---|
| Ui2Tokens／Ui2Metrics 与 Lumen 重复职责 | 当前仍有生产引用，不是已确认死代码 | 先完成引用迁移、主题回归与清单确认 |
| LumenTextField.errorMessage | 已接入错误说明与语义，见 11.2 | 保留并继续验证错误恢复 |
| LumenSlider、线性／环形进度 | 本轮未找到设计目录外生产调用；不能直接断言永久废弃 | 核实预览、测试、未来入口和当前基线后再决定 |
| 重复的玻璃按钮、页头与卡片封装 | 职责存在重叠，仍需逐个引用核查 | 先确认统一入口，清单确认后移除 |
| 与实际实现不符的注释和 TODO | 如胶囊裁切、液体扩散、错误说明、玻璃效果等 | 修复行为后同步说明；不拿注释当实现证据 |

### 10.3 推进日志

| 日期 | 范围 | 已完成 | 未完成／下一步 |
|---|---|---|---|
| 2026-12-12 | 审计基线 | 43 路由盘点、280 文件静态扫描、12 张应用历史截图检查、关键颜色计算、测试漏检核查 | 当前版本逐态渲染、整改、回归与最终验收 |
| 2026-12-12 | 本推进文档 | 汇总 H01–H04、C01–C12、L01–L13；建立任务、全路由清单、验收矩阵和证据模板 | 按 Task A–G 逐项推进；本次未修改生产代码或勾选任何页面最终通过 |
| 2026-12-13 | A–G 接续 | 任务标签、输入边界、头像、确认按钮、降低透明度、星期选择、首启引导及目录校验。84 项通过，归档 199 张截图 | 39 条布局标记待逐态核对，实机验收仍开放。详见第 11.10 节 |

| 2026-12-14 | 换机交接 | 修复端点选择与授权按钮间距，18 个路由增加 57 张中段截图，见 11.11 | 关于页入口用例失败，实机验收开放 |

<!-- 后续执行者在此追加真实记录，不覆盖已有历史。 -->

## 11. 本轮执行证据与未关闭项

### 11.1 已验证的失败与修复过程

| 验证 | 实际结果 | 说明 |
|---|---|---|
| 起始设计／主题定向基线 | `BUILD SUCCESSFUL`，46s | 只证明起始测试集合通过，不代表界面正常 |
| `LumenAccessibilityTest`、`LumenThemeCoherenceTest` 首次执行 | 2 项测试，2 项预期断言失败 | 辅助字低对比度、页面和控件主题来源分裂 |
| `LumenControlsAuditTest` 首次执行 | 3 项测试，3 项断言失败 | 错误说明缺失、删除动作无障碍缺失、按钮角像素检查；角像素还发现测试宿主额外 ActionBar，已调整宿主后重新验证 |
| 布局／内容回归首次执行 | 30 项测试，5 项失败 | Tab 重置、840dp 三栏、角色第 9 条事实、纪念日字段过窄、短窗口引导无滚动均复现；其余设计／主题／控件检查通过 |
| 后续 UI 与全路由截图尝试 | 52 项测试，4 项未通过 | 三项内容测试与路由渲染目录仍失败；主要截图阻塞来自软件 Canvas 不支持 MiuiX AGSL 圆角遮罩，另有 Workspace 空数组异常待定位。没有把这些失败记为通过 |
| 本次接续基线 | 12 项测试，5 项失败，2m27s | 重新确认 Markdown 辅助文字、安全输入框边界、两项截图与路由目录失败；日志 `ui-resume-baseline.log` |
| 原生光栅 AGSL 能力核验 | `AuditShaderCanvasTest` 1 项通过 | 仅在测试 Canvas 显式开启 `setHwFeaturesInSwModeEnabled` 后，按坐标输出红／蓝两种预期像素；没有跳过着色器绘制。同期扩展 Markdown 测试仍按预期失败 |
| 可读性与第一轮渲染修复 | 14 项测试，3 项失败，2m18s | Markdown 两项和内容三项通过；126/129 张截图生成，Workspace 的三种配置仍因独立的外置目录列表为空失败；安全字段截图已有边框，但旧断言取到了边框下一行，采样位置已修正待重跑；新删除动画倍率用例按预期失败 |
| 中等窗口导航审查复现 | 1 项测试，1 项预期失败，53s | 使用生产 `provideGlassHost = true`，展开 600dp 导航后，活动窗口中无法到达 More options，已落实同窗口覆盖层修复，待新回归 |
| 最新 UI 回归及 APK 验证 | `BUILD FAILED`，2m41s | 主模块编译阶段失败，仅剩记忆模块 `activeSnapshot`／`observations` 接口未衔接及其级联错误；测试任务与 APK 打包未执行，不能为本轮最终修复报通过 |

### 11.2 本轮实现状态

- [x] 共享文字／状态内容色与身份内容色已实现；统一解析 MiuiX、Ui2、Lumen 的已生效外观角色。
- [x] 开关／滑块保留 token alpha；计划选项使用主题 onPrimary；删除使用按背景选择的前景。
- [x] 删除触摸保留 700ms 按住确认并在提前释放时取消；新增提示和无障碍动作，回归执行中。
- [x] 输入错误说明和语义、独立图标／正文／计数槽位、未聚焦边界已实现。
- [x] 三栏最小宽度策略、独立折叠导航、辅助 Tab 状态修复已实现。
- [x] 陪伴页面骨架边距与安全区、纪念日纵向表单、角色事实和项目完整展开已实现。
- [x] 关系与人物入口标题区分、通用取消本地化、引导页滚动已实现。
- [ ] 当前全部实现的最终定向回归通过。
- [ ] 全路由渲染目录和文字／背景采样结果完整生成并审阅。
- [ ] GPU 玻璃、真实输入法、系统浮窗和实机状态矩阵验收。
- [ ] APK、版本身份和完整回归记录。

### 11.3 截图证据限制

本轮新增 `ComposeAuditHost` 和 `UiRouteRenderCatalogTest`，目标为 43 路由 × 浅色／深色／320dp 1.3 倍字号，输出在 `app/build/reports/ui-audit/`。截图为 Robolectric Android 原生图形下的软件 Canvas；宿主关闭系统 ActionBar、使用 squircle 形状回退，并标注降低透明度。接续调查确认 squircle 回退不能关闭玻璃按钮遮罩，实际阻塞位于 `GlassOverlays.drawGlassMask`。已用独立像素用例证明原生 Skia 可以执行 AGSL，并仅在测试 Canvas 显式放开 Android 的硬件特性检查；没有在生产代码降级或跳过着色器。它们可验证文字、几何、静态颜色及这条原生光栅绘制路径，不能代替实机 GPU 玻璃、壁纸采样、外部 App 覆盖及实际键盘结果。

后续以 `render-index.tsv`、`render-colors.tsv` 和失败堆栈逐项核验。文字局部区域主色采样只是背景估计；有图片、渐变或字形覆盖面积过大时必须人工复查，不能据其自动判整页正常。

### 11.4 接续发现与审查反馈

- 已定位并修改：`SecureTextField` 未聚焦时的边框宽度为 0，现改为必要识别边界；Markdown 辅助字、思考正文、引用、列表标记及链接按画布／卡片／代码／表头背景校正可读性，相关回归执行中。
- Workspace 异常来自 `Environment.isExternalStorageManager()` 查询空外置目录数组。初次配置 `ShadowStorageManager` 仍失败，进一步核对 Robolectric 发现 `ShadowUserEnvironment` 使用独立目录列表，已改用 `ShadowEnvironment.addExternalDir`；不修改生产存储权限逻辑，新配置待回归。
- 附件内独立审查发现两项 Important：删除按住确认依赖动画倍率；600–679dp 导航 Dialog 可能遮住会话菜单和根确认框。接续已核对代码并取得预期失败：关闭动画后不足 700ms 已调用删除；导航 More options 无法在活动窗口到达。现分别改为独立可取消的 700ms 延迟、同窗口顶层导航，并在重命名／导出／删除前关闭导航；验证中。
- 截图宿主修正：`MainActivity` 使用 `provideGlassHost = true`，此前目录截图未匹配该配置；在聊天输入区内，空的 `TopLayer` 原地回退因此占满高度。3 张 Chat 截图无效，不据此认定生产聊天页缺陷；目录已补齐生产弹层宿主与聊天 AppShell，并增加输入区位置检查。新目录待重新生成。
- 最新修复的构建与测试曾被并行记忆重构阻塞：`MemoryRecallService` 调用缺失的 `MemoryRepository.activeSnapshot`，`StructuredMemoryToolExecutor` 仍引用已删除的 `MemoryRecallResult.observations`。本轮未更改记忆业务语义或恢复已移除方案；需接口稳定后再执行 UI 回归和 APK 构建。
- 独立审查的 Minor 暂缓：根身份色动画在提供 `LocalMotionLevel` 前读取默认动效档；不影响上述确认计时修复，但关闭动效时切换主题可能仍出现较长颜色过渡。
- 清理清单继续保留第 10.2 节；本次未删除未确认的废弃组件、用户文件或历史方案。

### 11.5 接续检查点归档

[阶段截图目录](../../../app/build/reports/ui-audit-checkpoint-20261212/index.html) 包含 129 项记录：126 张已生成，3 张 Chat 因缺少生产顶层宿主判为无效，3 项 Workspace 未生成。其余 123 张仅供初始态排版与静态颜色审阅；全部页面仍需在补齐宿主后的目录重新验证，不将这一检查点计为当前版本最终通过。

目录同时保留截图索引、颜色估计与条件说明。检查点内的运行时 classes jar 校验值仅是归档时的身份线索，不是新 APK 身份，也不能证明后续源码与截图一致。

接续日志保存在 `.superpowers/sdd/2026-12-12-ui-full-audit-progress/`：`resume-baseline.log`、`resume-canvas-characterization.log`、`resume-first-fixes.log`、`resume-medium-navigation-red.log`、`resume-review-fixes-blocked.log` 和 `resume-final-verification-blocked.log`。最新最终验证运行使用 `-PfullSuite=true --continue :app:testDebugUnitTest --tests ... :app:assembleDebug`，在主模块编译阶段失败（2m41s），未执行测试及 APK 打包。注意 Gradle 的 `--tests` 必须紧随测试任务，不能放在 `assembleDebug` 后。

需要跨任务衔接的具体清单（本轮尚未改动）：

1. `MemoryRecallService.kt:132` 调用了 `MemoryRepository.activeSnapshot(owner)`，仓库没有该接口；需要记忆任务补齐一致性快照接口或按其当前基线调整调用。
2. `StructuredMemoryToolExecutor.kt:81` 和输出拼装仍引用已移除的 `MemoryRecallResult.observations`；需要确认观察层移除基线后清理该遗留输出，不能自行恢复旧方案。

以上涉及记忆业务边界及废弃引用清理，超出第 2 节既定 UI 语义范围。处理前按用户清理规则确认归属；本轮 UI 代码、回归用例与阶段证据均保留。

**2026-12-12 用户确认：交给记忆任务修复。** 本轮 UI 任务不接管这两处记忆接口修复，不恢复观察层或删除其遗留输出。接续入口：记忆任务恢复编译后，先重跑 `LumenControlsAuditTest`、`MediumNavigationAuditTest`、`ChatLayoutAuditTest`、`UiRouteRenderCatalogTest`，再执行第 9 节 UI 回归及 APK 构建；最终结果明确前继续保留全部验收未完成标记。

### 11.6 本轮收尾

2026-12-12 用户要求“收尾”。已整理[收尾交接记录](2026-12-12-ui-audit-handoff.md)，保留 UI 实现、失败复现用例、阶段图库和接续命令。收尾时再次执行四个关键 UI 测试类及 `assembleDebug`：`BUILD FAILED`，耗时 1m24s，仍在 `compileDebugKotlin` 因记忆接口未衔接失败，测试和 APK 打包未执行。`git diff --check` 通过，已归档图库无缺失引用。未自动提交、合并、推送或清理其他任务改动；全量验收保持未完成。

[tokens]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/design/LumenTokens.kt
[button]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/design/LumenButton.kt
[switch]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/design/LumenSwitch.kt
[theme]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppTheme.kt
[lumen-theme]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/design/LumenTheme.kt
[status]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/components/StatusColors.kt
[image-settings]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/screens/imagegen/ImageGenSettingsScreen.kt
[scheduled]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/screens/scheduled/ScheduledTaskEditorScreen.kt
[portrait]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/screens/characters/CharacterPortraitCard.kt
[people]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/screens/companion/CompanionPersonMemoryScreen.kt
[shell]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/app/AgentAppShell.kt
[pane]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/components/pane/ConversationPanePanel.kt
[pane-scaffold]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/components/pane/ConversationSidePaneScaffold.kt
[aux]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/components/pane/AuxiliaryPane.kt
[field]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/design/LumenTextField.kt
[relationship]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/screens/companion/CompanionRelationshipScreen.kt
[life]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/screens/companion/CompanionLifeScreen.kt
[proactive]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/screens/companion/CompanionProactiveScreen.kt
[memory]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/screens/memory/AgentMemoryScreen.kt
[actions]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/design/LumenDialogActions.kt
[onboarding]: ../../../app/src/main/kotlin/ai/xiaole/app/ui/screens/onboarding/OnboardingOverlay.kt

### 11.7 2026-12-13 路由颜色扫描与选中态修复

**当前证据：** [路由索引](../../../app/build/reports/ui-audit/render-index.tsv)、[文字颜色与对比度明细](../../../app/build/reports/ui-audit/render-colors.tsv)、[扫描失败列表](../../../app/build/reports/ui-audit/render-failures.txt)。最新目录测试通过：43 个路由各有浅色 360dp、深色 360dp、窄屏 320dp/130% 字号截图，共 129 张；扫描记录 1,288 条文字布局样本，失败列表为空。

**这轮为什么不能再称“正常”：** 旧目录测试只断言语义树有文字、截图无异常；它会在 4.5:1 以下照常通过。当前规则已改成先从截图文本 bounds 采样主背景像素、按前景 alpha 合成实际文字色、计算 WCAG 对比度；启用控件和普通静态文字低于 4.5:1 会让测试失败。禁用态按规则单独豁免，但仍保留实际颜色与对比度供产品可读性审阅；没有把“测试通过”扩展成整页通过。

**最终组合验证（2026-12-13）：** `LumenControlsAuditTest` 7 项、`MediumNavigationAuditTest` 1 项、`ChatLayoutAuditTest` 1 项、`UiRouteRenderCatalogTest` 1 项、`CompanionProactiveScreenTest` 2 项、`ProviderConnectionFieldsAuditTest` 1 项，共 13 项通过；`assembleDebug` 成功。APK：`app/build/outputs/apk/debug/XiaoleAI-v4.0.0-debug.apk`，SHA-256：`d9d4de4983ab1f59d56a22797aa6cc00bbb1e6b447fbef31fd3db21985a7d416`。`git diff --check` 通过。

`render-colors.tsv` 的 `foreground_argb` 是源色（含 alpha），`rendered_foreground` 是源色叠加样本背景后的合成色，`background_sample` 是截图文字 bounds 内的主像素估计，`interaction_state` 区分 `enabled`、`static`、`disabled`、`dimmed_noninteractive`。精确匹配的 Lumen／Miuix 及禁用透明度变体会显示 token 名；仍无法精确映射的局部颜色保留 `component/local`。文本颜色比率是按合成色计算的，不是仅看 token 常量。

| 页面／控件与触发状态 | 前景 token | 浅色合成前景／背景／比率 | 深色合成前景／背景／比率 |
|---|---|---|---|
| CharacterEditor「Save character」；姓名为空，`canSave=false` | `miuix.disabledOnPrimaryButton` | `#EBD1C9`／`#DFB5A8`，1.28:1（源 `#61FFFFFF`） | `#4E352D`／`#6C463B`，1.38:1（源 `#611C1917`） |
| Memory「Current character」；当前助手范围没有可用角色 scope | `label2.disabled.38` | `#C2BDB9`／`#F6F3F0`，1.69:1（源 `#616D6460`） | `#54504D`／`#211E1C`，2.08:1（源 `#61A8A29E`） |
| CompanionPersonMemory「Test」；召回查询为空，按钮不可用 | `miuix.disabledOnSurface`／`miuix.disabledOnSecondaryVariant` | `#B69A91`／`#E2BAAF`，1.48:1（源 `#616E6560`） | `#866C64`／`#714B40`，1.56:1（源 `#61A8A29E`） |
| CommunityCatalogProvider「Import (0)」；尚无已选模型／目录载入时 `canImport=false` | `miuix.disabledOnPrimaryButton` | `#EBD1C9`／`#DFB5A8`，1.28:1（源 `#61FFFFFF`） | `#4E352D`／`#6C463B`，1.38:1（源 `#611C1917`） |
| DshPlugins「Install Plugin」及说明；DSH Host 为 Not ready，调用侧 `enabled=false` | `miuix.disabledOnSurface`／`miuix.disabledOnSecondaryVariant` | `#C8C4C3`／`#FFFFFF`，1.73:1（源 `#616E6560`） | `#575250`／`#252120`，2.07:1（源 `#61A8A29E`） |
| DshPlugins「Start DSH」；Host 未就绪，`enabled=hostReady && !operationPending` 为 false | `miuix.disabledOnSurface`／`miuix.disabledOnSecondaryVariant` | `#B69A91`／`#E2BAAF`，1.48:1（源 `#616E6560`） | `#866C64`／`#714B40`，1.56:1（源 `#61A8A29E`） |
| DshPluginMarket「Install from source」；Host 未就绪，`LumenActionRow.enabled=false` | `label1.disabled.52` | `#8F8D8D`／`#FFFFFF`，3.30:1（源 `#85292524`） | 深色样本不低于 4.5:1 |

上表 7 组在不同配置下合计 22 条低对比样本：16 条有 Disabled 语义，另 6 条是 DSH 禁用行的文字节点——控件库从无效操作行移除了 click action，原扫描器曾把静态子文字错记为 enabled；本次以低 alpha 标记 `dimmed_noninteractive`，并对照 `DshPluginsScreen` 的 `hostReady && !operationPending` 调用条件确认其实际是禁用态。窄屏重复的浅色结果也在 TSV 中；`Start DSH` 在窄屏首屏以下，没有被当前首屏截图采样。

这些禁用态不被自动判作 WCAG 普通文字失败；但 1.28–2.08:1 的按钮和选项在截图里确实非常淡，是待产品决策的禁用态可读性风险。3.30:1 的 DSH 市场入口也低于普通小字 4.5:1，但高于本轮其他禁用项。当前没有确认的启用／静态小字低于 4.5:1；阈值门禁若检测到会将目录测试置失败。

**已修复的活跃状态误显示：** CompanionProactive 的 `Standard` 是当前 `proactiveIntensity == 1`，旧实现却传 `enabled=false`，把所选档位画成灰色禁用态。修复前估算为浅色 1.48:1、深色 1.56:1；现改为 `LumenChip(selected=...)`，当前项仍可操作，选中 `label1` 前景分别为浅色 `#292524` 对 `#F6E9E6`（12.80:1）、深色 `#F5F0EB` 对 `#3D2F2A`（11.32:1）。浅／深色实际截图：[浅色](../../../app/build/reports/ui-audit/proactive-selected-light.png)、[深色](../../../app/build/reports/ui-audit/proactive-selected-dark.png)。`CompanionProactiveScreenTest` 会断言交互仍启用、实际合成对比度达 4.5:1、点击仍产生动作。

**范围限制：** 129 张图是三种初始 fixture 视口，不是 129 个页面的全部交互状态。滚动下方、对话框／菜单、键盘、错误／空／加载的所有组合尚未全覆盖；文本 bounds 内主像素只是背景估计，富文本 inline spans 目前只采基础文字样式。GPU backdrop、真实输入法、TalkBack、硬件浮窗与实机设备仍需独立验证。当前结果足以列出已采样问题，但不能据此称每个页面、每个状态都验收正常。

**窄屏排版补充：** 同一主动联系页在 320dp／130% 字号时，三档按钮仍被硬塞进 `Row`，`High` 文本变成 4 行逐字竖排。`intensityLabelsStaySingleLineAtNarrowLargeText` 先复现此失败，再将选项容器改为 `FlowRow`；现三项各自保持单行，`High` 整体折到第二行。[修复后窄屏截图](../../../app/build/reports/ui-audit/proactive-narrow130.png)。这也说明路由颜色／渲染通过不能替代布局检查；其他路由仍需滚动末端、密集行和大字状态的逐项目测／交互验收。

### 11.8 2026-12-13 服务商配置页输入框可见性补查

**本次纠正审计盲点：** 用户指出“免费 DeepSeek”页里 API Key 有明显输入框，名称与 Base URL 却像普通文字。复查附件截图与源码后确认：三个字段原本都是可编辑控件；API Key 走自绘 `SecureTextField`，有灰底和圆角描边；名称与 Base URL 走 Miuix 默认 `TextField`，已填内容时背景与白色卡片几乎融在一起。字段语义树证明“可编辑”并不能证明用户能看出它是输入框。首次组件回归实测未聚焦 Name 边缘约 **1.23:1**，低于可识别控件 3:1 门槛。

上一轮路由目录中的 `ModelProviderDetail("audit")` 使用了不存在的 fixture ID，截出的其实是“Provider not found”，却因页面文字和无渲染异常而计为该路由截图成功。这是本次漏检的直接原因，证明此前将路由存在／可渲染当覆盖证据不够。现将路由 fixture 改为真实内置 `DeepSeek`，并断言实际详情展示名称、Base URL 与可编辑连接字段。

**修复：** `ProviderConnectionFields` 的名称、Base URL、Vertex 项目／区域和 Anthropic 版本字段统一走 `ProviderTextField`：背景为 `Lumen.fill1` 合成到 `surfaceSolid`，未聚焦边框用 `Lumen.controlOutline`，聚焦后用 2dp `Lumen.identityContent`；Miuix 内层背景和边框透明，避免重复绘制。API Key 保留安全输入、掩码和显隐按钮，三类字段现在使用同一表面与边界语言。没有改名、URL、密钥的保存和验证逻辑。

`ProviderConnectionFieldsAuditTest` 在 Provider 卡片的真实父背景下分别渲染浅／深主题，确认 Name、Base URL、API Key 三项均有编辑语义，且未聚焦边缘对比度至少 3:1。真实路由截图现在显示已配置 DeepSeek：[浅色详情](../../../app/build/reports/ui-audit/routes/light/ModelProviderDetail.png)、[深色详情](../../../app/build/reports/ui-audit/routes/dark/ModelProviderDetail.png)、[窄屏大字详情](../../../app/build/reports/ui-audit/routes/narrow130/ModelProviderDetail.png)。字段组件局部截图：[浅色](../../../app/build/reports/ui-audit/provider-connection-fields-light.png)、[深色](../../../app/build/reports/ui-audit/provider-connection-fields-dark.png)。当时的目录扫描为 43×3 = 129 张、1,288 条文字样本；后续记忆页布局修改后的最终重跑数据记在第 11.9 节。

### 11.9 2026-12-13 记忆页窄屏组件裁切修复

**用户截图复核：** 用户提供的 320dp／大字号记忆页截图显示了之前 route fixture 没覆盖的组件几何问题：角色 scope Chip 在固定 `Row` 里逐字竖排；结构化长期记忆操作按钮在固定 `Row` 里横向溢出；小布来源记录的右侧操作被记录正文挤成窄列，嵌在同一受限滚动区的标题与底部批量操作也容易贴着裁切边缘；`MEMORY.md` 标题与 156dp 预览／编辑切换共用单行，也会互相挤压。单纯的颜色比率检查与“存在点击语义”都发现不了这些布局问题。

**修复：** scope 选择器和结构化记忆的总结／整理／导入导出／查看操作改为 `FlowRow`；小布来源卡片将标题与内容分开，来源条目不再被固定 250dp 的内层滚动视口裁切，统一交由记忆页主滚动承载，批量操作另置卡片底部；每条来源正文、时间与遗忘操作改成纵向分区，操作按钮可使用完整宽度；窄文档头采用上下布局，`MEMORY.md` 和预览／编辑切换各有完整空间。大屏仍保留文件名与切换横排布局。

[修复后窄屏记忆页顶部截图](../../../app/build/reports/ui-audit/memory-actions-narrow130-top.png)、[结构化记忆操作与文档头截图](../../../app/build/reports/ui-audit/memory-structured-actions-narrow130.png)。`MemoryActionLayoutAuditTest` 在 320dp／130% 字号真实 Compose 树中检查：角色 scope、记忆操作标签、文件名和 Preview／Edit 均为单行；按钮横向仍在屏内；小布来源标题位于来源条目与批量操作之前，页面主滚动可达全部条目；所有来源遗忘按钮均有单行文字并留在横向视口内。回归通过。

**本轮剩余范围：** 这次按用户截图修复具体的 scope、结构化操作、MEMORY.md 头和小布来源组件；不是对所有记忆编辑／搜索／长列表状态的穷举。IME 弹出／隐藏、横屏、极长事实或来源、TalkBack 与实机仍需后续状态矩阵。

**最新 APK（2026-12-13）：** `app/build/outputs/apk/debug/XiaoleAI-v4.0.0-debug.apk`，SHA-256：`e55416710ac29fbc9abea6aefdcec3f0a86c363d633f62d3d79ed9565198ebf2`。

**记忆页最终回归结果（2026-12-13）：** `MemoryActionLayoutAuditTest` 通过；与本轮前述 UI 定向测试合并执行 9 个测试类、20 项，全部通过，`assembleDebug` 成功。最终路由截图目录 43×3 = 129 张，颜色明细 1,302 条文字样本，22 条低对比样本均处于 disabled／dimmed_noninteractive，启用／静态文字阈值违规为 0；`render-failures.txt` 为空。APK SHA-256 与测试明细见上。页面截图证据为上方三张 `memory-actions-*` 文件。

### 11.10 2026-12-13 交互、滚动与窄屏回归

在 `fix/ui-full-audit-20261212` 分支、`c59e5ee3` 加现有工作区改动上执行。第 4、5 节的原始问题与 11.1–11.9 的旧结果按当时快照保留。本次构建与证据以本节为准。

[截图目录](../../../app/build/reports/ui-audit-a735ba8d28ed/index.html) · [源码与截图哈希](../../../app/build/reports/ui-audit-a735ba8d28ed/manifest.json) · [颜色](../../../app/build/reports/ui-audit-a735ba8d28ed/render-colors.tsv) · [布局](../../../app/build/reports/ui-audit-a735ba8d28ed/render-geometry.tsv) · [滚动](../../../app/build/reports/ui-audit-a735ba8d28ed/render-scroll.tsv)

| 范围 | 复现、处理和证据 | 仍需核验 |
|---|---|---|
| A、B，角色与按钮 | 白字头像旧渐变最亮端约 1.82:1，现校验全部六组端点。背景按接近的颜色分组，再取组内实际像素。服务商底部重置按钮原浅色约 1.26:1、深色约 1.27:1，改用浅错误底与对应文字，浅色、深色、窄屏均达 4.5:1。任务停止、删除和子代理同类按钮共用配色 | 上传亮图上的标记、真实按压与浮层过渡仍需核对 |
| B、C，任务与设置 | 任务分段带计数逐项切换，窄屏下完整显示。设置普通输入框未聚焦对比度原为 1.23:1，现浅深两色填写和聚焦均达 3:1，清空再输入回调正确。服务商系统提示、任务搜索和计划编辑字段复用同一描边 | 密码显隐、真实输入法与错误恢复 |
| B，计划任务 | 下次运行时间可换行。六个快捷选项与七个星期选项按可用宽度排布，暴露选中／勾选状态。320dp、130% 字号选择每周、切换周六、确认通过。按钮按实测文字宽度排布。[时间弹窗](../../../app/build/reports/ui-audit-a735ba8d28ed/scheduled-weekly-days.png) | 更短窗口、长本地化标签和高级设置中的下拉项 |
| D，聊天 | 用已填草稿区分搜索和聊天输入框，599、600、679、680、839、840、900、1024、1039、1040dp × 420dp 全部检查位置和可用宽度。600dp 菜单及重命名通过 | 拖拽、软键盘、转场与 TalkBack 仍开放 |
| E，陪伴与记忆 | 0／1／8／9 条角色事实、只读与切换角色、六个创作项目展开收起通过 | 长名字、长日期、跨作用域持久化和真实操作路径 |
| F，H04、L13 | 降低透明度时顶栏、插件菜单和时间弹窗不再透出下层文字。插件禁用仍可查看详情，更新与卸载不可用。360×420dp、200% 字号三步引导可滚动至操作，跳过按钮与滚动内容分开测量 | 插件安装状态变化、引导跳过及系统返回、实际 GPU 合成 |
| G，测试宿主 | 设置页滚动时缺失 `localeConfigRes` 曾导致渲染协程异常而 JUnit 仍通过。补齐后滚动范围从 0 至 6042／6042，并核对关于区版本。渲染宿主传播协程异常。社区目录等待本地数据，角色、MCP 和服务商核对真实内容 | 首屏检查不覆盖所有中间位置和异步状态 |

**实际验证。** 初始矩阵 15 项中 4 项失败。接续首轮 83 项中 1 项失败。修正布局断言后追加滚动、遮挡及每周选择用例并复现失败。最终 `dec13-ui-regression.log` 记录 `BUILD SUCCESSFUL`，耗时 4m31s，25 类 84 项通过，失败、错误、跳过均为 0。颜色定向 `LumenAccessibilityTest` 3 项、`LumenThemeCoherenceTest` 3 项、`Ui2TokensContrastTest` 6 项均通过。执行命令如下，日志与本机分批配置保存在 `.superpowers/sdd/2026-12-12-ui-full-audit-progress/`。

```sh
scripts/proot-gradle.sh --no-daemon \
  -Dorg.gradle.java.home="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" \
  -PfullSuite=true -I .superpowers/sdd/2026-12-12-ui-full-audit-progress/scoped.gradle \
  '-Daudit.classes=ai/xiaole/app/ui/design/**/*Test.class,ai/xiaole/app/ui/layout/**/*Test.class,ai/xiaole/app/ui/components/pane/**/*Test.class,ai/xiaole/app/ui/screens/companion/**/*Test.class,ai/xiaole/app/ui/screens/memory/**/*Test.class,ai/xiaole/app/ui/screens/settings/**/*Test.class,Ui2TokensContrastTest,UiContentAuditTest,UiRouteRenderCatalogTest,ProviderConnectionFieldsAuditTest,LumenThemeCoherenceTest,MediumNavigationAuditTest,ChatLayoutAuditTest,Ui2TypeAndDensityTest' \
  --continue :app:testDebugUnitTest :app:assembleDebug
python scripts/ui-audit-report.py
```

[调试 APK](../../../app/build/reports/ui-audit-a735ba8d28ed/XiaoleAI-v4.0.0-debug.apk) SHA-256 为 `a735ba8d28edfd4baa782e99839655c725b25b1d7d140b0437fab9bc95b90dfd`。归档后复核 APK、清单内报告和源码哈希均匹配，`git diff --check` 通过。

**证据范围。** Robolectric API 36 原生光栅，英语资源，降低透明度。129 张首屏图来自 43 路由的浅色 360dp、深色 360dp 和浅色 320dp／130% 字号。24 个窄屏路由滚动到语义末端，19 个该状态未报告可滚动范围，另有服务商浅深色末端 2 张。加上 10 张聊天窗口、34 张交互和组件图共 199 张。首屏 1,332 条文字样本中静态 852、启用 460、禁用 20，最低约 4.79:1。背景为截图估计，富文本仍需单独审阅。

**未关闭。** 1,415 条布局记录中 39 条标记需复核。已看到有些空态短句完整显示，同时仍有聊天占位、窄屏标题、角色简介和 MCP 长名称省略。下一步核对内容展开路径、长标题、滚动中段、加载失败、短窗口与 200% 字号。真实键盘、GPU 玻璃、系统浮窗和 TalkBack 仍须设备验收。本轮为定向 UI 回归，未执行全仓测试。清理候选沿用第 10.2 节，`LumenTextField.errorMessage` 已接入错误反馈，保留此能力。未做未经确认的清理。

### 11.11 2026-12-14 换机交接与分段滚动复验

在 `fix/ui-full-audit-20261212` 继续。Android 环境并行开发快照为 `transfer/android-environment-20261214`（`3e8982a7`）及 `transfer/android-toolchain-20261214`（`a27db472`）。两者基于 `c59e5ee3`，和当前分支有同名文件的不同实现，集成前需逐项核查。

**已复现与修复**

- `ProviderConnectionFieldsAuditTest` 在 320dp、130% 字号下测到端点标题仅 93px 宽，折为两行。带说明且没有自定义底部内容的下拉项将选中值独立放在下方。标题和当前 API 现均为单行，打开菜单、切换 Responses API、检查草稿与说明通过。
- `Autonomy` 三个批量操作原本在 y=515 和 592 处边缘相接。中间按钮上下留 8dp，末端截图与三个操作的可见高度、独立边界检查通过。
- 复核上一轮生图说明、可见输入框边界、聊天提示和 MCP 工具名。角色简介弹层可滚至末端并关闭，MCP 长描述可展开收起。窄屏生图的模型预设仍有长词断行，单行已填 URL 的尾部可见性待交互验证。

**本机构建证据**

[截图目录](../../../app/build/reports/ui-audit-38a9fffbad20/index.html) · [清单](../../../app/build/reports/ui-audit-38a9fffbad20/manifest.json) · [端点菜单](../../../app/build/reports/ui-audit-38a9fffbad20/provider-endpoint-menu-narrow130.png) · [授权页](../../../app/build/reports/ui-audit-38a9fffbad20/scroll/Autonomy.png) · [滚动明细](../../../app/build/reports/ui-audit-38a9fffbad20/render-scroll.tsv)

`assembleDebug` 成功，APK SHA-256 `38a9fffbad202fe6aacf32a1a1fb96fadf4722427331e08887a35da146944c0a`。归档时核对 1,489 个 Kotlin/XML 文件和 292 个报告文件及构建产物的哈希。第 11.10 节命令中将设置包通配符替换为 `SettingsGroupingTest`，其余定向选择器相同，耗时 4m44s，25 类共 85 项通过，失败、错误、跳过均为 0。`scoped.gradle` 是本机临时配置，新设备可直接用第 9 节 Gradle 命令并追加 `--tests '*UiRouteRenderCatalogTest' --tests '*ProviderConnectionFieldsAuditTest' --tests '*UiContentAuditTest' --tests '*ChatLayoutAuditTest'`。构建目录不随 Git 同步。

`SettingsAboutTest.aboutOpensSeparateCodesAndCopiesOnlyTheGroupNumber` 单独复测仍报 `Missing visible action 为爱发电打赏`，当前关于区尚缺打赏和 QQ 群入口。曾临时把该用例改成只验证顺序，已完整恢复原断言。那次 `6faa4fa71c10` 的通过结果作废，后续需对照原用例复测两处入口、弹窗和群号复制。

**证据边界**

- 43 路由 × 3 配置共 129 张首屏。文字样本 1,349 条（静态 860、可操作 469、禁用 20），最低 4.7850704，低于 4.5 的样本为 0。中段和末端截图不计入首屏统计。
- 1,433 条布局数据中 33 条标记。角色简介和 MCP 描述预览占 6 条，角色名和服务商页签占 9 条，空态占 13 条，折叠标题占 5 条。五个标题在首屏都能完整换行，授权、关系、社区目录及 DSH 管理滚动后小标题有省略。网页工具当前状态没有滚动范围。仍需逐态核对，不能把全部标记算作裁切。
- 18 路由共 57 张中段图，另有 25 张窄屏末端及服务商浅深色末端 2 张。每步请求滚动视口高度的 65%，按语义报告的实际位置记录，Lazy 列表范围会变化。两个社区目录达到 12 步采样上限后跳至末端。连同 10 张聊天窗口和 38 张交互组件图共 261 张。实机与清理候选沿用第 2、8、10.2 节约束。

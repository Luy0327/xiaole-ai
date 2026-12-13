# 全局 UI 统一改造说明

> 版本：2026-12-11
> 状态：当前实施基线

## 目标

以聊天首页的 Lumen Glass v2 视觉语言为全局基准，让二级页面、设置页、陪伴页、记忆页和会话侧栏使用同一套页面骨架、文本层级、操作控件、间距和响应式边界。功能、导航语义和数据模型保持不变。

## 现状问题

- `AgentAppTheme` 同时注入 Miuix、Ui2 和 Lumen 三套视觉入口，颜色与字体语义可能来自不同来源。
- `ScaffoldPage` 虽然是统一入口，但页面内容仍大量直接使用 MiuiX `Card`、`Text`、`SwitchPreference`、`ArrowPreference` 和硬编码尺寸。
- 设置、陪伴、记忆和自主授权页面以散落的文字列表为主，缺少与聊天首页一致的 surface 层级和分组结构。
- 页面顶栏存在裸返回图标、玻璃胶囊和大标题三种表现，滚动与内容层级在部分页面不稳定。
- 侧栏使用固定宽度约束和全宽页面测量组合，在窄屏或过渡状态下会出现右侧内容露出和硬裁切。
- 部分页面的底部安全区、输入法避让和列表末尾留白由页面自行处理，容易造成内容截断。

## 设计决策

### 视觉基准

- 继续使用 Lumen Glass v2，不引入新的视觉人格或颜色体系。
- `Lumen.colors`、`LumenType`、`LumenSpace`、`LumenRadius` 和 `LumenZ` 是页面代码的唯一语义入口。
- MiuiX 仅保留玻璃采样、系统导航和暂时没有等价封装的底层能力；页面不再直接依赖 MiuiX 的文本、卡片和偏好项样式。
- 设置页采用低噪声 surface 分组，不把所有内容做成浮动卡片；可操作行有明确的点击区域、状态控件和层级。

### 页面骨架

- 二级页统一使用 `ScaffoldPage`：顶部标题、返回按钮、滚动融合、宽屏最大内容宽度和底部安全区由骨架负责。
- 页面内容使用 `LumenPageSection`、`LumenSettingRow` 和 `LumenCard` 等语义组件，避免页面重复拼接间距和颜色。
- 窄屏使用统一页面水平边距；宽屏使用居中最大宽度，不让列表形成不可滚动的空白死区。
- 侧栏宽度由窗口尺寸和内容最小可用宽度共同计算，关闭态、拖拽态和打开态都不产生内容重叠或越界。

### 首批页面

- `AutonomyPolicyScreen`
- `SettingsScreen`
- `AgentMemoryScreen`
- `CompanionOverviewScreen`
- `CompanionRelationshipScreen`
- `CompanionPersonMemoryScreen`
- `AgentAppShell` 与 `ConversationSidePaneScaffold`

## 不在本批次

- 不改变导航路由、业务状态、持久化格式、权限逻辑和文案语义。
- 不删除 `Ui2Tokens`、`Ui2Metrics`、`P2ComponentShowcase` 或旧 MiuiX 组件；先完成引用审计并单独提交清理清单。
- 不把终端、浏览器和复杂对话渲染器改造成普通设置行；这些页面保留其专用交互，只接入统一的外壳和 token。

## 验收标准

- 首批页面在浅色、深色、窄屏和宽屏下都使用一致的顶栏、页面背景、内容宽度和底部安全区。
- 页面标题、正文、辅助说明和分组标题不再直接读取 `MiuixTheme.textStyles`。
- 首批页面不再直接使用 MiuiX `Card`、`BasicComponent`、`ArrowPreference`、`SwitchPreference` 作为视觉组件。
- 关键操作行的控件、禁用态、错误态和空态具有稳定的最小触控尺寸，长文本不会挤压箭头或开关。
- 会话侧栏打开、关闭和拖拽过程不出现右侧页面硬裁切、重叠或不可达内容。
- 新增或修改的纯布局决策有单元测试；目标模块编译和相关 Robolectric 测试通过。

## 遗留清理清单

以下项目在本批次只记录，不删除，待引用审计完成后再征得确认：

- `Ui2Tokens.kt` 与 `Ui2Metrics.kt` 的重复 token 职责。
- `P2ComponentShowcase.kt` 的生产源集位置。
- `GlassIconButton`、`GlassDialogButton`、`AdaptiveTopAppBar` 等 MiuiX 页面封装的重复入口。
- 页面中仍直接引用 MiuiX `Text`、`Card`、`BasicComponent` 和 Preference 组件的调用点。
- 页面内硬编码的圆角、间距、字号和动画时长。

## 2026-12-12 可读性与响应式补充

本节按全量审计修正实际不可读或不可用的情况，推进与验收记录见 [全量 UI 推进文档](../superpowers/plans/2026-12-12-ui-full-audit-progress.md)。

- 状态装饰／填充色保留原语义，普通状态文字使用 `Lumen.colors.statusContent`；身份色文字使用 `Lumen.identityContent`，不可直接将填充色作为所有背景上的正文色。
- 普通文字对实际合成背景至少 4.5:1，必要图标／控件识别至少 3:1；先合成透明度。禁用态的规范豁免与产品可读性分别记录。
- 外观设置在根主题解析一次，Lumen、MiuiX 和仍在使用的 Ui2 入口共享解析后的表面、强调与文字角色；不无故忽略现有主题族、Monet、纯黑及夜间设置。
- 主按钮、计划选项等实底操作使用对应 on-color；原始身份色与状态色继续用于光球、光晕、装饰填充等用途。
- 三栏至少需要 320dp 导航、360dp 聊天和 360dp 辅助内容，因此三栏起点调整为 1040dp。600–1039dp 使用双栏，不足以同时容纳完整导航与聊天时使用独立紧凑导航，完整会话操作保持可达。
- 高风险触摸确认保留 700ms 按住机制，显示“按住确认”；提前释放或取消不能在后台继续触发，读屏提供等价且明确的确认动作。
- 输入错误说明不依赖焦点；标签、正文、图标、计数分别分配空间。窄屏纪念日表单采用纵向字段，避免日期输入被挤成不可用宽度。
- 截断摘要需有完整查看路径；角色现实记忆仍只读并按作用域隔离，展开状态随作用域切换重置。
- 模拟环境的非着色器截图只能证明对应回退路径；GPU 玻璃、真实键盘、壁纸及系统浮窗必须单独验收。

# P5 MiuixTheme → Lumen 映射表

**创建时间：** 2026-12-11  
**验证来源：** DecisionSheet.kt 改造实践

---

## 颜色映射（MiuixTheme.colorScheme → Lumen.colors）

| MiuixTheme.colorScheme | Lumen.colors | 用途 | 验证状态 |
|------------------------|--------------|------|----------|
| onSurfaceVariantSummary | label2 | 次要文字 | ✅ DecisionSheet |
| onSurface | label1 | 主要文字 | 待验证 |
| primary | identity.solid | 强调色/身份色 | ✅ DecisionSheet |
| error | status.error | 错误提示 | ✅ DecisionSheet |
| surface | surfaceSolid | 卡片背景 | 待验证 |
| background | canvas | 页面背景 | 待验证 |
| ... | ... | ... | ... |

---

## 字体映射（MiuixTheme.textStyles → LumenType）

| MiuixTheme.textStyles | LumenType | 规格 | 验证状态 |
|-----------------------|-----------|------|----------|
| title1 | Title1 | 22sp, line 28sp, W600 | ✅ DecisionSheet |
| body1 | Body1 | 16sp, line 26sp, W400 | ✅ DecisionSheet |
| footnote1 | Footnote | 13sp, line 17sp, W400 | ✅ DecisionSheet |
| footnote2 | Caption | 11sp, line 14sp, W500 | 待验证 |
| button | Callout | 15sp, line 21sp, W400 | ✅ AgentSkillsScreen |
| title2 | Title2 | 17sp, line 22sp, W600 | 待验证 |
| subhead | Subhead | 14sp, line 19sp, W400 | 待验证 |
| callout | Callout | 15sp, line 21sp, W400 | 待验证 |
| ... | ... | ... | ... |

---

## 间距映射（硬编码 dp → LumenSpace）

| 硬编码 | LumenSpace | 用途 | 验证状态 |
|--------|------------|------|----------|
| 2.dp | X2 | 最小间距 | ✅ 已定义 |
| 4.dp | X4 | 小间距 | ✅ DecisionSheet |
| 8.dp | X8 | 常用间距 | ✅ DecisionSheet |
| 12.dp | X12 | 卡片内边距 | ✅ DecisionSheet |
| 16.dp | X16 | 标准间距 | ✅ DecisionSheet |
| 20.dp | X20 / PageHorizontal | 页面边距 | ✅ 已定义 |
| 24.dp | X24 | 大间距 | ✅ 已定义 |
| 32.dp | X32 | 超大间距 | ✅ 已定义 |
| 40.dp | X40 | 特大间距 | ✅ 已定义 |
| 56.dp | X56 | 超大间距 | ✅ 已定义 |

**不在 LumenSpace 中的值（保留硬编码）：**
- 6.dp（未定义，使用较少）
- 10.dp（未定义，使用较少）
- 18.dp（未定义，特殊尺寸）
- 其他非标准值

---

## 改造原则

### 1. 颜色替换
- **步骤 1：** 在函数开头提取 Lumen 变量：
  ```kotlin
  val lumenColors = Lumen.colors
  val lumenIdentity = Lumen.identity
  ```
- **步骤 2：** 替换所有 MiuixTheme.colorScheme 引用
- **步骤 3：** 删除 MiuixTheme 导入

### 2. 字体替换
- 直接替换 `style = MiuixTheme.textStyles.xxx` → `style = LumenType.Xxx`
- 注意首字母大写（title1 → Title1）

### 3. 间距替换
- 优先使用 LumenSpace（X4, X8, X12, X16 等）
- 非标准值保留硬编码（6.dp, 10.dp, 18.dp）
- 页面边距优先使用 LumenSpace.PageHorizontal (20.dp)

### 4. 验证清单
- ✅ 删除 MiuixTheme 导入
- ✅ 添加 Lumen, LumenSpace, LumenType 导入
- ✅ 编译通过
- ✅ 视觉效果正确（需实机验证）

---

## 已完成文件

| 文件 | 行数 | MiuixTheme 引用 | 硬编码 dp | 改造状态 | Git Commit |
|------|------|----------------|----------|----------|------------|
| DecisionSheet.kt | 257 | 14处 | 10处 | ✅ 完成 | 66da8ee5 |
| TaskInboxScreen.kt | 305 | 2处 | 6处 | ✅ 完成 | 待提交 |
| AgentSkillsScreen.kt | 273 | 1处 | 8处 | ✅ 完成 | 待提交 |

**批次1总计：** 3 文件，835 行，17 处 MiuixTheme，24 处硬编码 dp

---

## 待改造文件（批次1）

| 文件 | 行数 | 预计工作量 | 优先级 |
|------|------|-----------|--------|
| TaskInboxScreen.kt | 305 | 30分钟 | 高 |
| AgentSkillsScreen.kt | 273 | 30分钟 | 高 |

---

## 待改造文件（批次2）

| 文件 | 行数 | 预计工作量 | 优先级 |
|------|------|-----------|--------|
| AgentMemoryScreen.kt | 1357 | 2-3小时 | 高 |
| SettingsScreen.kt | 892 | 1.5-2小时 | 高 |
| TaskDetailScreen.kt | 1027 | 1.5-2小时 | 高 |

---

## 参考资料

- Lumen Token 定义：`app/src/main/kotlin/ai/xiaole/app/ui/design/LumenTokens.kt`
- 设计规范：`docs/design-new/XIAOLE_VISUAL_MOTION_SPEC.md` §4-5
- P5 计划：`docs/design-new/P5_PLAN.md`

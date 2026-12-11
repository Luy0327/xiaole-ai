# Xiaole UI 组件使用规范

> 琉光 Lumen Glass v2 设计系统实施指南
> 
> 更新日期：2026-12-11  
> 状态：Active

---

## 目录

1. [设计系统概览](#1-设计系统概览)
2. [LumenCard 使用规范](#2-lumencard-使用规范)
3. [LumenType 字体选择指南](#3-lumentype-字体选择指南)
4. [LumenSpace 间距规范](#4-lumenspace-间距规范)
5. [Lumen.colors 色彩使用](#5-lumencolors-色彩使用)
6. [响应式布局最佳实践](#6-响应式布局最佳实践)
7. [常见错误与修复](#7-常见错误与修复)
8. [代码审查检查清单](#8-代码审查检查清单)

---

## 1. 设计系统概览

### 1.1 核心原则

Xiaole 使用 **琉光 Lumen Glass v2** 设计语言，完全取代 v1 微光设计。设计系统基于以下核心元素：

- **色彩**：`Lumen.colors` - 极光画布、身份色、状态色
- **字体**：`LumenType` - 7级字体层级（Hero/Title1/Title2/Body1/Body2/Callout/Caption/Footnote）
- **间距**：`LumenSpace` - 4dp网格系统（X2/X4/X8/X12/X16/X20/X24/X32/X40/X56）
- **圆角**：`LumenRadius` - 5级圆角（Xs/S/M/L/Xl: 8/12/18/26/34dp）
- **阴影**：`LumenZ` - 6级层级（Z0-Z5）

### 1.2 迁移状态

**已废弃**（禁止新代码使用）：
- ❌ `MiuixTheme.colorScheme.*` → 使用 `Lumen.colors.*`
- ❌ `MiuixTheme.textStyles.*` → 使用 `LumenType.*`
- ❌ 硬编码 `dp` 值 → 使用 `LumenSpace.*`
- ❌ `Ui2TypeScale.*` → 使用 `LumenType.*`（仅保留用于向后兼容）

**推荐使用**：
- ✅ `Lumen.colors` - 色彩系统
- ✅ `LumenType` - 字体层级
- ✅ `LumenSpace` - 间距常量
- ✅ `LumenCard` - 统一Card组件
- ✅ `ScaffoldPage` - 二级页面骨架（自动宽屏适配）

---

## 2. LumenCard 使用规范

### 2.1 何时使用

**使用 LumenCard**：
- 需要与 Lumen 设计系统统一的 Card 背景色
- 浅色模式纯白、深色模式 surfaceSolid（比画布更亮）
- 标准圆角 12dp（LumenRadius.S）

**使用原生 Card**：
- 需要自定义颜色或圆角
- 特殊场景（如透明Card）

### 2.2 API 参数

```kotlin
@Composable
fun LumenCard(
    modifier: Modifier = Modifier,
    radius: Dp = LumenRadius.S,        // 默认12dp
    onClick: (() -> Unit)? = null,      // 可选点击事件
    content: @Composable ColumnScope.() -> Unit,
)
```

### 2.3 使用示例

**基础用法**：
```kotlin
LumenCard(
    modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = LumenSpace.X12),
) {
    Text(
        text = "Card Content",
        style = LumenType.Body1,
        color = Lumen.colors.label1,
        modifier = Modifier.padding(LumenSpace.X16),
    )
}
```

**可点击Card**：
```kotlin
LumenCard(
    modifier = Modifier.fillMaxWidth(),
    onClick = { onCardClick() },
) {
    // 内容
}
```

**自定义圆角**：
```kotlin
LumenCard(
    radius = LumenRadius.M,  // 18dp
) {
    // 内容
}
```

---

## 3. LumenType 字体选择指南

### 3.1 字体层级

| 层级 | 字号/行高 | 字重 | 使用场景 |
|------|-----------|------|----------|
| **Hero** | 40sp / 46sp | SemiBold | 超大标题（启动页、空状态） |
| **Title1** | 22sp / 28sp | SemiBold | 页面标题（一级标题） |
| **Title2** | 18sp / 24sp | SemiBold | 二级标题、卡片标题 |
| **Body1** | 16sp / 26sp | Normal | 正文（主要文本内容） |
| **Body2** | 14sp / 22sp | Normal | 次要正文 |
| **Callout** | 15sp / 21sp | Medium | 强调文字、辅助信息 |
| **Caption** | 11sp / 14sp | Normal | 标注、时间戳 |
| **Footnote** | 13sp / 18sp | Normal | 脚注、说明文字 |

### 3.2 使用示例

```kotlin
// 页面标题
Text(
    text = stringResource(R.string.page_title),
    style = LumenType.Title1,
    color = Lumen.colors.label1,
)

// 正文
Text(
    text = content,
    style = LumenType.Body1,
    color = Lumen.colors.label1,
    maxLines = 3,
    overflow = TextOverflow.Ellipsis,
)

// 时间戳
Text(
    text = formatTime(timestamp),
    style = LumenType.Caption,
    color = Lumen.colors.label3,
)
```

### 3.3 常见错误

❌ **错误**：使用 `.copy()` 修改字号
```kotlin
Text(
    text = title,
    style = LumenType.Body1.copy(fontSize = 18.sp),  // ❌ 破坏字体层级
)
```

✅ **正确**：直接使用对应层级
```kotlin
Text(
    text = title,
    style = LumenType.Title2,  // ✅ 18sp
)
```

❌ **错误**：混用 MiuixTheme
```kotlin
Text(
    text = title,
    style = MiuixTheme.textStyles.title1,  // ❌ 已废弃
)
```

✅ **正确**：使用 LumenType
```kotlin
Text(
    text = title,
    style = LumenType.Title1,  // ✅
)
```

---

## 4. LumenSpace 间距规范

### 4.1 4dp 网格系统

所有间距必须是 **4 的倍数**，使用 `LumenSpace` 常量：

| 常量 | 值 | 使用场景 |
|------|-----|----------|
| `X2` | 2dp | 极小间隙（特殊场景） |
| `X4` | 4dp | 最小间隙、图标与文字 |
| `X8` | 8dp | 小间距、列表项内边距 |
| `X12` | 12dp | 卡片边距、页面水平边距 |
| `X16` | 16dp | 卡片内边距、标准间距 |
| `X20` | 20dp | 页面水平边距（Compact） |
| `X24` | 24dp | 分组间隔 |
| `X32` | 32dp | 大间隔、节间距 |
| `X40` | 40dp | 超大间隔、页面边距（Expanded） |
| `X56` | 56dp | 特大间隔 |

### 4.2 使用示例

```kotlin
// 卡片内边距
Column(
    modifier = Modifier.padding(horizontal = LumenSpace.X16, vertical = LumenSpace.X16),
) {
    // 内容
}

// 页面水平边距
LazyColumn(
    contentPadding = PaddingValues(horizontal = LumenSpace.X20),
) {
    // 列表项
}

// 元素间距
Row(
    horizontalArrangement = Arrangement.spacedBy(LumenSpace.X8),
) {
    // 子元素
}
```

### 4.3 常见错误

❌ **错误**：硬编码非4倍数值
```kotlin
Modifier.padding(horizontal = 10.dp)  // ❌ 非4倍数
Modifier.padding(vertical = 6.dp)     // ❌ 非4倍数
```

✅ **正确**：使用标准间距
```kotlin
Modifier.padding(horizontal = LumenSpace.X12)  // ✅ 12dp
Modifier.padding(vertical = LumenSpace.X8)     // ✅ 8dp
```

❌ **错误**：混用硬编码和常量
```kotlin
Modifier.padding(horizontal = LumenSpace.X12, vertical = 10.dp)  // ❌ 混用
```

✅ **正确**：统一使用常量
```kotlin
Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X12)  // ✅
```

---

## 5. Lumen.colors 色彩使用

### 5.1 文本颜色

| 颜色 | 用途 | 对比度 |
|------|------|--------|
| `label1` | 主要文本、标题 | 最高 |
| `label2` | 次要文本、摘要 | 中等 |
| `label3` | 辅助文字、时间戳 | 较低（WCAG AA合规） |

### 5.2 背景颜色

| 颜色 | 用途 |
|------|------|
| `canvas` | 页面背景 |
| `surfaceSolid` | 卡片背景（深色） |
| `fill1` / `fill2` / `fill3` | 填充层级 |

### 5.3 身份色与状态色

| 颜色 | 用途 |
|------|------|
| `identity.solid` | Agent身份色、主要操作 |
| `success` | 成功状态 |
| `warning` | 警告状态 |
| `danger` | 错误、删除操作 |
| `info` | 信息提示 |

### 5.4 使用示例

```kotlin
Text(
    text = title,
    color = Lumen.colors.label1,  // 主要文本
)

Text(
    text = summary,
    color = Lumen.colors.label2,  // 次要文本
)

Box(
    modifier = Modifier.background(Lumen.colors.canvas),  // 页面背景
)
```

---

## 6. 响应式布局最佳实践

### 6.1 窗口尺寸断点

Xiaole 使用三级响应式断点（§13 宽屏规范）：

| WindowSizeClass | 宽度范围 | 布局特征 |
|----------------|----------|----------|
| **Compact** | < 600dp | 单栏，会话面板为抽屉 |
| **Medium** | 600-839dp | 双栏，会话面板常驻320dp |
| **Expanded** | ≥ 840dp | 三栏，会话面板 + 聊天 + 辅助栏360dp |

### 6.2 ScaffoldPage 自动宽屏适配

**推荐**：使用 `ScaffoldPage` 创建二级页面，自动获得宽屏适配：

```kotlin
@Composable
fun MyScreen(onBack: () -> Unit) {
    ScaffoldPage(
        title = stringResource(R.string.my_screen_title),
        onBack = onBack,
    ) {
        // LazyColumn内容
        // ScaffoldPage内部的WidePageContent会自动：
        // 1. Compact模式：标准pageMargin
        // 2. Medium/Expanded模式：内容居中，最大宽度720dp
    }
}
```

### 6.3 自定义响应式布局

如果不使用 `ScaffoldPage`，可手动应用响应式工具：

```kotlin
val sizeClass = rememberWindowSizeClass()

Column(
    modifier = Modifier
        .fillMaxSize()
        .maxContentWidth()  // Expanded模式限制720dp
        .adaptivePagePadding(),  // 响应式水平边距
) {
    // 内容
}
```

### 6.4 响应式工具函数

```kotlin
// 1. 最大内容宽度（Expanded模式限制720dp）
Modifier.maxContentWidth()

// 2. 响应式水平边距
Modifier.adaptivePagePadding()

// 3. 手动获取边距值
val horizontalPadding = adaptiveHorizontalPadding()
// Compact: 20dp, Medium: 32dp, Expanded: 40dp
```

---

## 7. 常见错误与修复

### 7.1 MiuixTheme 残留

❌ **错误**：
```kotlin
Text(
    text = title,
    color = MiuixTheme.colorScheme.onSurface,  // ❌
    style = MiuixTheme.textStyles.body1,       // ❌
)
```

✅ **修复**：
```kotlin
Text(
    text = title,
    color = Lumen.colors.label1,  // ✅
    style = LumenType.Body1,      // ✅
)
```

### 7.2 硬编码间距

❌ **错误**：
```kotlin
Modifier.padding(horizontal = 12.dp, vertical = 8.dp)  // ❌
```

✅ **修复**：
```kotlin
Modifier.padding(horizontal = LumenSpace.X12, vertical = LumenSpace.X8)  // ✅
```

### 7.3 缺少 maxLines 导致布局撑开

❌ **错误**：
```kotlin
Text(
    text = userInputText,  // 可能很长
)
```

✅ **修复**：
```kotlin
Text(
    text = userInputText,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
)
```

### 7.4 Card 颜色不统一

❌ **错误**：
```kotlin
Card(
    // 未指定colors，不同主题下可能不一致
) {
    // 内容
}
```

✅ **修复**：
```kotlin
LumenCard {
    // 内容 - 自动统一背景色
}
```

### 7.5 破坏字体层级

❌ **错误**：
```kotlin
Text(
    text = title,
    style = LumenType.Body1.copy(fontSize = 18.sp),  // ❌ 破坏层级
)
```

✅ **修复**：
```kotlin
Text(
    text = title,
    style = LumenType.Title2,  // ✅ 使用对应层级
)
```

---

## 8. 代码审查检查清单

### 8.1 色彩系统

- [ ] 无 `MiuixTheme.colorScheme` 使用
- [ ] 文本颜色使用 `Lumen.colors.label1/label2/label3`
- [ ] 背景颜色使用 `Lumen.colors.canvas/surfaceSolid/fill*`
- [ ] 状态颜色使用 `Lumen.colors.success/warning/danger/info`

### 8.2 字体系统

- [ ] 无 `MiuixTheme.textStyles` 使用
- [ ] 无 `Ui2TypeScale` 使用（除非向后兼容场景）
- [ ] 文本使用 `LumenType.*` 层级
- [ ] 无 `.copy(fontSize=...)` 破坏字体层级

### 8.3 间距系统

- [ ] 无硬编码 `dp` 值（除圆角、边框、图标尺寸）
- [ ] 使用 `LumenSpace.*` 常量
- [ ] 所有间距是4的倍数

### 8.4 组件使用

- [ ] 二级页面使用 `ScaffoldPage`（自动宽屏适配）
- [ ] Card 使用 `LumenCard` 或显式指定 `colors`
- [ ] 长文本设置 `maxLines` + `overflow`

### 8.5 响应式布局

- [ ] 二级页面使用 `ScaffoldPage`
- [ ] 自定义布局使用 `maxContentWidth()` 或 `WidePageContent`
- [ ] 避免固定宽度（使用 `.fillMaxWidth()` + 响应式限制）

---

## 附录：设计规范参考

- **完整设计规范**：`docs/design-new/XIAOLE_VISUAL_MOTION_SPEC.md`
- **LumenTokens 源码**：`app/src/main/kotlin/ai/xiaole/app/ui/design/LumenTokens.kt`
- **LumenCard 源码**：`app/src/main/kotlin/ai/xiaole/app/ui/design/LumenCard.kt`
- **AdaptiveLayoutUtils 源码**：`app/src/main/kotlin/ai/xiaole/app/ui/design/AdaptiveLayoutUtils.kt`
- **宽屏布局**：`app/src/main/kotlin/ai/xiaole/app/ui/layout/AdaptivePageLayout.kt`

---

**更新日志**

- 2026-12-11：初始版本，覆盖琉光 v2 核心组件使用规范

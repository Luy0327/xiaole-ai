# LumenEmptyState 集成指南

## 快速集成

### 1. 在 AgentChatBody.kt 中集成

找到 `EmptyChatState` 调用处，替换为：

```kotlin
import ai.xiaole.app.ui.design.LumenEmptyState
import ai.xiaole.app.ui.design.OrbSize
import ai.xiaole.app.ui.design.OrbStatus
import ai.xiaole.app.ui.design.OrbState

// 在消息列表为空时显示
if (!hasMessages) {
    LumenEmptyState(
        showSuggestions = showEmptySuggestions && !isKeyboardVisible,
    ) {
        // 建议卡网格（保留原有逻辑）
        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            suggestions.chunked(2).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowItems.forEach { item ->
                        SuggestionCard(
                            item = item,
                            onClick = { onSuggestionClick(item.prompt) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
```

### 2. 或直接在任何页面使用

```kotlin
@Composable
fun MyEmptyScreen() {
    LumenEmptyState(
        showSuggestions = true,
    ) {
        // 自定义内容（建议卡、操作按钮等）
        MyCustomContent()
    }
}
```

---

## 组件 API

### LumenEmptyState

```kotlin
@Composable
fun LumenEmptyState(
    showSuggestions: Boolean = true,  // 是否显示建议区域
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},  // 建议卡插槽
)
```

**层级结构**：
```
Box (fillMaxSize)
├─ InteractiveAuroraCanvas (Z0, 极光背景)
├─ Orb (Z1, L 号光球, 居中偏上)
└─ Column (Z2, 问候语 + 建议卡)
   ├─ Hero 问候语（早上好/中午好/...）
   ├─ Title2 副标题（日程/闹钟）
   └─ content() 建议卡插槽
```

---

## 视觉参数

### Aurora（极光画布）
- **强度**：Light 22% / Dark 38%
- **遮罩**：10% 覆盖（空态模式）
- **动画**：4 色斑 Lissajous 曲线，周期 24s/31s/37s/43s

### Orb（光球）
- **尺寸**：L (128dp)
- **状态**：Idle（呼吸 1.0↔1.035，4.2s 正弦）
- **位置**：居中偏上（bottom padding 120dp）
- **交互**：可拖拽（首页空态彩蛋）

### 文字
- **问候语**：Hero 字体，label1 颜色
- **副标题**：Title2 字体，label2 颜色
- **间距**：问候语与副标题 8dp，副标题与建议卡 32dp

---

## 自定义问候语

默认问候语按时间动态显示，如需自定义：

```kotlin
// 修改 LumenEmptyState.kt 中的 getGreeting() 函数
private fun getGreeting(): String {
    // 自定义逻辑
    return "你好，小乐"
}
```

---

## 自定义副标题

副标题目前为占位文本，集成时替换为实际数据：

```kotlin
// 在 LumenEmptyState.kt 中修改
Text(
    text = buildContextString(
        scheduleCount = 2,  // 从数据源获取
        alarmTime = "明早 8 点",
    ),
    style = LumenType.Title2,
    color = colors.label2,
)

private fun buildContextString(scheduleCount: Int, alarmTime: String?): String {
    val parts = mutableListOf<String>()
    if (scheduleCount > 0) parts.add("今天还有 $scheduleCount 个日程")
    if (alarmTime != null) parts.add("$alarmTime 有闹钟")
    return parts.joinToString("，")
}
```

---

## 角色对话模式适配

如果当前对话是角色对话模式，可以显示角色头像：

```kotlin
LumenEmptyState(
    showSuggestions = !isCharacterConversation,
) {
    if (character != null) {
        // 显示角色头像 + 名字（在 Orb 位置）
        CharacterAvatar(
            name = character.characterName,
            avatarPath = character.avatarPath,
            size = 68.dp,
        )
    } else {
        // 显示建议卡
        SuggestionGrid(...)
    }
}
```

---

## 性能优化

### 动效降级
LumenEmptyState 自动响应系统动效设置：
- **Full**：极光漂移 + Orb 呼吸
- **Reduced**：极光静止 + Orb 呼吸
- **Off**：极光静止 + Orb 静态

### 降低透明度
当用户开启"降低透明度"时：
- Aurora 自动回退到 `surface.raised` 不透明背景
- Orb 玻璃外壳保持半透明（视觉焦点）

### 省电模式
当设备进入省电模式时：
- 动效等级自动降为 Reduced
- 极光漂移停止

---

## 故障排查

### Aurora 不显示
- 检查 `Lumen.identity` 是否正确提供
- 检查 `LumenDesignProvider` 是否在外层
- 检查 `reduceTransparency` 是否为 true（会回退到不透明）

### Orb 不动画
- 检查 `LocalMotionLevel` 是否为 Off
- 检查设备是否开启了"移除动画"
- 检查省电模式是否开启

### 建议卡不显示
- 检查 `showSuggestions` 参数是否为 true
- 检查 `content` 插槽是否传入内容
- 检查键盘是否弹出（部分实现会隐藏建议）

---

**状态**：组件已就绪，可直接集成使用。

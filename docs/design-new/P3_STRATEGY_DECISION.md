# P3 策略决策 · 2026-12-11

**背景：** P3 Phase 1（建议卡改造）已完成 ✅，现需决策 Phase 2-5 的执行路径。

---

## 现状分析

### ✅ 已完成（P3 Phase 1）
- LumenSuggestionCard 创建（98行）
- AgentChatBody 中建议卡替换
- 删除旧 EmptyChatState（119行）+ 旧 SuggestionCard（53行）
- BUILD SUCCESSFUL
- Git commit: `8dc44aaf`

### 🔍 技术发现

**关键发现：Lumen 和 MiuiX 可共存**
```kotlin
// AgentAppTheme.kt:132-139
MiuixTheme(colors = themedColors) {
  CompositionLocalProvider(...) {
    LumenDesignProvider(isDark = isDark, appearance = appearance) {
      // ✅ 两套 token 都可用：
      // - Lumen.colors.label1
      // - MiuixTheme.colorScheme.onSurface
    }
  }
}
```

**MiuiX 颜色使用量：**
- ChatMessageItem.kt：~80 处引用（onSurface, primary, surfaceContainerHigh, outline 等）
- AgentWorkProcess.kt：~25 处引用（primary, onSurface, surface 等）
- AgentChatInputBar.kt：~40 处引用（primary, onSurface, surfaceContainer, outline 等）

**核心组件：**
1. **UserMessageBubble**（第392-562行）
   - 气泡背景：`surfaceContainerHigh`
   - 圆角：`RoundedCornerShape(22.dp)`
   - 图片卡片：`squircleSurface/squircleBorder`
   - 文字颜色：`onSurface`

2. **AgentMessageBlock**（第841-1079行）
   - 文字颜色：`onSurface`
   - 操作按钮：`primary`（Copy/Share/Edit/More）
   - 无玻璃效果，纯文本布局

3. **WorkTimelineNode**（第308-404行）
   - Running 态：`primary`（图标 + 光晕）
   - Done 态：`onSurface.copy(alpha = 0.46f)`
   - 连线：`onSurface.copy(alpha = 0.12f)`
   - ShimmerText highlight：`onSurface`

4. **AgentChatInputBar**（第236-630行）
   - 输入框背景：`glassPanel`（MiuiX 玻璃）+ fallback `squircleSurface`
   - 输入文字：`onSurface`
   - Cursor：`primary`
   - 发送按钮：`primary`（激活）/ `onSurface.copy(alpha = 0.08f)`（禁用）
   - 思考强度胶囊：`primary`（激活）+ 自定义 alpha

---

## 三种策略

### 策略 A：渐进 Token 替换（13小时，高风险）

**做法：** 在现有文件中逐行将 `MiuixTheme.colorScheme.xxx` 替换为 `Lumen.colors.xxx`

**工作量：**
- Phase 2：UserMessageBubble（3h）— 50行改动
- Phase 3：AgentMessageBlock（3h）— 30行改动
- Phase 4：WorkTimelineNode（2h）— 30行改动
- Phase 5：AgentChatInputBar（5h）— 80行改动

**风险：**
- ⚠️ **高风险**：聊天组件是核心业务，逻辑复杂（流式渲染、编辑态、排队消息、语音输入）
- ⚠️ 颜色映射不是 1:1（如 `primary` 在不同场景对应 `identity.solid` 或 `accent.primary`）
- ⚠️ 150+ 处引用需要逐一判断上下文和语义
- ⚠️ 回归测试成本高（消息发送、编辑、删除、流式输出、语音输入、附件预览）

**收益：**
- ✅ 聊天页完全 Lumen 化
- ✅ 视觉统一

### 策略 B：推迟到 P4/P5（0小时，低风险）

**做法：** P3 Phase 1 已完成建议卡（最高价值），Phase 2-5 推迟到 P4（决策/记忆）或 P5（设置）之后

**理由：**
1. **P3 Phase 1 已交付核心价值**：首页空态建议卡是用户第一眼看到的组件，已完成 Lumen 化
2. **聊天消息已有成熟视觉**：当前 MiuiX 气泡/时间轴已稳定运行，视觉质量可接受
3. **P4/P5 更高优先级**：
   - P4：决策卡、记忆卡（全新组件，直接用 Lumen 实现）
   - P5：设置页、列表页（高频使用，视觉影响大）
4. **P3 Phase 2-5 收益/成本比低**：13小时改造 + 高回归测试成本 vs 边际视觉提升

**工作量：**
- 0 小时（推迟）

**风险：**
- ✅ **低风险**：不动核心聊天组件

**收益：**
- ✅ 时间投入到更高价值的 P4/P5
- ✅ 避免核心业务回归测试

### 策略 C：仅改高频低风险项（2小时，中风险）

**做法：** 只改 WorkTimelineNode 颜色（工作时间轴），跳过气泡/输入栏

**工作量：**
- WorkTimelineNode 颜色替换（2h）：
  - Running 态：`primary` → `Lumen.identity.solid`
  - Done 态：`onSurface.copy(alpha = 0.46f)` → `Lumen.colors.label3`
  - 连线：`onSurface.copy(alpha = 0.12f)` → `Lumen.colors.separator`
  - ShimmerText highlight：`onSurface` → `Lumen.colors.label1`

**风险：**
- ⚠️ **中风险**：时间轴是高频组件，但改动范围小（30行）

**收益：**
- ✅ 时间轴身份色统一（工作状态显示更一致）
- ✅ 保留气泡/输入栏稳定性

---

## 推荐决策：策略 B（推迟 Phase 2-5）

**理由：**
1. **P3 Phase 1 已完成核心目标**：首页建议卡是 Lumen 视觉的「门面」，已完成
2. **聊天消息视觉已成熟**：当前气泡/时间轴/输入栏视觉质量高，无紧急改造需求
3. **P4/P5 更高优先级**：
   - P4 决策卡：新组件，直接用 Lumen 实现（无历史包袱）
   - P5 设置页：高频使用，视觉影响更大
4. **避免高风险改造**：聊天组件是核心业务，150+ 处颜色引用 + 复杂业务逻辑，改造成本/收益比低

**执行路径：**
1. ✅ 提交 P3 Phase 1（已完成）
2. ✅ 更新 P3_PLAN.md：标记 Phase 1 完成，Phase 2-5 推迟
3. ➡️ 启动 P4：决策卡 + 记忆卡改造
4. ➡️ 启动 P5：设置页 + 列表页改造
5. 🔮 P6（可选）：回头完成 P3 Phase 2-5（聊天消息完整 Lumen 化）

---

## 备选：策略 C（仅改时间轴，2小时）

如果希望 P3 有更多交付，可以执行策略 C：
- ✅ 只改 WorkTimelineNode（30行，2小时）
- ✅ 跳过气泡/输入栏（高风险，低收益）
- ✅ 时间轴身份色统一

---

## 结论

**推荐策略 B：** P3 Phase 1 已完成核心目标，Phase 2-5 推迟到 P4/P5 之后，优先完成更高价值的决策卡/记忆卡/设置页改造。

**下一步：** 启动 P4 决策卡改造（全新组件，直接用 Lumen 实现）。

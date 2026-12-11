# P3 Phase 5 改造计划 · 输入栏

**文件：** AgentChatInputBar.kt（923行）

**策略：** 分批改造，每批编译验证

---

## 改造清单（21处颜色引用）

### Batch 1：变量定义和导入
1. ✅ 添加 Lumen 导入（第122行后）
2. ✅ 在函数开始处添加 lumenColors 和 lumenIdentity（第174行后）

### Batch 2：编辑提示文字（第323行）
3. 第323行：`onSurfaceVariantSummary` → `lumenColors.label3`

### Batch 3：输入容器背景和边框（第329-340行）
4. 第329行：`isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f` → `isDark = lumenColors.isDark`
5. 第330-333行：inputBg 逻辑（保留 fallback，主逻辑改用 lumenColors）
6. 第335行：`outline.copy(alpha = 0.5f)` → `lumenColors.separator`
7. 第339行：`primary.copy(alpha = 0.38f)` → `lumenIdentity.solid.copy(alpha = 0.38f)`

### Batch 4：占位文字颜色（第408-412行）
8. 第411行：`primary` → `lumenIdentity.solid`
9. 第412行：`onSurfaceVariantSummary` → `lumenColors.label3`

### Batch 5：BasicTextField 文字和 cursor（第439-440行）
10. 第439行：`onSurface` → `lumenColors.label1`
11. 第440行：`primary` → `lumenIdentity.solid`

### Batch 6：取消编辑按钮（第462行）
12. 第462行：`onSurface` → `lumenColors.label1`

### Batch 7：停止按钮（第538/545行）
13. 第538行：`surfaceContainerHigh` → `lumenColors.fill2`
14. 第545行：`onSurface` → `lumenColors.label1`

### Batch 8：发送按钮颜色（第553-558行）
15. 第556行：`onSurface` → `lumenColors.label1`
16. 第557行：`primary` → `lumenIdentity.solid`
17. 第558行：`ink.copy(alpha = ...)` → `lumenColors.fill2`

### Batch 9：发送按钮图标颜色（第618-620行）
18. 第618行：`surface` → 保留（用于 Stop icon 背景）
19. 第619行：`onPrimary` → `lumenColors.label1`

### Batch 10：ThinkingEffortChip（第665-694行）
20. 第670行：`primary` → `lumenIdentity.solid`
21. 第672行：`ink.copy(alpha)` → `lumenColors.label3`
22. 第679行：`primary.copy(alpha)` → `lumenIdentity.soft`
23. 第681行：`ink.copy(alpha)` → `lumenColors.fill1`
24. 第688行：`primary.copy(alpha)` → `lumenIdentity.solid.copy(alpha = ...)`
25. 第690行：`ink.copy(alpha)` → `lumenColors.separator`

---

## 执行顺序

**步骤 1：** 添加导入和变量定义 ✅

**步骤 2：** 编译验证基础设置

**步骤 3-10：** 逐批替换颜色，每批后编译验证

**预计时间：** 每批 20-30 分钟，总计 3-4 小时

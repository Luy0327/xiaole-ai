# 旧组件清理与替换计划

## 旧组件分析

### 可直接替换的旧组件
| 旧组件 | 新组件 | 文件 | 行数 | 状态 |
|--------|--------|------|------|------|
| ChoiceChip | LumenChip | ChoiceChip.kt | 64 | ✅ 可替换 |
| ListEmptyState | LumenEmptyState | ListEmptyState.kt | 79 | ✅ 可替换 |
| DialogActions | LumenDialog 内置 | DialogActions.kt | 72 | ⚠️ 需改造 |
| SettingsTextField | LumenTextField | SettingsTextField.kt | 62 | ✅ 可替换 |

### 需保留的 MiuiX 组件（特有功能）
| 组件 | 原因 | 状态 |
|------|------|------|
| GlassIconButton | MiuiX Glass 材质 + Backdrop | ⏳ 保留或替换为 LumenIconButton |
| GlassDialogButton | MiuiX Dialog 专用 | ⏳ 可替换为 LumenButton |
| TopBarBackButton | MiuiX Glass + Backdrop | ⏳ 可替换为 LumenTopBar |

### 其他旧组件（暂不处理）
- AdaptiveTopAppBar - 页面级组件
- CharacterAvatar - 特殊业务组件
- SecureTextField - 密码输入特殊逻辑
- FormTextFieldState - 状态管理工具

---

## 替换执行计划

### 阶段 1：直接替换（优先）
1. **ChoiceChip → LumenChip**（最简单）
   - 查找所有 `import ai.xiaole.app.ui.components.ChoiceChip`
   - 替换为 `import ai.xiaole.app.ui.design.LumenChip`
   - 修改调用（参数兼容）
   - 删除 `ChoiceChip.kt`

2. **ListEmptyState → LumenEmptyState**
   - 查找所有使用位置
   - 替换导入
   - 修改调用（参数适配）
   - 删除 `ListEmptyState.kt`

### 阶段 2：改造替换（中等）
3. **DialogActions → LumenDialog**
   - DialogActions 是按钮行组件
   - 改为使用 LumenButton 实现
   - 或集成到 LumenDialog 中

4. **SettingsTextField → LumenTextField**
   - 迁移到 TextFieldState 新 API
   - 替换所有使用位置

### 阶段 3：玻璃组件替换（复杂）
5. **GlassIconButton → LumenIconButton**
   - 查找所有使用（TopBarButtons.kt 等）
   - 逐个替换，验证效果

6. **GlassDialogButton → LumenButton**
   - 在 DialogActions 中使用
   - 替换为 LumenButton 变体

---

## 预期成果

### 删除文件（4-6 个）
- ChoiceChip.kt（64 行）
- ListEmptyState.kt（79 行）
- DialogActions.kt（72 行，或改造）
- SettingsTextField.kt（62 行，或改造）

### 修改文件（10-15 个）
- 所有使用旧组件的页面文件
- 导入语句替换
- 调用参数适配

### 代码减少
- 预计删除 200-300 行旧代码
- 统一使用 Lumen 设计系统

---

**下一步**：执行阶段 1 - ChoiceChip 和 ListEmptyState 直接替换

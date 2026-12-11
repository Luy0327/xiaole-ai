# 真机测试快速指南

## 1. 创建 Showcase 路由

**方法 A：修改 AgentAppRoot.kt（推荐）**

在路由分支中添加：

```kotlin
// 在 AgentAppRoot.kt 的 when (currentRoute) 中添加
AppRoute.P2Showcase -> {
    P2ComponentShowcase()
}
```

然后在导航触发位置添加：
```kotlin
// 临时按钮导航到 Showcase
LumenButton("预览 P2 组件") {
    navigateTo(AppRoute.P2Showcase)
}
```

**方法 B：直接在首页渲染（临时测试）**

在 `AgentHomeScreen.kt` 或 `AgentChatBody.kt` 中临时添加：
```kotlin
// 在任意可见区域添加
if (BuildConfig.DEBUG) {
    P2ComponentShowcase()
}
```

---

## 2. 安装测试

```bash
# 打包 debug APK
./gradlew :app:assembleDebug

# 安装
adb install -r app/build/outputs/apk/debug/app-debug.apk

# 或者直接运行
./gradlew :app:installDebug
adb shell am start -n ai.xiaole.app/.MainActivity
```

---

## 3. 测试检查清单（15 项）

### 按钮（3 项）
- [ ] Primary 按压缩放 0.96 + 糖果玻璃
- [ ] Destructive 长按 700ms 液体填满
- [ ] Loading S 号 Orb 旋转

### 开关（2 项）
- [ ] 拖动跟手 + 投掷预测
- [ ] 颜色扩散动画

### 滑块（2 项）
- [ ] 分档磁吸 + 端点橡皮筋
- [ ] 气泡（Enhanced 版）

### 输入（2 项）
- [ ] TextField Rim 点亮
- [ ] 错误抖动 ±4dp ×2

### 容器（3 项）
- [ ] Sheet 拖动停靠
- [ ] Dialog 缩放 1.12→1.0
- [ ] Popup 展开动画

### 其他（3 项）
- [ ] Chip 勾展开
- [ ] Progress 流光效果
- [ ] 所有触感反馈

---

## 4. 截图/录屏

**关键画面**：
1. 首页空态（Aurora + L 号 Orb）
2. Button 7 种变体
3. Switch 拖动动画
4. Slider 拖动 + 气泡
5. TextField 聚焦 Rim
6. Sheet 拖动
7. Progress 流光

**工具**：
- 系统截图：音量下 + 电源键
- 录屏：adb shell screenrecord /sdcard/test.mp4
- 或使用系统录屏功能

---

## 5. 性能检查

```bash
# 查看帧率
adb shell dumpsys gfxinfo ai.xiaole.app

# 检查内存
adb shell dumpsys meminfo ai.xiaole.app
```

**目标**：
- 首屏 < 300ms
- Aurora 30fps
- Orb 60fps
- 所有动画流畅无卡顿

---

## 6. 问题反馈

如发现问题，记录：
1. 组件名称
2. 复现步骤
3. 预期 vs 实际
4. 截图/录屏

---

**预计测试时间**：20-30 分钟

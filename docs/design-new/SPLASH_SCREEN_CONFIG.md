# 系统启动屏配置指南

## Android 12+ SplashScreen API 配置

根据琉光 v2 §10.1 阶段 A 的要求，系统 Splash 需要显示：
- 玻璃透镜从 0.7 → 1.0 缩放（过冲 1.03）
- 光核点燃放大
- 笑弧自左向右画出
- 火花在弧端点亮

### 1. 配置 AndroidManifest.xml

在 `<application>` 标签中添加 Splash 主题：

```xml
<application
    android:theme="@style/Theme.Xiaole.Splash"
    ...>
    
    <activity
        android:name=".ui.MainActivity"
        android:theme="@style/Theme.Xiaole.Splash"
        ...>
    </activity>
</application>
```

### 2. 创建 Splash 主题

在 `app/src/main/res/values/themes.xml` 中：

```xml
<style name="Theme.Xiaole.Splash" parent="Theme.SplashScreen">
    <!-- 启动图标（自适应图标） -->
    <item name="android:windowSplashScreenAnimatedIcon">@drawable/ic_splash_animated</item>
    
    <!-- 图标动画时长（最多 1000ms） -->
    <item name="android:windowSplashScreenAnimationDuration">1000</item>
    
    <!-- 背景色：Light #F3F3F7 / Dark #07070B -->
    <item name="android:windowSplashScreenBackground">@color/splash_background</item>
    
    <!-- 图标背景（可选，透明） -->
    <item name="android:windowSplashScreenIconBackgroundColor">@android:color/transparent</item>
    
    <!-- 退出后的主题 -->
    <item name="postSplashScreenTheme">@style/Theme.Xiaole</item>
</style>
```

### 3. 创建颜色资源

`app/src/main/res/values/colors.xml`：
```xml
<color name="splash_background">#F3F3F7</color>
```

`app/src/main/res/values-night/colors.xml`：
```xml
<color name="splash_background">#07070B</color>
```

### 4. 创建动画图标（AVD）

创建 `app/src/main/res/drawable/ic_splash_animated.xml`：

```xml
<animated-vector
    xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/apk/res-auto">
    
    <aapt:attr name="android:drawable">
        <vector
            android:width="108dp"
            android:height="108dp"
            android:viewportWidth="108"
            android:viewportHeight="108">
            
            <!-- 玻璃透镜 -->
            <group
                android:name="lens"
                android:pivotX="54"
                android:pivotY="54"
                android:scaleX="0.7"
                android:scaleY="0.7"
                android:alpha="0">
                <path
                    android:name="lensRim"
                    android:pathData="M54,54m-30,0a30,30 0,1,1 60,0a30,30 0,1,1 -60,0"
                    android:strokeWidth="1.5"
                    android:strokeColor="#FFFFFF"
                    android:strokeAlpha="0.6"
                    android:fillColor="@android:color/transparent"/>
            </group>
            
            <!-- 光核 -->
            <group android:name="core">
                <path
                    android:name="coreCircle"
                    android:pathData="M54,54m-20,0a20,20 0,1,1 40,0a20,20 0,1,1 -40,0"
                    android:fillColor="#6A55FF"
                    android:alpha="0"/>
            </group>
            
            <!-- 笑弧 -->
            <path
                android:name="smileArc"
                android:pathData="M44,58 Q54,66 64,58"
                android:strokeWidth="2.5"
                android:strokeColor="#3DFFC0"
                android:strokeLineCap="round"
                android:fillColor="@android:color/transparent"
                android:trimPathEnd="0"/>
            
            <!-- 火花 -->
            <group
                android:name="spark"
                android:pivotX="64"
                android:pivotY="58"
                android:alpha="0">
                <path
                    android:pathData="M64,58 L67,55 L64,52 L61,55 Z"
                    android:fillColor="#FFFFFF"/>
            </group>
        </vector>
    </aapt:attr>
    
    <!-- 动画序列 -->
    
    <!-- 1. 玻璃透镜缩放（0-220ms） -->
    <target android:name="lens">
        <aapt:attr name="android:animation">
            <set>
                <objectAnimator
                    android:propertyName="scaleX"
                    android:duration="220"
                    android:valueFrom="0.7"
                    android:valueTo="1.03"
                    android:valueType="floatType"
                    android:interpolator="@android:interpolator/overshoot"/>
                <objectAnimator
                    android:propertyName="scaleY"
                    android:duration="220"
                    android:valueFrom="0.7"
                    android:valueTo="1.03"
                    android:valueType="floatType"
                    android:interpolator="@android:interpolator/overshoot"/>
                <objectAnimator
                    android:propertyName="alpha"
                    android:duration="220"
                    android:valueFrom="0"
                    android:valueTo="1"
                    android:valueType="floatType"/>
            </set>
        </aapt:attr>
    </target>
    
    <!-- 2. 光核点燃（120-420ms） -->
    <target android:name="coreCircle">
        <aapt:attr name="android:animation">
            <objectAnimator
                android:propertyName="alpha"
                android:startOffset="120"
                android:duration="300"
                android:valueFrom="0"
                android:valueTo="1"
                android:valueType="floatType"/>
        </aapt:attr>
    </target>
    
    <!-- 3. 笑弧绘制（380-720ms） -->
    <target android:name="smileArc">
        <aapt:attr name="android:animation">
            <objectAnimator
                android:propertyName="trimPathEnd"
                android:startOffset="380"
                android:duration="340"
                android:valueFrom="0"
                android:valueTo="1"
                android:valueType="floatType"
                android:interpolator="@android:interpolator/decelerate_cubic"/>
        </aapt:attr>
    </target>
    
    <!-- 4. 火花出现（680-860ms） -->
    <target android:name="spark">
        <aapt:attr name="android:animation">
            <objectAnimator
                android:propertyName="alpha"
                android:startOffset="680"
                android:duration="180"
                android:valueFrom="0"
                android:valueTo="1"
                android:valueType="floatType"/>
        </aapt:attr>
    </target>
</animated-vector>
```

### 5. MainActivity 集成

在 `MainActivity.kt` 中：

```kotlin
override fun onCreate(savedInstanceState: Bundle?) {
    // 安装 Splash 保持逻辑（已有）
    installSplashScreen().setKeepOnScreenCondition {
        !viewModel.appearanceReady.value
    }
    
    super.onCreate(savedInstanceState)
    
    setContent {
        val appearanceReady by viewModel.appearanceReady.collectAsState()
        val appearance by viewModel.appearance.collectAsState()
        
        AgentAppTheme(appearance = appearance) {
            if (appearanceReady) {
                // 启动动画 → 主界面
                var startupComplete by remember { mutableStateOf(false) }
                
                if (!startupComplete) {
                    StartupAnimation(
                        identity = Lumen.identity,
                        onComplete = { startupComplete = true }
                    )
                } else {
                    // 主界面内容
                    AgentAppRoot()
                }
            }
        }
    }
}
```

### 6. 依赖

确保 `build.gradle.kts` 有：

```kotlin
dependencies {
    implementation("androidx.core:core-splashscreen:1.0.1")
}
```

---

## 验收检查

- [ ] 冷启动无白屏闪烁
- [ ] 系统 Splash 动画流畅（1000ms 内完成）
- [ ] 过渡到 Compose 启动动画无缝衔接
- [ ] Light/Dark 模式背景色正确
- [ ] 配置失败时有降级方案

---

## 注意事项

1. **AVD 动画限制**：
   - 最多 1000ms（系统限制）
   - 只支持基础属性动画（scale/alpha/rotation）
   - 复杂效果（粒子、模糊）留给 Compose 阶段

2. **性能**：
   - AVD 动画在 GPU 上运行，性能好
   - Compose 启动动画应在 600ms 内完成首帧

3. **测试**：
   - 冷启动：完全杀死 App 后启动
   - 热启动：从最近任务恢复
   - 低端设备：测试 Pixel 4a 级别

---

**状态**：文档完成，待实现 AVD 和集成测试。

package ai.xiaole.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

/**
 * 琉光 v2 §10 启动流程。
 *
 * 冷启动：系统 SplashScreen（AVD）→ 应用内开场（Compose）。
 * 热启动：光核 200ms 淡入 + 极光 300ms 淡入。
 */

/** 启动阶段。 */
internal enum class StartupPhase {
    /** 系统 Splash（Android 12+ AVD）。 */
    SystemSplash,
    /** 应用内开场动画。 */
    AppIntro,
    /** 内容就绪。 */
    Ready,
    /** 初始化失败。 */
    Failed,
}

/**
 * 应用内启动动画（§10.1 阶段 B）。
 *
 * 系统 Splash 退出后：
 * 0–600ms: 极光从光球位置绽开（4 色斑向外扩散）
 * 200–700ms: 透镜外壳淡出，光核缩为 L 号（XL 220dp → L 128dp）
 * 400–900ms: 输入栏生长出来（从笑弧高光线位置）
 * 500–1000ms: 问候语逐字出现，建议卡交错出现
 *
 * @param identity 身份色（用于极光和光球）
 * @param onComplete 动画完成回调
 */
@Composable
internal fun StartupAnimation(
    identity: IdentityPalette,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val orbScale = remember { Animatable(1f) }
    val orbAlpha = remember { Animatable(1f) }
    val auroraExpand = remember { Animatable(0f) }
    val auroraAlpha = remember { Animatable(0f) }
    val level = LocalMotionLevel.current

    LaunchedEffect(Unit) {
        // 阶段 B：极光绽开（0–600ms）
        auroraAlpha.animateTo(1f, tween(200, easing = LinearEasing))
        auroraExpand.animateTo(
            targetValue = 1f,
            animationSpec = tween(600, easing = LinearEasing),
        )

        delay(200)

        // 光核缩小（200–700ms，XL → L = 128/220 ≈ 0.58）
        orbScale.animateTo(
            targetValue = 0.58f,
            animationSpec = LumenMotion.enter(LumenSpring.Smooth, level),
        )

        // 外壳淡出（200–500ms）
        orbAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(300, easing = LinearEasing),
        )

        delay(300)

        // 完成，触发主界面内容显示
        onComplete()
    }

    Box(modifier.fillMaxSize()) {
        // 极光画布（从中心扩散）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = auroraAlpha.value
                    scaleX = 0.5f + auroraExpand.value * 0.5f
                    scaleY = 0.5f + auroraExpand.value * 0.5f
                },
        ) {
            InteractiveAuroraCanvas(
                identity = identity,
                intensity = if (Lumen.colors.isDark) 0.38f else 0.22f,
                overlayAlpha = 0.1f,
            )
        }

        // 中央光球（XL 尺寸，逐渐缩小到 L）
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    scaleX = orbScale.value
                    scaleY = orbScale.value
                    alpha = 1f - orbAlpha.value * 0.5f // 外壳淡出，光核保留
                },
        ) {
            val orbState = remember { OrbState(OrbStatus.Idle) }
            Orb(
                state = orbState,
                identity = identity,
                size = OrbSize.XL,
            )
        }
    }
}

/**
 * 冷启动完整流程（需要与 MainActivity 集成）。
 *
 * @param isReady 应用是否已就绪（配置加载完成）
 * @param identity 身份色
 * @param onComplete 启动完成回调
 */
@Composable
internal fun ColdStartupFlow(
    isReady: Boolean,
    identity: IdentityPalette,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!isReady) {
        // 显示系统 Splash 过渡（Android 12+ AVD 自动处理）
        // 这里不需要绘制，系统会保持 Splash 直到首帧
    } else {
        // 应用内开场
        StartupAnimation(
            identity = identity,
            onComplete = onComplete,
            modifier = modifier,
        )
    }
}


package ai.xiaole.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * 琉光 v2 §7.11 粒子火花。
 *
 * 6–12 颗光点（2–4dp，身份色/状态色）从一点放射，带重力与阻尼，600ms 淡出。
 * 用于：完成任务、记忆写入、导入角色、能力解锁。每屏同时最多 1 次。
 *
 * 反向版本「消散」：内容碎成光点向上飘散，用于删除记忆、熄灭子代理。
 */
@Composable
internal fun Sparks(
    trigger: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    count: Int = 8,
    reverse: Boolean = false,
) {
    var particles by remember { mutableStateOf<List<Particle>>(emptyList()) }
    val level = LocalMotionLevel.current

    LaunchedEffect(trigger) {
        if (!trigger || !LumenMotion.decorative(level)) return@LaunchedEffect

        // 生成粒子
        val random = kotlin.random.Random.Default
        val newParticles = List(count) { i ->
            val angle = (360f / count) * i + random.nextFloat() * 20f - 10f
            val speed = 150f + random.nextFloat() * 100f
            val size = 2f + random.nextFloat() * 2f
            Particle(
                position = Animatable(Offset.Zero, Offset.VectorConverter),
                velocity = Offset(
                    x = cos(Math.toRadians(angle.toDouble())).toFloat() * speed * (if (reverse) -1f else 1f),
                    y = sin(Math.toRadians(angle.toDouble())).toFloat() * speed * (if (reverse) -1f else 1f),
                ),
                size = size,
                alpha = Animatable(1f),
            )
        }
        particles = newParticles

        // 动画：600ms 物理运动 + 淡出
        val jobs = newParticles.map { particle ->
            launch {
                val gravity = if (reverse) -400f else 400f // 重力加速度 dp/s²
                val damping = 0.98f
                var vx = particle.velocity.x
                var vy = particle.velocity.y
                val startTime = System.currentTimeMillis()

                while (particle.alpha.value > 0f) {
                    val elapsed = (System.currentTimeMillis() - startTime) / 1000f
                    if (elapsed > 0.6f) break

                    // 物理更新
                    vy += gravity * 0.016f
                    vx *= damping
                    vy *= damping

                    val current = particle.position.value
                    particle.position.snapTo(Offset(
                        x = current.x + vx * 0.016f,
                        y = current.y + vy * 0.016f,
                    ))

                    delay(16)
                }

                particle.alpha.animateTo(0f, LumenMotion.duration(LumenDuration.Fast, level))
            }
        }

        jobs.forEach { it.join() }
        particles = emptyList()
    }

    if (particles.isNotEmpty()) {
        Canvas(modifier.size(200.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            particles.forEach { particle ->
                val pos = center + particle.position.value
                drawCircle(
                    color = color.copy(alpha = particle.alpha.value),
                    radius = particle.size,
                    center = pos,
                )
            }
        }
    }
}

private data class Particle(
    val position: Animatable<Offset, *>,
    val velocity: Offset,
    val size: Float,
    val alpha: Animatable<Float, *>,
)

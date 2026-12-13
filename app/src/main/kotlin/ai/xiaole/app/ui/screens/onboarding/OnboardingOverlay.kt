package ai.xiaole.app.ui.screens.onboarding

import ai.xiaole.app.R
import ai.xiaole.app.ui.design.LocalMotionLevel
import ai.xiaole.app.ui.design.MotionLevel
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ai.xiaole.app.ui.design.Lumen
import ai.xiaole.app.ui.design.LumenType
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

/** 首启引导状态：只记“已完成”，设置页可请求重看。 */
internal object OnboardingPrefs {
    private const val PREFS = "xiaole_onboarding"
    private const val KEY_COMPLETED = "completed_v1"
    private val replay = MutableStateFlow(false)
    val replayRequested: StateFlow<Boolean> = replay.asStateFlow()

    fun isCompleted(context: Context): Boolean = prefs(context).getBoolean(KEY_COMPLETED, false)

    fun markCompleted(context: Context) {
        prefs(context).edit().putBoolean(KEY_COMPLETED, true).apply()
        replay.value = false
    }

    fun requestReplay() {
        replay.value = true
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

private const val STEP_COUNT = 3

/** 三步引导：能力介绍 → 模型配置（可跳过）→ 权限体检（只列不强求）。全程可跳过。 */
@Composable
internal fun OnboardingOverlay(
    onConfigureModel: () -> Unit,
    onOpenPermissions: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    BackHandler { if (step > 0) step -= 1 else onFinish() }
    val motion = LocalMotionLevel.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Lumen.colors.canvas)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        TextButton(
            text = stringResource(R.string.onboarding_skip),
            onClick = onFinish,
            modifier = Modifier.align(Alignment.End),
        )
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                if (motion == MotionLevel.Off) {
                    fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                } else {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally { it * dir / 4 } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it * dir / 4 } + fadeOut())
                }
            },
            modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp),
            label = "onboarding",
        ) { page ->
            when (page) {
                0 -> OnboardingPage(
                    index = 0,
                    title = stringResource(R.string.onboarding_intro_title),
                    primaryText = stringResource(R.string.onboarding_next),
                    onPrimary = { step = 1 },
                ) {
                    FeatureCard(R.string.onboarding_intro_screen_title, R.string.onboarding_intro_screen_summary)
                    FeatureCard(R.string.onboarding_intro_act_title, R.string.onboarding_intro_act_summary)
                    FeatureCard(R.string.onboarding_intro_memory_title, R.string.onboarding_intro_memory_summary)
                }
                1 -> OnboardingPage(
                    index = 1,
                    title = stringResource(R.string.onboarding_model_title),
                    primaryText = stringResource(R.string.onboarding_model_action),
                    onPrimary = onConfigureModel,
                    secondaryText = stringResource(R.string.onboarding_later),
                    onSecondary = { step = 2 },
                ) {
                    BodyText(R.string.onboarding_model_body)
                }
                else -> OnboardingPage(
                    index = 2,
                    title = stringResource(R.string.onboarding_permission_title),
                    primaryText = stringResource(R.string.onboarding_permission_action),
                    onPrimary = onOpenPermissions,
                    secondaryText = stringResource(R.string.onboarding_enter_home),
                    onSecondary = onFinish,
                ) {
                    BodyText(R.string.onboarding_permission_body)
                }
            }
        }
    }
}

@Composable
private fun OnboardingPage(
    index: Int,
    title: String,
    primaryText: String,
    onPrimary: () -> Unit,
    secondaryText: String? = null,
    onSecondary: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.onboarding_step, index + 1, STEP_COUNT),
            fontSize = 13.sp,
            color = Lumen.colors.label2,
        )
        Text(
            text = title,
            fontSize = 26.sp,
            fontWeight = FontWeight.SemiBold,
            color = Lumen.colors.label1,
        )
        Spacer(modifier = Modifier.padding(top = 4.dp))
        content()
        Spacer(modifier = Modifier.padding(top = 12.dp))
        TextButton(
            text = primaryText,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.textButtonColorsPrimary(),
            onClick = onPrimary,
        )
        if (secondaryText != null) {
            TextButton(text = secondaryText, modifier = Modifier.fillMaxWidth(), onClick = onSecondary)
        }
    }
}

@Composable
private fun FeatureCard(titleRes: Int, summaryRes: Int) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(titleRes),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = Lumen.colors.label1,
            )
            Text(
                text = stringResource(summaryRes),
                fontSize = 14.sp,
                color = Lumen.colors.label2,
            )
        }
    }
}

@Composable
private fun BodyText(res: Int) {
    Text(text = stringResource(res), fontSize = 15.sp, color = Lumen.colors.label2)
}

package ai.xiaole.app.ui.screens.onboarding

import android.app.Application
import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class OnboardingPrefsTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("xiaole_onboarding", Context.MODE_PRIVATE).edit().clear().commit()
        // OnboardingPrefs 是进程级单例，markCompleted 会顺带把重看请求复位。
        OnboardingPrefs.markCompleted(context)
        context.getSharedPreferences("xiaole_onboarding", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun freshInstallIsNotCompleted() {
        assertFalse(OnboardingPrefs.isCompleted(context))
        assertFalse(OnboardingPrefs.replayRequested.value)
    }

    @Test
    fun markCompletedPersistsAcrossReads() {
        OnboardingPrefs.markCompleted(context)
        assertTrue(OnboardingPrefs.isCompleted(context))
        assertTrue(
            context.getSharedPreferences("xiaole_onboarding", Context.MODE_PRIVATE)
                .getBoolean("completed_v1", false),
        )
    }

    @Test
    fun requestReplayRaisesFlagWithoutClearingCompletion() {
        OnboardingPrefs.markCompleted(context)
        OnboardingPrefs.requestReplay()
        assertTrue(OnboardingPrefs.replayRequested.value)
        assertTrue(OnboardingPrefs.isCompleted(context))
    }

    @Test
    fun finishingReplayResetsReplayFlag() {
        OnboardingPrefs.requestReplay()
        OnboardingPrefs.markCompleted(context)
        assertFalse(OnboardingPrefs.replayRequested.value)
        assertTrue(OnboardingPrefs.isCompleted(context))
    }

    @Test
    fun replayCanBeRequestedAgainAfterFinishing() {
        OnboardingPrefs.requestReplay()
        OnboardingPrefs.markCompleted(context)
        OnboardingPrefs.requestReplay()
        assertTrue(OnboardingPrefs.replayRequested.value)
    }
}

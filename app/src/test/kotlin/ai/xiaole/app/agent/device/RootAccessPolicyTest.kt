package ai.xiaole.app.agent.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootAccessPolicyTest {
    @Test fun firstDetectionRequestsAndExistingAuthorizationIsRechecked() {
        assertTrue(shouldRequestRoot(explicit = false, attempted = false, wasGranted = false))
        assertTrue(shouldRequestRoot(explicit = false, attempted = true, wasGranted = true))
    }

    @Test fun knownManagerMayProbeWithoutPathSuButUnknownBackendDoesNotPrompt() {
        assertTrue(shouldProbeRoot(explicit = false, suPresent = false, backend = RootBackend.BAKASU, wasGranted = false))
        assertTrue(shouldProbeRoot(explicit = false, suPresent = false, backend = RootBackend.KERNELSU, wasGranted = false))
        assertFalse(shouldProbeRoot(explicit = false, suPresent = false, backend = RootBackend.UNKNOWN, wasGranted = false))
        assertTrue(shouldProbeRoot(explicit = true, suPresent = false, backend = RootBackend.UNKNOWN, wasGranted = false))
    }

    @Test fun managerSuPathIsProbedWhenSuMissingFromPath() {
        // 管理器已知但 su 不在 PATH：按管理器已知路径探测（BakaSU/KernelSU 形态）
        val baka = rootSuCandidates(RootBackend.BAKASU, pathSuPresent = false)
        assertEquals("/data/adb/ksu/bin/su", baka.first())
        assertEquals("/data/adb/ksu/bin/su", rootSuCandidates(RootBackend.KERNELSU, pathSuPresent = false).first())
        // APatch 同理
        assertEquals("/data/adb/ap/bin/su", rootSuCandidates(RootBackend.APATCH, pathSuPresent = false).first())
        // 通用回退对所有后端保留（覆盖 Magisk 布局）
        for (backend in listOf(RootBackend.MAGISK, RootBackend.UNKNOWN, RootBackend.BAKASU)) {
            val list = rootSuCandidates(backend, pathSuPresent = false)
            listOf("/system/bin/su", "/system/xbin/su", "/sbin/su").forEach { assertTrue(list.contains(it)) }
        }
        // PATH su 存在时永远第一个尝试
        assertEquals("su", rootSuCandidates(RootBackend.BAKASU, pathSuPresent = true).first())
    }

    @Test fun denialStaysQuietUntilUserRequestsAgain() {
        assertFalse(shouldRequestRoot(explicit = false, attempted = true, wasGranted = false))
        assertTrue(shouldRequestRoot(explicit = true, attempted = true, wasGranted = false))
    }

    @Test fun availabilityDoesNotGrantRootWhileWaiting() {
        assertFalse(RootAccessState(suPresent = true, isChecking = true).isGranted)
        assertFalse(RootAccessState(RootAccessStatus.TIMED_OUT, suPresent = true).isGranted)
        assertTrue(RootAccessState(RootAccessStatus.GRANTED, suPresent = true).isGranted)
    }

    @Test fun transientFailurePreservesPreviousAuthorizationWhileExplicitDenialClearsIt() {
        val unavailable = BoundedRootCommandExecutor.Result.failed("ROOT_UNAVAILABLE")
        val timedOut = BoundedRootCommandExecutor.Result(
            exitCode = -2,
            stdout = "",
            stderr = "",
            timedOut = true,
            truncated = false,
        )
        val denied = BoundedRootCommandExecutor.Result(
            exitCode = 1,
            stdout = "",
            stderr = "Permission denied",
            timedOut = false,
            truncated = false,
        )
        val granted = BoundedRootCommandExecutor.Result(
            exitCode = 0,
            stdout = "0\n",
            stderr = "",
            timedOut = false,
            truncated = false,
        )

        assertEquals(RootAccessStatus.UNAVAILABLE to true, classifyRootProbeOutcome(wasGranted = true, unavailable))
        assertEquals(RootAccessStatus.TIMED_OUT to true, classifyRootProbeOutcome(wasGranted = true, timedOut))
        assertEquals(RootAccessStatus.DENIED to false, classifyRootProbeOutcome(wasGranted = true, denied))
        assertEquals(RootAccessStatus.GRANTED to true, classifyRootProbeOutcome(wasGranted = false, granted))
    }

    @Test fun autoRetryRunsOnlyForPreviouslyGrantedNonDeniedStatesAfterCooldown() {
        assertTrue(shouldAutoRetryOnUse(RootAccessStatus.UNAVAILABLE, wasGranted = true, elapsedSinceLastRetryMs = 5_000L))
        assertTrue(shouldAutoRetryOnUse(RootAccessStatus.TIMED_OUT, wasGranted = true, elapsedSinceLastRetryMs = 6_000L))
        assertTrue(shouldAutoRetryOnUse(RootAccessStatus.UNKNOWN, wasGranted = true, elapsedSinceLastRetryMs = 5_000L))
        assertFalse(shouldAutoRetryOnUse(RootAccessStatus.UNAVAILABLE, wasGranted = true, elapsedSinceLastRetryMs = 4_999L))
        assertFalse(shouldAutoRetryOnUse(RootAccessStatus.DENIED, wasGranted = true, elapsedSinceLastRetryMs = 10_000L))
        assertFalse(shouldAutoRetryOnUse(RootAccessStatus.GRANTED, wasGranted = true, elapsedSinceLastRetryMs = 10_000L))
        assertFalse(shouldAutoRetryOnUse(RootAccessStatus.UNAVAILABLE, wasGranted = false, elapsedSinceLastRetryMs = 10_000L))
    }
}

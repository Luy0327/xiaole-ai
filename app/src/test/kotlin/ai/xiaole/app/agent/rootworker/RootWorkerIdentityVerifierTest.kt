package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RootWorkerIdentityVerifierTest {

    private val anchors = mapOf(
        (10123 to "ai.xiaole.app") to setOf("AA"),
    )

    private fun identity(
        signerSet: Set<String> = setOf("AA"),
        lineageContinuous: Boolean = true,
    ) = ResolvedPeerIdentity(
        androidUserId = 0,
        packageName = "ai.xiaole.app",
        signerSha256Set = signerSet,
        lineageContinuous = lineageContinuous,
    )

    @Test fun matchingIdentityIsAccepted() {
        val result = RootWorkerIdentityVerifier.verify(
            expectedUid = 10123,
            expectedAndroidUserId = 0,
            anchors = anchors,
            peerUid = 10123,
            peerAndroidUserId = 0,
            resolved = listOf(identity()),
        )
        assertEquals(RootWorkerIdentityResult.Accepted, result)
    }

    @Test fun uidUserAndSignatureMismatchesAreRejectedWithStableCodes() {
        val uidResult = RootWorkerIdentityVerifier.verify(
            expectedUid = 10123, expectedAndroidUserId = 0, anchors = anchors,
            peerUid = 99999, peerAndroidUserId = 0, resolved = listOf(identity()),
        )
        assertEquals(
            RootWorkerReasonCodes.CALLER_UID_MISMATCH,
            (uidResult as RootWorkerIdentityResult.Rejected).reasonCode,
        )
        val userResult = RootWorkerIdentityVerifier.verify(
            expectedUid = 10123, expectedAndroidUserId = 0, anchors = anchors,
            peerUid = 10123, peerAndroidUserId = 10, resolved = listOf(identity()),
        )
        assertEquals(
            RootWorkerReasonCodes.CALLER_USER_MISMATCH,
            (userResult as RootWorkerIdentityResult.Rejected).reasonCode,
        )
        val signerResult = RootWorkerIdentityVerifier.verify(
            expectedUid = 10123, expectedAndroidUserId = 0, anchors = anchors,
            peerUid = 10123, peerAndroidUserId = 0,
            resolved = listOf(identity(signerSet = setOf("BB"), lineageContinuous = false)),
        )
        assertEquals(
            RootWorkerReasonCodes.CALLER_SIGNATURE_MISMATCH,
            (signerResult as RootWorkerIdentityResult.Rejected).reasonCode,
        )
    }

    @Test fun signerRotationAcceptedOnlyWithLineageContinuity() {
        // 轮换：新钥集 + lineage 连续 ⇒ 接受
        val rotated = RootWorkerIdentityVerifier.verify(
            expectedUid = 10123, expectedAndroidUserId = 0, anchors = anchors,
            peerUid = 10123, peerAndroidUserId = 0,
            resolved = listOf(identity(signerSet = setOf("BB"), lineageContinuous = true)),
        )
        assertEquals(RootWorkerIdentityResult.Accepted, rotated)
        // 离场钥/无 lineage ⇒ 拒绝
        val departed = RootWorkerIdentityVerifier.verify(
            expectedUid = 10123, expectedAndroidUserId = 0, anchors = anchors,
            peerUid = 10123, peerAndroidUserId = 0,
            resolved = listOf(identity(signerSet = setOf("BB"), lineageContinuous = false)),
        )
        assertTrue(departed is RootWorkerIdentityResult.Rejected)
    }

    @Test fun resolverBasedAnchorPinsPerUidPackageAndRefreshRequiresLineage() {
        val resolver = RootWorkerSignerResolver { uid ->
            listOf(ResolvedPeerIdentity(0, "ai.xiaole.app", setOf("AA"), lineageContinuous = true))
                .filter { uid == 10123 }
        }
        val anchorStore = RootWorkerSignerAnchor(resolver)
        // 首次接触：钉扎
        assertEquals(RootWorkerIdentityResult.Accepted, anchorStore.refreshAnchor(10123, "ai.xiaole.app"))
        assertEquals(setOf("AA"), anchorStore.anchor(10123, "ai.xiaole.app"))
        // 校验路径：uid/user 均由内核派生传入
        assertEquals(
            RootWorkerIdentityResult.Accepted,
            anchorStore.verify(expectedUid = 10123, expectedAndroidUserId = 0, peerUid = 10123, peerAndroidUserId = 0),
        )
        val rejected = anchorStore.verify(
            expectedUid = 10123, expectedAndroidUserId = 0, peerUid = 4242, peerAndroidUserId = 0,
        )
        assertEquals(
            RootWorkerReasonCodes.CALLER_UID_MISMATCH,
            (rejected as RootWorkerIdentityResult.Rejected).reasonCode,
        )
    }

    @Test fun emptyResolutionIsSignatureRejection() {
        val result = RootWorkerIdentityVerifier.verify(
            expectedUid = 10123, expectedAndroidUserId = 0, anchors = anchors,
            peerUid = 10123, peerAndroidUserId = 0, resolved = emptyList(),
        )
        assertEquals(
            RootWorkerReasonCodes.CALLER_SIGNATURE_MISMATCH,
            (result as RootWorkerIdentityResult.Rejected).reasonCode,
        )
    }
}

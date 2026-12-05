package ai.xiaole.app.agent.rootworker

import org.junit.Assert.assertEquals
import org.junit.Test

class RootWorkerIdentityVerifierTest {
    @Test
    fun acceptsOnlyExpectedAppUidUserAndSigner() {
        val trusted = RootWorkerTrustedIdentity(
            appUid = 10_123,
            androidUserId = 0,
            signingCertificateSha256 = setOf("aabbcc"),
        )
        val peer = RootWorkerPeerIdentity(
            uid = 10_123,
            androidUserId = 0,
            signingCertificateSha256 = setOf("aabbcc"),
        )

        assertEquals(RootWorkerIdentityResult.Accepted, RootWorkerIdentityVerifier.verify(trusted, peer))
        assertEquals(
            RootWorkerIdentityResult.Rejected("ROOT_WORKER_CALLER_UID_MISMATCH"),
            RootWorkerIdentityVerifier.verify(trusted, peer.copy(uid = 20_123)),
        )
        assertEquals(
            RootWorkerIdentityResult.Rejected("ROOT_WORKER_CALLER_USER_MISMATCH"),
            RootWorkerIdentityVerifier.verify(trusted, peer.copy(androidUserId = 10)),
        )
        assertEquals(
            RootWorkerIdentityResult.Rejected("ROOT_WORKER_CALLER_SIGNATURE_MISMATCH"),
            RootWorkerIdentityVerifier.verify(trusted, peer.copy(signingCertificateSha256 = setOf("deadbeef"))),
        )
    }
}

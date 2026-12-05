package ai.xiaole.app.agent.rootworker

internal data class RootWorkerTrustedIdentity(
    val appUid: Int,
    val androidUserId: Int,
    val signingCertificateSha256: Set<String>,
)

internal data class RootWorkerPeerIdentity(
    val uid: Int,
    val androidUserId: Int,
    val signingCertificateSha256: Set<String>,
)

internal sealed interface RootWorkerIdentityResult {
    data object Accepted : RootWorkerIdentityResult
    data class Rejected(val reasonCode: String) : RootWorkerIdentityResult
}

internal object RootWorkerIdentityVerifier {
    fun verify(
        trusted: RootWorkerTrustedIdentity,
        peer: RootWorkerPeerIdentity,
    ): RootWorkerIdentityResult = when {
        peer.uid != trusted.appUid ->
            RootWorkerIdentityResult.Rejected("ROOT_WORKER_CALLER_UID_MISMATCH")
        peer.androidUserId != trusted.androidUserId ->
            RootWorkerIdentityResult.Rejected("ROOT_WORKER_CALLER_USER_MISMATCH")
        trusted.signingCertificateSha256.isEmpty() ||
            trusted.signingCertificateSha256.intersect(peer.signingCertificateSha256).isEmpty() ->
            RootWorkerIdentityResult.Rejected("ROOT_WORKER_CALLER_SIGNATURE_MISMATCH")
        else -> RootWorkerIdentityResult.Accepted
    }
}

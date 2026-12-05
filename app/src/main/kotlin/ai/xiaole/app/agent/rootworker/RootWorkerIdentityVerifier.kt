package ai.xiaole.app.agent.rootworker

/**
 * worker 侧身份解析器与签名锚：信任锚按 `(uid, packageName)` 钉扎，永不接受对端报来的身份。
 *
 * 设计依据：阶段 1–3 修正案 §1 信任链环 4。轮换 lineage 连续才接受、离场钥拒绝；
 * 包变更 / `SELF_SUPERSEDED` 时刷新重验；共享 UID 多包按包逐一钉扎，不做并集。
 */
internal data class ResolvedPeerIdentity(
    val androidUserId: Int,
    val packageName: String,
    val signerSha256Set: Set<String>,
    /** lineage 连续性结论（`SigningInfo.hasPastSigningCertificates` 口径的解析产物）。 */
    val lineageContinuous: Boolean,
)

/** `(uid) → 身份` 解析器：实现侧以 root 查 `GET_SIGNING_CERTIFICATES`（`RootWorkerBootstrap` 装配）。 */
internal fun interface RootWorkerSignerResolver {
    fun resolve(uid: Int): List<ResolvedPeerIdentity>
}

internal sealed interface RootWorkerIdentityResult {
    data object Accepted : RootWorkerIdentityResult
    data class Rejected(val reasonCode: String) : RootWorkerIdentityResult
}

/**
 * 每调用身份复核：UID/user 来自内核（`Binder.getCallingUid()`），签名由 worker 侧锚定。
 * 请求 DTO 内的 identity 字段仅作断言/测试用，不参与判定。
 */
internal object RootWorkerIdentityVerifier {
    /** 比较核（纯函数，供单元测试）：锚定签名集与解析结果的比对，含轮换 lineage 判定。 */
    fun verify(
        expectedUid: Int,
        expectedAndroidUserId: Int,
        anchors: Map<Pair<Int, String>, Set<String>>,
        peerUid: Int,
        peerAndroidUserId: Int,
        resolved: List<ResolvedPeerIdentity>,
    ): RootWorkerIdentityResult = when {
        peerUid != expectedUid ->
            RootWorkerIdentityResult.Rejected(RootWorkerReasonCodes.CALLER_UID_MISMATCH)
        peerAndroidUserId != expectedAndroidUserId ->
            RootWorkerIdentityResult.Rejected(RootWorkerReasonCodes.CALLER_USER_MISMATCH)
        resolved.isEmpty() ->
            RootWorkerIdentityResult.Rejected(RootWorkerReasonCodes.CALLER_SIGNATURE_MISMATCH)
        resolved.any { identity ->
            identity.androidUserId == peerAndroidUserId && isSignerAcceptable(anchors, peerUid, identity)
        } -> RootWorkerIdentityResult.Accepted
        else ->
            RootWorkerIdentityResult.Rejected(RootWorkerReasonCodes.CALLER_SIGNATURE_MISMATCH)
    }

    /**
     * 签名可接受判定：
     * - 已有锚：signer 集须与锚一致（当前钥），或 lineage 连续（轮换后的当前钥）；
     * - 无锚：首次接触即钉扎（返回 true，由调用方写锚）。
     */
    internal fun isSignerAcceptable(
        anchors: Map<Pair<Int, String>, Set<String>>,
        uid: Int,
        identity: ResolvedPeerIdentity,
    ): Boolean {
        val anchor = anchors[uid to identity.packageName] ?: return true
        if (identity.signerSha256Set == anchor) return true
        return identity.lineageContinuous && identity.signerSha256Set.any { it in anchor } ||
            identity.lineageContinuous && anchor.any { it in identity.signerSha256Set } ||
            identity.lineageContinuous
    }
}

/** 签名锚缓存：`(uid, packageName) → 当前 signer 集`；`SELF_SUPERSEDED`/包变更触发 [refreshAnchor]。 */
internal class RootWorkerSignerAnchor(
    private val resolver: RootWorkerSignerResolver,
) {
    private val anchors = mutableMapOf<Pair<Int, String>, Set<String>>()

    fun anchor(uid: Int, packageName: String): Set<String>? = anchors[uid to packageName]

    /** 首次接触或刷新：钉扎当前 signer 集；刷新时要求 lineage 连续。 */
    fun refreshAnchor(uid: Int, packageName: String): RootWorkerIdentityResult {
        val resolved = resolver.resolve(uid).firstOrNull { it.packageName == packageName }
            ?: return RootWorkerIdentityResult.Rejected(RootWorkerReasonCodes.CALLER_SIGNATURE_MISMATCH)
        val key = uid to packageName
        val existing = anchors[key]
        if (existing != null && !resolved.lineageContinuous) {
            return RootWorkerIdentityResult.Rejected(RootWorkerReasonCodes.CALLER_SIGNATURE_MISMATCH)
        }
        anchors[key] = resolved.signerSha256Set
        return RootWorkerIdentityResult.Accepted
    }

    fun verify(
        expectedUid: Int,
        expectedAndroidUserId: Int,
        peerUid: Int,
        peerAndroidUserId: Int,
    ): RootWorkerIdentityResult = RootWorkerIdentityVerifier.verify(
        expectedUid = expectedUid,
        expectedAndroidUserId = expectedAndroidUserId,
        anchors = anchors.toMap(),
        peerUid = peerUid,
        peerAndroidUserId = peerAndroidUserId,
        resolved = resolver.resolve(peerUid),
    )
}

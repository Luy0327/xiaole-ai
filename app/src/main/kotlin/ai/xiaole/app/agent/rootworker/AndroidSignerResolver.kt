package ai.xiaole.app.agent.rootworker

import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import java.security.MessageDigest

/**
 * PackageManager 版签名解析器（信任链环 4 的实现侧）：按 uid 解析 `(user, signer 集, lineage)`。
 *
 * 由 [RootWorkerBootstrap] 装配给 [RootWorkerSignerAnchor]；永不接受对端报来的身份。
 */
internal class AndroidSignerResolver(
    private val packageManager: PackageManager,
) : RootWorkerSignerResolver {

    override fun resolve(uid: Int): List<ResolvedPeerIdentity> {
        val packages = runCatching { packageManager.getPackagesForUid(uid) }.getOrNull() ?: return emptyList()
        return packages.mapNotNull { packageName ->
            val signingInfo = runCatching {
                if (android.os.Build.VERSION.SDK_INT >= 28) {
                    packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                        .signingInfo
                } else {
                    null
                }
            }.getOrNull() ?: return@mapNotNull null
            ResolvedPeerIdentity(
                androidUserId = uid / 100000,
                packageName = packageName,
                signerSha256Set = signerSha256Set(signingInfo),
                lineageContinuous = runCatching { signingInfo.hasPastSigningCertificates() }.getOrDefault(false),
            )
        }
    }

    private fun signerSha256Set(signingInfo: SigningInfo): Set<String> {
        val signatures: Array<Signature> = runCatching {
            if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners else signingInfo.signingCertificateHistory
        }.getOrNull() ?: return emptySet()
        return signatures.map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
                .joinToString("") { byte -> "%02x".format(byte) }
        }.toSet()
    }
}

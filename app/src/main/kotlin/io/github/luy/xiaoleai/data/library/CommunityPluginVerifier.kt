package io.github.luy.xiaoleai.data.library

import android.content.Context
import android.content.pm.PackageManager
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.core.AppStrings
import java.io.File
import java.security.MessageDigest

/**
 * 社区插件 APK 与目录记录的一致性校验。
 *
 * 只读取安装包元数据，不加载插件代码；签名摘要取 APK 当前签名证书的 SHA-256。
 */
internal object CommunityPluginVerifier {
    fun verify(context: Context, item: CommunityItemManifest, apk: File) {
        require(item.itemKind == CommunityItemKind.Plugin) { "社区条目不是插件" }
        val expectedPackage = item.packageName?.takeIf { it.isNotBlank() }
            ?: throw failure(R.string.community_center_plugin_unreadable, "目录没有声明插件包名")
        val expectedVersion = item.apkVersionCode?.takeIf { it > 0L }
            ?: throw failure(R.string.community_center_plugin_unreadable, "目录没有声明插件版本码")
        val expectedCertificate = item.signingCertificateSha256?.lowercase()
            ?.takeIf { it.matches(Regex("^[0-9a-f]{64}$")) }
            ?: throw failure(R.string.community_center_plugin_signature_mismatch, "目录没有声明有效的签名摘要")

        val info = context.packageManager.getPackageArchiveInfo(
            apk.absolutePath,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
        ) ?: throw failure(R.string.community_center_plugin_unreadable, "无法读取 APK 信息")

        if (info.packageName != expectedPackage) {
            throw failure(
                R.string.community_center_plugin_package_mismatch,
                "APK 包名 %1\$s 与目录记录 %2\$s 不一致",
                info.packageName.orEmpty(),
                expectedPackage,
            )
        }
        if (info.longVersionCode != expectedVersion) {
            throw failure(
                R.string.community_center_plugin_version_mismatch,
                "APK 版本码 %1\$d 与目录记录 %2\$d 不一致",
                info.longVersionCode,
                expectedVersion,
            )
        }
        val certificates = info.signingInfo?.apkContentsSigners.orEmpty()
        val matches = certificates.any { signature ->
            MessageDigest.getInstance("SHA-256")
                .digest(signature.toByteArray())
                .joinToString("") { byte -> "%02x".format(byte) } == expectedCertificate
        }
        if (!matches) {
            throw failure(R.string.community_center_plugin_signature_mismatch, "APK 签名摘要与目录记录不一致")
        }
    }

    private fun failure(resId: Int, fallback: String, vararg args: Any): IllegalArgumentException =
        IllegalArgumentException(AppStrings.get(resId, fallback, *args))
}

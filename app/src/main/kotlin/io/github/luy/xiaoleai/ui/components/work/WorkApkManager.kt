package io.github.luy.xiaoleai.ui.components.work

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import io.github.luy.xiaoleai.data.model.WorkAsset
import java.io.File
import java.security.MessageDigest

internal data class WorkApkInspection(
    val apk: File,
    val packageName: String,
    val label: String,
    val versionName: String?,
    val installed: Boolean,
    val updateAvailable: Boolean,
    val launchable: Boolean,
)

internal object WorkApkManager {
    fun isApkAsset(asset: WorkAsset): Boolean =
        asset.mimeType.equals("application/vnd.android.package-archive", ignoreCase = true) ||
            asset.path.substringBefore('?').endsWith(".apk", ignoreCase = true)

    fun inspect(context: Context, asset: WorkAsset): WorkApkInspection? {
        if (!isApkAsset(asset)) return null
        val apk = resolveFile(context, asset.path) ?: return null
        val packageInfo = context.packageManager.getPackageArchiveInfo(
            apk.absolutePath,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong()),
        ) ?: return null
        val packageName = packageInfo.packageName.takeIf(String::isNotBlank) ?: return null
        packageInfo.applicationInfo?.let { applicationInfo ->
            applicationInfo.sourceDir = apk.absolutePath
            applicationInfo.publicSourceDir = apk.absolutePath
        }
        val label = packageInfo.applicationInfo?.loadLabel(context.packageManager)?.toString()
            ?.takeIf(String::isNotBlank) ?: packageName
        val installedPackage = runCatching {
            context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
        }.getOrNull()
        val installed = installedPackage != null
        val updateAvailable = installedPackage == null || packageInfo.longVersionCode > installedPackage.longVersionCode
        val launchable = context.packageManager.getLaunchIntentForPackage(packageName) != null
        return WorkApkInspection(
            apk = apk,
            packageName = packageName,
            label = label,
            versionName = packageInfo.versionName,
            installed = installed,
            updateAvailable = updateAvailable,
            launchable = launchable,
        )
    }

    fun launch(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    fun isInstalled(context: Context, packageName: String): Boolean = runCatching {
        context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
    }.isSuccess

    fun isLaunchable(context: Context, packageName: String): Boolean =
        context.packageManager.getLaunchIntentForPackage(packageName) != null

    private fun resolveFile(context: Context, rawPath: String): File? {
        if (rawPath.isBlank()) return null
        val uri = runCatching { Uri.parse(rawPath) }.getOrNull()
        val file = if (uri?.scheme.equals("content", ignoreCase = true)) {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(rawPath.toByteArray(Charsets.UTF_8))
                .joinToString("") { byte -> "%02x".format(byte) }
            val staged = File(context.cacheDir, "work-apk/$digest.apk")
            val parent = staged.parentFile ?: return null
            if (!parent.exists() && !parent.mkdirs()) return null
            val copied = runCatching {
                context.contentResolver.openInputStream(uri!!)?.use { input ->
                    staged.outputStream().use { output -> input.copyTo(output) }
                } ?: return null
                true
            }.getOrDefault(false)
            if (!copied) return null
            staged
        } else {
            File(rawPath.removePrefix("file://"))
        }
        return file.takeIf { it.isFile && it.length() > 0L }
    }
}

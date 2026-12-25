package io.github.luy.xiaoleai.agent.root

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.github.luy.xiaoleai.R
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 把一个已安装模块从 `/data/adb/modules/<id>` 导出成标准模块 ZIP，交给系统分享面板上传。
 *
 * 打包在 Root 侧完成：先把目录复制到应用缓存（属主为本应用），再按 ZIP 根目录写入 module.prop、
 * 脚本与 system 等文件。只复制普通文件，不跟随符号链接。
 */
internal object RootModuleExporter {
    private const val TIMEOUT_MS = 60_000L

    /** 导出并分享；返回失败原因，成功返回 null。 */
    suspend fun exportAndShare(context: Context, id: String): String? {
        val appContext = context.applicationContext
        if (!RootModule.ModuleIdRegex.matches(id)) {
            return appContext.getString(R.string.maple_module_export_bad_id)
        }
        val directory = File(appContext.cacheDir, "module-share").apply { mkdirs() }
        directory.listFiles().orEmpty().forEach { it.delete() }
        val staging = File(directory, "staging-$id")
        staging.deleteRecursively()
        val copy = runCatching {
            // -L 明确不跟随符号链接；运行期标记文件不进入导出包，否则导入到别的设备会直接是停用/卸载状态。
            rootExecute(
                "rm -rf ${SystemizerModule.quote(staging.absolutePath)} && " +
                    "mkdir -p ${SystemizerModule.quote(staging.absolutePath)} && " +
                    "cd ${SystemizerModule.quote("${RootModule.MODULES_DIR}/$id")} && " +
                    "find . -mindepth 1 -maxdepth 1 ! -name disable ! -name remove ! -name update " +
                    "-exec cp -R -L {} ${SystemizerModule.quote(staging.absolutePath)}/ \\; && echo copied",
            )
        }.getOrNull()
        if (copy == null || !copy.ok) {
            staging.deleteRecursively()
            return copy?.let { describeFailure(appContext, it) }
                ?: appContext.getString(R.string.maple_module_export_copy_failed)
        }
        val zip = File(directory, "$id.zip")
        return try {
            zipModule(staging, zip)
            share(appContext, zip)
            null
        } catch (error: IOException) {
            error.message ?: error.javaClass.simpleName
        } finally {
            staging.deleteRecursively()
            rootExecute("rm -rf ${SystemizerModule.quote(staging.absolutePath)}")
        }
    }

    private fun zipModule(root: File, target: File) {
        ZipOutputStream(target.outputStream().buffered()).use { zip ->
            root.walkTopDown()
                .onEnter { it.name != ".git" }
                .filter { it.isFile }
                .sortedBy { it.relativeTo(root).invariantSeparatorsPath }
                .forEach { file ->
                    val path = file.relativeTo(root).invariantSeparatorsPath
                    zip.putNextEntry(ZipEntry(path))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
        }
        check(target.length() > 0L) { target.name }
    }

    private fun share(context: Context, zip: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zip)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, zip.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun rootExecute(command: String) =
        io.github.luy.xiaoleai.agent.device.BoundedRootCommandExecutor(
            io.github.luy.xiaoleai.core.AndroidAgentLogger,
        ).use { it.execute(command, TIMEOUT_MS, 32 * 1024) }

    private fun describeFailure(context: Context, result: io.github.luy.xiaoleai.agent.device.BoundedRootCommandExecutor.Result): String =
        describeRootFailure(context, result)
}

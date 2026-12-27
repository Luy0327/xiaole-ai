package io.github.luy.xiaoleai.agent.skill

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.core.AppStrings
import java.io.File
import java.io.OutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 把已安装的用户 Skill 或插件扩展包导出为能再次导入的 ZIP（根目录下是 SKILL.md 与附属目录）。
 *
 * 导出只读 `skills` 目录：拒绝符号链接，跳过安装器的工作目录与隐藏文件，按相对路径排序写入。
 */
internal object SkillPackageExporter {
    private const val MAX_ENTRIES = 2_048
    private const val MAX_BYTES = 128L * 1024 * 1024

    /** 导出到系统文件选择器给出的位置；返回失败原因，成功返回 null。 */
    suspend fun exportTo(context: Context, skillId: String, uri: Uri): String? {
        val target = resolve(context, skillId).getOrElse { return it.message }
        return runCatching {
            val output = context.contentResolver.openOutputStream(uri, "wt")
                ?: error(AppStrings.get(R.string.skill_i18n_export_output_unavailable, "无法写入所选位置。"))
            output.use { zipDirectory(target.root, it) }
        }.fold(
            onSuccess = { null },
            onFailure = { if (it is IOException) it.message ?: it.javaClass.simpleName else it.message ?: "export failed" },
        )
    }

    suspend fun exportAndShare(context: Context, skillId: String): String? {
        val appContext = context.applicationContext
        val target = resolve(context, skillId).getOrElse { return it.message }
        val directory = File(appContext.cacheDir, "skill-share").apply { mkdirs() }
        directory.listFiles().orEmpty().forEach { it.deleteRecursively() }
        val zip = File(directory, "${safeName(skillId)}.zip")
        return try {
            zip.outputStream().use { zipDirectory(target.root, it) }
            share(appContext, zip, target.name)
            null
        } catch (error: IOException) {
            error.message ?: error.javaClass.simpleName
        } finally {
            if (!zip.isFile) zip.delete()
        }
    }

    private data class ExportTarget(val root: File, val name: String)

    private suspend fun resolve(context: Context, skillId: String): Result<ExportTarget> {
        val appContext = context.applicationContext
        val entry = runCatching {
            SkillRuntime.createIndexService(appContext).listSkillsForManagement(forceRefresh = true)
        }.getOrElse {
            return Result.failure(IOException(AppStrings.get(R.string.skill_i18n_export_unreadable, "无法读取这个条目的目录。")))
        }.firstOrNull { it.id == skillId && it.installed }
            ?: return Result.failure(IOException(AppStrings.get(R.string.skill_i18n_export_not_found, "这个条目已经不在本机，刷新后再试。")))
        val root = File(entry.rootPath)
        val skillsRoot = root.parentFile?.canonicalFile
            ?: return Result.failure(IOException(AppStrings.get(R.string.skill_i18n_export_not_found, "这个条目已经不在本机，刷新后再试。")))
        val canonical = runCatching { root.canonicalFile }.getOrNull()
            ?: return Result.failure(IOException(AppStrings.get(R.string.skill_i18n_export_unreadable, "无法读取这个条目的目录。")))
        if (!canonical.toPath().startsWith(skillsRoot.toPath()) || canonical == skillsRoot || Files.isSymbolicLink(root.toPath())) {
            return Result.failure(IOException(AppStrings.get(R.string.skill_i18n_export_unsafe_path, "条目目录不在 Skills 目录内，已停止导出。")))
        }
        return Result.success(ExportTarget(canonical, entry.name))
    }

    private fun zipDirectory(root: File, output: OutputStream) {
        val canonicalRoot = root.canonicalFile.toPath()
        var count = 0
        var total = 0L
        ZipOutputStream(output.buffered()).use { zip ->
            root.walkTopDown()
                .onEnter { dir -> dir == root || (!Files.isSymbolicLink(dir.toPath()) && !dir.name.startsWith(".")) }
                .filter { file ->
                    Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) && !file.name.startsWith(".")
                }
                .sortedBy { it.relativeTo(root).invariantSeparatorsPath }
                .forEach { file ->
                    val path = file.relativeTo(root).invariantSeparatorsPath
                    check(Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)) { "文件类型已变化：$path" }
                    check(file.canonicalFile.toPath().startsWith(canonicalRoot)) { "路径越界：$path" }
                    check(++count <= MAX_ENTRIES) { "条目数量超过限制" }
                    zip.putNextEntry(ZipEntry(path))
                    file.inputStream().use { input ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            check(total <= MAX_BYTES) { "导出内容超过限制" }
                            zip.write(buffer, 0, read)
                        }
                    }
                    zip.closeEntry()
                }
        }
        check(count > 0) { "没有可导出的文件" }
    }

    private fun share(context: Context, zip: File, name: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zip)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, name.ifBlank { zip.name }).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun safeName(id: String): String =
        id.replace(Regex("[^a-z0-9._-]"), "_").ifBlank { "skill" }.take(64)
}

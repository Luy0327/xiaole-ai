package io.github.luy.xiaoleai.data.repository.backup

import android.content.Context
import android.util.Base64
import io.github.luy.xiaoleai.agent.skill.SkillRuntime
import io.github.luy.xiaoleai.data.db.SkillDao
import io.github.luy.xiaoleai.data.db.SkillGroupEntity
import io.github.luy.xiaoleai.data.db.SkillGroupMembershipEntity
import io.github.luy.xiaoleai.data.db.SkillRegistryEntity
import java.io.File
import kotlinx.serialization.Serializable

@Serializable
internal data class SkillFileBackup(
    val path: String,
    val base64: String,
)

/** 整库备份里的技能：注册表、分组、成员关系与 skills 目录下的文件。 */
@Serializable
internal data class SkillsBackup(
    val registries: List<SkillRegistryEntity> = emptyList(),
    val groups: List<SkillGroupEntity> = emptyList(),
    val memberships: List<SkillGroupMembershipEntity> = emptyList(),
    val files: List<SkillFileBackup> = emptyList(),
)

internal object SkillsBackupTransfer {
    private const val MAX_FILE_BYTES = 8L * 1024L * 1024L
    private const val MAX_FILES = 2_000
    private const val MAX_TOTAL_BYTES = 128L * 1024L * 1024L

    suspend fun snapshot(context: Context, dao: SkillDao): SkillsBackup {
        val root = SkillRuntime.skillsRoot(context.applicationContext)
        val files = mutableListOf<SkillFileBackup>()
        var totalBytes = 0L
        if (root.isDirectory) {
            val rootPath = root.canonicalFile.toPath()
            root.walkTopDown().forEach { file ->
                if (!file.isFile) return@forEach
                if (files.size >= MAX_FILES) return@forEach
                val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return@forEach
                if (!canonical.toPath().startsWith(rootPath)) return@forEach
                val bytes = runCatching { canonical.readBytes() }.getOrNull() ?: return@forEach
                if (bytes.size > MAX_FILE_BYTES) return@forEach
                if (totalBytes + bytes.size > MAX_TOTAL_BYTES) return@forEach
                totalBytes += bytes.size
                files += SkillFileBackup(
                    path = canonical.relativeTo(root.canonicalFile).invariantSeparatorsPath,
                    base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
                )
            }
        }
        return SkillsBackup(
            registries = dao.registryEntries(),
            groups = dao.groups(),
            memberships = dao.groupMemberships(),
            files = files,
        )
    }

    /** 替换技能注册表、分组与 skills 目录内容。路径越界或无效 base64 的文件被拒绝，其余仍恢复。 */
    suspend fun restore(context: Context, dao: SkillDao, backup: SkillsBackup) {
        dao.deleteGroupMemberships()
        dao.deleteGroups()
        dao.replaceRegistry(backup.registries)
        if (backup.groups.isNotEmpty()) dao.insertGroups(backup.groups)
        if (backup.memberships.isNotEmpty()) dao.insertGroupMemberships(backup.memberships)

        val root = SkillRuntime.skillsRoot(context.applicationContext)
        root.deleteRecursively()
        if (!root.mkdirs() && !root.isDirectory) return
        val rootPath = root.canonicalFile.toPath()
        backup.files.forEach { file ->
            val relative = file.path.trim().replace('\\', '/').removePrefix("./")
            if (relative.isEmpty() || relative.startsWith('/')) return@forEach
            if (relative.split('/').any { it.isEmpty() || it == "." || it == ".." }) return@forEach
            val target = File(root, relative).canonicalFile
            if (!target.toPath().startsWith(rootPath)) return@forEach
            val bytes = runCatching { Base64.decode(file.base64, Base64.NO_WRAP) }.getOrNull() ?: return@forEach
            runCatching {
                target.parentFile?.mkdirs()
                target.writeBytes(bytes)
            }
        }
    }
}

package io.github.luy.xiaoleai.data.library

import android.content.Context
import androidx.compose.runtime.Immutable
import io.github.luy.xiaoleai.R
import java.io.File
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * 插件与 Root 模块共用的轻量分组：名称、顺序与成员 id 存成一个文件。
 *
 * Skill 分组有自己的 Room 表（与启用状态、内置分组一起维护），这里只服务没有数据库表的
 * 插件与模块，避免为分组单开一张表。成员 id 在每次保存时去重并保持顺序。
 */
@Immutable
data class ManagedGroup(
    val id: String,
    val name: String,
    val memberIds: List<String>,
)

@Serializable
private data class ManagedGroupRecord(
    val id: String,
    val name: String,
    val memberIds: List<String> = emptyList(),
)

/** 一个分组文件只管理一类条目；[fileName] 决定落到 `filesDir` 下的哪个文件。 */
internal class ManagedGroupStore(context: Context, fileName: String) {
    private val appContext = context.applicationContext
    private val file by lazy { File(appContext.filesDir, fileName) }
    private val serializer = ListSerializer(ManagedGroupRecord.serializer())

    fun read(): List<ManagedGroup> = runCatching {
        if (!file.isFile) emptyList() else LibraryJson.decodeFromString(serializer, file.readText())
    }.getOrDefault(emptyList()).map { ManagedGroup(it.id, it.name, it.memberIds) }

    /** 写回分组，成功返回 null，失败返回真实原因。 */
    fun write(groups: List<ManagedGroup>): String? = runCatching {
        val records = groups.map { ManagedGroupRecord(it.id, it.name, it.memberIds.distinct()) }
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(LibraryJson.encodeToString(serializer, records))
        check(temp.renameTo(file) || (file.delete() && temp.renameTo(file))) {
            "rename failed"
        }
    }.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }

    /** 只保留当前仍存在的成员；被删掉的插件/模块从分组里摘掉。 */
    fun pruneMembers(validIds: Set<String>) {
        val current = read()
        val pruned = current.map { it.copy(memberIds = it.memberIds.filter { id -> id in validIds }) }
        if (pruned != current) write(pruned)
    }

    companion object {
        private const val PLUGIN_FILE = "plugin_groups.json"
        private const val MODULE_FILE = "module_groups.json"

        fun plugins(context: Context): ManagedGroupStore = ManagedGroupStore(context, PLUGIN_FILE)

        fun modules(context: Context): ManagedGroupStore = ManagedGroupStore(context, MODULE_FILE)

        fun newGroupId(): String = "group-${UUID.randomUUID()}"
    }
}

/** 新建分组的本地校验错误资源 id；null 表示可以创建。 */
internal fun groupNameError(groups: List<ManagedGroup>, name: String): Int? = when {
    name.isBlank() -> R.string.maple_managed_group_name_required
    name.length > 80 -> R.string.maple_managed_group_name_too_long
    groups.any { it.name.equals(name, ignoreCase = true) } -> R.string.maple_managed_group_name_duplicate
    else -> null
}

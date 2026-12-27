package io.github.luy.xiaoleai.ui.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.luy.xiaoleai.R
import io.github.luy.xiaoleai.core.AppStrings
import io.github.luy.xiaoleai.data.library.ManagedGroup
import io.github.luy.xiaoleai.data.library.ManagedGroupStore
import io.github.luy.xiaoleai.data.library.groupNameError
import io.github.luy.xiaoleai.ui.model.SkillNoticeUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 插件/模块分组的状态与持久化：读取、新建、移动成员与重排分组在一个文件里；
 * 同一 Store 实例同时持有“分组”和“已安装条目”，两边都来自同一个真实目录。
 */
internal class ManagedGroupsController(
    private val store: ManagedGroupStore,
    private val scope: CoroutineScope,
) {
    var groups by mutableStateOf<List<ManagedGroup>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var notice by mutableStateOf<SkillNoticeUi?>(null)
        private set

    /** 读取分组并摘掉已经不存在的成员；多次刷新串行，避免旧结果覆盖新结果。 */
    fun load(validIds: Set<String>) {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                store.pruneMembers(validIds)
                store.read()
            }
            if (!busy) groups = loaded
        }
    }

    /** 返回需要展示的名称校验错误；成功返回 null。 */
    fun createGroup(name: String): Int? {
        val trimmed = name.trim()
        groupNameError(groups, trimmed)?.let { return it }
        persist(titleRes = R.string.maple_managed_group_create_failed) { current ->
            current + ManagedGroup(ManagedGroupStore.newGroupId(), trimmed, emptyList())
        }
        return null
    }

    fun assign(memberId: String, groupId: String) {
        if (groups.none { it.id == groupId }) return
        persist(titleRes = R.string.maple_managed_group_assign_failed) { current ->
            current.map { group ->
                group.copy(
                    memberIds = when {
                        group.id == groupId -> group.memberIds.filterNot { it == memberId } + memberId
                        memberId in group.memberIds -> group.memberIds.filterNot { it == memberId }
                        else -> group.memberIds
                    },
                )
            }
        }
    }

    fun moveGroup(groupId: String, offset: Int) {
        persist(titleRes = R.string.maple_managed_group_order_failed) { current ->
            val from = current.indexOfFirst { it.id == groupId }
            if (from < 0) return@persist current
            val to = (from + offset).coerceIn(0, current.lastIndex)
            if (to == from) return@persist current
            current.toMutableList().apply { add(to, removeAt(from)) }
        }
    }

    fun dismissNotice() { notice = null }

    private fun persist(titleRes: Int, transform: (List<ManagedGroup>) -> List<ManagedGroup>) {
        if (busy) return
        val next = transform(groups)
        if (next == groups) return
        busy = true
        scope.launch {
            val failure = withContext(Dispatchers.IO) { store.write(next) }
            busy = false
            if (failure == null) {
                groups = next
            } else {
                notice = SkillNoticeUi(
                    id = System.nanoTime(),
                    title = AppStrings.get(titleRes, "分组保存失败"),
                    message = failure,
                    isError = true,
                )
            }
        }
    }
}

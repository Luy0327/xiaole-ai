package ai.xiaole.app.ui.state

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ai.xiaole.app.agent.companion.creative.CreativeProjectRepository
import ai.xiaole.app.agent.companion.together.CompanionTogetherScope
import ai.xiaole.app.agent.companion.together.CompanionTogetherSessionStore
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.ui.model.CompanionCreativeProjectUi
import ai.xiaole.app.ui.model.CompanionStudioUiState
import ai.xiaole.app.ui.model.CompanionTogetherUi
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Read-only dashboard projection for the local creative shelf and current together-session record. */
internal class CompanionStudioStore(
    context: Context,
    private val scope: CoroutineScope,
    private val currentConversationId: () -> String? = { null },
) {
    private val appContext = context.applicationContext

    var state by mutableStateOf(CompanionStudioUiState())
        private set

    fun refresh() {
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val conversationId = currentConversationId()?.takeIf(String::isNotBlank)
                val roleplayJson = conversationId?.let {
                    XiaoleDatabase.get(appContext).conversationDao().roleplayJson(it)
                }
                val owner = MemoryOwners.forRoleplayJson(roleplayJson)
                val characterId = owner.value.removePrefix("character:")
                val projects = if (owner.value.startsWith("character:") && characterId.matches(Regex("[A-Za-z0-9_-]{1,128}"))) {
                    CreativeProjectRepository(appContext).list(owner, limit = MAX_PROJECTS)
                        .optJSONArray("projects")
                        ?.let { rows ->
                            (0 until rows.length()).mapNotNull { index ->
                                rows.optJSONObject(index)?.toProjectUi()
                            }
                        }.orEmpty()
                } else {
                    emptyList()
                }
                val together = conversationId?.let { id ->
                    CompanionTogetherSessionStore(File(appContext.noBackupFilesDir, "companion"))
                        .read(CompanionTogetherScope(owner, id))
                        ?.let {
                            CompanionTogetherUi(
                                mode = it.mode.wire,
                                state = it.state.wire,
                                startedAt = it.startedAt,
                                updatedAt = it.updatedAt,
                                goal = it.goal,
                                progress = it.progress,
                                currentStep = it.currentStep,
                                mediaTitle = it.mediaTitle,
                                note = it.note,
                            )
                        }
                }
                CompanionStudioUiState(
                    isLoading = false,
                    isAvailable = conversationId != null,
                    projects = projects,
                    together = together,
                )
            }
            withContext(Dispatchers.Main) {
                state = result.getOrElse { CompanionStudioUiState(isLoading = false) }
            }
        }
    }

    private fun JSONObject.toProjectUi(): CompanionCreativeProjectUi = CompanionCreativeProjectUi(
        id = optString("id"),
        title = optString("title"),
        workType = optString("work_type"),
        status = optString("status"),
        currentChars = optInt("current_chars").coerceAtLeast(0),
        targetChars = optInt("target_chars").coerceAtLeast(0),
        updatedAt = optLong("updated_at"),
    )

    companion object {
        private const val MAX_PROJECTS = 30
    }
}

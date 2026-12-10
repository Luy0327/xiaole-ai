package ai.xiaole.app.ui.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ai.xiaole.app.ui.state.AgentAppState
import ai.xiaole.app.ui.state.AgentMemoryStore
import ai.xiaole.app.ui.state.AgentSkillsStore
import ai.xiaole.app.ui.state.PermissionHealthStore

/** Activity 级状态所有者；配置变更只重建 UI，不替换正在运行的 Agent 会话。 */
internal class AgentAppViewModel(application: Application) : AndroidViewModel(application) {
    val state = AgentAppState(
        context = application,
        scope = viewModelScope,
    )
    val skills = AgentSkillsStore(application, viewModelScope)
    val memory = AgentMemoryStore(application, viewModelScope) { state.currentConversationId }
    val companionLife = ai.xiaole.app.ui.state.CompanionLifeStore(application, viewModelScope) {
        state.currentConversationId
    }
    val companionRelationships = ai.xiaole.app.ui.state.CompanionRelationshipStore(application, viewModelScope) {
        state.currentConversationId
    }
    val companionPersonMemory = ai.xiaole.app.ui.state.CompanionPersonMemoryStore(application, viewModelScope) {
        state.currentConversationId
    }
    val companionStudio = ai.xiaole.app.ui.state.CompanionStudioStore(application, viewModelScope) {
        state.currentConversationId
    }
    val permissionHealth = PermissionHealthStore(application, viewModelScope)
    private val terminalHost = TerminalSessionHost.get(application)
    val terminalStore = terminalHost.terminal
    val consoleStore = terminalHost.console
}

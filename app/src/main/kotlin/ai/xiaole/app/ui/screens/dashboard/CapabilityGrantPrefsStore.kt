package ai.xiaole.app.ui.screens.dashboard

import android.content.Context
import ai.xiaole.app.config.Prefs
import io.github.libxposed.service.XposedService

/**
 * Grant 事实源适配器：只读写既有 Prefs 工具开关（AGENT_DISABLED_TOOLS_JSON），
 * 不建立第二套 capability Grant 表。
 */
class CapabilityGrantPrefsStore(
    private val service: XposedService? = null,
) : CapabilityGrantStore {
    override fun hasExplicitAssignments(): Boolean =
        Prefs.localAgentPreferences()?.contains(Prefs.Keys.AGENT_DISABLED_TOOLS_JSON) == true

    override fun isEnabled(toolId: String): Boolean = Prefs.isToolEnabled(toolId)

    override fun setEnabled(toolIds: Collection<String>, enabled: Boolean) {
        if (toolIds.isEmpty()) return
        Prefs.setToolsEnabled(toolIds, enabled, service)
    }
}

/** App 进程入口：初始化本地 Agent 配置后返回真实开关存储。 */
fun capabilityGrantStore(context: Context, service: XposedService? = null): CapabilityGrantStore {
    Prefs.initLocal(context)
    return CapabilityGrantPrefsStore(service)
}

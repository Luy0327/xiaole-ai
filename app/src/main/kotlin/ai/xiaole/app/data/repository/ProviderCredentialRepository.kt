package ai.xiaole.app.data.repository

import android.content.Context
import ai.xiaole.app.R
import ai.xiaole.app.agent.auth.EncryptedProviderCredentialStorage
import ai.xiaole.app.agent.auth.LiveProviderOAuthClient
import ai.xiaole.app.agent.auth.ProviderAccountSummary
import ai.xiaole.app.agent.auth.ProviderAuthException
import ai.xiaole.app.agent.auth.ProviderCredentialSessions
import ai.xiaole.app.agent.auth.ProviderCredentialBinding
import ai.xiaole.app.agent.auth.ProviderLoginPrompt
import ai.xiaole.app.agent.runtime.AgentRunController
import ai.xiaole.app.core.AppStrings

/** 仅由 Xiaole 主进程初始化和访问；调用方在 I/O 线程执行，不将返回的令牌写入配置。 */
internal object ProviderCredentialRepository {
    @Volatile private var sessions: ProviderCredentialSessions? = null

    @Synchronized
    fun init(context: Context) {
        if (sessions != null) return
        sessions = ProviderCredentialSessions(EncryptedProviderCredentialStorage(context), LiveProviderOAuthClient())
    }

    fun account(providerId: String, authMode: String): ProviderAccountSummary? =
        sessions().account(providerId, authMode)

    fun binding(providerId: String, authMode: String): ProviderCredentialBinding = sessions().binding(providerId, authMode)

    fun isCurrent(binding: ProviderCredentialBinding): Boolean = sessions().isCurrent(binding)

    fun login(providerId: String, authMode: String, controller: AgentRunController,
        onPrompt: (ProviderLoginPrompt) -> Unit): ProviderAccountSummary =
        sessions().login(providerId, authMode, controller, onPrompt)

    fun accessToken(providerId: String, authMode: String, controller: AgentRunController,
        rejectedAccessToken: String? = null): String =
        sessions().accessToken(providerId, authMode, controller, rejectedAccessToken)

    fun disconnect(providerId: String, authMode: String, controller: AgentRunController): Boolean? =
        sessions().disconnect(providerId, authMode, controller)

    fun forget(providerId: String) = sessions().forget(providerId)

    private fun sessions(): ProviderCredentialSessions = sessions
        ?: throw ProviderAuthException(
            "oauth_not_initialized",
            AppStrings.get(
                R.string.repo_err_auth_service_not_ready,
                "登录服务尚未就绪，请重新打开 Xiaole",
            ),
        )
}

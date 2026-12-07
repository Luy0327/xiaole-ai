package ai.xiaole.app.agent.runtime.decision

import ai.xiaole.app.agent.model.provider.AgentModelClient
import ai.xiaole.app.agent.companion.creative.CreativeToolCatalog
import ai.xiaole.app.agent.companion.together.CompanionTogetherToolCatalog
import ai.xiaole.app.autonomy.ActionRisk
import ai.xiaole.app.autonomy.AutonomyDomain
import ai.xiaole.app.autonomy.AutonomyPolicy
import org.json.JSONObject

/**
 * 动作边界的最小事实分类。
 *
 * 只根据工具身份与调用参数分类，不读取模型自述；未知工具不进入确认，
 * 已知有副作用的工具必须给出域、风险与可逆性。支付识别是安全偏保守的关键词判定。
 */
internal data class RuntimeActionRequest(
    val domain: AutonomyDomain,
    val risk: ActionRisk,
    val reversible: Boolean,
    val target: String?,
    val actionScope: String,
) {
    val involvesPayment: Boolean get() = domain == AutonomyDomain.PAYMENTS
}

/** 策略求值：固定域与高风险不变式全部交给 AutonomyPolicy，本层不另造规则。 */
internal object RuntimeToolDecisionPolicy {
    fun requiresConfirmation(
        policy: AutonomyPolicy,
        action: RuntimeActionRequest,
        now: Long,
    ): Boolean = policy.requiresConfirmation(
        domain = action.domain,
        risk = action.risk,
        reversible = action.reversible,
        now = now,
        target = action.target,
    )

    fun classify(call: AgentModelClient.ToolCall): RuntimeActionRequest? {
        val arguments = runCatching { JSONObject(call.argumentsJson) }.getOrNull()
        val target = listOf("path", "url", "selector", "package_name", "key", "name", "packageName")
            .firstNotNullOfOrNull { key -> arguments?.optString(key)?.takeIf(String::isNotBlank) }
        val command = arguments?.optString("command").orEmpty()
        val browserAction = arguments?.optString("action").orEmpty()
        val searchable = buildString {
            append(call.name)
            append(' ')
            append(target.orEmpty())
            append(' ')
            append(command.take(600))
            append(' ')
            arguments?.optString("text").orEmpty().take(300)
        }.lowercase()

        if (looksLikePayment(searchable)) {
            return request(
                call = call,
                domain = AutonomyDomain.PAYMENTS,
                risk = ActionRisk.HIGH,
                reversible = false,
                target = target,
            )
        }

        val roleplayWrite = roleplayWriteFacts(call.name, arguments)
        return when {
            call.name in LOCAL_FILE_WRITES || call.name == SKILL_INSTALL || roleplayWrite != null -> {
                val risk = roleplayWrite?.risk ?: if (isOverwrite(call.name, arguments)) ActionRisk.HIGH else ActionRisk.MEDIUM
                val reversible = roleplayWrite?.reversible ?: !isOverwrite(call.name, arguments)
                request(
                    call = call,
                    domain = AutonomyDomain.LOCAL_FILES,
                    risk = risk,
                    reversible = reversible,
                    target = target,
                )
            }
            call.name in TERMINAL_TOOLS -> request(
                call = call,
                domain = AutonomyDomain.SYSTEM_SETTINGS,
                risk = ActionRisk.HIGH,
                reversible = false,
                target = target,
                command = command,
            )
            call.name in SYSTEM_MUTATIONS || call.name.startsWith("set_") -> request(
                call = call,
                domain = AutonomyDomain.SYSTEM_SETTINGS,
                risk = ActionRisk.MEDIUM,
                reversible = true,
                target = target,
            )
            call.name == BROWSER_TOOL && browserAction in BROWSER_MUTATIONS -> request(
                call = call,
                domain = AutonomyDomain.EXTERNAL_ACTIONS,
                risk = ActionRisk.HIGH,
                reversible = false,
                target = target,
                command = browserAction,
            )
            call.name == OPEN_URI -> request(
                call = call,
                domain = AutonomyDomain.EXTERNAL_ACTIONS,
                risk = ActionRisk.MEDIUM,
                reversible = true,
                target = target,
            )
            call.name in BACKGROUND_CONTROL -> request(
                call = call,
                domain = AutonomyDomain.BACKGROUND_CONTROL,
                risk = ActionRisk.MEDIUM,
                reversible = true,
                target = target,
            )
            else -> null
        }
    }

    private fun request(
        call: AgentModelClient.ToolCall,
        domain: AutonomyDomain,
        risk: ActionRisk,
        reversible: Boolean,
        target: String?,
        command: String = "",
    ): RuntimeActionRequest = RuntimeActionRequest(
        domain = domain,
        risk = risk,
        reversible = reversible,
        target = target,
        actionScope = buildString {
            append(call.name)
            if (command.isNotBlank()) append(" · ").append(command.take(120))
            if (target != null) append(" · ").append(target.take(160))
        }.take(240),
    )

    private fun roleplayWriteFacts(
        toolName: String,
        arguments: JSONObject?,
    ): RoleplayWriteFacts? {
        val args = arguments ?: JSONObject()
        return when {
            toolName == CreativeToolCatalog.TOOL_NAME -> when (args.optString("action").trim()) {
                "create" -> RoleplayWriteFacts(ActionRisk.MEDIUM, reversible = true)
                "append" -> RoleplayWriteFacts(ActionRisk.MEDIUM, reversible = true)
                "update" -> RoleplayWriteFacts(ActionRisk.HIGH, reversible = false)
                else -> null
            }
            toolName == CompanionTogetherToolCatalog.TOOL_NAME -> if (CompanionTogetherToolCatalog.isWriteAction(args)) {
                RoleplayWriteFacts(ActionRisk.MEDIUM, reversible = true)
            } else null
            toolName == "companion_plan" && args.optString("action") == "add" -> RoleplayWriteFacts(ActionRisk.MEDIUM, reversible = true)
            toolName == "companion_plan" && args.optString("action") == "complete" -> RoleplayWriteFacts(ActionRisk.MEDIUM, reversible = true)
            toolName == "companion_journal" -> RoleplayWriteFacts(ActionRisk.MEDIUM, reversible = true)
            toolName == "companion_together" || toolName == "companion_game" -> RoleplayWriteFacts(ActionRisk.LOW, reversible = true)
            else -> null
        }
    }

    private data class RoleplayWriteFacts(val risk: ActionRisk, val reversible: Boolean)

    private fun isOverwrite(toolName: String, arguments: JSONObject?): Boolean {
        if (toolName == SKILL_INSTALL) return false
        if (toolName == "write_file" && arguments?.optBoolean("append") == true) return false
        return arguments?.optString("expected_revision").isNullOrBlank()
    }

    private fun looksLikePayment(text: String): Boolean =
        PAYMENT_KEYWORDS.any(text::contains)

    private const val BROWSER_TOOL = "browser_use"
    private const val OPEN_URI = "open_uri"
    private const val SKILL_INSTALL = "skills_install_from_github"

    private val LOCAL_FILE_WRITES = setOf("write_file", "edit_file")
    private val TERMINAL_TOOLS = setOf("terminal", "terminal_job", "terminal_daemon")
    private val SYSTEM_MUTATIONS = setOf(
        "set_setting",
        "set_device_state",
        "app_state_control",
        "set_alarm",
        "set_timer",
        "media_control",
        "set_volume",
        "set_flashlight",
    )
    private val BROWSER_MUTATIONS = setOf("click", "type")
    private val BACKGROUND_CONTROL = setOf(
        "launch_app",
        "open_system_panel",
        "tap",
        "tap_area",
        "tap_element",
        "long_press",
        "long_press_element",
        "swipe",
        "scroll",
        "scroll_element",
        "type_text",
        "input_text",
        "replace_text",
        "clear_text",
        "paste_text",
        "press_key",
    )
    private val PAYMENT_KEYWORDS = setOf(
        "pay",
        "payment",
        "purchase",
        "checkout",
        "order",
        "transfer",
        "支付",
        "付款",
        "下单",
        "转账",
        "购买",
        "订单",
        "金额",
    )
}

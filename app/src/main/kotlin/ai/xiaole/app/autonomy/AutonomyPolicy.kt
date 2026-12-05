package ai.xiaole.app.autonomy

import androidx.compose.runtime.Immutable

/** 授权域。可委托域只有四个；联网与支付是固定只读规则，不进可写集合。 */
enum class AutonomyDomain(val delegable: Boolean) {
    NETWORK(delegable = false),
    LOCAL_FILES(delegable = true),
    SYSTEM_SETTINGS(delegable = true),
    EXTERNAL_ACTIONS(delegable = true),
    PAYMENTS(delegable = false),
    BACKGROUND_CONTROL(delegable = true),
}

enum class AutonomyRule { CONFIRM, AUTO }

enum class ActionRisk { LOW, MEDIUM, HIGH }

enum class AutonomyMode { ALWAYS_CONFIRM, PARTIAL_AUTO, ALL_DELEGABLE_AUTO }

@Immutable
data class AutonomyException(
    val id: String,
    val domain: AutonomyDomain,
    val label: String,
    val scope: String = "",
)

/**
 * AutonomyPolicy 单一设置存储的领域模型（§5.5）。
 *
 * 不变式：
 * - 固定域规则不进 [rules]：联网固定 AUTO，支付固定 CONFIRM。
 * - 高风险动作（以及不可逆动作）即使所在域为 AUTO 也必须确认。
 * - 到期/范围之外的 AUTO 回落为确认。
 */
@Immutable
data class AutonomyPolicy(
    val rules: Map<AutonomyDomain, AutonomyRule> = emptyMap(),
    val scopes: Map<AutonomyDomain, String> = emptyMap(),
    val expiry: Map<AutonomyDomain, Long> = emptyMap(),
    val exceptions: List<AutonomyException> = emptyList(),
    val updatedAt: Long = 0L,
) {
    init {
        val illegalRules = rules.keys.filterNot { it.delegable }
        require(illegalRules.isEmpty()) { "Fixed domains cannot be stored in rules: $illegalRules" }
        rules.values.forEach { rule -> require(rule in AutonomyRule.entries) }
        val illegalScopes = scopes.keys.filterNot { it.delegable }
        require(illegalScopes.isEmpty()) { "Fixed domains cannot have scopes: $illegalScopes" }
        val illegalExpiry = expiry.keys.filterNot { it.delegable }
        require(illegalExpiry.isEmpty()) { "Fixed domains cannot have expiry: $illegalExpiry" }
    }

    fun ruleFor(domain: AutonomyDomain): AutonomyRule = when (domain) {
        AutonomyDomain.NETWORK -> AutonomyRule.AUTO
        AutonomyDomain.PAYMENTS -> AutonomyRule.CONFIRM
        else -> rules[domain] ?: AutonomyRule.CONFIRM
    }

    fun withRule(domain: AutonomyDomain, rule: AutonomyRule): AutonomyPolicy {
        require(domain.delegable) { "Only delegable domains can be configured: $domain" }
        val nextRules = rules.toMutableMap()
        if (rule == AutonomyRule.CONFIRM) {
            nextRules.remove(domain)
        } else {
            nextRules[domain] = rule
        }
        return copy(rules = nextRules.toMap())
    }

    fun withScope(domain: AutonomyDomain, scope: String): AutonomyPolicy {
        require(domain.delegable) { "Only delegable domains can have scopes: $domain" }
        val next = scopes.toMutableMap()
        val trimmed = scope.trim()
        if (trimmed.isEmpty()) next.remove(domain) else next[domain] = trimmed
        return copy(scopes = next.toMap())
    }

    fun withExpiry(domain: AutonomyDomain, atEpochMilli: Long): AutonomyPolicy {
        require(domain.delegable) { "Only delegable domains can have expiry: $domain" }
        require(atEpochMilli >= 0) { "Expiry must be a non-negative epoch" }
        val next = expiry.toMutableMap()
        if (atEpochMilli == 0L) next.remove(domain) else next[domain] = atEpochMilli
        return copy(expiry = next.toMap())
    }

    fun withException(exception: AutonomyException): AutonomyPolicy {
        require(exception.id.isNotBlank()) { "Exception id must not be blank" }
        val next = exceptions.filterNot { it.id == exception.id } + exception
        return copy(exceptions = next)
    }

    fun removeException(exceptionId: String): AutonomyPolicy =
        copy(exceptions = exceptions.filterNot { it.id == exceptionId })

    fun setAllDelegable(rule: AutonomyRule): AutonomyPolicy =
        AutonomyPolicy.delegableDomains.fold(this) { policy, domain -> policy.withRule(domain, rule) }

    fun derivedMode(): AutonomyMode = when (automaticDomains().size) {
        AutonomyPolicy.delegableDomains.size -> AutonomyMode.ALL_DELEGABLE_AUTO
        0 -> AutonomyMode.ALWAYS_CONFIRM
        else -> AutonomyMode.PARTIAL_AUTO
    }

    fun automaticDomains(): List<AutonomyDomain> =
        AutonomyPolicy.delegableDomains.filter { ruleFor(it) == AutonomyRule.AUTO }

    fun isExpired(domain: AutonomyDomain, now: Long): Boolean {
        val at = expiry[domain] ?: return false
        return now >= at
    }

    fun requiresConfirmation(
        domain: AutonomyDomain,
        risk: ActionRisk = ActionRisk.LOW,
        reversible: Boolean = true,
        now: Long = 0L,
        target: String? = null,
    ): Boolean {
        if (domain == AutonomyDomain.PAYMENTS) return true
        if (domain == AutonomyDomain.NETWORK) return false
        if (ruleFor(domain) == AutonomyRule.CONFIRM) return true
        if (isExpired(domain, now)) return true
        val scope = scopes[domain]?.trim().orEmpty()
        if (scope.isNotEmpty() && target?.startsWith(scope) != true) return true
        // 安全不变式：域自动只覆盖可逆的常规动作；不可逆与高风险必停。
        return !reversible || risk == ActionRisk.HIGH
    }

    companion object {
        val delegableDomains: List<AutonomyDomain> = listOf(
            AutonomyDomain.LOCAL_FILES,
            AutonomyDomain.SYSTEM_SETTINGS,
            AutonomyDomain.EXTERNAL_ACTIONS,
            AutonomyDomain.BACKGROUND_CONTROL,
        )
    }
}

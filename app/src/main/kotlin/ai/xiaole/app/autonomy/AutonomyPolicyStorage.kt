package ai.xiaole.app.autonomy

/** 抽象偏好键值存储；Android 侧由 SharedPreferences 实现承载。 */
interface AutonomyPolicyStorage {
    fun load(): AutonomyPolicy
    fun save(policy: AutonomyPolicy)
}

/**
 * SharedPreferences 式扁平键 ↔ AutonomyPolicy 的唯一持久化映射。
 * 固定域（联网/支付）永远不落盘；解码时未知键与坏值一律失败关闭（确认）。
 */
object AutonomyPolicyCodec {
    private const val RULE_PREFIX = "rule."
    private const val SCOPE_PREFIX = "scope."
    private const val EXPIRY_PREFIX = "expiry."
    private const val EXCEPTION_PREFIX = "exception."
    private const val EXCEPTION_COUNT_KEY = "exception.count"
    private const val EXCEPTION_FIELD_ID = "id"
    private const val EXCEPTION_FIELD_DOMAIN = "domain"
    private const val EXCEPTION_FIELD_LABEL = "label"
    private const val EXCEPTION_FIELD_SCOPE = "scope"
    private const val UPDATED_AT_KEY = "updated_at"
    private const val VALUE_AUTO = "auto"
    private const val VALUE_CONFIRM = "confirm"

    private fun key(prefix: String, domain: AutonomyDomain): String =
        prefix + domain.name.lowercase()

    fun encode(policy: AutonomyPolicy): Map<String, String> = buildMap {
        policy.rules.forEach { (domain, rule) ->
            if (domain.delegable) put(key(RULE_PREFIX, domain), encodeRule(rule))
        }
        policy.scopes.forEach { (domain, scope) ->
            if (domain.delegable && scope.isNotBlank()) put(key(SCOPE_PREFIX, domain), scope)
        }
        policy.expiry.forEach { (domain, at) ->
            if (domain.delegable && at > 0L) put(key(EXPIRY_PREFIX, domain), at.toString())
        }
        put(EXCEPTION_COUNT_KEY, policy.exceptions.size.toString())
        policy.exceptions.forEachIndexed { index, exception ->
            put("$EXCEPTION_PREFIX$index.$EXCEPTION_FIELD_ID", exception.id)
            put("$EXCEPTION_PREFIX$index.$EXCEPTION_FIELD_DOMAIN", exception.domain.name)
            put("$EXCEPTION_PREFIX$index.$EXCEPTION_FIELD_LABEL", exception.label)
            put("$EXCEPTION_PREFIX$index.$EXCEPTION_FIELD_SCOPE", exception.scope)
        }
        put(UPDATED_AT_KEY, policy.updatedAt.toString())
    }

    fun decode(values: Map<String, String>): AutonomyPolicy {
        val rules = buildMap {
            AutonomyPolicy.delegableDomains.forEach { domain ->
                decodeRule(values[key(RULE_PREFIX, domain)])?.let { put(domain, it) }
            }
        }
        val scopes = buildMap {
            AutonomyPolicy.delegableDomains.forEach { domain ->
                values[key(SCOPE_PREFIX, domain)]?.trim()?.takeIf { it.isNotEmpty() }?.let { put(domain, it) }
            }
        }
        val expiry = buildMap {
            AutonomyPolicy.delegableDomains.forEach { domain ->
                values[key(EXPIRY_PREFIX, domain)]?.toLongOrNull()?.takeIf { it > 0L }?.let { put(domain, it) }
            }
        }
        val exceptions = decodeExceptions(values)
        val updatedAt = values[UPDATED_AT_KEY]?.toLongOrNull() ?: 0L
        return AutonomyPolicy(
            rules = rules,
            scopes = scopes,
            expiry = expiry,
            exceptions = exceptions,
            updatedAt = updatedAt,
        )
    }

    private fun decodeExceptions(values: Map<String, String>): List<AutonomyException> {
        val count = values[EXCEPTION_COUNT_KEY]?.toIntOrNull()?.coerceIn(0, 512) ?: return emptyList()
        return (0 until count).mapNotNull { index ->
            val id = values["$EXCEPTION_PREFIX$index.$EXCEPTION_FIELD_ID"]?.trim().orEmpty()
            val domainName = values["$EXCEPTION_PREFIX$index.$EXCEPTION_FIELD_DOMAIN"].orEmpty()
            val domain = AutonomyDomain.entries.firstOrNull { it.name == domainName }
            if (id.isEmpty() || domain == null) {
                return@mapNotNull null
            }
            AutonomyException(
                id = id,
                domain = domain,
                label = values["$EXCEPTION_PREFIX$index.$EXCEPTION_FIELD_LABEL"].orEmpty(),
                scope = values["$EXCEPTION_PREFIX$index.$EXCEPTION_FIELD_SCOPE"].orEmpty(),
            )
        }.distinctBy { it.id }
    }

    private fun encodeRule(rule: AutonomyRule): String = when (rule) {
        AutonomyRule.AUTO -> VALUE_AUTO
        AutonomyRule.CONFIRM -> VALUE_CONFIRM
    }

    private fun decodeRule(raw: String?): AutonomyRule? = when (raw?.trim()?.lowercase()) {
        VALUE_AUTO -> AutonomyRule.AUTO
        VALUE_CONFIRM -> AutonomyRule.CONFIRM
        else -> null
    }
}

/** 读写并发布 AutonomyPolicy 的单一入口；P63 是唯一写界面。 */
class AutonomyPolicyRepository(
    private val storage: AutonomyPolicyStorage,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val _policy = kotlinx.coroutines.flow.MutableStateFlow(storage.load())
    val policy: kotlinx.coroutines.flow.StateFlow<AutonomyPolicy> = _policy

    @Synchronized
    fun update(transform: (AutonomyPolicy) -> AutonomyPolicy): AutonomyPolicy {
        val next = transform(_policy.value).copy(updatedAt = clock())
        storage.save(next)
        _policy.value = next
        return next
    }

    @Synchronized
    fun setRule(domain: AutonomyDomain, rule: AutonomyRule): AutonomyPolicy =
        update { it.withRule(domain, rule) }

    @Synchronized
    fun setAllDelegable(rule: AutonomyRule): AutonomyPolicy =
        update { it.setAllDelegable(rule) }

    @Synchronized
    fun restoreDefaults(): AutonomyPolicy = update {
        AutonomyPolicy(
            exceptions = it.exceptions,
            updatedAt = it.updatedAt,
        )
    }
}

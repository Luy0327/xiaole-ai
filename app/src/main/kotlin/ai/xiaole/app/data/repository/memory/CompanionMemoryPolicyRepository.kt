package ai.xiaole.app.data.repository.memory

import android.content.Context
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import java.security.MessageDigest

internal enum class CompanionMemoryDomain(
    val wireName: String,
    val retentionDays: Int,
    val eventTypes: Set<String>,
) {
    LIFE("life", 180, setOf("plan_completed", "anniversary", "relationship_change", "game", "milestone")),
    JOURNAL("journal", 30, setOf("diary", "dream")),
    TOGETHER("together", 30, setOf("together")),
    CREATIVE("creative", 365, setOf("creative_project_created", "creative_progress", "creative_milestone")),
    CORRECTION("correction", 365, setOf("memory_correction"));

    companion object {
        val userConfigurable = listOf(LIFE, JOURNAL, TOGETHER, CREATIVE)
        fun fromEventType(eventType: String): CompanionMemoryDomain? =
            entries.firstOrNull { eventType in it.eventTypes }
    }
}

internal class CompanionMemoryPolicyRepository(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun isEventEnabled(owner: MemoryOwnerKey, domain: CompanionMemoryDomain): Boolean =
        domain == CompanionMemoryDomain.CORRECTION || preferences.getBoolean(eventKey(owner, domain), false)

    fun setEventEnabled(owner: MemoryOwnerKey, domain: CompanionMemoryDomain, enabled: Boolean) {
        require(domain != CompanionMemoryDomain.CORRECTION)
        check(preferences.edit().putBoolean(eventKey(owner, domain), enabled).commit())
    }

    fun allows(owner: MemoryOwnerKey, eventType: String): Boolean {
        val domain = CompanionMemoryDomain.fromEventType(eventType) ?: return false
        return isEventEnabled(owner, domain)
    }

    fun isLayeredRecallEnabled(owner: MemoryOwnerKey): Boolean =
        preferences.getBoolean(layeredRecallKey(owner), false)

    fun setLayeredRecallEnabled(owner: MemoryOwnerKey, enabled: Boolean) {
        check(preferences.edit().putBoolean(layeredRecallKey(owner), enabled).commit())
    }

    fun isRemoteReflectEventsEnabled(owner: MemoryOwnerKey): Boolean =
        preferences.getBoolean(remoteReflectEventsKey(owner), false)

    fun setRemoteReflectEventsEnabled(owner: MemoryOwnerKey, enabled: Boolean) {
        check(preferences.edit().putBoolean(remoteReflectEventsKey(owner), enabled).commit())
    }

    suspend fun initialize(owner: MemoryOwnerKey, memory: MemoryRepository) {
        for (domain in CompanionMemoryDomain.userConfigurable) {
            val key = eventKey(owner, domain)
            if (!preferences.contains(key)) {
                memory.forgetCompanionEvents(owner, domain.eventTypes)
                check(preferences.edit().putBoolean(key, false).commit())
            }
        }
    }

    suspend fun maintain(
        owner: MemoryOwnerKey,
        sources: MemorySourceRepository,
        memory: MemoryRepository,
        now: Long = System.currentTimeMillis(),
    ): Int {
        initialize(owner, memory)
        var removed = 0
        for (source in sources.companionEvents(owner)) {
            val eventType = runCatching { org.json.JSONObject(source.metadataJson).optString("event_type") }
                .getOrDefault("")
            val domain = CompanionMemoryDomain.fromEventType(eventType) ?: continue
            val expired = (source.occurredAt ?: source.capturedAt) < now - domain.retentionDays * MILLIS_PER_DAY
            if ((domain != CompanionMemoryDomain.CORRECTION && !isEventEnabled(owner, domain)) || expired) {
                removed += memory.forgetExternalSource(owner, source.sourceId)
            }
        }
        return removed
    }

    private fun eventKey(owner: MemoryOwnerKey, domain: CompanionMemoryDomain): String =
        "event:${ownerDigest(owner)}:${domain.wireName}"

    private fun layeredRecallKey(owner: MemoryOwnerKey): String =
        "layered-recall:${ownerDigest(owner)}"

    private fun remoteReflectEventsKey(owner: MemoryOwnerKey): String =
        "reflect-remote-events:${ownerDigest(owner)}"

    private fun ownerDigest(owner: MemoryOwnerKey): String =
        MessageDigest.getInstance("SHA-256")
            .digest(owner.value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val PREFERENCES_NAME = "companion_memory_policy"
        const val MILLIS_PER_DAY = 86_400_000L
    }
}

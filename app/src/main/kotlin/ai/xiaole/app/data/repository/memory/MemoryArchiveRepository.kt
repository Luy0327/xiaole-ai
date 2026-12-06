/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.memory

import ai.xiaole.app.agent.memory.core.MemoryAtomState
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemoryAtomEntity
import ai.xiaole.app.data.db.memory.MemoryAtomRevisionEntity
import ai.xiaole.app.data.db.memory.MemoryFtsStore
import ai.xiaole.app.data.db.memory.MemoryPersonEntity
import androidx.room.withTransaction
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * 结构化记忆的可移植 JSON 归档。
 *
 * 导出只包含当前 owner 的活跃事实与人物卡，不包含原始对话、凭据或操作日志。
 * 导入使用新 atom_id，按 representation 去重；没有原始来源的导入事实不会被当作
 * “有证据的事实”，来源读取会返回空。<code>summary</code> 不导出，由后续整理重建。
 */
internal class MemoryArchiveRepository(
    private val database: XiaoleDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class ImportResult(val imported: Int, val skipped: Int)

    suspend fun export(owner: MemoryOwnerKey): String {
        val dao = database.memoryDao()
        val atoms = JSONArray()
        dao.activeAtoms(owner.value).forEach { atom ->
            atoms.put(JSONObject()
                .put("subject", atom.subject)
                .put("predicate", atom.predicate)
                .put("object", atom.objectText)
                .put("representation", atom.representation)
                .put("confidence", atom.confidence)
                .put("importance", atom.importance)
                .put("pinned", atom.pinned)
                .put("single_value", atom.singleValue)
                .put("fact_key", atom.factKey ?: JSONObject.NULL)
                .put("memory_kind", atom.memoryKind)
                .put("dimension", atom.dimension)
                .put("canonical_key", atom.canonicalKey)
                .put("salience", atom.salience)
                .put("sensitivity", atom.sensitivity)
                .put("durability", atom.durability))
        }
        val people = JSONArray()
        dao.people(owner.value).forEach { person ->
            people.put(JSONObject()
                .put("user_id", person.userId)
                .put("display_name", person.displayName)
                .put("address_name", person.addressName)
                .put("relation_label", person.relationLabel)
                .put("note", person.note)
                .put("weight", person.weight))
        }
        return JSONObject()
            .put("version", VERSION)
            .put("owner", owner.value)
            .put("exported_at", clock())
            .put("atoms", atoms)
            .put("people", people)
            .toString(2)
    }

    suspend fun exportAudit(owner: MemoryOwnerKey, limit: Int = 100): String {
        val dao = database.memoryDao()
        val safeLimit = limit.coerceIn(1, 500)
        val injections = JSONArray()
        dao.recentInjections(owner.value, safeLimit).forEach { row ->
            val atom = dao.atom(owner.value, row.atomId) ?: return@forEach
            injections.put(JSONObject()
                .put("atom_id", row.atomId)
                .put("revision", row.revision)
                .put("kind", row.kind)
                .put("query", row.query)
                .put("score", row.score)
                .put("injected_at", row.injectedAt)
                .put("text", atom.representation))
        }
        val changes = JSONArray()
        dao.recentChanges(owner.value, safeLimit).forEach { row ->
            val atom = dao.atom(owner.value, row.atomId) ?: return@forEach
            changes.put(JSONObject()
                .put("atom_id", row.atomId)
                .put("revision", row.revision)
                .put("kind", row.kind)
                .put("occurred_at", row.occurredAt)
                .put("text", atom.representation))
        }
        return JSONObject()
            .put("version", VERSION)
            .put("owner", owner.value)
            .put("exported_at", clock())
            .put("injections", injections)
            .put("changes", changes)
            .toString(2)
    }

    suspend fun import(owner: MemoryOwnerKey, json: String): ImportResult {
        val root = runCatching { JSONObject(json) }.getOrElse {
            throw IllegalArgumentException("memory_archive_invalid")
        }
        if (root.optInt("version", 0) != VERSION) {
            throw IllegalArgumentException("memory_archive_version_unsupported")
        }
        val atoms = root.optJSONArray("atoms") ?: JSONArray()
        val people = root.optJSONArray("people") ?: JSONArray()
        val dao = database.memoryDao()
        val fts = MemoryFtsStore(database)
        val existing = dao.activeAtoms(owner.value)
        val existingText = existing.map { it.representation }.toMutableSet()
        val existingSingleKeys = existing.mapNotNull { it.activeSingleKey }.toMutableSet()
        val now = clock()
        var imported = 0
        var skipped = 0

        database.withTransaction {
            for (index in 0 until atoms.length()) {
                val item = atoms.optJSONObject(index)
                val representation = item?.optString("representation").orEmpty().trim()
                if (item == null || representation.isEmpty() || representation in existingText) {
                    skipped++
                    continue
                }
                val singleValue = item.optBoolean("single_value", false)
                val requestedKey = item.optString("fact_key").takeIf(String::isNotBlank)
                    ?.lowercase(Locale.ROOT)
                val factKey = requestedKey ?: if (singleValue) deriveKey(item) else null
                val activeSingleKey = if (singleValue && factKey != null && factKey !in existingSingleKeys) {
                    factKey.also { existingSingleKeys.add(it) }
                } else {
                    null
                }
                val atom = MemoryAtomEntity(
                    atomId = "atom-import-" + UUID.randomUUID(),
                    ownerKey = owner.value,
                    subject = item.optString("subject").take(512),
                    predicate = item.optString("predicate").take(512),
                    objectText = item.optString("object").take(4_096),
                    representation = representation.take(8_192),
                    confidence = item.optDouble("confidence", 1.0).coerceIn(0.0, 1.0),
                    importance = item.optInt("importance", 50).coerceIn(0, 100),
                    state = MemoryAtomState.ACTIVE.name.lowercase(),
                    revision = 1,
                    singleValue = singleValue,
                    factKey = factKey,
                    activeSingleKey = activeSingleKey,
                    validFrom = null,
                    validTo = null,
                    pinned = item.optBoolean("pinned", false),
                    searchText = searchText(item, representation),
                    memoryKind = item.optString("memory_kind", "fact").ifBlank { "fact" },
                    dimension = item.optString("dimension").take(128),
                    canonicalKey = item.optString("canonical_key").take(256),
                    salience = item.optDouble("salience", 0.5).coerceIn(0.0, 1.0),
                    sensitivity = item.optString("sensitivity", "private").ifBlank { "private" },
                    durability = item.optString("durability", "normal").ifBlank { "normal" },
                    createdAt = now,
                    updatedAt = now,
                )
                dao.insertAtom(atom)
                dao.insertRevision(
                    MemoryAtomRevisionEntity(
                        atomId = atom.atomId,
                        revision = 1,
                        state = atom.state,
                        recordJson = "{}",
                        sourceJson = "{\"imported\":true}",
                        createdAt = now,
                    ),
                )
                fts.insert(atom.atomId, atom.searchText)
                existingText.add(representation)
                imported++
            }
            importPeople(owner, people, dao, now)
        }
        return ImportResult(imported = imported, skipped = skipped)
    }

    private suspend fun importPeople(
        owner: MemoryOwnerKey,
        people: JSONArray,
        dao: ai.xiaole.app.data.db.memory.MemoryDao,
        now: Long,
    ) {
        if (people.length() == 0) return
        val current = dao.person(owner.value, "local")
        val item = people.optJSONObject(0) ?: return
        val weight = item.optInt("weight", current?.weight ?: 0).coerceIn(0, 100)
        val row = MemoryPersonEntity(
            personId = current?.personId ?: "person-" + MemorySourceRepository.sha256("${owner.value}\u0000local"),
            ownerKey = owner.value,
            userId = "local",
            displayName = item.optString("display_name", current?.displayName.orEmpty()).take(100),
            addressName = item.optString("address_name", current?.addressName.orEmpty()).take(100),
            relationLabel = item.optString("relation_label", current?.relationLabel.orEmpty()).take(240),
            note = item.optString("note", current?.note.orEmpty()).take(2_000),
            weight = weight,
            weightBand = when {
                weight >= 80 -> "intimate"
                weight >= 60 -> "close"
                weight >= 40 -> "familiar"
                weight >= 20 -> "acquaintance"
                else -> "stranger"
            },
            weightSource = "manual",
            createdAt = current?.createdAt ?: now,
            updatedAt = now,
        )
        dao.upsertPerson(row)
    }

    private fun deriveKey(item: JSONObject): String {
        val raw = listOf(
            item.optString("subject"),
            item.optString("predicate"),
        ).joinToString("|")
        return MemorySourceRepository.sha256(raw).take(32)
    }

    private fun searchText(item: JSONObject, representation: String): String = listOf(
        item.optString("subject"),
        item.optString("predicate"),
        item.optString("object"),
        representation,
    ).joinToString(" ").take(8_000)

    companion object {
        private const val VERSION = 1

        fun get(context: android.content.Context): MemoryArchiveRepository =
            MemoryArchiveRepository(XiaoleDatabase.get(context.applicationContext))
    }
}

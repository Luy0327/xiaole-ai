/*
 * Ported from astrbot_plugin_memory_companion 2.6.15 (MIT).
 * Copyright (c) 2026 menglimi; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.repository.memory

import ai.xiaole.app.agent.memory.core.MemoryAtomState
import ai.xiaole.app.agent.memory.core.MemoryOwnerKey
import ai.xiaole.app.agent.memory.core.MemoryOwners
import ai.xiaole.app.data.db.XiaoleDatabase
import ai.xiaole.app.data.db.memory.MemoryChangeEntity
import ai.xiaole.app.data.db.memory.MemoryFtsStore
import androidx.room.withTransaction
import kotlin.math.exp

internal class MemoryMaintenanceRepository(
    private val database: XiaoleDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = database.memoryDao()
    private val fts = MemoryFtsStore(database)

    suspend fun decay(owner: MemoryOwnerKey, now: Long = clock()): Int {
        val atoms = dao.activeAtoms(MemoryOwners.storageKey(owner))
        var archived = 0
        database.withTransaction {
            for (atom in atoms) {
                val ageDays = ((now - atom.updatedAt).coerceAtLeast(0) / DAY_MS).toDouble()
                val nextSalience = atom.salience * exp(-ageDays / HALF_LIFE_DAYS)
                if (nextSalience < MIN_SALIENCE) {
                    val updated = atom.copy(
                        state = MemoryAtomState.ARCHIVED.name.lowercase(),
                        revision = atom.revision + 1,
                        activeSingleKey = null,
                        salience = nextSalience,
                        updatedAt = now,
                    )
                    dao.updateAtom(updated)
                    dao.insertChange(
                        MemoryChangeEntity(
                            ownerKey = updated.ownerKey,
                            atomId = updated.atomId,
                            revision = updated.revision,
                            kind = "archived",
                            occurredAt = now,
                        ),
                    )
                    fts.delete(updated.atomId)
                    archived++
                } else if (nextSalience < atom.salience) {
                    dao.updateAtom(atom.copy(salience = nextSalience, updatedAt = now))
                }
            }
        }
        return archived
    }

    companion object {
        private const val DAY_MS = 86_400_000L
        private const val HALF_LIFE_DAYS = 180.0
        private const val MIN_SALIENCE = 0.05

        fun get(context: android.content.Context): MemoryMaintenanceRepository =
            MemoryMaintenanceRepository(XiaoleDatabase.get(context.applicationContext))
    }
}

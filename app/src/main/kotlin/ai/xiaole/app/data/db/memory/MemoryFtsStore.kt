/*
 * Ported from astrbot_plugin_private_companion 7.5.3 (AGPL-3.0).
 * Copyright (C) menglimi and contributors; modified for Xiaole.
 * See docs/THIRD_PARTY_NOTICES.md.
 */
package ai.xiaole.app.data.db.memory

import ai.xiaole.app.data.db.XiaoleDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * FTS4 表由迁移/首次访问创建，Room 不为虚拟表生成实体；这里直接用
 * SupportSQLiteDatabase 访问，避免 KSP 在编译期校验一个不存在的实体。
 */
internal class MemoryFtsStore(
    private val database: XiaoleDatabase,
) {
    @Volatile
    private var ensured = false
    private val lock = Any()

    private fun db(): SupportSQLiteDatabase {
        val db = database.openHelper.writableDatabase
        if (!ensured) {
            synchronized(lock) {
                if (!ensured) {
                    db.execSQL(
                        "CREATE VIRTUAL TABLE IF NOT EXISTS memory_atoms_fts " +
                            "USING fts4(atom_id, search_text, notindexed=atom_id, tokenize=simple)",
                    )
                    ensured = true
                }
            }
        }
        return db
    }

    fun insert(atomId: String, searchText: String) {
        db().execSQL(
            "INSERT INTO memory_atoms_fts(atom_id, search_text) VALUES (?, ?)",
            arrayOf(atomId, searchText),
        )
    }

    fun delete(atomId: String) {
        db().execSQL(
            "DELETE FROM memory_atoms_fts WHERE atom_id = ?",
            arrayOf(atomId),
        )
    }

    fun search(expression: String, limit: Int): List<MemoryFtsMatch> {
        if (expression.isBlank()) return emptyList()
        return db().query(
            "SELECT atom_id, matchinfo(memory_atoms_fts, 'pcx') AS info " +
                "FROM memory_atoms_fts WHERE memory_atoms_fts MATCH ? ORDER BY rowid LIMIT ?",
            arrayOf<Any>(expression, limit.coerceIn(1, 200)),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(MemoryFtsMatch(cursor.getString(0), cursor.getBlob(1)))
                }
            }
        }
    }
}

package ai.xiaole.app.data.db.memory

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "memory_embeddings",
    primaryKeys = ["owner_key", "atom_id", "revision", "model_id"],
    indices = [Index(value = ["owner_key", "model_id", "atom_id"])],
)
internal data class MemoryEmbeddingEntity(
    @ColumnInfo(name = "owner_key") val ownerKey: String,
    @ColumnInfo(name = "atom_id") val atomId: String,
    val revision: Int,
    @ColumnInfo(name = "model_id") val modelId: String,
    val dimensions: Int,
    @ColumnInfo(name = "vector_bytes", typeAffinity = ColumnInfo.BLOB) val vectorBytes: ByteArray,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

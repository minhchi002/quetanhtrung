package vn.edu.quetanhtrung.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "duplicate_groups")
data class DuplicateGroupEntity(
    @PrimaryKey
    val groupId: String,
    val representativeHash: Long,
    val scanTimestamp: Long
)

@Entity(
    tableName = "photo_items",
    indices = [Index(value = ["groupId"])]
)
data class PhotoEntity(
    @PrimaryKey
    val id: Long,
    val groupId: String,
    val uriString: String,
    val path: String,
    val size: Long,
    val dateModified: Long,
    val width: Int,
    val height: Int,
    val hash: Long,
    val aHash: Long = 0L,
    val qualityScore: Long = 0L,
    val sharpnessX100: Long = 0L,
    val blake3Hash: String = "",
    val isSelectedForDeletion: Boolean
)

@Entity(tableName = "photo_hash_cache")
data class PhotoHashCacheEntity(
    @PrimaryKey
    val id: Long,
    val size: Long,
    val dateModified: Long,
    val hash: Long,
    val aHash: Long,
    val qualityScore: Long = 0L,
    val sharpnessX100: Long = 0L,
    val blake3Hash: String = ""
)

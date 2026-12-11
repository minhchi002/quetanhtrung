package vn.edu.quetanhtrung.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface DuplicateDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertGroups(groups: List<DuplicateGroupEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertPhotos(photos: List<PhotoEntity>)

    @Transaction
    fun saveScanResults(groups: List<DuplicateGroupEntity>, photos: List<PhotoEntity>) {
        clearAllDuplicates()
        insertGroups(groups)
        insertPhotos(photos)
    }

    @Query("SELECT * FROM duplicate_groups ORDER BY scanTimestamp DESC")
    fun getAllGroups(): List<DuplicateGroupEntity>

    @Query("SELECT * FROM photo_items ORDER BY size DESC")
    fun getAllPhotos(): List<PhotoEntity>

    @Query("DELETE FROM duplicate_groups")
    fun clearGroups()

    @Query("DELETE FROM photo_items")
    fun clearPhotos()

    @Query("UPDATE photo_items SET isSelectedForDeletion = :isSelected WHERE id = :photoId")
    fun updatePhotoSelection(photoId: Long, isSelected: Boolean)

    @Query("SELECT * FROM photo_hash_cache")
    fun getAllHashCache(): List<PhotoHashCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertHashCache(entries: List<PhotoHashCacheEntity>)

    @Query("DELETE FROM photo_hash_cache WHERE id IN (:photoIds)")
    fun deleteHashCacheByIds(photoIds: List<Long>)

    @Transaction
    fun clearAllDuplicates() {
        clearPhotos()
        clearGroups()
    }
}

package vn.edu.quetanhtrung.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanHistoryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertScanHistory(history: ScanHistoryEntity): Long

    @Query("SELECT * FROM scan_history ORDER BY timestamp DESC LIMIT 1")
    fun getLatestScanHistory(): ScanHistoryEntity?

    @Query("SELECT * FROM scan_history ORDER BY timestamp DESC LIMIT 5")
    fun getAllScanHistoryFlow(): Flow<List<ScanHistoryEntity>>

    @Query("UPDATE scan_history SET isLatest = 0 WHERE isLatest = 1")
    fun resetLatestFlags()

    @Query("UPDATE scan_history SET totalDuplicates = :totalDuplicates, spaceToFreeBytes = :spaceToFreeBytes WHERE isLatest = 1")
    fun updateLatestHistoryStats(totalDuplicates: Int, spaceToFreeBytes: Long)

    @Query("DELETE FROM scan_history WHERE id NOT IN (SELECT id FROM scan_history ORDER BY timestamp DESC LIMIT 5)")
    fun pruneOldHistory()

    @Transaction
    fun saveLatestHistory(history: ScanHistoryEntity) {
        resetLatestFlags()
        insertScanHistory(history)
        pruneOldHistory()
    }
}

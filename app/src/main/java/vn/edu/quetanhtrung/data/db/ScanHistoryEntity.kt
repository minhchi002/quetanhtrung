package vn.edu.quetanhtrung.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scan_history")
data class ScanHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val timestamp: Long,
    val totalDuplicates: Int,
    val spaceToFreeBytes: Long,
    val isLatest: Boolean = true
)

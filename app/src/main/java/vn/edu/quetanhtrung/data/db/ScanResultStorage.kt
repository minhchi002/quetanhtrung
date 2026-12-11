package vn.edu.quetanhtrung.data.db

import androidx.room.withTransaction
import vn.edu.quetanhtrung.data.DuplicateGroup
import vn.edu.quetanhtrung.data.PhotoItem
import vn.edu.quetanhtrung.data.duplicateCount
import vn.edu.quetanhtrung.data.reclaimableBytes

/** Replaces the saved groups with the result of a new scan and adds it to the scan history. */
suspend fun AppDatabase.saveScanResults(
    groups: List<DuplicateGroup>,
    newCacheEntries: List<PhotoHashCacheEntity>
) {
    val timestamp = System.currentTimeMillis()
    withTransaction {
        if (newCacheEntries.isNotEmpty()) {
            duplicateDao().upsertHashCache(newCacheEntries)
        }
        duplicateDao().saveScanResults(groups.toGroupEntities(timestamp), groups.toPhotoEntities())
        scanHistoryDao().saveLatestHistory(
            ScanHistoryEntity(
                timestamp = timestamp,
                totalDuplicates = groups.duplicateCount,
                spaceToFreeBytes = groups.reclaimableBytes
            )
        )
    }
}

/** Saves groups that changed after photos were deleted, and updates the latest history entry. */
suspend fun AppDatabase.updateSavedGroups(groups: List<DuplicateGroup>) {
    withTransaction {
        scanHistoryDao().updateLatestHistoryStats(groups.duplicateCount, groups.reclaimableBytes)
        duplicateDao().saveScanResults(
            groups.toGroupEntities(System.currentTimeMillis()),
            groups.toPhotoEntities()
        )
    }
}

private fun List<DuplicateGroup>.toGroupEntities(timestamp: Long) = map { group ->
    DuplicateGroupEntity(
        groupId = group.groupId,
        representativeHash = group.representativeHash,
        scanTimestamp = timestamp
    )
}

fun List<DuplicateGroup>.toPhotoEntities(): List<PhotoEntity> = flatMap { group ->
    group.photos.map { photo ->
        PhotoEntity(
            id = photo.id,
            groupId = group.groupId,
            uriString = photo.uri.toString(),
            path = photo.path,
            size = photo.size,
            dateModified = photo.dateModified,
            width = photo.width,
            height = photo.height,
            hash = photo.hash,
            aHash = photo.aHash,
            qualityScore = photo.qualityScore,
            sharpnessX100 = photo.sharpnessX100,
            blake3Hash = photo.blake3Hash,
            isSelectedForDeletion = photo.isSelectedForDeletion
        )
    }
}

/** Copies the saved analysis and selection onto the photo as it is now in MediaStore. */
fun PhotoEntity.applyTo(photo: PhotoItem): PhotoItem = photo.copy(
    hash = hash,
    aHash = aHash,
    qualityScore = qualityScore,
    sharpnessX100 = sharpnessX100,
    blake3Hash = blake3Hash,
    isSelectedForDeletion = isSelectedForDeletion
)

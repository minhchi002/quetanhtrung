package vn.edu.quetanhtrung.data

import android.net.Uri

data class PhotoItem(
    val id: Long,
    val uri: Uri,
    val path: String = "",
    val size: Long = 0L,
    val dateModified: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val hash: Long = 0L,         // dHash
    val aHash: Long = 0L,        // pHash
    val qualityScore: Long = 0L, // Rust Laplacian sharpness + exposure score (0..10000)
    val sharpnessX100: Long = 0L,
    val blake3Hash: String = "",
    val isSelectedForDeletion: Boolean = false
) {
    val fileName: String
        get() = path.substringAfterLast('/').ifEmpty { "IMG_$id.jpg" }

    val isScreenshot: Boolean
        get() {
            val pathLower = path.lowercase()
            val ratio = if (width > 0 && height > 0) {
                val maxD = maxOf(width, height).toFloat()
                val minD = minOf(width, height).coerceAtLeast(1).toFloat()
                maxD / minD
            } else 0f

            return ratio >= 1.80f ||
                    pathLower.contains("screenshot") ||
                    pathLower.contains("capture") ||
                    pathLower.contains("anh_man_hinh") ||
                    pathLower.contains("anhmanhinh")
        }
}

data class DuplicateGroup(
    val groupId: String,
    val representativeHash: Long,
    val photos: List<PhotoItem>
)

/** Photos that can be removed: every photo except the best (first) one of each group. */
val List<DuplicateGroup>.duplicateCount: Int
    get() = sumOf { (it.photos.size - 1).coerceAtLeast(0) }

/** Bytes freed by removing every photo except the best (first) one of each group. */
val List<DuplicateGroup>.reclaimableBytes: Long
    get() = sumOf { group -> group.photos.drop(1).sumOf { it.size } }

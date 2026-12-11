package vn.edu.quetanhtrung.nativebridge

import vn.edu.quetanhtrung.data.PhotoItem

/**
 * JNI bindings for the Rust library in `rust-core` (`libquetanhtrung_core.so`).
 *
 * Photo lists are sent as one flat LongArray per call. [isAvailable] is false when the library
 * cannot be loaded, for example in JVM unit tests; callers then use their Kotlin code instead.
 */
internal object RustPhotoEngine {

    data class NativeAnalysis(
        val dHash: Long,
        val pHash: Long,
        val sharpnessX100: Long,
        val exposureX100: Long,
        val qualityScore: Long
    )

    val isAvailable: Boolean = try {
        System.loadLibrary("quetanhtrung_core")
        true
    } catch (_: Throwable) {
        false
    }

    @JvmStatic
    private external fun nativeAnalyzePixels(pixels: IntArray, width: Int, height: Int): LongArray

    @JvmStatic
    private external fun nativeBlake3Fd(fd: Int): String

    @JvmStatic
    private external fun nativeFindCandidatesPacked(packed: LongArray, count: Int): IntArray

    @JvmStatic
    private external fun nativeClusterDuplicatesPacked(packed: LongArray, count: Int): IntArray

    fun analyzePixels(pixels: IntArray, width: Int, height: Int): NativeAnalysis? {
        if (!isAvailable || width <= 0 || height <= 0) return null
        return try {
            val res = nativeAnalyzePixels(pixels, width, height)
            if (res.size < 5) return null
            NativeAnalysis(
                dHash = res[0],
                pHash = res[1],
                sharpnessX100 = res[2],
                exposureX100 = res[3],
                qualityScore = res[4]
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun blake3Fd(fd: Int): String {
        if (!isAvailable || fd < 0) return ""
        return try {
            nativeBlake3Fd(fd)
        } catch (_: Throwable) {
            ""
        }
    }

    private fun packDims(width: Int, height: Int): Long =
        ((width.toLong() and 0xFFFF_FFFFL) shl 32) or (height.toLong() and 0xFFFF_FFFFL)

    /** Indices of the photos worth hashing. Layout per photo: size, dateModified, dims. */
    fun findCandidateIndices(items: List<PhotoItem>): IntArray? {
        if (!isAvailable || items.size <= 1) return null
        return try {
            val packed = LongArray(items.size * 3)
            items.forEachIndexed { i, item ->
                val base = i * 3
                packed[base] = item.size
                packed[base + 1] = item.dateModified
                packed[base + 2] = packDims(item.width, item.height)
            }
            nativeFindCandidatesPacked(packed, items.size)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Duplicate groups as lists of indices into [items], best photo first.
     * Layout per photo: id, size, dateModified, dims, dHash, pHash, qualityScore, isScreenshot.
     * The result comes back as `[groupCount, group0Size, indices..., group1Size, indices...]`.
     */
    fun clusterDuplicates(items: List<PhotoItem>): List<IntArray>? {
        if (!isAvailable || items.size <= 1) return null
        return try {
            val packed = LongArray(items.size * 8)
            items.forEachIndexed { i, item ->
                val base = i * 8
                packed[base] = item.id
                packed[base + 1] = item.size
                packed[base + 2] = item.dateModified
                packed[base + 3] = packDims(item.width, item.height)
                packed[base + 4] = item.hash
                packed[base + 5] = item.aHash
                packed[base + 6] = item.qualityScore
                packed[base + 7] = if (item.isScreenshot) 1L else 0L
            }
            val raw = nativeClusterDuplicatesPacked(packed, items.size)
            val groupCount = raw.firstOrNull() ?: 0
            val groups = mutableListOf<IntArray>()
            var cursor = 1
            repeat(groupCount) {
                if (cursor >= raw.size) return groups
                val length = raw[cursor++]
                if (length <= 0 || cursor + length > raw.size) return groups
                groups += raw.copyOfRange(cursor, cursor + length)
                cursor += length
            }
            groups
        } catch (_: Throwable) {
            null
        }
    }
}

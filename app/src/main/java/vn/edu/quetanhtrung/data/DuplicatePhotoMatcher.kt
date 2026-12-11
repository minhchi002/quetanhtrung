package vn.edu.quetanhtrung.data

import vn.edu.quetanhtrung.nativebridge.RustPhotoEngine
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Rules for deciding which photos are duplicates. `rust-core/src/matcher.rs` implements the same
 * rules and is used when the native library is loaded; the Kotlin code runs otherwise.
 */
internal object DuplicatePhotoMatcher {

    // A photo re-sent through Zalo or Messenger can be about half the size of the original.
    private const val MIN_SIZE_RATIO = 0.50
    private const val BURST_SECONDS = 30L

    /**
     * Photos that may have a duplicate: another photo has a similar file size and aspect ratio,
     * or was taken within [BURST_SECONDS] of it. Only these are hashed.
     */
    fun findCandidatesBySize(items: List<PhotoItem>): List<PhotoItem> {
        if (items.size <= 1) return emptyList()
        RustPhotoEngine.findCandidateIndices(items)?.let { return items.pick(it) }

        val isCandidate = BooleanArray(items.size)

        val bySize = items.indices.sortedBy { items[it].size }
        for ((pos, i) in bySize.withIndex()) {
            val size = items[i].size
            if (size <= 0L) continue
            val maxSize = (size / MIN_SIZE_RATIO).toLong()
            var next = pos + 1
            while (next < bySize.size && items[bySize[next]].size <= maxSize) {
                val j = bySize[next]
                if (similarAspect(items[i], items[j], 0.15f)) {
                    isCandidate[i] = true
                    isCandidate[j] = true
                }
                next++
            }
        }

        val byTime = items.indices.sortedBy { items[it].dateModified }
        for (k in 0 until byTime.lastIndex) {
            if (isSameBurst(items[byTime[k]], items[byTime[k + 1]])) {
                isCandidate[byTime[k]] = true
                isCandidate[byTime[k + 1]] = true
            }
        }

        return items.filterIndexed { i, _ -> isCandidate[i] }
    }

    /**
     * Groups matching photos, best photo first. Larger files are compared first and each one
     * starts a group that collects the smaller photos matching it.
     */
    fun cluster(items: List<PhotoItem>): List<List<PhotoItem>> {
        if (items.isEmpty()) return emptyList()
        if (items.size > 1) {
            RustPhotoEngine.clusterDuplicates(items)?.let { groups ->
                return groups.map { items.pick(it) }.filter { it.size > 1 }
            }
        }

        val sorted = items.sortedByDescending { it.size }
        val grouped = HashSet<Long>()
        val groups = ArrayList<List<PhotoItem>>()
        for ((index, first) in sorted.withIndex()) {
            if (first.id in grouped) continue
            val group = arrayListOf(first)
            for (k in index + 1 until sorted.size) {
                val candidate = sorted[k]
                if (candidate.id !in grouped && isMatch(first, candidate)) {
                    group += candidate
                    grouped += candidate.id
                }
            }
            if (group.size > 1) {
                grouped += first.id
                groups += group.sortedWith(BEST_PHOTO_COMPARATOR)
            }
        }
        return groups
    }

    /** [cluster] as [DuplicateGroup]s, with every photo except the best one selected for deletion. */
    fun groupDuplicates(items: List<PhotoItem>): List<DuplicateGroup> = cluster(items).map { photos ->
        val best = photos.first()
        DuplicateGroup(
            groupId = "group_${best.id}",
            representativeHash = best.hash,
            photos = photos.mapIndexed { i, photo -> photo.copy(isSelectedForDeletion = i > 0) }
        )
    }

    /** [larger] is the photo with the bigger file. */
    private fun isMatch(larger: PhotoItem, smaller: PhotoItem): Boolean {
        if (larger.hash == 0L || smaller.hash == 0L) return false
        val d = hammingDistance(larger.hash, smaller.hash)
        val p = hammingDistance(larger.aHash, smaller.aHash)

        val screenshots = larger.isScreenshot || smaller.isScreenshot ||
            maxOf(aspectRatio(larger), aspectRatio(smaller)) >= 1.80f
        if (screenshots) {
            // Different screenshots of one app share most of their layout, so the limits are tighter.
            return similarAspect(larger, smaller, 0.15f) && (d <= 2 || (d <= 5 && p <= 10))
        }

        val burst = isSameBurst(larger, smaller)
        if (!burst && smaller.size < (larger.size * MIN_SIZE_RATIO).toLong()) return false
        if (!similarAspect(larger, smaller, 0.18f)) return false
        return if (burst) {
            d <= 8 || p <= 14 || (d <= 12 && p <= 16)
        } else {
            d <= 5 || p <= 10 || (d <= 8 && p <= 12)
        }
    }

    private fun aspectRatio(photo: PhotoItem): Float =
        if (photo.width > 0 && photo.height > 0) photo.width.toFloat() / photo.height else 0f

    /** True when either ratio is unknown. */
    private fun similarAspect(a: PhotoItem, b: PhotoItem, tolerance: Float): Boolean {
        val ra = aspectRatio(a)
        val rb = aspectRatio(b)
        return ra == 0f || rb == 0f || abs(ra - rb) <= tolerance
    }

    private fun isSameBurst(a: PhotoItem, b: PhotoItem): Boolean =
        a.dateModified > 0L && b.dateModified > 0L && abs(a.dateModified - b.dateModified) <= BURST_SECONDS

    /** Same formula as `best_photo_rank_key` in matcher.rs, so groups reloaded from Room keep their order. */
    fun bestPhotoCompositeScore(item: PhotoItem): Long {
        if (item.qualityScore <= 0L) return 0L
        val pixels = item.width.coerceAtLeast(0).toDouble() * item.height.coerceAtLeast(0).toDouble()
        val megapixelScore = minOf(sqrt(pixels / 1_000_000.0), 5.0) * 1200.0
        val sizeScore = minOf(item.size.coerceAtLeast(0).toDouble() / (1024.0 * 1024.0), 20.0) * 50.0
        return (megapixelScore + item.qualityScore + sizeScore).roundToLong()
    }

    val BEST_PHOTO_COMPARATOR: Comparator<PhotoItem> =
        compareByDescending<PhotoItem> { bestPhotoCompositeScore(it) }
            .thenByDescending { it.size }
            .thenBy { it.isSelectedForDeletion }

    /** 64 when either hash is missing, so a missing hash never matches. */
    fun hammingDistance(first: Long, second: Long): Int =
        if (first == 0L || second == 0L) 64 else java.lang.Long.bitCount(first xor second)

    private fun List<PhotoItem>.pick(positions: IntArray): List<PhotoItem> =
        positions.filter { it in indices }.map { this[it] }
}

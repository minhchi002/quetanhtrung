package vn.edu.quetanhtrung

import android.net.TestUri
import vn.edu.quetanhtrung.data.DuplicatePhotoMatcher
import vn.edu.quetanhtrung.data.PhotoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicatePhotoMatcherTest {

    private val dummyUri = TestUri()

    private fun createPhoto(
        id: Long,
        size: Long,
        dateModified: Long = 1000L,
        width: Int = 1080,
        height: Int = 1920,
        hash: Long = 0L,
        aHash: Long = 0L,
        path: String = "/storage/emulated/0/DCIM/Camera/IMG_$id.jpg"
    ): PhotoItem {
        return PhotoItem(
            id = id,
            uri = dummyUri,
            path = path,
            size = size,
            dateModified = dateModified,
            width = width,
            height = height,
            hash = hash,
            aHash = aHash
        )
    }

    @Test
    fun hammingDistance_calculatesCorrectly() {
        assertEquals(0, DuplicatePhotoMatcher.hammingDistance(0b101010L, 0b101010L))
        assertEquals(1, DuplicatePhotoMatcher.hammingDistance(0b101010L, 0b101011L))
        assertEquals(3, DuplicatePhotoMatcher.hammingDistance(0b1111L, 0b1000L))
        assertEquals(64, DuplicatePhotoMatcher.hammingDistance(0L, 0b1111L))
    }

    @Test
    fun findCandidatesBySize_detectsMatchingAspectRatioAndSize() {
        // Different timestamps to isolate size matching logic from burst matching
        val p1 = createPhoto(id = 1, size = 1_000_000, dateModified = 100_000L, width = 1080, height = 1920)
        val p2 = createPhoto(id = 2, size = 1_200_000, dateModified = 200_000L, width = 1080, height = 1920)
        val p3 = createPhoto(id = 3, size = 50_000_000, dateModified = 300_000L, width = 100, height = 500) // Unrelated

        val candidates = DuplicatePhotoMatcher.findCandidatesBySize(listOf(p1, p2, p3))
        val candidateIds = candidates.map { it.id }.toSet()

        assertTrue(candidateIds.contains(1L))
        assertTrue(candidateIds.contains(2L))
        assertFalse(candidateIds.contains(3L))
    }

    @Test
    fun findCandidatesBySize_detectsBurstShotsWithin30Seconds() {
        // p1 and p2 taken within 10s (burst). p3 is taken days later with different size/ratio
        val p1 = createPhoto(id = 1, size = 2_000_000, dateModified = 1700000000L, width = 1080, height = 1920)
        val p2 = createPhoto(id = 2, size = 5_000_000, dateModified = 1700000010L, width = 1080, height = 1920) // 10s later (Burst)
        val p3 = createPhoto(id = 3, size = 50_000_000, dateModified = 1700090000L, width = 100, height = 500) // Days later & different size/ratio

        val candidates = DuplicatePhotoMatcher.findCandidatesBySize(listOf(p1, p2, p3))
        val candidateIds = candidates.map { it.id }.toSet()

        assertTrue(candidateIds.contains(1L))
        assertTrue(candidateIds.contains(2L))
        assertFalse(candidateIds.contains(3L))
    }

    @Test
    fun cluster_groupsSimilarHashesTogether() {
        val baseHash = 0x1AAA_BBBB_CCCC_DDDDL
        val p1 = createPhoto(id = 1, size = 2_000_000, hash = baseHash, aHash = baseHash)
        // Similar photo: hamming distance = 1
        val p2 = createPhoto(id = 2, size = 1_500_000, hash = baseHash xor 1L, aHash = baseHash xor 1L)
        // Distinct photo: completely different hash
        val p3 = createPhoto(id = 3, size = 1_800_000, hash = 0x1111_2222_3333_4444L, aHash = 0x1111_2222_3333_4444L)

        val groups = DuplicatePhotoMatcher.cluster(listOf(p1, p2, p3))

        assertEquals(1, groups.size)
        val group = groups[0]
        assertEquals(2, group.size)
        assertEquals(1L, group[0].id) // Largest is first
        assertEquals(2L, group[1].id)
    }

    @Test
    fun cluster_returnsEmptyWhenNoDuplicatesFound() {
        // High hamming distance and separate timestamps
        val p1 = createPhoto(id = 1, size = 2_000_000, dateModified = 100_000L, hash = 0x0F0F_0F0F_0F0F_0F0FL, aHash = 0x0F0F_0F0F_0F0F_0F0FL)
        val p2 = createPhoto(id = 2, size = 2_000_000, dateModified = 200_000L, hash = 0xF0F0_F0F0_F0F0_F0F0uL.toLong(), aHash = 0xF0F0_F0F0_F0F0_F0F0uL.toLong())

        val groups = DuplicatePhotoMatcher.cluster(listOf(p1, p2))
        assertTrue(groups.isEmpty())
    }

    @Test
    fun cluster_ranksHigherResolutionBestPhotoAboveThumbnailWithSlightlyHigherQuality() {
        val baseHash = 0x1AAA_BBBB_CCCC_DDDDL
        val originalFullRes = createPhoto(
            id = 1,
            size = 3_200_000,
            width = 4032,
            height = 3024,
            hash = baseHash,
            aHash = baseHash
        ).copy(qualityScore = 7000)
        val compressedThumb = createPhoto(
            id = 2,
            size = 450_000,
            width = 1280,
            height = 960,
            hash = baseHash xor 1L,
            aHash = baseHash xor 1L
        ).copy(qualityScore = 7600)

        val groups = DuplicatePhotoMatcher.cluster(listOf(compressedThumb, originalFullRes))
        assertEquals(1, groups.size)
        assertEquals(1L, groups[0][0].id)
        assertEquals(2L, groups[0][1].id)
    }
}

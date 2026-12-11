package vn.edu.quetanhtrung.data

import android.content.Context
import vn.edu.quetanhtrung.data.db.PhotoHashCacheEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class HashedCandidates(
    val photos: List<PhotoItem>,
    val newCacheEntries: List<PhotoHashCacheEntity>
)

/** Hashes scan candidates. Used by both the in-app scan and [vn.edu.quetanhtrung.worker.PeriodicScanWorker]. */
class CandidateHasher(context: Context) {

    private val hashEngine = ImageHashEngine(context)

    /**
     * Hashes [candidates] on [workerCount] parallel coroutines. A cached result is reused while the
     * file's size and modification time are unchanged. [awaitResume] runs before each photo so the
     * caller can pause the scan; [onPhotoDone] receives the number of finished photos.
     */
    suspend fun hashAll(
        candidates: List<PhotoItem>,
        cache: Map<Long, PhotoHashCacheEntity>,
        workerCount: Int,
        awaitResume: suspend () -> Unit = {},
        onPhotoDone: (photo: PhotoItem, doneCount: Int) -> Unit = { _, _ -> }
    ): HashedCandidates = withContext(Dispatchers.Default) {
        // Photos that share a byte size also get a BLAKE3 digest of the whole file.
        val sizeCounts = candidates.groupingBy { it.size }.eachCount()
        val hashed = Collections.synchronizedList(ArrayList<PhotoItem>(candidates.size))
        val newCacheEntries = Collections.synchronizedList(ArrayList<PhotoHashCacheEntity>())
        val nextIndex = AtomicInteger(0)
        val doneCount = AtomicInteger(0)

        List(workerCount) {
            launch {
                while (isActive) {
                    awaitResume()
                    val index = nextIndex.getAndIncrement()
                    if (index >= candidates.size) break

                    val photo = candidates[index]
                    val needsExactHash = photo.size > 0L && (sizeCounts[photo.size] ?: 0) > 1
                    val cached = cache[photo.id]
                    val analysis = if (cached != null && cached.isUpToDate(photo, needsExactHash)) {
                        cached.toAnalysis()
                    } else {
                        hashEngine.analyzePhoto(
                            uri = photo.uri,
                            path = photo.path,
                            origWidth = photo.width,
                            origHeight = photo.height,
                            computeExactHash = needsExactHash
                        ).also { if (it.hasHash) newCacheEntries += it.toCacheEntity(photo) }
                    }
                    // analyzePhoto blocks; drop the result if the scan was cancelled meanwhile.
                    ensureActive()

                    if (analysis.hasHash) hashed += photo.withAnalysis(analysis)
                    onPhotoDone(photo, doneCount.incrementAndGet())
                }
            }
        }.joinAll()

        HashedCandidates(hashed, newCacheEntries)
    }
}

private fun PhotoHashCacheEntity.isUpToDate(photo: PhotoItem, needsExactHash: Boolean): Boolean =
    size == photo.size &&
        dateModified == photo.dateModified &&
        (hash != 0L || aHash != 0L) &&
        (!needsExactHash || blake3Hash.isNotEmpty())

private fun PhotoHashCacheEntity.toAnalysis() = PhotoAnalysisResult(
    dHash = hash,
    pHash = aHash,
    qualityScore = qualityScore,
    sharpnessX100 = sharpnessX100,
    blake3Hash = blake3Hash
)

private fun PhotoAnalysisResult.toCacheEntity(photo: PhotoItem) = PhotoHashCacheEntity(
    id = photo.id,
    size = photo.size,
    dateModified = photo.dateModified,
    hash = dHash,
    aHash = pHash,
    qualityScore = qualityScore,
    sharpnessX100 = sharpnessX100,
    blake3Hash = blake3Hash
)

private fun PhotoItem.withAnalysis(analysis: PhotoAnalysisResult) = copy(
    hash = analysis.dHash,
    aHash = analysis.pHash,
    qualityScore = analysis.qualityScore,
    sharpnessX100 = analysis.sharpnessX100,
    blake3Hash = analysis.blake3Hash
)

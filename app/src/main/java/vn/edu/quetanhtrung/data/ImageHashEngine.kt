package vn.edu.quetanhtrung.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.scale
import vn.edu.quetanhtrung.nativebridge.RustPhotoEngine
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

data class PhotoAnalysisResult(
    val dHash: Long = 0L,
    val pHash: Long = 0L,
    val qualityScore: Long = 0L,
    val sharpnessX100: Long = 0L,
    val blake3Hash: String = ""
) {
    val hasHash: Boolean get() = dHash != 0L || pHash != 0L
}

class ImageHashEngine(private val context: Context) {

    /**
     * Computes the dHash, pHash and quality score of one photo. The Rust library does the work when
     * it is loaded; otherwise the Kotlin code below computes the hashes without a quality score.
     * With [computeExactHash] the result also has a BLAKE3 digest of the whole file.
     * Returns an empty result if the photo cannot be decoded.
     */
    fun analyzePhoto(
        uri: Uri,
        path: String = "",
        origWidth: Int = 0,
        origHeight: Int = 0,
        computeExactHash: Boolean = false
    ): PhotoAnalysisResult {
        var bitmap: Bitmap? = null
        var workBitmap: Bitmap? = null
        try {
            val blake3 = if (computeExactHash && RustPhotoEngine.isAvailable) computeBlake3(uri, path) else ""

            val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
            var width = origWidth
            var height = origHeight
            if (width <= 0 || height <= 0) {
                options.inJustDecodeBounds = true
                decode(uri, path, options)
                options.inJustDecodeBounds = false
                width = options.outWidth
                height = options.outHeight
            }
            if (width <= 0 || height <= 0) return PhotoAnalysisResult(blake3Hash = blake3)

            // Decode at about 64 px on the short side. The sharpness score needs that much detail.
            var sampleSize = 1
            while (width / (sampleSize * 2) >= 64 && height / (sampleSize * 2) >= 64) {
                sampleSize *= 2
            }
            options.inSampleSize = sampleSize
            val decoded = decode(uri, path, options) ?: return PhotoAnalysisResult(blake3Hash = blake3)
            bitmap = decoded

            // Panoramas are still wide after sampling, so cap both sides.
            val work = if (decoded.width > MAX_ANALYSIS_DIM || decoded.height > MAX_ANALYSIS_DIM) {
                val scale = minOf(
                    MAX_ANALYSIS_DIM.toFloat() / decoded.width,
                    MAX_ANALYSIS_DIM.toFloat() / decoded.height
                )
                decoded.scale(
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1)
                )
            } else {
                decoded
            }
            workBitmap = work

            analyzeNative(work)?.let { return it.copy(blake3Hash = blake3) }
            return PhotoAnalysisResult(dHash = dHash(work), pHash = pHash(work), blake3Hash = blake3)
        } catch (_: Throwable) {
            return PhotoAnalysisResult()
        } finally {
            if (workBitmap !== bitmap) workBitmap?.recycle()
            bitmap?.recycle()
        }
    }

    private fun analyzeNative(bitmap: Bitmap): PhotoAnalysisResult? {
        val width = bitmap.width
        val height = bitmap.height
        if (!RustPhotoEngine.isAvailable || width * height !in 1..MAX_PIXELS) return null

        val pixels = pixelBuffer.get()!!
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val result = RustPhotoEngine.analyzePixels(pixels, width, height) ?: return null
        return PhotoAnalysisResult(
            dHash = result.dHash,
            pHash = result.pHash,
            qualityScore = result.qualityScore,
            sharpnessX100 = result.sharpnessX100
        )
    }

    private fun computeBlake3(uri: Uri, path: String): String = try {
        val file = File(path)
        val descriptor = if (path.isNotEmpty() && file.canRead()) {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } else {
            context.contentResolver.openFileDescriptor(uri, "r")
        }
        descriptor?.use { RustPhotoEngine.blake3Fd(it.fd) }.orEmpty()
    } catch (_: Exception) {
        ""
    }

    /** Decodes from the file path when it is readable, otherwise through the content resolver. */
    private fun decode(uri: Uri, path: String, options: BitmapFactory.Options): Bitmap? {
        if (path.isNotEmpty() && File(path).canRead()) {
            return BitmapFactory.decodeFile(path, options)
        }
        val resolver = context.contentResolver
        resolver.openFileDescriptor(uri, "r")?.use { descriptor ->
            return BitmapFactory.decodeFileDescriptor(descriptor.fileDescriptor, null, options)
        }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun dHash(bitmap: Bitmap): Long {
        val pixels = scaledPixels(bitmap, 9, 8)
        var hash = 0L
        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val i = row * 9 + col
                if (luma(pixels[i]) > luma(pixels[i + 1])) {
                    hash = hash or (1L shl (row * 8 + col))
                }
            }
        }
        return hash
    }

    private fun pHash(bitmap: Bitmap): Long {
        val pixels = scaledPixels(bitmap, 32, 32)

        // 2D DCT of the 32x32 luma, keeping the 8x8 lowest frequencies.
        val rowPass = Array(32) { x ->
            DoubleArray(8) { v ->
                var sum = 0.0
                for (y in 0 until 32) sum += luma(pixels[x * 32 + y]) * COS[y][v]
                sum
            }
        }
        val coefficients = DoubleArray(64)
        for (u in 0 until 8) {
            val cu = if (u == 0) INV_SQRT2 else 1.0
            for (v in 0 until 8) {
                val cv = if (v == 0) INV_SQRT2 else 1.0
                var sum = 0.0
                for (x in 0 until 32) sum += rowPass[x][v] * COS[x][u]
                coefficients[u * 8 + v] = 0.25 * cu * cv * sum
            }
        }

        // The DC term at index 0 is left out of the mean.
        val mean = (1 until 64).sumOf { coefficients[it] } / 63.0
        var hash = 0L
        for (i in 0 until 64) {
            if (coefficients[i] > mean) hash = hash or (1L shl i)
        }
        return hash
    }

    private fun scaledPixels(bitmap: Bitmap, width: Int, height: Int): IntArray {
        val scaled = bitmap.scale(width, height)
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        if (scaled !== bitmap) scaled.recycle()
        return pixels
    }

    private fun luma(pixel: Int): Int {
        val r = (pixel shr 16) and 0xff
        val g = (pixel shr 8) and 0xff
        val b = pixel and 0xff
        return (r * 77 + g * 150 + b * 29) shr 8
    }

    companion object {
        private const val MAX_ANALYSIS_DIM = 128
        private const val MAX_PIXELS = MAX_ANALYSIS_DIM * MAX_ANALYSIS_DIM
        private val INV_SQRT2 = 1.0 / sqrt(2.0)

        private val pixelBuffer = object : ThreadLocal<IntArray>() {
            override fun initialValue() = IntArray(MAX_PIXELS)
        }

        // COS[i][j] = cos((2i + 1) * j * PI / 64)
        private val COS = Array(32) { i -> DoubleArray(8) { j -> cos((2 * i + 1) * j * PI / 64.0) } }
    }
}

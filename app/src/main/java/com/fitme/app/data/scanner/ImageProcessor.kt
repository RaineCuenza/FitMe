package com.fitme.app.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.core.graphics.scale
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.fitme.app.domain.scanner.BoundingRegion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

/** Private cache only. Decode at a bounded size, normalize all eight EXIF orientations, re-encode without metadata. */
class ImageProcessor(private val context: Context) {
    private val directory get() = File(context.cacheDir, "style_scans").apply { mkdirs() }
    fun newCapture(): File = File(directory, "capture_${UUID.randomUUID()}.jpg")
    fun clear() { directory.listFiles()?.forEach { it.delete() } }
    suspend fun prepare(uri: Uri): File = process {
        val raw = File(directory, "source_${UUID.randomUUID()}")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                raw.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024); var total = 0
                    while (true) {
                        val count = input.read(buffer); if (count < 0) break
                        total += count; require(total <= 25_000_000) { "Choose an image smaller than 25 MB." }
                        output.write(buffer, 0, count)
                    }
                }
            } ?: error("This image could not be opened. Select it again.")
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(raw.path, options)
            require(options.outWidth > 0 && options.outHeight > 0) { "Choose a supported photo." }
            require(options.outWidth.toLong() * options.outHeight <= 120_000_000) { "This photo is too large. Choose a smaller image." }
            var sample = 1
            while (maxOf(options.outWidth, options.outHeight) / sample > 2400) sample *= 2
            val bitmap = BitmapFactory.decodeFile(raw.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: error("Unable to decode photo.")
            val orientation = runCatching { ExifInterface(raw).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)
            val matrix = Matrix().apply {
                when (orientation) {
                    2 -> setScale(-1f, 1f)
                    3 -> setRotate(180f)
                    4 -> setScale(1f, -1f)
                    5 -> { setRotate(90f); postScale(-1f, 1f) }
                    6 -> setRotate(90f)
                    7 -> { setRotate(-90f); postScale(-1f, 1f) }
                    8 -> setRotate(-90f)
                }
            }
            val oriented = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (oriented !== bitmap) bitmap.recycle()
            try { encode(oriented, 1600, 1_500_000) } finally { oriented.recycle() }
        } finally { raw.delete() }
    }
    suspend fun crop(file: File, region: BoundingRegion, forSearch: Boolean = false): File = process {
        require(region.valid()) { "Adjust the crop to include the item." }
        val original = BitmapFactory.decodeFile(file.path) ?: error("Photo expired. Select it again.")
        try {
            val left = (region.left * original.width).roundToInt().coerceIn(0, original.width - 1)
            val top = (region.top * original.height).roundToInt().coerceIn(0, original.height - 1)
            val right = (region.right * original.width).roundToInt().coerceIn(left + 1, original.width)
            val bottom = (region.bottom * original.height).roundToInt().coerceIn(top + 1, original.height)
            val cropped = Bitmap.createBitmap(original, left, top, right - left, bottom - top)
            try { encode(cropped, if (forSearch) 1000 else 1600, if (forSearch) 480_000 else 1_500_000) }
            finally { if (cropped !== original) cropped.recycle() }
        } finally { original.recycle() }
    }
    private suspend fun process(block: () -> File): File {
        var result: File? = null
        try {
            return withContext(Dispatchers.IO) { block().also { result = it } }
        } catch (error: Throwable) {
            // Cancellation can discard a completed result while returning to the caller.
            // Retain ownership until delivery so that no orphaned photo remains in cache.
            result?.delete()
            throw error
        }
    }
    private fun encode(bitmap: Bitmap, maxSide: Int, maxBytes: Int): File {
        val scale = minOf(1.0, maxSide.toDouble() / maxOf(bitmap.width, bitmap.height))
        val resized = bitmap.scale((bitmap.width * scale).roundToInt().coerceAtLeast(1), (bitmap.height * scale).roundToInt().coerceAtLeast(1))
        val destination = File(directory, "clean_${UUID.randomUUID()}.jpg")
        try {
            var quality = 88
            do {
                destination.outputStream().use { check(resized.compress(Bitmap.CompressFormat.JPEG, quality, it)) }
                quality -= 10
            } while (destination.length() > maxBytes && quality >= 28)
            require(destination.length() <= maxBytes) { "Photo is too complex to compress. Try a tighter crop." }
            return destination
        } catch (e: Exception) { destination.delete(); throw e }
        finally { if (resized !== bitmap) resized.recycle() }
    }
}

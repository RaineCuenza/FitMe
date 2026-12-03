package com.fitme.app.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.fitme.app.domain.scanner.BoundingRegion
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ImageProcessorTest {
    @Test fun cancelledPreparationDeletesUndeliveredPhoto() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = testPhoto(context)
        val processor = ImageProcessor(context)
        processor.clear()
        var delivered = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            processor.prepare(Uri.fromFile(source))
            delivered = true
        }
        try {
            awaitEncodedPhoto(context)
            job.cancelAndJoin()
            assertFalse(delivered)
            assertTrue(File(context.cacheDir, "style_scans").listFiles().orEmpty().isEmpty())
        } finally { job.cancelAndJoin(); source.delete(); processor.clear() }
    }

    @Test fun cancelledCropDeletesOnlyUndeliveredResult() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = testPhoto(context)
        val processor = ImageProcessor(context)
        processor.clear()
        val prepared = processor.prepare(Uri.fromFile(source))
        var delivered = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            processor.crop(prepared, BoundingRegion(.1, .1, .8, .8))
            delivered = true
        }
        try {
            awaitEncodedPhoto(context, prepared)
            job.cancelAndJoin()
            assertFalse(delivered)
            assertEquals(listOf(prepared), File(context.cacheDir, "style_scans").listFiles().orEmpty().toList())
            assertTrue(prepared.length() > 0)
        } finally { job.cancelAndJoin(); source.delete(); processor.clear() }
    }

    private fun testPhoto(context: Context): File {
        val source = File(context.cacheDir, "cancel_image_test.jpg")
        val bitmap = Bitmap.createBitmap(600, 300, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.BLUE)
            source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        } finally { bitmap.recycle() }
        return source
    }

    private fun awaitEncodedPhoto(context: Context, original: File? = null) {
        val directory = File(context.cacheDir, "style_scans")
        val deadline = System.nanoTime() + 10_000_000_000L
        // Block only this test's runBlocking event loop. IO can finish, but its result
        // cannot reach the caller until we cancel, reproducing the delivery race.
        while (System.nanoTime() < deadline) {
            if (directory.listFiles().orEmpty().any { it != original && it.name.startsWith("clean_") && it.length() > 0 }) return
            Thread.sleep(10)
        }
        fail("Image encoding did not produce a result within 10 seconds")
    }

    @Test fun correctsOrientationRemovesMetadataAndCropsWithinUploadLimit() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = File(context.cacheDir, "image_test.jpg")
        val bitmap = Bitmap.createBitmap(600, 300, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE); source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }; bitmap.recycle()
        ExifInterface(source).apply { setAttribute(ExifInterface.TAG_ORIENTATION, "6"); setAttribute(ExifInterface.TAG_ARTIST, "Private name"); setLatLong(13.4, 121.1); saveAttributes() }
        val processor = ImageProcessor(context)
        try {
            val clean = processor.prepare(Uri.fromFile(source))
            val decoded = BitmapFactory.decodeFile(clean.path)
            assertEquals(300, decoded.width); assertEquals(600, decoded.height); decoded.recycle()
            val exif = ExifInterface(clean)
            assertNull(exif.getAttribute(ExifInterface.TAG_ARTIST)); assertNull(exif.latLong)
            val crop = processor.crop(clean, BoundingRegion(.1, .1, .8, .8), forSearch = true)
            assertTrue(crop.length() in 1..480_000)
        } finally { source.delete(); processor.clear() }
    }
    @Test fun invalidImageIsRejectedAndTemporarySourceRemoved() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = File(context.cacheDir, "invalid_image.txt").apply { writeText("not a photo") }
        val processor = ImageProcessor(context)
        try { assertTrue(runCatching { processor.prepare(Uri.fromFile(source)) }.isFailure) }
        finally { source.delete(); processor.clear() }
    }
}

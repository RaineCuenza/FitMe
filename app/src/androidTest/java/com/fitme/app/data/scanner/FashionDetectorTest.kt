package com.fitme.app.data.scanner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.fitme.app.domain.recommendation.OutfitRecommender
import com.fitme.app.domain.scanner.*
import com.fitme.app.data.local.CatalogSeed
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FashionDetectorTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    @Test fun actualPicturesProduceDifferentMultiItemDetectionsAndCatalogMatches() = runBlocking {
        val detector = FashionDetector(app)
        val processor = ImageProcessor(app)
        val similar = mutableListOf<Set<Long>>()
        val examples = mapOf("layers" to listOf(GarmentType.JACKET,GarmentType.PANTS,GarmentType.SHOE),
            "dress" to listOf(GarmentType.DRESS,GarmentType.SHOE), "casual" to listOf(GarmentType.TOP,GarmentType.PANTS))
        for ((sample,expected) in examples) {
            val original = File.createTempFile(sample,".jpg",app.cacheDir)
            try {
                instrumentation.context.assets.open("outfits/$sample.jpg").use { input -> original.outputStream().use { input.copyTo(it) } }
                val photo = processor.prepare(Uri.fromFile(original))
                val result = try { detector.detect(photo) } finally { photo.delete() }
                assertTrue("$sample: ${result.pieces}",result.pieces.map { it.type }.containsAll(expected))
                assertTrue(result.pieces.all { it.score!! in .45f..1f && it.region!!.valid() })
                assertTrue(result.pieces.filterNot { it.needsConfirmation }.all { AutomaticLabels.thresholds.containsKey(it.type.family) })
                val reviewed = result.pieces.filter { it.type in expected }.map { it.copy(needsConfirmation = false) }
                val advice = OutfitRecommender.recommend(CatalogSeed.items, null, "Casual Outing","Casual",reviewed)
                similar += advice.similar.map { it.item.id }.toSet()
            } finally { original.delete() }
        }
        assertTrue(similar.distinct().size > 1)
    }

    @Test fun blankDarkInputOffersManualReviewAndNoAutomaticLabel() = runBlocking {
        val file = File.createTempFile("dark",".jpg",app.cacheDir)
        val bitmap = Bitmap.createBitmap(480,360, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(6,6,6)) }
        try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG,90,it) }
            val result = FashionDetector(app).detect(file)
            assertTrue(result.warning!!.contains("dark"))
            assertTrue(result.pieces.isEmpty())
        } finally { bitmap.recycle(); file.delete() }
    }

    @Test fun heavilyBlurredPhotoWithholdsColorsAndRequiresConfirmation() = runBlocking {
        val file = File.createTempFile("blurred", ".jpg", app.cacheDir)
        val original = instrumentation.context.assets.open("outfits/layers.jpg").use { BitmapFactory.decodeStream(it)!! }
        val tiny = Bitmap.createScaledBitmap(original, 8, 8, true)
        val blurred = Bitmap.createScaledBitmap(tiny, 512, 512, true)
        try {
            file.outputStream().use { blurred.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            val result = FashionDetector(app).detect(file)
            assertNotNull(result.warning)
            assertTrue(result.pieces.all { it.needsConfirmation && it.color == null })
        } finally { original.recycle(); tiny.recycle(); blurred.recycle(); file.delete() }
    }

    @Test fun estimatesOnlyDominantUnobstructedColorsAndFlagsLowDetail() {
        val bitmap = Bitmap.createBitmap(90,120,Bitmap.Config.ARGB_8888)
        val box = BoundingRegion(0.0,0.0,1.0,1.0)
        try {
            bitmap.eraseColor(Color.BLUE)
            assertEquals("Blue",PhotoAttributes.color(bitmap,box,emptyList()))
            bitmap.eraseColor(Color.WHITE)
            assertEquals("White",PhotoAttributes.color(bitmap,box,emptyList()))
            assertNull(PhotoAttributes.color(bitmap,box,listOf(box)))
            assertTrue(PhotoAttributes.quality(IntArray(80*80) { Color.GRAY },Rect(0,0,80,80),80)!!.contains("detail"))
            for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) bitmap.setPixel(x,y,if (x < 45) Color.RED else Color.GREEN)
            assertNull(PhotoAttributes.color(bitmap,box,emptyList()))
        } finally { bitmap.recycle() }
    }
}

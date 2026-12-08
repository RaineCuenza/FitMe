package com.fitme.app.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.fitme.app.domain.scanner.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.coroutines.coroutineContext
import kotlin.math.exp
import kotlin.math.roundToInt

data class ImageAnalysis(val pieces: List<ScanPiece>, val warning: String?)

fun interface OutfitDetector {
    suspend fun detect(file: File): ImageAnalysis
}

/** Runs only against the local, oriented image. One interpreter at a time bounds native memory. */
class FashionDetector(private val context: Context) : OutfitDetector {
    override suspend fun detect(file: File): ImageAnalysis = withContext(Dispatchers.Default) {
        inference.withLock {
            coroutineContext.ensureActive()
            val source = BitmapFactory.decodeFile(file.path) ?: error("This photo could not be read.")
            val canvas = Bitmap.createBitmap(EDGE, EDGE, Bitmap.Config.ARGB_8888)
            try {
                val scale = EDGE.toDouble() / maxOf(source.width, source.height)
                val width = (source.width * scale).roundToInt().coerceAtLeast(1)
                val height = (source.height * scale).roundToInt().coerceAtLeast(1)
                val left = (EDGE - width) / 2
                val top = (EDGE - height) / 2
                val area = Rect(left, top, left + width, top + height)
                Canvas(canvas).apply {
                    drawColor(Color.rgb(124, 116, 104))
                    drawBitmap(source, null, area, Paint(Paint.FILTER_BITMAP_FLAG))
                }
                val pixels = IntArray(EDGE * EDGE)
                canvas.getPixels(pixels, 0, EDGE, 0, 0, EDGE, EDGE)
                val input = ByteBuffer.allocateDirect(pixels.size * 12).order(ByteOrder.nativeOrder())
                for (pixel in pixels) {
                    input.putFloat((Color.red(pixel) / 255f - .485f) / .229f)
                    input.putFloat((Color.green(pixel) / 255f - .456f) / .224f)
                    input.putFloat((Color.blue(pixel) / 255f - .406f) / .225f)
                }
                input.rewind()
                val model = context.assets.openFd("fashion/yolos-512.tflite").use { asset ->
                    FileInputStream(asset.fileDescriptor).channel.use { channel ->
                        channel.map(FileChannel.MapMode.READ_ONLY, asset.startOffset, asset.declaredLength)
                    }
                }
                val scores = Array(1) { Array(100) { FloatArray(47) } }
                val boxes = Array(1) { Array(100) { FloatArray(4) } }
                Interpreter(model, Interpreter.Options().setNumThreads(2)).use { interpreter ->
                    val tensor = interpreter.getInputTensor(0)
                    require(tensor.shape().contentEquals(intArrayOf(1, EDGE, EDGE, 3)) && tensor.dataType() == DataType.FLOAT32)
                    fun output(name: String, width: Int): Int {
                        val index = (0 until interpreter.outputTensorCount).first { interpreter.getOutputTensor(it).name() == name }
                        val out = interpreter.getOutputTensor(index)
                        require(out.dataType() == DataType.FLOAT32 && out.shape().contentEquals(intArrayOf(1, 100, width)))
                        return index
                    }
                    interpreter.runForMultipleInputsOutputs(arrayOf(input), mapOf(output("logits", 47) to scores, output("boxes", 4) to boxes))
                }
                coroutineContext.ensureActive()
                val warning = PhotoAttributes.quality(pixels, area, EDGE)
                val proposals = scores[0].mapIndexedNotNull { i, logits ->
                    val label = logits.indices.maxBy { logits[it] }
                    val type = GarmentType.modelLabels[label] ?: return@mapIndexedNotNull null
                    val probability = (1 / logits.sumOf { exp((it - logits[label]).toDouble()) }).toFloat()
                    if (probability < .45f) return@mapIndexedNotNull null
                    val (x, y, w, h) = boxes[0][i]
                    fun horizontal(v: Float) = ((v * EDGE - left) / width).toDouble().coerceIn(0.0, 1.0)
                    fun vertical(v: Float) = ((v * EDGE - top) / height).toDouble().coerceIn(0.0, 1.0)
                    val region = BoundingRegion(horizontal(x-w/2), vertical(y-h/2), horizontal(x+w/2), vertical(y+h/2))
                    if (!region.valid()) return@mapIndexedNotNull null
                    val threshold = AutomaticLabels.thresholds[label]
                    ScanPiece("piece-$i", type, region = region, score = probability, source = PieceSource.MODEL,
                        needsConfirmation = warning != null || threshold == null || probability < threshold)
                }.sortedByDescending { it.score }
                val kept = mutableListOf<ScanPiece>()
                for (candidate in proposals) {
                    if (kept.none { it.type == candidate.type && overlap(it.region!!, candidate.region!!) >= .60 }) kept += candidate
                    if (kept.size == 20) break
                }
                val reviewable = kept.filter { it.score!! >= (AutomaticLabels.reviewFloors[it.type.family] ?: Float.POSITIVE_INFINITY) }
                ImageAnalysis(reviewable.map { piece ->
                    piece.copy(color = if (warning == null) PhotoAttributes.color(source, piece.region!!,
                        kept.filter { it !== piece }.mapNotNull { it.region }) else null)
                }, warning)
            } finally { canvas.recycle(); source.recycle() }
        }
    }

    private fun overlap(a: BoundingRegion, b: BoundingRegion): Double {
        val intersection = (minOf(a.right,b.right)-maxOf(a.left,b.left)).coerceAtLeast(0.0) *
            (minOf(a.bottom,b.bottom)-maxOf(a.top,b.top)).coerceAtLeast(0.0)
        return intersection / ((a.right-a.left)*(a.bottom-a.top)+(b.right-b.left)*(b.bottom-b.top)-intersection)
    }

    private companion object {
        const val EDGE = 512
        val inference = Mutex()
    }
}

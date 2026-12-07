package com.fitme.app.data.scanner

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.fitme.app.domain.scanner.BoundingRegion
import kotlin.math.abs

internal object PhotoAttributes {
    fun quality(pixels: IntArray, area: Rect, stride: Int): String? {
        fun luma(i: Int): Int {
            val c = pixels[i]
            return (77 * Color.red(c) + 150 * Color.green(c) + 29 * Color.blue(c)) / 256
        }
        var total = 0L
        var edges = 0L
        var count = 0
        for (y in area.top + 1 until area.bottom - 1 step 3) {
            for (x in area.left + 1 until area.right - 1 step 3) {
                val i = y * stride + x
                val center = luma(i)
                total += center
                edges += abs(4 * center - luma(i-1) - luma(i+1) - luma(i-stride) - luma(i+stride))
                count++
            }
        }
        if (count == 0) return "The outfit occupies too little of the frame. Try a closer photo."
        return when {
            total.toDouble()/count < 37 -> "The photo looks dark. Try better lighting or confirm the items manually."
            total.toDouble()/count > 244 -> "The photo looks overexposed. Check each item or retake it."
            edges.toDouble()/count < 2.2 -> "There is little sharp detail. Try a clearer photo or confirm each item."
            else -> null
        }
    }

    fun color(bitmap: Bitmap, box: BoundingRegion, others: List<BoundingRegion>): String? {
        val counts = mutableMapOf<String, Int>()
        val hsv = FloatArray(3)
        var samples = 0
        for (iy in 0 until 20) for (ix in 0 until 20) {
            val x = box.left + (box.right-box.left) * (.22 + (ix+.5)/20 * .56)
            val y = box.top + (box.bottom-box.top) * (.20 + (iy+.5)/20 * .60)
            if (others.any { x in it.left..it.right && y in it.top..it.bottom }) continue
            val pixel = bitmap.getPixel((x*bitmap.width).toInt().coerceIn(0,bitmap.width-1),
                (y*bitmap.height).toInt().coerceIn(0,bitmap.height-1))
            Color.colorToHSV(pixel, hsv)
            val (h,s,v) = hsv
            val name = when {
                v < .17f -> "Black"
                s < .15f && v > .84f -> "White"
                s < .18f -> "Gray"
                h in 23f..57f && s < .40f && v > .58f -> "Beige"
                h in 8f..48f && v < .64f -> "Brown"
                h in 47f..79f && v < .62f -> "Olive"
                h < 16 || h >= 345 -> if (v > .72 && s < .55) "Pink" else "Red"
                h < 46 -> "Orange"
                h < 67 -> "Yellow"
                h < 163 -> "Green"
                h < 196 -> "Teal"
                h < 257 -> if (v < .45f) "Navy" else "Blue"
                h < 310 -> "Purple"
                else -> "Pink"
            }
            counts[name] = (counts[name] ?: 0) + 1
            samples++
        }
        return counts.maxByOrNull { it.value }?.takeIf { samples >= 60 && it.value >= samples * .55 }?.key
    }
}

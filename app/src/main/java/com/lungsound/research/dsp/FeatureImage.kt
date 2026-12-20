package com.lungsound.research.dsp

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

data class FeatureImage(
    val rgb: FloatArray,
    val bitmap: Bitmap,
    val gpuMillis: Long,
    val postMillis: Long,
    val renderer: String,
    val percentileLowDb: Float,
    val percentileHighDb: Float,
) {
    val totalMillis: Long get() = gpuMillis + postMillis
    val width: Int get() = GammatoneSpec.IMAGE_SIZE
    val height: Int get() = GammatoneSpec.IMAGE_SIZE
}

/**
 * Converts the GPU gammatone energies (64 x 999) into the frozen 224 x 224 Parula input image.
 * Deterministic CPU post-processing; the expensive STFT/filterbank work happens on the GPU.
 */
object FeatureImageFactory {
    fun create(
        rawGammatone: FloatArray,
        renderer: String,
        gpuMillis: Long,
        postStartNanos: Long = System.nanoTime(),
    ): FeatureImage {
        require(rawGammatone.size == GammatoneSpec.BAND_COUNT * GammatoneSpec.FRAME_COUNT) {
            "Expected ${GammatoneSpec.BAND_COUNT * GammatoneSpec.FRAME_COUNT} energies, " +
                "got ${rawGammatone.size}"
        }

        val count = rawGammatone.size
        val db = FloatArray(count)
        for (i in 0 until count) {
            db[i] = (10.0 * log10((rawGammatone[i].coerceAtLeast(0.0f) + GammatoneSpec.DB_EPSILON)))
                .toFloat()
        }
        val sorted = db.copyOf()
        sorted.sort()
        val lowIndex = ((GammatoneSpec.PERCENTILE_LOW / 100.0) * (count - 1))
            .roundToInt().coerceIn(0, count - 1)
        val highIndex = ((GammatoneSpec.PERCENTILE_HIGH / 100.0) * (count - 1))
            .roundToInt().coerceIn(0, count - 1)
        var lowDb = sorted[lowIndex]
        var highDb = sorted[highIndex]
        if (!lowDb.isFinite()) lowDb = -120f
        if (!highDb.isFinite()) highDb = 0f
        if (highDb - lowDb < 1e-3f) highDb = lowDb + 1e-3f

        val span = highDb - lowDb
        val normalized = FloatArray(count) { i ->
            ((db[i] - lowDb) / span).coerceIn(0f, 1f)
        }

        val size = GammatoneSpec.IMAGE_SIZE
        val rgb = FloatArray(size * size * 3)
        val pixels = IntArray(size * size)
        val lastFrame = (GammatoneSpec.FRAME_COUNT - 1).toDouble()
        val lastBand = (GammatoneSpec.BAND_COUNT - 1).toDouble()

        for (row in 0 until size) {
            // Row 0 is the top/high-frequency edge; row 223 is 100 Hz.
            val bandCoord = (1.0 - row.toDouble() / (size - 1)) * lastBand
            for (col in 0 until size) {
                val frameCoord = col.toDouble() / (size - 1) * lastFrame
                val value = bilinearSample(normalized, bandCoord, frameCoord)
                val lutIndex = (value * 255f).roundToInt().coerceIn(0, 255)
                val color = Parula.lut[lutIndex]
                val offset = (row * size + col) * 3
                rgb[offset] = color[0]
                rgb[offset + 1] = color[1]
                rgb[offset + 2] = color[2]
                pixels[row * size + col] = Color.rgb(
                    (color[0] * 255f).roundToInt().coerceIn(0, 255),
                    (color[1] * 255f).roundToInt().coerceIn(0, 255),
                    (color[2] * 255f).roundToInt().coerceIn(0, 255),
                )
            }
        }
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        val postMillis = (System.nanoTime() - postStartNanos) / 1_000_000
        return FeatureImage(
            rgb = rgb,
            bitmap = bitmap,
            gpuMillis = gpuMillis,
            postMillis = postMillis,
            renderer = renderer,
            percentileLowDb = lowDb,
            percentileHighDb = highDb,
        )
    }

    private fun bilinearSample(data: FloatArray, band: Double, frame: Double): Float {
        val b0 = floor(band).toInt().coerceIn(0, GammatoneSpec.BAND_COUNT - 1)
        val f0 = floor(frame).toInt().coerceIn(0, GammatoneSpec.FRAME_COUNT - 1)
        val b1 = (b0 + 1).coerceAtMost(GammatoneSpec.BAND_COUNT - 1)
        val f1 = (f0 + 1).coerceAtMost(GammatoneSpec.FRAME_COUNT - 1)
        val bf = (band - b0).toFloat()
        val ff = (frame - f0).toFloat()
        val v00 = data[b0 * GammatoneSpec.FRAME_COUNT + f0]
        val v01 = data[b0 * GammatoneSpec.FRAME_COUNT + f1]
        val v10 = data[b1 * GammatoneSpec.FRAME_COUNT + f0]
        val v11 = data[b1 * GammatoneSpec.FRAME_COUNT + f1]
        val top = v00 + (v01 - v00) * ff
        val bottom = v10 + (v11 - v10) * ff
        return top + (bottom - top) * bf
    }
}

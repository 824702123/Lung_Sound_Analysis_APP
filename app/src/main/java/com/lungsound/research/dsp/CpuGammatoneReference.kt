package com.lungsound.research.dsp

import kotlin.math.cos
import kotlin.math.sin

/**
 * CPU reference implementation of the same gammatone energy matrix. It is intentionally not used
 * in normal analysis (the product requirement is GPU extraction); it exists for unit tests/golden
 * comparisons and diagnostics on devices where compute shaders are being validated.
 */
object CpuGammatoneReference {
    fun energies(samples: FloatArray): FloatArray {
        require(samples.size == GammatoneSpec.SEGMENT_SAMPLES)
        val filterBank = GammatoneSpec.filterBank
        val output = FloatArray(GammatoneSpec.BAND_COUNT * GammatoneSpec.FRAME_COUNT)
        val re = DoubleArray(GammatoneSpec.FFT_SIZE)
        val im = DoubleArray(GammatoneSpec.FFT_SIZE)
        val power = DoubleArray(GammatoneSpec.SPECTRUM_BINS)
        val window = DoubleArray(GammatoneSpec.WINDOW_SAMPLES) { i ->
            0.5 - 0.5 * cos(2.0 * Math.PI * i / (GammatoneSpec.WINDOW_SAMPLES - 1))
        }
        for (frame in 0 until GammatoneSpec.FRAME_COUNT) {
            java.util.Arrays.fill(re, 0.0)
            java.util.Arrays.fill(im, 0.0)
            val start = frame * GammatoneSpec.HOP_SAMPLES
            for (i in 0 until GammatoneSpec.WINDOW_SAMPLES) {
                re[i] = samples[start + i] * window[i]
            }
            fft(re, im)
            for (k in 0 until GammatoneSpec.SPECTRUM_BINS) {
                power[k] = re[k] * re[k] + im[k] * im[k]
            }
            for (band in 0 until GammatoneSpec.BAND_COUNT) {
                var energy = 0.0
                val row = band * GammatoneSpec.SPECTRUM_BINS
                for (k in 0 until GammatoneSpec.SPECTRUM_BINS) {
                    energy += power[k] * filterBank[row + k]
                }
                output[band * GammatoneSpec.FRAME_COUNT + frame] = energy.toFloat()
            }
        }
        return output
    }

    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                var tmp = re[i]
                re[i] = re[j]
                re[j] = tmp
                tmp = im[i]
                im[i] = im[j]
                im[j] = tmp
            }
        }
        var len = 2
        while (len <= n) {
            val angle = -2.0 * Math.PI / len
            val wLenRe = cos(angle)
            val wLenIm = sin(angle)
            var i = 0
            while (i < n) {
                var wRe = 1.0
                var wIm = 0.0
                for (k in 0 until len / 2) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + len / 2] * wRe - im[i + k + len / 2] * wIm
                    val vIm = re[i + k + len / 2] * wIm + im[i + k + len / 2] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + len / 2] = uRe - vRe
                    im[i + k + len / 2] = uIm - vIm
                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}

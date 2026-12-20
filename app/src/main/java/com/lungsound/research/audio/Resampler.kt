package com.lungsound.research.audio

import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Band-limited windowed-sinc resampler used for local audio files. The D2 Bluetooth path is
 * already 8 kHz and bypasses this class.
 */
object Resampler {
    private const val PHASES = 128
    private const val HALF_TAPS = 16
    private const val TAPS = HALF_TAPS * 2
    private const val KAISER_BETA = 8.0

    fun resample(input: FloatArray, sourceRate: Int, targetRate: Int = 8_000): FloatArray {
        require(sourceRate > 0 && targetRate > 0)
        if (sourceRate == targetRate) return input.copyOf()
        if (input.isEmpty()) return FloatArray(0)

        val outputLength = floor(input.size.toDouble() * targetRate / sourceRate).toInt()
        if (outputLength <= 0) return FloatArray(0)

        val cutoff = 0.92 * min(1.0, targetRate.toDouble() / sourceRate)
        val kernels = buildKernels(cutoff)
        val output = FloatArray(outputLength)
        val ratio = sourceRate.toDouble() / targetRate
        for (i in 0 until outputLength) {
            val position = i * ratio
            val base = floor(position).toInt()
            val frac = position - base
            var phase = (frac * PHASES).roundToInt()
            var shift = 0
            if (phase == PHASES) {
                phase = 0
                shift = 1
            }
            val kernel = kernels[phase]
            var acc = 0.0
            for (tap in 0 until TAPS) {
                val tapOffset = tap - HALF_TAPS + 1
                val inputIndex = base + tapOffset + shift
                if (inputIndex in input.indices) {
                    acc += input[inputIndex] * kernel[tap]
                }
            }
            output[i] = acc.toFloat()
        }
        return output
    }

    private fun buildKernels(cutoff: Double): Array<DoubleArray> {
        val kernels = Array(PHASES) { DoubleArray(TAPS) }
        for (phase in 0 until PHASES) {
            val frac = phase.toDouble() / PHASES
            var sum = 0.0
            for (tap in 0 until TAPS) {
                val distance = (tap - HALF_TAPS + 1) - frac
                val sinc = if (kotlin.math.abs(distance) < 1e-12) {
                    2.0 * cutoff
                } else {
                    sin(2.0 * Math.PI * cutoff * distance) / (Math.PI * distance)
                }
                val window = kaiser(distance, HALF_TAPS.toDouble())
                val value = sinc * window
                kernels[phase][tap] = value
                sum += value
            }
            if (sum != 0.0) {
                for (tap in 0 until TAPS) kernels[phase][tap] /= sum
            }
        }
        return kernels
    }

    private fun kaiser(x: Double, halfWidth: Double): Double {
        val ratio = x / halfWidth
        if (ratio <= -1.0 || ratio >= 1.0) return 0.0
        val arg = KAISER_BETA * kotlin.math.sqrt(1.0 - ratio * ratio)
        return besselI0(arg) / besselI0(KAISER_BETA)
    }

    private fun besselI0(x: Double): Double {
        var sum = 1.0
        var term = 1.0
        val half = x / 2.0
        for (k in 1..32) {
            term *= (half / k) * (half / k)
            sum += term
            if (term < 1e-12 * sum) break
        }
        return sum
    }
}

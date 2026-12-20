package com.lungsound.research.dsp

import kotlin.math.log10
import kotlin.math.pow

/**
 * Frozen feature contract. Any real model trained for this app must use exactly these
 * parameters (also documented in docs/feature-spec.md).
 */
object GammatoneSpec {
    const val SAMPLE_RATE = 8_000
    const val CHANNELS = 1
    const val SEGMENT_SECONDS = 10
    const val SEGMENT_SAMPLES = SAMPLE_RATE * SEGMENT_SECONDS // 80_000
    const val WINDOW_MS = 20
    const val HOP_MS = 10
    const val WINDOW_SAMPLES = SAMPLE_RATE * WINDOW_MS / 1000 // 160
    const val HOP_SAMPLES = SAMPLE_RATE * HOP_MS / 1000 // 80
    const val FFT_SIZE = 512
    const val FRAME_COUNT = 1 + (SEGMENT_SAMPLES - WINDOW_SAMPLES) / HOP_SAMPLES // 999
    const val BAND_COUNT = 64
    const val FC_MIN_HZ = 100.0
    const val FC_MAX_HZ = 2000.0
    const val FILTER_ORDER = 4
    const val IMAGE_SIZE = 224
    const val PERCENTILE_LOW = 1.0
    const val PERCENTILE_HIGH = 99.0
    const val DB_EPSILON = 1e-12
    const val SPECTRUM_BINS = FFT_SIZE / 2 + 1

    fun erbRate(hz: Double): Double = 21.4 * log10(1.0 + 4.37 * hz / 1000.0)

    fun erbInverse(erb: Double): Double =
        (10.0.pow(erb / 21.4) - 1.0) * 1000.0 / 4.37

    fun bandwidthHz(centerHz: Double): Double =
        1.019 * 24.7 * (1.0 + 4.37 * centerHz / 1000.0)

    /**
     * 64 center frequencies equally spaced on the ERB scale, inclusive of 100 and 2000 Hz.
     */
    val centerFrequencies: DoubleArray by lazy {
        val low = erbRate(FC_MIN_HZ)
        val high = erbRate(FC_MAX_HZ)
        DoubleArray(BAND_COUNT) { i ->
            val t = i.toDouble() / (BAND_COUNT - 1)
            erbInverse(low + (high - low) * t)
        }
    }

    /**
     * 64 x 257 weights for a fourth-order gammatone magnitude response.
     * Each row is normalized so its sum is 1; weights outside 100..2000 Hz are zero.
     */
    val filterBank: FloatArray by lazy {
        val out = FloatArray(BAND_COUNT * SPECTRUM_BINS)
        val binHz = SAMPLE_RATE.toDouble() / FFT_SIZE
        for (band in 0 until BAND_COUNT) {
            val fc = centerFrequencies[band]
            val bw = bandwidthHz(fc)
            var sum = 0.0
            val row = DoubleArray(SPECTRUM_BINS)
            for (bin in 0 until SPECTRUM_BINS) {
                val f = bin * binHz
                if (f >= FC_MIN_HZ && f <= FC_MAX_HZ) {
                    val d = (f - fc) / bw
                    // |H(f)| for a 4th-order gammatone: (1 + (df/b)^2)^(-2).
                    val mag = 1.0 / (1.0 + d * d).pow(2)
                    row[bin] = mag
                    sum += mag
                }
            }
            if (sum <= 0.0) {
                // Defensive fallback (cannot happen for the frozen parameters).
                val nearest = (fc / binHz).toInt().coerceIn(0, SPECTRUM_BINS - 1)
                row[nearest] = 1.0
                sum = 1.0
            }
            for (bin in 0 until SPECTRUM_BINS) {
                out[band * SPECTRUM_BINS + bin] = (row[bin] / sum).toFloat()
            }
        }
        out
    }

    fun describe(): String =
        "8 kHz mono · 10 s · ${WINDOW_MS} ms Hann (${WINDOW_SAMPLES} samples) · " +
            "${HOP_MS} ms hop · $FRAME_COUNT frames · FFT $FFT_SIZE · " +
            "$BAND_COUNT gammatone bands ${FC_MIN_HZ.toInt()}–${FC_MAX_HZ.toInt()} Hz · " +
            "224×224 Parula"
}

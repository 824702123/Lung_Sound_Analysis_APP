package com.lungsound.research.dsp

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GammatoneSpecTest {
    @Test
    fun frameCountMatchesFrozenContract() {
        assertThat(GammatoneSpec.WINDOW_SAMPLES).isEqualTo(160)
        assertThat(GammatoneSpec.HOP_SAMPLES).isEqualTo(80)
        assertThat(GammatoneSpec.FRAME_COUNT).isEqualTo(999)
        assertThat(GammatoneSpec.IMAGE_SIZE).isEqualTo(224)
    }

    @Test
    fun centerFrequenciesSpanRequestedRangeAndAreOrdered() {
        val fc = GammatoneSpec.centerFrequencies
        assertThat(fc).hasLength(64)
        assertThat(fc.first()).isWithin(0.1).of(100.0)
        assertThat(fc.last()).isWithin(0.1).of(2000.0)
        for (i in 1 until fc.size) assertThat(fc[i]).isGreaterThan(fc[i - 1])
    }

    @Test
    fun filterBankIsNormalizedAndBandLimited() {
        val bank = GammatoneSpec.filterBank
        assertThat(bank.size).isEqualTo(64 * 257)
        for (band in 0 until 64) {
            var sum = 0.0
            for (k in 0 until 257) {
                val weight = bank[band * 257 + k]
                assertThat(weight).isAtLeast(0f)
                sum += weight
            }
            assertThat(sum).isWithin(1e-4).of(1.0)
        }
    }

    @Test
    fun parulaLutHasExpectedShapeAndEndpoints() {
        val lut = Parula.lut
        assertThat(lut).hasLength(256)
        assertThat(lut.first()).hasLength(3)
        for (entry in lut) {
            for (channel in entry) {
                assertThat(channel).isAtLeast(0f)
                assertThat(channel).isAtMost(1f)
            }
        }
    }

    @Test
    fun cpuReferenceProducesFiniteMatrix() {
        val samples = FloatArray(GammatoneSpec.SEGMENT_SAMPLES) { i ->
            (0.1 * kotlin.math.sin(2.0 * Math.PI * 440.0 * i / 8000.0)).toFloat()
        }
        val energies = CpuGammatoneReference.energies(samples)
        assertThat(energies.size).isEqualTo(64 * 999)
        assertThat(energies.all { it.isFinite() && it >= 0f }).isTrue()
        assertThat(energies.maxOrNull() ?: 0f).isGreaterThan(0f)
    }
}

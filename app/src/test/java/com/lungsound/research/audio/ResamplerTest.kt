package com.lungsound.research.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ResamplerTest {
    @Test
    fun identityRateCopiesInput() {
        val input = floatArrayOf(0.1f, -0.2f, 0.3f)
        val output = Resampler.resample(input, 8_000, 8_000)
        assertThat(output).isEqualTo(input)
    }

    @Test
    fun durationIsPreservedForCommonRates() {
        val input = FloatArray(48_000) { kotlin.math.sin(it * 0.01).toFloat() }
        val output = Resampler.resample(input, 48_000, 8_000)
        assertThat(output.size).isEqualTo(8_000)
    }

    @Test
    fun dcLevelIsPreserved() {
        val input = FloatArray(4_410) { 0.25f }
        val output = Resampler.resample(input, 44_100, 8_000)
        val middle = output.drop(100).dropLast(100)
        val mean = middle.average()
        assertThat(mean).isWithin(0.01).of(0.25)
    }
}

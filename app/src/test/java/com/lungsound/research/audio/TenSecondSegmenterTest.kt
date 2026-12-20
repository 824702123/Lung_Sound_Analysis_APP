package com.lungsound.research.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TenSecondSegmenterTest {
    private val segment = 80_000

    @Test
    fun emitsOnlyCompleteWindows() {
        val segmenter = TenSecondSegmenter(segment)
        val input = FloatArray(segment * 2 + 321) { it.toFloat() }
        val windows = segmenter.feed(input)
        assertThat(windows).hasSize(2)
        assertThat(windows[0]).hasLength(segment)
        assertThat(windows[0][0]).isEqualTo(0f)
        assertThat(windows[1][0]).isEqualTo(segment.toFloat())
        assertThat(segmenter.bufferedSamples()).isEqualTo(321)
    }

    @Test
    fun handlesArbitraryChunkBoundaries() {
        val segmenter = TenSecondSegmenter(segment)
        var completed = 0
        val chunk = FloatArray(3_001)
        val iterations = segment * 3 / chunk.size + 2
        repeat(iterations) {
            completed += segmenter.feed(chunk).size
        }
        assertThat(completed).isEqualTo(3)
        val expectedRemainder = (iterations.toLong() * chunk.size % segment).toInt()
        assertThat(segmenter.bufferedSamples()).isEqualTo(expectedRemainder)
    }

    @Test
    fun resetDropsPartialWindow() {
        val segmenter = TenSecondSegmenter(segment)
        segmenter.feed(FloatArray(100))
        segmenter.reset()
        assertThat(segmenter.bufferedSamples()).isEqualTo(0)
    }
}

package com.lungsound.research.audio

/** Splits a continuous 8 kHz mono stream into complete, non-overlapping 10 s windows. */
class TenSecondSegmenter(
    private val samplesPerSegment: Int = 80_000,
) {
    private val buffer = FloatArray(samplesPerSegment)
    private var size = 0

    /** Adds samples and returns every complete segment produced by this call. */
    fun feed(samples: FloatArray, offset: Int = 0, length: Int = samples.size - offset): List<FloatArray> {
        require(offset >= 0 && length >= 0 && offset + length <= samples.size)
        val completed = ArrayList<FloatArray>()
        var cursor = offset
        var remaining = length
        while (remaining > 0) {
            val copy = minOf(remaining, samplesPerSegment - size)
            samples.copyInto(buffer, size, cursor, cursor + copy)
            size += copy
            cursor += copy
            remaining -= copy
            if (size == samplesPerSegment) {
                completed.add(buffer.copyOf())
                size = 0
            }
        }
        return completed
    }

    fun bufferedSamples(): Int = size

    fun reset() {
        size = 0
    }
}

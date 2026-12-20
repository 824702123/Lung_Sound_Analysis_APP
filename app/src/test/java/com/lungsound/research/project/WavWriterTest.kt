package com.lungsound.research.project

import com.google.common.truth.Truth.assertThat
import com.lungsound.research.audio.WavDecoder
import org.junit.Test
import java.io.File
import kotlin.math.sin

class WavWriterTest {
    @Test
    fun writesTenSecondsOfMonoPcm16At8k() {
        val file = File.createTempFile("lung-wav-", ".wav")
        try {
            val samples = FloatArray(80_000) { sin(it * 0.01).toFloat() * 0.5f }
            WavWriter.writePcm16(file, samples)
            val info = WavDecoder.readFileInfo(file)
            assertThat(info.sampleRate).isEqualTo(8_000)
            assertThat(info.channels).isEqualTo(1)
            assertThat(info.bitsPerSample).isEqualTo(16)
            assertThat(info.frameCount).isEqualTo(80_000)
        } finally {
            file.delete()
        }
    }
}

package com.lungsound.research.project

import java.io.File
import java.io.FileOutputStream

/** Writes mono PCM16 WAV; used for project recordings. */
object WavWriter {
    fun writePcm16(file: File, samples: FloatArray, sampleRate: Int = 8_000) {
        file.parentFile?.mkdirs()
        val dataSize = samples.size * 2
        FileOutputStream(file).use { out ->
            out.write(ascii("RIFF"))
            out.writeIntLE(36 + dataSize)
            out.write(ascii("WAVE"))
            out.write(ascii("fmt "))
            out.writeIntLE(16)
            out.writeShortLE(1) // PCM
            out.writeShortLE(1) // mono
            out.writeIntLE(sampleRate)
            out.writeIntLE(sampleRate * 2)
            out.writeShortLE(2)
            out.writeShortLE(16)
            out.write(ascii("data"))
            out.writeIntLE(dataSize)
            val buffer = ByteArray(8192)
            var pos = 0
            while (pos < samples.size) {
                var bytes = 0
                while (pos < samples.size && bytes + 2 <= buffer.size) {
                    val value = (samples[pos].coerceIn(-1f, 1f) * 32767f).toInt()
                    buffer[bytes++] = (value and 0xff).toByte()
                    buffer[bytes++] = ((value shr 8) and 0xff).toByte()
                    pos++
                }
                out.write(buffer, 0, bytes)
            }
        }
    }

    private fun String.asciiBytes(): ByteArray = toByteArray(Charsets.US_ASCII)
    private fun ascii(value: String): ByteArray = value.asciiBytes()
    private fun java.io.OutputStream.writeIntLE(value: Int) {
        write(value and 0xff)
        write((value shr 8) and 0xff)
        write((value shr 16) and 0xff)
        write((value shr 24) and 0xff)
    }

    private fun java.io.OutputStream.writeShortLE(value: Int) {
        write(value and 0xff)
        write((value shr 8) and 0xff)
    }
}

package com.lungsound.research.audio

import android.content.Context
import android.net.Uri
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class DecodedAudio(
    val samples: FloatArray,
    val sampleRate: Int,
    val sourceName: String,
)

data class WavInfo(
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val frameCount: Int,
)

/** PCM WAV reader supporting 8/16/24/32-bit integer PCM and 32-bit float. */
object WavDecoder {
    private const val MAX_FILE_BYTES = 120 * 1024 * 1024

    fun decode(context: Context, uri: Uri, displayName: String): DecodedAudio {
        val stream = context.contentResolver.openInputStream(uri)
            ?: error("无法打开音频文件")
        stream.use { input ->
            val bytes = readCapped(input, MAX_FILE_BYTES)
            if (bytes.size < 44) error("WAV 文件过短或已损坏")
            return parse(bytes, displayName)
        }
    }

    fun decodeFile(file: File, displayName: String): DecodedAudio {
        file.inputStream().use { input ->
            val bytes = readCapped(input, MAX_FILE_BYTES)
            if (bytes.size < 44) error("WAV 文件过短或已损坏")
            return parse(bytes, displayName)
        }
    }

    /** Reads only the WAV header/chunk metadata; safe for scanning thousands of files. */
    fun readFileInfo(file: File): WavInfo {
        RandomAccessFile(file, "r").use { raf ->
            val fileLength = raf.length()
            if (fileLength < 44) error("WAV 文件过短或已损坏")
            val header = ByteArray(12)
            raf.readFully(header)
            if (!header.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()) ||
                !header.copyOfRange(8, 12).contentEquals("WAVE".toByteArray())
            ) {
                error("不是 RIFF/WAV 文件")
            }
            var format = -1
            var channels = 1
            var sampleRate = 0
            var bitsPerSample = 16
            while (raf.filePointer + 8 <= fileLength) {
                val chunkId = ByteArray(4)
                raf.readFully(chunkId)
                val chunkSize = readIntLe(raf).toLong() and 0xffffffffL
                val dataStart = raf.filePointer
                when (String(chunkId, Charsets.US_ASCII)) {
                    "fmt " -> {
                        if (chunkSize < 16) error("WAV fmt 块过短")
                        format = readShortLe(raf)
                        channels = readShortLe(raf)
                        sampleRate = readIntLe(raf)
                        raf.skipBytes(6)
                        bitsPerSample = readShortLe(raf)
                        if (format == 0xFFFE && chunkSize >= 40) {
                            raf.skipBytes(8)
                            format = readShortLe(raf)
                        }
                    }
                    "data" -> {
                        if (format != 1 && format != 3) {
                            error("仅支持 PCM 或 32 位浮点 WAV（format=$format）")
                        }
                        if (sampleRate <= 0 || channels <= 0 || bitsPerSample <= 0) {
                            error("WAV 采样参数非法")
                        }
                        val bytesPerSample = ((bitsPerSample + 7) / 8).coerceAtLeast(1)
                        val frameBytes = bytesPerSample * channels
                        val frames = (chunkSize / frameBytes).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                        if (frames <= 0) error("WAV 没有有效样本")
                        return WavInfo(sampleRate, channels, bitsPerSample, frames)
                    }
                }
                val next = dataStart + chunkSize + (chunkSize and 1L)
                if (next <= dataStart || next > fileLength) break
                raf.seek(next)
            }
            error("WAV 缺少音频数据")
        }
    }

    private fun readIntLe(raf: RandomAccessFile): Int {
        return (raf.readUnsignedByte()) or
            (raf.readUnsignedByte() shl 8) or
            (raf.readUnsignedByte() shl 16) or
            (raf.readUnsignedByte() shl 24)
    }

    private fun readShortLe(raf: RandomAccessFile): Int {
        return raf.readUnsignedByte() or (raf.readUnsignedByte() shl 8)
    }

    fun isWav(context: Context, uri: Uri): Boolean {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val header = ByteArray(12)
                var read = 0
                while (read < header.size) {
                    val n = input.read(header, read, header.size - read)
                    if (n < 0) break
                    read += n
                }
                read == 12 &&
                    header[0] == 'R'.code.toByte() &&
                    header[1] == 'I'.code.toByte() &&
                    header[2] == 'F'.code.toByte() &&
                    header[3] == 'F'.code.toByte() &&
                    header[8] == 'W'.code.toByte() &&
                    header[9] == 'A'.code.toByte() &&
                    header[10] == 'V'.code.toByte() &&
                    header[11] == 'E'.code.toByte()
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun parse(bytes: ByteArray, displayName: String): DecodedAudio {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (buffer.int != 0x46464952) error("不是 RIFF/WAV 文件")
        buffer.int
        if (buffer.int != 0x45564157) error("不是 RIFF/WAV 文件")

        var format = -1
        var channels = 1
        var sampleRate = 0
        var bitsPerSample = 16
        var dataOffset = -1
        var dataSize = 0

        while (buffer.remaining() >= 8) {
            val chunkId = buffer.int
            val chunkSize = buffer.int
            if (chunkSize < 0) error("WAV 块长度非法")
            val chunkStart = buffer.position()
            when (chunkId) {
                0x20746d66 -> { // "fmt "
                    if (chunkSize < 16) error("WAV fmt 块过短")
                    format = buffer.short.toInt() and 0xffff
                    channels = buffer.short.toInt() and 0xffff
                    sampleRate = buffer.int
                    buffer.int // byte rate
                    buffer.short // block align
                    bitsPerSample = buffer.short.toInt() and 0xffff
                    if (format == 0xFFFE && chunkSize >= 40) {
                        // WAVE_FORMAT_EXTENSIBLE: actual format is the first two GUID bytes.
                        buffer.short // cbSize
                        buffer.short // valid bits
                        buffer.int // channel mask
                        format = buffer.short.toInt() and 0xffff
                    }
                }
                0x61746164 -> { // "data"
                    dataOffset = chunkStart
                    dataSize = chunkSize.coerceAtMost(buffer.remaining())
                }
            }
            val next = chunkStart + chunkSize + (chunkSize and 1)
            if (next <= chunkStart || next > bytes.size) break
            buffer.position(next)
        }

        if (dataOffset < 0 || dataSize <= 0) error("WAV 缺少音频数据")
        if (sampleRate <= 0 || channels <= 0) error("WAV 采样参数非法")
        if (format != 1 && format != 3) error("仅支持 PCM 或 32 位浮点 WAV（format=$format）")

        val bytesPerSample = ((bitsPerSample + 7) / 8).coerceAtLeast(1)
        val frameBytes = bytesPerSample * channels
        if (frameBytes <= 0) error("WAV 参数非法")
        val frames = dataSize / frameBytes
        if (frames <= 0) error("WAV 没有有效样本")
        val maxFrames = 10 * 60 * sampleRate
        if (frames > maxFrames) error("音频超过 10 分钟上限")

        val samples = FloatArray(frames)
        buffer.position(dataOffset)
        for (frame in 0 until frames) {
            var mixed = 0.0f
            for (ch in 0 until channels) {
                mixed += readSample(buffer, format, bitsPerSample)
            }
            samples[frame] = (mixed / channels).coerceIn(-1.0f, 1.0f)
        }
        return DecodedAudio(samples = samples, sampleRate = sampleRate, sourceName = displayName)
    }

    private fun readSample(buffer: ByteBuffer, format: Int, bits: Int): Float {
        return if (format == 3) {
            if (bits != 32) error("仅支持 32 位浮点 WAV")
            buffer.float.coerceIn(-1.0f, 1.0f)
        } else {
            when (bits) {
                8 -> ((buffer.get().toInt() and 0xff) - 128) / 128.0f
                16 -> buffer.short / 32768.0f
                24 -> {
                    val b0 = buffer.get().toInt() and 0xff
                    val b1 = buffer.get().toInt() and 0xff
                    val b2 = buffer.get().toInt() and 0xff
                    var value = b0 or (b1 shl 8) or (b2 shl 16)
                    if ((value and 0x800000) != 0) value = value or -0x1000000
                    value / 8388608.0f
                }
                32 -> (buffer.int / 2147483648.0f).coerceIn(-1.0f, 1.0f)
                else -> error("不支持的 WAV 位深：$bits")
            }
        }
    }

    private fun readCapped(input: InputStream, max: Int): ByteArray {
        val data = DataInputStream(input)
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val read = data.read(chunk)
            if (read < 0) break
            total += read
            if (total > max) error("音频文件超过 120 MB 上限")
            out.write(chunk, 0, read)
        }
        return out.toByteArray()
    }
}

package com.lungsound.research.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/** Decodes compressed audio into mono float PCM at the source sample rate. */
object MediaAudioDecoder {
    private const val MAX_SECONDS = 600

    fun decode(context: Context, uri: Uri, displayName: String): DecodedAudio {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            } ?: error("无法打开音频文件")

            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) error("文件中没有可解码的音轨")
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: error("缺少音频格式")
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val inputChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            if (sampleRate <= 0) error("采样率非法")

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val builder = FloatBuilder(initialCapacity = sampleRate * 20)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var outputChannels = inputChannels
            var isFloatOutput = false
            var totalFrames = 0L
            var timeoutRetries = 0

            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inBuffer = codec.getInputBuffer(inIndex) ?: error("解码输入缓冲为空")
                        inBuffer.clear()
                        val sampleSize = extractor.readSampleData(inBuffer, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(
                                inIndex, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(
                                inIndex, 0, sampleSize, extractor.sampleTime, 0,
                            )
                            extractor.advance()
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIndex >= 0 -> {
                        timeoutRetries = 0
                        if (info.size > 0) {
                            val outFormat = codec.outputFormat
                            outputChannels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                .coerceAtLeast(1)
                            isFloatOutput = if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING) ==
                                    android.media.AudioFormat.ENCODING_PCM_FLOAT
                            } else {
                                false
                            }
                            val outBuffer = codec.getOutputBuffer(outIndex) ?: error("解码输出缓冲为空")
                            outBuffer.position(info.offset)
                            outBuffer.limit(info.offset + info.size)
                            outBuffer.order(ByteOrder.LITTLE_ENDIAN)
                            val frames = appendPcm(
                                builder, outBuffer, outputChannels, isFloatOutput,
                            )
                            totalFrames += frames
                            if (totalFrames > MAX_SECONDS.toLong() * sampleRate) {
                                error("音频超过 10 分钟上限")
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFormat = codec.outputFormat
                        outputChannels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            .coerceAtLeast(1)
                        isFloatOutput = if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING) ==
                                android.media.AudioFormat.ENCODING_PCM_FLOAT
                        } else {
                            false
                        }
                    }
                    outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        timeoutRetries++
                        if (timeoutRetries > 500) error("音频解码超时")
                    }
                }
            }
            val samples = builder.toArray()
            if (samples.isEmpty()) error("音频解码后没有有效样本")
            return DecodedAudio(samples, sampleRate, displayName)
        } catch (t: Throwable) {
            if (t is OutOfMemoryError) throw t
            throw IllegalStateException("音频解码失败：${t.message ?: t.javaClass.simpleName}", t)
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            try {
                codec?.release()
            } catch (_: Exception) {
            }
            extractor.release()
        }
    }

    private fun appendPcm(
        builder: FloatBuilder,
        buffer: ByteBuffer,
        channels: Int,
        floatingPoint: Boolean,
    ): Int {
        val bytesPerSample = if (floatingPoint) 4 else 2
        val frameBytes = bytesPerSample * channels
        if (frameBytes <= 0) return 0
        val frames = buffer.remaining() / frameBytes
        for (frame in 0 until frames) {
            var mixed = 0.0f
            for (channel in 0 until channels) {
                val sample = if (floatingPoint) {
                    buffer.float.coerceIn(-1f, 1f)
                } else {
                    buffer.short / 32768.0f
                }
                mixed += sample
            }
            builder.add(mixed / channels)
        }
        return frames
    }

    private class FloatBuilder(initialCapacity: Int) {
        private var data = FloatArray(max(1024, initialCapacity))
        private var size = 0

        fun add(value: Float) {
            if (size == data.size) {
                data = data.copyOf((data.size * 1.6).toInt().coerceAtLeast(data.size + 16))
            }
            data[size++] = value
        }

        fun toArray(): FloatArray = data.copyOf(size)
    }
}

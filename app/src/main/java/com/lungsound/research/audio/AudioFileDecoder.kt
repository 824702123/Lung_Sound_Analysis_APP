package com.lungsound.research.audio

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns

object AudioFileDecoder {
    fun displayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) {
                    return cursor.getString(index) ?: "未命名音频"
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "未命名音频"
    }

    /**
     * Decodes to mono float PCM and resamples to 8 kHz. Long files are capped by the decoders.
     */
    fun decodeToModelRate(context: Context, uri: Uri, name: String? = null): DecodedAudio {
        val displayName = name ?: displayName(context, uri)
        val decoded = if (WavDecoder.isWav(context, uri)) {
            WavDecoder.decode(context, uri, displayName)
        } else {
            MediaAudioDecoder.decode(context, uri, displayName)
        }
        val samples = Resampler.resample(decoded.samples, decoded.sampleRate, 8_000)
        return DecodedAudio(samples = samples, sampleRate = 8_000, sourceName = decoded.sourceName)
    }
}

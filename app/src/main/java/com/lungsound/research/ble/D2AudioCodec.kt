package com.lungsound.research.ble

import java.util.UUID

/**
 * Recovered Mintti Smartho-D2 audio protocol.
 *
 * Source: decompiled official Android SDK classes `BleConstants`, `BleManager`, and the
 * 158-byte audio handler. Only interoperability facts are reproduced here; no vendor code is
 * bundled.
 */
object D2AudioCodec {
    val DATA_SERVICE_UUID: UUID = UUID.fromString("00000001-0000-1000-8000-00805f9b34fb")
    val AUDIO_CHARACTERISTIC_UUID: UUID =
        UUID.fromString("00000003-0000-1000-8000-00805f9b34fb")
    val MODE_CHARACTERISTIC_UUID: UUID =
        UUID.fromString("00000008-0000-1000-8000-00805f9b34fb")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val SAMPLE_RATE = 8_000
    const val SAMPLES_PER_PACKET = 60
    const val CURRENT_PACKET_BYTES = 158
    const val LEGACY_PACKET_BYTES = 150

    /**
     * Extract little-endian PCM16 microphone samples.
     *
     * 158-byte packet: header [0..7], speaker ADPCM [8..37], mic PCM16 [38..157].
     * 150-byte packet: speaker ADPCM [0..29], mic PCM16 [30..149].
     *
     * Other packet sizes are from different firmware/protocol modes and are intentionally not
     * guessed.
     */
    fun decodeMicrophonePacket(packet: ByteArray): FloatArray? {
        val offset = when (packet.size) {
            CURRENT_PACKET_BYTES -> 38
            LEGACY_PACKET_BYTES -> 30
            else -> return null
        }
        val byteCount = 120
        if (packet.size < offset + byteCount) return null
        val out = FloatArray(byteCount / 2)
        for (i in out.indices) {
            val lo = packet[offset + i * 2].toInt() and 0xff
            val hi = packet[offset + i * 2 + 1].toInt()
            val sample = (lo or (hi shl 8)).toShort()
            out[i] = sample / 32768.0f
        }
        return out
    }
}

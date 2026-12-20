package com.lungsound.research.ble

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class D2AudioCodecTest {
    @Test
    fun decodesMicPcmFromCurrent158BytePacket() {
        val packet = ByteArray(158)
        // Put known samples at microphone offset 38.
        putShort(packet, 38, 0)
        putShort(packet, 40, 1000)
        putShort(packet, 42, -1000)
        putShort(packet, 44, Short.MAX_VALUE.toInt())
        putShort(packet, 46, Short.MIN_VALUE.toInt())
        val samples = D2AudioCodec.decodeMicrophonePacket(packet)
        assertThat(samples).isNotNull()
        assertThat(samples!!).hasLength(60)
        assertThat(samples[0]).isWithin(0.0001f).of(0f)
        assertThat(samples[1]).isWithin(0.0001f).of(1000f / 32768f)
        assertThat(samples[2]).isWithin(0.0001f).of(-1000f / 32768f)
        assertThat(samples[3]).isWithin(0.0001f).of(Short.MAX_VALUE / 32768f)
        assertThat(samples[4]).isWithin(0.0001f).of(-1f)
    }

    @Test
    fun rejectsUnknownPacketLengthsInsteadOfGuessing() {
        assertThat(D2AudioCodec.decodeMicrophonePacket(ByteArray(157))).isNull()
        assertThat(D2AudioCodec.decodeMicrophonePacket(ByteArray(508))).isNull()
    }

    private fun putShort(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = (value and 0xff).toByte()
        buffer[offset + 1] = ((value shr 8) and 0xff).toByte()
    }
}

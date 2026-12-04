package io.github.rajnish.sur

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import io.github.rajnish.sur.playback.SurAudioConfig
import io.github.rajnish.sur.playback.SurAutoEqParser
import io.github.rajnish.sur.playback.SurCrossfeedMode
import io.github.rajnish.sur.playback.SurMasteringDspProcessor
import io.github.rajnish.sur.playback.SurSoundProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@OptIn(UnstableApi::class)
class SurMasteringDspTest {

    @Test
    fun pureBitPerfectModeIsBitForBitIdentical() {
        val dsp = SurMasteringDspProcessor(
            SurAudioConfig(profile = SurSoundProfile.OFF, loudnessNorm = false),
        )
        val fmt = AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT)
        val outFmt = dsp.configure(fmt)
        assertEquals(fmt, outFmt)
        dsp.flush()

        val frames = 256
        val input = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
        val expected = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val l = (sin(2.0 * PI * 440.0 * i / 48000.0) * 0.75).toFloat()
            val r = (sin(2.0 * PI * 880.0 * i / 48000.0) * 0.65).toFloat()
            expected[i * 2] = l
            expected[i * 2 + 1] = r
            input.putFloat(l)
            input.putFloat(r)
        }
        input.flip()

        dsp.queueInput(input)
        val output = dsp.output
        assertEquals(frames * 8, output.remaining())
        for (i in expected.indices) {
            assertEquals("Sample $i must be bit-identical", expected[i], output.getFloat(), 0f)
        }
    }

    @Test
    fun heavyEqBoostNeverClipsOrProducesNaN() {
        val extreme = SurAudioConfig(
            profile = SurSoundProfile.CUSTOM,
            customBandsDb = List(10) { 12f },
            stereoWidth = 0.85f,
            crossfeed = SurCrossfeedMode.STUDIO,
            loudnessNorm = true,
            analogWarmth = true,
        )
        val dsp = SurMasteringDspProcessor(extreme)
        dsp.setTrackLoudnessDb(-6f) // +4.5 dB loudness boost on top of +12 dB EQ!
        dsp.configure(AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))
        dsp.flush()

        val frames = 2048
        val input = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val l = sin(2.0 * PI * 60.0 * i / 48000.0).toFloat()
            val r = sin(2.0 * PI * 3000.0 * i / 48000.0).toFloat()
            input.putFloat(l)
            input.putFloat(r)
        }
        input.flip()

        dsp.queueInput(input)
        val out = dsp.output
        var maxAbs = 0f
        while (out.remaining() >= 4) {
            val s = out.getFloat()
            assertTrue("Sample must be finite (no NaN/Inf)", s.isFinite())
            maxAbs = maxOf(maxAbs, abs(s))
        }
        assertTrue("True-peak soft ceiling must keep peaks <= 0.97, was $maxAbs", maxAbs <= 0.97f)
        assertTrue("Signal must remain audible", maxAbs > 0.25f)
    }

    @Test
    fun autoEqParserHandlesWaveletGraphicEqAndPeaceParametric() {
        val wavelet = "GraphicEQ: 20 3.0; 31 2.5; 62 1.5; 125 0.0; 250 -1.5; 500 -0.5; 1000 0.0; 2000 1.2; 4000 2.0; 8000 1.5; 16000 2.2"
        val parsedWavelet = SurAutoEqParser.parse(wavelet)
        assertNotNull(parsedWavelet)
        assertEquals(10, parsedWavelet!!.size)
        assertEquals(2.5f, parsedWavelet[0], 0.2f)
        assertEquals(-1.5f, parsedWavelet[3], 0.2f)
        assertEquals(2.2f, parsedWavelet[9], 0.2f)

        val peace = """
            Preamp: -4.2 dB
            Filter 1: ON LSC Fc 105 Hz Gain 4.5 dB Q 0.70
            Filter 2: ON PK Fc 250 Hz Gain -2.5 dB Q 1.41
            Filter 3: ON HSC Fc 10000 Hz Gain 3.0 dB Q 0.70
        """.trimIndent()
        val parsedPeace = SurAutoEqParser.parse(peace)
        assertNotNull(parsedPeace)
        assertEquals(10, parsedPeace!!.size)
        assertTrue("Low shelf should boost 31 Hz", parsedPeace[0] > 3.0f)
        assertTrue("250 Hz cut should dip band 3", parsedPeace[3] < -1.0f)
        assertTrue("High shelf should boost 16 kHz", parsedPeace[9] > 1.8f)

        assertNull(SurAutoEqParser.parse("not an eq string"))
    }
}

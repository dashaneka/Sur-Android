package io.github.rajnish.sur

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import io.github.rajnish.sur.data.YouTubeRepository
import io.github.rajnish.sur.playback.SurAudioConfig
import io.github.rajnish.sur.playback.SurAutoEqParser
import io.github.rajnish.sur.playback.SurCrossfeedMode
import io.github.rajnish.sur.playback.SurMasteringDspProcessor
import io.github.rajnish.sur.playback.SurParametricFilter
import io.github.rajnish.sur.playback.SurReplayGainReader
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

    @Test
    fun surgicalParametricNotchAttenuatesExactTargetFrequencyAndPlotsAccurately() {
        val notchCfg = SurAudioConfig(
            profile = SurSoundProfile.CUSTOM,
            parametricFilters = listOf(SurParametricFilter("PK", freqHz = 4000f, gainDb = -9.0f, q = 4.0f)),
            stereoWidth = 0f,
            crossfeed = SurCrossfeedMode.OFF,
            loudnessNorm = false,
            analogWarmth = false,
        )
        val curve = SurMasteringDspProcessor.computeResponseCurveDb(notchCfg, sampleRate = 48000, points = 64)
        assertEquals(64, curve.size)
        // Minimum of curve should be right near -9 dB at the 4 kHz surgical notch
        val minDb = curve.minOrNull() ?: 0f
        assertTrue("Expected surgical notch <= -7.5 dB, was $minDb", minDb <= -7.5f)
        // 20 Hz (index 0) should be untouched (~0 dB)
        assertEquals(0f, curve[0], 0.35f)

        // Verify detailed AutoEQ parser preserves exact Peace filters + Preamp
        val peace = """
            Preamp: -3.5 dB
            Filter 1: ON PK Fc 6150 Hz Gain -4.2 dB Q 4.80
            Filter 2: ON LSC Fc 85 Hz Gain 3.6 dB Q 0.71
        """.trimIndent()
        val detailed = SurAutoEqParser.parseDetailed(peace)
        assertNotNull(detailed)
        assertEquals(-3.5f, detailed!!.preampDb, 0.01f)
        assertEquals(2, detailed.parametricFilters.size)
        assertEquals(6150f, detailed.parametricFilters[0].freqHz, 0.1f)
        assertEquals(4.80f, detailed.parametricFilters[0].q, 0.01f)
    }

    @Test
    fun replayGainReaderParsesR128AndReplayGainTagsCorrectly() {
        // R128_TRACK_GAIN=-2304 -> -2304/256 = -9.0 dB to -23 LUFS -> +0.0 dB to -14 LUFS -> loudnessDb = 0.0
        val opusHeader = "OpusTags\u0000\u0000R128_TRACK_GAIN=-2304\u0000".toByteArray(Charsets.ISO_8859_1)
        val r128 = SurReplayGainReader.parseLoudnessFromHeaderBytes(opusHeader)
        assertNotNull(r128)
        assertEquals(0.0f, r128!!, 0.05f)

        // REPLAYGAIN_TRACK_GAIN=-8.50 dB (to -18 LUFS) -> -4.5 dB to -14 LUFS -> loudnessDb = +4.5 dB
        val flacHeader = "VORBIS\u0000REPLAYGAIN_TRACK_GAIN=-8.50 dB\u0000".toByteArray(Charsets.ISO_8859_1)
        val rg = SurReplayGainReader.parseLoudnessFromHeaderBytes(flacHeader)
        assertNotNull(rg)
        assertEquals(4.5f, rg!!, 0.05f)

        assertNull(SurReplayGainReader.parseLoudnessFromHeaderBytes("plain audio header".toByteArray()))
    }

    @Test
    fun youtubeAudioTrackSelectorAlwaysPrefersCleanOriginalStereoOverDubsAndSurround() {
        val originalStereo = YouTubeRepository.classifyAudioTrackTier(
            url = "https://rr1.googlevideo.com/videoplayback?itag=251&xtags=acont%3Doriginal",
            xtags = "acont=original",
            trackId = "hi.4",
            displayName = "Hindi (India) original",
            trackTypeName = "ORIGINAL",
            isDefault = false, // Even if hl=en marked an AI dub as default!
            isDrcFlag = false,
            audioChannels = 2,
            itag = 251,
            hasMultiLanguageTracks = true,
        )
        val aiEnglishDub = YouTubeRepository.classifyAudioTrackTier(
            url = "https://rr1.googlevideo.com/videoplayback?itag=251&xtags=acont%3Ddubbed-auto",
            xtags = "acont=dubbed-auto",
            trackId = "en.3",
            displayName = "English (US) (auto-dubbed)",
            trackTypeName = "DUBBED",
            isDefault = true,
            isDrcFlag = false,
            audioChannels = 2,
            itag = 251,
            hasMultiLanguageTracks = true,
        )
        val surround51 = YouTubeRepository.classifyAudioTrackTier(
            url = "https://rr1.googlevideo.com/videoplayback?itag=258",
            xtags = "acont=original",
            trackId = "hi.4",
            displayName = "Hindi original",
            trackTypeName = "ORIGINAL",
            isDefault = true,
            isDrcFlag = false,
            audioChannels = 6,
            itag = 258,
            hasMultiLanguageTracks = true,
        )
        val drcOriginal = YouTubeRepository.classifyAudioTrackTier(
            url = "https://rr1.googlevideo.com/videoplayback?itag=251&xtags=acont%3Doriginal%3Adrc%3D1",
            xtags = "acont=original:drc=1",
            trackId = "hi.4",
            displayName = "Hindi original",
            trackTypeName = "ORIGINAL",
            isDefault = true,
            isDrcFlag = true,
            audioChannels = 2,
            itag = 251,
            hasMultiLanguageTracks = true,
        )

        assertEquals(0, originalStereo)
        assertTrue("Clean original stereo must beat AI dub", originalStereo < aiEnglishDub)
        assertTrue("Clean original stereo must beat 5.1 surround", originalStereo < surround51)
        assertTrue("Clean original stereo must beat DRC original", originalStereo < drcOriginal)
        assertEquals(4, aiEnglishDub)
        assertEquals(4, surround51)

        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            YouTubeRepository.canonicalizeVideoUrl("https://youtu.be/dQw4w9WgXcQ?si=abcdef12345"),
        )
    }

    @Test
    fun youtubeMusicSmartRadioParsesRecommendationsAndDeduplicatesSameSong() {
        assertTrue(
            YouTubeRepository.isSameSongTitle(
                "Tere Mast Mast Do Nain",
                "Dabangg: Tere Mast Mast Do Nain 8K Song | Salman Khan",
            ),
        )
        assertTrue(
            YouTubeRepository.isSameSongTitle(
                "Tere Mast Mast Do Nain (Full Video)",
                "Tere Mast Mast Do Nain Slowed Reverb Lyrics",
            ),
        )
        assertTrue(
            !YouTubeRepository.isSameSongTitle(
                "Tere Mast Mast Do Nain",
                "Dagabaaz Re",
            ),
        )
        assertEquals(226L, YouTubeRepository.parseLengthTextSeconds("3:46"))
        assertEquals(3735L, YouTubeRepository.parseLengthTextSeconds("1:02:15"))

        val sampleNextJson = """
            {
              "contents": {
                "items": [
                  {
                    "playlistPanelVideoRenderer": {
                      "videoId": "oyLVu753XJw",
                      "title": {"runs": [{"text": "Tere Mast Mast Do Nain"}]},
                      "shortBylineText": {"runs": [{"text": "Rahat Fateh Ali Khan"}]},
                      "lengthText": {"runs": [{"text": "3:22"}]}
                    }
                  },
                  {
                    "playlistPanelVideoRenderer": {
                      "videoId": "qTxpIeyo-_g",
                      "title": {"runs": [{"text": "Dabangg: Tere Mast Mast Do Nain 8K Full Song"}]},
                      "shortBylineText": {"runs": [{"text": "T-Series"}]},
                      "lengthText": {"runs": [{"text": "3:45"}]}
                    }
                  },
                  {
                    "playlistPanelVideoRenderer": {
                      "videoId": "0KozfDYK1EU",
                      "title": {"runs": [{"text": "Dagabaaz Re"}]},
                      "shortBylineText": {"runs": [{"text": "Rahat Fateh Ali Khan"}]},
                      "lengthText": {"runs": [{"text": "3:46"}]},
                      "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/0KozfDYK1EU/hqdefault.jpg", "width": 480}]}
                    }
                  },
                  {
                    "playlistPanelVideoRenderer": {
                      "videoId": "A5pSnIwbpaM",
                      "title": {"runs": [{"text": "Saiyaara"}]},
                      "shortBylineText": {"runs": [{"text": "Mohit Chauhan"}]},
                      "lengthText": {"runs": [{"text": "3:31"}]}
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        val radio = YouTubeRepository.parseNextRadioJson(
            rawJson = sampleNextJson,
            seedVideoId = "oyLVu753XJw",
            seedTitle = "Tere Mast Mast Do Nain",
        )
        assertEquals(2, radio.size)
        assertEquals("Dagabaaz Re", radio[0].title)
        assertEquals("Rahat Fateh Ali Khan", radio[0].artist)
        assertEquals(226L, radio[0].durationSecs)
        assertEquals("Saiyaara", radio[1].title)
    }
}

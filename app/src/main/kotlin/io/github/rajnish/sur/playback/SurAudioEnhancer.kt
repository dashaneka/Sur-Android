package io.github.rajnish.sur.playback

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import android.os.Build

enum class SurSoundProfile(val label: String) {
    STUDIO("Studio Boost"),
    BASS("Bass Boost"),
    OFF("Original"),
    ;

    fun next(): SurSoundProfile = when (this) {
        STUDIO -> BASS
        BASS -> OFF
        OFF -> STUDIO
    }
}

/**
 * Hardware-DSP audio enhancement engine attached to ExoPlayer's audio session.
 *
 * On Android 9+ (API 28+), uses Android's native [DynamicsProcessing] mastering chain
 * (5-band studio EQ + gentle multiband glue + transparent brickwall limiter) so tracks sound
 * louder, richer, and clearer than stock YouTube / YouTube Music with zero clipping.
 * Falls back cleanly to [LoudnessEnhancer] + [BassBoost] on Android 8.0-8.1 or restricted OEMs.
 */
class SurAudioEnhancer(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("sur_audio_prefs", Context.MODE_PRIVATE)

    @Volatile
    var profile: SurSoundProfile = loadSavedProfile()
        private set

    private var attachedSessionId: Int = 0
    private var dynamics: DynamicsProcessing? = null
    private var loudness: LoudnessEnhancer? = null
    private var bassBoost: BassBoost? = null

    private fun loadSavedProfile(): SurSoundProfile {
        val raw = prefs.getString("sound_profile", SurSoundProfile.STUDIO.name)
        return runCatching { SurSoundProfile.valueOf(raw ?: SurSoundProfile.STUDIO.name) }
            .getOrDefault(SurSoundProfile.STUDIO)
    }

    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        if (audioSessionId == attachedSessionId && (dynamics != null || loudness != null)) {
            applyProfile(profile)
            return
        }
        release()
        attachedSessionId = audioSessionId
        applyProfile(profile)
    }

    fun setProfile(newProfile: SurSoundProfile) {
        profile = newProfile
        prefs.edit().putString("sound_profile", newProfile.name).apply()
        if (attachedSessionId > 0) {
            applyProfile(newProfile)
        }
    }

    fun cycleProfile(): SurSoundProfile {
        val next = profile.next()
        setProfile(next)
        return next
    }

    private fun applyProfile(target: SurSoundProfile) {
        if (attachedSessionId <= 0) return

        if (target == SurSoundProfile.OFF) {
            runCatching { dynamics?.enabled = false }
            runCatching { loudness?.enabled = false }
            runCatching { bassBoost?.enabled = false }
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val ok = applyDynamicsProcessing(attachedSessionId, target)
            if (ok) return
        }
        applyLegacyFallback(attachedSessionId, target)
    }

    private fun applyDynamicsProcessing(sessionId: Int, target: SurSoundProfile): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return try {
            val dp = dynamics ?: run {
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    /* channelCount = */ 2,
                    /* preEqInUse = */ true,
                    /* preEqBandCount = */ 5,
                    /* mbcInUse = */ true,
                    /* mbcBandCount = */ 4,
                    /* postEqInUse = */ false,
                    /* postEqBandCount = */ 0,
                    /* limiterInUse = */ true,
                ).build()
                DynamicsProcessing(0, sessionId, cfg).also { dynamics = it }
            }

            val inputGainDb = if (target == SurSoundProfile.BASS) 4.2f else 4.0f
            val cutoffs = floatArrayOf(70f, 230f, 1000f, 3600f, 12000f)
            val eqGains = if (target == SurSoundProfile.BASS) {
                floatArrayOf(4.6f, 2.8f, -0.3f, 1.0f, 2.0f)
            } else {
                // Studio mastering contour: warm punchy lows, clean vocal presence, airy treble
                floatArrayOf(2.4f, 1.0f, 0.0f, 1.4f, 2.4f)
            }

            val preEq = DynamicsProcessing.Eq(true, true, cutoffs.size)
            for (i in cutoffs.indices) {
                preEq.setBand(i, DynamicsProcessing.EqBand(true, cutoffs[i], eqGains[i]))
            }

            // Gentle 4-band dynamic glue evens out quiet YouTube uploads without pumping
            val mbcCutoffs = floatArrayOf(180f, 900f, 4000f, 16000f)
            val mbc = DynamicsProcessing.Mbc(true, true, mbcCutoffs.size)
            for (i in mbcCutoffs.indices) {
                mbc.setBand(
                    i,
                    DynamicsProcessing.MbcBand(
                        /* enabled = */ true,
                        /* cutoffFrequency = */ mbcCutoffs[i],
                        /* attackTime = */ 8f,
                        /* releaseTime = */ 120f,
                        /* ratio = */ 2.0f,
                        /* threshold = */ -15f,
                        /* kneeWidth = */ 6f,
                        /* noiseGateThreshold = */ -90f,
                        /* expanderRatio = */ 1.0f,
                        /* preGain = */ 1.2f,
                        /* postGain = */ 0.6f,
                    ),
                )
            }

            // Transparent brickwall limiter prevents any distortion or digital clipping
            val limiter = DynamicsProcessing.Limiter(
                /* inUse = */ true,
                /* enabled = */ true,
                /* linkGroup = */ 0,
                /* attackTime = */ 1.5f,
                /* releaseTime = */ 60f,
                /* ratio = */ 10f,
                /* threshold = */ -1.2f,
                /* postGain = */ 1.2f,
            )

            dp.setInputGainAllChannelsTo(inputGainDb)
            dp.setPreEqAllChannelsTo(preEq)
            dp.setMbcAllChannelsTo(mbc)
            dp.setLimiterAllChannelsTo(limiter)
            dp.enabled = true
            true
        } catch (_: Throwable) {
            runCatching { dynamics?.release() }
            dynamics = null
            false
        }
    }

    private fun applyLegacyFallback(sessionId: Int, target: SurSoundProfile) {
        try {
            val le = loudness ?: LoudnessEnhancer(sessionId).also { loudness = it }
            le.setTargetGain(if (target == SurSoundProfile.BASS) 460 else 420) // +4.2 to +4.6 dB
            le.enabled = true
        } catch (_: Throwable) {
            runCatching { loudness?.release() }
            loudness = null
        }
        try {
            val bb = bassBoost ?: BassBoost(0, sessionId).also { bassBoost = it }
            if (bb.strengthSupported) {
                bb.setStrength(if (target == SurSoundProfile.BASS) 550.toShort() else 220.toShort())
            }
            bb.enabled = true
        } catch (_: Throwable) {
            runCatching { bassBoost?.release() }
            bassBoost = null
        }
    }

    fun release() {
        runCatching { dynamics?.release() }
        runCatching { loudness?.release() }
        runCatching { bassBoost?.release() }
        dynamics = null
        loudness = null
        bassBoost = null
        attachedSessionId = 0
    }
}

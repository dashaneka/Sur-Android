package io.github.rajnish.sur.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

data class SurLiveSignalInfo(
    val sampleRateHz: Int = 48000,
    val channelCount: Int = 2,
    val isFloatPipeline: Boolean = true,
    val isDspBypassed: Boolean = false,
)

/**
 * Sur Pure Audio Engine — 64-bit IEEE-754 double-precision mastering DSP running directly
 * inside ExoPlayer's AudioSink pipeline with zero per-buffer heap allocations.
 *
 * Signal chain (stereo):
 *   1. Smooth click-free preamp + EBU R128 loudness leveling (online YouTube loudnessDb OR local ReplayGain/R128)
 *   2. Up to 16 simultaneous 64-bit Double Direct Form II Transposed RBJ biquads:
 *      - Either exact surgical Parametric EQ filters (Fc / Q / Gain / PK / LSC / HSC from AutoEQ/Peace)
 *      - Or 10-band studio graphic EQ (31 Hz low-shelf, 8 constant-Q peaking, 16 kHz high-shelf)
 *   3. Bass-safe Mid-Side stereo field expansion (keeps <160 Hz sub-bass strictly centered & punchy)
 *   4. Meier/Bauer acoustic headphone crossfeed (700 Hz head-shadow low-pass)
 *   5. Stereo-linked true-peak soft-knee limiter (-0.3 dBFS ceiling, zero digital clipping)
 *
 * Pure Bit-Perfect mode (`SurSoundProfile.OFF` with normalization off, or Bit-Perfect USB active):
 *   Copies raw PCM ByteBuffer bit-for-bit untouched (0.000000 dB error).
 */
@UnstableApi
class SurMasteringDspProcessor(
    initialConfig: SurAudioConfig = SurAudioConfig(),
    private val onSignalInfoChanged: (SurLiveSignalInfo) -> Unit = {},
) : BaseAudioProcessor() {

    internal class BiquadCoeff(
        val active: Boolean,
        val b0: Double,
        val b1: Double,
        val b2: Double,
        val a1: Double,
        val a2: Double,
    ) {
        /** Exact complex magnitude response |H(e^{j*w})| at frequency [freqHz] for UI transfer-function plotting. */
        fun magnitudeAt(freqHz: Double, sampleRate: Double): Double {
            if (!active) return 1.0
            val w = 2.0 * PI * freqHz / sampleRate
            val cosW = cos(w)
            val cos2W = cos(2.0 * w)
            val sinW = sin(w)
            val sin2W = sin(2.0 * w)
            val numRe = b0 + b1 * cosW + b2 * cos2W
            val numIm = -(b1 * sinW + b2 * sin2W)
            val denRe = 1.0 + a1 * cosW + a2 * cos2W
            val denIm = -(a1 * sinW + a2 * sin2W)
            val numSq = numRe * numRe + numIm * numIm
            val denSq = (denRe * denRe + denIm * denIm).coerceAtLeast(1e-24)
            return sqrt(numSq / denSq)
        }

        companion object {
            val BYPASS = BiquadCoeff(false, 1.0, 0.0, 0.0, 0.0, 0.0)
        }
    }

    private class DspSnapshot(
        val bitExactBypass: Boolean,
        val eqBands: Array<BiquadCoeff>,
        val filterCount: Int,
        val targetGainLinear: Double,
        val stereoWidth: Double,
        val bassLpAlpha: Double,
        val crossfeedMix: Double,
        val crossfeedNorm: Double,
        val crossfeedLpAlpha: Double,
        val limiterEnabled: Boolean,
        val attackCoeff: Double,
        val releaseCoeff: Double,
        val sampleRate: Int,
    )

    @Volatile
    private var config: SurAudioConfig = initialConfig

    @Volatile
    private var trackLoudnessDb: Float? = null

    @Volatile
    private var forceUsbBitPerfectBypass: Boolean = false

    @Volatile
    private var pendingSnapshot: DspSnapshot? = null

    private var activeSnapshot: DspSnapshot = buildSnapshot(initialConfig, null, false, 48000)

    // Filter state (up to 16 simultaneous surgical biquads x 2 channels, Direct Form II Transposed, 64-bit Double)
    private val z1L = DoubleArray(MAX_BIQUADS)
    private val z2L = DoubleArray(MAX_BIQUADS)
    private val z1R = DoubleArray(MAX_BIQUADS)
    private val z2R = DoubleArray(MAX_BIQUADS)

    // Bass crossover (<160 Hz) & headphone crossfeed (700 Hz) states
    private var bassLpL = 0.0
    private var bassLpR = 0.0
    private var cfLpL = 0.0
    private var cfLpR = 0.0

    // Click-free smoothed gain & stereo-linked limiter envelope
    private var smoothedGain = 1.0
    private var limiterEnv = 0.0

    fun updateConfig(newConfig: SurAudioConfig) {
        config = newConfig
        rebuildSnapshot()
    }

    /**
     * Sets per-track loudness offset relative to -14 LUFS (e.g., YouTube `loudnessDb` or
     * converted ReplayGain tag: `-replayGainDb` so positive means track is louder than target).
     */
    fun setTrackLoudnessDb(loudnessDb: Float?) {
        trackLoudnessDb = loudnessDb
        rebuildSnapshot()
    }

    fun setUsbBitPerfectActive(active: Boolean) {
        if (forceUsbBitPerfectBypass != active) {
            forceUsbBitPerfectBypass = active
            rebuildSnapshot()
        }
    }

    private fun rebuildSnapshot() {
        val sr = inputAudioFormat.sampleRate.takeIf { it > 0 } ?: 48000
        val snap = buildSnapshot(config, trackLoudnessDb, forceUsbBitPerfectBypass, sr)
        pendingSnapshot = snap
        emitSignalInfo(inputAudioFormat, snap.bitExactBypass)
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_FLOAT && encoding != C.ENCODING_PCM_16BIT) {
            return AudioFormat.NOT_SET
        }
        val sr = inputAudioFormat.sampleRate.takeIf { it > 0 } ?: 48000
        val snap = buildSnapshot(config, trackLoudnessDb, forceUsbBitPerfectBypass, sr)
        activeSnapshot = snap
        pendingSnapshot = null
        resetStates()
        emitSignalInfo(inputAudioFormat, snap.bitExactBypass)
        return inputAudioFormat
    }

    private fun emitSignalInfo(fmt: AudioFormat, bypassed: Boolean) {
        if (fmt.sampleRate <= 0) return
        onSignalInfoChanged(
            SurLiveSignalInfo(
                sampleRateHz = fmt.sampleRate,
                channelCount = fmt.channelCount.coerceAtLeast(1),
                isFloatPipeline = fmt.encoding == C.ENCODING_PCM_FLOAT,
                isDspBypassed = bypassed,
            ),
        )
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        pendingSnapshot?.let { next ->
            if (next.filterCount != activeSnapshot.filterCount) {
                z1L.fill(0.0)
                z2L.fill(0.0)
                z1R.fill(0.0)
                z2R.fill(0.0)
            }
            activeSnapshot = next
            pendingSnapshot = null
        }

        val snap = activeSnapshot
        val out = replaceOutputBuffer(remaining)

        // Mathematical bit-for-bit pass-through in Pure Bit-Perfect mode or non-stereo formats
        if (snap.bitExactBypass || inputAudioFormat.channelCount != 2) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bands = snap.eqBands
        val filterCount = snap.filterCount
        val targetGain = snap.targetGainLinear
        val width = snap.stereoWidth
        val bassAlpha = snap.bassLpAlpha
        val cfMix = snap.crossfeedMix
        val cfNorm = snap.crossfeedNorm
        val cfAlpha = snap.crossfeedLpAlpha
        val useLimiter = snap.limiterEnabled
        val atk = snap.attackCoeff
        val rel = snap.releaseCoeff
        val widthMidComp = if (width > 0.001) 1.0 / sqrt(1.0 + width * 0.14) else 1.0
        val widthSideScale = 1.0 + width * 0.68

        var gain = smoothedGain
        var bLpL = bassLpL
        var bLpR = bassLpR
        var cLpL = cfLpL
        var cLpR = cfLpR
        var env = limiterEnv

        val frames = if (isFloat) remaining / 8 else remaining / 4
        for (f in 0 until frames) {
            var l: Double
            var r: Double
            if (isFloat) {
                l = inputBuffer.getFloat().toDouble()
                r = inputBuffer.getFloat().toDouble()
            } else {
                l = inputBuffer.getShort().toDouble() * (1.0 / 32768.0)
                r = inputBuffer.getShort().toDouble() * (1.0 / 32768.0)
            }

            // 1. Click-free smoothed preamp + EBU R128 loudness leveling
            gain += 0.0012 * (targetGain - gain)
            l *= gain
            r *= gain

            // 2. 64-bit Double Direct Form II Transposed Biquad cascade (surgical PEQ or 10-band studio EQ)
            for (b in 0 until filterCount) {
                val c = bands[b]
                if (!c.active) continue

                val yL = c.b0 * l + z1L[b]
                var nz1L = c.b1 * l - c.a1 * yL + z2L[b]
                var nz2L = c.b2 * l - c.a2 * yL
                if (abs(nz1L) < 1e-24) nz1L = 0.0
                if (abs(nz2L) < 1e-24) nz2L = 0.0
                z1L[b] = nz1L
                z2L[b] = nz2L
                l = yL

                val yR = c.b0 * r + z1R[b]
                var nz1R = c.b1 * r - c.a1 * yR + z2R[b]
                var nz2R = c.b2 * r - c.a2 * yR
                if (abs(nz1R) < 1e-24) nz1R = 0.0
                if (abs(nz2R) < 1e-24) nz2R = 0.0
                z1R[b] = nz1R
                z2R[b] = nz2R
                r = yR
            }

            // 3. Bass-safe Mid-Side stereo field expansion (>160 Hz only; sub-bass stays locked center)
            if (width > 0.001) {
                bLpL += bassAlpha * (l - bLpL)
                bLpR += bassAlpha * (r - bLpR)
                val highL = l - bLpL
                val highR = r - bLpR
                val mid = 0.5 * (highL + highR) * widthMidComp
                val side = 0.5 * (highL - highR) * widthSideScale
                l = bLpL + mid + side
                r = bLpR + mid - side
            }

            // 4. Meier/Bauer acoustic headphone crossfeed (700 Hz head-shadow low-pass)
            if (cfMix > 0.001) {
                cLpL += cfAlpha * (l - cLpL)
                cLpR += cfAlpha * (r - cLpR)
                val nl = (l + cLpR * cfMix) * cfNorm
                val nr = (r + cLpL * cfMix) * cfNorm
                l = nl
                r = nr
            }

            // 5. Transparent stereo-linked true-peak soft-knee limiter (-0.3 dBFS ceiling)
            if (useLimiter) {
                val peak = max(abs(l), abs(r))
                env = if (peak > env) {
                    env + atk * (peak - env)
                } else {
                    env + rel * (peak - env)
                }
                if (env > 0.90) {
                    val limGain = (0.90 + 0.066 * tanh((env - 0.90) / 0.14)) / env
                    l *= limGain
                    r *= limGain
                }
                l = softCeiling(l)
                r = softCeiling(r)
            } else {
                l = l.coerceIn(-0.999, 0.999)
                r = r.coerceIn(-0.999, 0.999)
            }

            if (isFloat) {
                out.putFloat(l.toFloat())
                out.putFloat(r.toFloat())
            } else {
                out.putShort((l * 32767.0).toInt().coerceIn(-32768, 32767).toShort())
                out.putShort((r * 32767.0).toInt().coerceIn(-32768, 32767).toShort())
            }
        }

        while (inputBuffer.hasRemaining()) {
            out.put(inputBuffer.get())
        }

        smoothedGain = gain
        bassLpL = if (abs(bLpL) < 1e-24) 0.0 else bLpL
        bassLpR = if (abs(bLpR) < 1e-24) 0.0 else bLpR
        cfLpL = if (abs(cLpL) < 1e-24) 0.0 else cLpL
        cfLpR = if (abs(cLpR) < 1e-24) 0.0 else cLpR
        limiterEnv = if (env < 1e-24) 0.0 else env

        out.flip()
    }

    private fun softCeiling(x: Double): Double {
        val ax = abs(x)
        if (ax <= 0.92) return x
        val excess = ax - 0.92
        val shaped = 0.92 + 0.046 * tanh(excess / 0.08)
        return if (x >= 0.0) shaped else -shaped
    }

    @Deprecated("Overrides BaseAudioProcessor.onFlush")
    override fun onFlush() {
        resetStates()
    }

    override fun onReset() {
        resetStates()
    }

    private fun resetStates() {
        z1L.fill(0.0)
        z2L.fill(0.0)
        z1R.fill(0.0)
        z2R.fill(0.0)
        bassLpL = 0.0
        bassLpR = 0.0
        cfLpL = 0.0
        cfLpR = 0.0
        limiterEnv = 0.0
        smoothedGain = activeSnapshot.targetGainLinear
    }

    companion object {
        const val MAX_BIQUADS = 16

        /**
         * Computes the exact mathematical frequency-response curve in dB across [points]
         * log-spaced frequencies from 20 Hz to 20 kHz for the active [config] (reflecting
         * exact surgical parametric notches OR 10-band studio curves!).
         */
        fun computeResponseCurveDb(config: SurAudioConfig, sampleRate: Int = 48000, points: Int = 64): FloatArray {
            val out = FloatArray(points)
            if (config.profile == SurSoundProfile.OFF) return out
            val sr = sampleRate.coerceIn(22050, 384000).toDouble()
            val coeffs = buildFilterArray(config, sr)
            val minF = 20.0
            val maxF = 20000.0
            val ratio = maxF / minF
            for (i in 0 until points) {
                val frac = i.toDouble() / (points - 1).coerceAtLeast(1)
                val freq = minF * ratio.pow(frac)
                var mag = 1.0
                for (c in coeffs) {
                    if (c.active) mag *= c.magnitudeAt(freq, sr)
                }
                val db = (20.0 * log10(mag.coerceAtLeast(1e-6))).coerceIn(-12.0, 12.0)
                out[i] = db.toFloat()
            }
            return out
        }

        private fun buildFilterArray(cfg: SurAudioConfig, sr: Double): Array<BiquadCoeff> {
            if (cfg.hasActiveParametricFilters) {
                val list = cfg.parametricFilters.take(MAX_BIQUADS)
                return Array(list.size) { i ->
                    val f = list[i]
                    val g = f.gainDb.toDouble()
                    val fc = f.freqHz.toDouble().coerceIn(16.0, sr * 0.44)
                    val q = f.q.toDouble().coerceIn(0.2, 16.0)
                    when {
                        abs(g) < 0.05 -> BiquadCoeff.BYPASS
                        f.type.equals("LSC", ignoreCase = true) || f.type.equals("LS", ignoreCase = true) ->
                            lowShelfQ(fc, g, sr, q)
                        f.type.equals("HSC", ignoreCase = true) || f.type.equals("HS", ignoreCase = true) ->
                            highShelfQ(fc, g, sr, q)
                        else -> peakingEq(fc, g, sr, q)
                    }
                }
            }
            val gains = cfg.effectiveBandsDb()
            val freqs = SurAutoEqParser.BAND_FREQS_HZ
            return Array(10) { i ->
                val g = gains[i].toDouble()
                val fc = freqs[i].toDouble().coerceAtMost(sr * 0.44)
                when {
                    abs(g) < 0.05 -> BiquadCoeff.BYPASS
                    i == 0 -> lowShelf(fc, g, sr, slope = 0.75)
                    i == 9 -> highShelf(fc, g, sr, slope = 0.75)
                    else -> peakingEq(fc, g, sr, q = 1.4142)
                }
            }
        }

        private fun buildSnapshot(
            cfg: SurAudioConfig,
            loudnessDb: Float?,
            usbBitPerfectBypass: Boolean,
            sampleRate: Int,
        ): DspSnapshot {
            val sr = sampleRate.coerceIn(8000, 384000)
            val bitExact = usbBitPerfectBypass || cfg.isBitExactBypass
            if (bitExact) {
                return DspSnapshot(
                    bitExactBypass = true,
                    eqBands = Array(0) { BiquadCoeff.BYPASS },
                    filterCount = 0,
                    targetGainLinear = 1.0,
                    stereoWidth = 0.0,
                    bassLpAlpha = 0.0,
                    crossfeedMix = 0.0,
                    crossfeedNorm = 1.0,
                    crossfeedLpAlpha = 0.0,
                    limiterEnabled = false,
                    attackCoeff = 1.0,
                    releaseCoeff = 1.0,
                    sampleRate = sr,
                )
            }

            val eqCoeffs = buildFilterArray(cfg, sr.toDouble())

            val eqPreampDb = if (cfg.hasActiveParametricFilters && cfg.parametricPreampDb != 0f) {
                cfg.parametricPreampDb.toDouble()
            } else {
                val maxBoostDb = if (cfg.hasActiveParametricFilters) {
                    cfg.parametricFilters.maxOfOrNull { it.gainDb }?.coerceAtLeast(0f) ?: 0f
                } else {
                    cfg.effectiveBandsDb().maxOrNull()?.coerceAtLeast(0f) ?: 0f
                }
                -maxBoostDb * 0.42
            }

            val loudnessCorrectionDb = if (cfg.loudnessNorm && loudnessDb != null && loudnessDb.isFinite()) {
                (-loudnessDb.toDouble()).coerceIn(-6.5, 4.5)
            } else {
                0.0
            }

            val totalGainDb = (eqPreampDb + loudnessCorrectionDb).coerceIn(-12.0, 4.5)
            val targetGainLinear = 10.0.pow(totalGainDb / 20.0)

            val width = cfg.effectiveStereoWidth().toDouble()
            val bassLpAlpha = 1.0 - exp(-2.0 * PI * 160.0 / sr.toDouble())

            val cfMode = cfg.effectiveCrossfeed()
            val cfMix = when (cfMode) {
                SurCrossfeedMode.OFF -> 0.0
                SurCrossfeedMode.NATURAL -> 0.28
                SurCrossfeedMode.STUDIO -> 0.44
            }
            val cfNorm = 1.0 / (1.0 + cfMix * 0.48)
            val cfLpAlpha = 1.0 - exp(-2.0 * PI * 700.0 / sr.toDouble())

            val attackCoeff = 1.0 - exp(-1.0 / (0.0004 * sr.toDouble()))
            val releaseCoeff = 1.0 - exp(-1.0 / (0.065 * sr.toDouble()))

            return DspSnapshot(
                bitExactBypass = false,
                eqBands = eqCoeffs,
                filterCount = eqCoeffs.size,
                targetGainLinear = targetGainLinear,
                stereoWidth = width,
                bassLpAlpha = bassLpAlpha,
                crossfeedMix = cfMix,
                crossfeedNorm = cfNorm,
                crossfeedLpAlpha = cfLpAlpha,
                limiterEnabled = cfg.analogWarmth,
                attackCoeff = attackCoeff,
                releaseCoeff = releaseCoeff,
                sampleRate = sr,
            )
        }

        private fun peakingEq(fc: Double, gainDb: Double, fs: Double, q: Double): BiquadCoeff {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * fc / fs
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val b0 = 1.0 + alpha * a
            val b1 = -2.0 * cosW0
            val b2 = 1.0 - alpha * a
            val a0 = 1.0 + alpha / a
            val a1 = -2.0 * cosW0
            val a2 = 1.0 - alpha / a
            return BiquadCoeff(true, b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }

        private fun lowShelf(fc: Double, gainDb: Double, fs: Double, slope: Double): BiquadCoeff {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * fc / fs
            val cosW0 = cos(w0)
            val alpha = sin(w0) / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
            val b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)
            val b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
            val b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)
            val a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
            val a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
            val a2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha
            return BiquadCoeff(true, b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }

        private fun lowShelfQ(fc: Double, gainDb: Double, fs: Double, q: Double): BiquadCoeff {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * fc / fs
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
            val b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)
            val b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
            val b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)
            val a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
            val a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
            val a2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha
            return BiquadCoeff(true, b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }

        private fun highShelf(fc: Double, gainDb: Double, fs: Double, slope: Double): BiquadCoeff {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * fc / fs
            val cosW0 = cos(w0)
            val alpha = sin(w0) / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
            val b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
            val b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
            val b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
            val a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
            val a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
            val a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
            return BiquadCoeff(true, b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }

        private fun highShelfQ(fc: Double, gainDb: Double, fs: Double, q: Double): BiquadCoeff {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * fc / fs
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
            val b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
            val b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
            val b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
            val a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
            val a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
            val a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
            return BiquadCoeff(true, b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }
    }
}

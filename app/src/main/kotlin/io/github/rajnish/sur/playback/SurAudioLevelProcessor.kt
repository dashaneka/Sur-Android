package io.github.rajnish.sur.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Zero-permission, pass-through ExoPlayer AudioProcessor that taps decoded PCM buffers
 * to compute live bass-weighted musical energy (0f..1f) for the One UI 8 liquid-wave timeline.
 *
 * Unlike android.media.audiofx.Visualizer, this requires NO RECORD_AUDIO permission,
 * triggers NO Android privacy mic indicator, works on 100% of API 26-36 devices,
 * and leaves every audio sample bit-for-bit untouched.
 */
@UnstableApi
class SurAudioLevelProcessor(
    private val onEnergyUpdate: (Float) -> Unit,
) : BaseAudioProcessor() {

    private var smoothedLevel: Float = 0f
    private var lowPassState: Float = 0f
    private var lastEmitElapsedMs: Long = 0L

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastEmitElapsedMs >= 32L) {
            lastEmitElapsedMs = now
            val rawEnergy = computeBassWeightedEnergy(inputBuffer)
            // Fast attack, smooth release for organic liquid wave motion
            val alpha = if (rawEnergy > smoothedLevel) 0.48f else 0.22f
            smoothedLevel = (smoothedLevel + alpha * (rawEnergy - smoothedLevel)).coerceIn(0f, 1f)
            onEnergyUpdate(smoothedLevel)
        }

        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
    }

    private fun computeBassWeightedEnergy(buf: ByteBuffer): Float {
        val pos = buf.position()
        val limit = buf.limit()
        val encoding = inputAudioFormat.encoding
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)

        var sumSq = 0.0
        var bassSq = 0.0
        var count = 0
        var lp = lowPassState

        if (encoding == C.ENCODING_PCM_16BIT) {
            val strideBytes = channels * 2 * 4 // subsample every 4th frame for near-zero CPU
            var i = pos
            while (i + 1 < limit) {
                val sample = buf.getShort(i) / 32768f
                lp += 0.16f * (sample - lp) // ~350-500 Hz gentle bass emphasis
                sumSq += sample * sample
                bassSq += lp * lp
                count++
                i += strideBytes
            }
        } else if (encoding == C.ENCODING_PCM_FLOAT) {
            val strideBytes = channels * 4 * 4
            var i = pos
            while (i + 3 < limit) {
                val sample = buf.getFloat(i).coerceIn(-1f, 1f)
                lp += 0.16f * (sample - lp)
                sumSq += sample * sample
                bassSq += lp * lp
                count++
                i += strideBytes
            }
        }
        lowPassState = lp
        if (count == 0) return 0f

        val rms = sqrt(sumSq / count).toFloat()
        val bassRms = sqrt(bassSq / count).toFloat()
        // Blend 65% bass punch + 35% full-spectrum RMS with soft perceptual curve
        val combined = bassRms * 0.65f + rms * 0.35f
        val boosted = (combined * 3.8f).coerceIn(0f, 1.35f)
        return (boosted / (1f + boosted * 0.35f)).coerceIn(0f, 1f)
    }

    override fun onFlush() {
        smoothedLevel = 0f
        lowPassState = 0f
        onEnergyUpdate(0f)
    }

    override fun onReset() {
        smoothedLevel = 0f
        lowPassState = 0f
        onEnergyUpdate(0f)
    }
}

package io.github.rajnish.sur.playback

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.ln
import kotlin.math.pow

enum class SurSoundProfile(val label: String, val tagline: String) {
    STUDIO("Studio Master", "Harman reference · crystal clarity & deep sub"),
    BASS("Deep Sub-Bass", "Tight sub-octave punch · zero vocal mud"),
    VOCAL("Vocal & Acoustic", "Intimate presence · airy natural detail"),
    SPATIAL("Spatial Concert", "Wide 3D soundstage · bass-locked center"),
    CUSTOM("Custom EQ", "Your 10-band studio curve & AutoEQ"),
    OFF("Pure Bit-Perfect", "100% DSP bypass · untouched direct audio"),
    ;

    fun next(): SurSoundProfile = when (this) {
        STUDIO -> BASS
        BASS -> VOCAL
        VOCAL -> SPATIAL
        SPATIAL -> OFF
        CUSTOM -> STUDIO
        OFF -> STUDIO
    }
}

enum class SurCrossfeedMode(val label: String) {
    OFF("Off"),
    NATURAL("Natural"),
    STUDIO("Studio"),
}

@Serializable
data class SurAudioConfig(
    val profile: SurSoundProfile = SurSoundProfile.STUDIO,
    val customBandsDb: List<Float> = List(10) { 0f },
    val stereoWidth: Float = 0.14f,
    val crossfeed: SurCrossfeedMode = SurCrossfeedMode.OFF,
    val loudnessNorm: Boolean = true,
    val bitPerfectUsb: Boolean = true,
    val analogWarmth: Boolean = true,
    val autoEqName: String? = null,
) {
    /** Effective 10-band EQ curve (31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz) for the active profile. */
    fun effectiveBandsDb(): FloatArray = when (profile) {
        SurSoundProfile.STUDIO -> floatArrayOf(2.2f, 2.0f, 0.4f, -0.8f, -0.2f, 0.0f, 0.8f, 1.4f, 1.8f, 2.4f)
        SurSoundProfile.BASS -> floatArrayOf(5.2f, 4.0f, 1.4f, -1.2f, -0.4f, 0.0f, 0.8f, 1.4f, 1.8f, 2.2f)
        SurSoundProfile.VOCAL -> floatArrayOf(0.8f, 1.0f, 0.0f, -0.8f, 0.4f, 1.0f, 2.2f, 2.0f, 1.6f, 2.2f)
        SurSoundProfile.SPATIAL -> floatArrayOf(2.0f, 1.8f, 0.2f, -0.6f, 0.0f, 0.4f, 1.0f, 1.6f, 2.4f, 2.8f)
        SurSoundProfile.CUSTOM -> FloatArray(10) { i -> customBandsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f) }
        SurSoundProfile.OFF -> FloatArray(10) { 0f }
    }

    /** Effective bass-safe M/S stereo width (0f..1f). */
    fun effectiveStereoWidth(): Float = when (profile) {
        SurSoundProfile.OFF -> 0f
        SurSoundProfile.SPATIAL -> maxOf(stereoWidth, 0.42f).coerceIn(0f, 1f)
        else -> stereoWidth.coerceIn(0f, 1f)
    }

    /** Effective acoustic crossfeed mode. */
    fun effectiveCrossfeed(): SurCrossfeedMode = when (profile) {
        SurSoundProfile.OFF -> SurCrossfeedMode.OFF
        SurSoundProfile.SPATIAL -> if (crossfeed == SurCrossfeedMode.OFF) SurCrossfeedMode.NATURAL else crossfeed
        else -> crossfeed
    }

    /** True when the DSP processor must leave every single PCM sample mathematically untouched. */
    val isBitExactBypass: Boolean
        get() = profile == SurSoundProfile.OFF && !loudnessNorm
}

data class SurHeadphonePreset(
    val name: String,
    val subtitle: String,
    val bandsDb: List<Float>,
)

/**
 * Parses standard AutoEQ / Wavelet (`GraphicEQ: f g; ...`) and Equalizer APO / Peace
 * (`Filter N: ON PK Fc ... Hz Gain ... dB Q ...`) text into Sur's 10 studio bands.
 */
object SurAutoEqParser {
    val BAND_FREQS_HZ = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val BAND_LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    val BUILTIN_PRESETS: List<SurHeadphonePreset> = listOf(
        SurHeadphonePreset(
            name = "Harman 2019",
            subtitle = "Balanced studio reference target",
            bandsDb = listOf(2.4f, 2.0f, 0.2f, -0.9f, -0.3f, 0.0f, 1.0f, 1.6f, 1.4f, 1.8f),
        ),
        SurHeadphonePreset(
            name = "Galaxy Buds Pro",
            subtitle = "Crisp upper-mids & tighter sub",
            bandsDb = listOf(1.8f, 0.8f, -0.6f, -1.4f, -0.4f, 0.6f, 1.2f, -0.4f, 1.6f, 2.2f),
        ),
        SurHeadphonePreset(
            name = "Sony XM4 / XM5",
            subtitle = "Removes mid-bass bloat & opens air",
            bandsDb = listOf(0.5f, -1.8f, -3.4f, -2.6f, -0.6f, 0.8f, 2.2f, 2.6f, 2.0f, 2.4f),
        ),
        SurHeadphonePreset(
            name = "AirPods Pro",
            subtitle = "Deeper sub-bass & sparkling treble",
            bandsDb = listOf(2.6f, 1.8f, 0.4f, -0.8f, 0.0f, 0.4f, 0.8f, 1.4f, 2.0f, 2.6f),
        ),
    )

    private val GRAPHIC_PAIR = Regex("""(\d+(?:\.\d+)?)\s+(-?\d+(?:\.\d+)?)""")
    private val APO_FILTER = Regex(
        """Filter\s+\d+\s*:\s*ON\s+(PK|LSC|HSC|LS|HS)\s+Fc\s+(\d+(?:\.\d+)?)\s*Hz\s+Gain\s+(-?\d+(?:\.\d+)?)\s*dB(?:\s+Q\s+(\d+(?:\.\d+)?))?""",
        RegexOption.IGNORE_CASE,
    )

    /** Returns 10 band gains in dB (`-12f..+12f`), or null if text is not a recognized AutoEQ preset. */
    fun parse(raw: String): List<Float>? {
        val text = raw.trim()
        if (text.isBlank()) return null

        // 1. Equalizer APO / Peace Parametric EQ format
        val apoMatches = APO_FILTER.findAll(text).toList()
        if (apoMatches.isNotEmpty()) {
            val out = FloatArray(BAND_FREQS_HZ.size)
            for (match in apoMatches) {
                val type = match.groupValues[1].uppercase()
                val fc = match.groupValues[2].toDoubleOrNull() ?: continue
                val gain = match.groupValues[3].toDoubleOrNull() ?: continue
                val q = match.groupValues[4].toDoubleOrNull()?.coerceIn(0.2, 12.0) ?: 1.41
                for (i in BAND_FREQS_HZ.indices) {
                    val f = BAND_FREQS_HZ[i].toDouble()
                    val octDist = ln(f / fc) / ln(2.0)
                    val contrib = when (type) {
                        "PK" -> {
                            // Bell response approximation matching parametric filter width
                            val bw = 1.0 / q
                            gain / (1.0 + (octDist / (bw * 0.65)).pow(2.0))
                        }
                        "LSC", "LS" -> {
                            // Low shelf transitions smoothly around fc
                            gain / (1.0 + (f / fc).pow(2.5))
                        }
                        "HSC", "HS" -> {
                            // High shelf transitions smoothly around fc
                            gain / (1.0 + (fc / f).pow(2.5))
                        }
                        else -> 0.0
                    }
                    out[i] += contrib.toFloat()
                }
            }
            return out.map { it.coerceIn(-12f, 12f) }
        }

        // 2. Wavelet / AutoEQ GraphicEQ format
        val body = text.substringAfter("GraphicEQ:", text)
        val points = GRAPHIC_PAIR.findAll(body)
            .mapNotNull { m ->
                val f = m.groupValues[1].toFloatOrNull() ?: return@mapNotNull null
                val g = m.groupValues[2].toFloatOrNull() ?: return@mapNotNull null
                if (f in 10f..24000f && g in -24f..24f) f to g else null
            }
            .sortedBy { it.first }
            .toList()

        if (points.size < 3) return null

        return BAND_FREQS_HZ.map { target ->
            interpolateLogFreq(points, target).coerceIn(-12f, 12f)
        }
    }

    private fun interpolateLogFreq(points: List<Pair<Float, Float>>, targetHz: Float): Float {
        if (targetHz <= points.first().first) return points.first().second
        if (targetHz >= points.last().first) return points.last().second
        val logTarget = ln(targetHz.toDouble())
        for (i in 0 until points.lastIndex) {
            val (f0, g0) = points[i]
            val (f1, g1) = points[i + 1]
            if (targetHz in f0..f1) {
                val l0 = ln(f0.toDouble())
                val l1 = ln(f1.toDouble())
                val frac = if (l1 > l0) ((logTarget - l0) / (l1 - l0)).toFloat() else 0f
                return g0 + (g1 - g0) * frac
            }
        }
        return 0f
    }
}

/**
 * Persistent audio configuration store for Sur's 64-bit studio mastering engine.
 * Replaces legacy Android DynamicsProcessing / BassBoost so audio stays purely in
 * Sur's 32-bit float / 64-bit DSP pipeline with zero OEM compression or mud.
 */
class SurAudioEnhancer(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("sur_audio_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Volatile
    var config: SurAudioConfig = loadSavedConfig()
        private set

    val profile: SurSoundProfile
        get() = config.profile

    private fun loadSavedConfig(): SurAudioConfig {
        val rawJson = prefs.getString("audio_config_v2", null)
        if (!rawJson.isNullOrBlank()) {
            runCatching { return json.decodeFromString<SurAudioConfig>(rawJson) }
        }
        // Seamless migration from v1.2.x sound_profile
        val legacy = prefs.getString("sound_profile", SurSoundProfile.STUDIO.name)
        val migratedProfile = runCatching {
            SurSoundProfile.valueOf(legacy ?: SurSoundProfile.STUDIO.name)
        }.getOrDefault(SurSoundProfile.STUDIO)
        return SurAudioConfig(profile = migratedProfile)
    }

    private fun persist(next: SurAudioConfig) {
        config = next
        prefs.edit()
            .putString("audio_config_v2", json.encodeToString(next))
            .putString("sound_profile", next.profile.name)
            .apply()
    }

    fun updateConfig(transform: (SurAudioConfig) -> SurAudioConfig): SurAudioConfig {
        val updated = transform(config)
        val normalized = updated.copy(
            customBandsDb = List(10) { i -> updated.customBandsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f) },
            stereoWidth = updated.stereoWidth.coerceIn(0f, 1f),
        )
        persist(normalized)
        return normalized
    }

    fun setProfile(newProfile: SurSoundProfile): SurAudioConfig = updateConfig { it.copy(profile = newProfile) }

    fun cycleProfile(): SurSoundProfile {
        val next = config.profile.next()
        setProfile(next)
        return next
    }

    fun setCustomBand(index: Int, gainDb: Float): SurAudioConfig = updateConfig { cur ->
        val base = if (cur.profile == SurSoundProfile.CUSTOM) {
            cur.customBandsDb.toMutableList()
        } else {
            cur.effectiveBandsDb().toMutableList()
        }
        while (base.size < 10) base.add(0f)
        if (index in 0..9) base[index] = gainDb.coerceIn(-12f, 12f)
        cur.copy(profile = SurSoundProfile.CUSTOM, customBandsDb = base, autoEqName = null)
    }

    fun applyHeadphonePreset(name: String, bandsDb: List<Float>): SurAudioConfig = updateConfig { cur ->
        cur.copy(
            profile = SurSoundProfile.CUSTOM,
            customBandsDb = List(10) { i -> bandsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f) },
            autoEqName = name,
        )
    }

    fun resetCustomEq(): SurAudioConfig = updateConfig { cur ->
        cur.copy(profile = SurSoundProfile.CUSTOM, customBandsDb = List(10) { 0f }, autoEqName = null)
    }

    fun attachToSession(@Suppress("UNUSED_PARAMETER") audioSessionId: Int) {
        // Sur's 64-bit float Mastering DSP runs directly inside ExoPlayer's AudioSink
        // rather than Android's 16-bit OEM DynamicsProcessing bus.
    }

    fun release() {
        // Nothing external to release
    }
}

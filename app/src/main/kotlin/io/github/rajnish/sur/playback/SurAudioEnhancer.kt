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
    CUSTOM("Custom EQ", "Your 10-band studio curve & surgical AutoEQ"),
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

/**
 * Exact surgical parametric EQ filter executed directly in 64-bit Double precision
 * at its native frequency [freqHz] and [q] factor (zero octave-band quantization).
 */
@Serializable
data class SurParametricFilter(
    val type: String = "PK", // "PK", "LSC", "HSC"
    val freqHz: Float,
    val gainDb: Float,
    val q: Float = 1.4142f,
)

@Serializable
data class SurAudioConfig(
    val profile: SurSoundProfile = SurSoundProfile.STUDIO,
    val customBandsDb: List<Float> = List(10) { 0f },
    val parametricFilters: List<SurParametricFilter> = emptyList(),
    val parametricPreampDb: Float = 0f,
    val stereoWidth: Float = 0.14f,
    val crossfeed: SurCrossfeedMode = SurCrossfeedMode.OFF,
    val loudnessNorm: Boolean = true,
    val bitPerfectUsb: Boolean = true,
    val analogWarmth: Boolean = true,
    val autoEqName: String? = null,
) {
    /** True when exact surgical parametric filters are executing directly instead of 10-band approximation. */
    val hasActiveParametricFilters: Boolean
        get() = profile == SurSoundProfile.CUSTOM && parametricFilters.isNotEmpty()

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
    val parametricFilters: List<SurParametricFilter> = emptyList(),
    val preampDb: Float = 0f,
)

data class SurParsedAutoEq(
    val bandsDb: List<Float>,
    val parametricFilters: List<SurParametricFilter>,
    val preampDb: Float,
)

/**
 * Parses standard AutoEQ / Wavelet (`GraphicEQ: f g; ...`) and Equalizer APO / Peace
 * (`Preamp: ... dB`, `Filter N: ON PK/LSC/HSC Fc ... Hz Gain ... dB Q ...`) presets.
 * Preserves exact surgical parametric filters (`Fc`, `Q`, `Gain`) when present!
 */
object SurAutoEqParser {
    val BAND_FREQS_HZ = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val BAND_LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    val BUILTIN_PRESETS: List<SurHeadphonePreset> = listOf(
        SurHeadphonePreset(
            name = "Harman 2019",
            subtitle = "Studio reference target (surgical PEQ)",
            bandsDb = listOf(2.4f, 2.0f, 0.2f, -0.9f, -0.3f, 0.0f, 1.0f, 1.6f, 1.4f, 1.8f),
            parametricFilters = listOf(
                SurParametricFilter("LSC", 95f, 2.4f, 0.71f),
                SurParametricFilter("PK", 230f, -0.9f, 1.20f),
                SurParametricFilter("PK", 3100f, 1.5f, 1.15f),
                SurParametricFilter("HSC", 10500f, 1.8f, 0.71f),
            ),
            preampDb = -2.2f,
        ),
        SurHeadphonePreset(
            name = "Galaxy Buds Pro",
            subtitle = "Surgical upper-mid smooth & sub extension",
            bandsDb = listOf(1.8f, 0.8f, -0.6f, -1.4f, -0.4f, 0.6f, 1.2f, -0.6f, 1.6f, 2.2f),
            parametricFilters = listOf(
                SurParametricFilter("LSC", 65f, 2.0f, 0.75f),
                SurParametricFilter("PK", 240f, -1.5f, 1.10f),
                SurParametricFilter("PK", 1850f, 1.4f, 1.60f),
                SurParametricFilter("PK", 4400f, -1.6f, 2.80f),
                SurParametricFilter("PK", 7800f, 1.8f, 2.00f),
                SurParametricFilter("HSC", 12000f, 2.0f, 0.75f),
            ),
            preampDb = -2.2f,
        ),
        SurHeadphonePreset(
            name = "Sony XM4 / XM5",
            subtitle = "Cuts 140-260 Hz bloat & opens vocals",
            bandsDb = listOf(0.5f, -1.8f, -3.4f, -2.6f, -0.6f, 0.8f, 2.2f, 2.6f, 2.0f, 2.4f),
            parametricFilters = listOf(
                SurParametricFilter("LSC", 48f, 1.2f, 0.70f),
                SurParametricFilter("PK", 145f, -3.8f, 0.85f),
                SurParametricFilter("PK", 290f, -1.8f, 1.40f),
                SurParametricFilter("PK", 2850f, 2.6f, 1.10f),
                SurParametricFilter("PK", 5200f, 2.2f, 1.80f),
                SurParametricFilter("HSC", 11000f, 2.4f, 0.71f),
            ),
            preampDb = -2.8f,
        ),
        SurHeadphonePreset(
            name = "AirPods Pro",
            subtitle = "Sub-bass extension & airy sparkle",
            bandsDb = listOf(2.6f, 1.8f, 0.4f, -0.8f, 0.0f, 0.4f, 0.8f, 1.4f, 2.0f, 2.6f),
            parametricFilters = listOf(
                SurParametricFilter("LSC", 78f, 2.6f, 0.71f),
                SurParametricFilter("PK", 260f, -0.9f, 1.25f),
                SurParametricFilter("PK", 3600f, 1.4f, 1.50f),
                SurParametricFilter("HSC", 9500f, 2.4f, 0.71f),
            ),
            preampDb = -2.6f,
        ),
        SurHeadphonePreset(
            name = "HD 600 / 650",
            subtitle = "Audiophile sub-bass lift & veil clear",
            bandsDb = listOf(4.2f, 2.8f, 0.4f, -1.2f, -0.4f, 0.0f, 0.6f, 1.4f, 1.6f, 2.0f),
            parametricFilters = listOf(
                SurParametricFilter("LSC", 85f, 4.4f, 0.71f),
                SurParametricFilter("PK", 210f, -1.4f, 1.15f),
                SurParametricFilter("PK", 3400f, -1.2f, 2.20f),
                SurParametricFilter("PK", 5600f, 1.8f, 1.90f),
                SurParametricFilter("HSC", 11500f, 2.0f, 0.71f),
            ),
            preampDb = -4.2f,
        ),
    )

    private val GRAPHIC_PAIR = Regex("""(\d+(?:\.\d+)?)\s+(-?\d+(?:\.\d+)?)""")
    private val PREAMP_REGEX = Regex("""Preamp\s*:\s*(-?\d+(?:\.\d+)?)\s*dB""", RegexOption.IGNORE_CASE)
    private val APO_FILTER = Regex(
        """Filter\s+\d+\s*:\s*ON\s+(PK|LSC|HSC|LS|HS)\s+Fc\s+(\d+(?:\.\d+)?)\s*Hz\s+Gain\s+(-?\d+(?:\.\d+)?)\s*dB(?:\s+Q\s+(\d+(?:\.\d+)?))?""",
        RegexOption.IGNORE_CASE,
    )

    /** Backward-compatible 10-band parse helper. */
    fun parse(raw: String): List<Float>? = parseDetailed(raw)?.bandsDb

    /** Full parser returning exact surgical parametric filters (when APO/Peace format) + 10-band curve. */
    fun parseDetailed(raw: String): SurParsedAutoEq? {
        val text = raw.trim()
        if (text.isBlank()) return null

        val preamp = PREAMP_REGEX.find(text)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.coerceIn(-18f, 6f) ?: 0f

        // 1. Equalizer APO / Peace Parametric EQ format -> preserve EXACT Fc / Q / Gain filters!
        val apoMatches = APO_FILTER.findAll(text).toList()
        if (apoMatches.isNotEmpty()) {
            val filters = ArrayList<SurParametricFilter>(apoMatches.size.coerceAtMost(16))
            val out = FloatArray(BAND_FREQS_HZ.size)
            for (match in apoMatches.take(16)) {
                val rawType = match.groupValues[1].uppercase()
                val type = when (rawType) {
                    "LS", "LSC" -> "LSC"
                    "HS", "HSC" -> "HSC"
                    else -> "PK"
                }
                val fc = match.groupValues[2].toDoubleOrNull()?.coerceIn(16.0, 22000.0) ?: continue
                val gain = match.groupValues[3].toDoubleOrNull()?.coerceIn(-18.0, 18.0) ?: continue
                val q = match.groupValues[4].toDoubleOrNull()?.coerceIn(0.2, 16.0) ?: 1.4142
                filters.add(SurParametricFilter(type, fc.toFloat(), gain.toFloat(), q.toFloat()))

                for (i in BAND_FREQS_HZ.indices) {
                    val f = BAND_FREQS_HZ[i].toDouble()
                    val octDist = ln(f / fc) / ln(2.0)
                    val contrib = when (type) {
                        "PK" -> {
                            val bw = 1.0 / q
                            gain / (1.0 + (octDist / (bw * 0.65)).pow(2.0))
                        }
                        "LSC" -> gain / (1.0 + (f / fc).pow(2.5))
                        "HSC" -> gain / (1.0 + (fc / f).pow(2.5))
                        else -> 0.0
                    }
                    out[i] += contrib.toFloat()
                }
            }
            if (filters.isNotEmpty()) {
                return SurParsedAutoEq(
                    bandsDb = out.map { it.coerceIn(-12f, 12f) },
                    parametricFilters = filters,
                    preampDb = preamp,
                )
            }
        }

        // 2. Wavelet / AutoEQ GraphicEQ format -> interpolate cleanly onto 10 studio bands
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

        val bands = BAND_FREQS_HZ.map { target ->
            interpolateLogFreq(points, target).coerceIn(-12f, 12f)
        }
        return SurParsedAutoEq(
            bandsDb = bands,
            parametricFilters = emptyList(),
            preampDb = preamp,
        )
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
            parametricFilters = updated.parametricFilters.take(16),
            parametricPreampDb = updated.parametricPreampDb.coerceIn(-18f, 6f),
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
        // Switching to manual 10-band fader editing clears surgical PEQ override so sliders match 1:1
        cur.copy(
            profile = SurSoundProfile.CUSTOM,
            customBandsDb = base,
            parametricFilters = emptyList(),
            parametricPreampDb = 0f,
            autoEqName = null,
        )
    }

    fun applyHeadphonePreset(
        name: String,
        bandsDb: List<Float>,
        parametricFilters: List<SurParametricFilter> = emptyList(),
        preampDb: Float = 0f,
    ): SurAudioConfig = updateConfig { cur ->
        cur.copy(
            profile = SurSoundProfile.CUSTOM,
            customBandsDb = List(10) { i -> bandsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f) },
            parametricFilters = parametricFilters.take(16),
            parametricPreampDb = preampDb.coerceIn(-18f, 6f),
            autoEqName = name,
        )
    }

    fun resetCustomEq(): SurAudioConfig = updateConfig { cur ->
        cur.copy(
            profile = SurSoundProfile.CUSTOM,
            customBandsDb = List(10) { 0f },
            parametricFilters = emptyList(),
            parametricPreampDb = 0f,
            autoEqName = null,
        )
    }

    fun attachToSession(@Suppress("UNUSED_PARAMETER") audioSessionId: Int) = Unit
    fun release() = Unit
}

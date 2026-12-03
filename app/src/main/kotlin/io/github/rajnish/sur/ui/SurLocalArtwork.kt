package io.github.rajnish.sur.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.disk.DiskCache
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.memory.MemoryCache
import coil.request.Options
import io.github.rajnish.sur.R
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okio.Buffer
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class VinylPalette(
    val sleeveCenter: Color,
    val sleeveEdge: Color,
    val ink: Color,
    val backdropTint: Color,
)

/**
 * Provides:
 * 1. Optional local hero/fallback artwork from gitignored `assets/images/sur_hero_bg.webp`
 *    (public builds omit this file and automatically use Sur's dynamic color-shifting vinyl art).
 * 2. Deterministic per-track curated vinyl-sleeve color palettes so every untagged song gets its
 *    own signature color across thumbnails, Now Playing, adaptive accents, and home screen widgets.
 * 3. A shared Coil [ImageLoader] with a custom [EmbeddedAudioArtFetcher] (`sur-art://...`) that
 *    extracts cover art directly from each individual audio file via [MediaMetadataRetriever]
 *    instead of relying on Android MediaStore's shared `albumId` cover cache.
 */
object SurLocalArtwork {
    const val EMBEDDED_ART_SCHEME = "sur-art"
    private const val HERO_ASSET_PATH = "images/sur_hero_bg.webp"

    private val vinylPalettes = listOf(
        VinylPalette(Color(0xFF261F4D), Color(0xFF121024), Color(0xFFB59CFF), Color(0xFF2B205C)), // Midnight Indigo
        VinylPalette(Color(0xFF47251D), Color(0xFF1E100E), Color(0xFFFFB78A), Color(0xFF4A251B)), // Warm Terracotta
        VinylPalette(Color(0xFF143C36), Color(0xFF0A1D1B), Color(0xFF7CF2D2), Color(0xFF153D36)), // Deep Emerald
        VinylPalette(Color(0xFF4A1931), Color(0xFF1F0C17), Color(0xFFFF92BE), Color(0xFF4A1B33)), // Crimson Rose
        VinylPalette(Color(0xFF143347), Color(0xFF0A1824), Color(0xFF7CD6FF), Color(0xFF16354A)), // Ocean Teal
        VinylPalette(Color(0xFF3A1D4D), Color(0xFF190D24), Color(0xFFE09EFF), Color(0xFF3C1F52)), // Royal Plum
        VinylPalette(Color(0xFF1A2952), Color(0xFF0C1326), Color(0xFF8EB8FF), Color(0xFF1B2B54)), // Cobalt Night
        VinylPalette(Color(0xFF453014), Color(0xFF1E160A), Color(0xFFFFD07A), Color(0xFF473114)), // Amber Espresso
        VinylPalette(Color(0xFF213D1C), Color(0xFF0E1C0D), Color(0xFFA8F096), Color(0xFF223F1D)), // Forest Sage
        VinylPalette(Color(0xFF4D1E26), Color(0xFF210E13), Color(0xFFFF9E9E), Color(0xFF4D1F28)), // Sunset Coral
    )

    @Volatile
    private var loaded = false

    @Volatile
    private var cachedBitmap: Bitmap? = null

    @Volatile
    private var cachedImageBitmap: ImageBitmap? = null

    @Volatile
    private var cachedVinylBitmap: Bitmap? = null

    @Volatile
    private var sharedLoader: ImageLoader? = null

    fun paletteForTrack(seed: String): VinylPalette {
        val norm = seed.trim().lowercase()
        if (norm.isEmpty()) return vinylPalettes[0]
        val hash = abs(norm.hashCode())
        return vinylPalettes[hash % vinylPalettes.size]
    }

    fun embeddedArtUriFor(audioUri: String): String =
        "$EMBEDDED_ART_SCHEME://${Uri.encode(audioUri)}"

    fun decodeAudioUriFromArtUri(artUri: String): String? {
        val prefix = "$EMBEDDED_ART_SCHEME://"
        if (!artUri.startsWith(prefix)) return null
        return Uri.decode(artUri.removePrefix(prefix)).takeIf { it.isNotBlank() }
    }

    fun extractEmbeddedPicture(context: Context, audioUriStr: String): ByteArray? {
        val mmr = MediaMetadataRetriever()
        return try {
            val uri = Uri.parse(audioUriStr)
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                mmr.setDataSource(uri.path)
            } else {
                mmr.setDataSource(context.applicationContext, uri)
            }
            mmr.embeddedPicture?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        } finally {
            try {
                mmr.release()
            } catch (_: Exception) {
                // Ignore release errors
            }
        }
    }

    fun extractEmbeddedPictureFromArtUri(context: Context, artUri: String): ByteArray? {
        val audioUri = decodeAudioUriFromArtUri(artUri) ?: return null
        return extractEmbeddedPicture(context, audioUri)
    }

    // Dedicated low-priority thumbnail client so loading 20+ search thumbnails NEVER starves audio chunks or search API!
    private val thumbnailHttpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 8
            maxRequestsPerHost = 4
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(3, 60, TimeUnit.SECONDS))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    fun imageLoader(context: Context): ImageLoader {
        sharedLoader?.let { return it }
        return synchronized(this) {
            sharedLoader ?: ImageLoader.Builder(context.applicationContext)
                .okHttpClient { thumbnailHttpClient }
                .allowRgb565(true)
                .memoryCache {
                    MemoryCache.Builder(context.applicationContext)
                        .maxSizePercent(0.10)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(File(context.applicationContext.cacheDir, "sur_art_cache"))
                        .maxSizeBytes(24L * 1024L * 1024L)
                        .build()
                }
                .components {
                    add(EmbeddedAudioArtFetcher.Factory(context.applicationContext))
                }
                .build()
                .also { sharedLoader = it }
        }
    }

    fun trimMemory() {
        sharedLoader?.memoryCache?.clear()
        cachedVinylBitmap = null
    }

    fun heroBitmap(context: Context): Bitmap? {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val bmp = runCatching {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        context.applicationContext.assets.open(HERO_ASSET_PATH).use { stream ->
                            BitmapFactory.decodeStream(stream, null, bounds)
                        }
                        var sample = 1
                        while (bounds.outWidth / sample > 960 || bounds.outHeight / sample > 960) {
                            sample *= 2
                        }
                        val opts = BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = Bitmap.Config.RGB_565
                        }
                        context.applicationContext.assets.open(HERO_ASSET_PATH).use { stream ->
                            BitmapFactory.decodeStream(stream, null, opts)
                        }
                    }.getOrNull()
                    cachedBitmap = bmp
                    cachedImageBitmap = bmp?.asImageBitmap()
                    loaded = true
                }
            }
        }
        return cachedBitmap
    }

    fun heroImageBitmap(context: Context): ImageBitmap? {
        if (!loaded) heroBitmap(context)
        return cachedImageBitmap
    }

    /**
     * Renders the hand-drawn vinyl drawable tinted with the track's deterministic palette onto a
     * square Bitmap (used by the Home Screen Widget on public builds when a track has no art).
     */
    fun renderTintedVinylBitmap(context: Context, seed: String, sizePx: Int = 420): Bitmap? {
        return try {
            val mask = cachedVinylBitmap ?: synchronized(this) {
                cachedVinylBitmap ?: BitmapFactory.decodeResource(
                    context.applicationContext.resources,
                    R.drawable.sur_default_vinyl,
                )?.also { cachedVinylBitmap = it }
            } ?: return null

            val palette = paletteForTrack(seed)
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    sizePx * 0.5f,
                    sizePx * 0.45f,
                    sizePx * 0.72f,
                    palette.sleeveCenter.toArgb(),
                    palette.sleeveEdge.toArgb(),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), bgPaint)

            val pad = (sizePx * 0.04f).toInt()
            val dst = Rect(pad, pad, sizePx - pad, sizePx - pad)
            val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(palette.ink.toArgb(), PorterDuff.Mode.SRC_IN)
            }
            canvas.drawBitmap(mask, null, dst, inkPaint)
            out
        } catch (_: Exception) {
            null
        }
    }

    private class EmbeddedAudioArtFetcher(
        private val context: Context,
        private val artUri: String,
    ) : Fetcher {
        override suspend fun fetch(): FetchResult {
            val bytes = extractEmbeddedPictureFromArtUri(context, artUri)
                ?: throw IOException("No embedded cover art for $artUri")
            return SourceResult(
                source = ImageSource(Buffer().write(bytes), context),
                mimeType = null,
                dataSource = DataSource.DISK,
            )
        }

        class Factory(private val context: Context) : Fetcher.Factory<Uri> {
            override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
                if (data.scheme != EMBEDDED_ART_SCHEME) return null
                return EmbeddedAudioArtFetcher(context, data.toString())
            }
        }
    }
}

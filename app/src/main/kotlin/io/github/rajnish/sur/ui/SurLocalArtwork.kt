package io.github.rajnish.sur.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import okio.Buffer
import java.io.IOException

/**
 * Provides:
 * 1. Optional local hero/fallback artwork from gitignored `assets/images/sur_hero_bg.webp`
 *    (public builds omit this file and cleanly receive `null`, falling back to default UI icons).
 * 2. A shared Coil [ImageLoader] with a custom [EmbeddedAudioArtFetcher] (`sur-art://...`) that
 *    extracts cover art directly from each individual audio file via [MediaMetadataRetriever]
 *    instead of relying on Android MediaStore's shared `albumId` cover cache.
 */
object SurLocalArtwork {
    const val EMBEDDED_ART_SCHEME = "sur-art"
    private const val HERO_ASSET_PATH = "images/sur_hero_bg.webp"

    @Volatile
    private var loaded = false

    @Volatile
    private var cachedBitmap: Bitmap? = null

    @Volatile
    private var cachedImageBitmap: ImageBitmap? = null

    @Volatile
    private var sharedLoader: ImageLoader? = null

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

    fun imageLoader(context: Context): ImageLoader {
        sharedLoader?.let { return it }
        return synchronized(this) {
            sharedLoader ?: ImageLoader.Builder(context.applicationContext)
                .components {
                    add(EmbeddedAudioArtFetcher.Factory(context.applicationContext))
                }
                .build()
                .also { sharedLoader = it }
        }
    }

    fun heroBitmap(context: Context): Bitmap? {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val bmp = runCatching {
                        context.applicationContext.assets.open(HERO_ASSET_PATH).use { stream ->
                            BitmapFactory.decodeStream(stream)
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

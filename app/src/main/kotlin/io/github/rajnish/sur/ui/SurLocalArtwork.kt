package io.github.rajnish.sur.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Loads optional local artwork from `assets/images/sur_hero_bg.webp` once and caches it in memory.
 * Public builds that omit the gitignored personal image cleanly receive `null` and fall back to
 * the default dark card / music-note icons.
 */
object SurLocalArtwork {
    private const val HERO_ASSET_PATH = "images/sur_hero_bg.webp"

    @Volatile
    private var loaded = false

    @Volatile
    private var cachedBitmap: Bitmap? = null

    @Volatile
    private var cachedImageBitmap: ImageBitmap? = null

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
}

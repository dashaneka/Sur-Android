package io.github.rajnish.sur.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import io.github.rajnish.sur.MainActivity
import io.github.rajnish.sur.R
import io.github.rajnish.sur.playback.SurPlaybackHub
import io.github.rajnish.sur.playback.SurPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Universal auto-resizing Android Home Screen Widget.
 * Adapts cleanly across ALL Android launchers (One UI, Pixel, Nothing, OnePlus, Xiaomi, Nova, etc.)
 * and all sizes: 2x1 / 3x1 / 4x1 slim bar, 2x2 / 3x2 full-bleed art card, and 4x2 / 5x2 wide card.
 */
class SurWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateWidgets(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH -> requestUpdate(context)
            SurPlaybackService.ACTION_TOGGLE_PLAY -> SurPlaybackHub.togglePlayPause()
            SurPlaybackService.ACTION_NEXT -> SurPlaybackHub.skipNext()
            SurPlaybackService.ACTION_PREV -> SurPlaybackHub.skipPrevious()
        }
    }

    companion object {
        private const val ACTION_REFRESH = "io.github.rajnish.sur.widget.REFRESH"
        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun requestUpdate(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, SurWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                updateWidgets(context, mgr, ids)
            }
        }

        private fun updateWidgets(
            context: Context,
            manager: AppWidgetManager,
            widgetIds: IntArray,
        ) {
            val snap = SurPlaybackHub.state.value
            val track = snap.currentTrack

            for (id in widgetIds) {
                val views = buildResponsiveViews(
                    context = context,
                    options = manager.getAppWidgetOptions(id),
                    title = track?.title,
                    subtitle = track?.subtitle,
                    isPlaying = snap.isPlaying,
                    squareArt = null,
                    thumbArt = null,
                )
                manager.updateAppWidget(id, views)
            }

            if (track != null) {
                val artUri = track.artworkUri
                widgetScope.launch {
                    val rawBmp = (if (!artUri.isNullOrBlank()) loadWidgetBitmap(context, artUri) else null)
                        ?: io.github.rajnish.sur.ui.SurLocalArtwork.heroBitmap(context)
                        ?: io.github.rajnish.sur.ui.SurLocalArtwork.renderTintedVinylBitmap(
                            context,
                            "${track.title}|${track.artist}",
                        )
                        ?: return@launch
                    val cardBmp = centerCropRounded(rawBmp, 420, 420, 44f)
                    val thumbBmp = centerCropRounded(rawBmp, 180, 180, 32f)
                    for (id in widgetIds) {
                        val updated = buildResponsiveViews(
                            context = context,
                            options = manager.getAppWidgetOptions(id),
                            title = track.title,
                            subtitle = track.subtitle,
                            isPlaying = snap.isPlaying,
                            squareArt = cardBmp,
                            thumbArt = thumbBmp,
                        )
                        manager.updateAppWidget(id, updated)
                    }
                }
            }
        }

        private fun buildResponsiveViews(
            context: Context,
            options: Bundle,
            title: String?,
            subtitle: String?,
            isPlaying: Boolean,
            squareArt: Bitmap?,
            thumbArt: Bitmap?,
        ): RemoteViews {
            val compactBar = buildLayout(
                context, R.layout.widget_sur, title, subtitle, isPlaying, thumbArt, hidePrev = false,
            )
            val ultraCompactBar = buildLayout(
                context, R.layout.widget_sur, title, subtitle, isPlaying, thumbArt, hidePrev = true,
            )
            val squareCard = buildLayout(
                context, R.layout.widget_sur_square, title, subtitle, isPlaying, squareArt, hidePrev = false,
            )
            val wideCard = buildLayout(
                context, R.layout.widget_sur_large, title, subtitle, isPlaying, thumbArt, hidePrev = false,
            )

            // Android 12+ (API 31+): Provide a responsive SizeF map so launchers automatically pick
            // the best layout dynamically on every grid/screen density and during live resize drags!
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val viewMapping = mapOf(
                    SizeF(110f, 60f) to ultraCompactBar,
                    SizeF(230f, 60f) to compactBar,
                    SizeF(130f, 125f) to squareCard,
                    SizeF(295f, 125f) to wideCard,
                )
                return RemoteViews(viewMapping)
            }

            // Android 8-11 fallback: inspect AppWidgetOptions width/height directly
            val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 120)
            return when {
                minH >= 125 && minW >= 295 -> wideCard
                minH >= 125 -> squareCard
                minW < 220 -> ultraCompactBar
                else -> compactBar
            }
        }

        private fun buildLayout(
            context: Context,
            layoutRes: Int,
            title: String?,
            subtitle: String?,
            isPlaying: Boolean,
            art: Bitmap?,
            hidePrev: Boolean,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, layoutRes)
            views.setTextViewText(R.id.widget_title, title?.ifBlank { "Sur" } ?: "Sur")
            views.setTextViewText(
                R.id.widget_subtitle,
                subtitle?.ifBlank { "Tap to listen" } ?: "Tap to open music",
            )
            views.setImageViewResource(
                R.id.widget_play,
                if (isPlaying) R.drawable.ic_widget_pause_dark else R.drawable.ic_widget_play_dark,
            )
            if (art != null) {
                views.setImageViewBitmap(R.id.widget_art, art)
            } else {
                views.setImageViewResource(R.id.widget_art, R.drawable.ic_widget_note)
            }
            views.setViewVisibility(R.id.widget_prev, if (hidePrev) View.GONE else View.VISIBLE)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPi = PendingIntent.getActivity(
                context,
                10,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPi)
            views.setOnClickPendingIntent(R.id.widget_art, openPi)

            views.setOnClickPendingIntent(R.id.widget_prev, actionPendingIntent(context, SurPlaybackService.ACTION_PREV, 11))
            views.setOnClickPendingIntent(R.id.widget_play, actionPendingIntent(context, SurPlaybackService.ACTION_TOGGLE_PLAY, 12))
            views.setOnClickPendingIntent(R.id.widget_next, actionPendingIntent(context, SurPlaybackService.ACTION_NEXT, 13))
            return views
        }

        private fun actionPendingIntent(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, SurWidgetProvider::class.java).apply { this.action = action }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private suspend fun loadWidgetBitmap(context: Context, uri: String): Bitmap? {
            return try {
                val loader = io.github.rajnish.sur.ui.SurLocalArtwork.imageLoader(context)
                val req = ImageRequest.Builder(context)
                    .data(uri)
                    .size(480)
                    .allowHardware(false)
                    .build()
                val res = loader.execute(req)
                (res as? SuccessResult)?.drawable?.let { (it as? BitmapDrawable)?.bitmap }
            } catch (_: Exception) {
                null
            }
        }

        private fun centerCropRounded(src: Bitmap, targetW: Int, targetH: Int, radiusPx: Float): Bitmap {
            val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val dstRect = RectF(0f, 0f, targetW.toFloat(), targetH.toFloat())
            canvas.drawRoundRect(dstRect, radiusPx, radiusPx, paint)

            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            val srcRatio = src.width.toFloat() / src.height.toFloat()
            val dstRatio = targetW.toFloat() / targetH.toFloat()
            val srcRect = if (srcRatio > dstRatio) {
                val cropW = (src.height * dstRatio).toInt()
                val left = (src.width - cropW) / 2
                Rect(left, 0, left + cropW, src.height)
            } else {
                val cropH = (src.width / dstRatio).toInt()
                val top = (src.height - cropH) / 2
                Rect(0, top, src.width, top + cropH)
            }
            canvas.drawBitmap(src, srcRect, dstRect, paint)
            return out
        }
    }
}

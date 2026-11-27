package io.github.rajnish.sur.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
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
 * Universal Android Home Screen Widget (works on Pixel, One UI, Nothing, OnePlus, Nova, etc.).
 */
class SurWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH -> {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, SurWidgetProvider::class.java))
                if (ids.isNotEmpty()) updateWidgets(context, mgr, ids)
            }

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
            val views = buildViews(context, track?.title, track?.subtitle, snap.isPlaying, null)
            widgetIds.forEach { manager.updateAppWidget(it, views) }

            val artUri = track?.artworkUri
            if (!artUri.isNullOrBlank()) {
                widgetScope.launch {
                    val bmp = loadWidgetBitmap(context, artUri)
                    if (bmp != null) {
                        val updated = buildViews(context, track.title, track.subtitle, snap.isPlaying, bmp)
                        widgetIds.forEach { manager.updateAppWidget(it, updated) }
                    }
                }
            }
        }

        private fun buildViews(
            context: Context,
            title: String?,
            subtitle: String?,
            isPlaying: Boolean,
            art: Bitmap?,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_sur)
            views.setTextViewText(R.id.widget_title, title?.ifBlank { "Sur" } ?: "Sur")
            views.setTextViewText(
                R.id.widget_subtitle,
                subtitle?.ifBlank { "Tap to listen" } ?: "Tap to open music",
            )
            views.setImageViewResource(
                R.id.widget_play,
                if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
            )
            if (art != null) {
                views.setImageViewBitmap(R.id.widget_art, art)
            } else {
                views.setImageViewResource(R.id.widget_art, R.drawable.ic_widget_note)
            }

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
                val loader = ImageLoader(context)
                val req = ImageRequest.Builder(context)
                    .data(uri)
                    .size(160)
                    .allowHardware(false)
                    .build()
                val res = loader.execute(req)
                (res as? SuccessResult)?.drawable?.let { (it as? BitmapDrawable)?.bitmap }
            } catch (_: Exception) {
                null
            }
        }
    }
}

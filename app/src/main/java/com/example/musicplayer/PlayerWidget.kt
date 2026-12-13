package com.example.musicplayer

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import androidx.media3.common.Player
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** Home screen widget: cover, title, artist and previous / play-pause / next. */
class PlayerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = push(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = push(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val p = Audio.active
        when (intent.action) {
            ACTION_TOGGLE -> p?.run {
                if (isPlaying) pause() else {
                    if (playbackState == Player.STATE_IDLE) prepare()
                    play()
                }
            }
            ACTION_NEXT -> p?.seekToNext()
            ACTION_PREVIOUS -> p?.seekToPrevious()
            else -> return
        }
        if (p == null) push(context) // widget outlived the player (process was killed): switch buttons to "open app"
    }

    companion object {
        private const val ACTION_TOGGLE = "com.example.musicplayer.widget.TOGGLE"
        private const val ACTION_NEXT = "com.example.musicplayer.widget.NEXT"
        private const val ACTION_PREVIOUS = "com.example.musicplayer.widget.PREVIOUS"
        private val scope = MainScope()
        private var artJob: Job? = null
        // The last song's pictures, so play/pause doesn't flash the placeholder while the cover reloads.
        private var shown: Triple<android.net.Uri, Bitmap, Bitmap>? = null

        fun push(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PlayerWidget::class.java))
            if (ids.isEmpty()) return
            artJob?.cancel()
            val p = Audio.active
            val art = p?.mediaMetadata?.artworkUri?.takeIf { p.currentMediaItem != null }
            shown?.takeIf { it.first == art }?.let { (_, cover, backdrop) -> return update(context, manager, ids, cover, backdrop) }
            update(context, manager, ids, null, null)
            if (art == null) return
            artJob = scope.launch {
                val request = ImageRequest.Builder(context).data(art).size(320).allowHardware(false).build()
                val cover = (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap ?: return@launch
                // Widgets can't blur live, so the backdrop is the cover shrunk to a few pixels; the launcher's
                // smooth scaling stretches it back into a soft blur.
                val backdrop = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(cover, 32, 32, true), 6, 6, true)
                shown = Triple(art, cover, backdrop)
                update(context, manager, ids, cover, backdrop)
            }
        }

        private fun update(context: Context, manager: AppWidgetManager, ids: IntArray, cover: Bitmap?, backdrop: Bitmap?) {
            val p = Audio.active
            val meta = p?.mediaMetadata
            val playing = p?.isPlaying == true
            val hasSong = p?.currentMediaItem != null
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            // Without a live player the buttons open the app: a broadcast can't start playback from the background.
            fun button(action: String) = if (p == null) open else PendingIntent.getBroadcast(
                context, action.hashCode(), Intent(context, PlayerWidget::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            fun views(layout: Int) = RemoteViews(context.packageName, layout).apply {
                setTextViewText(R.id.widget_title, meta?.title?.takeIf { hasSong } ?: context.getString(R.string.widget_idle_title))
                setTextViewText(R.id.widget_artist, meta?.artist?.takeIf { hasSong } ?: context.getString(R.string.widget_idle_subtitle))
                setImageViewResource(R.id.widget_play, if (playing) R.drawable.ic_w_pause else R.drawable.ic_w_play)
                setContentDescription(R.id.widget_play, context.getString(if (playing) R.string.widget_pause else R.string.widget_play))
                if (cover != null) setImageViewBitmap(R.id.widget_cover, cover) else setImageViewResource(R.id.widget_cover, R.drawable.ic_w_note)
                if (backdrop != null) setImageViewBitmap(R.id.widget_backdrop, backdrop) else setImageViewResource(R.id.widget_backdrop, android.R.color.transparent)
                setOnClickPendingIntent(R.id.widget_root, open)
                setOnClickPendingIntent(R.id.widget_play, button(ACTION_TOGGLE))
                setOnClickPendingIntent(R.id.widget_next, button(ACTION_NEXT))
                setOnClickPendingIntent(R.id.widget_prev, button(ACTION_PREVIOUS))
            }
            if (Build.VERSION.SDK_INT >= 31) {
                // The launcher picks the biggest layout that fits as the widget is resized.
                val sized = RemoteViews(mapOf(SizeF(200f, 40f) to views(R.layout.widget_player), SizeF(200f, TALL_DP) to views(R.layout.widget_player_large)))
                manager.updateAppWidget(ids, sized)
            } else ids.forEach { id ->
                val tall = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) >= TALL_DP.toInt()
                manager.updateAppWidget(id, views(if (tall) R.layout.widget_player_large else R.layout.widget_player))
            }
        }

        private const val TALL_DP = 170f
    }
}

package com.example.musicplayer

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick Settings tile: play or pause; with nothing loaded it opens Iris and resumes the last queue. */
class PlayTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val playing = Audio.active?.isPlaying == true
        tile.state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Iris"
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = if (playing) "Playing" else "Paused"
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (Audio.togglePlayback()) return onStartListening()
        val open = Intent(this, MainActivity::class.java).setAction(SHORTCUT_RESUME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(open)
        }
    }

    companion object {
        /** Asks the system to redraw the tile after playback starts or stops. */
        fun refresh(context: Context) {
            runCatching { requestListeningState(context, ComponentName(context, PlayTile::class.java)) }
        }
    }
}

const val SHORTCUT_SHUFFLE = "com.example.musicplayer.SHUFFLE_ALL"
const val SHORTCUT_RESUME = "com.example.musicplayer.RESUME"
const val SHORTCUT_FAVORITES = "com.example.musicplayer.FAVORITES"

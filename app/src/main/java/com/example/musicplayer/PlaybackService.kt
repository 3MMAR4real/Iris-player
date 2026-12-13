// Virtualizer (stereo widening) is deprecated in Android 16 but still works and has no drop-in replacement.
@file:Suppress("DEPRECATION")

package com.example.musicplayer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import com.google.android.gms.cast.framework.CastContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Plays music in the background and serves the library to the app, the notification, watches and Android Auto. */
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private var library: CarLibrary? = null

    override fun onCreate() {
        super.onCreate()
        val player = Audio.newPlayer(this)
        Audio.attach(this, player)
        session = MediaLibrarySession.Builder(this, player, CarLibrary(this).also { library = it })
            .setSessionActivity(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
            )
            .build()
            .also(Audio::bindSession)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        Audio.release(this)
        library?.release()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}

/**
 * Everything that must keep working with the app's screens closed: audio effects, crossfade, volume levelling,
 * smart shuffle, the sleep timer, the favorite button, saving the queue, play counts and the home screen widget.
 * Lives with the playback service, same process as the UI.
 */
object Audio {
    /** The player the session currently drives; a crossfade swaps in a new one. */
    var player: ExoPlayer? = null
        private set
    var equalizer: Equalizer? = null
        private set
    var bassBoost: BassBoost? = null
        private set
    var virtualizer: Virtualizer? = null
        private set
    private var dynamics: DynamicsProcessing? = null

    /** Overlap between songs in ms (0 = off). */
    var crossfadeMs by mutableIntStateOf(0)
        private set
    var levelling by mutableStateOf(false)
        private set
    val levellingSupported get() = Build.VERSION.SDK_INT >= 28
    var smartShuffle by mutableStateOf(true)
        private set
    /** Skips quiet stretches, such as the silent start and end of many downloads. */
    var skipSilence by mutableStateOf(false)
        private set
    /** Resumes when headphones or a Bluetooth headset connect. */
    var playOnConnect by mutableStateOf(false)
        private set
    /** SystemClock.elapsedRealtime() at which the sleep timer pauses playback. */
    var sleepAt by mutableStateOf<Long?>(null)
        private set
    var sleepAtEndOfSong by mutableStateOf(false)
        private set

    val FAVORITE = SessionCommand("com.example.musicplayer.FAVORITE", android.os.Bundle.EMPTY)

    private const val SLEEP_FADE_MS = 15_000L
    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var store: Store
    private var session: MediaSession? = null
    private val scope = MainScope()
    private var ticker: Job? = null
    private var positionSavedAt = 0L
    private var lastCounted: Long? = null
    private var outgoing: ExoPlayer? = null // the previous song, fading out during a crossfade
    private var fadeStartedAt = 0L

    private val musicAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()

    // Every player gets its own meter: during a crossfade both play at once, and the bars follow the incoming song.
    private val meters = java.util.WeakHashMap<Player, LevelMeter>()

    @Volatile private var levelsAskedAt = 0L

    fun newPlayer(context: Context): ExoPlayer {
        val meter = LevelMeter { SystemClock.uptimeMillis() - levelsAskedAt < 1000 }
        val renderers = object : androidx.media3.exoplayer.DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean) =
                androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(androidx.media3.exoplayer.audio.TeeAudioProcessor(meter)))
                    .build()
        }
        return ExoPlayer.Builder(context, renderers)
            .setAudioAttributes(musicAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { meters[it] = meter }
    }

    /** How loud each band of the playing song is right now (0..1), or null while casting (no audio reaches the phone). */
    fun audioLevels(): FloatArray? {
        levelsAskedAt = SystemClock.uptimeMillis()
        return if (casting) null else player?.let { p -> meters[p]?.levels(p) }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED)) {
                saveQueue()
            }
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED)) {
                PlayerWidget.push(app)
            }
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) PlayTile.refresh(app)
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) refreshFavoriteButton()
            Island.refresh(app)
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) {
                applyShuffle(justTurnedOn = events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED))
            }
            // Count a play once a song actually starts, not when a queue is merely loaded or restored.
            val id = player.currentMediaItem?.mediaId?.toLongOrNull()
            if (player.isPlaying && id != null && id != lastCounted) {
                lastCounted = id
                store.recordPlay(id)
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && sleepAtEndOfSong) {
                player?.pauseAtEndOfMediaItems = false
                sleepAtEndOfSong = false
            }
        }
    }

    // Kept as a field: SharedPreferences only holds listeners weakly.
    private val favoritesChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "playlists") refreshFavoriteButton()
    }

    fun attach(context: Context, exo: ExoPlayer) {
        app = context.applicationContext
        prefs = app.getSharedPreferences("player", Context.MODE_PRIVATE)
        store = Store(app)
        player = exo
        val sessionId = exo.audioSessionId
        equalizer = runCatching { Equalizer(0, sessionId) }.getOrNull()
        bassBoost = runCatching { BassBoost(0, sessionId) }.getOrNull()?.takeIf { it.strengthSupported }
        virtualizer = runCatching { Virtualizer(0, sessionId) }.getOrNull()?.takeIf { it.strengthSupported }
        dynamics = buildLevelling(sessionId)
        applySavedSettings()
        exo.addListener(listener)
        prefs.registerOnSharedPreferenceChangeListener(favoritesChanged)
        devicesPrimed = false
        app.getSystemService(AudioManager::class.java)?.registerAudioDeviceCallback(deviceCallback, null)
        setUpCast()
        ticker = scope.launch {
            while (isActive) {
                tick()
                // Fast ticks only while something needs them: a crossfade to start or run, or the sleep timer's fade.
                val fading = sleepAt?.let { it - SystemClock.elapsedRealtime() < SLEEP_FADE_MS + 1000 } == true
                delay(if (outgoing != null) 40 else if ((crossfadeMs > 0 && player?.isPlaying == true) || fading) 100 else 1000)
            }
        }
        PlayerWidget.push(app)
    }

    /** Applies the saved sound settings: at start, and again after a backup is restored. */
    fun applySavedSettings() {
        if (!ready) return
        equalizer?.let { eq ->
            runCatching {
                prefs.getString("eq_levels", null)?.split(',')?.forEachIndexed { band, level ->
                    if (band < eq.numberOfBands) eq.setBandLevel(band.toShort(), level.toShort())
                }
                eq.enabled = prefs.getBoolean("eq_enabled", false)
            }
        }
        bassBoost?.let { runCatching { applyStrength(it, prefs.getInt("bass", 0)) } }
        virtualizer?.let { runCatching { applyStrength(it, prefs.getInt("virtualizer", 0)) } }
        levelling = store.levelling
        runCatching { dynamics?.enabled = levelling }
        smartShuffle = store.smartShuffle
        crossfadeMs = prefs.getInt("fade_ms", 0)
        skipSilence = prefs.getBoolean("skip_silence", false)
        player?.skipSilenceEnabled = skipSilence
        playOnConnect = prefs.getBoolean("play_on_connect", false)
    }

    fun bindSession(s: MediaSession) {
        session = s
        refreshFavoriteButton()
    }

    /**
     * Volume levelling: one full-range compressor plus a limiter. Loud songs are brought down and the make-up gain
     * lifts quiet ones, so a mix of downloads plays at a similar loudness. Works without loudness tags in the files.
     */
    private fun buildLevelling(sessionId: Int): DynamicsProcessing? {
        if (Build.VERSION.SDK_INT < 28) return null
        return runCatching {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, false, 0, true, 1, false, 0, true,
            ).build()
            DynamicsProcessing(0, sessionId, config).apply {
                setMbcBandAllChannelsTo(0, DynamicsProcessing.MbcBand(true, 20_000f, 5f, 300f, 4f, -28f, 6f, -90f, 1f, 0f, 9f))
                setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f))
                enabled = levelling
            }
        }.getOrNull()
    }

    /** Sleep timer fade, and the crossfade: starting it near the end of a song and ramping both players. */
    private fun tick() {
        if (casting) {
            rememberCastState()
            castPlayer?.takeIf { sleepAtEndOfSong && castSleepItem != null && it.currentMediaItemIndex != castSleepItem }?.let {
                it.pause()
                sleepAtEndOfSong = false
                castSleepItem = null
            }
        }
        val p = player ?: return
        val now = SystemClock.elapsedRealtime()
        // The queue is saved on song changes and pauses; this keeps the position close too, for when the app is killed.
        if (!casting && p.isPlaying && now - positionSavedAt >= 15_000) {
            positionSavedAt = now
            store.savePosition(p.currentPosition)
        }
        if (crossfadeMs > 0 && outgoing == null && p.isPlaying && !p.pauseAtEndOfMediaItems &&
            p.repeatMode != Player.REPEAT_MODE_ONE && p.hasNextMediaItem() &&
            p.duration > crossfadeMs * 2L && (p.duration - p.currentPosition) / p.playbackParameters.speed in 1f..crossfadeMs.toFloat()
        ) startCrossfade(p, now)

        var volume = 1f
        sleepAt?.let { at ->
            val left = at - now
            if (left <= 0) {
                active?.pause() // the Cast device too
                endCrossfade()
                sleepAt = null
            } else if (left < SLEEP_FADE_MS) {
                volume *= left.toFloat() / SLEEP_FADE_MS
            }
        }
        var incoming = 1f
        outgoing?.let { old ->
            val t = ((now - fadeStartedAt).toFloat() / crossfadeMs.coerceAtLeast(1)).coerceIn(0f, 1f)
            // Equal-power curves, so the overlap doesn't sound quieter in the middle.
            incoming = sin(t * PI / 2).toFloat()
            old.volume = cos(t * PI / 2).toFloat() * volume
            // Done, or the listener paused or skipped: drop the old song.
            if (t >= 1f || !old.playWhenReady || old.playbackState == Player.STATE_ENDED || !p.playWhenReady) endCrossfade()
        }
        val target = (volume * if (outgoing != null) incoming else 1f).coerceIn(0f, 1f)
            .let { if (sleepAt == null && outgoing == null && !p.isPlaying) 1f else it }
        if (p.volume != target) p.volume = target
    }

    private fun startCrossfade(old: ExoPlayer, now: Long) {
        val s = session ?: return
        val next = newPlayer(app)
        // Same audio session as the old player, so the equalizer and effects keep applying to both.
        next.setAudioSessionId(old.audioSessionId)
        next.setMediaItems((0 until old.mediaItemCount).map(old::getMediaItemAt), old.nextMediaItemIndex, 0)
        next.repeatMode = old.repeatMode
        next.playbackParameters = old.playbackParameters
        next.skipSilenceEnabled = old.skipSilenceEnabled
        if (old.shuffleModeEnabled) {
            // Carry the whole shuffle order over, songs already heard included, so they don't come round again.
            val order = ArrayList<Int>()
            val timeline = old.currentTimeline
            var i = timeline.getFirstWindowIndex(true)
            while (i != C.INDEX_UNSET && order.size < old.mediaItemCount) {
                order += i
                i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
            }
            (0 until old.mediaItemCount).filter { it !in order }.forEach { order += it }
            next.setShuffleOrder(OwnOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), Random.nextLong())))
            next.shuffleModeEnabled = true
        }
        next.volume = 0f
        // The old player gives up audio focus (and keeps playing its last seconds) so the new one can take it.
        old.pauseAtEndOfMediaItems = true // it must not roll on into the next song, which the new player is already playing
        old.setAudioAttributes(musicAttributes, false)
        old.removeListener(listener)
        next.addListener(listener)
        next.prepare()
        next.play()
        s.player = next
        player = next
        outgoing = old
        fadeStartedAt = now
    }

    private fun endCrossfade() {
        outgoing?.release()
        outgoing = null
    }

    /**
     * A shuffle order this app built. ExoPlayer keeps it through queue edits by cloning it, and a new queue empties it
     * first, so a plain order in the player means a queue we haven't shuffled yet.
     */
    private class OwnOrder(private val d: ShuffleOrder) : ShuffleOrder by d {
        override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder = OwnOrder(d.cloneAndInsert(insertionIndex, insertionCount))
        override fun cloneAndMove(indexFrom: Int, indexToExclusive: Int, newIndexFrom: Int): ShuffleOrder =
            OwnOrder(d.cloneAndMove(indexFrom, indexToExclusive, newIndexFrom))
        override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): ShuffleOrder =
            d.cloneAndRemove(indexFrom, indexToExclusive).let { if (it.length == 0) it else OwnOrder(it) }
        override fun cloneAndClear(): ShuffleOrder = d.cloneAndClear()
    }

    /**
     * Shuffle starts at the current song (ExoPlayer's own order would start anywhere, and with repeat off the songs before
     * that point never play). Smart shuffle: favorites and often-played songs tend to come earlier, songs heard in the
     * last few days later, and the same artist rarely plays twice in a row.
     */
    private fun applyShuffle(justTurnedOn: Boolean) {
        val p = player ?: return
        val n = p.mediaItemCount
        val current = p.currentMediaItemIndex
        if (!p.shuffleModeEnabled || n < 2 || current !in 0 until n) return
        // Adding, removing or moving songs keeps our order; reshuffling would bring back songs already heard.
        if (!justTurnedOn && p.shuffleOrder is OwnOrder) return
        val items = (0 until n).map(p::getMediaItemAt)
        val (artists, weights) = if (!smartShuffle) List(n) { "" } to List(n) { 1.0 } else {
            val favorites = store.playlists().firstOrNull { it.id == FAVORITES_ID }?.songIds?.toSet().orEmpty()
            val stats = store.stats()
            val recent = System.currentTimeMillis() - 3 * 86_400_000L
            items.map { it.mediaMetadata.artist?.toString().orEmpty() } to items.map { item ->
                val id = item.mediaId.toLongOrNull()
                val stat = stats[id]
                // Without the recent-play penalty the same favorites led every shuffle, and each play made that worse.
                (1.0 + (if (id in favorites) 2.0 else 0.0) + min(stat?.count ?: 0, 20) * 0.1) *
                    (if (stat != null && stat.lastPlayed > recent) 0.3 else 1.0)
            }
        }
        val order = shuffleOrder(artists, weights, current, keepEarlier = justTurnedOn, Random.Default)
        p.setShuffleOrder(OwnOrder(ShuffleOrder.DefaultShuffleOrder(order, Random.nextLong())))
    }

    fun changeSmartShuffle(on: Boolean) {
        smartShuffle = on
        if (ready) store.smartShuffle = on
    }

    private fun favoriteButton(): CommandButton {
        val id = active?.currentMediaItem?.mediaId?.toLongOrNull()
        val fav = id != null && store.isFavorite(id)
        return CommandButton.Builder(if (fav) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
            .setDisplayName(if (fav) "Remove from favorites" else "Add to favorites")
            .setSessionCommand(FAVORITE)
            .build()
    }

    /** The heart on the notification, lock screen, watch and car follows the current song. */
    fun refreshFavoriteButton() {
        if (!ready) return
        session?.setMediaButtonPreferences(listOf(favoriteButton()))
    }

    fun mediaButtons() = if (ready) listOf(favoriteButton()) else emptyList()

    fun isFavorite(id: Long?) = id != null && ready && store.isFavorite(id)

    fun toggleCurrentFavorite() {
        val id = active?.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        store.toggleFavorite(id) // the prefs listener refreshes the button
    }


    // Cast: while a Cast device is connected the session drives a CastPlayer, and the phone's player waits paused.

    /** True while music plays on a Cast device instead of the phone. */
    var casting by mutableStateOf(false)
        private set
    /** Whether this phone can cast at all (needs Google Play services). */
    var castAvailable by mutableStateOf(false)
        private set
    private var castPlayer: CastPlayer? = null
    private var server: LanServer? = null
    private val castItems = java.util.concurrent.ConcurrentHashMap<String, MediaItem>() // mediaId -> the app's own item
    private var castState: SavedQueue? = null // where the Cast device was, kept since its queue clears as it disconnects
    private var castQueue: List<MediaItem> = emptyList()
    // The phone's whole queue while the Cast device plays a slice of it (from castFrom, castCount long): the slice
    // is put back in its place when casting stops, so a long queue isn't cut down to what the device was sent.
    private var castBase: List<MediaItem> = emptyList()
    private var castFrom = 0
    private var castCount = 0
    private var castShuffled = false
    private var castSleepItem: Int? = null

    /** The part of [items] to send to the Cast device, and where [start] is in it; remembers the rest. */
    fun castSlice(items: List<MediaItem>, start: Int): Pair<List<MediaItem>, Int> {
        val (slice, index) = queueWindow(items, start)
        castBase = items
        castFrom = start - index
        castCount = slice.size
        return slice to index
    }

    /** The queue in the order it plays (shuffled if shuffle is on), and where the current song is in it. */
    private fun playOrder(p: Player): Pair<List<MediaItem>, Int> {
        if (!p.shuffleModeEnabled) return (0 until p.mediaItemCount).map(p::getMediaItemAt) to p.currentMediaItemIndex
        val timeline = p.currentTimeline
        val order = ArrayList<Int>()
        var i = timeline.getFirstWindowIndex(true)
        while (i != C.INDEX_UNSET && order.size < timeline.windowCount) {
            order += i
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
        }
        return order.map(p::getMediaItemAt) to order.indexOf(p.currentMediaItemIndex)
    }

    /** What's playing right now: the phone's player, or the Cast device's. */
    val active: Player? get() = if (casting) castPlayer else player

    private fun setUpCast() {
        val context = runCatching { CastContext.getSharedInstance(app) }.getOrNull() ?: return
        castAvailable = true
        castPlayer = CastPlayer(context, CastConverter(app, { server }, castItems)).apply {
            addListener(listener)
            setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() = startCasting()
                override fun onCastSessionUnavailable() = stopCasting()
            })
        }
    }

    private fun startCasting() {
        val exo = player ?: return
        val cast = castPlayer ?: return
        val s = session ?: return
        endCrossfade()
        server = runCatching { LanServer(app) { id -> castItems[id]?.mediaMetadata?.artworkUri } }.getOrNull()?.takeIf { it.base != null }
        if (server == null) return // no Wi-Fi address to stream from
        val (all, current) = playOrder(exo)
        castShuffled = exo.shuffleModeEnabled
        val (items, index) = castSlice(all, current)
        if (sleepAtEndOfSong) {
            exo.pauseAtEndOfMediaItems = false
            castSleepItem = index
        }
        casting = true
        if (items.isNotEmpty()) cast.setMediaItems(items, index, exo.currentPosition)
        cast.repeatMode = exo.repeatMode
        cast.playWhenReady = exo.playWhenReady
        exo.pause()
        s.player = cast
    }

    private fun stopCasting() {
        if (!casting) return
        val exo = player ?: return
        casting = false
        session?.player = exo
        // Pick up where the Cast device was, paused: the phone shouldn't suddenly start playing out loud.
        val state = castState
        if (state != null && castQueue.isNotEmpty()) {
            val whole = castBase.take(castFrom) + castQueue + castBase.drop(castFrom + castCount)
            exo.setMediaItems(whole, (castFrom + state.index).coerceIn(0, whole.lastIndex), state.positionMs)
            if (castShuffled) exo.shuffleModeEnabled = false // it came back in the order it was playing in
            exo.pauseAtEndOfMediaItems = sleepAtEndOfSong
            exo.prepare()
        }
        castState = null
        castQueue = emptyList()
        castBase = emptyList()
        castSleepItem = null
        server?.close()
        server = null
        castItems.clear()
    }

    private fun rememberCastState() {
        val cast = castPlayer ?: return
        if (cast.mediaItemCount == 0) return
        castQueue = (0 until cast.mediaItemCount).map(cast::getMediaItemAt)
        castState = SavedQueue(emptyList(), cast.currentMediaItemIndex, cast.currentPosition)
    }

    fun saveQueue() {
        if (casting) return // the Cast device holds only a slice; the saved queue stays the phone's whole one
        val p = active ?: return
        // In play order, so after a restart the songs already heard stay behind and shuffle carries on from here.
        val (items, index) = playOrder(p)
        val ids = items.mapNotNull { it.mediaId.toLongOrNull() }
        if (ids.size == items.size && ids.isNotEmpty()) store.saveQueue(SavedQueue(ids, index, p.currentPosition, p.shuffleModeEnabled))
    }

    fun startSleepTimer(minutes: Int) {
        cancelSleepTimer()
        sleepAt = SystemClock.elapsedRealtime() + minutes * 60_000L
    }

    fun sleepAfterThisSong() {
        cancelSleepTimer()
        // CastPlayer can't pause at the end of a song, so while casting tick() waits for the song to change instead.
        if (casting) castSleepItem = castPlayer?.currentMediaItemIndex else player?.pauseAtEndOfMediaItems = true
        sleepAtEndOfSong = true
    }

    fun cancelSleepTimer() {
        sleepAt = null
        sleepAtEndOfSong = false
        player?.pauseAtEndOfMediaItems = false
    }

    // The Sound screen can open before the service has started; settings are then shown as defaults.
    private val ready get() = ::prefs.isInitialized

    fun setCrossfade(ms: Int) {
        crossfadeMs = ms
        if (ready) prefs.edit().putInt("fade_ms", ms).apply()
    }

    fun changeSkipSilence(on: Boolean) {
        skipSilence = on
        if (ready) prefs.edit().putBoolean("skip_silence", on).apply()
        player?.skipSilenceEnabled = on
    }

    fun changePlayOnConnect(on: Boolean) {
        playOnConnect = on
        if (ready) prefs.edit().putBoolean("play_on_connect", on).apply()
    }

    /** Play or pause from the Quick Settings tile; false when there's nothing loaded to play. */
    fun togglePlayback(): Boolean {
        val p = active?.takeIf { it.mediaItemCount > 0 } ?: return false
        if (p.isPlaying) p.pause() else {
            if (p.playbackState == Player.STATE_IDLE) p.prepare()
            p.play()
        }
        return true
    }

    private val headphones = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLE_HEADSET,
    )

    private var devicesPrimed = false
    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            // The first call, right after registering, lists what was already connected: not a new connection.
            if (!devicesPrimed) { devicesPrimed = true; return }
            if (playOnConnect && !casting && added.any { it.isSink && it.type in headphones }) {
                player?.takeIf { !it.isPlaying && it.mediaItemCount > 0 }?.run {
                    if (playbackState == Player.STATE_IDLE) prepare()
                    play()
                }
            }
        }
    }

    fun changeLevelling(on: Boolean) {
        levelling = on
        if (ready) store.levelling = on
        runCatching { dynamics?.enabled = on }
    }

    private fun applyStrength(effect: android.media.audiofx.AudioEffect, strength: Int) {
        when (effect) {
            is BassBoost -> effect.setStrength(strength.toShort())
            is Virtualizer -> effect.setStrength(strength.toShort())
        }
        effect.enabled = strength > 0
    }

    /** Bass boost / stereo widening strength, 0..1000. */
    fun setBass(strength: Int) = bassBoost?.let { runCatching { applyStrength(it, strength) }; prefs.edit().putInt("bass", strength).apply() }
    fun setVirtualizer(strength: Int) = virtualizer?.let { runCatching { applyStrength(it, strength) }; prefs.edit().putInt("virtualizer", strength).apply() }
    fun bass() = if (ready) prefs.getInt("bass", 0) else 0
    fun virtualizerStrength() = if (ready) prefs.getInt("virtualizer", 0) else 0

    fun saveEq() {
        val eq = equalizer ?: return
        runCatching {
            prefs.edit()
                .putBoolean("eq_enabled", eq.enabled)
                .putString("eq_levels", (0 until eq.numberOfBands).joinToString(",") { eq.getBandLevel(it.toShort()).toString() })
                .apply()
        }
    }

    fun release(context: Context) {
        saveQueue()
        ticker?.cancel()
        cancelSleepTimer()
        endCrossfade()
        stopCasting()
        castPlayer?.run {
            setSessionAvailabilityListener(null)
            release()
        }
        castPlayer = null
        if (ready) prefs.unregisterOnSharedPreferenceChangeListener(favoritesChanged)
        if (ready) app.getSystemService(AudioManager::class.java)?.unregisterAudioDeviceCallback(deviceCallback)
        equalizer?.release()
        bassBoost?.release()
        virtualizer?.release()
        dynamics?.release()
        equalizer = null
        bassBoost = null
        virtualizer = null
        dynamics = null
        player = null
        session = null
        PlayerWidget.push(context.applicationContext)
        Island.refresh(context)
    }
}

package com.example.musicplayer

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.work.WorkManager
import coil.imageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

const val FAVORITES_ID = 0L

/** A change that can still be taken back from the bar at the top; [commit] runs when the chance has passed. */
class UndoAction(val message: String, val undo: () -> Unit, val commit: () -> Unit = {})

/** A queue entry: its index in the player's list plus the song. */
data class QueueEntry(val index: Int, val song: Song)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)

    var songs by mutableStateOf(emptyList<Song>()); private set
    var byId by mutableStateOf(emptyMap<Long, Song>()); private set
    var playlists by mutableStateOf(store.playlists()); private set
    var lyrics by mutableStateOf(store.lyrics()); private set
    var theme by mutableStateOf(store.theme); private set
    var sort by mutableStateOf(store.sort); private set
    var albumSort by mutableStateOf(store.albumSort); private set
    var playlistSort by mutableStateOf(store.playlistSort); private set
    var recentSearches by mutableStateOf(store.recentSearches); private set
    /** Shown in the Undo bar; one at a time, the older one is kept when a newer one arrives. */
    var undo by mutableStateOf<UndoAction?>(null); private set
    /** A screen to open, for a home screen shortcut; App() opens it and clears it. */
    var openRoute by mutableStateOf<Route?>(null)

    /** Lyrics without LRC timestamps, for search and snippets. */
    val plainLyrics by derivedStateOf { lyrics.mapValues { cleanLyrics(it.value) } }
    val sortedSongs by derivedStateOf { sortSongs(genre?.let { g -> songs.filter { it.genre == g } } ?: songs, sort) }

    var controller by mutableStateOf<MediaController?>(null); private set
    var current by mutableStateOf<Song?>(null); private set
    var isPlaying by mutableStateOf(false); private set
    var shuffle by mutableStateOf(false); private set
    var repeatMode by mutableIntStateOf(Player.REPEAT_MODE_OFF); private set
    /** Position of the current song in the player's list; tells song animations which way to slide. */
    var currentIndex by mutableIntStateOf(0); private set
    var speed by mutableFloatStateOf(1f); private set
    var pitch by mutableFloatStateOf(1f); private set
    /** Current song first, then what plays after it (in shuffle order when shuffle is on). */
    var queue by mutableStateOf(emptyList<QueueEntry>()); private set
    /** The song before the current one: the left page of the cover carousel. */
    var previousEntry by mutableStateOf<QueueEntry?>(null); private set

    private val controllerFuture =
        MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
    private var pendingImport: Uri? = null
    private var pendingShortcut: String? = null
    private var restoreChecked = false

    // Declared before init: the lyrics collector below starts immediately.
    var autoLyrics by mutableStateOf(store.autoLyrics); private set
    var island by mutableStateOf(store.island); private set
    private val lyricsInFlight = HashSet<String>()
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private val onNetwork = object : ConnectivityManager.NetworkCallback() {
        // Back online: fetch what was skipped while offline.
        override fun onAvailable(network: Network) {
            viewModelScope.launch { listOfNotNull(current, queue.getOrNull(1)?.song).forEach(::autoFetchLyrics) }
        }
    }

    // The notification's heart, the car and the background lyrics job write too; pick up their changes.
    private val storeChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "playlists" -> playlists = store.playlists()
            "all" -> lyrics = store.lyrics()
        }
    }

    init {
        controllerFuture.addListener({
            val c = runCatching { controllerFuture.get() }.getOrNull() ?: return@addListener
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = sync()
            })
            controller = c
            sync()
            restoreQueue()
            runShortcut()
        }, ContextCompat.getMainExecutor(app))
        // The playing song and the one after it, so lyrics are usually ready before the next song starts.
        viewModelScope.launch {
            snapshotFlow { listOfNotNull(current, queue.getOrNull(1)?.song) }.collect { it.forEach(::autoFetchLyrics) }
        }
        runCatching { connectivity.registerDefaultNetworkCallback(onNetwork) }
        store.observe(storeChanged)
    }

    override fun onCleared() {
        dismissUndo()
        store.stopObserving(storeChanged)
        runCatching { connectivity.unregisterNetworkCallback(onNetwork) }
        MediaController.releaseFuture(controllerFuture)
    }

    private fun songAt(c: Player, index: Int) = c.getMediaItemAt(index).mediaId.toLongOrNull()?.let { byId[it] }

    private fun sync() {
        val c = controller ?: return
        current = c.currentMediaItem?.mediaId?.toLongOrNull()?.let { byId[it] }
        currentIndex = c.currentMediaItemIndex
        isPlaying = c.isPlaying
        shuffle = c.shuffleModeEnabled
        repeatMode = c.repeatMode
        speed = c.playbackParameters.speed
        pitch = c.playbackParameters.pitch
        val timeline = c.currentTimeline
        val list = ArrayList<QueueEntry>()
        var i = if (timeline.isEmpty) C.INDEX_UNSET else c.currentMediaItemIndex
        while (i != C.INDEX_UNSET && list.size < timeline.windowCount) {
            songAt(c, i)?.let { list += QueueEntry(i, it) }
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
        }
        queue = list
        // With repeat-all the previous song wraps round to the end, which can be a song already in the carousel (a
        // one- or two-song queue); a duplicate there crashed the pager.
        previousEntry = c.previousMediaItemIndex.takeIf { i -> i != C.INDEX_UNSET && list.take(2).none { it.index == i } }
            ?.let { i -> songAt(c, i)?.let { QueueEntry(i, it) } }
    }

    private fun toast(msg: String) = Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()

    // Library

    fun loadLibrary() {
        viewModelScope.launch { reload() }
    }

    fun rescan() {
        viewModelScope.launch {
            reload()
            toast("Library updated: ${songs.size} songs")
        }
    }

    /**
     * Android's own "Allow Iris to delete these files?" prompt for [ids], or null where it doesn't exist.
     * shortcut: below Android 11 an app needs a storage permission and per-file prompts to delete other apps' files;
     * add that flow if the app ever runs on an older phone.
     */
    fun deleteRequest(ids: Collection<Long>): android.content.IntentSender? {
        if (android.os.Build.VERSION.SDK_INT < 30) {
            toast("Deleting songs needs Android 11 or newer")
            return null
        }
        val uris = ids.map { android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it) }
        return android.provider.MediaStore.createDeleteRequest(getApplication<Application>().contentResolver, uris).intentSender
    }

    /** After the files are gone: take them out of the queue (they can't play any more) and reload the library. */
    fun onSongsDeleted(ids: Set<Long>) {
        dropFromQueue(ids)
        viewModelScope.launch {
            reload()
            toast("Deleted ${ids.size} song${if (ids.size == 1) "" else "s"}")
        }
    }

    /** Takes [ids] out of the queue; when the playing song goes, the next one starts. */
    private fun dropFromQueue(ids: Set<Long>) {
        if (ids.isEmpty()) return
        controller?.let { c ->
            (c.mediaItemCount - 1 downTo 0).filter { c.getMediaItemAt(it).mediaId.toLongOrNull() in ids }.forEach(c::removeMediaItem)
        }
    }

    private suspend fun reload() {
        val raw = withContext(Dispatchers.IO) { queryLibrary(getApplication()) }
        val prepared = store.prepare(raw)
        // Lyrics are keyed by title + artist. When tidying is switched on or off, a song's key changes, so move its
        // lyrics from whichever of its possible names they were saved under.
        val moves = raw.zip(prepared).flatMap { (r, p) ->
            listOf(r.key, tidySong(r.title, r.artist).let { (t, a) -> songKey(t, a) }).filter { it != p.key }.map { it to p.key }
        }
        withContext(Dispatchers.IO) { store.moveLyrics(moves) }
        lyrics = store.lyrics()
        allSongs = prepared
        hiddenSongs = store.hiddenSongs.let { ids -> prepared.filter { it.id in ids } }
        songs = store.withoutHidden(prepared)
        byId = songs.associateBy { it.id }
        // Hidden songs leave the queue too: one left playing had no mini player or player to stop it.
        dropFromQueue(prepared.mapTo(HashSet()) { it.id } - byId.keys)
        sync()
        restoreQueue()
        runShortcut()
        pendingImport?.let { pendingImport = null; importPlaylist(it) }
    }

    /** Every song including hidden ones, for the Hidden songs screen. */
    var allSongs by mutableStateOf(emptyList<Song>()); private set
    var tidyTitles by mutableStateOf(store.tidyTitles); private set
    var hiddenFolders by mutableStateOf(store.hiddenFolders); private set
    /** Set on every reload: allSongs alone doesn't change when a song is hidden or shown, so the screen wouldn't redraw. */
    var hiddenSongs by mutableStateOf(emptyList<Song>()); private set

    fun updateTidyTitles(on: Boolean) {
        tidyTitles = on
        store.tidyTitles = on
        loadLibrary()
    }

    fun hideSong(song: Song) {
        store.hiddenSongs = store.hiddenSongs + song.id
        offerUndo("Hidden: ${song.title}", { unhideSong(song) })
        loadLibrary()
    }

    fun hideFolder(folder: String) {
        store.hiddenFolders = store.hiddenFolders + folder
        hiddenFolders = store.hiddenFolders
        offerUndo("Hidden folder: ${folder.substringAfterLast('/')}", { unhideFolder(folder) })
        loadLibrary()
    }

    // Undo

    fun offerUndo(message: String, undo: () -> Unit, commit: () -> Unit = {}) {
        this.undo?.commit?.invoke()
        this.undo = UndoAction(message, undo, commit)
    }

    fun undoLast() {
        undo?.undo?.invoke()
        undo = null
    }

    fun dismissUndo() {
        undo?.commit?.invoke()
        undo = null
    }

    // Home screen shortcuts and the Quick Settings tile

    fun shortcut(action: String) {
        pendingShortcut = action
        runShortcut()
    }

    /** Waits for both the player and the library, like restoring the queue does. */
    private fun runShortcut() {
        val action = pendingShortcut ?: return
        val c = controller ?: return
        if (songs.isEmpty()) return
        pendingShortcut = null
        when (action) {
            SHORTCUT_SHUFFLE -> shufflePlay(songs)
            SHORTCUT_RESUME -> if (!c.isPlaying) togglePlay()
            SHORTCUT_FAVORITES -> {
                ensureFavorites()
                openRoute = Route.PlaylistDetail(FAVORITES_ID)
            }
        }
    }

    // Search history

    fun rememberSearch(query: String) {
        val q = query.trim().takeIf { it.isNotEmpty() } ?: return
        recentSearches = (listOf(q) + recentSearches.filterNot { it.equals(q, ignoreCase = true) }).take(8)
        store.recentSearches = recentSearches
    }

    fun clearSearches() {
        recentSearches = emptyList()
        store.recentSearches = recentSearches
    }

    fun updateAlbumSort(order: AlbumSort) {
        albumSort = order
        store.albumSort = order
    }

    fun updatePlaylistSort(order: PlaylistSort) {
        playlistSort = order
        store.playlistSort = order
    }

    fun playStats() = store.stats()

    fun unhideSong(song: Song) {
        store.hiddenSongs = store.hiddenSongs - song.id
        loadLibrary()
    }

    fun unhideFolder(folder: String) {
        store.hiddenFolders = store.hiddenFolders - folder
        hiddenFolders = store.hiddenFolders
        loadLibrary()
    }

    // Genres

    /** Genres in the library, most songs first. */
    val genres by derivedStateOf {
        songs.filter { it.genre.isNotBlank() }.groupingBy { it.genre }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    }
    var genre by mutableStateOf<String?>(null); private set

    fun selectGenre(g: String?) {
        genre = g
    }

    // Stats

    /** "All time" also counts plays from before the play history existed, using each song's play count. */
    fun listening(sinceMs: Long) = listeningStats(
        if (sinceMs <= 0) store.stats().flatMap { (id, s) -> List(s.count) { PlayEvent(id, s.lastPlayed) } } else store.playLog(),
        byId, sinceMs,
    )

    /** Most played over the last 30 days; before there's history, most played ever. */
    fun onRepeat(): List<Song> {
        val month = listeningStats(store.playLog(), byId, System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000, top = 15).topSongs.map { it.first }
        return month.ifEmpty { smart(SmartKind.MostPlayed).take(15) }
    }

    /** Most played artists of all time, each with one of their songs for the picture. */
    fun topArtists(): List<Pair<String, Song>> = listeningStats(
        store.stats().flatMap { (id, s) -> List(s.count) { PlayEvent(id, s.lastPlayed) } }, byId, 0, top = 10,
    ).topArtists.let { top ->
        val byArtist = songsByArtist(songs)
        top.mapNotNull { (name, _) -> byArtist[name]?.firstOrNull()?.let { name to it } }
    }

    // Whole-library lyrics

    val lyricsJob = WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow(LyricsWorker.NAME).map { it.firstOrNull() }

    fun downloadAllLyrics() {
        LyricsWorker.start(getApplication())
        toast("Downloading lyrics in the background")
    }

    fun stopLyricsDownload() = LyricsWorker.stop(getApplication())

    // Backup

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            runCatching {
                withContext(Dispatchers.IO) { app.contentResolver.openOutputStream(uri, "wt")!!.use { Backup.export(app, it) } }
            }.onSuccess { toast("Backup saved") }.onFailure { toast("Couldn't save the backup: ${it.message}") }
        }
    }

    fun restoreBackup(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            runCatching {
                withContext(Dispatchers.IO) { app.contentResolver.openInputStream(uri)!!.use { Backup.restore(app, it) } }
            }.onSuccess { summary ->
                // Pick everything up again, in the app and in the playback service.
                playlists = store.playlists()
                lyrics = store.lyrics()
                theme = store.theme
                sort = store.sort
                autoLyrics = store.autoLyrics
                tidyTitles = store.tidyTitles
                hiddenFolders = store.hiddenFolders
                Audio.applySavedSettings()
                loadLibrary()
                toast(summary)
            }.onFailure { toast("Couldn't restore: ${it.message}") }
        }
    }

    // Duplicates

    /** Keeps [keep] and hides the other copies of the same song. */
    fun keepOnly(keep: Song, group: List<Song>) = hideAll(group.filter { it.id != keep.id })

    fun hideAll(songs: List<Song>) {
        if (songs.isEmpty()) return
        val ids = songs.map { it.id }
        store.hiddenSongs = store.hiddenSongs + ids
        offerUndo("Hid ${songs.size} extra cop${if (songs.size == 1) "y" else "ies"}", {
            store.hiddenSongs = store.hiddenSongs - ids.toSet()
            loadLibrary()
        })
        loadLibrary()
    }

    /** After a restart, puts the last queue and position back (paused), once both library and player are ready. */
    private fun restoreQueue() {
        val c = controller ?: return
        if (restoreChecked || songs.isEmpty()) return
        restoreChecked = true
        if (c.mediaItemCount > 0) return // service kept playing while the screens were closed
        val saved = store.savedQueue() ?: return
        val items = saved.ids.mapNotNull { byId[it] }
        val start = resumeIndex(saved.ids, saved.index) { it in byId }
        if (items.isEmpty()) return
        c.setMediaItems(items.map { it.toMediaItem() }, start.coerceAtLeast(0), if (start >= 0) saved.positionMs else 0)
        // Saved in play order: turning shuffle back on keeps the songs before this one as heard and shuffles the rest.
        if (saved.shuffled) c.shuffleModeEnabled = true
    }

    fun updateSort(order: SortOrder) {
        sort = order
        store.sort = order
    }

    fun smart(kind: SmartKind) = smartSongs(kind, songs, store.stats())

    // Playback

    fun play(list: List<Song>, index: Int) {
        val c = controller ?: return
        c.setMediaItems(list.map { it.toMediaItem() }, index, 0)
        c.prepare()
        c.play()
    }

    fun shufflePlay(list: List<Song>) {
        if (list.isEmpty()) return
        // Starts at index 0 of a shuffled list: turning shuffle on keeps songs before the current one as already heard.
        play(list.shuffled(), 0)
        controller?.shuffleModeEnabled = true
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() { controller?.seekToNext() }
    fun previous() { controller?.seekToPrevious() }

    // Swipes always change song; the previous button restarts the song first when it's a few seconds in.
    val hasNext get() = controller?.hasNextMediaItem() == true
    val hasPrevious get() = controller?.hasPreviousMediaItem() == true
    fun nextSong() { controller?.seekToNextMediaItem() }
    fun previousSong() { controller?.seekToPreviousMediaItem() }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }
    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }
    val position get() = controller?.currentPosition ?: 0L
    val duration get() = controller?.duration?.takeIf { it > 0 }

    fun setSpeedAndPitch(speed: Float, pitch: Float) {
        controller?.playbackParameters = PlaybackParameters(speed, pitch)
    }

    // Queue

    // shortcut: with shuffle on, ExoPlayer's shuffle order places inserted songs randomly, so "Play next" is only exact with shuffle off.
    fun playNext(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(listOf(song), 0)
        c.addMediaItem(c.currentMediaItemIndex + 1, song.toMediaItem())
        toast("Playing next: ${song.title}")
    }

    fun addToQueue(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(listOf(song), 0)
        c.addMediaItem(song.toMediaItem())
        toast("Added to queue: ${song.title}")
    }

    /** Long-press on an album, artist or playlist: queue all of its songs. */
    fun playNext(list: List<Song>) {
        val c = controller ?: return
        if (list.isEmpty()) return
        if (c.mediaItemCount == 0) return play(list, 0)
        c.addMediaItems(c.currentMediaItemIndex + 1, list.map { it.toMediaItem() })
        toast("Playing next: ${list.size} songs")
    }

    fun addToQueue(list: List<Song>) {
        val c = controller ?: return
        if (list.isEmpty()) return
        if (c.mediaItemCount == 0) return play(list, 0)
        c.addMediaItems(list.map { it.toMediaItem() })
        toast("Added ${list.size} songs to the queue")
    }

    /** Jumps to a queue entry, keeping it playing or paused as it was (the cover carousel). */
    fun seekToQueueItem(index: Int) {
        controller?.seekToDefaultPosition(index)
    }

    fun playQueueItem(index: Int) {
        val c = controller ?: return
        c.seekToDefaultPosition(index)
        c.play()
    }

    fun removeFromQueue(index: Int) {
        val c = controller ?: return
        if (index !in 0 until c.mediaItemCount) return
        val item = c.getMediaItemAt(index)
        c.removeMediaItem(index)
        offerUndo("Removed ${item.mediaMetadata.title ?: "song"} from the queue", {
            controller?.let { it.addMediaItem(index.coerceAtMost(it.mediaItemCount), item) }
        })
    }

    /** Skips back or ahead within the song by [ms]. */
    fun seekBy(ms: Long) {
        val c = controller ?: return
        c.seekTo((c.currentPosition + ms).coerceIn(0, c.duration.takeIf { it > 0 } ?: Long.MAX_VALUE))
    }

    /** The current song and everything after it, in play order. */
    fun saveQueueAsPlaylist(name: String) {
        val c = controller ?: return
        // The whole queue, songs already played included; the Up next list only shows what's still to come.
        val ids = (0 until c.mediaItemCount).mapNotNull { songAt(c, it)?.id }
        createPlaylist(name, ids)
        toast("Saved ${ids.size} songs as \"${name.trim()}\"")
    }

    /** Shuffles what's coming up, once, without turning shuffle mode on. */
    fun shuffleRest() {
        val c = controller ?: return
        val from = c.currentMediaItemIndex + 1
        if (c.mediaItemCount - from < 2) return
        val rest = (from until c.mediaItemCount).map(c::getMediaItemAt).shuffled()
        c.removeMediaItems(from, c.mediaItemCount)
        c.addMediaItems(rest)
    }

    /** Keeps only the song that's playing. */
    fun clearQueue() {
        val c = controller ?: return
        val current = c.currentMediaItemIndex
        val before = (0 until current).map(c::getMediaItemAt)
        val after = (current + 1 until c.mediaItemCount).map(c::getMediaItemAt)
        if (current + 1 < c.mediaItemCount) c.removeMediaItems(current + 1, c.mediaItemCount)
        if (current > 0) c.removeMediaItems(0, current)
        offerUndo("Queue cleared", {
            controller?.run {
                addMediaItems(after)
                addMediaItems(0, before)
            }
        })
    }
    fun moveInQueue(from: Int, to: Int) { if (from != to) controller?.moveMediaItem(from, to) }

    private fun Song.toMediaItem() = MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).setArtworkUri(artUri).build(),
        )
        .build()

    // Playlists

    private fun savePlaylists(list: List<Playlist>) {
        playlists = list
        store.savePlaylists(list)
    }

    private fun edit(id: Long, change: (Playlist) -> Playlist) = savePlaylists(playlists.map { if (it.id == id) change(it) else it })

    fun createPlaylist(name: String, ids: List<Long> = emptyList(), cover: Uri? = null) {
        val id = maxOf(System.currentTimeMillis(), (playlists.maxOfOrNull { it.id } ?: 0) + 1)
        savePlaylists(playlists + Playlist(id, name.trim(), ids))
        if (cover != null) setPlaylistCover(id, cover)
    }

    private val coverDir get() = File(getApplication<Application>().filesDir, "covers")

    /** A picked picture, or null to go back to the songs' covers. */
    fun setPlaylistCover(id: Long, picked: Uri?) {
        viewModelScope.launch {
            val old = playlists.firstOrNull { it.id == id }?.cover
            val new = picked?.let { storeCover(it) ?: return@launch toast("Couldn't open that picture") }
            edit(id) { it.copy(cover = new) }
            old?.let(::deleteCover)
        }
    }

    /**
     * Copies the picture into the app's own files, scaled to 1024 px: a gallery link can stop working when the photo
     * is moved or deleted, and the cover shouldn't vanish with it.
     */
    private suspend fun storeCover(uri: Uri): String? = runCatching {
        val app = getApplication<Application>()
        val request = coil.request.ImageRequest.Builder(app).data(uri).size(1024).allowHardware(false).build()
        val bitmap = (app.imageLoader.execute(request).drawable as android.graphics.drawable.BitmapDrawable).bitmap
        withContext(Dispatchers.IO) {
            val file = File(coverDir.apply { mkdirs() }, "${System.currentTimeMillis()}.jpg")
            file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
            Uri.fromFile(file).toString()
        }
    }.getOrNull()

    /** Only removes pictures the app made itself. */
    private fun deleteCover(cover: String) {
        Uri.parse(cover).path?.let(::File)?.takeIf { it.parentFile == coverDir }?.delete()
    }

    fun addToPlaylist(id: Long, ids: List<Long>) {
        edit(id) { it.copy(songIds = it.songIds + ids) }
        toast("Added to ${playlists.first { it.id == id }.name}")
    }

    fun removeFromPlaylist(id: Long, index: Int) = edit(id) { it.copy(songIds = it.songIds.filterIndexed { i, _ -> i != index }) }
    fun renamePlaylist(id: Long, name: String) = edit(id) { it.copy(name = name.trim()) }
    fun deletePlaylist(id: Long) {
        val at = playlists.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: return
        val p = playlists[at]
        savePlaylists(playlists.filterNot { it.id == id })
        // The picture file goes only once Undo is no longer offered.
        offerUndo("Deleted \"${p.name}\"", {
            savePlaylists(playlists.toMutableList().apply { add(at.coerceAtMost(size), p) })
        }, commit = { p.cover?.let(::deleteCover) })
    }

    /** Writes [p] as an M3U file, for other music players. */
    fun exportM3u(p: Playlist, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openOutputStream(uri)!!.use { it.write(encodeM3u(songsOf(p)).toByteArray()) }
                }
            }.onSuccess { toast("Saved \"${p.name}\" as M3U") }.onFailure { toast("Couldn't save: ${it.message}") }
        }
    }

    fun removeDuplicates(id: Long) {
        val p = playlists.firstOrNull { it.id == id } ?: return
        val kept = dedupe(p.songIds, byId)
        edit(id) { it.copy(songIds = kept) }
        val removed = p.songIds.size - kept.size
        toast(if (removed == 0) "No duplicates found" else "Removed $removed duplicate${if (removed == 1) "" else "s"}")
    }

    fun songsOf(p: Playlist) = p.songIds.mapNotNull { byId[it] }

    // Favorites are an ordinary playlist with a reserved id (other ids are timestamps), so they get
    // play/shuffle/share/dedupe for free and show up in the Playlists tab.
    fun isFavorite(song: Song) = playlists.firstOrNull { it.id == FAVORITES_ID }?.songIds?.contains(song.id) == true

    /** The Favorites tile opens the playlist even before anything has been hearted. */
    fun ensureFavorites() {
        if (playlists.none { it.id == FAVORITES_ID }) savePlaylists(listOf(Playlist(FAVORITES_ID, "Favorites", emptyList())) + playlists)
    }

    fun toggleFavorite(song: Song) {
        // Read-modify-write in the store: the notification's heart can change Favorites too.
        store.toggleFavorite(song.id)
        playlists = store.playlists()
    }

    // Sharing

    private fun shareFile(name: String, mime: String, write: (File) -> Unit, subject: String): Intent {
        val app = getApplication<Application>()
        val dir = File(app.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, name.replace(Regex("""[^\w .-]"""), "_"))
        write(file)
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(subject, uri) // lets the share sheet read it for its preview
        return Intent.createChooser(send, subject)
    }

    fun shareIntent(p: Playlist): Intent =
        shareFile(p.name.ifBlank { "playlist" } + ".json", "application/json", { it.writeText(encodePlaylist(p.name, songsOf(p))) }, "Playlist: ${p.name}")

    /** QR payload for a playlist, or null when it's too long to scan from a screen. */
    fun qrCode(p: Playlist): String? =
        encodePlaylistQr(p.name, songsOf(p).map { it.title to it.artist }).takeIf { it.length <= QR_MAX_CHARS }

    /** Story-sized image of the current song, ready to share. */
    suspend fun nowPlayingCard(song: Song): Intent {
        val app = getApplication<Application>()
        val png = renderNowPlayingCard(app, song)
        return shareFile("now_playing.png", "image/png", { it.writeBytes(png) }, "Now playing: ${song.title}")
    }

    /** A picture of one lyric line over the song's cover, ready to share. */
    suspend fun lyricCard(song: Song, line: String): Intent {
        val png = renderLyricCard(getApplication(), song, line)
        return shareFile("lyrics.png", "image/png", { it.writeBytes(png) }, "${song.title} · ${song.artist}")
    }

    private fun addShared(name: String, entries: List<Pair<String, String>>) {
        val (ids, missing) = matchShared(entries, songs)
        createPlaylist(name, ids)
        toast("Imported \"$name\": ${ids.size} songs" + if (missing > 0) ", $missing not on this device" else "")
    }

    fun importPlaylist(uri: Uri) {
        if (songs.isEmpty()) { pendingImport = uri; return } // matched against the library, so wait for it
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val text = app.contentResolver.openInputStream(uri)!!.use { it.reader().readText() }
                    // An Iris playlist is JSON; anything else is read as an M3U file from another player.
                    if (text.trimStart('\uFEFF', ' ', '\n', '\r').startsWith("{")) {
                        val (name, entries) = decodePlaylist(text)
                        Triple(name, matchShared(entries, songs), entries.size)
                    } else {
                        val entries = decodeM3u(text)
                        require(entries.isNotEmpty()) { "no songs in it" }
                        Triple(fileName(uri)?.substringBeforeLast('.') ?: "Imported playlist", matchM3u(entries, songs), entries.size)
                    }
                }
            }.onSuccess { (name, match, _) ->
                val (ids, missing) = match
                createPlaylist(name, ids)
                toast("Imported \"$name\": ${ids.size} songs" + if (missing > 0) ", $missing not on this device" else "")
            }.onFailure { toast("Couldn't import playlist: ${it.message}") }
        }
    }

    private fun fileName(uri: Uri): String? = runCatching {
        getApplication<Application>().contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    fun importPlaylistCode(code: String) {
        runCatching { decodePlaylistQr(code) }
            .onSuccess { (name, entries) -> addShared(name, entries) }
            .onFailure { toast("That QR code isn't an Iris playlist") }
    }

    // Lyrics

    private fun online(): Boolean {
        val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** Finds lyrics for a song that has none, in its file and then online; never replaces lyrics already there. */
    private fun autoFetchLyrics(song: Song) {
        if (song.key in lyrics || song.key in lyricsInFlight) return
        // The file is read even offline or with downloading off: that isn't a download.
        val search = autoLyrics && !store.lyricsMissedRecently(song.key) && online()
        lyricsInFlight += song.key
        viewModelScope.launch {
            findLyrics(getApplication(), song, search)
                .onSuccess { text ->
                    if (text == null) { if (search) store.markLyricsMissing(song.key) }
                    else if (song.key !in lyrics) setLyrics(song, text)
                }
            // A failed lookup (offline, server busy) isn't remembered, so it's retried next time.
            lyricsInFlight -= song.key
        }
    }

    fun updateIsland(on: Boolean) {
        island = on
        store.island = on
        Island.refresh(getApplication())
    }

    fun updateAutoLyrics(on: Boolean) {
        autoLyrics = on
        store.autoLyrics = on
        if (on) current?.let(::autoFetchLyrics)
    }

    /** "Search online" in the lyrics editor: ignores the two-week skip and reports why nothing came back. */
    suspend fun findLyricsOnline(song: Song): String? {
        if (!online()) {
            toast("You're offline")
            return null
        }
        val result = downloadLyrics(song)
        when {
            result.isFailure -> toast("Couldn't reach the lyrics service, try again later")
            result.getOrNull() == null -> toast("No lyrics found online for this song")
        }
        return result.getOrNull()
    }

    fun setLyrics(song: Song, text: String) {
        // Merged in the store: the background lyrics job may be saving at the same time.
        store.putLyrics(song.key, text)
        lyrics = store.lyrics()
    }

    // Edit details

    fun editSong(song: Song, title: String, artist: String, album: String, art: String?) {
        val edit = SongEdit(title.trim().ifEmpty { song.title }, artist.trim().ifEmpty { song.artist }, album.trim().ifEmpty { song.album }, art)
        art?.let { runCatching { getApplication<Application>().contentResolver.takePersistableUriPermission(Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        moveLyrics(song.key, songKey(edit.title, edit.artist))
        store.saveEdits(store.edits() + (song.id to edit))
        loadLibrary()
    }

    fun resetSong(song: Song) {
        store.saveEdits(store.edits() - song.id)
        viewModelScope.launch {
            reload()
            byId[song.id]?.let { moveLyrics(song.key, it.key) }
        }
    }

    /** Lyrics are keyed by title + artist, so a rename carries them over. */
    private fun moveLyrics(from: String, to: String) {
        store.moveLyrics(listOf(from to to))
        lyrics = store.lyrics()
    }

    fun isEdited(song: Song) = song.id in store.edits()

    // Theme

    fun updateTheme(t: ThemeSettings) {
        theme = t
        store.theme = t
    }

    fun setBackgroundImage(uri: Uri?) {
        uri?.let {
            runCatching {
                getApplication<Application>().contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        updateTheme(theme.copy(bgImage = uri?.toString()))
    }
}

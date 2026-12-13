package com.example.musicplayer

import android.content.ContentUris
import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Executors

/**
 * The browsable library for Android Auto (and any other media browser), plus resolving what controllers ask to
 * play. Songs from a browsed list are sent as "songId@listId", so picking one plays the whole list from there.
 */
class CarLibrary(context: Context) : MediaLibrarySession.Callback {
    private val app = context.applicationContext
    private val store = Store(app)
    private val io = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    /** Stops the background thread; called when the playback service goes away. */
    fun release() = io.shutdown()
    @Volatile private var cache: Pair<Long, List<Song>>? = null

    /** Library snapshot, refreshed at most every 30 s so browsing stays quick. */
    private fun songs(): List<Song> {
        cache?.let { (at, list) -> if (System.currentTimeMillis() - at < 30_000) return list }
        return store.visibleSongs(app).also { cache = System.currentTimeMillis() to it }
    }

    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(Audio.FAVORITE).build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(commands)
            .setMediaButtonPreferences(Audio.mediaButtons())
            .build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        if (customCommand.customAction != Audio.FAVORITE.customAction) return super.onCustomCommand(session, controller, customCommand, args)
        Audio.toggleCurrentFavorite()
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    // Playing

    private fun songId(mediaId: String) = mediaId.substringBefore('@').toLongOrNull()

    private fun playable(s: Song, parent: String? = null): MediaItem = MediaItem.Builder()
        .setMediaId(if (parent == null) s.id.toString() else "${s.id}@$parent")
        .setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, s.id))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(s.title).setArtist(s.artist).setAlbumTitle(s.album).setArtworkUri(s.artUri)
                .setIsPlayable(true).setIsBrowsable(false).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build(),
        )
        .build()

    // A Cast device takes a limited queue, so it gets the songs around the one picked.
    private fun startAt(items: List<MediaItem>, index: Int, positionMs: Long) =
        if (Audio.casting) Audio.castSlice(items, index).let { (window, i) -> MediaSession.MediaItemsWithStartPosition(window, i, positionMs) }
        else MediaSession.MediaItemsWithStartPosition(items, index, positionMs)

    /** Items arriving from controllers carry only an id (and the app's own metadata); rebuild them in full. */
    private fun resolve(items: List<MediaItem>): MutableList<MediaItem> {
        val byId by lazy { songs().associateBy { it.id } }
        return items.mapNotNull { item ->
            val id = songId(item.mediaId) ?: return@mapNotNull null
            // The app's items already have their metadata; only browser picks need a library lookup.
            if (item.mediaMetadata.title != null) {
                item.buildUpon().setMediaId(id.toString()).setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)).build()
            } else byId[id]?.let { playable(it) }
        }.toMutableList()
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> {
        // The app's own requests are cheap to resolve, so answer them straight away.
        if (mediaItems.all { it.mediaMetadata.title != null }) return Futures.immediateFuture(resolve(mediaItems))
        return io.submit<MutableList<MediaItem>> { resolve(mediaItems) }
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val single = mediaItems.singleOrNull()
        val parent = single?.mediaId?.substringAfter('@', "")?.takeIf { it.isNotEmpty() }
        if (parent == null) {
            return Futures.transform(onAddMediaItems(mediaSession, controller, mediaItems), { resolved ->
                startAt(resolved, startIndex, startPositionMs)
            }, MoreExecutors.directExecutor())
        }
        // A song picked from a list in the car: queue the whole list, starting at that song.
        return io.submit<MediaSession.MediaItemsWithStartPosition> {
            val list = childrenOf(parent).filter { it.mediaMetadata.isPlayable == true }
            val id = songId(single.mediaId)
            val start = list.indexOfFirst { songId(it.mediaId) == id }.coerceAtLeast(0)
            startAt(resolve(list), start, startPositionMs)
        }
    }

    /**
     * With the app closed, a Bluetooth play button or the notification shade's "resume" card asks for something to
     * play: the last queue, at the song and position where it stopped.
     */
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = io.submit<MediaSession.MediaItemsWithStartPosition> {
        val saved = store.savedQueue()
        val byId = songs().associateBy { it.id }
        val items = saved?.ids?.mapNotNull { byId[it] }.orEmpty()
        val start = saved?.let { resumeIndex(it.ids, it.index) { id -> id in byId } } ?: -1
        MediaSession.MediaItemsWithStartPosition(items.map { playable(it) }, start.coerceAtLeast(0), if (start >= 0) saved!!.positionMs else 0)
    }

    // Browsing

    private fun folder(id: String, title: String, type: Int, subtitle: String? = null) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setSubtitle(subtitle)
                .setIsBrowsable(true).setIsPlayable(false).setMediaType(type).build(),
        )
        .build()

    private val root = folder("root", "Iris", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    private fun childrenOf(parent: String): List<MediaItem> {
        val songs = songs()
        val byId = songs.associateBy { it.id }
        fun list(id: String, items: List<Song>) = items.map { playable(it, id) }
        return when {
            parent == "root" -> listOf(
                folder("favorites", "Favorites", MediaMetadata.MEDIA_TYPE_PLAYLIST),
                folder("recent", "Recently played", MediaMetadata.MEDIA_TYPE_PLAYLIST),
                folder("playlists", "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                folder("albums", "Albums", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
                folder("artists", "Artists", MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
                folder("all", "All songs", MediaMetadata.MEDIA_TYPE_PLAYLIST),
            )
            parent == "favorites" -> list(parent, store.playlists().firstOrNull { it.id == FAVORITES_ID }?.songIds?.mapNotNull { byId[it] }.orEmpty())
            parent == "recent" -> list(parent, smartSongs(SmartKind.RecentlyPlayed, songs, store.stats()))
            parent == "all" -> list(parent, sortSongs(songs, SortOrder.Title))
            parent == "playlists" -> store.playlists().filter { it.id != FAVORITES_ID }
                .map { folder("playlist:${it.id}", it.name, MediaMetadata.MEDIA_TYPE_PLAYLIST, "${it.songIds.size} songs") }
            parent == "albums" -> songs.groupBy { it.albumId }.values.sortedBy { it.first().album.lowercase() }
                .map { folder("album:${it.first().albumId}", it.first().album, MediaMetadata.MEDIA_TYPE_ALBUM, it.first().artist) }
            parent == "artists" -> songsByArtist(songs).keys.sortedBy { it.lowercase() }
                .map { folder("artist:$it", it, MediaMetadata.MEDIA_TYPE_ARTIST) }
            parent.startsWith("playlist:") -> list(parent, store.playlists().firstOrNull { it.id.toString() == parent.removePrefix("playlist:") }?.songIds?.mapNotNull { byId[it] }.orEmpty())
            parent.startsWith("album:") -> list(parent, albumOrder(songs.filter { it.albumId.toString() == parent.removePrefix("album:") }))
            parent.startsWith("artist:") -> list(parent, sortSongs(songsByArtist(songs)[parent.removePrefix("artist:")].orEmpty(), SortOrder.Artist))
            else -> emptyList()
        }
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(LibraryResult.ofItem(root, params))

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = io.submit<LibraryResult<ImmutableList<MediaItem>>> {
        val all = childrenOf(parentId)
        val from = (page.toLong() * pageSize).coerceAtMost(all.size.toLong()).toInt()
        val to = (from.toLong() + pageSize).coerceAtMost(all.size.toLong()).toInt() // pageSize can be Int.MAX_VALUE
        LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params)
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = io.submit<LibraryResult<MediaItem>> {
        val song = songId(mediaId)?.let { id -> songs().firstOrNull { it.id == id } }
        when {
            mediaId == "root" -> LibraryResult.ofItem(root, null)
            song != null -> LibraryResult.ofItem(playable(song), null)
            else -> childrenOf("root").firstOrNull { it.mediaId == mediaId }?.let { LibraryResult.ofItem(it, null) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
    }
}

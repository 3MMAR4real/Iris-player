package com.example.musicplayer

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ThemeSettings(
    val accent: Int = 0xFF8B5CF6.toInt(),
    val secondary: Int = 0xFF06B6D4.toInt(),
    val background: Int = 0, // 0 = default for the light/dark mode
    val mode: Int = 2, // 0 system, 1 light, 2 dark
    val bgImage: String? = null,
    val bgDim: Float = 0.6f,
    val font: String = "outfit", // a key of FONTS, or "system" for the phone's font
    val dynamicColors: Boolean = false, // accent and background follow the playing song's cover
    val blur: Boolean = true, // live glass blur behind bars; off is smoother on slower phones
)

/** In-app corrections from "Edit details"; the music file itself is never modified. */
data class SongEdit(val title: String, val artist: String, val album: String, val art: String?)

data class SavedQueue(val ids: List<Long>, val index: Int, val positionMs: Long, val shuffled: Boolean = false)

// shortcut: everything lives in SharedPreferences as JSON; move to Room if libraries reach tens of thousands of lyrics.
class Store(context: Context) {
    private companion object {
        // One lock for every Store: the screens, the playback service and the lyrics job each create their own.
        val lock = Any()
    }

    private val prefs = context.getSharedPreferences("player", Context.MODE_PRIVATE)

    fun playlists(): List<Playlist> = runCatching {
        val a = JSONArray(prefs.getString("playlists", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val ids = o.getJSONArray("songs")
            Playlist(o.getLong("id"), o.getString("name"), (0 until ids.length()).map(ids::getLong), o.optString("cover").ifEmpty { null })
        }
    }.getOrDefault(emptyList())

    fun savePlaylists(list: List<Playlist>) = prefs.edit().putString("playlists", JSONArray(list.map {
        JSONObject().put("id", it.id).put("name", it.name).put("songs", JSONArray(it.songIds)).put("cover", it.cover)
    }).toString()).apply()

    // Lyrics get their own file: with a whole library downloaded they're megabytes, and every settings change would
    // otherwise rewrite them too.
    private val lyricsPrefs = context.getSharedPreferences("lyrics", Context.MODE_PRIVATE)

    fun lyrics(): Map<String, String> = synchronized(lock) {
        if (prefs.contains("lyrics")) { // one-time move from the shared settings file
            lyricsPrefs.edit().putString("all", prefs.getString("lyrics", "{}")).commit()
            prefs.edit().remove("lyrics").apply()
        }
        runCatching {
            val o = JSONObject(lyricsPrefs.getString("all", "{}")!!)
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap())
    }

    fun saveLyrics(map: Map<String, String>) = lyricsPrefs.edit().putString("all", JSONObject(map).toString()).apply()

    /** Calls [listener] with "playlists" or "lyrics" when another part of the app changed them. */
    fun observe(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        lyricsPrefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun stopObserving(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        lyricsPrefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    /** Lyrics renames after titles changed (tidy-up switched, details edited); never overwrites existing lyrics. */
    fun moveLyrics(moves: List<Pair<String, String>>) = synchronized(lock) {
        val all = lyrics().toMutableMap()
        var changed = false
        moves.forEach { (from, to) ->
            val text = all[from]
            if (from != to && text != null && to !in all) {
                all -= from
                all[to] = text
                changed = true
            }
        }
        if (changed) saveLyrics(all)
    }

    /** The background job's results, saved in one write: found lyrics (never replacing any) and songs with none. */
    fun saveLyricsResults(found: Map<String, String>, missing: Collection<String>) = synchronized(lock) {
        if (found.isNotEmpty()) saveLyrics(lyrics().toMutableMap().apply { found.forEach { (k, v) -> putIfAbsent(k, v) } })
        if (missing.isNotEmpty()) {
            val now = System.currentTimeMillis()
            prefs.edit().remove("lyrics_missing").putString(MISSES, lyricsMisses().apply { missing.forEach { put(it, now) } }.toString()).apply()
        }
    }

    var theme: ThemeSettings
        get() = ThemeSettings().let { d ->
            ThemeSettings(
                accent = prefs.getInt("accent", d.accent),
                secondary = prefs.getInt("secondary", d.secondary),
                background = prefs.getInt("background", d.background),
                mode = prefs.getInt("mode", d.mode),
                bgImage = prefs.getString("bgImage", null),
                bgDim = prefs.getFloat("bgDim", d.bgDim),
                font = prefs.getString("font", d.font)!!,
                dynamicColors = prefs.getBoolean("dynamic", d.dynamicColors),
                blur = prefs.getBoolean("blur", d.blur),
            )
        }
        set(t) = prefs.edit()
            .putInt("accent", t.accent).putInt("secondary", t.secondary).putInt("background", t.background)
            .putInt("mode", t.mode).putString("bgImage", t.bgImage).putFloat("bgDim", t.bgDim).putString("font", t.font).putBoolean("dynamic", t.dynamicColors).putBoolean("blur", t.blur)
            .apply()

    var albumSort: AlbumSort
        get() = runCatching { AlbumSort.valueOf(prefs.getString("album_sort", null)!!) }.getOrDefault(AlbumSort.Title)
        set(v) = prefs.edit().putString("album_sort", v.name).apply()

    var playlistSort: PlaylistSort
        get() = runCatching { PlaylistSort.valueOf(prefs.getString("playlist_sort", null)!!) }.getOrDefault(PlaylistSort.Yours)
        set(v) = prefs.edit().putString("playlist_sort", v.name).apply()

    /** Newest first, at most 8. */
    var recentSearches: List<String>
        get() = runCatching { JSONArray(prefs.getString("recent_searches", "[]")).let { a -> (0 until a.length()).map(a::getString) } }.getOrDefault(emptyList())
        set(v) = prefs.edit().putString("recent_searches", JSONArray(v.take(8)).toString()).apply()

    var sort: SortOrder
        get() = runCatching { SortOrder.valueOf(prefs.getString("sort", null)!!) }.getOrDefault(SortOrder.Title)
        set(v) = prefs.edit().putString("sort", v.name).apply()

    fun edits(): Map<Long, SongEdit> = runCatching {
        val o = JSONObject(prefs.getString("edits", "{}")!!)
        o.keys().asSequence().associate { k ->
            val e = o.getJSONObject(k)
            k.toLong() to SongEdit(e.getString("title"), e.getString("artist"), e.getString("album"), e.optString("art").ifEmpty { null })
        }
    }.getOrDefault(emptyMap())

    fun saveEdits(map: Map<Long, SongEdit>) = prefs.edit().putString("edits", JSONObject().apply {
        map.forEach { (id, e) -> put(id.toString(), JSONObject().put("title", e.title).put("artist", e.artist).put("album", e.album).put("art", e.art ?: "")) }
    }.toString()).apply()

    fun stats(): Map<Long, PlayStat> = runCatching {
        val o = JSONObject(prefs.getString("stats", "{}")!!)
        o.keys().asSequence().associate { k -> o.getJSONArray(k).let { k.toLong() to PlayStat(it.getInt(0), it.getLong(1)) } }
    }.getOrDefault(emptyMap())

    fun recordPlay(id: Long) = synchronized(lock) {
        val now = System.currentTimeMillis()
        val stats = stats().toMutableMap()
        stats[id] = PlayStat((stats[id]?.count ?: 0) + 1, now)
        // shortcut: the play history is a capped string in prefs (~20k plays); a database would keep it all.
        val log = (prefs.getString("play_log", "")!!.split(',').filter { it.isNotEmpty() } + "$id:${now / 1000}").takeLast(20_000)
        prefs.edit()
            .putString("stats", JSONObject().apply { stats.forEach { (k, v) -> put(k.toString(), JSONArray(listOf(v.count, v.lastPlayed))) } }.toString())
            .putString("play_log", log.joinToString(","))
            .apply()
    }

    fun playLog(): List<PlayEvent> = prefs.getString("play_log", "")!!.split(',').mapNotNull { e ->
        val parts = e.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
        val id = parts[0].toLongOrNull() ?: return@mapNotNull null
        val sec = parts[1].toLongOrNull() ?: return@mapNotNull null
        PlayEvent(id, sec * 1000)
    }

    // Writes that the app screens, the playback service and the background lyrics job can all make: each reads the
    // latest saved value and merges, instead of saving a copy that might be out of date.

    fun putLyrics(key: String, text: String?) = synchronized(lock) {
        val all = lyrics().toMutableMap()
        if (text.isNullOrBlank()) all -= key else all[key] = text.trim()
        saveLyrics(all)
    }

    fun isFavorite(id: Long) = playlists().firstOrNull { it.id == FAVORITES_ID }?.songIds?.contains(id) == true

    /** Adds or removes a song from Favorites (created on first use); returns whether it is now a favorite. */
    fun toggleFavorite(id: Long): Boolean = synchronized(lock) {
        val all = playlists()
        val fav = all.firstOrNull { it.id == FAVORITES_ID }
        val nowFavorite = fav == null || id !in fav.songIds
        savePlaylists(
            when {
                fav == null -> listOf(Playlist(FAVORITES_ID, "Favorites", listOf(id))) + all
                nowFavorite -> all.map { if (it.id == FAVORITES_ID) it.copy(songIds = it.songIds + id) else it }
                else -> all.map { p -> if (p.id == FAVORITES_ID) p.copy(songIds = p.songIds.filter { it != id }) else p }
            },
        )
        nowFavorite
    }

    var tidyTitles: Boolean
        get() = prefs.getBoolean("tidy_titles", true)
        set(v) = prefs.edit().putBoolean("tidy_titles", v).apply()

    var smartShuffle: Boolean
        get() = prefs.getBoolean("smart_shuffle", true)
        set(v) = prefs.edit().putBoolean("smart_shuffle", v).apply()

    var levelling: Boolean
        get() = prefs.getBoolean("levelling", false)
        set(v) = prefs.edit().putBoolean("levelling", v).apply()

    var hiddenSongs: Set<Long>
        get() = prefs.getStringSet("hidden_songs", emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet()
        set(v) = prefs.edit().putStringSet("hidden_songs", v.map { it.toString() }.toSet()).apply()

    var hiddenFolders: Set<String>
        get() = prefs.getStringSet("hidden_folders", emptySet())!!.toSet()
        set(v) = prefs.edit().putStringSet("hidden_folders", v).apply()

    /** Raw library songs with tidied titles (if on) and the user's edits applied; edits always win. */
    fun prepare(raw: List<Song>): List<Song> {
        val edits = edits()
        val tidy = tidyTitles
        return raw.map { s ->
            val t = if (tidy) {
                val (title, artist) = tidySong(s.title, s.artist)
                s.copy(title = title, artist = artist, album = tidyAlbum(s.album, artist))
            } else s
            edits[s.id]?.let { e -> t.copy(title = e.title, artist = e.artist, album = e.album, customArt = e.art) } ?: t
        }
    }

    /** What every screen, the car and the lyrics job show: prepared songs minus hidden ones. */
    fun visibleSongs(context: Context): List<Song> = withoutHidden(prepare(queryLibrary(context)))

    fun withoutHidden(songs: List<Song>): List<Song> {
        val ids = hiddenSongs
        val dirs = hiddenFolders
        return songs.filterNot { it.id in ids || it.folder in dirs }
    }

    /** The Dynamic Island–style pill over other apps while music plays. */
    var island: Boolean
        get() = prefs.getBoolean("island", false)
        set(v) = prefs.edit().putBoolean("island", v).apply()

    var autoLyrics: Boolean
        get() = prefs.getBoolean("auto_lyrics", true)
        set(v) = prefs.edit().putBoolean("auto_lyrics", v).apply()

    // A new key: songs missed by the older, weaker search (no retry when busy, mixed-script titles) get another try.
    private val MISSES = "lyrics_missing_v2"

    private fun lyricsMisses(): JSONObject = runCatching { JSONObject(prefs.getString(MISSES, "{}")!!) }.getOrDefault(JSONObject())

    /** Songs lrclib had nothing for are skipped for two weeks, so replaying them doesn't re-ask every time. */
    fun lyricsMissedRecently(key: String) =
        System.currentTimeMillis() - lyricsMisses().optLong(key, 0) < 14L * 24 * 60 * 60 * 1000

    fun markLyricsMissing(key: String) =
        prefs.edit().remove("lyrics_missing").putString(MISSES, lyricsMisses().put(key, System.currentTimeMillis()).toString()).apply()

    fun savedQueue(): SavedQueue? {
        val ids = prefs.getString("queue", null)?.split(',')?.mapNotNull { it.toLongOrNull() }?.takeIf { it.isNotEmpty() } ?: return null
        return SavedQueue(ids, prefs.getInt("queue_index", 0), prefs.getLong("queue_pos", 0), prefs.getBoolean("queue_shuffle", false))
    }

    fun saveQueue(q: SavedQueue) = prefs.edit()
        .putString("queue", q.ids.joinToString(",")).putInt("queue_index", q.index).putLong("queue_pos", q.positionMs)
        .putBoolean("queue_shuffle", q.shuffled)
        .apply()

    fun savePosition(ms: Long) = prefs.edit().putLong("queue_pos", ms).apply()
}

private const val SHARE_TYPE = "musicplayer.playlist"

/** Shared playlists carry song metadata, not files: the receiver's own copies are matched by title + artist. */
fun encodePlaylist(name: String, songs: List<Song>): String = JSONObject()
    .put("type", SHARE_TYPE)
    .put("name", name)
    .put("songs", JSONArray(songs.map { JSONObject().put("title", it.title).put("artist", it.artist).put("album", it.album) }))
    .toString(2)

/** Returns the playlist name and its (title, artist) entries. */
fun decodePlaylist(text: String): Pair<String, List<Pair<String, String>>> {
    val o = JSONObject(text)
    require(o.optString("type") == SHARE_TYPE) { "not a playlist file" }
    val arr = o.getJSONArray("songs")
    val entries = (0 until arr.length()).map { arr.getJSONObject(it) }.map { it.optString("title") to it.optString("artist") }
    return o.optString("name").trim().take(100).ifEmpty { "Shared playlist" } to entries
}

fun queryLibrary(context: Context): List<Song> {
    val m = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    // RELATIVE_PATH and GENRE columns exist from Android 10 / 11; older phones use the file path and genre tables.
    @Suppress("DEPRECATION")
    val folderColumn = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA
    val projection = arrayOf(
        MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.DATE_ADDED, folderColumn,
        MediaStore.Audio.Media.YEAR, MediaStore.Audio.Media.DISPLAY_NAME,
    ) + if (Build.VERSION.SDK_INT >= 30) arrayOf(MediaStore.Audio.Media.GENRE) else emptyArray()
    val genres = if (Build.VERSION.SDK_INT >= 30) emptyMap() else oldGenres(context)
    val songs = ArrayList<Song>()
    try {
        context.contentResolver.query(
            m, projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE",
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val path = c.getString(8).orEmpty()
                songs += Song(
                    id = id,
                    title = c.getString(1).orUnknown("Unknown"),
                    artist = c.getString(2).orUnknown("Unknown artist"),
                    album = c.getString(3).orUnknown("Unknown album"),
                    albumId = c.getLong(4),
                    durationMs = c.getLong(5),
                    track = c.getInt(6),
                    dateAdded = c.getLong(7),
                    folder = if (Build.VERSION.SDK_INT >= 29) path.trimEnd('/') else File(path).parent.orEmpty(),
                    year = c.getInt(9),
                    fileName = c.getString(10).orEmpty(),
                    genre = (if (Build.VERSION.SDK_INT >= 30) c.getString(11) else genres[id]).orUnknown("").trim(), // "<unknown>" counts as no genre
                )
            }
        }
    } catch (_: SecurityException) {
        // permission revoked: show an empty library rather than crash
    }
    return songs
}

/** Genre per song id from the genre tables (before Android 11 there is no genre column). */
@Suppress("DEPRECATION")
private fun oldGenres(context: Context): Map<Long, String> {
    val out = HashMap<Long, String>()
    runCatching {
        context.contentResolver.query(
            MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME), null, null, null,
        )?.use { g ->
            while (g.moveToNext()) {
                val name = g.getString(1) ?: continue
                context.contentResolver.query(
                    MediaStore.Audio.Genres.Members.getContentUri("external", g.getLong(0)),
                    arrayOf(MediaStore.Audio.Genres.Members.AUDIO_ID), null, null, null,
                )?.use { members -> while (members.moveToNext()) out.putIfAbsent(members.getLong(0), name) }
            }
        }
    }
    return out
}

private fun String?.orUnknown(fallback: String) = if (isNullOrBlank() || this == MediaStore.UNKNOWN_STRING) fallback else this

package com.example.musicplayer

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val track: Int = 0, // MediaStore style: disc * 1000 + track
    val dateAdded: Long = 0, // seconds
    val customArt: String? = null, // cover picked in "Edit details"
    val genre: String = "",
    val folder: String = "", // e.g. "Music/Downloads", for hiding a whole folder
    val year: Int = 0,
    val fileName: String = "", // e.g. "Song.mp3", for M3U playlists
) {
    /** Identity that survives rescans and other devices: used for duplicates, lyrics and shared playlists. */
    val key = songKey(title, artist)
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    // lazy: computed once per song instead of on every recomposition (and keeps JVM unit tests off android.net.Uri)
    // The file's own picture, not the album's: Android gives every song tagged with the same album name one shared
    // picture (taken from just one of the files), so downloads sharing an album tag showed each other's covers.
    val artUri: Uri by lazy { customArt?.let(Uri::parse) ?: Uri.withAppendedPath(uri, "albumart") }
}

fun songKey(title: String, artist: String) = "${title.trim().lowercase()}|${artist.trim().lowercase()}"

/** [cover] is a picture the user chose (a file the app keeps); without one, the songs' covers stand in. */
data class Playlist(val id: Long, val name: String, val songIds: List<Long>, val cover: String? = null)

/** Keeps the first occurrence of each song; same title + artist counts as a duplicate even across different files. */
fun dedupe(ids: List<Long>, byId: Map<Long, Song>): List<Long> {
    val seen = HashSet<String>()
    return ids.filter { seen.add(byId[it]?.key ?: "#$it") }
}

enum class SearchField { All, Song, Artist, Album, Lyrics }

/** [lyrics] here is plain text (timestamps already stripped). */
fun search(songs: List<Song>, lyrics: Map<String, String>, query: String, field: SearchField): List<Song> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    return songs.filter { s ->
        when (field) {
            SearchField.All -> listOf(s.title, s.artist, s.album, lyrics[s.key].orEmpty())
            SearchField.Song -> listOf(s.title)
            SearchField.Artist -> listOf(s.artist)
            SearchField.Album -> listOf(s.album)
            SearchField.Lyrics -> listOf(lyrics[s.key].orEmpty())
        }.any { it.contains(q, ignoreCase = true) }
    }
}

/** The first lyrics line containing [query], to show why a song matched. */
fun lyricsSnippet(lyrics: String?, query: String): String? =
    lyrics?.lines()?.firstOrNull { it.contains(query.trim(), ignoreCase = true) }?.trim()

private val lrcTime = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
private val lrcTag = Regex("""^\[[a-zA-Z]+:.*]$""")

/** Strips LRC timestamps and header tags ([ar:...]) so .lrc files read as plain lyrics. */
fun cleanLyrics(raw: String): String =
    raw.lines().filterNot { lrcTag.matches(it.trim()) }.joinToString("\n") { it.replace(lrcTime, "").trim() }.trim()

data class LrcLine(val timeMs: Long, val text: String)

/** Timed lines of an .lrc text, sorted; empty when the lyrics have no timestamps. */
fun parseLrc(raw: String): List<LrcLine> = raw.lines().flatMap { line ->
    val stamps = lrcTime.findAll(line).toList()
    val text = line.replace(lrcTime, "").trim()
    stamps.map { m ->
        val (min, sec, frac) = m.destructured
        // "5" -> 500 ms, "50" -> 500 ms, "500" -> 500 ms
        val fracMs = if (frac.isEmpty()) 0 else (frac + "00").take(3).toInt()
        LrcLine(min.toLong() * 60_000 + sec.toLong() * 1000 + fracMs, text)
    }
}.sortedBy { it.timeMs }

/** Index of the line being sung at [positionMs], or -1 before the first line. */
fun currentLrcLine(lines: List<LrcLine>, positionMs: Long) = lines.indexOfLast { it.timeMs <= positionMs }

fun formatTime(ms: Long) = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)

/**
 * List keys that stay attached to the same row when others move, and stay unique when a song appears
 * more than once: "id#1", "id#2", ... (needed for animated reordering).
 */
fun occurrenceKeys(ids: List<Long>): List<String> {
    val seen = HashMap<Long, Int>()
    return ids.map { id ->
        val n = (seen[id] ?: 0) + 1
        seen[id] = n
        "$id#$n"
    }
}


enum class AlbumSort(val label: String) { Title("Title"), Artist("Artist"), Year("Year"), MostPlayed("Most played") }

enum class PlaylistSort(val label: String) { Yours("Your order"), Name("Name"), Newest("Newest"), Size("Most songs") }

/** The first letter shown beside the fast-scroll handle: digits and symbols group under "#". */
fun scrollLetter(text: String): String = text.trim().firstOrNull()?.uppercaseChar()?.takeIf { it.isLetter() }?.toString() ?: "#"

enum class SortOrder(val label: String) { Title("Title"), Artist("Artist"), Recent("Recently added"), Duration("Duration") }

fun sortSongs(songs: List<Song>, order: SortOrder): List<Song> = when (order) {
    SortOrder.Title -> songs.sortedBy { it.title.lowercase() }
    SortOrder.Artist -> songs.sortedWith(compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.track }))
    SortOrder.Recent -> songs.sortedByDescending { it.dateAdded }
    SortOrder.Duration -> songs.sortedByDescending { it.durationMs }
}

/** Album order: by disc/track number, untagged tracks last by title. */
fun albumOrder(songs: List<Song>) = songs.sortedWith(compareBy({ it.track == 0 }, { it.track }, { it.title.lowercase() }))

enum class SmartKind(val label: String) { RecentlyAdded("Recently added"), RecentlyPlayed("Recently played"), MostPlayed("Most played") }

data class PlayStat(val count: Int, val lastPlayed: Long)

fun smartSongs(kind: SmartKind, songs: List<Song>, stats: Map<Long, PlayStat>, limit: Int = 100): List<Song> = when (kind) {
    SmartKind.RecentlyAdded -> songs.sortedByDescending { it.dateAdded }
    SmartKind.RecentlyPlayed -> songs.filter { it.id in stats }.sortedByDescending { stats.getValue(it.id).lastPlayed }
    SmartKind.MostPlayed -> songs.filter { it.id in stats }.sortedByDescending { stats.getValue(it.id).count }
}.take(limit)

/** Matches shared (title, artist) entries to this device's songs; returns ids found and how many weren't. */
fun matchShared(entries: List<Pair<String, String>>, library: List<Song>): Pair<List<Long>, Int> {
    val byKey = library.associateBy { it.key }
    val ids = entries.mapNotNull { (title, artist) -> byKey[songKey(title, artist)]?.id }
    return ids to entries.size - ids.size
}

// QR sharing: "MPL1:" + base64url(deflate(name \n title\tartist \n ...)). Compressed so ~100 songs fit one code.

private const val QR_PREFIX = "MPL1:"
const val QR_MAX_CHARS = 1800 // beyond this a QR shown on a phone screen gets too dense to scan reliably

fun encodePlaylistQr(name: String, songs: List<Pair<String, String>>): String {
    fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')
    val text = (listOf(clean(name)) + songs.map { (t, a) -> "${clean(t)}\t${clean(a)}" }).joinToString("\n")
    val deflater = Deflater(Deflater.BEST_COMPRESSION, true).apply { setInput(text.toByteArray()); finish() }
    val out = ByteArrayOutputStream()
    val buf = ByteArray(4096)
    while (!deflater.finished()) out.write(buf, 0, deflater.deflate(buf))
    deflater.end()
    return QR_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
}

/** Returns the playlist name and its (title, artist) entries; throws IllegalArgumentException for foreign codes. */
fun decodePlaylistQr(code: String): Pair<String, List<Pair<String, String>>> {
    require(code.startsWith(QR_PREFIX)) { "not a playlist code" }
    val bytes = Base64.getUrlDecoder().decode(code.removePrefix(QR_PREFIX))
    val inflater = Inflater(true).apply { setInput(bytes) }
    val out = ByteArrayOutputStream()
    val buf = ByteArray(4096)
    while (!inflater.finished()) {
        val n = inflater.inflate(buf)
        if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
        out.write(buf, 0, n)
        require(out.size() < 1_000_000) { "playlist code too large" } // guard against a zip bomb in a scanned code
    }
    inflater.end()
    val lines = out.toString(Charsets.UTF_8.name()).lines()
    val entries = lines.drop(1).mapNotNull { line -> line.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }
    return lines.first().trim().take(100).ifEmpty { "Shared playlist" } to entries
}

// Tidy titles

private val titleJunk = listOf(
    Regex("""\((?:official|lyric|lyrics|audio|video|music video|visuali[sz]er|prod\.?|hd|hq|4k)[^)]*\)""", RegexOption.IGNORE_CASE),
    Regex("""\[[^\]]*]"""),
    Regex("""\s*\|.*$"""),
)
private val leadingTrackNo = Regex("""^\d{1,3}\s*[-.]\s*""")

/**
 * Title and artist without download-site clutter: "Eminem - 'Till I Collapse (Official Video) | HD" by
 * "Unknown artist" → ("'Till I Collapse", "Eminem"). Features ("ft. X") are kept; an empty result falls back.
 */
fun tidySong(title: String, artist: String): Pair<String, String> {
    var t = title
    var a = artist
    val unknown = artist == "Unknown artist"
    val dash = t.indexOf(" - ")
    if (dash > 0) {
        val left = t.substring(0, dash).trim()
        // "Artist - Title": only split when the left side names the artist, or one of them ("A X B - Title" by "A, B").
        if (unknown || splitArtists(artist).any { left.contains(it, ignoreCase = true) }) {
            if (unknown) a = left.replace(leadingTrackNo, "").trim().ifEmpty { artist }
            t = t.substring(dash + 3)
        }
    }
    titleJunk.forEach { t = t.replace(it, "") }
    t = t.replace(Regex("""\s+"""), " ").trim().trim('-', '–', ' ')
    return t.ifEmpty { title } to a
}

/** The same clean-up for album names such as "Abyusif - El Hob (Official Audio)". */
fun tidyAlbum(album: String, artist: String): String = tidySong(album, artist).first

// Smart shuffle

/**
 * A shuffle order (indices into [artists]) that starts with [first], tends to play favorites and often-played
 * songs earlier ([weights], higher = earlier) and avoids the same artist twice in a row where it can.
 */
fun smartShuffle(artists: List<String>, weights: List<Double>, first: Int, random: kotlin.random.Random): IntArray {
    val n = artists.size
    // Weighted random order (Efraimidis–Spirakis): sort by u^(1/w), so heavier songs tend to come first.
    // Each key is drawn once: a selector that draws on every comparison gives the sort contradictory answers, and it throws.
    val keys = DoubleArray(n) { Math.pow(random.nextDouble(), 1.0 / weights[it].coerceAtLeast(0.01)) }
    val pool = (0 until n).filter { it != first }.sortedByDescending { keys[it] }.toMutableList()
    val name = artists.map { it.lowercase() }
    val left = pool.groupingBy { name[it] }.eachCount().toMutableMap()
    val out = ArrayList<Int>(n)
    if (first in 0 until n) out += first
    while (pool.isNotEmpty()) {
        val previous = out.lastOrNull()?.let { name[it] }
        // If one artist fills more than half of what's left, play it now or a repeat becomes unavoidable later.
        val crowded = left.entries.maxByOrNull { it.value }?.takeIf { it.value * 2 > pool.size && it.key != previous }?.key
        val pick = if (crowded != null) {
            pool.indexOfFirst { name[it] == crowded }
        } else {
            // Look a little ahead for a different artist; further than that would undo the weighting.
            pool.indexOfFirst { name[it] != previous }.takeIf { it in 0..20 } ?: 0
        }
        val chosen = pool.removeAt(pick)
        left[name[chosen]] = left.getValue(name[chosen]) - 1
        out += chosen
    }
    return out.toIntArray()
}

// Listening stats

data class PlayEvent(val id: Long, val time: Long) // time in ms

data class ListeningStats(
    val plays: Int,
    val minutes: Long,
    val distinctSongs: Int,
    val topSongs: List<Pair<Song, Int>>,
    val topArtists: List<Pair<String, Int>>,
    val topGenres: List<Pair<String, Int>>,
)

/** Plays since [since] (ms). Listening time counts each play as the whole song: a fair estimate, not exact. */
fun listeningStats(log: List<PlayEvent>, byId: Map<Long, Song>, since: Long, top: Int = 5): ListeningStats {
    val plays = log.filter { it.time >= since }.mapNotNull { byId[it.id] }
    val artists = artistIndex(byId.values)
    fun <K> topBy(keys: (Song) -> List<K>) = plays.flatMap(keys).groupingBy { it }.eachCount().entries
        .sortedByDescending { it.value }.take(top).map { it.key to it.value }
    return ListeningStats(
        plays = plays.size,
        minutes = plays.sumOf { it.durationMs } / 60_000,
        distinctSongs = plays.distinctBy { it.id }.size,
        topSongs = topBy { listOf(it) },
        topArtists = topBy { s -> artists(s.artist).filter { it != "Unknown artist" } }, // a duet counts for both artists
        topGenres = topBy { listOfNotNull(it.genre.takeIf { g -> g.isNotBlank() }) },
    )
}

// Duplicates

/** Songs that appear more than once (same title and artist), each group with the longest copy first. */
fun duplicateGroups(songs: List<Song>): List<List<Song>> = songs.groupBy { it.key }.values
    .filter { it.size > 1 }
    .map { group -> group.sortedByDescending { it.durationMs } }
    .sortedBy { it.first().title.lowercase() }

// Backup

/**
 * Song ids differ between phones, so a backup records each id's song (by its raw title and artist) and restore maps
 * old ids to this phone's: old id → new id, leaving out songs this phone doesn't have.
 */
/**
 * Maps a backup's song ids to this device's. A song still here under the same id keeps it; otherwise it's matched by
 * title + artist. Without the first rule, two copies of one song (same title and artist) both landed on one copy.
 */
fun remapIds(oldKeys: Map<Long, String>, newIdsByKey: Map<String, Long>, keysHere: Map<Long, String> = emptyMap()): Map<Long, Long> =
    oldKeys.mapNotNull { (old, key) -> (if (keysHere[old] == key) old else newIdsByKey[key])?.let { old to it } }.toMap()

/**
 * A saved queue moved onto this phone ([moved]: each song's new id, null where it isn't here). The index still points
 * at the same song; if that song is missing, at the next one, from its start.
 */
fun remapQueue(moved: List<Long?>, index: Int, positionMs: Long): SavedQueue {
    val ids = moved.filterNotNull()
    return SavedQueue(ids, moved.take(index).count { it != null }, if (moved.getOrNull(index) != null) positionMs else 0L)
}

/** The bytes an HTTP Range header asks for; no header means the whole file, null means it can't be served. */
fun byteRange(header: String?, length: Long): LongRange? {
    if (header == null) return 0 until length
    val spec = header.substringAfter("bytes=", "").substringBefore(',').trim()
    val from = spec.substringBefore('-').trim()
    val to = spec.substringAfter('-', "").trim()
    val (start, end) = if (from.isEmpty()) {
        (length - (to.toLongOrNull() ?: return null)).coerceAtLeast(0) to length - 1 // "bytes=-500": the last 500
    } else {
        (from.toLongOrNull() ?: return null) to (to.toLongOrNull()?.coerceAtMost(length - 1) ?: (length - 1))
    }
    return if (start > end || start >= length) null else start..end
}

/** A slice of a long queue around the playing song, small enough to send to a Cast device; and where it starts. */
fun <T> queueWindow(items: List<T>, start: Int, before: Int = 5, total: Int = 50): Pair<List<T>, Int> {
    val from = minOf((start - before).coerceAtLeast(0), (items.size - total).coerceAtLeast(0))
    return items.subList(from, minOf(items.size, from + total)) to start - from
}

/** Where the saved current song lands once songs missing from the library are dropped; -1 if it's gone itself. */
fun resumeIndex(ids: List<Long>, index: Int, present: (Long) -> Boolean): Int =
    if (ids.getOrNull(index)?.let(present) != true) -1 else ids.take(index).count(present)

/**
 * The shuffle order for a queue playing [current]: it starts there, so every other song is still to come. With
 * [keepEarlier] (shuffle turned on part-way, or a restored queue) the songs before it stay before it, as already heard.
 */
fun shuffleOrder(artists: List<String>, weights: List<Double>, current: Int, keepEarlier: Boolean, random: kotlin.random.Random): IntArray {
    val order = smartShuffle(artists, weights, current, random)
    return if (keepEarlier) ((0 until current) + order.filter { it >= current }).toIntArray() else order
}

// Artists. A song can credit several ("Donia Wael, El Waili", "Travis Scott feat. Kacy Hill"); each is its own artist.

// A comma always separates artists, except before "The …" ("Tyler, The Creator").
private val creditComma = Regex(""",(?!\s*the\s)|;""", RegexOption.IGNORE_CASE)
private val creditFeaturing = Regex("""\s+(?:feat\.?|ft\.?|featuring|x|×)\s+""", RegexOption.IGNORE_CASE)
private val creditAnd = Regex("""\s+(?:&|and|و)\s+""", RegexOption.IGNORE_CASE)

/**
 * The individual artists in a song's credit. Commas, "feat.", "ft." and " x " always split. "&", "and" and "و" split
 * only when one side is also credited on its own somewhere in the library ([known], lowercase), so band names like
 * "Simon & Garfunkel" stay whole.
 */
fun splitArtists(credit: String, known: Set<String> = emptySet()): List<String> =
    credit.split(creditComma).flatMap { it.split(creditFeaturing) }.flatMap { part ->
        val sides = part.split(creditAnd)
        if (sides.size > 1 && sides.any { it.trim().lowercase() in known }) sides else listOf(part)
    }.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.ifEmpty { listOf(credit) }

/**
 * A splitter for every credit in [songs], spelling each artist the same way everywhere: a credit that stands alone
 * ("Donia Wael") sets the spelling, so "DONIA WAEL, El Waili" still lands under the same artist.
 */
fun artistIndex(songs: Collection<Song>): (String) -> List<String> {
    val spelling = HashMap<String, String>()
    songs.forEach { spelling.getOrPut(it.artist.trim().lowercase()) { it.artist.trim() } }
    val known = spelling.keys.toSet()
    val cache = HashMap<String, List<String>>()
    return { credit -> cache.getOrPut(credit) { splitArtists(credit, known).map { spelling.getOrPut(it.lowercase()) { it } } } }
}

/** Songs under each artist; a song with two artists is under both. */
fun songsByArtist(songs: Collection<Song>): Map<String, List<Song>> {
    val artists = artistIndex(songs)
    return songs.flatMap { s -> artists(s.artist).map { it to s } }.groupBy({ it.first }, { it.second })
}

// M3U playlists, the plain format other players read and write

/** One line pair of an M3U file: the path, and "Artist - Title" from its #EXTINF line when there is one. */
data class M3uEntry(val path: String, val title: String?)

fun decodeM3u(text: String): List<M3uEntry> {
    var info: String? = null
    val out = ArrayList<M3uEntry>()
    text.lineSequence().map { it.trim().removePrefix("﻿") }.filter { it.isNotEmpty() }.forEach { line ->
        when {
            line.startsWith("#EXTINF", ignoreCase = true) -> info = line.substringAfter(',', "").trim().ifEmpty { null }
            line.startsWith("#") -> Unit
            else -> { out += M3uEntry(line, info); info = null }
        }
    }
    return out
}

/** Library ids for an M3U file: by file name first, then by "Artist - Title"; returns the ids and how many matched none. */
fun matchM3u(entries: List<M3uEntry>, songs: List<Song>): Pair<List<Long>, Int> {
    val byFile = HashMap<String, Long>().apply { songs.forEach { if (it.fileName.isNotEmpty()) putIfAbsent(it.fileName.lowercase(), it.id) } }
    val byKey = HashMap<String, Long>().apply { songs.forEach { putIfAbsent(it.key, it.id) } }
    var missing = 0
    val ids = entries.mapNotNull { e ->
        val file = e.path.replace('\\', '/').substringAfterLast('/').lowercase()
        (byFile[file] ?: e.title?.let { t -> t.split(" - ", limit = 2).takeIf { it.size == 2 }?.let { (a, ti) -> byKey[songKey(ti, a)] } })
            .also { if (it == null) missing++ }
    }
    return ids to missing
}

/** An M3U file with each song's full path on this phone ([root]: where relative folders start). */
fun encodeM3u(songs: List<Song>, root: String = "/storage/emulated/0"): String = buildString {
    append("#EXTM3U\n")
    songs.forEach { s ->
        val dir = if (s.folder.startsWith("/")) s.folder else "$root/${s.folder}"
        append("#EXTINF:${s.durationMs / 1000},${s.artist} - ${s.title}\n")
        append("${dir.trimEnd('/')}/${s.fileName}\n")
    }
}

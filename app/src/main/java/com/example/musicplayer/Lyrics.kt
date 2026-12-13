package com.example.musicplayer

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/** One search result from lrclib.net. */
data class LyricsCandidate(
    val title: String,
    val artist: String,
    val durationSec: Double,
    val synced: String?,
    val plain: String?,
    val instrumental: Boolean,
)

private val features = listOf(
    Regex("""\((?:feat\.?|ft\.?|featuring)[^)]*\)""", RegexOption.IGNORE_CASE),
    Regex("""\s(?:feat\.?|ft\.?|featuring)\s.*$""", RegexOption.IGNORE_CASE),
    Regex("""\s@\S+"""), // "@AboElAnwar" handles from video titles
)

/**
 * The title and artist a lyrics site knows the song by: the tidied title without featured artists
 * ("Rainy Days ft. Eminem" → "Rainy Days"). The artist is null when unknown.
 */
fun lyricsQuery(song: Song): Pair<String, String?> {
    // "JadaL | جدل": the name before the bar is the one titles start with ("Jadal - Al Tobah").
    val tagArtist = song.artist.substringBefore('|').trim().ifEmpty { song.artist }
    val (tidy, artist) = tidySong(song.title, tagArtist)
    var title = tidy
    features.forEach { title = title.replace(it, "") }
    return title.replace(Regex("""\s+"""), " ").trim() to artist.takeUnless { it == "Unknown artist" }
}

private val arabicRun = Regex("""[؀-ۿ]+""")
private val latinRun = Regex("""[A-Za-z0-9'’.]+""")

/**
 * The titles to search for, best first. Video titles often carry the name twice, in English letters and in Arabic
 * ("El Shams - الشمس"), and the site lists it under one of them, so each half is tried alone before the whole.
 */
fun lyricsTitles(title: String): List<String> {
    if (!arabicRun.containsMatchIn(title) || !Regex("[A-Za-z]").containsMatchIn(title)) return listOf(title)
    fun without(run: Regex) = title.replace(run, " ")
        .replace(Regex("""\(\s*\)|\[\s*]"""), " ")
        .replace(Regex("""(\s*[-–|:]\s*)+"""), " - ")
        .replace(Regex("""\s+"""), " ")
        .trim(' ', '-', '–', '|', ':')
    return listOf(without(arabicRun), without(latinRun), title).filter { it.count(Char::isLetter) >= 2 }.distinct()
}

private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

/**
 * Picks lyrics from search results, which can include other songs by the same artist, so every pick must have the
 * same title (and artist, when known). Among those, one whose length matches the file (within 3 s) gives synced
 * lyrics when it has them; otherwise plain lyrics only, since a different cut of the song (radio edit, video rip)
 * would put synced timestamps out of step. Null when nothing fits.
 */
fun pickLyrics(candidates: List<LyricsCandidate>, title: String, artist: String?, durationSec: Double): String? {
    val t = norm(title)
    val a = artist?.let(::norm)
    val sameSong = candidates.filter { c ->
        val ct = norm(c.title)
        val titleMatches = ct.isNotEmpty() && (ct == t || (t.length >= 4 && (ct.contains(t) || t.contains(ct))))
        val artistMatches = a == null || norm(c.artist).let { it.isNotEmpty() && (it.contains(a) || a.contains(it)) }
        !c.instrumental && (c.synced != null || c.plain != null) && titleMatches && artistMatches
    }
    val sameLength = sameSong.filter { durationSec > 0 && abs(it.durationSec - durationSec) <= 3 }
    (sameLength.firstOrNull { it.synced != null } ?: sameLength.firstOrNull())?.let { return it.synced ?: it.plain }
    val any = sameSong.firstOrNull() ?: return null
    return any.plain ?: any.synced?.let(::cleanLyrics)
}

private const val USER_AGENT = "Iris/1.0 (Android music player)"

/**
 * Looks the song up on lrclib.net. Success(null) means the service has no lyrics for it; failure means the lookup
 * itself didn't work (offline, timeout, server busy) and is worth retrying later.
 */
suspend fun downloadLyrics(song: Song): Result<String?> = withContext(Dispatchers.IO) {
    runCatching {
        val (title, artist) = lyricsQuery(song)
        if (title.isBlank()) return@runCatching null
        val duration = song.durationMs / 1000.0
        fun search(params: String, t: String) = pickLyrics(parseResults(get("https://lrclib.net/api/search?$params")), t, artist, duration)
        lyricsTitles(title).firstNotNullOfOrNull { t ->
            if (artist != null) {
                search("track_name=${enc(t)}&artist_name=${enc(artist)}", t) ?: search("q=${enc("$artist $t")}", t)
            } else {
                search("q=${enc(t)}", t)
            }?.trim()?.takeIf { it.isNotEmpty() }
        }
    }
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

private fun get(url: String): String {
    var wait = 1_500L
    while (true) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", USER_AGENT)
            val code = c.responseCode
            // The free service often answers "busy" (about half the requests on a bad day); a few seconds later it
            // usually works. Before, a busy answer meant no lyrics until the song played again.
            if ((code == 429 || code >= 500) && wait <= 6_000) {
                Thread.sleep(wait)
                wait *= 2
                continue
            }
            check(code == 200) { "HTTP $code" }
            return read(c)
        } finally {
            c.disconnect()
        }
    }
}

private fun read(c: HttpURLConnection): String = c.inputStream.bufferedReader().use { r ->
    val sb = StringBuilder()
    val buf = CharArray(8192)
    while (true) {
        val n = r.read(buf)
        if (n < 0) break
        sb.append(buf, 0, n)
        check(sb.length < 2_000_000) { "response too large" } // a search result is a few KB
    }
    sb.toString()
}

/** The service answers errors such as "server busy" with a JSON object instead of a result list. */
private fun parseResults(json: String): List<LyricsCandidate> {
    check(json.trimStart().startsWith("[")) { JSONObject(json).optString("message", "unexpected response") }
    val a = JSONArray(json)
    return (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        fun text(key: String) = if (o.isNull(key)) null else o.optString(key).takeIf { it.isNotBlank() }
        LyricsCandidate(
            title = text("trackName").orEmpty(),
            artist = text("artistName").orEmpty(),
            durationSec = o.optDouble("duration", 0.0),
            synced = text("syncedLyrics"),
            plain = text("plainLyrics"),
            instrumental = o.optBoolean("instrumental"),
        )
    }
}

// Lyrics inside the music file

/**
 * Real lyrics, or null for what downloaders write instead: speech-to-text captions ("This is AI generated content",
 * "[Music]"), a lone "[Instrumental]", or a stray "." — all seen in this library's files.
 */
fun usableLyrics(raw: String): String? {
    val text = raw.replace("\u0000", "").trim()
    if (text.contains("AI generated", ignoreCase = true)) return null
    val lines = cleanLyrics(text).lines().map { it.trim() }.filter { it.isNotEmpty() && !(it.startsWith("[") && it.endsWith("]")) }
    return text.takeIf { lines.size >= 3 }
}

/** The usable lyrics in an MP3's ID3v2.3/2.4 tag (its USLT frame), given the whole tag; null when there are none. */
fun id3Lyrics(b: ByteArray): String? {
    if (b.size < 10 || String(b, 0, 3, Charsets.ISO_8859_1) != "ID3") return null
    val version = b[3].toInt()
    fun u8(i: Int) = b[i].toInt() and 0xFF
    if (version != 3 && version != 4) return null // 2.2 names frames differently and is rare
    if (u8(5) and 0x80 != 0) return null // "unsynchronised" tags are rare; not worth decoding
    fun syncsafe(i: Int) = (u8(i) shl 21) or (u8(i + 1) shl 14) or (u8(i + 2) shl 7) or u8(i + 3)
    fun int32(i: Int) = (u8(i) shl 24) or (u8(i + 1) shl 16) or (u8(i + 2) shl 8) or u8(i + 3)
    val end = minOf(b.size, 10 + syncsafe(6))
    var o = 10
    if (u8(5) and 0x40 != 0 && o + 4 <= end) o += if (version == 4) syncsafe(10) else int32(10) + 4 // extended header
    while (o + 10 <= end) {
        val id = String(b, o, 4, Charsets.ISO_8859_1)
        if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) break // padding: no more frames
        val size = if (version == 4) syncsafe(o + 4) else int32(o + 4)
        val start = o + 10
        if (size <= 0 || start + size > end) break
        if (id == "USLT" && size > 5) {
            // encoding, 3-letter language, a description ending in a terminator, then the lyrics
            val enc = u8(start)
            val wide = enc == 1 || enc == 2
            val stop = start + size
            var p = start + 4
            while (p < stop && !(if (wide) p + 1 < stop && b[p] == 0.toByte() && b[p + 1] == 0.toByte() else b[p] == 0.toByte())) p += if (wide) 2 else 1
            p += if (wide) 2 else 1
            if (p < stop) {
                val charset = when (enc) { 0 -> Charsets.ISO_8859_1; 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; else -> Charsets.UTF_8 }
                usableLyrics(String(b, p, stop - p, charset))?.let { return it }
            }
        }
        o = start + size
    }
    return null
}

/** Lyrics written into the song's own file, read from its ID3 tag at the start; null for none (or other formats). */
fun fileLyrics(context: Context, song: Song): String? = runCatching {
    context.contentResolver.openInputStream(song.uri)?.use { input ->
        val data = java.io.DataInputStream(input)
        val head = ByteArray(10)
        data.readFully(head)
        if (String(head, 0, 3, Charsets.ISO_8859_1) != "ID3") return@use null
        val size = head.drop(6).fold(0) { acc, x -> (acc shl 7) or (x.toInt() and 0x7F) }
        if (size > 16_000_000) return@use null // a tag this big is a giant cover picture, not worth the memory
        val tag = head.copyOf(10 + size)
        data.readFully(tag, 10, size)
        id3Lyrics(tag)
    }
}.getOrNull()

/**
 * Lyrics for a song that has none: the file's own first (they belong to this exact recording), then lrclib.net when
 * [searchOnline]. The site's lyrics win only when they're synced and the file's aren't. Success(null) means none
 * anywhere; failure means the site couldn't be reached and the file had nothing.
 */
suspend fun findLyrics(context: Context, song: Song, searchOnline: Boolean): Result<String?> {
    val file = withContext(Dispatchers.IO) { fileLyrics(context, song) }
    if (!searchOnline || (file != null && parseLrc(file).isNotEmpty())) return Result.success(file)
    return downloadLyrics(song).fold(
        onSuccess = { web -> Result.success(if (web != null && (file == null || parseLrc(web).isNotEmpty())) web else file) },
        onFailure = { if (file != null) Result.success(file) else Result.failure(it) },
    )
}

/**
 * Downloads lyrics for every song in the library that has none, about one song a second to go easy on the free
 * service. Android may pause it after ~10 minutes and resume later; it just picks up with the songs still missing.
 */
class LyricsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val store = Store(applicationContext)
        val have = store.lyrics().keys
        // Songs the site recently had nothing for still get their file read; only the site is skipped.
        val todo = store.visibleSongs(applicationContext)
            .filter { it.key !in have }
            .distinctBy { it.key }
        val found = HashMap<String, String>()
        val missing = ArrayList<String>()
        var foundTotal = 0
        var failuresInARow = 0
        fun flush() {
            store.saveLyricsResults(found, missing)
            found.clear()
            missing.clear()
        }
        try {
            for ((i, song) in todo.withIndex()) {
                setProgress(workDataOf(KEY_DONE to i, KEY_TOTAL to todo.size, KEY_FOUND to foundTotal))
                val search = !store.lyricsMissedRecently(song.key)
                val result = findLyrics(applicationContext, song, search)
                result.onSuccess { text ->
                    if (text == null) { if (search) missing += song.key } else {
                        found[song.key] = text
                        foundTotal++
                    }
                }
                if (result.isFailure) {
                    // Offline or the service is struggling: back off, and after a few misses let WorkManager retry later.
                    if (++failuresInARow >= 5) return Result.retry()
                    delay(30_000)
                } else failuresInARow = 0
                if (found.size + missing.size >= 15) flush() // a few writes for the whole library, not one per song
                if (search) delay(1_000) // the pause is for the free site; reading files needs none
            }
        } finally {
            flush() // also when Android stops the job early
        }
        return Result.success(workDataOf(KEY_DONE to todo.size, KEY_TOTAL to todo.size, KEY_FOUND to foundTotal))
    }

    companion object {
        const val NAME = "lyrics-whole-library"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_FOUND = "found"

        fun start(context: Context) = WorkManager.getInstance(context).enqueueUniqueWork(
            NAME,
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<LyricsWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )

        fun stop(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(NAME)
    }
}

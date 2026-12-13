package com.example.musicplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelTest {
    private val a = Song(1, "Hello", "Adele", "25", 10, 1000)
    private val aCopy = Song(2, " hello ", "ADELE", "25 (Deluxe)", 11, 1000) // same song, different file
    private val b = Song(3, "Yesterday", "The Beatles", "Help!", 12, 1000)
    private val byId = listOf(a, aCopy, b).associateBy { it.id }

    @Test
    fun dedupeKeepsFirstOccurrence() {
        assertEquals(listOf(1L, 3L), dedupe(listOf(1, 3, 1, 2, 3), byId))
    }

    @Test
    fun dedupeKeepsSongsMissingFromLibrary() {
        assertEquals(listOf(99L, 1L), dedupe(listOf(99, 1, 99), byId))
    }

    @Test
    fun searchByField() {
        val songs = listOf(a, b)
        val lyrics = mapOf(b.key to "Yesterday, all my troubles seemed so far away")
        assertEquals(listOf(b), search(songs, lyrics, "troubles", SearchField.All))
        assertEquals(listOf(b), search(songs, lyrics, "troubles", SearchField.Lyrics))
        assertEquals(emptyList<Song>(), search(songs, lyrics, "troubles", SearchField.Song))
        assertEquals(listOf(a), search(songs, lyrics, "adele", SearchField.Artist))
        assertEquals(listOf(b), search(songs, lyrics, "help", SearchField.Album))
        assertEquals(emptyList<Song>(), search(songs, lyrics, "  ", SearchField.All))
    }

    @Test
    fun parseLrcHandlesFractionsAndRepeatedStamps() {
        val lines = parseLrc("[ar:X]\n[00:01.5]One\n[00:04.20][01:30.000]Two\nplain line")
        assertEquals(listOf(LrcLine(1500, "One"), LrcLine(4200, "Two"), LrcLine(90_000, "Two")), lines)
        assertEquals(-1, currentLrcLine(lines, 1000))
        assertEquals(0, currentLrcLine(lines, 1500))
        assertEquals(1, currentLrcLine(lines, 60_000))
        assertEquals(2, currentLrcLine(lines, 100_000))
        assertEquals(emptyList<LrcLine>(), parseLrc("just words\nno stamps"))
    }

    @Test
    fun qrCodeRoundTrips() {
        val songs = (1..100).map { "Song number $it" to "Artist ${it % 7}" }
        val code = encodePlaylistQr("Road\ttrip", songs)
        assert(code.length <= QR_MAX_CHARS) { "100 songs should fit: ${code.length}" }
        assertEquals("Road trip" to songs, decodePlaylistQr(code))
    }

    @Test(expected = IllegalArgumentException::class)
    fun qrRejectsForeignCodes() {
        decodePlaylistQr("https://example.com")
    }

    @Test
    fun matchSharedFindsLocalCopies() {
        val (ids, missing) = matchShared(listOf("HELLO" to "adele", "Nope" to "Nobody"), listOf(a, b))
        assertEquals(listOf(1L), ids)
        assertEquals(1, missing)
    }

    @Test
    fun sortingAndAlbumOrder() {
        val t1 = Song(10, "B", "Z", "Al", 1, 100, track = 2, dateAdded = 5)
        val t2 = Song(11, "A", "Y", "Al", 1, 300, track = 1, dateAdded = 9)
        val t3 = Song(12, "C", "X", "Al", 1, 200, track = 0, dateAdded = 1)
        assertEquals(listOf(t2, t1, t3), sortSongs(listOf(t1, t2, t3), SortOrder.Title))
        assertEquals(listOf(t3, t2, t1), sortSongs(listOf(t1, t2, t3), SortOrder.Artist))
        assertEquals(listOf(t2, t1, t3), sortSongs(listOf(t1, t2, t3), SortOrder.Recent))
        assertEquals(listOf(t2, t3, t1), sortSongs(listOf(t1, t2, t3), SortOrder.Duration))
        assertEquals(listOf(t2, t1, t3), albumOrder(listOf(t3, t1, t2)))
    }

    @Test
    fun occurrenceKeysStayUniqueAndStable() {
        assertEquals(listOf("1#1", "2#1", "1#2"), occurrenceKeys(listOf(1, 2, 1)))
        // Removing the middle row keeps the other rows' keys, so they animate instead of being replaced.
        assertEquals(listOf("1#1", "1#2"), occurrenceKeys(listOf(1, 1)))
    }

    @Test
    fun smartPlaylists() {
        val stats = mapOf(1L to PlayStat(5, 100), 3L to PlayStat(9, 50))
        assertEquals(listOf(a, b), smartSongs(SmartKind.RecentlyPlayed, listOf(a, aCopy, b), stats))
        assertEquals(listOf(b, a), smartSongs(SmartKind.MostPlayed, listOf(a, aCopy, b), stats))
    }

    @Test
    fun lyricsQueryCleansMessyTitles() {
        assertEquals("'Till I Collapse" to "Eminem", lyricsQuery(Song(1, "Eminem - 'Till I Collapse (Official Video) | HD", "Eminem", "x", 1, 1)))
        assertEquals("POKERFACE" to "BEGAD", lyricsQuery(Song(1, "2- BEGAD - POKERFACE | بيجاد", "BEGAD", "x", 1, 1)))
        assertEquals("Persona" to "Abyusif", lyricsQuery(Song(1, "Abyusif - Persona [Prod. X]", "Unknown artist", "x", 1, 1)))
        assertEquals("Rainy Days" to "Westside Boogie", lyricsQuery(Song(1, "Rainy Days ft. Eminem", "Westside Boogie", "x", 1, 1)))
        // A dash that isn't "Artist - Title" stays in the title.
        assertEquals("Love - Hate" to "Band", lyricsQuery(Song(1, "Love - Hate", "Band", "x", 1, 1)))
        // Artist tags in two scripts, and video-title handles.
        assertEquals("Al Tobah جدل - التوبة" to "JadaL", lyricsQuery(Song(1, "Jadal - Al Tobah جدل - التوبة", "JadaL | جدل", "x", 1, 1)))
        assertEquals("SD2ENY - صدقيني" to "Abyusif", lyricsQuery(Song(1, "SD2ENY - صدقيني Featuring @AboElAnwar  (Prod. @LilBaba )", "Abyusif", "x", 1, 1)))
    }

    /** An ID3v2 tag holding one USLT frame with [text] in [encoding] (0 Latin-1, 1 UTF-16 with BOM, 3 UTF-8), then padding. */
    private fun id3(text: String, encoding: Int = 3, version: Int = 4): ByteArray {
        val charset = when (encoding) { 0 -> Charsets.ISO_8859_1; 1 -> Charsets.UTF_16; else -> Charsets.UTF_8 }
        val terminator = if (encoding == 1) byteArrayOf(0, 0) else byteArrayOf(0)
        val body = byteArrayOf(encoding.toByte()) + "eng".toByteArray() + terminator + text.toByteArray(charset)
        fun size(n: Int, safe: Boolean) = if (safe) byteArrayOf((n shr 21 and 0x7F).toByte(), (n shr 14 and 0x7F).toByte(), (n shr 7 and 0x7F).toByte(), (n and 0x7F).toByte())
            else byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())
        val title = "TIT2".toByteArray() + size(6, version == 4) + byteArrayOf(0, 0, 3) + "Song!".toByteArray()
        val frames = title + "USLT".toByteArray() + size(body.size, version == 4) + byteArrayOf(0, 0) + body + ByteArray(64)
        return "ID3".toByteArray() + byteArrayOf(version.toByte(), 0, 0) + size(frames.size, true) + frames
    }

    @Test
    fun lyricsAreReadFromTheFilesTag() {
        val arabic = "انت بتحس ب ايه؟\nقولي بتحس ب ايه؟\nوحشاني والله"
        assertEquals(arabic, id3Lyrics(id3(arabic, encoding = 1)))
        assertEquals("Fly me to the moon\nLet me play among the stars\nLet me see", id3Lyrics(id3("Fly me to the moon\nLet me play among the stars\nLet me see", encoding = 0, version = 3)))
        val synced = "[00:03.98]one\n[00:07.77]two\n[00:11.25]three"
        assertEquals(synced, id3Lyrics(id3("$synced\u0000")))
        // What downloaders write instead of lyrics counts as none.
        assertNull(id3Lyrics(id3("[00:00.00]This is AI generated content\n[00:11.13][Music] hey\n[00:12.00]la\n[00:13.00]la")))
        assertNull(id3Lyrics(id3("[Instrumental]\n\n\u0000")))
        assertNull(id3Lyrics(id3(".")))
        assertNull(id3Lyrics("not a tag at all".toByteArray()))
    }

    @Test
    fun lyricsTitlesTryEachScriptAlone() {
        assertEquals(listOf("El Shams", "الشمس", "El Shams - الشمس"), lyricsTitles("El Shams - الشمس"))
        assertEquals(listOf("Haseb Haseb", "كايروكي - حاسب حاسب", "Haseb Haseb كايروكي - حاسب حاسب"), lyricsTitles("Haseb Haseb كايروكي - حاسب حاسب"))
        assertEquals("SD2ENY", lyricsTitles("SD2ENY - صدقيني").first())
        // One script only: searched as it is.
        assertEquals(listOf("Neftas"), lyricsTitles("Neftas"))
        assertEquals(listOf("ويفي"), lyricsTitles("ويفي"))
    }

    @Test
    fun pickLyricsPrefersMatchingLengthThenSameSong() {
        val synced = "[00:01.00]Hey"
        val exact = LyricsCandidate("Till I Collapse", "Eminem", 297.0, synced, "Hey", false)
        val longer = LyricsCandidate("Till I Collapse", "Eminem", 324.0, synced, "Hey plain", false)
        val other = LyricsCandidate("Lose Yourself", "Eminem", 297.0, null, "Other", false)
        assertEquals(synced, pickLyrics(listOf(longer, exact), "'Till I Collapse", "Eminem", 297.0))
        // Different cut of the song: plain lyrics, since synced timing wouldn't line up.
        assertEquals("Hey plain", pickLyrics(listOf(longer), "'Till I Collapse", "Eminem", 297.0))
        // A different song by the same artist must never be picked, even with the same length.
        assertEquals(null, pickLyrics(listOf(other), "'Till I Collapse", "Eminem", 297.0))
        assertEquals(null, pickLyrics(listOf(exact.copy(artist = "Someone Else")), "'Till I Collapse", "Eminem", 297.0))
        assertEquals(null, pickLyrics(listOf(longer.copy(title = "Something Else")), "'Till I Collapse", "Eminem", 200.0))
        assertEquals(null, pickLyrics(listOf(exact.copy(instrumental = true)), "'Till I Collapse", "Eminem", 297.0))
    }

    @Test
    fun tidySongCleansTitlesButKeepsFeatures() {
        assertEquals("Persona" to "Abyusif", tidySong("Abyusif - Persona [Prod. X]", "Unknown artist"))
        assertEquals("BEGAD" , tidySong("2- BEGAD - POKERFACE", "Unknown artist").second) // track number dropped
        assertEquals("POKERFACE" to "BEGAD", tidySong("2- BEGAD - POKERFACE | بيجاد", "BEGAD"))
        assertEquals("Rainy Days ft. Eminem" to "Westside Boogie", tidySong("Rainy Days ft. Eminem", "Westside Boogie"))
        assertEquals("Love - Hate" to "Band", tidySong("Love - Hate", "Band"))
        assertEquals("El Darb Bada2" to "Abo El Anwar, AYVO", tidySong("Abo El Anwar X Ayvo - El Darb Bada2", "Abo El Anwar, AYVO"))
        // Never tidies a title away to nothing.
        assertEquals("(Official Video)" to "X", tidySong("(Official Video)", "X"))
        assertEquals("El Hob", tidyAlbum("Abyusif - El Hob (Official Audio)", "Abyusif"))
    }

    @Test
    fun smartShuffleStartsRightAndSpreadsArtists() {
        val artists = listOf("A", "A", "A", "B", "B", "C", "C", "D")
        repeat(20) { seed ->
            val order = smartShuffle(artists, List(artists.size) { 1.0 }, first = 3, random = kotlin.random.Random(seed))
            assertEquals((0 until artists.size).toSet(), order.toSet()) // a full permutation
            assertEquals(3, order.first())
            val sameInARow = order.toList().zipWithNext().count { (x, y) -> artists[x] == artists[y] }
            assert(sameInARow == 0) { "seed $seed repeats an artist: ${order.map { artists[it] }}" }
        }
        // Heavier songs come early far more often than not.
        val early = (0 until 200).count { seed ->
            smartShuffle(List(10) { "$it" }, List(10) { if (it == 9) 50.0 else 1.0 }, -1, kotlin.random.Random(seed)).indexOf(9) < 3
        }
        assert(early > 150) { "favorite came early only $early/200 times" }
    }

    @Test
    fun smartShuffleHandlesAWholeLibrary() {
        // A random key drawn on every comparison made the sort throw "Comparison method violates its general contract".
        val artists = List(1500) { "artist ${it % 40}" }
        val weights = List(1500) { 1.0 + it % 5 }
        repeat(30) { seed ->
            val order = smartShuffle(artists, weights, first = 7, random = kotlin.random.Random(seed))
            assertEquals(1500, order.toSet().size)
        }
    }

    @Test
    fun listeningStatsCountsPeriod() {
        val log = listOf(PlayEvent(1, 100), PlayEvent(3, 200), PlayEvent(3, 300), PlayEvent(99, 300), PlayEvent(1, 10))
        val s = listeningStats(log, byId, since = 100)
        assertEquals(3, s.plays) // the play at t=10 is before the period; id 99 isn't in the library
        assertEquals(listOf(b to 2, a to 1), s.topSongs)
        assertEquals(listOf("The Beatles" to 2, "Adele" to 1), s.topArtists)
        assertEquals(2, s.distinctSongs)
    }

    @Test
    fun duplicateGroupsKeepLongestFirst() {
        val short = Song(20, "Hello", "Adele", "Clip", 9, 60_000)
        val groups = duplicateGroups(listOf(a, b, aCopy, short))
        assertEquals(1, groups.size) // "Yesterday" appears once, so it isn't a duplicate
        assertEquals(setOf(1L, 2L, 20L), groups[0].map { it.id }.toSet())
        assertEquals(20L, groups[0].first().id) // 60 s beats the two 1 s copies
    }

    @Test
    fun remapIdsMatchesByIdentity() {
        val old = mapOf(1L to "hello|adele", 2L to "yesterday|the beatles", 3L to "gone|nobody")
        val here = mapOf("hello|adele" to 101L, "yesterday|the beatles" to 102L)
        assertEquals(mapOf(1L to 101L, 2L to 102L), remapIds(old, here)) // song 3 isn't on this phone
    }

    @Test
    fun remapIdsKeepsEachCopyOfADuplicateOnTheSamePhone() {
        // Two copies of one song: same title and artist, different files.
        val old = mapOf(5L to "z5m|blvxb", 6L to "z5m|blvxb")
        val here = mapOf("z5m|blvxb" to 5L)
        assertEquals(mapOf(5L to 5L, 6L to 6L), remapIds(old, here, mapOf(5L to "z5m|blvxb", 6L to "z5m|blvxb")))
        assertEquals(mapOf(5L to 5L, 6L to 5L), remapIds(old, here)) // on a new phone the key is all there is
    }

    @Test
    fun cleanLyricsStripsLrc() {
        val lrc = "[ar:The Beatles]\n[ti:Yesterday]\n[00:01.50]Yesterday\n[00:04.20][01:30.00]All my troubles\n[Chorus]"
        assertEquals("Yesterday\nAll my troubles\n[Chorus]", cleanLyrics(lrc))
    }

    @Test
    fun byteRangeHandlesCommonForms() {
        assertEquals(0L..999L, byteRange(null, 1000))
        assertEquals(0L..999L, byteRange("bytes=0-", 1000))
        assertEquals(100L..199L, byteRange("bytes=100-199", 1000))
        assertEquals(900L..999L, byteRange("bytes=-100", 1000))
        assertEquals(500L..999L, byteRange("bytes=500-5000", 1000))
        assertEquals(null, byteRange("bytes=1000-", 1000))
        assertEquals(null, byteRange("bytes=abc", 1000))
    }

    @Test
    fun queueWindowKeepsThePlayingSongInside() {
        val items = (0 until 200).toList()
        assertEquals(items.subList(0, 50) to 3, queueWindow(items, 3))
        assertEquals(items.subList(95, 145) to 5, queueWindow(items, 100))
        assertEquals(items.subList(150, 200) to 49, queueWindow(items, 199))
        assertEquals(listOf(0, 1, 2) to 1, queueWindow(listOf(0, 1, 2), 1))
    }

    @Test
    fun resumeIndexPicksTheSavedCopyOfADuplicate() {
        // Song 7 is queued twice; the saved position is the second copy, and song 9 has left the library.
        val ids = listOf(7L, 9L, 3L, 7L, 5L)
        assertEquals(2, resumeIndex(ids, 3) { it != 9L })
        assertEquals(-1, resumeIndex(ids, 1) { it != 9L })
        assertEquals(-1, resumeIndex(ids, 10) { true })
    }

    @Test
    fun shuffleOrderStartsAtTheCurrentSong() {
        val artists = List(10) { "$it" }
        val weights = List(10) { 1.0 }
        repeat(20) { seed ->
            val fresh = shuffleOrder(artists, weights, 6, keepEarlier = false, kotlin.random.Random(seed))
            assertEquals(6, fresh.first()) // nothing is skipped: the rest all come after it
            assertEquals((0 until 10).toSet(), fresh.toSet())
            val turnedOn = shuffleOrder(artists, weights, 6, keepEarlier = true, kotlin.random.Random(seed))
            assertEquals(listOf(0, 1, 2, 3, 4, 5, 6), turnedOn.take(7)) // already heard stays behind
            assertEquals(setOf(7, 8, 9), turnedOn.drop(7).toSet())
        }
    }

    @Test
    fun songCreditsSplitIntoArtists() {
        assertEquals(listOf("Abo El Anwar", "Alfy"), splitArtists("Abo El Anwar, Alfy"))
        assertEquals(listOf("Travis Scott", "Kacy Hill"), splitArtists("Travis Scott feat. Kacy Hill"))
        assertEquals(listOf("A", "B", "C"), splitArtists("A ft B x C"))
        assertEquals(listOf("Tyler, The Creator"), splitArtists("Tyler, The Creator"))
        // "&" only splits when a side is also credited alone, so bands keep their name.
        assertEquals(listOf("Simon & Garfunkel"), splitArtists("Simon & Garfunkel", setOf("paul simon")))
        assertEquals(listOf("Donia Wael", "El Waili"), splitArtists("Donia Wael & El Waili", setOf("donia wael")))
        assertEquals(listOf("Malcolm X"), splitArtists("Malcolm X"))
    }

    @Test
    fun duetsAppearUnderEachArtist() {
        fun song(id: Long, artist: String) = Song(id, "t$id", artist, "a", 0, 1000, 0, 0)
        val songs = listOf(song(1, "Abo El Anwar"), song(2, "Abo El Anwar, Alfy"), song(3, "ABO EL ANWAR, Lil Baba"))
        val byArtist = songsByArtist(songs)
        assertEquals(listOf(1L, 2L, 3L), byArtist["Abo El Anwar"]!!.map { it.id })
        assertEquals(setOf("Abo El Anwar", "Alfy", "Lil Baba"), byArtist.keys)
    }

    @Test
    fun remapQueueKeepsPointingAtTheSameSong() {
        assertEquals(SavedQueue(listOf(11L, 13L), 1, 5000), remapQueue(listOf(11L, null, 13L), 2, 5000))
        // The playing song isn't on this phone: the next one, from the start.
        assertEquals(SavedQueue(listOf(11L, 13L), 1, 0), remapQueue(listOf(11L, null, 13L), 1, 5000))
    }

    @Test
    fun m3uRoundTripsAndMatchesByFileThenName() {
        val songs = listOf(
            Song(1, "Mongini", "Arsenik", "a", 0, 200_000, folder = "Music/SnapTube Audio", fileName = "Mongini.mp3"),
            Song(2, "Star", "Arsenik", "a", 0, 180_000, fileName = "star (1).m4a"),
        )
        val text = encodeM3u(songs.take(1))
        assertEquals("#EXTM3U\n#EXTINF:200,Arsenik - Mongini\n/storage/emulated/0/Music/SnapTube Audio/Mongini.mp3\n", text)
        // Another player's file: Windows paths, a byte-order mark, a song only matched by its #EXTINF name, one missing.
        val other = "\uFEFF#EXTM3U\r\nC:\\Music\\MONGINI.MP3\r\n#EXTINF:180,Arsenik - Star\r\nelsewhere/star.mp3\r\nnope.mp3\r\n"
        assertEquals(listOf(1L, 2L) to 1, matchM3u(decodeM3u(other), songs))
    }

    @Test
    fun scrollLettersGroupDigitsAndSymbols() {
        assertEquals("M", scrollLetter("mongini"))
        assertEquals("#", scrollLetter("300 Marra"))
        assertEquals("#", scrollLetter(""))
    }
}

package com.example.musicplayer

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Backup and restore of everything the app has saved: playlists and favorites, lyrics, play counts and history,
 * song edits, hidden songs, the theme and sound settings. Song ids differ between phones, so the backup also
 * records which song each id was, and restore moves id-based data onto this phone's ids.
 */
object Backup {
    private const val TYPE = "player.backup"

    fun export(context: Context, out: OutputStream) {
        val json = JSONObject()
            .put("type", TYPE)
            .put("version", 1)
            .put("created", System.currentTimeMillis())
            // Raw library tags (not tidied or edited), so the same files are recognised on another phone.
            .put("songs", JSONObject().apply { queryLibrary(context).forEach { put(it.id.toString(), it.key) } })
            .put("player", toJson(prefs(context, "player")))
            .put("lyrics", toJson(prefs(context, "lyrics")))
            // Playlist pictures live in the app's own folder; without the files a restore would show none.
            .put("covers", JSONObject().apply {
                coverDir(context).listFiles()?.forEach { put(it.name, java.util.Base64.getEncoder().encodeToString(it.readBytes())) }
            })
        out.writer().use { it.write(json.toString()) }
    }

    /** Replaces the app's saved data with the backup's; returns a summary. Throws for a file that isn't a backup. */
    fun restore(context: Context, input: InputStream): String {
        val o = JSONObject(input.reader().use { it.readText() })
        require(o.optString("type") == TYPE) { "not an Iris backup" }
        val oldKeys = o.getJSONObject("songs").let { s -> s.keys().asSequence().associate { it.toLong() to s.getString(it) } }
        val library = queryLibrary(context)
        val here = HashMap<String, Long>().apply { library.forEach { putIfAbsent(it.key, it.id) } }
        val ids = remapIds(oldKeys, here, library.associate { it.id to it.key })
        fun move(id: Long) = ids[id]
        // Names come from a file anyone could have made: only "<digits>.jpg" is written, never a path.
        val covers = o.optJSONObject("covers")?.let { c ->
            c.keys().asSequence().filter { it.matches(Regex("""\d+\.jpg""")) }.associateWith { java.util.Base64.getDecoder().decode(c.getString(it)) }
        }.orEmpty()

        val player = o.getJSONObject("player")
        val edit = prefs(context, "player").edit().clear()
        var playlists = 0
        player.keys().forEach { key ->
            val entry = player.getJSONObject(key)
            when (key) {
                "playlists" -> {
                    val list = JSONArray(entry.getString("v"))
                    playlists = list.length()
                    for (i in 0 until list.length()) {
                        val p = list.getJSONObject(i)
                        val songs = p.getJSONArray("songs")
                        p.put("songs", JSONArray((0 until songs.length()).mapNotNull { move(songs.getLong(it)) }))
                        // The same picture at this phone's path (the app's folder can differ between phones and users).
                        Uri.parse(p.optString("cover")).lastPathSegment?.takeIf { it in covers }?.let {
                            p.put("cover", Uri.fromFile(File(coverDir(context), it)).toString())
                        }
                    }
                    edit.putString(key, list.toString())
                }
                "stats", "edits" -> {
                    val old = JSONObject(entry.getString("v"))
                    edit.putString(key, JSONObject().apply {
                        old.keys().forEach { k -> move(k.toLong())?.let { put(it.toString(), old.get(k)) } }
                    }.toString())
                }
                "play_log" -> edit.putString(key, entry.getString("v").split(',').mapNotNull { e ->
                    val (id, sec) = e.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
                    id.toLongOrNull()?.let(::move)?.let { "$it:$sec" }
                }.joinToString(","))
                "queue", "queue_index", "queue_pos" -> Unit // together, below
                "hidden_songs" -> edit.putStringSet(key, entry.getJSONArray("v").let { a -> (0 until a.length()).mapNotNull { move(a.getString(it).toLong())?.toString() }.toSet() })
                else -> put(edit, key, entry)
            }
        }
        // Songs missing here leave the queue, so the index is counted again: else the resume lands on another song.
        player.optJSONObject("queue")?.let { q ->
            val moved = q.getString("v").split(',').mapNotNull { it.toLongOrNull() }.map(::move)
            val queue = remapQueue(moved, player.optJSONObject("queue_index")?.optInt("v") ?: 0, player.optJSONObject("queue_pos")?.optLong("v") ?: 0L)
            edit.putString("queue", queue.ids.joinToString(",")).putInt("queue_index", queue.index).putLong("queue_pos", queue.positionMs)
        }
        coverDir(context).mkdirs()
        covers.forEach { (name, bytes) -> File(coverDir(context), name).writeBytes(bytes) }
        edit.commit()

        val lyrics = o.getJSONObject("lyrics")
        prefs(context, "lyrics").edit().clear().apply { lyrics.keys().forEach { put(this, it, lyrics.getJSONObject(it)) } }.commit()
        val lyricCount = runCatching { JSONObject(lyrics.getJSONObject("all").getString("v")).length() }.getOrDefault(0)
        val missing = oldKeys.size - ids.size
        return "Restored $playlists playlists and $lyricCount lyrics" + if (missing > 0) ". $missing songs aren't on this phone" else ""
    }

    /** Must match MainViewModel's cover folder. */
    private fun coverDir(context: Context) = File(context.filesDir, "covers")

    private fun prefs(context: Context, name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    /** Every saved value with its type, so restore writes back exactly what was there. */
    private fun toJson(p: SharedPreferences) = JSONObject().apply {
        p.all.forEach { (k, v) ->
            val e = when (v) {
                is Boolean -> JSONObject().put("t", "b").put("v", v)
                is Int -> JSONObject().put("t", "i").put("v", v)
                is Long -> JSONObject().put("t", "l").put("v", v)
                is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                is String -> JSONObject().put("t", "s").put("v", v)
                is Set<*> -> JSONObject().put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                else -> null
            }
            if (e != null) put(k, e)
        }
    }

    private fun put(edit: SharedPreferences.Editor, key: String, e: JSONObject) {
        when (e.getString("t")) {
            "b" -> edit.putBoolean(key, e.getBoolean("v"))
            "i" -> edit.putInt(key, e.getInt("v"))
            "l" -> edit.putLong(key, e.getLong("v"))
            "f" -> edit.putFloat(key, e.getDouble("v").toFloat())
            "s" -> edit.putString(key, e.getString("v"))
            "set" -> edit.putStringSet(key, e.getJSONArray("v").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() })
        }
    }
}

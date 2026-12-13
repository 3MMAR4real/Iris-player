package com.example.musicplayer

import android.content.ContentUris
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.mediarouter.media.MediaRouter
import kotlin.math.roundToInt
import androidx.media3.cast.MediaItemConverter
import androidx.media3.common.MediaItem
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.common.images.WebImage
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom

import java.util.concurrent.Executors

/**
 * Serves the phone's songs and covers to a Cast device on the same Wi-Fi, which can only play from a URL.
 * Every path starts with a random token, so other devices on the network can't browse the library.
 */
class LanServer(private val context: Context, private val artOf: (String) -> Uri?) {
    private val token = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
    private val socket = ServerSocket(0)
    private val pool = Executors.newCachedThreadPool()
    private val address = wifiAddress(context)
    val base = address?.let { "http://$it:${socket.localPort}/$token" }

    init {
        pool.execute {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                pool.execute { runCatching { client.use(::serve) }.onFailure { Log.d("LanServer", "request failed", it) } }
            }
        }
    }

    fun songUrl(mediaId: String) = "$base/song/$mediaId"
    fun artUrl(mediaId: String) = "$base/art/$mediaId"

    fun close() {
        runCatching { socket.close() }
        pool.shutdownNow()
    }

    private fun serve(client: Socket) {
        client.soTimeout = 30_000
        val input = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val parts = input.readLine()?.split(' ') ?: return
        val headers = generateSequence { input.readLine()?.takeIf { it.isNotEmpty() } }.toList()
        val out = client.getOutputStream().buffered()
        val method = parts.getOrNull(0)
        val match = Regex("/$token/(song|art)/(\\d+)").matchEntire(parts.getOrNull(1).orEmpty())
        if ((method != "GET" && method != "HEAD") || match == null) return out.status("404 Not Found")
        val (kind, id) = match.destructured
        val resolver = context.contentResolver
        val uri = if (kind == "song") ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toLong()) else artOf(id)
            ?: return out.status("404 Not Found")
        val file = runCatching { resolver.openAssetFileDescriptor(uri, "r") }.getOrNull() ?: return out.status("404 Not Found")
        file.use {
            val length = file.length.takeIf { it >= 0 } ?: file.parcelFileDescriptor.statSize
            val rangeHeader = headers.firstOrNull { it.startsWith("range:", ignoreCase = true) }?.substringAfter(':')?.trim()
            val range = byteRange(rangeHeader, length) ?: return out.status("416 Range Not Satisfiable", "Content-Range: bytes */$length")
            val type = resolver.getType(uri) ?: if (kind == "song") "audio/mpeg" else "image/jpeg"
            out.status(
                if (rangeHeader != null) "206 Partial Content" else "200 OK",
                "Content-Type: $type",
                "Content-Length: ${range.last - range.first + 1}",
                "Accept-Ranges: bytes",
                if (rangeHeader != null) "Content-Range: bytes ${range.first}-${range.last}/$length" else null,
                "Access-Control-Allow-Origin: *",
            )
            if (method == "GET") file.createInputStream().use { it.copyRange(range.first, range.last - range.first + 1, out) }
            out.flush()
        }
    }

    private fun OutputStream.status(status: String, vararg headers: String?) {
        val head = (listOf("HTTP/1.1 $status") + headers.filterNotNull() + "Connection: close").joinToString("\r\n", postfix = "\r\n\r\n")
        write(head.toByteArray(Charsets.ISO_8859_1))
        flush()
    }

    private fun InputStream.copyRange(start: Long, count: Long, out: OutputStream) {
        var skip = start
        while (skip > 0) skip -= skip(skip).takeIf { it > 0 } ?: if (read() >= 0) 1 else return
        val buffer = ByteArray(64 * 1024)
        var left = count
        while (left > 0) {
            val n = read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            if (n < 0) break
            out.write(buffer, 0, n)
            left -= n
        }
    }

    private fun wifiAddress(context: Context): String? {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.getLinkProperties(cm.activeNetwork)?.linkAddresses?.map { it.address }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
    }
}

/**
 * What the Cast device gets for each song: the LAN server's URLs and plain text metadata. The app's side keeps
 * its own items (content:// song and cover), so the notification and the app's covers work unchanged.
 */
class CastConverter(
    private val context: Context,
    private val server: () -> LanServer?,
    private val originals: MutableMap<String, MediaItem>,
) : MediaItemConverter {
    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val id = mediaItem.mediaId
        originals[id] = mediaItem
        val m = mediaItem.mediaMetadata
        val meta = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
            putString(MediaMetadata.KEY_TITLE, m.title?.toString().orEmpty())
            putString(MediaMetadata.KEY_ARTIST, m.artist?.toString().orEmpty())
            putString(MediaMetadata.KEY_ALBUM_TITLE, m.albumTitle?.toString().orEmpty())
        }
        val srv = server()
        if (srv != null && m.artworkUri != null) meta.addImage(WebImage(Uri.parse(srv.artUrl(id))))
        val info = MediaInfo.Builder(srv?.songUrl(id) ?: id)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(id.toLongOrNull()?.let { context.contentResolver.getType(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it)) } ?: "audio/mpeg")
            .setMetadata(meta)
            .setCustomData(JSONObject().put("id", id))
            .build()
        return MediaQueueItem.Builder(info).build()
    }

    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem {
        val info = mediaQueueItem.media
        val id = info?.customData?.optString("id").orEmpty()
        return originals[id] ?: MediaItem.Builder().setMediaId(id).setMediaMetadata(
            androidx.media3.common.MediaMetadata.Builder()
                .setTitle(info?.metadata?.getString(MediaMetadata.KEY_TITLE))
                .setArtist(info?.metadata?.getString(MediaMetadata.KEY_ARTIST))
                .build(),
        ).build()
    }
}

/**
 * Pick a speaker or TV to play on, or while casting, its volume and "Stop casting". It lists the same devices as
 * Google's picker (the Cast framework starts the session when a device is selected), on the app's glass.
 */
@Composable
fun CastDialog(onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val router = remember { MediaRouter.getInstance(context) }
    val selector = remember { runCatching { com.google.android.gms.cast.framework.CastContext.getSharedInstance(context).mergedSelector }.getOrNull() }
    var routes by remember { mutableStateOf(emptyList<MediaRouter.RouteInfo>()) }
    var selected by remember { mutableStateOf(router.selectedRoute) }
    DisposableEffect(selector) {
        if (selector == null) return@DisposableEffect onDispose {}
        fun update() {
            routes = router.routes.filter { !it.isDefaultOrBluetooth && it.isEnabled && it.matchesSelector(selector) }
            selected = router.selectedRoute
        }
        val callback = object : MediaRouter.Callback() {
            override fun onRouteAdded(r: MediaRouter, route: MediaRouter.RouteInfo) = update()
            override fun onRouteRemoved(r: MediaRouter, route: MediaRouter.RouteInfo) = update()
            override fun onRouteChanged(r: MediaRouter, route: MediaRouter.RouteInfo) = update()
            override fun onRouteSelected(r: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = update()
            override fun onRouteUnselected(r: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = update()
        }
        update()
        // Active scanning only while the dialog is open: it finds devices quickly but costs battery.
        router.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        onDispose { router.removeCallback(callback) }
    }
    val current = selected.takeUnless { it.isDefaultOrBluetooth }
    GlassDialog(
        current?.name ?: "Play on a speaker or TV", onDismiss,
        buttons = {
            if (current != null) GlassButton("Stop casting", Icons.Default.CastConnected, { router.unselect(MediaRouter.UNSELECT_REASON_STOPPED); onDismiss() }, small = true)
            GradientButton("Done", Icons.Default.Check, onDismiss, small = true)
        },
    ) {
        when {
            current != null -> {
                var volume by remember(current) { mutableFloatStateOf(current.volume.toFloat()) }
                Text("Volume", style = MaterialTheme.typography.titleSmall)
                Slider(volume, { volume = it; current.requestSetVolume(it.roundToInt()) }, valueRange = 0f..current.volumeMax.coerceAtLeast(1).toFloat())
            }
            selector == null -> Text("Casting needs Google Play services.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            routes.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("Looking for speakers and TVs on your Wi-Fi…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> routes.forEach { route ->
                GlassChoice(route.name, { route.select(); onDismiss() }, Modifier.fillMaxWidth()) {
                    Icon(if (route.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_TV) Icons.Default.Tv else Icons.Default.Speaker, null, Modifier.size(22.dp))
                }
            }
        }
    }
}

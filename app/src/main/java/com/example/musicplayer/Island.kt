package com.example.musicplayer

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.media3.common.Player
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class IslandMode { Compact, Peek, Expanded }

/**
 * A Dynamic Island–style pill around the front camera while music plays and the app is in the background.
 * It's a small window drawn over other apps ("Display over other apps" permission). The window is only as big
 * as the pill, so the rest of the screen stays usable: it grows before the pill expands and shrinks after the
 * pill has finished shrinking.
 */
object Island {
    /** Set by MainActivity: the pill hides while the app itself is on screen. */
    var appVisible = false

    /** Set while Player's accessibility service runs: the island then draws above the status bar, around the camera. */
    var service by mutableStateOf<android.accessibilityservice.AccessibilityService?>(null)

    internal var mode by mutableStateOf(IslandMode.Compact)
        private set
    /** Bumped on every player change, so the pill re-reads the player. */
    internal var version by mutableIntStateOf(0)
        private set
    internal var leaving by mutableStateOf(false)
        private set
    /** True while another app is full screen (status bar hidden): the pill steps aside. */
    internal var barsHidden by mutableStateOf(false)
        private set
    /** Bumped by any touch on the expanded island, restarting its collapse timer. */
    internal var touched by mutableIntStateOf(0)
        private set
    /** The playing song's synced lyrics, for the line shown in the expanded island. */
    internal var lyricLines by mutableStateOf<List<LrcLine>>(emptyList())
        private set
    internal var compactHeight = 34.dp
        private set

    private const val PAUSED_KEEP_MS = 3 * 60_000L
    private const val PEEK_MS = 3_000L
    private lateinit var app: Context
    private val store by lazy { Store(app) }
    private val scope = MainScope()
    private var view: ComposeView? = null
    private var host: Context? = null // whose window manager the view was added with
    private var owner: OverlayOwner? = null
    private var windowMode = IslandMode.Compact
    private var windowY = 0
    private var lastPlayingAt = 0L
    private var lastSong: String? = null
    private var dismissedFor: String? = null
    private var pausedTimer: Job? = null
    private var peekTimer: Job? = null
    private var removal: Job? = null
    private var lyricsFor: String? = null
    private var lyricsJob: Job? = null
    // A field, because preferences only hold listeners weakly: lyrics downloaded or edited for the playing song
    // show up straight away. "all" is the lyrics store's key.
    private val lyricsChanged = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "all") {
            lyricsFor = null
            refresh(app)
        }
    }
    private var observingLyrics = false
    // The pill leaves while the screen is off: Always On Display keeps frames coming, so it would otherwise go on
    // drawing (and measuring the music) all through pocket listening.
    private val screenChanged = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh(context)
    }
    private var watchingScreen = false

    fun enabled(context: Context) = Store(context).island && (service != null || Settings.canDrawOverlays(context))

    /** Re-checks whether the pill should show; called on every player event and when the app comes and goes. */
    fun refresh(context: Context) {
        app = context.applicationContext
        version++
        val p = Audio.active
        val now = System.currentTimeMillis()
        val playing = p != null && (p.isPlaying || (p.playWhenReady && p.playbackState == Player.STATE_BUFFERING))
        if (playing) lastPlayingAt = now
        val song = p?.currentMediaItem?.mediaId
        val changed = song != lastSong
        lastSong = song
        if (changed) dismissedFor = null
        val portrait = app.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        if (!watchingScreen) {
            val screen = android.content.IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }
            androidx.core.content.ContextCompat.registerReceiver(app, screenChanged, screen, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
            watchingScreen = true
        }
        val screenOn = app.getSystemService(android.os.PowerManager::class.java).isInteractive
        val want = store.island && (service != null || Settings.canDrawOverlays(app)) && !appVisible && portrait && screenOn && song != null &&
            dismissedFor != song && (playing || now - lastPlayingAt < PAUSED_KEEP_MS)
        pausedTimer?.cancel()
        if (!want) return hide()
        loadLyrics(song ?: return, p ?: return)
        val wasShowing = view != null && !leaving
        show()
        if (!playing) pausedTimer = scope.launch { delay(PAUSED_KEEP_MS); refresh(app) }
        // A new song briefly widens the pill to show its name.
        if (changed && wasShowing && mode == IslandMode.Compact) peek()
    }

    // Parsing the lyrics library is heavy (and the garbage it leaves stalls drawing), so it happens once per song in
    // the background rather than each time the island opens.
    private fun loadLyrics(song: String, p: Player) {
        if (!observingLyrics) {
            store.observe(lyricsChanged)
            observingLyrics = true
        }
        if (song == lyricsFor) return
        lyricsFor = song
        lyricLines = emptyList()
        lyricsJob?.cancel()
        val key = songKey(p.mediaMetadata.title?.toString().orEmpty(), p.mediaMetadata.artist?.toString().orEmpty())
        lyricsJob = scope.launch { lyricLines = withContext(Dispatchers.IO) { store.lyrics()[key]?.let(::parseLrc).orEmpty() } }
    }

    /** Swiped away: stays hidden until the next song. */
    internal fun dismiss() {
        dismissedFor = lastSong
        hide()
    }

    internal fun setMode(m: IslandMode) {
        peekTimer?.cancel()
        if (area(m) > area(windowMode)) resize(m) // grow the window first, so nothing is clipped mid-animation
        mode = m
    }

    /** The pill finished animating: fit the window to it again. */
    internal fun settled() {
        if (windowMode != mode) resize(mode)
    }

    internal fun touch() { touched++ }

    internal fun openApp() {
        setMode(IslandMode.Compact)
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    private fun peek() {
        setMode(IslandMode.Peek)
        peekTimer = scope.launch {
            delay(PEEK_MS)
            if (mode == IslandMode.Peek) setMode(IslandMode.Compact)
        }
    }

    internal fun size(m: IslandMode, screenWidth: Dp): DpSize = when (m) {
        IslandMode.Compact -> DpSize(150.dp, compactHeight)
        IslandMode.Peek -> DpSize(minOf(screenWidth - 32.dp, 340.dp), 80.dp)
        IslandMode.Expanded -> DpSize(minOf(screenWidth - 16.dp, 420.dp), 216.dp)
    }

    private fun area(m: IslandMode) = size(m, screenWidth()).let { it.width.value * it.height.value }

    private fun screenWidth() = app.resources.configuration.screenWidthDp.dp

    // An accessibility overlay must be added through the service's own window manager.
    private val windowManager get() = (host ?: service ?: app).getSystemService(WindowManager::class.java)

    private fun params(m: IslandMode): WindowManager.LayoutParams {
        val density = app.resources.displayMetrics.density
        val s = size(m, screenWidth())
        return WindowManager.LayoutParams(
            (s.width.value * density).roundToInt(),
            (s.height.value * density).roundToInt(),
            if (host is android.accessibilityservice.AccessibilityService) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                if (barsHidden) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = windowY
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            title = "Island"
        }
    }

    private fun resize(m: IslandMode) {
        windowMode = m
        val v = view ?: return
        runCatching { windowManager.updateViewLayout(v, params(m)) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun show() {
        removal?.cancel()
        leaving = false
        val wanted = service ?: app
        if (view != null && host === wanted) return
        removeNow() // switching between the two kinds of window
        host = wanted
        placeAroundCamera()
        mode = IslandMode.Compact
        windowMode = IslandMode.Compact
        val o = OverlayOwner().also { it.start() }
        val v = ComposeView(wanted).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setContent { IslandContent() }
            // A tap anywhere else closes the expanded island.
            setOnTouchListener { _, e ->
                if (e.action == MotionEvent.ACTION_OUTSIDE && mode == IslandMode.Expanded) setMode(IslandMode.Compact)
                false
            }
            if (Build.VERSION.SDK_INT >= 30) setOnApplyWindowInsetsListener { view, insets ->
                val hidden = !insets.isVisible(WindowInsets.Type.statusBars())
                if (hidden != barsHidden) {
                    barsHidden = hidden
                    if (hidden) setMode(IslandMode.Compact)
                    runCatching { windowManager.updateViewLayout(view, params(windowMode)) }
                }
                insets
            }
        }
        if (runCatching { windowManager.addView(v, params(IslandMode.Compact)) }.isFailure) {
            host = null
            return o.stop()
        }
        view = v
        owner = o
    }

    private fun hide() {
        if (view == null || leaving) return
        leaving = true
        peekTimer?.cancel()
        removal = scope.launch {
            delay(260) // the pill's exit animation
            removeNow()
        }
    }

    private fun removeNow() {
        val v = view ?: return
        runCatching { windowManager.removeView(v) }
        owner?.stop()
        view = null
        owner = null
        host = null
        leaving = false
        barsHidden = false
    }

    /** Centres the pill on the front camera hole (or the middle of the status bar on phones without one). */
    private fun placeAroundCamera() {
        val res = app.resources
        val density = res.displayMetrics.density
        val statusBar = res.getIdentifier("status_bar_height", "dimen", "android").takeIf { it != 0 }?.let(res::getDimensionPixelSize)
            ?: (24 * density).roundToInt()
        @Suppress("DEPRECATION")
        val hole = if (Build.VERSION.SDK_INT >= 29) windowManager.defaultDisplay.cutout?.boundingRects?.firstOrNull { it.top <= 0 } else null
        // shortcut: assumes a centred camera (true for most hole-punch phones); a corner camera still gets a centred pill
        val centerY = hole?.exactCenterY() ?: (statusBar / 2f)
        val minHeight = (hole?.height() ?: 0) / density + 12
        compactHeight = maxOf(34f, minHeight).dp
        windowY = (centerY - compactHeight.value * density / 2).roundToInt().coerceAtLeast(0)
        // Without the accessibility service the status bar covers this spot and takes the taps, so sit just below it.
        if (host !is android.accessibilityservice.AccessibilityService) {
            compactHeight = 34.dp
            windowY = statusBar + (4 * density).roundToInt()
        }
    }
}

/** A window outside any activity still needs a lifecycle for Compose to run in. */
private class OverlayOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = saved.savedStateRegistry

    fun start() {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}

// The pill

@Composable
private fun IslandContent() {
    Island.version // re-read the player whenever it changes
    val p = Audio.active ?: return
    val item = p.currentMediaItem ?: return
    val meta = p.mediaMetadata
    val title = meta.title?.toString().orEmpty()
    val artist = meta.artist?.toString().orEmpty()
    val art = meta.artworkUri
    val playing = p.isPlaying || (p.playWhenReady && p.playbackState == Player.STATE_BUFFERING)
    val context = androidx.compose.ui.platform.LocalContext.current
    val theme = remember { Store(context).theme }
    val cover = rememberCoverColor(art)
    val accent by androidx.compose.animation.animateColorAsState(cover?.let { coverAccents(it, true).first } ?: Color(theme.accent), tween(600), label = "accent")
    MaterialTheme(
        colorScheme = darkColorScheme(primary = accent, secondary = accent, onPrimary = Color.Black),
        typography = remember(theme.font) { Typography().withFont(fontFamily(theme.font)) },
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Pill(p, item.mediaId, title, artist, art, playing, accent)
        }
    }
}

@Composable
private fun Pill(p: Player, songId: String, title: String, artist: String, art: android.net.Uri?, playing: Boolean, accent: Color) {
    val mode = Island.mode
    val screen = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    val transition = updateTransition(mode, label = "island")
    // Opening overshoots a touch, like the iPhone's island; closing settles without a bounce (a bounce there read as
    // a shake). Both stop within half a dp so the window can shrink back without waiting for an invisible tail.
    val open = spring(dampingRatio = 0.8f, stiffness = 420f, visibilityThreshold = 0.5.dp)
    val close = spring(dampingRatio = 1f, stiffness = 520f, visibilityThreshold = 0.5.dp)
    val width by transition.animateDp({ if (targetState > initialState) open else close }, label = "w") { Island.size(it, screen).width }
    val height by transition.animateDp({ if (targetState > initialState) open else close }, label = "h") { Island.size(it, screen).height }
    val corner by transition.animateDp({ if (targetState > initialState) open else close }, label = "r") {
        if (it == IslandMode.Expanded) 42.dp else Island.size(it, screen).height / 2
    }
    LaunchedEffect(transition) {
        snapshotFlow { transition.isRunning }.collect { running -> if (!running) Island.settled() }
    }

    // Pops in from a dot when it appears, and back into one when it goes.
    val entrance = remember { Animatable(0.3f) }
    LaunchedEffect(Island.leaving) {
        if (Island.leaving) entrance.animateTo(0.3f, tween(220)) else entrance.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 500f))
    }
    var pressed by remember { mutableStateOf(false) }
    val press by animateFloatAsState(if (pressed && mode != IslandMode.Expanded) 0.95f else 1f, spring(dampingRatio = 0.75f, stiffness = 600f), label = "press")
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // Song position: often while expanded, once a second for the ring around the small cover.
    var position by remember { mutableLongStateOf(p.currentPosition) }
    LaunchedEffect(songId, mode, playing) {
        while (true) {
            withFrameNanos { } // pauses with the screen off
            position = (Audio.active ?: p).currentPosition // the active player: a Cast handoff swaps it mid-song
            delay(if (mode == IslandMode.Expanded) 250 else 1000)
        }
    }
    val duration = p.duration.takeIf { it > 0 } ?: 0L
    val progress = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

    // Left alone, the expanded island folds back after a few seconds.
    LaunchedEffect(mode, Island.touched) {
        if (mode == IslandMode.Expanded) {
            delay(7_000)
            Island.setMode(IslandMode.Compact)
        }
    }

    val visible = if (Island.barsHidden) 0f else entrance.value.let { ((it - 0.3f) / 0.7f).coerceIn(0f, 1f) }
    Box(
        Modifier
            .graphicsLayer {
                scaleX = entrance.value * press
                scaleY = entrance.value * press
                alpha = visible
                translationX = drag.value
            }
            .size(width, height)
            .clip(RoundedCornerShape(corner))
            .background(Color.Black)
            .semantics { contentDescription = "Now playing: $title by $artist" }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        Island.touch()
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { if (Island.mode != IslandMode.Expanded) Island.setMode(IslandMode.Expanded) },
                    onLongPress = { Island.openApp() },
                )
            }
            .pointerInput(Unit) {
                // Swipe the pill: left for the next song, right for the previous one, up to put it away.
                var dx = 0f
                var dy = 0f
                val swipe = with(density) { 56.dp.toPx() }
                detectDragGestures(
                    onDragStart = { dx = 0f; dy = 0f },
                    onDragEnd = {
                        when {
                            dy < -swipe && abs(dy) > abs(dx) -> if (Island.mode == IslandMode.Expanded) Island.setMode(IslandMode.Compact) else Island.dismiss()
                            dx < -swipe -> Audio.active?.seekToNext() // looked up now: a crossfade or Cast swaps the player
                            dx > swipe -> Audio.active?.seekToPrevious()
                        }
                        scope.launch { drag.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 500f)) }
                    },
                    onDragCancel = { scope.launch { drag.animateTo(0f) } },
                ) { change, amount ->
                    change.consume()
                    dx += amount.x
                    dy += amount.y
                    Island.touch()
                    // The pill follows the finger a little, with resistance, so the swipe feels physical.
                    if (abs(dx) > abs(dy)) scope.launch { drag.snapTo(dx * 0.25f) }
                }
            },
    ) {
        transition.AnimatedContent(
            transitionSpec = {
                (fadeIn(tween(220, delayMillis = 110)) + scaleIn(tween(320, delayMillis = 80), initialScale = 0.9f)) togetherWith fadeOut(tween(90))
            },
            contentAlignment = Alignment.TopCenter,
        ) { m ->
            when (m) {
                IslandMode.Compact -> CompactContent(art, playing, progress, accent)
                IslandMode.Peek -> PeekContent(title, artist, art, playing, accent)
                IslandMode.Expanded -> ExpandedContent(p, songId, title, artist, art, playing, position, duration, accent) { position = it }
            }
        }
    }
}

/** Cover with a progress ring on the left of the camera, music bars on the right. */
@Composable
private fun CompactContent(art: android.net.Uri?, playing: Boolean, progress: Float, accent: Color) {
    Row(
        Modifier.fillMaxWidth().height(Island.compactHeight).padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverRing(art, progress, accent, Island.compactHeight - 8.dp)
        if (playing && !Island.barsHidden) Bars(accent, Modifier.padding(end = 6.dp).size(20.dp, 14.dp))
        else Icon(Icons.Default.Pause, "Paused", Modifier.padding(end = 2.dp).size(18.dp), tint = accent)
    }
}

/** Shown for a moment when the song changes. Text sits below the camera hole. */
@Composable
private fun PeekContent(title: String, artist: String, art: android.net.Uri?, playing: Boolean, accent: Color) {
    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Art(art, Modifier.size(50.dp), 14.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 22.dp)) {
            Text(title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(artist, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        if (playing && !Island.barsHidden) Bars(accent, Modifier.padding(start = 10.dp).size(22.dp, 16.dp))
    }
}

@Composable
private fun ExpandedContent(
    p: Player, songId: String, title: String, artist: String, art: android.net.Uri?, playing: Boolean,
    position: Long, duration: Long, accent: Color, onSeek: (Long) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val id = songId.toLongOrNull()
    var favorite by remember(songId) { mutableStateOf(Audio.isFavorite(id)) }
    // The current line of synced lyrics, karaoke style, when the song has them.
    val lines = Island.lyricLines
    val line = lines.getOrNull(currentLrcLine(lines, position))?.text?.takeIf { it.isNotBlank() }
    val status = when {
        Audio.casting -> "Casting"
        Audio.sleepAt != null -> "Sleep ${formatTime(((Audio.sleepAt ?: 0) - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0))}"
        Audio.sleepAtEndOfSong -> "Sleep after this song"
        else -> null
    }

    Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Art(art, Modifier.size(58.dp), 16.dp)
            // Pushed down so the text clears the camera hole.
            Column(Modifier.weight(1f).padding(start = 12.dp, top = 18.dp)) {
                Text(title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                Text(
                    listOfNotNull(artist, status).joinToString("  ·  "), color = Color.White.copy(alpha = 0.6f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                )
            }
            if (playing && !Island.barsHidden) Bars(accent, Modifier.padding(top = 4.dp).size(22.dp, 16.dp))
        }
        AnimatedContent(line, Modifier.fillMaxWidth().height(24.dp).padding(top = 6.dp), label = "lyric",
            transitionSpec = { (fadeIn(tween(250)) + androidx.compose.animation.slideInVertically { it / 2 }) togetherWith fadeOut(tween(150)) },
        ) { l ->
            Text(l ?: "", color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium, textDirection = androidx.compose.ui.text.style.TextDirection.Content))
        }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(formatTime(position), color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
            Scrubber(position, duration, accent, Modifier.weight(1f).padding(horizontal = 10.dp)) {
                p.seekTo(it)
                onSeek(it)
                Island.touch()
            }
            Text("-" + formatTime((duration - position).coerceAtLeast(0)), color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IslandButton(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (favorite) "Remove from favorites" else "Add to favorites", if (favorite) accent else Color.White) {
                Audio.toggleCurrentFavorite()
                favorite = !favorite
            }
            IslandButton(Icons.Default.SkipPrevious, "Previous", size = 30.dp) { p.seekToPrevious() }
            PlayButton(playing, accent) {
                if (p.isPlaying) p.pause() else {
                    if (p.playbackState == Player.STATE_IDLE) p.prepare()
                    p.play()
                }
            }
            IslandButton(Icons.Default.SkipNext, "Next", size = 30.dp) { p.seekToNext() }
            IslandButton(Icons.AutoMirrored.Filled.OpenInNew, "Open the app") { Island.openApp() }
        }
    }
}

@Composable
private fun IslandButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, tint: Color = Color.White, size: Dp = 24.dp, onClick: () -> Unit) {
    var down by remember { mutableStateOf(false) }
    // Keyed on Unit with the latest click read at tap time: keying on the lambda restarted the gesture on every
    // recomposition (the position ticks 4 times a second), dropping taps.
    val click by rememberUpdatedState(onClick)
    val scale by animateFloatAsState(if (down) 0.8f else 1f, spring(dampingRatio = 0.5f, stiffness = 700f), label = "btn")
    Box(
        Modifier.size(46.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(onPress = { down = true; Island.touch(); tryAwaitRelease(); down = false }, onTap = { click() })
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(size), tint = tint)
    }
}

@Composable
private fun PlayButton(playing: Boolean, accent: Color, onClick: () -> Unit) {
    var down by remember { mutableStateOf(false) }
    // Keyed on Unit with the latest click read at tap time: keying on the lambda restarted the gesture on every
    // recomposition (the position ticks 4 times a second), dropping taps.
    val click by rememberUpdatedState(onClick)
    val scale by animateFloatAsState(if (down) 0.86f else 1f, spring(dampingRatio = 0.5f, stiffness = 700f), label = "play")
    Box(
        Modifier.size(52.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape).background(Color.White)
            .pointerInput(Unit) {
                detectTapGestures(onPress = { down = true; Island.touch(); tryAwaitRelease(); down = false }, onTap = { click() })
            }
            .semantics { contentDescription = if (playing) "Pause" else "Play" },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(playing, label = "playIcon", transitionSpec = { scaleIn(initialScale = 0.6f) + fadeIn() togetherWith fadeOut(tween(80)) }) { on ->
            Icon(if (on) Icons.Default.Pause else Icons.Default.PlayArrow, null, Modifier.size(30.dp), tint = Color.Black)
        }
    }
}

/** Thin seek bar: drag or tap to jump; it thickens under the finger. */
@Composable
private fun Scrubber(position: Long, duration: Long, accent: Color, modifier: Modifier, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val fraction = dragging ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val thickness by animateFloatAsState(if (dragging != null) 8f else 4f, label = "thick")
    Canvas(
        modifier.height(24.dp)
            .pointerInput(duration) {
                detectTapGestures { if (duration > 0) seek((it.x / size.width * duration).toLong().coerceIn(0, duration)) }
            }
            .pointerInput(duration) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        dragging?.let { f -> if (duration > 0) seek((f * duration).toLong()) }
                        dragging = null
                    },
                    onDragCancel = { dragging = null },
                ) { change, _ ->
                    change.consume()
                    dragging = (change.position.x / size.width).coerceIn(0f, 1f)
                    Island.touch()
                }
            },
    ) {
        val h = thickness.dp.toPx()
        val top = (size.height - h) / 2
        drawRoundRect(Color.White.copy(alpha = 0.2f), Offset(0f, top), Size(size.width, h), CornerRadius(h / 2))
        drawRoundRect(accent, Offset(0f, top), Size(size.width * fraction, h), CornerRadius(h / 2))
    }
}

/** The cover inside a ring that fills as the song goes on. */
@Composable
private fun CoverRing(art: android.net.Uri?, progress: Float, accent: Color, size: Dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 2.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(Color.White.copy(alpha = 0.18f), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            drawArc(accent, -90f, 360f * progress, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Art(art, Modifier.padding(4.dp).fillMaxSize(), size)
    }
}

/**
 * Four bars in the cover's color that follow the song: bass on the left, treble on the right. While casting no audio
 * reaches the phone, so they fall back to a gentle made-up bounce.
 */
@Composable
private fun Bars(accent: Color, modifier: Modifier) {
    val clock = rememberMusicClock(true)
    val speeds = floatArrayOf(1.9f, 2.7f, 1.6f, 2.3f) // the fallback's bounces per second, uneven so they don't move in step
    val shown = remember { FloatArray(4) }
    Canvas(modifier) {
        val t = clock.value // redraws with each tick
        val heard = Audio.audioLevels()
        val gap = size.width / 11
        val w = (size.width - gap * 3) / 4
        for (i in 0 until 4) {
            val target = heard?.get(i) ?: (0.5f + 0.5f * kotlin.math.sin(t * speeds[i] * 2 * Math.PI.toFloat() + i * 1.3f))
            // Jump up with a beat, sink back gently, like a level meter.
            shown[i] = if (target > shown[i]) target else shown[i] * 0.75f + target * 0.25f
            val h = size.height * (0.18f + 0.82f * shown[i])
            drawRoundRect(accent, Offset(i * (w + gap), (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/**
 * Seconds of playing time for the decorative motion, ticking about 30 times a second: smooth enough for the bars,
 * at a quarter of the drawing (and battery) of following a 120 Hz screen.
 * Only drawing reads it, so it never recomposes anything.
 */
@Composable
private fun rememberMusicClock(running: Boolean): State<Float> = produceState(0f, running) {
    val start = System.nanoTime() - (value * 1e9f).toLong()
    while (running) {
        // Waiting for a frame stops the clock while nothing is drawn (screen off, island hidden); a plain delay
        // loop kept waking the phone 30 times a second for as long as music played.
        withFrameNanos { }
        value = (System.nanoTime() - start) / 1e9f
        delay(33)
    }
}

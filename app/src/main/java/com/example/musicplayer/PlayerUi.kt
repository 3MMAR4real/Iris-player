package com.example.musicplayer

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun PlayerScreen(vm: MainViewModel, push: (Route) -> Unit, back: () -> Unit) {
    val s = vm.current
    if (s == null) {
        LaunchedEffect(Unit) { back() }
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var editLyrics by remember { mutableStateOf(false) }
    var editDetails by remember { mutableStateOf(false) }
    var addTo by remember { mutableStateOf(false) }
    var sleepDialog by remember { mutableStateOf(false) }
    var speedDialog by remember { mutableStateOf(false) }
    var castDialog by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val tint = rememberArtColor(s.artUri)
    val artScale by animateFloatAsState(if (vm.isPlaying) 1f else 0.84f, spring(dampingRatio = 0.55f, stiffness = 300f), label = "artScale")
    val sleeping = Audio.sleepAt != null || Audio.sleepAtEndOfSong

    GlassScreen(
        modifier = Modifier.swipeDownToClose(back),
        backdrop = { Backdrop(vm, s.artUri) },
        topBar = {
            Row(
                Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(Icons.Default.KeyboardArrowDown, "Close player", back)
                Spacer(Modifier.weight(1f)) // the four buttons leave no room for a "Now playing" label
                if (Audio.castAvailable) GlassIconButton(
                    if (Audio.casting) Icons.Default.CastConnected else Icons.Default.Cast,
                    if (Audio.casting) "Casting, tap for options" else "Cast to a speaker or TV",
                    { castDialog = true },
                    tint = if (Audio.casting) colors.primary else Color.Unspecified,
                )
                GlassIconButton(
                    Icons.Default.Bedtime, if (sleeping) "Sleep timer on" else "Sleep timer", { sleepDialog = true },
                    tint = if (sleeping) colors.primary else Color.Unspecified,
                )
                GlassIconButton(Icons.AutoMirrored.Filled.QueueMusic, "Up next", { push(Route.Queue) })
                Box {
                    GlassIconButton(Icons.Default.MoreVert, "More options", { menu = true })
                    GlassMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Add to playlist") }, { menu = false; addTo = true }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) })
                        DropdownMenuItem({ Text("Edit lyrics") }, { menu = false; editLyrics = true }, leadingIcon = { Icon(Icons.Default.Lyrics, null) })
                        DropdownMenuItem({ Text("Edit details") }, { menu = false; editDetails = true }, leadingIcon = { Icon(Icons.Default.Edit, null) })
                        DropdownMenuItem({ Text("Playback speed") }, { menu = false; speedDialog = true }, leadingIcon = { Icon(Icons.Default.Speed, null) })
                        // These two leave the menu open, so you can tap again to go further.
                        DropdownMenuItem({ Text("Back 10 seconds") }, { vm.seekBy(-10_000) }, leadingIcon = { Icon(Icons.Default.Replay10, null) })
                        DropdownMenuItem({ Text("Forward 10 seconds") }, { vm.seekBy(10_000) }, leadingIcon = { Icon(Icons.Default.Forward10, null) })
                        DropdownMenuItem({ Text("Share now playing") }, {
                            menu = false
                            scope.launch { runCatching { context.startActivity(vm.nowPlayingCard(s)) } }
                        }, leadingIcon = { Icon(Icons.Default.Share, null) })
                    }
                }
            }
        },
        bottomBar = { Controls(vm, s, showLyrics) { showLyrics = !showLyrics } },
    ) { pad ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(pad).padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
            // A square cover that fits both ways; the carousel itself spans the full width so neighbouring covers
            // slide in from the screen edge instead of being cut off at the margins.
            val margin = 28.dp
            val side = minOf(maxWidth - margin * 2, maxHeight)
            val sidePadding = (maxWidth - side) / 2
            Crossfade(showLyrics, label = "lyrics") { lyrics ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (lyrics) {
                        Box(Modifier.padding(horizontal = margin)) { LyricsView(vm, s, { push(Route.Lyrics) }) { showLyrics = false } }
                    } else {
                        // Swipe the covers sideways to change song; tap one for lyrics.
                        SongCarousel(
                            vm, Modifier.fillMaxWidth().height(side),
                            contentPadding = PaddingValues(horizontal = sidePadding),
                        ) { song ->
                            Art(
                                song.artUri,
                                Modifier.fillMaxSize()
                                    // Only the playing cover shrinks while paused; its neighbours wait at full size.
                                    .graphicsLayer { if (song.id == s.id) { scaleX = artScale; scaleY = artScale } }
                                    .shadow(48.dp, RoundedCornerShape(32.dp), ambientColor = tint, spotColor = tint)
                                    .clip(RoundedCornerShape(32.dp))
                                    .clickable(onClickLabel = "Show lyrics") { showLyrics = true },
                                32.dp,
                            )
                        }
                    }
                }
            }
        }
    }
    if (editLyrics) LyricsDialog(vm, s) { editLyrics = false }
    if (editDetails) EditSongDialog(vm, s) { editDetails = false }
    if (addTo) AddToPlaylistDialog(vm, listOf(s.id)) { addTo = false }
    if (sleepDialog) SleepTimerDialog { sleepDialog = false }
    if (speedDialog) SpeedDialog(vm) { speedDialog = false }
    if (castDialog) CastDialog { castDialog = false }
}
/** Tap a line to jump there; tap beside the lines (or the lyrics button) to go back to the artwork. */
/** Tap anywhere off a line to go back to the artwork. */
@Composable
private fun LyricsView(vm: MainViewModel, s: Song, onExpand: () -> Unit, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().frost(RoundedCornerShape(30.dp)).clickable(onClickLabel = "Show artwork", onClick = onClose)) {
        LyricLines(vm, s, big = false, onTap = onClose)
        IconButton(onExpand, Modifier.align(Alignment.TopEnd).padding(4.dp)) { Icon(Icons.Default.Fullscreen, "Full-screen lyrics") }
    }
}

/** Lyrics over the whole screen, karaoke style, with the cover blurred behind. */
@Composable
fun LyricsScreen(vm: MainViewModel, back: () -> Unit) {
    val s = vm.current
    if (s == null) {
        LaunchedEffect(Unit) { back() }
        return
    }
    GlassScreen(
        modifier = Modifier.swipeDownToClose(back),
        backdrop = { Backdrop(vm, s.artUri) },
        topBar = {
            Row(
                Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(Icons.Default.KeyboardArrowDown, "Close lyrics", back)
                Column(Modifier.weight(1f)) {
                    Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text(s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                GlassIconButton(if (vm.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (vm.isPlaying) "Pause" else "Play", vm::togglePlay)
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) { LyricLines(vm, s, big = true) }
    }
}

/**
 * Synced lyrics highlight the current line and keep it in view; tap a line to jump there. [onTap] is for plain lyrics.
 * Long-press any line to share it as a picture.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LyricLines(vm: MainViewModel, s: Song, big: Boolean, onTap: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val raw = vm.lyrics[s.key]
    val synced = remember(raw) { raw?.let(::parseLrc).orEmpty() }
    val lines = remember(raw, synced) { synced.ifEmpty { raw?.let(::cleanLyrics)?.lines()?.map { LrcLine(-1, it) }.orEmpty() } }
    if (lines.isEmpty()) {
        Text(
            "No lyrics yet.\nThey download automatically when you're online, or add them with ⋮ → Edit lyrics.",
            Modifier.fillMaxSize().wrapContentHeight().padding(24.dp),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        return
    }
    var position by remember { mutableLongStateOf(vm.position) }
    if (synced.isNotEmpty()) LaunchedEffect(lines) {
        while (true) {
            withFrameNanos { } // pauses while the app isn't on screen
            position = vm.position
            delay(200)
        }
    }
    val current = if (synced.isEmpty()) -1 else currentLrcLine(lines, position)
    val state = rememberLazyListState()
    LaunchedEffect(current) {
        if (current >= 0) state.animateScrollToItem(current, -state.layoutInfo.viewportSize.height / 3)
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(horizontal = if (big) 28.dp else 20.dp, vertical = if (big) 200.dp else 120.dp),
        verticalArrangement = Arrangement.spacedBy(if (big) 14.dp else 10.dp),
    ) {
        itemsIndexed(lines) { i, line ->
            if (synced.isEmpty() && line.text.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                return@itemsIndexed
            }
            val active = i == current
            val color by animateColorAsState(
                if (active || synced.isEmpty()) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.45f), label = "line",
            )
            Text(
                line.text.ifEmpty { "♪" },
                // In the player each line only takes taps on its own text, so the space beside it still flips back to the cover.
                (if (big) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().wrapContentWidth()).clip(RoundedCornerShape(12.dp))
                    .combinedClickable(
                        onClickLabel = when { synced.isNotEmpty() -> "Play from this line"; onTap != null -> "Show the cover"; else -> null },
                        onLongClickLabel = "Share this line",
                        onLongClick = {
                            if (line.text.isNotBlank()) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch { runCatching { context.startActivity(vm.lyricCard(s, line.text)) } }
                            }
                        },
                        onClick = { if (synced.isNotEmpty()) vm.seekTo(line.timeMs) else onTap?.invoke() },
                    )
                    .padding(horizontal = if (big) 0.dp else 10.dp, vertical = 6.dp),
                style = when {
                    big && active -> type.headlineLarge
                    big -> type.headlineSmall
                    active -> type.headlineSmall
                    else -> type.titleLarge
                }.copy(textDirection = TextDirection.Content), // Arabic lines start on the right
                color = color,
                textAlign = if (big) TextAlign.Start else TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SleepTimerDialog(onDismiss: () -> Unit) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    val at = Audio.sleepAt
    val on = at != null || Audio.sleepAtEndOfSong
    GlassDialog(
        "Sleep timer", onDismiss,
        buttons = {
            if (on) GlassButton("Turn off", Icons.Default.Close, { Audio.cancelSleepTimer(); onDismiss() }, small = true)
            GradientButton("Done", Icons.Default.Check, onDismiss, small = true)
        },
    ) {
        Column {
            Text(
                when {
                    at != null -> "Pausing in ${formatTime((at - now).coerceAtLeast(0))}"
                    Audio.sleepAtEndOfSong -> "Pausing after this song"
                    else -> "Off"
                },
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium,
            )
            Text(
                "Music fades out gently before it stops. Keeps running with the app closed.",
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // The lengths as tiles, three to a row; "end of this song" gets a whole row so its label fits.
        listOf(15, 30, 45, 60, 90).chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { m -> GlassChoice("$m min", { Audio.startSleepTimer(m); onDismiss() }, Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        GlassChoice("End of this song", { Audio.sleepAfterThisSong(); onDismiss() }, Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Bedtime, null, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SpeedDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    var speed by remember { mutableFloatStateOf(vm.speed) }
    var pitch by remember { mutableFloatStateOf(vm.pitch) }
    fun apply() = vm.setSpeedAndPitch(speed, pitch)
    GlassDialog(
        "Playback speed", onDismiss,
        buttons = {
            GlassButton("Reset", Icons.Default.Refresh, { speed = 1f; pitch = 1f; apply() }, small = true)
            GradientButton("Done", Icons.Default.Check, onDismiss, small = true)
        },
    ) {
        Column {
            Text("Speed  %.2f×".format(speed), style = MaterialTheme.typography.titleSmall)
            // Snapped to 0.05 steps so the common speeds are easy to hit.
            Slider(speed, { speed = (it * 20).roundToInt() / 20f; apply() }, valueRange = 0.5f..2f)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { v ->
                    FilterChip(speed == v, { speed = v; apply() }, { Text("${v}×".replace(".0×", "×")) }, shape = CircleShape)
                }
            }
            Text("Pitch  %.2f×".format(pitch), Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleSmall)
            Slider(pitch, { pitch = (it * 20).roundToInt() / 20f; apply() }, valueRange = 0.5f..2f)
        }
    }
}

private val QueueRowHeight = 70.dp
private val QueueGap = 6.dp

/** The current song, then what's coming: drag the handle to reorder, swipe left to remove, tap to jump. */
@Composable
fun QueueScreen(vm: MainViewModel, back: () -> Unit) {
    val queue = vm.queue
    val upNext = queue.drop(1)
    val upKeys = remember(upNext) { occurrenceKeys(upNext.map { it.song.id }) }
    val colors = MaterialTheme.colorScheme
    val step = with(LocalDensity.current) { (QueueRowHeight + QueueGap).toPx() }
    var dragging by remember { mutableStateOf<Int?>(null) } // position in upNext
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var menu by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    if (saving) NameDialog("Save queue as playlist", "", { saving = false }) { vm.saveQueueAsPlaylist(it) }
    GlassScreen(
        backdrop = { Backdrop(vm, vm.current?.artUri) },
        topBar = {
            Row(
                Modifier.fillMaxWidth()
                    .glass(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                    .statusBarsPadding()
                    .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text("Up next", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "${upNext.size} songs" + if (vm.shuffle) " • shuffled" else "",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    )
                }
                IconButton(vm::toggleShuffle) { ToggleIcon(vm.shuffle, Icons.Default.Shuffle, if (vm.shuffle) "Shuffle on" else "Shuffle off") }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Queue options") }
                    GlassMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Save as playlist") }, { menu = false; saving = true }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) })
                        // With shuffle on, the order is already random and reshuffles itself.
                        if (!vm.shuffle) DropdownMenuItem({ Text("Shuffle the rest") }, { menu = false; vm.shuffleRest() }, leadingIcon = { Icon(Icons.Default.Shuffle, null) })
                        DropdownMenuItem({ Text("Clear queue") }, { menu = false; vm.clearQueue() }, leadingIcon = { Icon(Icons.Default.ClearAll, null) })
                    }
                }
            }
        },
    ) { pad ->
        if (queue.isEmpty()) return@GlassScreen Empty("The queue is empty.\nPlay a song, or use a song's ⋮ → Add to queue.", Modifier.padding(pad))
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp, end = 12.dp,
                top = pad.calculateTopPadding() + 12.dp,
                bottom = pad.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(QueueGap),
        ) {
            item { Label("NOW PLAYING") }
            item { QueueRow(queue[0].song, playing = true, onClick = vm::togglePlay, handle = null) }
            if (upNext.isNotEmpty()) item {
                Label(if (vm.shuffle) "UP NEXT  ·  turn off shuffle to reorder" else "UP NEXT  ·  drag ≡ to reorder, swipe left to remove")
            }
            // Keys follow the song, not its position, so rows glide into place after a drop or removal.
            itemsIndexed(upNext, key = { i, _ -> upKeys[i] }) { pos, e ->
                val entry by rememberUpdatedState(e)
                val list by rememberUpdatedState(upNext)
                val isDragged = dragging == pos
                SwipeActions(
                    start = null,
                    end = SwipeAction("Remove from queue", Icons.Default.Delete, colors.error) { vm.removeFromQueue(entry.index) },
                    modifier = Modifier.animateItem().zIndex(if (isDragged) 1f else 0f).graphicsLayer {
                        translationY = if (isDragged) dragOffset else 0f
                        scaleX = if (isDragged) 1.03f else 1f
                        scaleY = scaleX
                    },
                ) {
                    QueueRow(
                        e.song, playing = false, onClick = { vm.playQueueItem(entry.index) },
                        handle = if (vm.shuffle) null else Modifier.pointerInput(pos) {
                            detectDragGestures(
                                onDragStart = { dragging = pos; dragOffset = 0f },
                                onDragEnd = {
                                    val target = (pos + (dragOffset / step).roundToInt()).coerceIn(list.indices)
                                    vm.moveInQueue(entry.index, list[target].index)
                                    dragging = null
                                    dragOffset = 0f
                                },
                                onDragCancel = { dragging = null; dragOffset = 0f },
                            ) { change, amount ->
                                change.consume()
                                dragOffset += amount.y
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, Modifier.padding(start = 8.dp, top = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun QueueRow(song: Song, playing: Boolean, onClick: () -> Unit, handle: Modifier?) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().height(QueueRowHeight)
            .frost(RoundedCornerShape(20.dp), highlight = if (playing) c.primary else null)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Art(song.artUri, Modifier.size(52.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, color = if (playing) c.primary else Color.Unspecified)
            Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        if (handle != null) Box(handle.size(48.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.DragHandle, "Drag to reorder", tint = c.onSurfaceVariant)
        }
    }
}

@Composable
private fun Controls(vm: MainViewModel, s: Song, lyrics: Boolean, onLyrics: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.navigationBarsPadding().fillMaxWidth().padding(horizontal = 28.dp).padding(top = 8.dp, bottom = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Title and artist slide in the direction the queue moved.
            AnimatedContent(
                s to vm.currentIndex,
                Modifier.weight(1f),
                transitionSpec = {
                    val dir = if (targetState.second >= initialState.second) 1 else -1
                    (slideInHorizontally { it / 2 * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it / 2 * dir } + fadeOut())
                },
                contentKey = { it.first.id },
                label = "title",
            ) { (song, _) ->
                Column {
                    Text(song.title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            LyricsButton(lyrics, onLyrics)
            HeartButton(vm.isFavorite(s)) { vm.toggleFavorite(s) }
        }
        SeekBar(vm, s)
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(vm::toggleShuffle) {
                ToggleIcon(vm.shuffle, Icons.Default.Shuffle, if (vm.shuffle) "Shuffle on" else "Shuffle off")
            }
            IconButton(vm::previous, Modifier.size(56.dp)) { Icon(Icons.Default.SkipPrevious, "Previous", Modifier.size(34.dp)) }
            // Solid circle in the text color: white on dark themes, dark on light ones.
            val press = rememberPress(0.88f)
            Box(
                Modifier.pressScale(press).size(68.dp).clip(CircleShape).background(colors.onBackground).pressClick(press, onClick = vm::togglePlay),
                contentAlignment = Alignment.Center,
            ) {
                MorphIcon(
                    if (vm.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (vm.isPlaying) "Pause" else "Play",
                    Modifier.size(36.dp),
                    tint = colors.background,
                )
            }
            IconButton(vm::next, Modifier.size(56.dp)) { Icon(Icons.Default.SkipNext, "Next", Modifier.size(34.dp)) }
            IconButton(vm::cycleRepeat) {
                ToggleIcon(
                    vm.repeatMode != Player.REPEAT_MODE_OFF,
                    if (vm.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    when (vm.repeatMode) { Player.REPEAT_MODE_ONE -> "Repeat this song"; Player.REPEAT_MODE_ALL -> "Repeat all"; else -> "Repeat off" },
                )
            }
        }
    }
}

/** Heart that pops when a song is added to favorites. */
@Composable
private fun HeartButton(favorite: Boolean, onToggle: () -> Unit) {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    IconButton({
        if (!favorite) scope.launch {
            scale.animateTo(1.35f, tween(120))
            scale.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 400f))
        }
        onToggle()
    }) {
        Icon(
            if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            if (favorite) "Remove from favorites" else "Add to favorites",
            Modifier.size(28.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
            tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Thin rounded seek bar; owns the 500 ms position ticks so they don't recompose the whole screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekBar(vm: MainViewModel, s: Song) {
    val colors = MaterialTheme.colorScheme
    var position by remember { mutableLongStateOf(0L) }
    var drag by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(s.id) {
        while (true) {
            withFrameNanos { } // pauses while the app isn't on screen
            position = vm.position
            delay(500)
        }
    }
    val duration = (vm.duration ?: s.durationMs).coerceAtLeast(1)
    val interaction = remember { MutableInteractionSource() }
    val active = interaction.collectIsDraggedAsState().value || interaction.collectIsPressedAsState().value
    val thumb by animateDpAsState(if (active) 16.dp else 10.dp, label = "thumb")
    val trackHeight by animateDpAsState(if (active) 6.dp else 4.dp, label = "track")
    Slider(
        value = drag ?: position.toFloat(),
        onValueChange = { drag = it },
        onValueChangeFinished = {
            drag?.let { vm.seekTo(it.toLong()) }
            drag = null
        },
        valueRange = 0f..duration.toFloat(),
        interactionSource = interaction,
        thumb = { Box(Modifier.size(thumb).shadow(4.dp, CircleShape).background(Color.White, CircleShape)) },
        track = { state ->
            val span = state.valueRange.endInclusive - state.valueRange.start
            val fraction = ((state.value - state.valueRange.start) / span).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(trackHeight).clip(CircleShape).background(colors.onBackground.copy(alpha = 0.18f))) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Brush.horizontalGradient(listOf(colors.primary, colors.secondary))))
            }
        },
        modifier = Modifier.padding(top = 16.dp).height(24.dp),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatTime(drag?.toLong() ?: position), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        Text(formatTime(duration), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

/** Switches the cover for the lyrics and back; lit while the lyrics show. */
@Composable
private fun LyricsButton(shown: Boolean, onToggle: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (shown) c.primary.copy(alpha = 0.22f) else Color.Transparent, label = "lyricsBg")
    IconButton(onToggle, Modifier.clip(CircleShape).background(bg)) {
        Icon(Icons.Default.Lyrics, if (shown) "Show the cover" else "Show lyrics", Modifier.size(26.dp), tint = if (shown) c.primary else c.onSurfaceVariant)
    }
}

/** Shuffle and repeat: on is the accent plus a dot, off is dimmed. Colour alone failed on grey covers (grey accent). */
@Composable
private fun ToggleIcon(on: Boolean, icon: ImageVector, description: String) {
    val colors = MaterialTheme.colorScheme
    Box(contentAlignment = Alignment.Center) {
        Icon(icon, description, Modifier.size(22.dp), tint = if (on) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.5f))
        if (on) Box(Modifier.offset(y = 16.dp).size(4.dp).clip(CircleShape).background(colors.primary))
    }
}

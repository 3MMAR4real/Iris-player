@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.musicplayer

import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

sealed interface Route {
    data object Player : Route
    data object Queue : Route
    data object Search : Route
    data object Theme : Route
    data object Equalizer : Route
    data object Settings : Route
    data object Stats : Route
    data object Hidden : Route
    data object Duplicates : Route
    data class Album(val id: Long, val name: String) : Route
    data class Artist(val name: String) : Route
    data class Smart(val kind: SmartKind) : Route
    data class PlaylistDetail(val id: Long) : Route
    data object Lyrics : Route
    data object Folders : Route
    data class Folder(val path: String) : Route
}

/** Each tab's scroll position, kept above Home so it survives a trip into an album and back. */
class TabScroll {
    val forYou = LazyListState()
    val songs = LazyListState()
    val albums = LazyGridState()
    val artists = LazyGridState()
    val playlists = LazyListState()
    val settings = ScrollState(0) // so coming back from a settings page lands where you were
}

@Composable
fun App(vm: MainViewModel) {
    val stack = remember { mutableStateListOf<Route>() }
    val push: (Route) -> Unit = { stack.add(it) }
    val back: () -> Unit = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    BackHandler(stack.isNotEmpty(), back)
    // Lives here, not in Home, so the selected tab and scroll positions survive a trip into an album and back.
    val pager = rememberPagerState { Tab.entries.size }
    val scroll = remember { TabScroll() }
    // Covers a swipe or skip could land on next, decoded ahead so the change shows a picture straight away.
    val context = LocalContext.current
    val upcoming = (listOfNotNull(vm.previousEntry) + vm.queue.drop(1).take(2)).map { it.song.artUri }
    LaunchedEffect(upcoming) { preloadCovers(context, upcoming) }
    LaunchedEffect(vm.openRoute) { vm.openRoute?.let { stack.add(it); vm.openRoute = null } }

    Box(Modifier.fillMaxSize()) {
    // Depth tells forward from back; the player rises from the bottom, other screens slide in from the side.
    AnimatedContent(
        stack.lastOrNull() to stack.size,
        transitionSpec = {
            val forward = targetState.second > initialState.second
            val moving = if (forward) targetState.first else initialState.first
            val curve = tween<IntOffset>(360, easing = FastOutSlowInEasing)
            when {
                (moving == Route.Player || moving == Route.Lyrics) && forward ->
                    (slideInVertically(curve) { it } + fadeIn(tween(200))) togetherWith (scaleOut(tween(360), targetScale = 0.94f) + fadeOut(tween(360)))
                moving == Route.Player || moving == Route.Lyrics ->
                    (scaleIn(tween(360), initialScale = 0.94f) + fadeIn(tween(360))) togetherWith (slideOutVertically(curve) { it } + fadeOut(tween(300, 60)))
                forward ->
                    (slideInHorizontally(curve) { it / 3 } + fadeIn(tween(300))) togetherWith (slideOutHorizontally(curve) { -it / 6 } + fadeOut(tween(250)))
                else ->
                    (slideInHorizontally(curve) { -it / 6 } + fadeIn(tween(300))) togetherWith (slideOutHorizontally(curve) { it / 3 } + fadeOut(tween(250)))
            }.apply { targetContentZIndex = targetState.second.toFloat() } // deeper screens draw on top
        },
        label = "screens",
    ) { (route, _) ->
        when (val r = route) {
            null -> Home(vm, pager, scroll, push)
            Route.Player -> PlayerScreen(vm, push, back)
            Route.Queue -> QueueScreen(vm, back)
            Route.Lyrics -> LyricsScreen(vm, back)
            Route.Search -> SearchScreen(vm, push, back)
            Route.Theme -> ThemeScreen(vm, back)
            Route.Equalizer -> EqualizerScreen(vm, back)
            Route.Settings -> SettingsMenu(vm, push, back, scroll.settings)
            Route.Stats -> StatsScreen(vm, back)
            Route.Hidden -> HiddenScreen(vm, back)
            Route.Duplicates -> DuplicatesScreen(vm, back)
            is Route.Album -> {
                val songs = remember(vm.songs, r) { albumOrder(vm.songs.filter { it.albumId == r.id }) }
                val year = songs.maxOfOrNull { it.year }?.takeIf { it > 0 }
                SongsScreen(vm, r.name, songs, push, back, subtitle = listOfNotNull(year?.toString(), summary(songs)).joinToString(" • ")) { s ->
                    if (s.track > 0) "${s.track % 1000}. ${s.artist}" else s.artist
                }
            }
            Route.Folders -> FoldersScreen(vm, push, back)
            is Route.Folder -> SongsScreen(
                vm, r.path.substringAfterLast('/').ifEmpty { r.path }, remember(vm.songs, r) { sortSongs(vm.songs.filter { it.folder == r.path }, SortOrder.Title) },
                push, back,
            )
            is Route.Artist -> SongsScreen(vm, r.name, remember(vm.songs, r) { sortSongs(songsByArtist(vm.songs)[r.name].orEmpty(), SortOrder.Artist) }, push, back)
            is Route.Smart -> SongsScreen(vm, r.kind.label, remember(vm.songs, r) { vm.smart(r.kind) }, push, back)
            is Route.PlaylistDetail -> PlaylistScreen(vm, r.id, push, back)
        }
    }
    UndoBar(vm, Modifier.align(Alignment.TopCenter))
    }
}

/** "Hidden: Song · Undo" at the top for a few seconds after a change that's easy to make by mistake. */
@Composable
private fun UndoBar(vm: MainViewModel, modifier: Modifier) {
    val u = vm.undo
    var last by remember { mutableStateOf(u) }
    SideEffect { if (u != null) last = u }
    LaunchedEffect(u) {
        if (u != null) {
            delay(6000)
            if (vm.undo === u) vm.dismissUndo()
        }
    }
    val c = MaterialTheme.colorScheme
    AnimatedVisibility(u != null, modifier, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
        val shown = u ?: last ?: return@AnimatedVisibility
        Row(
            Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
                .solidGlass(RoundedCornerShape(24.dp), tint = c.primary)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(shown.message, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            TextButton(vm::undoLast) { Text("Undo", fontWeight = FontWeight.Bold) }
        }
    }
}

/**
 * A handle on the right edge of long lists: drag it to jump, with the letter you're at beside it. Shows while the
 * list scrolls or the handle is held; only the handle takes touches, so the rows' ⋮ buttons stay reachable.
 */
@Composable
fun FastScroller(
    total: () -> Int,
    firstVisible: () -> Int,
    scrolling: () -> Boolean,
    scrollTo: suspend (Int) -> Unit,
    label: (Int) -> String?,
    modifier: Modifier = Modifier,
) {
    val count = total()
    if (count < 40) return
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    val moving = scrolling()
    LaunchedEffect(moving, dragging) {
        if (moving || dragging) shown = true else { delay(1500); shown = false }
    }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, label = "fastScroll")
    if (alpha == 0f) return
    val c = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxHeight().graphicsLayer { this.alpha = alpha }) {
        val thumb = 52.dp
        val track = with(LocalDensity.current) { (maxHeight - thumb).toPx() }.coerceAtLeast(1f)
        val restY = firstVisible().toFloat() / (count - 1) * track
        val rest by rememberUpdatedState(restY)
        var dragY by remember { mutableFloatStateOf(0f) }
        val y = if (dragging) dragY else restY
        val index = (y / track * (count - 1)).roundToInt().coerceIn(0, count - 1)
        Row(Modifier.align(Alignment.TopEnd).offset { IntOffset(0, y.roundToInt()) }, verticalAlignment = Alignment.CenterVertically) {
            if (dragging) label(index)?.let { text ->
                Box(Modifier.size(56.dp).clip(CircleShape).background(c.primary), contentAlignment = Alignment.Center) {
                    Text(text, color = c.onPrimary, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                }
                Spacer(Modifier.width(12.dp))
            }
            Box(
                Modifier.width(28.dp).height(thumb).pointerInput(count, track) {
                    detectVerticalDragGestures(
                        onDragStart = { dragY = rest; dragging = true },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, dy ->
                        change.consume()
                        dragY = (dragY + dy).coerceIn(0f, track)
                        val i = (dragY / track * (count - 1)).roundToInt()
                        scope.launch { scrollTo(i) }
                    }
                },
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(Modifier.padding(end = 4.dp).width(6.dp).fillMaxHeight().clip(CircleShape).background(c.primary))
            }
        }
    }
}

// Building blocks

private enum class Tab(val icon: ImageVector, val label: String? = null) {
    ForYou(Icons.Default.Home, "For you"),
    Songs(Icons.Default.MusicNote),
    Albums(Icons.Default.Album),
    Artists(Icons.Default.Person),
    Playlists(Icons.AutoMirrored.Filled.QueueMusic),
}

@Composable
fun Empty(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Cover art over a gradient placeholder. */
@Composable
fun Art(uri: Uri?, modifier: Modifier = Modifier, corner: Dp = 14.dp) {
    val c = MaterialTheme.colorScheme
    Box(
        // Opaque, so a drop shadow under the cover doesn't show through as a darker square.
        modifier.clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(c.primary.copy(alpha = 0.55f).compositeOver(c.background), c.secondary.copy(alpha = 0.55f).compositeOver(c.background)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.MusicNote, null, tint = Color.White.copy(alpha = 0.85f))
        if (uri != null) AsyncImage(uri, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }
}

/** The playlist's own [cover] if it has one; otherwise a 2x2 grid of distinct album covers, or one cover for small lists. */
@Composable
private fun Mosaic(songs: List<Song>, modifier: Modifier = Modifier, corner: Dp = 18.dp, cover: String? = null) {
    if (cover != null) return Art(Uri.parse(cover), modifier, corner)
    val covers = remember(songs) { songs.distinctBy { it.albumId }.take(4) }
    if (covers.size < 4) return Art(covers.firstOrNull()?.artUri, modifier, corner)
    Column(modifier.clip(RoundedCornerShape(corner))) {
        covers.chunked(2).forEach { row ->
            Row(Modifier.weight(1f)) { row.forEach { Art(it.artUri, Modifier.weight(1f).fillMaxHeight(), 0.dp) } }
        }
    }
}

private fun summary(songs: List<Song>): String {
    val minutes = songs.sumOf { it.durationMs } / 60_000
    val time = if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
    return "${songs.size} song${if (songs.size == 1) "" else "s"} • $time"
}

/** Padding for scrolling content under floating glass bars. */
private fun PaddingValues.plus(horizontal: Dp, vertical: Dp) = PaddingValues(
    start = horizontal, end = horizontal,
    top = calculateTopPadding() + vertical, bottom = calculateBottomPadding() + vertical,
)

class SwipeAction(val label: String, val icon: ImageVector, val color: Color, val onTrigger: () -> Unit)

/**
 * Drag sideways past a threshold to trigger [start] (swipe right) or [end] (swipe left); snaps back either way.
 * The same actions are offered to screen readers as custom actions.
 */
@Composable
fun SwipeActions(start: SwipeAction?, end: SwipeAction?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { 90.dp.toPx() }
    val startAction by rememberUpdatedState(start)
    val endAction by rememberUpdatedState(end)
    Box(modifier.semantics {
        customActions = listOfNotNull(start, end).map { a -> CustomAccessibilityAction(a.label) { a.onTrigger(); true } }
    }) {
        val shown = when {
            offset.value > 0 -> start
            offset.value < 0 -> end
            else -> null
        }
        if (shown != null) {
            val armed = abs(offset.value) >= threshold
            Box(
                Modifier.matchParentSize().clip(RoundedCornerShape(22.dp))
                    .background(shown.color.copy(alpha = if (armed) 0.55f else 0.25f))
                    .padding(horizontal = 24.dp),
                contentAlignment = if (offset.value > 0) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Icon(shown.icon, null, Modifier.scale(if (armed) 1.25f else 1f), tint = Color.White)
            }
        }
        Box(
            Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }.pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val v = offset.value
                        if (v >= threshold) startAction?.onTrigger?.invoke()
                        if (v <= -threshold) endAction?.onTrigger?.invoke()
                        scope.launch { offset.animateTo(0f, spring(dampingRatio = 0.7f)) }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(0f) } },
                ) { change, drag ->
                    var next = offset.value + drag * if (abs(offset.value) > threshold) 0.3f else 1f // resist past the threshold
                    if (startAction == null) next = next.coerceAtMost(0f)
                    if (endAction == null) next = next.coerceAtLeast(0f)
                    change.consume()
                    scope.launch { offset.snapTo(next) }
                }
            },
        ) { content() }
    }
}

/** Three bouncing bars on the playing song. */
@Composable
private fun NowPlayingBars(animating: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    var heights by remember { mutableStateOf(listOf(0.5f, 0.9f, 0.6f)) }
    // Stepped at ~7 fps on purpose: rows sit under the blurred bars, and every frame here would re-blur them.
    LaunchedEffect(animating) {
        while (animating) {
            withFrameNanos { } // pauses while the app isn't on screen
            heights = List(3) { 0.25f + Random.nextFloat() * 0.75f }
            delay(140)
        }
    }
    Canvas(Modifier.size(20.dp).semantics { contentDescription = "Now playing" }) {
        val w = size.width / 5
        heights.forEachIndexed { i, h ->
            val barH = size.height * (if (animating) h else 0.35f)
            drawRoundRect(color, Offset(i * 2 * w, size.height - barH), Size(w, barH), CornerRadius(w / 2))
        }
    }
}

// Home

@Composable
private fun Home(vm: MainViewModel, pager: PagerState, scroll: TabScroll, push: (Route) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // targetPage flips mid-swipe, so the title and nav pill follow the finger instead of lagging until it settles
    val tab = Tab.entries[pager.targetPage]
    GlassScreen(
        backdrop = { Backdrop(vm) },
        topBar = { HomeBar(push) { scanPlaylistCode(context, vm) } },
        bottomBar = {
            // One glass dock for the mini player and the tabs: each separate live blur re-draws the list behind it
            // every frame, so fewer blurred panels means smoother scrolling.
            val dock = Modifier.navigationBarsPadding().padding(horizontal = 12.dp).padding(bottom = 8.dp)
                .fillMaxWidth()
                .glass(RoundedCornerShape(32.dp))
                .animateContentSize()
            // Landscape: side by side, since stacked they took over half the short screen.
            if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                Row(dock, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { MiniPlayer(vm, docked = true) { push(Route.Player) } }
                    Box(Modifier.weight(1f)) { GlassNav(pager) { scope.launch { pager.animateScrollToPage(it.ordinal) } } }
                }
            } else {
                Column(dock) {
                    MiniPlayer(vm, docked = true) { push(Route.Player) }
                    GlassNav(pager) { scope.launch { pager.animateScrollToPage(it.ordinal) } }
                }
            }
        },
    ) { pad ->
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { it }) { page -> TabPage(vm, Tab.entries[page], pad, scroll, push) }
    }
}

@Composable
private fun TabPage(vm: MainViewModel, tab: Tab, pad: PaddingValues, scroll: TabScroll, push: (Route) -> Unit) {
    when (tab) {
        Tab.ForYou -> ForYouTab(vm, pad, scroll.forYou, push)
        Tab.Songs -> SongsTab(vm, pad, scroll.songs)
        Tab.Albums -> AlbumGrid(vm, vm.songs, pad, scroll.albums) { push(Route.Album(it.albumId, it.album)) }
        Tab.Artists -> ArtistGrid(vm, vm.songs, pad, scroll.artists) { push(Route.Artist(it)) }
        Tab.Playlists -> PlaylistsTab(vm, pad, scroll.playlists, push)
    }
}

@Composable
private fun SongsTab(vm: MainViewModel, pad: PaddingValues, state: LazyListState) {
    val songs = vm.sortedSongs
    var sortMenu by remember { mutableStateOf(false) }
    val selection = remember { SongSelection() }
    var addTo by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(emptySet<Long>()) }
    val deleter = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            vm.onSongsDeleted(deleting)
            selection.clear()
        }
    }
    BackHandler(selection.active) { selection.clear() }
    LaunchedEffect(vm.genre) { selection.clear() } // "select all" and the actions work on what's on screen
    val picked = { songs.filter { it.id in selection.ids } }
    Box(Modifier.fillMaxSize()) {
        SongList(
            vm, songs,
            // Room under the last song for the selection bar.
            if (selection.active) PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 72.dp) else pad,
            state = state, swipe = false, selection = selection,
            empty = "No music found on this device",
            scrollLabel = when (vm.sort) {
                SortOrder.Title -> { s -> scrollLetter(s.title) }
                SortOrder.Artist -> { s -> scrollLetter(s.artist) }
                else -> { _ -> null }
            },
            header = {
                if (songs.isNotEmpty()) item(contentType = "header") {
                    Row(Modifier.padding(start = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(summary(songs), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            Box {
                                TextButton({ sortMenu = true }, contentPadding = PaddingValues(0.dp)) {
                                    Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp))
                                    Text(vm.sort.label, Modifier.padding(start = 6.dp))
                                }
                                GlassMenu(sortMenu, { sortMenu = false }) {
                                    SortOrder.entries.forEach { o ->
                                        DropdownMenuItem(
                                            { Text(o.label) }, { sortMenu = false; vm.updateSort(o) },
                                            trailingIcon = { if (o == vm.sort) Icon(Icons.Default.Check, "Selected") },
                                        )
                                    }
                                }
                            }
                        }
                        GradientButton("Shuffle all", Icons.Default.Shuffle, { vm.shufflePlay(songs) })
                    }
                }
                // Genre filter, from the genre tags in the music files.
                if (vm.genres.isNotEmpty()) item(contentType = "genres") {
                    LazyRow(Modifier.padding(bottom = 8.dp), chipRowState(vm.genre?.let { vm.genres.indexOf(it) + 1 } ?: 0), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FilterChip(vm.genre == null, { vm.selectGenre(null) }, { Text("All genres") }, shape = CircleShape) }
                        items(vm.genres) { g ->
                            FilterChip(vm.genre == g, { vm.selectGenre(if (vm.genre == g) null else g) }, { Text(g) }, shape = CircleShape)
                        }
                    }
                }
            },
        )
        AnimatedVisibility(
            selection.active,
            Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = pad.calculateBottomPadding() + 8.dp),
            enter = slideInVertically(spring(dampingRatio = 0.8f, stiffness = 500f)) { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            SelectionBar(
                selection.ids.size, selection.ids.size == songs.size,
                onClose = selection::clear,
                onSelectAll = { if (selection.ids.size == songs.size) selection.clear() else selection.selectAll(songs) },
                onAddToPlaylist = { addTo = true },
                onAddToQueue = {
                    vm.addToQueue(picked())
                    selection.clear()
                },
                onDelete = {
                    vm.deleteRequest(selection.ids)?.let { request ->
                        deleting = selection.ids
                        deleter.launch(IntentSenderRequest.Builder(request).build())
                    }
                },
            )
        }
    }
    if (addTo) AddToPlaylistDialog(vm, picked().map { it.id }, onAdded = selection::clear) { addTo = false }
}

@Composable
private fun HomeBar(push: (Route) -> Unit, onScan: () -> Unit) {
    val press = rememberPress(0.97f)
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A thin glass pill that opens search; the current tab is shown in the bottom bar.
        Row(
            Modifier.weight(1f)
                .pressScale(press)
                .height(46.dp)
                .glass(CircleShape, liveBlur = false) // sits on the top edge fade, so live blur would add cost but no look
                .pressClick(press, onClickLabel = "Search") { push(Route.Search) }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Search, null, Modifier.size(20.dp), tint = c.onSurfaceVariant)
            Text(
                "Search songs, artists, lyrics", Modifier.padding(start = 10.dp),
                style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        GlassIconButton(Icons.Default.QrCodeScanner, "Scan a playlist QR code", onScan)
        GlassIconButton(Icons.Default.Settings, "Settings", { push(Route.Settings) })
    }
}


/**
 * Tab row in the bottom dock with a liquid-glass lens behind the selected tab. The lens follows the pager while
 * swiping; its leading edge springs faster than its trailing edge, so it stretches mid-move like a drop of liquid
 * and settles back into a bubble.
 */
@Composable
private fun GlassNav(pager: PagerState, onSelect: (Tab) -> Unit) {
    val c = MaterialTheme.colorScheme
    val position = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, Tab.entries.lastIndex.toFloat())
    val lead by animateFloatAsState(position, spring(dampingRatio = 0.8f, stiffness = 1400f), label = "lensLead")
    val trail by animateFloatAsState(position, spring(dampingRatio = 0.75f, stiffness = 300f), label = "lensTrail")
    val selected = pager.targetPage
    // sits inside the bottom dock, which provides the glass
    BoxWithConstraints(Modifier.fillMaxWidth().height(64.dp).padding(6.dp)) {
        val slot = maxWidth / Tab.entries.size
        val stretch = abs(lead - trail)
        Box(
            Modifier.offset(x = slot * minOf(lead, trail))
                .width(slot * (1f + stretch))
                .fillMaxHeight()
                .graphicsLayer { scaleY = 1f - (stretch * 0.25f).coerceAtMost(0.15f) } // thins out as it stretches
                .glassLens(CircleShape, c.primary),
        )
        Row(Modifier.fillMaxSize()) {
            Tab.entries.forEach { t ->
                val on = t.ordinal == selected
                val color by animateColorAsState(if (on) c.onSurface else c.onSurfaceVariant, label = "tabColor")
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape).selectable(on, role = Role.Tab) { onSelect(t) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(t.icon, null, Modifier.size(22.dp), tint = color)
                    Text(t.label ?: t.name, color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun SongList(
    vm: MainViewModel,
    songs: List<Song>,
    pad: PaddingValues,
    empty: String = "No songs",
    state: LazyListState = rememberLazyListState(),
    swipe: Boolean = true,
    supporting: (Song) -> String = { "${it.artist} • ${it.album}" },
    header: (LazyListScope.() -> Unit)? = null,
    extraMenu: (@Composable (index: Int, dismiss: () -> Unit) -> Unit)? = null,
    selection: SongSelection? = null,
    scrollLabel: (Song) -> String? = { scrollLetter(it.title) },
) {
    val currentId = vm.current?.id
    val keys = remember(songs) { occurrenceKeys(songs.map { it.id }) }
    val haptics = LocalHapticFeedback.current
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = pad.plus(12.dp, 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        header?.invoke(this)
        if (songs.isEmpty()) item { Empty(empty, Modifier.padding(top = 32.dp)) }
        itemsIndexed(songs, key = { i, _ -> keys[i] }, contentType = { _, _ -> "song" }) { i, s ->
            val selecting = selection?.active == true
            SongRow(
                vm, s, s.id == currentId, supporting(s), swipe,
                onClick = { if (selecting) selection!!.toggle(s.id) else vm.play(songs, i) },
                extraMenu = extraMenu?.let { m -> { d -> m(i, d) } },
                selecting = selecting,
                selected = selection?.let { s.id in it.ids } == true,
                // With a selection, holding a song starts (or adds to) it instead of opening the actions sheet.
                onLongClick = selection?.let { sel ->
                    {
                        if (!sel.active) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        sel.toggle(s.id)
                    }
                },
                modifier = Modifier.animateItem(), // rows glide to new spots on re-sort and removal
            )
        }
    }
    FastScroller(
        { state.layoutInfo.totalItemsCount }, { state.firstVisibleItemIndex }, { state.isScrollInProgress }, { state.scrollToItem(it) },
        // Header items (sort, genres, a hero) come before the songs.
        { i -> songs.getOrNull(i - (state.layoutInfo.totalItemsCount - songs.size))?.let(scrollLabel) },
        Modifier.align(Alignment.TopEnd).padding(top = pad.calculateTopPadding() + 8.dp, bottom = pad.calculateBottomPadding() + 8.dp),
    )
    }
}

/** Songs picked in the Songs tab: holding a song starts it, taps then add or remove songs. */
class SongSelection {
    var ids by mutableStateOf(emptySet<Long>())
        private set
    val active get() = ids.isNotEmpty()
    fun toggle(id: Long) { ids = if (id in ids) ids - id else ids + id }
    fun selectAll(songs: List<Song>) { ids = songs.map { it.id }.toSet() }
    fun clear() { ids = emptySet() }
}

/** Shown while songs are selected: how many, and what to do with them. */
@Composable
private fun SelectionBar(
    count: Int,
    allSelected: Boolean,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onAddToQueue: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    Row(
        // Solid glass rather than live blur: the bar floats inside the content the blur samples.
        modifier.fillMaxWidth().solidGlass(RoundedCornerShape(28.dp), tint = c.primary).padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClose) { Icon(Icons.Default.Close, "Cancel selection") }
        AnimatedContent(count, Modifier.weight(1f), label = "count", transitionSpec = {
            (slideInVertically { if (targetState > initialState) it else -it } + fadeIn()) togetherWith
                (slideOutVertically { if (targetState > initialState) -it else it } + fadeOut())
        }) { n -> Text("$n selected", style = MaterialTheme.typography.titleSmall, maxLines = 1) }
        IconButton(onSelectAll) { Icon(if (allSelected) Icons.Default.Deselect else Icons.Default.SelectAll, if (allSelected) "Select none" else "Select all") }
        IconButton(onAddToPlaylist) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") }
        IconButton(onAddToQueue) { Icon(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue") }
        IconButton(onDelete) { Icon(Icons.Default.Delete, "Delete from device", tint = c.error) }
    }
}

@Composable
private fun SongRow(
    vm: MainViewModel,
    song: Song,
    playing: Boolean,
    supporting: String,
    swipe: Boolean,
    onClick: () -> Unit,
    extraMenu: (@Composable (dismiss: () -> Unit) -> Unit)?,
    selecting: Boolean = false,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    var addTo by remember { mutableStateOf(false) }
    var editLyrics by remember { mutableStateOf(false) }
    var editDetails by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    val press = rememberPress(0.97f)
    val row = @Composable {
        Row(
            Modifier.pressScale(press)
                .fillMaxWidth()
                .frost(RoundedCornerShape(20.dp), highlight = if (selected || (playing && !selecting)) c.primary else null)
                .pressClick(press, role = null, onLongClick = onLongClick ?: { sheet = true }, onClick = onClick)
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Art(song.artUri, Modifier.size(54.dp))
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(
                    song.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall, color = if (playing) c.primary else Color.Unspecified,
                )
                Text(supporting, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
            if (selecting) {
                // A tick that pops in when picked; the empty ring tells which songs could be.
                val scale by animateFloatAsState(if (selected) 1f else 0.85f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "tick")
                Icon(
                    if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    if (selected) "Selected" else "Not selected",
                    Modifier.padding(horizontal = 12.dp).size(26.dp).graphicsLayer { scaleX = scale; scaleY = scale },
                    tint = if (selected) c.primary else c.onSurfaceVariant,
                )
            } else if (playing) NowPlayingBars(vm.isPlaying)
            if (!selecting) Box {
                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Song options", tint = c.onSurfaceVariant) }
                // Only composed while open: a closed menu per row costs scroll time for nothing.
                if (menu) GlassMenu(true, { menu = false }) {
                    // The same actions as the long-press sheet, so every song offers everything wherever it's listed.
                    songActions(vm, song, addToPlaylist = { addTo = true }, lyrics = { editLyrics = true }, details = { editDetails = true }).forEach { a ->
                        DropdownMenuItem({ Text(a.label) }, { menu = false; a.run() }, leadingIcon = { Icon(a.icon, null) })
                    }
                    extraMenu?.invoke { menu = false }
                }
            }
        }
    }
    if (swipe) {
        val fav = vm.isFavorite(song)
        SwipeActions(
            start = SwipeAction("Play next", Icons.AutoMirrored.Filled.Redo, c.secondary) { vm.playNext(song) },
            end = SwipeAction(
                if (fav) "Remove from favorites" else "Add to favorites",
                if (fav) Icons.Default.HeartBroken else Icons.Default.Favorite, c.primary,
            ) { vm.toggleFavorite(song) },
            modifier = modifier,
        ) { row() }
    } else Box(modifier) { row() }
    if (addTo) AddToPlaylistDialog(vm, listOf(song.id)) { addTo = false }
    if (editLyrics) LyricsDialog(vm, song) { editLyrics = false }
    if (editDetails) EditSongDialog(vm, song) { editDetails = false }
    if (sheet) QuickActionsSheet(
        song.title, "${song.artist} • ${song.album}",
        songActions(vm, song, addToPlaylist = { addTo = true }, lyrics = { editLyrics = true }, details = { editDetails = true }),
        onDismiss = { sheet = false },
    ) { Art(song.artUri, it) }
}

/** Long-press menu for an album, artist or playlist; stays until its own "Add to playlist" dialog is closed. */
@Composable
private fun GroupMenu(vm: MainViewModel, title: String, subtitle: String, songs: List<Song>, onDone: () -> Unit, cover: @Composable (Modifier) -> Unit) {
    var sheet by remember { mutableStateOf(true) }
    var addTo by remember { mutableStateOf(false) }
    if (sheet) QuickActionsSheet(title, subtitle, groupActions(vm, songs) { addTo = true }, { sheet = false }, cover)
    if (addTo) AddToPlaylistDialog(vm, songs.map { it.id }) { addTo = false }
    if (!sheet && !addTo) LaunchedEffect(Unit) { onDone() }
}

@Composable
private fun CoverCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    cover: @Composable (Modifier) -> Unit,
) {
    val press = rememberPress(0.95f)
    Column(modifier.pressScale(press).frost(RoundedCornerShape(26.dp)).pressClick(press, role = null, onLongClick = onLongClick, onClick = onClick).padding(8.dp)) {
        cover(Modifier.fillMaxWidth().aspectRatio(1f))
        Text(
            title, Modifier.padding(top = 10.dp, start = 6.dp, end = 6.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
        )
        Text(
            subtitle, Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AlbumGrid(vm: MainViewModel, songs: List<Song>, pad: PaddingValues, state: LazyGridState, open: (Song) -> Unit) {
    val order = vm.albumSort
    val albums = remember(songs, order) {
        val stats = if (order == AlbumSort.MostPlayed) vm.playStats() else emptyMap()
        val groups = songs.groupBy { it.albumId }.values
        val year = groups.associate { it.first().albumId to (it.maxOf { s -> s.year }) }
        val plays = groups.associate { g -> g.first().albumId to g.sumOf { stats[it.id]?.count ?: 0 } }
        val list = groups.map { it.first() to it.size }
        when (order) {
            AlbumSort.Title -> list.sortedBy { it.first.album.lowercase() }
            AlbumSort.Artist -> list.sortedWith(compareBy({ it.first.artist.lowercase() }, { it.first.album.lowercase() }))
            AlbumSort.Year -> list.sortedWith(compareByDescending<Pair<Song, Int>> { year[it.first.albumId] }.thenBy { it.first.album.lowercase() })
                .map { (s, n) -> s.copy(year = year[s.albumId] ?: 0) to n }
            AlbumSort.MostPlayed -> list.sortedByDescending { plays[it.first.albumId] }
        }
    }
    if (albums.isEmpty()) return Empty("No albums")
    var menu by remember { mutableStateOf<Song?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    menu?.let { s ->
        GroupMenu(vm, s.album, s.artist, albumOrder(songs.filter { it.albumId == s.albumId }), { menu = null }) { Art(s.artUri, it) }
    }
    Box(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        GridCells.Adaptive(160.dp),
        state = state,
        contentPadding = pad.plus(14.dp, 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "sort", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
            Box {
                TextButton({ sortMenu = true }) {
                    Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp))
                    Text("${albums.size} albums • ${order.label}", Modifier.padding(start = 6.dp))
                }
                GlassMenu(sortMenu, { sortMenu = false }) {
                    AlbumSort.entries.forEach { o ->
                        DropdownMenuItem(
                            { Text(o.label) }, { sortMenu = false; vm.updateAlbumSort(o) },
                            trailingIcon = { if (o == order) Icon(Icons.Default.Check, "Selected") },
                        )
                    }
                }
            }
        }
        items(albums, key = { it.first.albumId }) { (s, count) ->
            val sub = if (order == AlbumSort.Year && s.year > 0) "${s.year} • ${s.artist}" else "${s.artist} • $count"
            CoverCard(s.album, sub, { open(s) }, Modifier.animateItem(), onLongClick = { menu = s }) { Art(s.artUri, it, 20.dp) }
        }
    }
    FastScroller(
        { state.layoutInfo.totalItemsCount }, { state.firstVisibleItemIndex }, { state.isScrollInProgress }, { state.scrollToItem(it) },
        { i ->
            albums.getOrNull(i - 1)?.first?.let { s ->
                when (order) {
                    AlbumSort.Title -> scrollLetter(s.album)
                    AlbumSort.Artist -> scrollLetter(s.artist)
                    AlbumSort.Year -> s.year.takeIf { it > 0 }?.toString()
                    AlbumSort.MostPlayed -> null
                }
            }
        },
        Modifier.align(Alignment.TopEnd).padding(top = pad.calculateTopPadding() + 8.dp, bottom = pad.calculateBottomPadding() + 8.dp),
    )
    }
}

@Composable
private fun ArtistGrid(vm: MainViewModel, songs: List<Song>, pad: PaddingValues, state: LazyGridState, open: (String) -> Unit) {
    val byArtist = remember(songs) { songsByArtist(songs) }
    val artists = remember(byArtist) {
        byArtist.entries.sortedBy { it.key.lowercase() }.map { (name, list) -> Triple(name, list.first().artUri, list.size) }
    }
    if (artists.isEmpty()) return Empty("No artists")
    var menu by remember { mutableStateOf<String?>(null) }
    menu?.let { name ->
        val list = sortSongs(byArtist[name].orEmpty(), SortOrder.Artist)
        GroupMenu(vm, name, "${list.size} song${if (list.size == 1) "" else "s"}", list, { menu = null }) { Art(list.firstOrNull()?.artUri, it, 28.dp) }
    }
    val c = MaterialTheme.colorScheme
    val ring = Brush.linearGradient(listOf(c.primary, c.secondary))
    Box(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        GridCells.Adaptive(112.dp),
        state = state,
        contentPadding = pad.plus(14.dp, 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(artists, key = { it.first }) { (name, art, count) ->
            val press = rememberPress(0.95f)
            Column(
                Modifier.pressScale(press).clip(RoundedCornerShape(24.dp))
                    .pressClick(press, role = null, onLongClick = { menu = name }) { open(name) }
                    .padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Art(
                    art,
                    Modifier.fillMaxWidth().aspectRatio(1f)
                        .shadow(14.dp, CircleShape, ambientColor = c.primary, spotColor = c.primary)
                        .border(2.dp, ring, CircleShape)
                        .padding(4.dp),
                    100.dp,
                )
                Text(name, Modifier.padding(top = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text("$count song${if (count == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
        }
    }
    FastScroller(
        { state.layoutInfo.totalItemsCount }, { state.firstVisibleItemIndex }, { state.isScrollInProgress }, { state.scrollToItem(it) },
        { i -> artists.getOrNull(i)?.first?.let(::scrollLetter) },
        Modifier.align(Alignment.TopEnd).padding(top = pad.calculateTopPadding() + 8.dp, bottom = pad.calculateBottomPadding() + 8.dp),
    )
    }
}


/** Opens Google's QR scanner and imports a scanned playlist code. */
fun scanPlaylistCode(context: android.content.Context, vm: MainViewModel) {
    val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
    GmsBarcodeScanning.getClient(context, options).startScan()
        .addOnSuccessListener { code -> code.rawValue?.let(vm::importPlaylistCode) }
        .addOnFailureListener {
            android.widget.Toast.makeText(context, "Scanning needs Google Play services: ${it.message}", android.widget.Toast.LENGTH_LONG).show()
        }
}

private class QuickTile(val label: String, val icon: ImageVector, val count: Int, val open: () -> Unit)

@Composable
private fun PlaylistsTab(vm: MainViewModel, pad: PaddingValues, state: LazyListState, push: (Route) -> Unit) {
    var create by remember { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::importPlaylist) }
    val favorites = vm.playlists.firstOrNull { it.id == FAVORITES_ID }
    val others = vm.playlists.filter { it.id != FAVORITES_ID }.let { list ->
        when (vm.playlistSort) {
            PlaylistSort.Yours -> list
            PlaylistSort.Name -> list.sortedBy { it.name.lowercase() }
            PlaylistSort.Newest -> list.sortedByDescending { it.id } // ids are creation times
            PlaylistSort.Size -> list.sortedByDescending { it.songIds.size }
        }
    }
    var menu by remember { mutableStateOf<Playlist?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    val folderCount = remember(vm.songs) { vm.songs.mapTo(HashSet()) { it.folder }.size }
    menu?.let { p ->
        val songs = vm.songsOf(p)
        GroupMenu(vm, p.name, summary(songs), songs, { menu = null }) { Mosaic(songs, it, 14.dp, p.cover) }
    }
    val smartCounts = remember(vm.songs) { SmartKind.entries.associateWith { vm.smart(it).size } }
    val tiles = listOf(
        QuickTile("Favorites", Icons.Default.Favorite, favorites?.songIds?.size ?: 0) {
            vm.ensureFavorites()
            push(Route.PlaylistDetail(FAVORITES_ID))
        },
        QuickTile(SmartKind.RecentlyPlayed.label, Icons.Default.History, smartCounts.getValue(SmartKind.RecentlyPlayed)) { push(Route.Smart(SmartKind.RecentlyPlayed)) },
        QuickTile(SmartKind.RecentlyAdded.label, Icons.Default.LibraryAdd, smartCounts.getValue(SmartKind.RecentlyAdded)) { push(Route.Smart(SmartKind.RecentlyAdded)) },
        QuickTile(SmartKind.MostPlayed.label, Icons.AutoMirrored.Filled.TrendingUp, smartCounts.getValue(SmartKind.MostPlayed)) { push(Route.Smart(SmartKind.MostPlayed)) },
    )
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = pad.plus(14.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Four quick tiles in a 2x2 grid.
        item(key = "tiles") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.chunked(2).forEachIndexed { row, pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEachIndexed { col, tile -> QuickTileCard(tile, row * 2 + col, Modifier.weight(1f)) }
                    }
                }
            }
        }
        item(key = "folders") {
            FolderRow("Folders", "$folderCount folders on this phone", null, Modifier) { push(Route.Folders) }
        }
        item(key = "header") {
            Row(Modifier.padding(top = 14.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Your playlists", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Box {
                    IconButton({ sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort playlists: ${vm.playlistSort.label}") }
                    GlassMenu(sortMenu, { sortMenu = false }) {
                        PlaylistSort.entries.forEach { o ->
                            DropdownMenuItem(
                                { Text(o.label) }, { sortMenu = false; vm.updatePlaylistSort(o) },
                                trailingIcon = { if (o == vm.playlistSort) Icon(Icons.Default.Check, "Selected") },
                            )
                        }
                    }
                }
                GlassButton("Import", Icons.Default.FileOpen, {
                    importer.launch(arrayOf("application/json", "text/*", "audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "application/octet-stream"))
                }, small = true)
                Spacer(Modifier.width(8.dp))
                GradientButton("New", Icons.Default.Add, { create = true }, small = true)
            }
        }
        if (others.isEmpty()) item(key = "empty") {
            Text(
                "No playlists yet. Create one, import a file, or scan a friend's QR code with the scan icon at the top.",
                Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(others, key = { it.id }) { p ->
            PlaylistRow(p, vm.songsOf(p), Modifier.animateItem(), onLongClick = { menu = p }) { push(Route.PlaylistDetail(p.id)) }
        }
    }
    if (create) PlaylistDialog("New playlist", "Create", "", null, { EmptyCover(it) }, { create = false }) { name, picked, _ ->
        vm.createPlaylist(name, cover = picked)
    }
}

@Composable
private fun QuickTileCard(tile: QuickTile, index: Int, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    val press = rememberPress(0.95f)
    // Each tile mixes the two theme colors a little differently so the grid doesn't look flat.
    val mix = index / 3f
    Column(
        modifier.pressScale(press)
            .aspectRatio(1.45f)
            .shadow(14.dp, RoundedCornerShape(24.dp), ambientColor = c.primary, spotColor = c.primary)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(lerp(c.primary, c.secondary, mix), lerp(c.secondary, c.primary, mix))))
            .pressClick(press, role = Role.Button, onClick = tile.open)
            .padding(14.dp),
    ) {
        Icon(tile.icon, null, Modifier.size(26.dp), tint = c.onPrimary)
        Spacer(Modifier.weight(1f))
        Text(tile.label, color = c.onPrimary, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${tile.count} song${if (tile.count == 1) "" else "s"}", color = c.onPrimary.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
    }
}

/** A folder (or the Folders entry): a cover from one of its songs, or a folder icon. */
@Composable
private fun FolderRow(title: String, subtitle: String, art: Uri?, modifier: Modifier, onClick: () -> Unit) {
    val press = rememberPress(0.97f)
    val c = MaterialTheme.colorScheme
    Row(
        modifier.pressScale(press).fillMaxWidth().frost(RoundedCornerShape(20.dp)).pressClick(press, role = Role.Button, onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (art != null) Art(art, Modifier.size(56.dp), 14.dp)
        else Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(c.primary.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Folder, null, tint = c.primary)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.onSurfaceVariant)
    }
}

/** Every folder that holds music, by name. */
@Composable
private fun FoldersScreen(vm: MainViewModel, push: (Route) -> Unit, back: () -> Unit) {
    val folders = remember(vm.songs) { vm.songs.groupBy { it.folder }.entries.sortedBy { it.key.substringAfterLast('/').lowercase() } }
    DetailScreen(vm, push, back, null, actions = {}) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad.plus(14.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Folders", Modifier.padding(start = 4.dp, bottom = 8.dp), style = MaterialTheme.typography.headlineMedium) }
            items(folders, key = { it.key }) { (path, list) ->
                FolderRow(
                    path.substringAfterLast('/').ifEmpty { path.ifEmpty { "Phone storage" } },
                    "${list.size} song${if (list.size == 1) "" else "s"} • $path", list.first().artUri, Modifier.animateItem(),
                ) { push(Route.Folder(path)) }
            }
        }
    }
}

@Composable
private fun PlaylistRow(p: Playlist, songs: List<Song>, modifier: Modifier, onLongClick: () -> Unit, onClick: () -> Unit) {
    val press = rememberPress(0.97f)
    Row(
        modifier.pressScale(press)
            .fillMaxWidth()
            .frost(RoundedCornerShape(20.dp))
            .pressClick(press, role = null, onLongClick = onLongClick, onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Mosaic(songs, Modifier.size(56.dp), 14.dp, p.cover)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(summary(songs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


// Detail screens

@Composable
private fun HeroHeader(title: String, subtitle: String, onPlay: () -> Unit, onShuffle: () -> Unit, cover: @Composable (Modifier) -> Unit) {
    val glow = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        cover(Modifier.size(230.dp).shadow(40.dp, RoundedCornerShape(30.dp), ambientColor = glow, spotColor = glow))
        Text(
            title, Modifier.padding(top = 24.dp, start = 16.dp, end = 16.dp), style = MaterialTheme.typography.headlineMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        Text(subtitle, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GradientButton("Play", Icons.Default.PlayArrow, onPlay)
            GlassButton("Shuffle", Icons.Default.Shuffle, onShuffle)
        }
    }
}

@Composable
private fun DetailScreen(
    vm: MainViewModel,
    push: (Route) -> Unit,
    back: () -> Unit,
    art: Uri?,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    GlassScreen(
        backdrop = { Backdrop(vm, art) },
        topBar = {
            Row(
                Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", back)
                Spacer(Modifier.weight(1f))
                actions()
            }
        },
        bottomBar = { Box(Modifier.navigationBarsPadding().padding(12.dp)) { MiniPlayer(vm) { push(Route.Player) } } },
        content = content,
    )
}

@Composable
private fun SongsScreen(
    vm: MainViewModel,
    name: String,
    songs: List<Song>,
    push: (Route) -> Unit,
    back: () -> Unit,
    subtitle: String = summary(songs),
    supporting: (Song) -> String = { "${it.artist} • ${it.album}" },
) {
    var addAll by remember { mutableStateOf(false) }
    val cover = songs.firstOrNull()?.artUri
    DetailScreen(vm, push, back, cover, actions = {
        GlassIconButton(Icons.AutoMirrored.Filled.PlaylistAdd, "Add all to playlist", { addAll = true })
    }) { pad ->
        SongList(vm, songs, pad, supporting = supporting, header = {
            item(contentType = "header") {
                HeroHeader(name, subtitle, { if (songs.isNotEmpty()) vm.play(songs, 0) }, { vm.shufflePlay(songs) }) { Art(cover, it, 30.dp) }
            }
        })
    }
    if (addAll) AddToPlaylistDialog(vm, songs.map { it.id }) { addAll = false }
}

@Composable
private fun PlaylistScreen(vm: MainViewModel, id: Long, push: (Route) -> Unit, back: () -> Unit) {
    val p = vm.playlists.firstOrNull { it.id == id }
    if (p == null) {
        LaunchedEffect(Unit) { back() }
        return
    }
    val context = LocalContext.current
    // Keep each row's index in songIds so "remove" hits the right entry even when some files are missing.
    val entries = remember(p, vm.byId) { p.songIds.withIndex().mapNotNull { (i, sid) -> vm.byId[sid]?.let { i to it } } }
    val songs = remember(entries) { entries.map { it.second } }
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var qr by remember { mutableStateOf(false) }
    val m3u = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { it?.let { uri -> vm.exportM3u(p, uri) } }
    DetailScreen(vm, push, back, p.cover?.let(Uri::parse) ?: songs.firstOrNull()?.artUri, actions = {
        GlassIconButton(Icons.Default.Share, "Share playlist file", { context.startActivity(vm.shareIntent(p)) })
        Box {
            GlassIconButton(Icons.Default.MoreVert, "Playlist options", { menu = true })
            GlassMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Share as QR code") }, { menu = false; qr = true }, leadingIcon = { Icon(Icons.Default.QrCode, null) })
                DropdownMenuItem({ Text("Export as M3U") }, { menu = false; m3u.launch("${p.name}.m3u") }, leadingIcon = { Icon(Icons.Default.SaveAlt, null) })
                DropdownMenuItem({ Text("Remove duplicates") }, { menu = false; vm.removeDuplicates(p.id) }, leadingIcon = { Icon(Icons.Default.CleaningServices, null) })
                DropdownMenuItem({ Text("Edit name & cover") }, { menu = false; rename = true }, leadingIcon = { Icon(Icons.Default.Edit, null) })
                DropdownMenuItem({ Text("Delete playlist") }, { menu = false; delete = true }, leadingIcon = { Icon(Icons.Default.Delete, null) })
            }
        }
    }) { pad ->
        SongList(
            vm, songs, pad,
            empty = "This playlist is empty.\nAdd songs from any song's ⋮ menu.",
            header = {
                item(contentType = "header") {
                    HeroHeader(p.name, summary(songs), { if (songs.isNotEmpty()) vm.play(songs, 0) }, { vm.shufflePlay(songs) }) {
                        Mosaic(songs, it, 30.dp, p.cover)
                    }
                }
            },
            extraMenu = { i, dismiss ->
                DropdownMenuItem({ Text("Remove from playlist") }, { dismiss(); vm.removeFromPlaylist(p.id, entries[i].first) })
            },
        )
    }
    if (rename) PlaylistDialog(
        "Edit playlist", "Save", p.name, p.cover,
        { if (songs.isEmpty()) EmptyCover(it) else Mosaic(songs, it, 0.dp) }, { rename = false },
    ) { name, picked, removed ->
        vm.renamePlaylist(p.id, name)
        if (picked != null || removed) vm.setPlaylistCover(p.id, picked)
    }
    if (qr) QrDialog(p.name, vm.qrCode(p)) { qr = false }
    if (delete) GlassDialog(
        "Delete \"${p.name}\"?", { delete = false },
        buttons = { DialogButtons("Delete", true, { delete = false }, { delete = false; vm.deletePlaylist(p.id) }, Icons.Default.Delete) },
    ) {
        Text("The songs stay on your device.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SearchScreen(vm: MainViewModel, push: (Route) -> Unit, back: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var field by rememberSaveable { mutableStateOf(SearchField.All) }
    val lyrics = vm.plainLyrics
    val results = remember(query, field, vm.songs, lyrics) { search(vm.songs, lyrics, query, field) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    // A search that found something is kept for next time, when the screen closes or Search is pressed.
    val latest by rememberUpdatedState(query.takeIf { results.isNotEmpty() })
    DisposableEffect(Unit) { onDispose { latest?.let(vm::rememberSearch) } }
    GlassScreen(
        backdrop = { Backdrop(vm) },
        topBar = {
            Column(
                Modifier.fillMaxWidth()
                    .glass(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                    .statusBarsPadding()
                    .padding(top = 8.dp, bottom = 12.dp),
            ) {
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    TextField(
                        query, { query = it },
                        Modifier.weight(1f).padding(end = 8.dp).focusRequester(focus),
                        placeholder = { Text("Songs, artists, albums, lyrics") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { if (results.isNotEmpty()) vm.rememberSearch(query); focusManager.clearFocus() }),
                        shape = CircleShape,
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Clear, "Clear") } },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.White.copy(alpha = 0.08f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.08f),
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                }
                LazyRow(Modifier.padding(top = 8.dp), chipRowState(field.ordinal), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SearchField.entries) { f -> FilterChip(field == f, { field = f }, { Text(f.name) }, shape = CircleShape) }
                }
            }
        },
        bottomBar = { Box(Modifier.navigationBarsPadding().padding(12.dp)) { MiniPlayer(vm) { push(Route.Player) } } },
    ) { pad ->
        if (query.isBlank() && vm.recentSearches.isNotEmpty()) LazyColumn(Modifier.fillMaxSize(), contentPadding = pad.plus(16.dp, 12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent searches", Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.titleMedium)
                    TextButton(vm::clearSearches) { Text("Clear") }
                }
            }
            items(vm.recentSearches) { q ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { query = q }.padding(horizontal = 8.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(q, Modifier.padding(start = 16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        else if (query.isBlank()) Empty("Search by song name, artist, album or lyrics", Modifier.padding(pad))
        else SongList(vm, results, pad, empty = "No matches", supporting = { s ->
            val q = query.trim()
            val onlyLyrics = field == SearchField.Lyrics ||
                (field == SearchField.All && listOf(s.title, s.artist, s.album).none { it.contains(q, ignoreCase = true) })
            lyricsSnippet(lyrics[s.key], q)?.takeIf { onlyLyrics }?.let { "♪ $it" } ?: "${s.artist} • ${s.album}"
        })
    }
}

// Mini player

@Composable
fun MiniPlayer(vm: MainViewModel, docked: Boolean = false, open: () -> Unit) {
    val current = vm.current
    // Keeps the last song on screen while the panel slides away after the queue empties.
    var last by remember { mutableStateOf(current) }
    SideEffect { if (current != null) last = current }
    val c = MaterialTheme.colorScheme
    AnimatedVisibility(
        current != null,
        enter = slideInVertically(spring(dampingRatio = 0.7f, stiffness = 300f)) { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        val s = current ?: last ?: return@AnimatedVisibility
        val tint = rememberArtColor(s.artUri)
        // Docked, the surrounding dock is the glass; this only adds a hint of the cover color.
        val panel = if (docked) Modifier.background(tint.copy(alpha = 0.14f)) else Modifier.glass(RoundedCornerShape(28.dp), tint)
        Column(Modifier.fillMaxWidth().then(panel)) {
            // Swipe sideways to change song: the neighbouring song slides in under your finger.
            SongCarousel(vm, tilt = false, spacing = 0.dp) { song ->
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = open).padding(start = 8.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Art(song.artUri, Modifier.size(50.dp).shadow(12.dp, RoundedCornerShape(16.dp), ambientColor = tint, spotColor = tint), 16.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    GradientCircleButton(
                        if (vm.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        if (vm.isPlaying) "Pause" else "Play",
                        vm::togglePlay, 44.dp, 26.dp,
                    )
                    IconButton(vm::next) { Icon(Icons.Default.SkipNext, "Next") }
                }
            }
            MiniProgress(vm, s)
        }
    }
}


@Composable
private fun MiniProgress(vm: MainViewModel, s: Song) {
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(s.id) {
        while (true) {
            withFrameNanos { } // pauses while the app isn't on screen
            progress = vm.position.toFloat() / (vm.duration ?: s.durationMs).coerceAtLeast(1)
            delay(500)
        }
    }
    // progress is read inside the lambda, so ticks only redraw the bar instead of recomposing the screen
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 8.dp).height(3.dp),
        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

// Dialogs

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val save = { if (text.isNotBlank()) { onConfirm(text); onDismiss() } }
    GlassDialog(title, onDismiss, buttons = { DialogButtons("Save", text.isNotBlank(), onDismiss, save) }) {
        GlassTextField(text, { text = it }, "Name", autoFocus = true, onDone = save)
    }
}

/** Cancel as glass, the main action as the accent gradient (faded and inert until it can be used). */
@Composable
fun DialogButtons(action: String, enabled: Boolean, onDismiss: () -> Unit, onAction: () -> Unit, icon: ImageVector = Icons.Default.Check) {
    GlassButton("Cancel", Icons.Default.Close, onDismiss, small = true)
    GradientButton(action, icon, { if (enabled) onAction() }, Modifier.alpha(if (enabled) 1f else 0.45f), small = true)
}

/**
 * Name and cover for a new playlist, or to edit one. Tap the square to pick a picture; without one the playlist shows
 * its songs' covers ([fallback]).
 */
@Composable
fun PlaylistDialog(
    title: String,
    action: String,
    initialName: String,
    cover: String?,
    fallback: @Composable (Modifier) -> Unit,
    onDismiss: () -> Unit,
    onSave: (name: String, picked: Uri?, removed: Boolean) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var picked by remember { mutableStateOf<Uri?>(null) }
    var removed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            picked = uri
            removed = false
        }
    }
    val shown = picked ?: cover?.takeUnless { removed }?.let(Uri::parse)
    val save = { if (name.isNotBlank()) { onSave(name, picked, removed && picked == null); onDismiss() } }
    val c = MaterialTheme.colorScheme
    val press = rememberPress(0.95f)
    GlassDialog(title, onDismiss, buttons = { DialogButtons(action, name.isNotBlank(), onDismiss, save) }) {
        Box(
            Modifier.align(Alignment.CenterHorizontally).pressScale(press).size(156.dp)
                .shadow(24.dp, RoundedCornerShape(30.dp), ambientColor = c.primary, spotColor = c.primary)
                .clip(RoundedCornerShape(30.dp))
                .pressClick(press, role = Role.Button) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                .semantics { contentDescription = if (shown == null) "Choose a cover picture" else "Change the cover picture" },
        ) {
            AnimatedContent(shown, Modifier.fillMaxSize(), label = "cover", transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }) { uri ->
                if (uri != null) AsyncImage(uri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else fallback(Modifier.fillMaxSize())
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(10.dp).size(38.dp).glass(CircleShape, liveBlur = false), contentAlignment = Alignment.Center) {
                Icon(if (shown == null) Icons.Default.AddPhotoAlternate else Icons.Default.Edit, null, Modifier.size(20.dp))
            }
        }
        Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (shown == null) "Tap to choose a cover" else "Tap the picture to change it",
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
            )
            if (shown != null) TextButton({ picked = null; removed = true }) { Text("Remove") }
        }
        GlassTextField(name, { name = it }, "Playlist name", autoFocus = initialName.isEmpty(), onDone = save)
    }
}

/** Stand-in cover for a playlist with no songs yet. */
@Composable
fun EmptyCover(modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    // Opaque, or the drop shadow under it shows through as a darker square.
    val bg = c.background
    Box(modifier.background(Brush.linearGradient(listOf(c.primary.copy(alpha = 0.75f).compositeOver(bg), c.secondary.copy(alpha = 0.75f).compositeOver(bg)))), contentAlignment = Alignment.Center) {
        Icon(Icons.AutoMirrored.Filled.QueueMusic, null, Modifier.size(56.dp), tint = Color.White.copy(alpha = 0.9f))
    }
}

@Composable
fun AddToPlaylistDialog(vm: MainViewModel, ids: List<Long>, onAdded: () -> Unit = {}, onDismiss: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    val create = { if (newName.isNotBlank()) { vm.createPlaylist(newName, ids); onAdded(); onDismiss() } }
    GlassDialog(
        if (ids.size == 1) "Add to playlist" else "Add ${ids.size} songs to a playlist", onDismiss,
        buttons = { GlassButton("Cancel", Icons.Default.Close, onDismiss, small = true) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { GlassTextField(newName, { newName = it }, "New playlist name", onDone = create) }
            Box(Modifier.alpha(if (newName.isNotBlank()) 1f else 0.45f)) { GradientCircleButton(Icons.Default.Add, "Create playlist", create, 52.dp, 26.dp) }
        }
        Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            vm.playlists.forEach { p ->
                GlassChoice(p.name, { vm.addToPlaylist(p.id, ids); onAdded(); onDismiss() }, Modifier.fillMaxWidth()) {
                    Mosaic(vm.songsOf(p), Modifier.size(40.dp), 10.dp, p.cover)
                }
            }
        }
    }
}

@Composable
fun LyricsDialog(vm: MainViewModel, song: Song, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf(vm.lyrics[song.key].orEmpty()) }
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // Kept as-is: .lrc timestamps drive the synced lyrics view.
        if (uri != null) runCatching {
            context.contentResolver.openInputStream(uri)!!.use { it.reader().readText() }
        }.onSuccess { text = it.trim() }
    }
    GlassDialog(
        "Lyrics: ${song.title}", onDismiss,
        buttons = { DialogButtons("Save", true, onDismiss, { vm.setLyrics(song, text); onDismiss() }) },
    ) {
        GlassTextField(text, { text = it }, "Paste or type the lyrics", Modifier.height(280.dp), singleLine = false)
        Text(
            "Tip: lines starting with [mm:ss.xx] timestamps (an .lrc file) scroll along with the song.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("Import file", Icons.Default.FileOpen, { picker.launch(arrayOf("text/*", "application/octet-stream")) }, small = true)
            GlassButton(
                if (searching) "Searching…" else "Search online", Icons.Default.TravelExplore,
                {
                    if (!searching) {
                        searching = true
                        scope.launch {
                            vm.findLyricsOnline(song)?.let { text = it }
                            searching = false
                        }
                    }
                },
                small = true,
            )
        }
    }
}

@Composable
fun EditSongDialog(vm: MainViewModel, song: Song, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(song.artist) }
    var album by remember { mutableStateOf(song.album) }
    var art by remember { mutableStateOf(song.customArt) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { art = it.toString() } }
    GlassDialog(
        "Edit details", onDismiss,
        buttons = { DialogButtons("Save", title.isNotBlank(), onDismiss, { vm.editSong(song, title, artist, album, art); onDismiss() }) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Art(art?.let(Uri::parse) ?: song.artUri, Modifier.size(76.dp), 20.dp)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassButton("Change cover", Icons.Default.Image, { picker.launch(arrayOf("image/*")) }, small = true)
                if (art != null) TextButton({ art = null }) { Text("Use original cover") }
            }
        }
        GlassTextField(title, { title = it }, "Title", label = "Title")
        GlassTextField(artist, { artist = it }, "Artist", label = "Artist")
        GlassTextField(album, { album = it }, "Album", label = "Album")
        Text(
            "Changes are saved in Iris only; the music file isn't modified.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (vm.isEdited(song)) TextButton({ vm.resetSong(song); onDismiss() }) { Text("Reset to original") }
    }
}

@Composable
private fun QrDialog(name: String, code: String?, onDismiss: () -> Unit) {
    val bitmap = remember(code) { code?.let(::qrBitmap)?.asImageBitmap() }
    GlassDialog(name, onDismiss, buttons = { GradientButton("Done", Icons.Default.Check, onDismiss, small = true) }) {
        if (bitmap == null) Text("This playlist is too long for a QR code. Use the share button to send it as a file instead.")
        else {
            Image(
                bitmap, "Playlist QR code",
                Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)).background(Color.White).padding(10.dp),
                filterQuality = FilterQuality.None,
            )
            Text(
                "In Iris on the other phone: tap the scan icon next to ⚙ at the top.",
                Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A chip row's scroll state that brings the selected chip ([selected], an item index) fully into view when it isn't. */
@Composable
fun chipRowState(selected: Int): LazyListState {
    val state = rememberLazyListState()
    LaunchedEffect(selected) {
        val info = state.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == selected }
        if (item == null || item.offset < info.viewportStartOffset || item.offset + item.size > info.viewportEndOffset) {
            state.animateScrollToItem(selected)
        }
    }
    return state
}

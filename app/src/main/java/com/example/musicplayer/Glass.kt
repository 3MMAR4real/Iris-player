package com.example.musicplayer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlin.math.abs
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.Color as AColor

/** The blur source for glass panels; only provided to a screen's floating bars (see [GlassScreen]). */
val LocalHaze = staticCompositionLocalOf<HazeState?> { null }

/** The "Glass blur" setting; off draws the bars as tinted panes, for smoother scrolling. */
val LocalBlur = staticCompositionLocalOf { true }

@Composable
fun isDarkUi() = MaterialTheme.colorScheme.background.luminance() < 0.5f

/**
 * Liquid-glass rim: light catches the top-left edge, fades along the sides and glints again at the bottom-right,
 * the way a curved pane of glass reflects. [strength] dims it for content cards.
 */
private fun rim(dark: Boolean, strength: Float = 1f): Brush {
    fun white(a: Float) = Color.White.copy(alpha = a * strength)
    val stops = if (dark) arrayOf(0f to white(0.55f), 0.35f to white(0.08f), 0.7f to white(0.04f), 1f to white(0.28f))
    else arrayOf(0f to white(1f), 0.4f to white(0.45f), 1f to white(0.85f))
    return Brush.linearGradient(*stops)
}

/** A soft reflection across the top of the glass, drawn under the content. */
private fun Modifier.sheen(shape: Shape, dark: Boolean) = drawBehind {
    drawOutline(
        shape.createOutline(size, layoutDirection, this),
        Brush.verticalGradient(0f to Color.White.copy(alpha = if (dark) 0.10f else 0.35f), 0.55f to Color.Transparent, endY = size.height),
    )
}

/**
 * Liquid glass: clear, lightly blurred glass with a bright rim and a top sheen (real blur on Android 12+, a tinted
 * pane before that).
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun Modifier.glass(shape: Shape, tint: Color = Color.Unspecified, liveBlur: Boolean = true): Modifier {
    val haze = LocalHaze.current
    val dark = isDarkUi()
    val bg = MaterialTheme.colorScheme.background
    // Clearer than frosted glass: a thin tint, so what's behind keeps its color.
    val pane = if (dark) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.30f)
    val color = if (tint.isSpecified) tint.copy(alpha = 0.16f) else pane
    val surface = when {
        // Each live blur re-draws everything behind it every frame, so small buttons use a tinted pane instead.
        !liveBlur -> Modifier.background(color.compositeOver(bg.copy(alpha = 0.6f)))
        haze != null && LocalBlur.current -> Modifier.hazeEffect(
            haze,
            HazeStyle(
                backgroundColor = bg,
                tint = HazeTint(color),
                blurRadius = 22.dp,
                noiseFactor = 0.05f,
                fallbackTint = HazeTint(color.copy(alpha = 0.35f).compositeOver(bg.copy(alpha = 0.85f))),
            ),
        ) {
            // Blurring a half-size copy costs a fraction of full resolution and looks the same at this radius.
            inputScale = HazeInputScale.Fixed(0.5f)
        }
        // A floating bar with blur switched off: nearly opaque, so scrolling content doesn't show through as noise.
        haze != null -> Modifier.background(color.compositeOver(bg.copy(alpha = 0.9f)))
        else -> Modifier.background(color.compositeOver(bg.copy(alpha = 0.55f)))
    }
    return this.clip(shape).then(surface).sheen(shape, dark).border(1.dp, rim(dark), shape)
}

/** A small glass lens resting on glass (the selected-tab bubble): brighter, faintly tinted, same rim and sheen. */
@Composable
fun Modifier.glassLens(shape: Shape, tint: Color): Modifier {
    val dark = isDarkUi()
    val fill = tint.copy(alpha = 0.22f).compositeOver(Color.White.copy(alpha = if (dark) 0.10f else 0.5f))
    return this.clip(shape).background(fill).sheen(shape, dark).border(1.dp, rim(dark), shape)
}

/** Translucent card for list content, with a fainter rim; no blur, so long lists scroll cheaply. */
@Composable
fun Modifier.frost(shape: Shape, highlight: Color? = null): Modifier {
    val dark = isDarkUi()
    val fill = highlight?.copy(alpha = 0.20f) ?: if (dark) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.45f)
    val border = highlight?.let { SolidColor(it.copy(alpha = 0.6f)) } ?: rim(dark, 0.6f)
    return this.clip(shape).background(fill).border(1.dp, border, shape)
}

/**
 * Backdrop + scrolling content, with floating glass bars on top that blur whatever scrolls under them.
 * Content gets the bars' measured heights as padding.
 */
@Composable
fun GlassScreen(
    backdrop: @Composable () -> Unit,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    val haze = rememberHazeState()
    val density = LocalDensity.current
    var top by remember { mutableIntStateOf(0) }
    var bottom by remember { mutableIntStateOf(0) }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (LocalBlur.current) Modifier.hazeSource(haze) else Modifier)) {
            backdrop()
            content(with(density) { PaddingValues(top = top.toDp(), bottom = bottom.toDp()) })
        }
        // Edge fades so content scrolling under the status bar, the top bar and the dock doesn't clash with them.
        // Plain gradients: far cheaper than live blur.
        val bg = MaterialTheme.colorScheme.background
        with(density) {
            Box(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().height(top.toDp() + 16.dp)
                    .background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0.9f), Color.Transparent))),
            )
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottom.toDp() + 16.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, bg.copy(alpha = 0.8f), bg.copy(alpha = 0.95f)))),
            )
        }
        CompositionLocalProvider(LocalHaze provides haze) {
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { top = it.height }) { topBar() }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { bottom = it.height }) { bottomBar() }
        }
    }
}

/**
 * A cover request with a fixed size and memory-cache key, shared by the player, the mini player and the backdrop.
 * The fixed size lets an already-cached cover appear on the very first frame (otherwise the size is only known
 * after layout, which leaves a blank frame), and [previous] stays on screen until the new cover is ready.
 */
fun coverRequest(context: Context, uri: Uri?, previous: Uri? = null): ImageRequest = ImageRequest.Builder(context)
    .data(uri)
    .size(1080)
    .memoryCacheKey(uri?.let { "cover:$it" })
    .apply { if (previous != null && previous != uri) placeholderMemoryCacheKey("cover:$previous") }
    .crossfade(220)
    .build()

/** [coverRequest] that remembers the last cover shown here, so a song change cross-fades instead of flashing. */
@Composable
fun rememberCoverRequest(uri: Uri?): ImageRequest {
    val context = LocalContext.current
    val last = remember { arrayOfNulls<Uri>(1) } // a plain holder: updating it must not cause another recomposition
    val request = remember(uri) { coverRequest(context, uri, last[0]) }
    SideEffect { last[0] = uri }
    return request
}

/** Warms the memory cache with upcoming covers, so swiping to the next song lands on a ready picture. */
fun preloadCovers(context: Context, uris: List<Uri>) = uris.forEach { context.imageLoader.enqueue(coverRequest(context, it)) }

/** Screen background: blurred artwork, the user's picture, or a soft aurora built from the theme and song colors. */
@Composable
fun Backdrop(vm: MainViewModel, art: Uri? = null) {
    val t = vm.theme
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize().background(bg)) {
        when {
            art != null -> {
                AsyncImage(rememberCoverRequest(art), null, Modifier.fillMaxSize().blur(80.dp), contentScale = ContentScale.Crop)
                // Without blur (Android < 12) the cover would be sharp, so cover it more.
                val strong = Build.VERSION.SDK_INT < 31
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            listOf(bg.copy(alpha = if (strong) 0.75f else 0.25f), bg.copy(alpha = if (strong) 0.85f else 0.55f), bg.copy(alpha = 0.92f)),
                        ),
                    ),
                )
            }
            t.bgImage != null -> {
                AsyncImage(Uri.parse(t.bgImage), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(bg.copy(alpha = t.bgDim)))
            }
            else -> Aurora(vm)
        }
    }
}

@Composable
private fun Aurora(vm: MainViewModel) {
    val colors = MaterialTheme.colorScheme
    val glow = rememberArtColor(vm.current?.artUri)
    val strength = if (isDarkUi()) 0.55f else 0.35f
    Canvas(Modifier.fillMaxSize()) {
        val d = size.maxDimension
        blob(colors.primary, Offset(size.width * 0.05f, size.height * 0.05f), d * 0.6f, strength)
        blob(colors.secondary, Offset(size.width * 1.05f, size.height * 0.45f), d * 0.5f, strength * 0.8f)
        blob(glow, Offset(size.width * 0.15f, size.height * 1.0f), d * 0.6f, strength)
    }
}

private fun DrawScope.blob(c: Color, center: Offset, radius: Float, alpha: Float) =
    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = alpha), c.copy(alpha = 0f)), center, radius), radius, center)

/** Average color of the artwork, pushed toward vivid so tints read as color rather than mud. */
internal fun vividColor(bmp: Bitmap): Color {
    val hsv = FloatArray(3)
    AColor.colorToHSV(Bitmap.createScaledBitmap(bmp, 1, 1, true).getPixel(0, 0), hsv)
    if (hsv[1] > 0.08f) hsv[1] = hsv[1].coerceAtLeast(0.55f) // leave near-gray art gray
    hsv[2] = hsv[2].coerceIn(0.5f, 0.9f)
    return Color(AColor.HSVToColor(hsv))
}

@Composable
fun rememberArtColor(uri: Uri?): Color =
    animateColorAsState(rememberCoverColor(uri) ?: MaterialTheme.colorScheme.primary, label = "artColor").value

/**
 * The cover's vivid color, or null without a cover. Keeps the previous song's color until the new one
 * has loaded, so switching songs blends between covers instead of flashing the fallback.
 */
@Composable
fun rememberCoverColor(uri: Uri?): Color? {
    val context = LocalContext.current
    var color by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(uri) {
        if (uri == null) {
            color = null
            return@LaunchedEffect
        }
        val request = ImageRequest.Builder(context).data(uri).size(32).allowHardware(false).build()
        val bmp = (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
        color = bmp?.let { withContext(Dispatchers.Default) { vividColor(it) } }
    }
    return color
}

// Press feedback: scale applies at the start of a modifier chain (so background and glass shrink too),
// the click at the end; they share one interaction source.

class Press(val interaction: MutableInteractionSource, val scale: State<Float>)

@Composable
fun rememberPress(pressedScale: Float = 0.92f): Press {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) pressedScale else 1f, spring(dampingRatio = 0.45f, stiffness = 500f), label = "press")
    return remember(interaction) { Press(interaction, scale) }
}

fun Modifier.pressScale(p: Press) = graphicsLayer { scaleX = p.scale.value; scaleY = p.scale.value }

@Composable
fun Modifier.pressClick(
    p: Press,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null, // long-press menus; a short vibration is played automatically
    onClick: () -> Unit,
) = combinedClickable(
    p.interaction, LocalIndication.current,
    onClickLabel = onClickLabel, role = role,
    onLongClickLabel = if (onLongClick != null) "More options" else null, onLongClick = onLongClick,
    onClick = onClick,
)

/** Icon that pops (scale + fade) when it changes, e.g. play <-> pause. */
@Composable
fun MorphIcon(icon: ImageVector, description: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    // The description sits on the container: AnimatedContent keeps each icon's content from when it first appeared, so
    // a description inside went stale (the playing button announced "Play").
    AnimatedContent(
        icon,
        modifier.semantics { if (description != null) contentDescription = description },
        transitionSpec = { (scaleIn(initialScale = 0.5f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.5f) + fadeOut()) },
        label = "icon",
    ) { Icon(it, null, Modifier.fillMaxSize(), tint = tint) }
}

@Composable
fun GlassIconButton(icon: ImageVector, description: String?, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Color.Unspecified) {
    val press = rememberPress(1.1f) // liquid glass swells under the finger instead of squishing
    Box(
        modifier.pressScale(press).size(46.dp).glass(CircleShape, liveBlur = false).pressClick(press, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = if (tint.isSpecified) tint else LocalContentColor.current)
    }
}

/** Accent-to-secondary gradient pill with a colored glow. */
@Composable
fun GradientButton(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, small: Boolean = false) {
    val c = MaterialTheme.colorScheme
    val press = rememberPress()
    Row(
        modifier
            .pressScale(press)
            .shadow(if (small) 10.dp else 18.dp, CircleShape, ambientColor = c.primary, spotColor = c.primary)
            .clip(CircleShape)
            .background(Brush.horizontalGradient(listOf(c.primary, c.secondary)))
            .pressClick(press, onClick = onClick)
            .padding(horizontal = if (small) 14.dp else 26.dp, vertical = if (small) 8.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(if (small) 18.dp else 24.dp), tint = c.onPrimary)
        Text(
            text, Modifier.padding(start = if (small) 6.dp else 8.dp), color = c.onPrimary,
            style = if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
fun GlassButton(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, small: Boolean = false) {
    val press = rememberPress(1.06f)
    Row(
        modifier.pressScale(press).glass(CircleShape).pressClick(press, onClick = onClick)
            .padding(horizontal = if (small) 14.dp else 22.dp, vertical = if (small) 8.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(if (small) 18.dp else 24.dp))
        Text(
            text, Modifier.padding(start = if (small) 6.dp else 8.dp),
            style = if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
        )
    }
}

/** Round gradient play/pause button with a glow. */
@Composable
fun GradientCircleButton(icon: ImageVector, description: String, onClick: () -> Unit, size: Dp, iconSize: Dp = size / 2) {
    val c = MaterialTheme.colorScheme
    val press = rememberPress(0.86f)
    Box(
        Modifier.pressScale(press)
            .size(size)
            .shadow(size / 4, CircleShape, ambientColor = c.primary, spotColor = c.primary)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(c.primary, c.secondary)))
            .pressClick(press, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        MorphIcon(icon, description, Modifier.size(iconSize), tint = c.onPrimary)
    }
}

/**
 * The cover carousel: the previous, current and next songs sit side by side, so dragging reveals the neighbour
 * under your finger and letting go lands on a cover that's already on screen (no blank gap while the player
 * switches). Settling on a neighbour plays it; a song change from the buttons or the end of a song slides the
 * carousel the same way. Pages are keyed by queue position, so the view stays put when the window moves on.
 */
@Composable
fun SongCarousel(
    vm: MainViewModel,
    modifier: Modifier = Modifier,
    tilt: Boolean = true,
    spacing: Dp = 24.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable (Song) -> Unit,
) {
    val window = listOfNotNull(vm.previousEntry, vm.queue.getOrNull(0), vm.queue.getOrNull(1))
    if (window.isEmpty()) return
    val currentPage = window.indexOfFirst { it.index == vm.currentIndex }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = currentPage) { window.size }
    val latest by rememberUpdatedState(window)

    // Swiped onto a neighbour: play it (keeps playing or paused, as it was). Only a finger swipe counts: when the song
    // changes another way the window of covers shifts and the pager moves its page to keep the same cover, and
    // treating that as a swipe seeked straight back to the old song (Next appeared to just restart it).
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    var swiped by remember { mutableStateOf(false) }
    LaunchedEffect(dragged) { if (dragged) swiped = true }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage to pager.isScrollInProgress }.collect { (page, scrolling) ->
            if (scrolling || !swiped) return@collect
            swiped = false
            val entry = latest.getOrNull(page) ?: return@collect
            if (entry.index != vm.currentIndex) vm.seekToQueueItem(entry.index)
        }
    }
    // The song changed some other way: slide to it, once any slide or swipe under way has finished (skipping it
    // instead left the carousel on the old song after two quick changes).
    LaunchedEffect(vm.currentIndex) {
        snapshotFlow { pager.isScrollInProgress }.first { !it }
        val target = latest.indexOfFirst { it.index == vm.currentIndex }
        if (target >= 0 && (target != pager.currentPage || pager.currentPageOffsetFraction != 0f)) pager.animateScrollToPage(target)
    }
    // A slide cut short (the song changed again mid-way) can stop between two covers; currentPage rounds that off,
    // so nothing above notices. Straighten it onto the nearest cover.
    LaunchedEffect(pager) {
        snapshotFlow { pager.isScrollInProgress }.collect { scrolling ->
            if (!scrolling && abs(pager.currentPageOffsetFraction) > 0.001f) launch { pager.animateScrollToPage(pager.currentPage) }
        }
    }

    HorizontalPager(
        pager,
        modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction("Next song") { vm.next(); true },
                CustomAccessibilityAction("Previous song") { vm.previous(); true },
            )
        },
        pageSpacing = spacing,
        contentPadding = contentPadding,
        beyondViewportPageCount = 1, // neighbours are composed (and their covers loaded) before they're revealed
        key = { latest.getOrNull(it)?.index ?: it },
    ) { page ->
        val song = window.getOrNull(page)?.song ?: return@HorizontalPager
        Box(
            Modifier.graphicsLayer {
                val d = (pager.currentPage - page) + pager.currentPageOffsetFraction
                val f = abs(d).coerceIn(0f, 1f)
                scaleX = 1f - f * 0.1f
                scaleY = scaleX
                alpha = 1f - f * 0.5f
                if (tilt) rotationZ = d * 6f
            },
        ) { content(song) }
    }
}

/** Drag a full-screen page down to close it, like a sheet; let go early and it springs back. */
@Composable
fun Modifier.swipeDownToClose(onClose: () -> Unit): Modifier {
    var offset by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableIntStateOf(1) }
    return onSizeChanged { height = it.height }
        .graphicsLayer {
            translationY = offset
            val shrink = 1f - 0.06f * (offset / height).coerceIn(0f, 1f) // recedes a little as it goes, like iOS
            scaleX = shrink
            scaleY = shrink
        }
        .draggable(
            rememberDraggableState { delta -> offset = (offset + delta).coerceAtLeast(0f) },
            Orientation.Vertical,
            onDragStopped = { velocity ->
                if (offset > height * 0.2f || velocity > 2000f) onClose()
                else androidx.compose.animation.core.animate(offset, 0f, animationSpec = spring(dampingRatio = 0.85f)) { v, _ -> offset = v }
            },
        )
}

/**
 * A dialog on a pane of liquid glass, matching the bars: the app behind is blurred (Android 12+; just dimmed on older
 * phones) and the pane springs in.
 */
@Composable
fun GlassDialog(
    title: String,
    onDismiss: () -> Unit,
    buttons: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        val context = androidx.compose.ui.platform.LocalContext.current
        // Cross-window blur can be off (battery saver, older GPUs, Android 11 and below); the pane is then nearly opaque.
        val blurred = Build.VERSION.SDK_INT >= 31 && context.getSystemService(android.view.WindowManager::class.java).isCrossWindowBlurEnabled
        SideEffect {
            window?.setDimAmount(if (blurred) 0.25f else 0.5f)
            if (blurred && window != null) {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.also { it.blurBehindRadius = 60 }
            }
        }
        val appear = remember { Animatable(0.88f) }
        LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 420f)) }
        // The bars' live blur samples the screen they sit on; a dialog is its own window, so it gets the plain pane.
        CompositionLocalProvider(LocalHaze provides null) {
            Column(
                Modifier.padding(24.dp).widthIn(max = 440.dp).fillMaxWidth()
                    .graphicsLayer {
                        scaleX = appear.value
                        scaleY = appear.value
                        alpha = ((appear.value - 0.88f) / 0.12f).coerceIn(0f, 1f)
                    }
                    .solidGlass(RoundedCornerShape(36.dp), opacity = if (blurred) 0.62f else 0.95f)
                    .verticalScroll(rememberScrollState()) // tall content, or the keyboard up, still fits
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                content()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), content = buttons)
            }
        }
    }
}

/** A rounded, glassy text field for dialogs; focuses itself (keyboard up) when [autoFocus]. */
@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = false,
    singleLine: Boolean = true,
    label: String? = null,
    onDone: () -> Unit = {},
) {
    val dark = isDarkUi()
    val c = MaterialTheme.colorScheme
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
    androidx.compose.material3.OutlinedTextField(
        value, onValueChange,
        modifier.fillMaxWidth().focusRequester(focus),
        singleLine = singleLine,
        label = label?.let { { Text(it) } },
        placeholder = { Text(placeholder) },
        shape = RoundedCornerShape(20.dp),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
            imeAction = if (singleLine) androidx.compose.ui.text.input.ImeAction.Done else androidx.compose.ui.text.input.ImeAction.Default,
        ),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone() }),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Color.White.copy(alpha = if (dark) 0.08f else 0.55f),
            unfocusedContainerColor = Color.White.copy(alpha = if (dark) 0.05f else 0.4f),
            focusedBorderColor = c.primary,
            unfocusedBorderColor = (if (dark) Color.White else Color.Black).copy(alpha = 0.16f),
            cursorColor = c.primary,
        ),
    )
}

/** A tappable frosted row inside a glass dialog (a playlist to add to, a timer length). */
@Composable
fun GlassChoice(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) {
    val press = rememberPress(0.97f)
    Row(
        modifier.pressScale(press).frost(RoundedCornerShape(18.dp)).pressClick(press, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Text(text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
    }
}

/**
 * Glass that has nothing to blur behind it (a dialog in its own window, a bar floating inside the blurred content):
 * a nearly solid pane, faintly tinted, with the same rim and sheen, so text over it stays readable.
 */
@Composable
fun Modifier.solidGlass(shape: Shape, tint: Color = Color.Unspecified, opacity: Float = 0.95f): Modifier {
    val dark = isDarkUi()
    val bg = MaterialTheme.colorScheme.background.copy(alpha = opacity)
    val fill = if (tint.isSpecified) tint.copy(alpha = 0.16f).compositeOver(bg) else bg
    return clip(shape).background(fill).sheen(shape, dark).border(1.dp, rim(dark), shape)
}

/**
 * The app's pop-up menu (⋮, sort, queue options): a rounded, faintly tinted glass pane with the rim light, in place
 * of Material's flat grey menu. Takes the usual DropdownMenuItem rows.
 */
@Composable
fun GlassMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    androidx.compose.material3.DropdownMenu(
        expanded, onDismissRequest,
        shape = RoundedCornerShape(24.dp),
        containerColor = c.primary.copy(alpha = 0.12f).compositeOver(c.background.copy(alpha = 0.97f)),
        tonalElevation = 0.dp,
        shadowElevation = 18.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, rim(isDarkUi())),
        content = content,
    )
}

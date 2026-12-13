package com.example.musicplayer

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import coil.compose.AsyncImage
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import android.graphics.Color as AColor

private enum class ColorSlot { Accent, Secondary, Background }

/** The main settings menu, opened from the gear next to the search bar. */
@Composable
fun SettingsMenu(vm: MainViewModel, push: (Route) -> Unit, back: () -> Unit, scroll: ScrollState) {
    val t = vm.theme
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "" }
    SettingsScreen(vm, "Settings", back, scroll = scroll) {
        Section("Appearance") {
            SettingRow(
                Icons.Default.AutoAwesome, "Colors from song cover", "Accent and background follow the playing song's artwork",
                toggled = t.dynamicColors,
            ) { vm.updateTheme(t.copy(dynamicColors = !t.dynamicColors)) }
            SettingRow(
                Icons.Default.BlurOn, "Glass blur", "Live blur behind the bars. Turn off for smoother scrolling",
                toggled = t.blur,
            ) { vm.updateTheme(t.copy(blur = !t.blur)) }
            SettingRow(Icons.Default.Palette, "Theme", "Colors, font, light or dark, background picture") { push(Route.Theme) }
            // Re-checked on return from Android's settings, where the permission is granted.
            var canOverlay by remember { mutableStateOf(android.provider.Settings.canDrawOverlays(context)) }
            androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                canOverlay = android.provider.Settings.canDrawOverlays(context)
                if (vm.island) Island.refresh(context)
            }
            SettingRow(
                Icons.Default.Smartphone, "Dynamic island",
                if (vm.island && !canOverlay) "Tap to allow \"Display over other apps\" so it can show"
                else "A pill around the camera while music plays in other apps: tap to expand, swipe to skip, swipe up to hide",
                toggled = vm.island && canOverlay,
            ) {
                if (!canOverlay) {
                    vm.updateIsland(true)
                    context.startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                    )
                } else vm.updateIsland(!vm.island)
            }
            if (vm.island) SettingRow(
                Icons.Default.TouchApp, "Island around the camera",
                if (Island.service != null) "On: it sits over the status bar and takes taps there"
                else "Turn on \"Iris island\" in Accessibility (Installed apps) so it can wrap the camera; otherwise it sits just below the status bar",
                toggled = Island.service != null,
            ) {
                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        Section("Sound") {
            SettingRow(Icons.Default.GraphicEq, "Sound & equalizer", "Equalizer, bass boost, stereo widening, fades") { push(Route.Equalizer) }
        }
        Section("Library") {
            SettingRow(
                Icons.Default.Lyrics, "Download lyrics automatically",
                "Finds lyrics online for songs you play, when connected. Sends only the song's title, artist and length to lrclib.net",
                toggled = vm.autoLyrics,
            ) { vm.updateAutoLyrics(!vm.autoLyrics) }
            val job by vm.lyricsJob.collectAsState(initial = null)
            val running = job?.state == WorkInfo.State.RUNNING || job?.state == WorkInfo.State.ENQUEUED
            val progress = job?.progress
            SettingRow(
                Icons.Default.CloudDownload,
                if (running) "Downloading lyrics… (tap to stop)" else "Download lyrics for all songs",
                when {
                    job?.state == WorkInfo.State.RUNNING && progress != null ->
                        "${progress.getInt(LyricsWorker.KEY_DONE, 0)} of ${progress.getInt(LyricsWorker.KEY_TOTAL, 0)} checked, " +
                            "${progress.getInt(LyricsWorker.KEY_FOUND, 0)} found. Keeps going with the app closed"
                    running -> "Waiting for an internet connection"
                    job?.state == WorkInfo.State.SUCCEEDED ->
                        "Done: found ${job?.outputData?.getInt(LyricsWorker.KEY_FOUND, 0)} of ${job?.outputData?.getInt(LyricsWorker.KEY_TOTAL, 0)}. Tap to check again"
                    else -> "Looks up every song without lyrics in the background, about one per second"
                },
            ) { if (running) vm.stopLyricsDownload() else vm.downloadAllLyrics() }
            SettingRow(
                Icons.Default.AutoFixHigh, "Tidy up song titles",
                "\"Artist - Song (Official Video) | HD\" shows as \"Song\" by \"Artist\". Your own edits always win",
                toggled = vm.tidyTitles,
            ) { vm.updateTidyTitles(!vm.tidyTitles) }
            SettingRow(Icons.Default.VisibilityOff, "Hidden songs & folders", "Voice notes, ringtones and anything else you've hidden") { push(Route.Hidden) }
            SettingRow(Icons.Default.ContentCopy, "Find duplicates", "Songs you have more than one copy of; keep one, hide the rest") { push(Route.Duplicates) }
            SettingRow(Icons.Default.Insights, "Your listening", "Top songs, artists and genres, and how long you've listened") { push(Route.Stats) }
            SettingRow(Icons.Default.Refresh, "Rescan library", "${vm.songs.size} songs on this device") { vm.rescan() }
        }
        Section("Backup") {
            var confirmRestore by remember { mutableStateOf<Uri?>(null) }
            val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::exportBackup) }
            val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { confirmRestore = it }
            SettingRow(
                Icons.Default.Backup, "Back up",
                "Saves playlists, favorites, lyrics, play history, edits and settings to one file. Keep it somewhere safe, like Google Drive",
            ) { saver.launch("iris-backup-${java.time.LocalDate.now()}.json") }
            SettingRow(Icons.Default.Restore, "Restore from backup", "Works on a new phone too: songs are matched by title and artist") {
                opener.launch(arrayOf("application/json", "application/octet-stream", "text/*"))
            }
            confirmRestore?.let { uri ->
                GlassDialog(
                    "Restore this backup?", { confirmRestore = null },
                    buttons = { DialogButtons("Restore", true, { confirmRestore = null }, { confirmRestore = null; vm.restoreBackup(uri) }, Icons.Default.Restore) },
                ) {
                    Text(
                        "Your current playlists, lyrics, history and settings are replaced by the ones in the backup.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Section("About") {
            SettingRow(
                Icons.Default.Info, "Iris $version",
                "Fonts: Outfit, Sora, Space Grotesk and Manrope, under the SIL Open Font License",
                onClick = null,
            )
        }
    }
}

/** Icon tile, title and subtitle; a chevron for navigation, a switch when [toggled] is set, nothing when not clickable. */
@Composable
private fun SettingRow(icon: ImageVector, title: String, subtitle: String, toggled: Boolean? = null, onClick: (() -> Unit)?) {
    val c = MaterialTheme.colorScheme
    val press = rememberPress(0.97f)
    val action = when {
        onClick == null -> Modifier
        toggled != null -> Modifier.toggleable(toggled, press.interaction, LocalIndication.current, role = Role.Switch) { onClick() }
        else -> Modifier.pressClick(press, role = Role.Button, onClick = onClick)
    }
    Row(
        Modifier.pressScale(press).fillMaxWidth().clip(RoundedCornerShape(16.dp)).then(action).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(c.primary, c.secondary))),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = c.onPrimary) }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        when {
            toggled != null -> Switch(toggled, onCheckedChange = null)
            onClick != null -> Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsScreen(
    vm: MainViewModel,
    title: String,
    back: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassScreen(
        backdrop = { Backdrop(vm) },
        topBar = {
            Row(
                Modifier.fillMaxWidth()
                    .glass(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                    .statusBarsPadding()
                    .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Text(title, Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.headlineMedium)
                actions()
            }
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(scroll)
                .padding(top = pad.calculateTopPadding() + 16.dp, start = 16.dp, end = 16.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().frost(RoundedCornerShape(28.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
fun ThemeScreen(vm: MainViewModel, back: () -> Unit) {
    val t = vm.theme
    var picking by remember { mutableStateOf<ColorSlot?>(null) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::setBackgroundImage) }
    SettingsScreen(vm, "Theme", back, actions = { TextButton({ vm.updateTheme(ThemeSettings()) }) { Text("Reset") } }) {
        Section("Mode") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("System", "Light", "Dark").forEachIndexed { i, label ->
                    FilterChip(t.mode == i, { vm.updateTheme(t.copy(mode = i)) }, { Text(label) }, shape = CircleShape)
                }
            }
        }
        Section("Font") {
            LazyRow(state = chipRowState(FONTS.keys.indexOf(t.font).coerceAtLeast(0)), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(FONTS.entries.toList()) { (key, name) ->
                    FilterChip(
                        t.font == key, { vm.updateTheme(t.copy(font = key)) },
                        { Text(name, fontFamily = fontFamily(key)) }, shape = CircleShape,
                    )
                }
            }
            Text(
                "\"Phone's font\" follows your system font setting; the others are built into Iris.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Section("Colors") {
            SettingRow(
                Icons.Default.AutoAwesome, "Colors from song cover", "Accent and background follow the playing song's artwork",
                toggled = t.dynamicColors,
            ) { vm.updateTheme(t.copy(dynamicColors = !t.dynamicColors)) }
            if (t.dynamicColors) Text(
                "The colors below are used when nothing is playing, or when you turn this off.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ColorRow("Accent", t.accent) { picking = ColorSlot.Accent }
            ColorRow("Secondary", t.secondary) { picking = ColorSlot.Secondary }
            ColorRow("Background", t.background.takeIf { it != 0 }, onClear = { vm.updateTheme(t.copy(background = 0)) }) {
                picking = ColorSlot.Background
            }
        }
        Section("Background picture") {
            t.bgImage?.let {
                AsyncImage(
                    Uri.parse(it), "Background picture preview",
                    Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(20.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GradientButton(if (t.bgImage == null) "Choose picture" else "Change", Icons.Default.Image, { imagePicker.launch(arrayOf("image/*")) })
                if (t.bgImage != null) GlassButton("Remove", Icons.Default.Palette, { vm.setBackgroundImage(null) })
            }
            if (t.bgImage != null) {
                Text("Dimming: ${(t.bgDim * 100).roundToInt()}%")
                Slider(t.bgDim, { vm.updateTheme(t.copy(bgDim = it)) }, valueRange = 0f..0.95f)
            } else {
                Text(
                    "Without a picture, the background glows with your colors and the playing song's artwork.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Section("Preview") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                GradientButton("Play", Icons.Default.Palette, {})
                GlassButton("Glass", Icons.Default.Image, {})
                Switch(true, {})
            }
        }
    }
    picking?.let { slot ->
        val initial = when (slot) {
            ColorSlot.Accent -> t.accent
            ColorSlot.Secondary -> t.secondary
            ColorSlot.Background -> t.background.takeIf { it != 0 } ?: MaterialTheme.colorScheme.background.toArgb()
        }
        ColorPickerDialog(initial, { picking = null }) { c ->
            vm.updateTheme(
                when (slot) {
                    ColorSlot.Accent -> t.copy(accent = c)
                    ColorSlot.Secondary -> t.copy(secondary = c)
                    ColorSlot.Background -> t.copy(background = c)
                },
            )
            picking = null
        }
    }
}

@Composable
private fun ColorRow(label: String, color: Int?, onClear: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Swatch(color?.let { Color(it) } ?: MaterialTheme.colorScheme.background)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(
                color?.let { "#%06X".format(it and 0xFFFFFF) } ?: "Default",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onClear != null && color != null) TextButton(onClear) { Text("Default") }
    }
}

@Composable
private fun Swatch(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(40.dp).clip(CircleShape).background(color).border(2.dp, Color.White.copy(alpha = 0.4f), CircleShape))
}

private val presets = listOf(
    0xFF8B5CF6, 0xFF06B6D4, 0xFFEC4899, 0xFFF43F5E, 0xFFF97316, 0xFFFACC15,
    0xFF22C55E, 0xFF14B8A6, 0xFF3B82F6, 0xFF6366F1, 0xFF0A0A12, 0xFFFFFFFF,
).map { it.toInt() }

private fun toHsv(color: Int) = FloatArray(3).also { AColor.colorToHSV(color, it) }.toList()

@Composable
private fun ColorPickerDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    var hsv by remember { mutableStateOf(toHsv(initial)) }
    val argb = AColor.HSVToColor(hsv.toFloatArray())
    GlassDialog("Pick a color", onDismiss, buttons = { DialogButtons("Apply", true, onDismiss, { onPick(argb) }) }) {
        Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(18.dp)).background(Color(argb)))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(presets) { c -> Swatch(Color(c), Modifier.clickable { hsv = toHsv(c) }) }
        }
        Column {
            listOf("Hue" to 360f, "Saturation" to 1f, "Brightness" to 1f).forEachIndexed { i, (label, max) ->
                Text(label, style = MaterialTheme.typography.labelMedium)
                Slider(hsv[i], { v -> hsv = hsv.toMutableList().also { it[i] = v } }, valueRange = 0f..max)
            }
        }
    }
}

private fun freqLabel(milliHz: Int) = (milliHz / 1000).let { if (it >= 1000) "%.1fk".format(it / 1000f) else "$it" }


/** Equalizer, effects and transitions. */
@Composable
fun EqualizerScreen(vm: MainViewModel, back: () -> Unit) {
    SettingsScreen(vm, "Sound", back) {
        val eq = Audio.equalizer
        if (eq == null) {
            Section("Equalizer") { Text("The equalizer isn't available right now. Play a song and try again.") }
        } else {
            EqualizerSections(eq)
        }
        Section("Effects") {
            var bass by remember { mutableFloatStateOf(Audio.bass().toFloat()) }
            var wide by remember { mutableFloatStateOf(Audio.virtualizerStrength().toFloat()) }
            EffectSlider("Bass boost", bass, Audio.bassBoost != null) { bass = it; Audio.setBass(it.roundToInt()) }
            EffectSlider("Stereo widening", wide, Audio.virtualizer != null) { wide = it; Audio.setVirtualizer(it.roundToInt()) }
        }
        Section("Playback") {
            var fade by remember { mutableFloatStateOf(Audio.crossfadeMs / 1000f) }
            Text(if (fade < 1f) "Crossfade: off" else "Crossfade: ${fade.roundToInt()} s", style = MaterialTheme.typography.titleSmall)
            Slider(fade, { fade = it.roundToInt().toFloat(); Audio.setCrossfade(fade.roundToInt() * 1000) }, valueRange = 0f..12f, steps = 11)
            Text(
                "The next song starts while the current one fades out. Off, songs play gaplessly, so albums that " +
                    "flow from track to track play without a gap.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SettingRow(
                Icons.Default.Equalizer, "Volume levelling",
                if (Audio.levellingSupported) "Evens out loud and quiet songs as they play" else "Needs Android 9 or newer",
                toggled = Audio.levelling,
                onClick = if (Audio.levellingSupported) ({ Audio.changeLevelling(!Audio.levelling) }) else null,
            )
            SettingRow(
                Icons.Default.FastForward, "Skip silence",
                "Skips quiet stretches, like the silent start and end of many downloads",
                toggled = Audio.skipSilence,
            ) { Audio.changeSkipSilence(!Audio.skipSilence) }
            SettingRow(
                Icons.Default.Headphones, "Play when headphones connect",
                "Resumes when you plug in headphones or a Bluetooth headset connects, while Iris is running",
                toggled = Audio.playOnConnect,
            ) { Audio.changePlayOnConnect(!Audio.playOnConnect) }
            SettingRow(
                Icons.Default.Shuffle, "Smart shuffle",
                "Favorites and songs you play often come up sooner, and the same artist rarely plays twice in a row",
                toggled = Audio.smartShuffle,
            ) { Audio.changeSmartShuffle(!Audio.smartShuffle) }
        }
    }
}

@Composable
private fun EffectSlider(label: String, value: Float, available: Boolean, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Text(
            if (available) "${(value / 10).roundToInt()}%" else "Not supported on this phone",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Slider(value, onChange, enabled = available, valueRange = 0f..1000f)
}

@Composable
private fun EqualizerSections(eq: android.media.audiofx.Equalizer) {
    val bands = remember { (0 until eq.numberOfBands).map { it.toShort() } }
    val freqs = remember { bands.map { freqLabel(eq.getCenterFreq(it)) } }
    val range = remember { eq.bandLevelRange.let { it[0].toFloat()..it[1].toFloat() } }
    val presetNames = remember { (0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) } }
    val levels = remember { bands.map { eq.getBandLevel(it).toFloat() }.toMutableStateList() }
    var enabled by remember { mutableStateOf(eq.enabled) }

    fun applyLevels(read: (Short) -> Float) {
        bands.forEach { b -> levels[b.toInt()] = read(b) }
        Audio.saveEq()
    }

    Section("Equalizer") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (enabled) "On" else "Off", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Switch(enabled, {
                runCatching { eq.enabled = it }
                enabled = eq.enabled
                Audio.saveEq()
            })
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                AssistChip({
                    bands.forEach { runCatching { eq.setBandLevel(it, 0) } }
                    applyLevels { 0f }
                }, { Text("Flat") }, shape = CircleShape)
            }
            itemsIndexed(presetNames) { i, name ->
                AssistChip({
                    runCatching { eq.usePreset(i.toShort()) }
                    applyLevels { b -> runCatching { eq.getBandLevel(b).toFloat() }.getOrDefault(0f) }
                }, { Text(name) }, shape = CircleShape)
            }
        }
        Row(Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f)) {
            bands.forEach { b ->
                val i = b.toInt()
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("%+.0f".format(levels[i] / 100), style = MaterialTheme.typography.labelMedium)
                    VerticalSlider(
                        levels[i], range, enabled, "${freqs[i]} Hz",
                        onChange = {
                            levels[i] = it
                            runCatching { eq.setBandLevel(b, it.roundToInt().toShort()) }
                        },
                        onDone = Audio::saveEq,
                        modifier = Modifier.padding(vertical = 14.dp).height(240.dp).fillMaxWidth(),
                    )
                    Text(freqs[i], style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text(
            if (enabled) "dB per band, frequencies in Hz" else "Turn the equalizer on to apply the bands.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}


/** Glass track filled with the accent gradient from 0 dB to the knob; drag or tap to set. */
@Composable
private fun VerticalSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    label: String,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val span = range.endInclusive - range.start
    fun valueAt(y: Float, height: Int) = range.start + (1f - (y / height).coerceIn(0f, 1f)) * span
    Canvas(
        modifier
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                if (enabled) setProgress { change(it.coerceIn(range)); done(); true }
            }
            .pointerInput(enabled) {
                if (enabled) detectVerticalDragGestures(
                    onDragStart = { change(valueAt(it.y, size.height)) },
                    onDragEnd = { done() },
                    onDragCancel = { done() },
                ) { p, _ ->
                    p.consume()
                    change(valueAt(p.position.y, size.height))
                }
            }
            .pointerInput(enabled) {
                if (enabled) detectTapGestures { change(valueAt(it.y, size.height)); done() }
            },
    ) {
        val w = 10.dp.toPx()
        val x = size.width / 2
        val corner = CornerRadius(w / 2)
        fun yOf(v: Float) = size.height * (1f - (v - range.start) / span)
        drawRoundRect(Color.White.copy(alpha = 0.12f), Offset(x - w / 2, 0f), Size(w, size.height), corner)
        val zero = yOf(0f.coerceIn(range))
        val knob = yOf(value.coerceIn(range))
        drawRoundRect(
            Brush.verticalGradient(listOf(c.primary, c.secondary)),
            Offset(x - w / 2, min(zero, knob)), Size(w, abs(zero - knob)), corner,
        )
        drawCircle(c.primary.copy(alpha = 0.35f), 18.dp.toPx(), Offset(x, knob))
        drawCircle(Color.White, 11.dp.toPx(), Offset(x, knob))
        drawCircle(c.primary, 6.dp.toPx(), Offset(x, knob))
    }
}

private enum class Period(val label: String, val days: Long?) { Week("This week", 7), Month("This month", 30), Year("This year", 365), All("All time", null) }

@Composable
fun StatsScreen(vm: MainViewModel, back: () -> Unit) {
    var period by remember { mutableStateOf(Period.Month) }
    val stats = remember(period, vm.byId) {
        vm.listening(period.days?.let { System.currentTimeMillis() - it * 24 * 60 * 60 * 1000 } ?: 0)
    }
    val c = MaterialTheme.colorScheme
    SettingsScreen(vm, "Your listening", back) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Period.entries.toList()) { p -> FilterChip(period == p, { period = p }, { Text(p.label) }, shape = CircleShape) }
        }
        Section("Overview") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                val time = if (stats.minutes >= 60) "${stats.minutes / 60} h ${stats.minutes % 60} m" else "${stats.minutes} min"
                BigNumber(stats.plays.toString(), "plays")
                BigNumber(time, "listened")
                BigNumber(stats.distinctSongs.toString(), "songs")
            }
        }
        if (stats.plays == 0) {
            Text(
                "Nothing played in this period yet. Your history starts with this version of the app.",
                style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
            )
            return@SettingsScreen
        }
        Section("Top songs") {
            stats.topSongs.forEachIndexed { i, (s, n) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", Modifier.width(28.dp), style = MaterialTheme.typography.titleMedium, color = c.primary)
                    Art(s.artUri, Modifier.size(46.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Text(s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    Text("$n×", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
                }
            }
        }
        if (stats.topArtists.isNotEmpty()) Section("Top artists") { Bars(stats.topArtists) }
        if (stats.topGenres.isNotEmpty()) Section("Top genres") { Bars(stats.topGenres) }
        Text(
            "Listening time counts each play as the whole song, so it's an estimate.",
            style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
        )
    }
}

@Composable
private fun BigNumber(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Horizontal bars, longest = most plays. */
@Composable
private fun Bars(rows: List<Pair<String, Int>>) {
    val c = MaterialTheme.colorScheme
    val max = rows.maxOf { it.second }.coerceAtLeast(1)
    rows.forEach { (name, n) ->
        Column {
            Row {
                Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text("$n plays", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
            }
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(c.onSurface.copy(alpha = 0.08f))) {
                Box(Modifier.fillMaxWidth(n.toFloat() / max).fillMaxHeight().clip(CircleShape).background(Brush.horizontalGradient(listOf(c.primary, c.secondary))))
            }
        }
    }
}

@Composable
fun HiddenScreen(vm: MainViewModel, back: () -> Unit) {
    val folders = vm.hiddenFolders.sorted()
    val songs = vm.hiddenSongs
    val c = MaterialTheme.colorScheme
    SettingsScreen(vm, "Hidden", back) {
        if (folders.isEmpty() && songs.isEmpty()) {
            Section("Nothing hidden") {
                Text(
                    "Long-press a song and choose \"Hide this song\", or hide its whole folder, such as voice notes or ringtones. " +
                        "Hidden songs stay on your phone; they just don't show up in Iris.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (folders.isNotEmpty()) Section("Folders") {
            folders.forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.FolderOff, null, tint = c.onSurfaceVariant)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(f.substringAfterLast('/').ifEmpty { f }, style = MaterialTheme.typography.titleSmall)
                        Text(f, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton({ vm.unhideFolder(f) }) { Text("Show") }
                }
            }
        }
        if (songs.isNotEmpty()) Section("Songs") {
            songs.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Art(s.artUri, Modifier.size(44.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Text(s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    TextButton({ vm.unhideSong(s) }) { Text("Show") }
                }
            }
        }
    }
}

@Composable
fun DuplicatesScreen(vm: MainViewModel, back: () -> Unit) {
    val groups = remember(vm.songs) { duplicateGroups(vm.songs) }
    val c = MaterialTheme.colorScheme
    SettingsScreen(vm, "Duplicates", back, actions = {
        if (groups.isNotEmpty()) TextButton({ vm.hideAll(groups.flatMap { it.drop(1) }) }) { Text("Hide all extras") }
    }) {
        if (groups.isEmpty()) {
            Section("No duplicates") { Text("Every song in your library appears once.", style = MaterialTheme.typography.bodyMedium) }
            return@SettingsScreen
        }
        Text(
            "${groups.size} songs have more than one copy. Tap Keep on the one you want; the others are hidden, not deleted. " +
                "\"Hide all extras\" keeps the longest copy of each.",
            style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
        )
        groups.forEach { group ->
            Section("${group.first().title} · ${group.first().artist}") {
                group.forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Art(s.artUri, Modifier.size(44.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(s.album, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                            Text(
                                formatTime(s.durationMs) + if (s.folder.isNotBlank()) " · ${s.folder}" else "",
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                            )
                        }
                        if (i == 0) Text("longest", style = MaterialTheme.typography.labelSmall, color = c.primary)
                        TextButton({ vm.keepOnly(s, group) }) { Text("Keep") }
                    }
                }
            }
        }
    }
}

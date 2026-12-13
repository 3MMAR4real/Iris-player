package com.example.musicplayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val audioPermission =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    private val permissions =
        if (Build.VERSION.SDK_INT >= 33) arrayOf(audioPermission, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(audioPermission)

    private fun hasAudioPermission() = ContextCompat.checkSelfPermission(this, audioPermission) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val cover = if (vm.theme.dynamicColors) rememberCoverColor(vm.current?.artUri) else null
            AppTheme(vm.theme, cover) {
                var granted by remember { mutableStateOf(hasAudioPermission()) }
                val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                    granted = hasAudioPermission()
                }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = hasAudioPermission() } // back from app settings
                LaunchedEffect(granted) {
                    if (!granted) launcher.launch(permissions) else if (vm.songs.isEmpty()) vm.loadLibrary()
                }
                if (granted) App(vm) else PermissionScreen(
                    onGrant = { launcher.launch(permissions) },
                    onSettings = {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Island.appVisible = true
        Island.refresh(this)
    }

    override fun onStop() {
        super.onStop()
        Island.appVisible = false
        Island.refresh(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** A home screen shortcut or the tile, or a playlist file opened or shared from another app. */
    private fun handleIntent(intent: Intent) {
        if (intent.action in setOf(SHORTCUT_SHUFFLE, SHORTCUT_RESUME, SHORTCUT_FAVORITES)) return vm.shortcut(intent.action!!)
        if (intent.action != Intent.ACTION_VIEW && intent.action != Intent.ACTION_SEND) return
        val uri = intent.data ?: IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: return
        vm.importPlaylist(uri)
    }
}

private fun contentOn(c: Color) = if (c.luminance() > 0.5f) Color.Black else Color.White

/**
 * Accent and secondary from a cover color, kept readable as text on the background. Black-and-white covers
 * give a clean monochrome theme instead of a muddy mid-grey that disappears on dark glass.
 */
internal fun coverAccents(cover: Color, dark: Boolean): Pair<Color, Color> {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(cover.toArgb(), hsv)
    if (hsv[1] < 0.12f) {
        return if (dark) Color(0xFFECECEC) to Color(0xFFA8A8B0) else Color(0xFF1E1E24) to Color(0xFF55555E)
    }
    var accent = cover
    repeat(8) {
        if (dark && accent.luminance() < 0.2f) accent = lerp(accent, Color.White, 0.15f)
        if (!dark && accent.luminance() > 0.35f) accent = lerp(accent, Color.Black, 0.15f)
    }
    return accent to shiftHue(accent, 40f)
}

private fun shiftHue(c: Color, degrees: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    hsv[0] = (hsv[0] + degrees + 360f) % 360f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** Built-in fonts (keys are stored in settings); "system" follows the phone's font setting. */
val FONTS = linkedMapOf("outfit" to "Outfit", "sora" to "Sora", "space_grotesk" to "Space Grotesk", "manrope" to "Manrope", "system" to "Phone's font")

/** The bundled fonts are variable, so one file yields every weight the app uses. */
@OptIn(ExperimentalTextApi::class)
private fun variableFont(res: Int) = FontFamily(
    listOf(400, 500, 600, 700, 800).map { w ->
        Font(res, weight = FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

fun fontFamily(key: String): FontFamily = when (key) {
    "outfit" -> variableFont(R.font.outfit)
    "sora" -> variableFont(R.font.sora)
    "space_grotesk" -> variableFont(R.font.space_grotesk)
    "manrope" -> variableFont(R.font.manrope)
    else -> FontFamily.Default
}

internal fun Typography.withFont(f: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f), displaySmall = displaySmall.copy(fontFamily = f),
    headlineLarge = headlineLarge.copy(fontFamily = f), headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f), titleSmall = titleSmall.copy(fontFamily = f),
    bodyLarge = bodyLarge.copy(fontFamily = f), bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f), labelSmall = labelSmall.copy(fontFamily = f),
)

@Composable
fun AppTheme(t: ThemeSettings, cover: Color? = null, content: @Composable () -> Unit) {
    val dark = when (t.mode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val defaultBg = if (dark) Color(0xFF0A0A12) else Color(0xFFF3F1FA) // deeper than Material's default so the glass glow pops
    // "Colors from song cover": accent is the cover color, secondary a neighbouring hue, background a faint tint of it.
    val dynamic = if (t.dynamicColors) cover else null
    val dynamicAccents = dynamic?.let { coverAccents(it, dark) }
    val colorSpec = tween<Color>(700)
    val accent by animateColorAsState(dynamicAccents?.first ?: Color(t.accent), colorSpec, label = "accent")
    val secondary by animateColorAsState(dynamicAccents?.second ?: Color(t.secondary), colorSpec, label = "secondary")
    val bgTarget = when {
        dynamic != null -> lerp(defaultBg, dynamic, if (dark) 0.16f else 0.12f)
        t.background != 0 -> Color(t.background)
        else -> defaultBg
    }
    val bg by animateColorAsState(bgTarget, colorSpec, label = "background")
    val onBg = if (dynamic != null || t.background != 0) contentOn(bgTarget) else base.onBackground
    val scheme = base.copy(
        primary = accent,
        onPrimary = contentOn(accent),
        primaryContainer = accent.copy(alpha = 0.35f).compositeOver(bg),
        onPrimaryContainer = onBg,
        secondary = secondary,
        onSecondary = contentOn(secondary),
        secondaryContainer = secondary.copy(alpha = 0.35f).compositeOver(bg),
        onSecondaryContainer = onBg,
        tertiary = secondary,
        background = bg,
        onBackground = onBg,
        // Transparent surfaces: every screen draws its own backdrop and glass panels on top of it.
        surface = Color.Transparent,
        onSurface = onBg,
        onSurfaceVariant = onBg.copy(alpha = 0.7f),
        surfaceVariant = lerp(bg, onBg, 0.12f),
        surfaceContainerLowest = lerp(bg, onBg, 0.02f),
        surfaceContainerLow = lerp(bg, onBg, 0.05f),
        surfaceContainer = lerp(bg, onBg, 0.08f),
        surfaceContainerHigh = lerp(bg, onBg, 0.11f),
        surfaceContainerHighest = lerp(bg, onBg, 0.14f),
        outline = onBg.copy(alpha = 0.4f),
        outlineVariant = onBg.copy(alpha = 0.2f),
    )
    val family = remember(t.font) { fontFamily(t.font) }
    val type = Typography().withFont(family).run {
        copy(
            headlineLarge = headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp),
            headlineMedium = headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
            headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
            labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
            titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
            titleSmall = titleSmall.copy(fontWeight = FontWeight.SemiBold),
        )
    }
    val shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp))
    MaterialTheme(colorScheme = scheme, typography = type, shapes = shapes) {
        CompositionLocalProvider(LocalBlur provides t.blur) {
            Surface(Modifier.fillMaxSize(), color = scheme.background, contentColor = onBg, content = content)
        }
    }
}

@Composable
private fun PermissionScreen(onGrant: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.LibraryMusic, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
        Text("Allow access to your music to get started.", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Button(onGrant) { Text("Allow access") }
        TextButton(onSettings) { Text("Open app settings") }
    }
}

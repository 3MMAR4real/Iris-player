@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.musicplayer

import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

class QuickAction(val label: String, val icon: ImageVector, val run: () -> Unit)

/** The long-press menu: a glass sheet with the item's cover and title, then its actions as frosted rows. */
@Composable
fun QuickActionsSheet(title: String, subtitle: String, actions: List<QuickAction>, onDismiss: () -> Unit, cover: @Composable (Modifier) -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Fully open: a half-height stop made the first Back only shrink the sheet.
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = shape,
        // Opaque: at 97% the mini player and dock edge showed through the lower rows.
        containerColor = c.primary.copy(alpha = 0.10f).compositeOver(c.background),
        tonalElevation = 0.dp,
    ) {
        Row(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            cover(Modifier.size(60.dp))
            Column(Modifier.padding(start = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.forEach { a ->
                GlassChoice(a.label, { onDismiss(); a.run() }, Modifier.fillMaxWidth()) { Icon(a.icon, null, Modifier.size(22.dp)) }
            }
        }
        Spacer(Modifier.navigationBarsPadding().height(16.dp))
    }
}

/** Actions for a song; dialogs are opened by the caller. */
fun songActions(vm: MainViewModel, song: Song, addToPlaylist: () -> Unit, lyrics: () -> Unit, details: () -> Unit): List<QuickAction> {
    val fav = vm.isFavorite(song)
    return listOfNotNull(
        QuickAction("Play next", Icons.AutoMirrored.Filled.Redo) { vm.playNext(song) },
        QuickAction("Add to queue", Icons.AutoMirrored.Filled.QueueMusic) { vm.addToQueue(song) },
        QuickAction(if (fav) "Remove from favorites" else "Add to favorites", if (fav) Icons.Default.HeartBroken else Icons.Default.Favorite) { vm.toggleFavorite(song) },
        QuickAction("Add to playlist", Icons.AutoMirrored.Filled.PlaylistAdd, addToPlaylist),
        QuickAction(if (song.key in vm.lyrics) "Edit lyrics" else "Add lyrics", Icons.Default.Lyrics, lyrics),
        QuickAction("Edit details", Icons.Default.Edit, details),
        QuickAction("Hide this song", Icons.Default.VisibilityOff) { vm.hideSong(song) },
        song.folder.takeIf { it.isNotBlank() }?.let { f ->
            QuickAction("Hide folder \"${f.substringAfterLast('/')}\"", Icons.Default.FolderOff) { vm.hideFolder(f) }
        },
    )
}

/** Actions for a group of songs: an album, artist or playlist. */
fun groupActions(vm: MainViewModel, songs: List<Song>, addToPlaylist: () -> Unit): List<QuickAction> = listOf(
    QuickAction("Play", Icons.Default.PlayArrow) { vm.play(songs, 0) },
    QuickAction("Shuffle", Icons.Default.Shuffle) { vm.shufflePlay(songs) },
    QuickAction("Play next", Icons.AutoMirrored.Filled.Redo) { vm.playNext(songs) },
    QuickAction("Add to queue", Icons.AutoMirrored.Filled.QueueMusic) { vm.addToQueue(songs) },
    QuickAction("Add to playlist", Icons.AutoMirrored.Filled.PlaylistAdd, addToPlaylist),
)

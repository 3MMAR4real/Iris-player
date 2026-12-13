package com.example.musicplayer

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalTime

/** The first tab: shelves built from what you play, so the music you want is one tap away. */
@Composable
fun ForYouTab(vm: MainViewModel, pad: PaddingValues, state: LazyListState, push: (Route) -> Unit) {
    // Play counts change as songs play, so the shelves refresh when the song changes.
    val playing = vm.current?.id
    val recent = remember(vm.songs, playing) { vm.smart(SmartKind.RecentlyPlayed).take(15) }
    val onRepeat = remember(vm.songs, playing) { vm.onRepeat() }
    val artists = remember(vm.songs, playing) { vm.topArtists() }
    val added = remember(vm.songs) { vm.smart(SmartKind.RecentlyAdded).take(15) }
    val favorites = vm.playlists.firstOrNull { it.id == FAVORITES_ID }?.let(vm::songsOf).orEmpty()
    val greeting = remember {
        when (LocalTime.now().hour) {
            in 5..11 -> "Good morning"
            in 12..17 -> "Good afternoon"
            else -> "Good evening"
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(top = pad.calculateTopPadding() + 8.dp, bottom = pad.calculateBottomPadding() + 16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item { Text(greeting, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineMedium) }
        if (recent.isNotEmpty()) item { Shelf(vm, "Jump back in", null, recent) { push(Route.Smart(SmartKind.RecentlyPlayed)) } }
        if (onRepeat.isNotEmpty()) item { Shelf(vm, "On repeat", "Your most played lately", onRepeat) { push(Route.Smart(SmartKind.MostPlayed)) } }
        if (favorites.isNotEmpty()) item { Shelf(vm, "Favorites", null, favorites.take(15)) { push(Route.PlaylistDetail(FAVORITES_ID)) } }
        if (artists.isNotEmpty()) item { ArtistShelf(artists) { push(Route.Artist(it)) } }
        if (added.isNotEmpty()) item { Shelf(vm, "Recently added", null, added) { push(Route.Smart(SmartKind.RecentlyAdded)) } }
        if (recent.isEmpty() && favorites.isEmpty()) item {
            Text(
                "Play some music and this page fills up with what you love: recent plays, songs on repeat and your favorites.",
                Modifier.padding(horizontal = 32.dp).fillMaxWidth(),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ShelfHeader(title: String, subtitle: String?, onSeeAll: (() -> Unit)?) {
    Row(Modifier.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onSeeAll != null) TextButton(onSeeAll) { Text("See all") }
    }
}

/** A row of covers; tapping one plays the whole shelf from there. */
@Composable
private fun Shelf(vm: MainViewModel, title: String, subtitle: String?, songs: List<Song>, onSeeAll: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ShelfHeader(title, subtitle, onSeeAll)
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(songs, key = { i, s -> "${s.id}#$i" }) { i, s ->
                val press = rememberPress(0.95f)
                Column(Modifier.width(140.dp).pressScale(press).pressClick(press, role = null) { vm.play(songs, i) }) {
                    Art(
                        s.artUri,
                        Modifier.size(140.dp).shadow(12.dp, RoundedCornerShape(22.dp), ambientColor = MaterialTheme.colorScheme.primary, spotColor = MaterialTheme.colorScheme.primary),
                        22.dp,
                    )
                    Text(s.title, Modifier.padding(top = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text(s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ArtistShelf(artists: List<Pair<String, Song>>, open: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    val ring = Brush.linearGradient(listOf(c.primary, c.secondary))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ShelfHeader("Your top artists", null, null)
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(artists, key = { it.first }) { (name, song) ->
                val press = rememberPress(0.95f)
                Column(
                    Modifier.width(100.dp).pressScale(press).pressClick(press, role = null) { open(name) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Art(song.artUri, Modifier.size(100.dp).border(2.dp, ring, CircleShape).padding(4.dp), 50.dp)
                    Text(name, Modifier.padding(top = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

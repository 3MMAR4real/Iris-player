# Iris

Android music player (Kotlin, Jetpack Compose, Media3) with a frosted-glass design. minSdk 26.

See [CHANGELOG.md](CHANGELOG.md) for every version, 0.0.1 to now (counted in tens: 0.0.9 is followed by 0.1.0).

## Build

Open the folder in Android Studio and press Run, or:

```
gradlew assembleRelease
```

The APK lands in `app/build/outputs/apk/release/app-release.apk` (signed with the debug key, for testing only). Gradle needs JDK 17–21 (Android Studio's bundled JDK works).

## Features

**Library**
- Tabs: For you, Songs, Albums, Artists, Playlists. Swipe sideways to switch; each tab keeps its scroll position.
- Songs with several artists ("A, B", "A feat. B", "A x B") appear under each artist; band names like "Simon & Garfunkel" stay whole.
- For you: shelves for Jump back in, On repeat (most played in the last 30 days), Favorites, your top artists and Recently added. Tap a cover to play that shelf.
- Find duplicates (Settings → Library): the same song in several files, grouped; keep one and hide the rest (files are never deleted, undo in Hidden songs).
- Backup & restore (Settings → Backup): playlists (with their pictures), favorites, play counts, lyrics, edits, hidden songs, the queue and settings in one JSON file. Restoring on another phone matches songs by title + artist.
- Sort songs by title, artist, recently added or duration. Album pages list tracks in disc/track order with numbers.
- Playlists tab: a 2x2 grid of Favorites, Recently played, Recently added and Most played (the last three fill themselves from what you play), then your own playlists as a list with small New / Import buttons.
- Search by All / Song / Artist / Album / Lyrics.
- Recent searches (the last 8 that found something) show on the empty search screen.
- Fast scroll: a handle on the right edge of long lists while they scroll; drag it to jump, with the letter beside it.
- Folders (Playlists tab → Folders): browse music by the folder it's in.
- Albums sort by title, artist, year or most played; playlists by your order, name, newest or size.
- Undo bar after hiding songs or folders, removing from or clearing the queue, and deleting a playlist.
- Genre chips above the Songs list filter by the genre tags in your files.
- Long-press a song, album, artist or playlist for quick actions (play next, queue, favorite, add to playlist, lyrics, edit, hide).
- Songs tab: hold a song to start selecting, tap more (or select all), then add them to a playlist or the queue, or delete them from the phone (Android asks to confirm; needs Android 11+).
- Tidy up song titles (Settings → Library): "Artist - Song (Official Video) | HD" shows as "Song" by "Artist"; lyrics follow the new names.
- Hide songs or whole folders (long-press → Hide); undo in Settings → Library → Hidden songs & folders.
- Your listening (Settings → Library): plays, listening time, top songs, artists and genres by week, month, year or all time.
- Edit details (⋮ on a song): title, artist, album, cover. Saved in the app only; the music file isn't modified.

**Playback**
- Up Next queue (player → queue icon): drag ≡ to reorder (shuffle off), swipe left to remove, tap to jump. "Play next" / "Add to queue" in every song's ⋮ menu.
- Queue ⋮: save the queue as a playlist, shuffle the songs after the current one, or clear it.
- Cast (cast icon on the player): plays on a Chromecast, Google TV or Cast speaker on the same Wi-Fi. The phone streams the files itself over the local network (a random private link, only while casting); the notification, lock screen and volume keys control the Cast device. Up to 50 songs around the current one go to the device at a time.
- Swipe the cover in the full-screen player, or the mini player, left/right to change song (carousel style; flicks work too).
- Swipe the full-screen player (or full-screen lyrics) down to close it; let go early and it springs back.
- Swipe a song row right = play next, left = favorite (detail screens and search; the Songs tab uses sideways swipes for tabs).
- Remembers the queue and position after the app or phone restarts.
- Sleep timer (moon icon): 15–90 minutes or end of song, fades out, keeps working with the app closed.
- Playback speed and pitch (player ⋮).
- Back / forward 10 seconds (player ⋮; the menu stays open).
- Home screen shortcuts (long-press the icon): Resume, Shuffle all, Favorites. Quick Settings tile: play / pause.
- Heart on the player adds to Favorites.

**Lyrics**
- Tap the cover (or the lyrics button by the heart) to show lyrics; tap beside the lines or the button again for the cover. `.lrc` files with timestamps scroll karaoke-style; tap a line to jump there.
- Full screen (⛶ on the lyrics): big karaoke lyrics over the blurred cover. Long-press any line to share it as a picture with the cover and song name.
- Download lyrics for all songs (Settings → Library): a background job, about one song every few seconds, that keeps going with the app closed.
- Lyrics written inside the music file (MP3 lyrics tags) are used first; speech-to-text captions and "[Instrumental]" tags are skipped.
- Lyrics download automatically from lrclib.net when online (Settings → Library → Download lyrics automatically): for the playing song and the next one. Synced (karaoke) lyrics when a version matches the file's length within 3 s, plain lyrics otherwise. Never overwrites lyrics you added; songs with no match are skipped for two weeks. "Search online" in the lyrics editor tries on demand. Only the title, artist and length are sent.

**Sound** (⚙ Settings → Sound & equalizer)
- Equalizer with presets and vertical band sliders, bass boost, stereo widening (where the phone supports them).
- Crossfade (0–12 s): a second player starts the next song on the same audio session (so effects apply) while the first fades out on an equal-power curve; off, playback is gapless.
- Volume levelling (Android 9+): a compressor and limiter even out loud and quiet songs, no loudness tags needed.
- Smart shuffle: favorites and often-played songs tend to come earlier; the same artist is never twice in a row when avoidable.
- Skip silence: skips quiet stretches such as silent intros and outros.
- Play when headphones connect: resumes on wired or Bluetooth headphones while Iris is running.

**Sharing**
- Playlist file (share icon), QR code (playlist ⋮ → Share as QR code; the other phone taps the scan icon next to ⚙ at the top, which needs Google Play services). Imports match the receiver's own copies by title + artist.
- M3U: export a playlist for other players (playlist ⋮ → Export as M3U); Import (or opening an .m3u file) reads them, matching by file name, then artist and title.
- "Share now playing" (player ⋮): a story-sized image of the cover and song.

**Look**
- Liquid glass UI: clear, lightly blurred glass (live blur on Android 12+) with a bright rim and top sheen on the bottom dock and big panels, tinted glass on small buttons, soft edge fades at the top and bottom. The selected tab sits under a glass lens that follows your swipe and stretches like liquid as it moves; glass buttons swell slightly when pressed. Settings → Appearance → Glass blur turns live blur off for the smoothest scrolling.
- Aurora background from your colors and the playing song's cover.
- Animations: screens slide in and out (the player rises from the bottom), buttons and cards squish when pressed, play/pause morphs, rows glide when lists re-sort or the queue is reordered, the mini player slides up when music starts.
- Thin glass search bar on top, with a QR scan icon and a gear that opens Settings (appearance, sound & equalizer, rescan library, about).
- "Colors from song cover" (Settings → Appearance): accent, secondary and background follow the playing song's artwork and blend when the song changes.
- Playlists can have their own cover: tap the square in New playlist, or playlist ⋮ → Edit name & cover (the picture is copied into the app, so it stays even if the photo is deleted; Remove goes back to the songs' covers). Dialogs are glass panes like the bars (the app behind is blurred on phones that support it).
- Theme: light/dark/system, accent/secondary/background colors, background picture, font (Outfit, Sora, Space Grotesk, Manrope, or the phone's font).
- Home screen widget: glass over the blurred cover. Resize it taller for a big cover with large controls.
- Dynamic island (Settings → Appearance): while music plays in other apps, a black pill shows the cover (with a progress ring) and four bars that move with the music itself: bass on the left, treble on the right. The app measures the decoded audio on its way to the speaker, so no microphone permission is needed (while casting, no audio reaches the phone, so the bars fall back to a gentle bounce). Tap: it springs open into a card with the song, the current synced lyric line, a seek bar, favorite, previous / play-pause / next and open-app; tap outside or wait a few seconds and it folds back. Swipe the pill left/right to skip, up to hide it until the next song, long-press to open the app. A new song briefly widens it to show the title. It steps aside for full-screen apps and in landscape, and disappears 3 minutes after pausing. Needs "Appear on top"; also turn on "Iris island" under Accessibility → Installed apps to have it wrap the camera (Android otherwise keeps such windows under the status bar, so it sits just below it).
- Notification, lock screen and Wear OS watch controls include a ♥ favorite button; Bluetooth play and the notification shade's resume card restart the last queue with the app closed.
- Android Auto: browse Favorites, Recently played, Playlists, Albums, Artists and All songs (needs Android Auto developer mode for apps not installed from the Play Store).

Bundled fonts are under the SIL Open Font License (`app/src/main/assets/licenses`).

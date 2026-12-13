# Changelog

Every update to Iris (called Player until 0.3.1), from the first build to now. Each version is one round of changes; each line is one change.
**49 versions, 231 changes.**

## 0.4.9 — Everyday comforts (12)
1. Fast scroll: while you scroll a long list (songs, albums, artists), a handle appears on the right edge. Drag it to jump through the library, with the letter you're at beside it.
2. Undo: hiding a song, folder or duplicate copies, removing a song from the queue, clearing the queue and deleting a playlist show an Undo bar at the top for a few seconds.
3. Every song's ⋮ menu now has all the long-press actions (favorite, hide song, hide folder), wherever the song is listed.
4. Skip silence (Settings → Sound & equalizer) skips quiet stretches, like the silent start and end of many downloads.
5. Play when headphones connect (Settings → Sound & equalizer): plugging in headphones or connecting a Bluetooth headset resumes the music while Iris is running.
6. Folders: browse your music by the folder it's in, from the Folders row in the Playlists tab.
7. Recent searches: the search screen lists your last 8 searches that found something; tap one to search it again, or Clear.
8. Albums can be sorted by title, artist, year or most played; album pages show the year.
9. Playlists can be sorted by your order, name, newest or most songs.
10. Long-press the Iris icon for Resume, Shuffle all and Favorites; and an Iris tile for Quick Settings plays and pauses (add it from the tile editor).
11. M3U playlists: export any playlist for other players (playlist ⋮ → Export as M3U), and import M3U files from Import or by opening them in Iris. Songs are matched by file name, then by artist and title.
12. Back 10 seconds and Forward 10 seconds in the player's ⋮ menu; the menu stays open for repeated taps.

## 0.4.8 — Playlist pictures in backups (1)
1. Backups now carry the pictures you chose for playlists, so they come back after a restore on another phone or a reinstall. Before, the playlists came back with no picture.

## 0.4.7 — Backup resumes the right song (1)
1. Restoring a backup on a phone that's missing some of its songs resumes the song you were on (or the next one that's here). Before, the queue lost the missing songs but kept its old place in it, so a different song came up.

## 0.4.6 — Chips in view (1)
1. A selected chip that sits past the edge of its row slides into view: the font in Settings → Theme, the search filters and the genre filter. Before, "Phone's font" could be selected with no chip looking selected, and the Lyrics filter was cut in half.

## 0.4.5 — Long-press menu (2)
1. The long-press menu opens all the way and one Back closes it. Before, the first Back only shrank it to half height.
2. The long-press menu is solid, so the mini player and the edge of the bottom bar no longer show through its lower rows.

## 0.4.4 — Room in landscape (1)
1. Turned sideways, the mini player and the tabs sit side by side in one bar at the bottom, so the list gets most of the screen. Before, the two stacked took over half of it.

## 0.4.3 — Tidier titles for duets (1)
1. Tidy titles now also cleans up songs by more than one artist, like "Arsenik x Abyusif - Mongini" by Arsenik, Abyusif, which shows as "Mongini". 36 songs in this library were left untidied before; their lyrics move with them.

## 0.4.2 — Shuffle and repeat you can read (2)
1. Shuffle and repeat show a dot under the button when they're on, and are dimmed when off. Before, only the colour changed, and on grey or black-and-white covers on and off looked the same.
2. The queue's shuffle button tells screen readers whether shuffle is on or off.

## 0.4.1 — Resume where you were (1)
1. If Iris is closed while playing (by Android, a crash, a restart or a flat battery), it comes back within 15 seconds of where the song was. Before, it went back to the start of the song.

## 0.4.0 — Hidden songs list (1)
1. Tapping Show on Settings → Hidden songs takes the song off the list straight away. Before, it was shown again in the library but stayed on the list until you left the screen.

## 0.3.9 — Hiding the playing song (1)
1. Hiding the song that's playing (or its folder, or duplicate copies) takes it out of the queue, so the next song starts. Before, it kept playing with no mini player or player in the app to stop it.

## 0.3.8 — Lyrics from the files (3)
1. Lyrics written inside an MP3 (its ID3 lyrics tag) are used when a song has none: 92 songs in this library carry real lyrics, many in Arabic and some synced. They work offline and with downloading off.
2. The file comes first; lrclib.net only replaces its lyrics when the site has synced ones and the file's are plain. Lyrics already in the app are never replaced.
3. Tags that hold no real lyrics are skipped: speech-to-text captions ("This is AI generated content"), "[Instrumental]" and stray characters.

## 0.3.7 — Better lyrics search (4)
1. When the lyrics service is busy (about half the time on a bad day), the app waits a moment and tries again instead of giving up until the song plays next.
2. Titles that carry the name in both English letters and Arabic ("El Shams - الشمس") are searched as each half alone.
3. Artist tags in two scripts ("JadaL | جدل") and "Featuring @name" in video titles no longer spoil the search.
4. Songs the old search missed get another try straight away instead of after two weeks.

## 0.3.6 — Right covers (1)
1. Every song shows its own cover. Before, songs tagged with the same album name shared Android's one album picture, so about 90 downloads showed another song's cover (JET SET! showed 7OBI's).

## 0.3.5 — Carousel fix (1)
1. The cover carousel (mini player and full-screen player) no longer gets stuck between two songs, with the cover cut off and the next one poking in, after quick song changes; it also no longer stays on the old song after two changes in a row.

## 0.3.4 — Battery and heat (5)
1. The Dynamic island leaves while the screen is off and comes back when it turns on; before, it kept drawing about 25 times a second all through pocket listening.
2. The island's bars stop while a full-screen app (a game or video) hides it.
3. The animations and progress bars in the app stop while it's in the background, instead of ticking on unseen.
4. The music level meter only measures while the island's bars are on screen.
5. The playback service checks in once a second instead of ten times, unless crossfade or the sleep timer's fade needs it.

## 0.3.3 — Crash fix (1)
1. Fixed the app crashing over and over with shuffle on: smart shuffle's random order contradicted itself while sorting a large library. Since shuffle now stays on after a restart, it crashed on every launch.

## 0.3.2 — Iris icon (2)
1. New app icon: an amethyst-to-cyan iris with fine fibres and a glass pupil, on Deep Space.
2. A matching one-colour version for Android's themed icons.

## 0.3.1 — Iris (3)
1. The app is now called Iris: on the home screen, in Settings, the widget, Android Auto and lyric cards.
2. The island's accessibility service is listed as "Iris island". Android turned it off with the rename, so it needs turning on again once.
3. Backups are saved as `iris-backup-….json`, and the APK as `Iris.apk`. Old backups and shared playlists still open.

## 0.3.0 — Shuffle fixes (5)
1. Shuffle always starts at the song you picked, so no part of the queue gets skipped (before, the order could start part-way and the songs before that point never played).
2. Playing a different album, playlist or "Shuffle all" again gets a fresh shuffle; before, a list that overlapped the last one kept a plain, unweighted order.
3. With crossfade on, songs already heard no longer come back at the end of a shuffle.
4. Shuffle stays on after the app restarts, and carries on from where it was without replaying what you've heard.
5. Smart shuffle plays songs heard in the last three days later, so the same favorites don't lead every shuffle.

## 0.2.9 — Glass menus (4)
1. Every pop-up menu is liquid glass: song ⋮, player ⋮, sort, queue options and playlist options.
2. The long-press sheet is glass, with frosted action rows.
3. The Cast picker is a glass dialog listing your speakers and TVs; while casting it shows the volume and Stop casting.
4. Removed a library that was only needed for Google's old Cast picker.

## 0.2.8 — Songs with several artists (4)
1. A song crediting several artists ("Abo El Anwar, Alfy", "A feat. B", "A x B") now counts for each of them: one Artists entry per artist, with their duets on their page.
2. Listening stats, For you's top artists and Android Auto count duets for every artist.
3. Band names stay whole ("Simon & Garfunkel", "Tyler, The Creator").
4. "1 song" instead of "1 songs" on artists.

## 0.2.7 — Cleanup (4)
1. Removed 26 unused imports left over from earlier redesigns.
2. Clean rebuild: old build output wiped.
3. Latest APK saved to the phone's Downloads (and the project's `Player.apk`).
4. The app's version number now follows this changelog (shown in Settings → About).

## 0.2.6 — Easier lyrics switching (3)
1. Tapping a lyric line in the player jumps there again.
2. New lyrics button next to the heart switches between cover and lyrics.
3. Tapping beside the lines (not just around the panel) goes back to the cover.

## 0.2.5 — Lyrics close (1)
1. Any tap on the small lyrics panel went back to the cover (replaced in 0.0.26).

## 0.2.4 — Glass dialogs and multi-select (11)
1. Add to playlist dialog: glass, with each playlist's cover.
2. Edit details dialog: glass.
3. Edit lyrics dialog: glass.
4. Sleep timer dialog: glass tiles.
5. Playback speed dialog: glass.
6. QR code dialog: glass.
7. Color picker dialog: glass.
8. Restore confirmation: glass.
9. Songs tab multi-select: hold a song, tap more, select all; add to a playlist or the queue.
10. Delete selected songs from the phone (Android asks to confirm).
11. Sleep timer's "End of this song" gets its own row so the label fits.

## 0.2.3 — Playlist covers (6)
1. New playlist dialog redesigned as liquid glass.
2. Choose a cover picture for a playlist (copied into the app so it survives the photo being deleted).
3. Playlist covers shown in the list, the playlist page and the long-press menu.
4. Edit a playlist's name and cover (playlist ⋮ → Edit name & cover).
5. Delete-playlist confirmation is glass.
6. Fixed a dark square showing through placeholder covers.

## 0.2.2 — Full test pass (18)
1. Swipe down to close the full-screen player and full-screen lyrics.
2. Island bars react to the real music (bass to treble).
3. Fixed: Next and cover swipes snapping back to the old song.
4. Fixed: crash with repeat-all on a one- or two-song queue.
5. Fixed: restoring a backup merged duplicate copies of a song.
6. Fixed: "Save as playlist" dropped songs already played in the queue.
7. Fixed: casting cut the phone's queue to 50 songs.
8. Fixed: shuffle order lost when casting started.
9. Fixed: "End of this song" sleep timer while casting.
10. Fixed: crossfade at playback speeds other than 1×.
11. Fixed: smart shuffle reshuffling when a song was added.
12. Fixed: rotating or switching dark mode sent you back to Home.
13. Fixed: Settings jumped to the top after visiting a sub-page.
14. Fixed: play, shuffle and repeat buttons told screen readers the wrong state.
15. Fixed: outdated QR code hint text.
16. Fixed: island progress ring stopped while casting.
17. Fixed: resume could pick the wrong copy of a duplicated song.
18. Fixed: background thread leak in the playback service.

## 0.2.1 — Island polish (4)
1. Fixed the island shaking when it opens and closes.
2. Fixed a stutter on opening: lyrics are looked up once per song.
3. Lyrics downloaded while a song plays show up in the island straight away.
4. Arabic lyric lines in the island start on the right.

## 0.2.0 — Still cover (1)
1. The island's cover no longer rotates.

## 0.1.9 — Island around the camera (5)
1. Island draws over the status bar around the camera (with the "Player island" accessibility service).
2. Without it, the island sits just below the status bar so it still works.
3. Settings row to turn on the camera mode.
4. Fixed: island buttons sometimes dropped taps.
5. Fixed: island controls lost the player after a crossfade or Cast.

## 0.1.8 — Dynamic island (8)
1. A pill around the camera while music plays in other apps: cover with progress ring and music bars.
2. Tap to expand into a card: song, seek bar, favorite, previous / play-pause / next, open app.
3. The card shows the current synced lyric line.
4. Gestures: swipe to skip, swipe up to hide, long-press to open the app.
5. A new song briefly widens the pill to show its title.
6. Steps aside for full-screen apps and landscape; folds back on its own; hides 3 minutes after pausing.
7. On/off switch in Settings, with the "appear on top" permission flow.
8. Battery-friendly animation (about 30 fps for the decorative motion).

## 0.1.7 — Seven features (11)
1. For you tab: Jump back in, On repeat, Favorites, top artists, Recently added.
2. Backup and restore, matching songs by title and artist on a new phone.
3. Find duplicates across the library: keep one, hide the rest.
4. Queue tools: save as playlist, shuffle the rest, clear.
5. Full-screen karaoke lyrics, and long-press a line to share it as a picture.
6. Glass widget over the blurred cover, resizable to a large layout.
7. Cast to a speaker or TV.
8. Fixed: Arabic lyrics aligned left in full screen.
9. Fixed: share sheet couldn't preview shared images.
10. Removed the "Now playing" label that got cut off.
11. Fixed: the widget's glass layer used a view widgets don't allow.

## 0.1.6 — No flicker (2)
1. Song swiping uses a real carousel, so the next cover is already on screen.
2. Covers are preloaded at a fixed size, so changing songs never shows a blank frame.

## 0.1.5 — Eleven features (15)
1. Download lyrics for the whole library in the background.
2. Your listening: top songs, artists, genres and time listened.
3. Genre filter chips on the Songs tab.
4. Long-press quick actions on songs, albums, artists and playlists.
5. Volume levelling.
6. Smart shuffle (favorites sooner, no same artist twice in a row).
7. Real crossfade with overlapping songs.
8. Android Auto library browsing.
9. Favorite heart in the notification, lock screen and watch.
10. Hide songs or whole folders, with an undo list.
11. Tidy messy song titles automatically.
12. Fixed: smart shuffle could repeat an artist at the end.
13. Fixed: notification and Bluetooth resume couldn't restart the last queue.
14. Fixed: lyrics saved separately, so downloading them doesn't rewrite settings.
15. Hid the "<unknown>" genre chip.

## 0.1.4 — Liquid glass (6)
1. Removed the A–Z slider.
2. Clearer, lightly blurred glass.
3. Rim light and sheen on glass edges.
4. Liquid tab lens that stretches as it follows your swipe.
5. Tabs show an icon with the name underneath.
6. Glass buttons swell slightly when pressed.

## 0.1.3 — Automatic lyrics (3)
1. Lyrics download automatically when online (playing and next song), synced when the length matches.
2. Settings switch for automatic lyrics.
3. "Search online" button in the lyrics editor.

## 0.1.2 — First phone testing (6)
1. Smoother scrolling: one glass dock instead of five blurred panels (late frames 52% → 12–18%).
2. Glass blur on/off switch.
3. Top and bottom edge fades.
4. Black-and-white covers give a clean monochrome theme, with readable text on accent buttons.
5. "1 song" instead of "1 songs".
6. Clearer Recently added icon.

## 0.1.1 — First install on the phone (1)
1. Fixed: the selected bottom tab was hard to read.

## 0.1.0 — Playlists layout (4)
1. 2×2 grid of Favorites, Recently played, Recently added and Most played.
2. Your playlists listed below with cover previews.
3. Smaller New and Import buttons.
4. Icon-only scan button next to Settings.

## 0.0.9 — Settings and search bar (3)
1. "Colors from song cover" option.
2. Thin glass search bar replaces the top panel.
3. Settings screen behind a gear icon.

## 0.0.8 — Swiping and animations (8)
1. Removed the Folders tab.
2. Swipe the cover or mini player to change song.
3. Screen transitions (the player rises from the bottom).
4. Song changes slide the cover and title.
5. Buttons and cards squish when pressed.
6. Play/pause icon morphs.
7. List rows glide when re-sorted or reordered.
8. Mini player slides up when music starts.

## 0.0.7 — Seventeen features (17)
1. Up Next queue with Play next and Add to queue.
2. Synced lyrics that scroll and highlight; tap a line to jump.
3. Sleep timer with fade-out.
4. Remembers the queue, position and each tab's scroll.
5. Sorting, an A–Z strip and album track order.
6. Smart playlists: Recently added, Recently played, Most played.
7. Folders tab.
8. Edit song details (title, artist, album, cover) inside the app.
9. Bass boost and stereo widening.
10. Fades between songs.
11. Playback speed and pitch.
12. Home screen widget.
13. Animated now-playing bars.
14. Row swipe gestures (play next, favorite).
15. Bundled fonts: Outfit, Sora, Space Grotesk, Manrope.
16. Share playlists as QR codes, and scan them.
17. Share a "now playing" image.

## 0.0.6 — Tabs and favorites (3)
1. Swipe between tabs.
2. Heart on the player adds songs to a Favorites playlist.
3. Fixed: going back from an album jumped to the Songs tab.

## 0.0.5 — Simpler player controls (4)
1. Controls sit straight on the blurred cover (no box).
2. Thin gradient seek bar.
3. Artist-only subtitle.
4. Solid white play button; smaller, dimmed shuffle and repeat.

## 0.0.4 — Tap the cover for lyrics (2)
1. Tapping the cover shows the lyrics, and tapping them shows the cover.
2. Removed the lyrics button.

## 0.0.3 — Glass redesign (8)
1. Glowing background made from your colors and the playing cover.
2. Frosted glass bars that blur the content behind them.
3. Floating glass tab bar with an expanding capsule.
4. See-through song cards, glowing playing song, ringed artist photos.
5. Album, artist and playlist pages over the blurred cover.
6. Player over the blurred cover, with glass controls and a gradient play button.
7. Vertical equalizer sliders.
8. Theme screen in glass sections, brighter presets, deep dark default.

## 0.0.2 — Speed and depth (13)
1. Optimized release build (21 MB → 2.4 MB) for smooth scrolling.
2. Lighter song rows.
3. The mini player's progress bar redraws without refreshing the screen.
4. Colors taken from album covers tint the screens.
5. Album, artist and playlist pages open with a large cover header.
6. Big title that shrinks as you scroll.
7. Rounded, shadowed covers and 2×2 playlist covers.
8. Round artist photos.
9. Shuffle all button.
10. The playing song is highlighted in lists.
11. Floating mini player tinted to the cover.
12. Larger player cover that shrinks when paused, bigger play button.
13. Bolder headings and rounder corners.

## 0.0.1 — First version (7)
1. Theme: light/dark/system, accent, secondary and background colors, background picture.
2. Lyrics: add, paste or import a file.
3. Playlists: create, rename, delete, share as a file and import.
4. Tabs: Songs, Albums, Artists, Playlists, with background playback.
5. Search by song, artist, album or lyrics.
6. Equalizer.
7. Remove duplicate songs from a playlist.

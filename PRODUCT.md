# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

- **The owner (primary):** one person on a Samsung Galaxy S20 FE (Android 13, 120 Hz screen), playing their own downloaded music library. They use the app daily and test every change on that phone.
- **A few friends:** they install the same APK, mainly to receive playlists the owner shares (as a file or QR code). Their phones and libraries differ from the owner's, so shared playlists are rebuilt from whatever songs they have.

The app is for personal use only. It is not published to any store, and there are no plans to.

## Product Purpose

A music player for music stored on the phone: browse, search and play a local library, with lyrics, playlists and sound control, all without an account or streaming service. Success means the owner reaches for it over every other player: it handles their messy library gracefully, looks the way they want, and never gets in the way of listening.

## Positioning

A player built around one real library rather than a generic one. It cleans up messy download titles, splits multi-artist credits, finds synced lyrics automatically, and plays well with Arabic and English music side by side. A Dynamic Island–style pill keeps playback within reach in other apps. It does all this with no account, no ads and no cloud, and it's shaped by one person's direct feedback.

## Operating Context

The owner listens in four situations, all of which matter:

- **Out with headphones** (walking, commuting, gym): quick, often one-handed control, frequently from the island, notification or lock screen rather than the app.
- **At home or on the TV:** longer sessions, browsing the library, casting to an Android TV.
- **In the car:** Android Auto or Bluetooth, glanceable and minimal touching.
- **In the background while using other apps:** controlled from the Dynamic island and the notification.

Changes are tested over USB (adb) on the owner's phone. The release APK is saved to the phone's Downloads folder and to `Iris.apk` in the project.

## Capabilities and Constraints

- **Library:** about 1,100 songs read from the phone's media store. Many files are video downloads (SnapTube) with messy titles, few or no tags, and some duplicates. Genres are sparse.
- **Core features:**
  - Browsing: For you, Songs, Albums, Artists, Playlists, search (including lyrics).
  - Playback: queue, crossfade, smart shuffle, sleep timer, equalizer and effects, volume levelling.
  - Lyrics: automatic synced lyrics from LRCLIB, full-screen karaoke, and shareable lyric cards.
  - Library tools: playlists with covers and sharing, backup and restore, duplicates, hiding, multi-select.
  - Beyond the app: a home screen widget, Cast, Android Auto, and the Dynamic island.
- **Terminology:** "Iris" is the app's name (it was called "Player" until 0.3.1). "Island" or "Dynamic island" is the pill over other apps. "For you" is the home tab.
- **Technical:** Kotlin and Jetpack Compose with Media3, min Android 8.0. Some features need Android 11 or newer (deleting songs) or 12 or newer (live blur). The island's camera-wrapping mode needs the "Iris island" accessibility service, which the user turns on by hand. It's signed with a debug key, since the app is never published.
- **Versioning:** versions count in tens (0.0.9, then 0.1.0). Every change is logged in `CHANGELOG.md`, and the app's version name matches the latest entry.

## Brand Commitments

- **Name:** Iris.
- **Liquid glass look:** the owner has made this binding. Every surface follows the app's glass design (clear glass, rim light, sheen), and stock Android panels are replaced wherever the app can control them. The specifics live in the code; there is no DESIGN.md yet.
- **The interface is in English.** Arabic song titles and lyrics must display correctly, right to left.

## Evidence on Hand

- **Real data:** the owner's own library, play history and lyrics on the test phone.
- **Records:** `CHANGELOG.md` (31 versions, 0.0.1 to 0.3.1) and `README.md` (the feature list).
- **Nothing else:** there are no testimonials, user research, analytics or press, and none should be invented.

## Product Principles

1. **Built for this library.** Messy titles, video rips, mixed languages and duets are the normal case, not edge cases.
2. **Listening first.** Controls stay reachable wherever the owner is (in the app, other apps, the lock screen, the car), and nothing interrupts playback.
3. **Nothing is lost.** Library tools hide rather than delete, edits never touch the music files, and deleting files always goes through Android's own confirmation.
4. **Verified on the real phone.** A change counts as done once it has been seen working on the owner's device, not when it compiles.
5. **Simple to live with.** No account, no store, no cloud dependency. It's one APK that friends can install too.

## Accessibility & Inclusion

- Arabic (right-to-left) and English text must both display correctly, including mixed-language titles and lyrics.
- Controls keep screen-reader labels that state their current state ("Pause", "Repeat all"), so TalkBack users get the right information.
- No other specific requirement has been set.

---
name: Iris
description: A local music player in liquid glass, where the playing song's cover lights everything.
colors:
  amethyst-glow: "#8B5CF6"
  glacier-cyan: "#06B6D4"
  deep-space: "#0A0A12"
  lilac-paper: "#F3F1FA"
  island-black: "#000000"
  pure-white: "#FFFFFF"
typography:
  headline:
    fontFamily: "Outfit, sans-serif"
    fontSize: "28sp"
    fontWeight: 800
    lineHeight: "36sp"
    letterSpacing: "-0.5sp"
  headline-small:
    fontFamily: "Outfit, sans-serif"
    fontSize: "24sp"
    fontWeight: 700
    lineHeight: "32sp"
    letterSpacing: "-0.3sp"
  title:
    fontFamily: "Outfit, sans-serif"
    fontSize: "14sp"
    fontWeight: 600
    lineHeight: "20sp"
  body:
    fontFamily: "Outfit, sans-serif"
    fontSize: "14sp"
    fontWeight: 400
    lineHeight: "20sp"
  label:
    fontFamily: "Outfit, sans-serif"
    fontSize: "14sp"
    fontWeight: 600
    lineHeight: "20sp"
rounded:
  art: "14dp"
  control: "16dp"
  choice: "18dp"
  row: "20dp"
  menu: "24dp"
  cover: "32dp"
  dialog: "36dp"
  island-card: "42dp"
  pill: "999dp"
spacing:
  xs: "6dp"
  sm: "8dp"
  md: "12dp"
  lg: "16dp"
  xl: "20dp"
  xxl: "24dp"
components:
  button-primary:
    backgroundColor: "{colors.amethyst-glow}"
    textColor: "{colors.pure-white}"
    typography: "{typography.label}"
    rounded: "{rounded.pill}"
    padding: "14dp 26dp"
  button-primary-small:
    backgroundColor: "{colors.amethyst-glow}"
    textColor: "{colors.pure-white}"
    rounded: "{rounded.pill}"
    padding: "8dp 14dp"
  button-glass:
    textColor: "{colors.pure-white}"
    typography: "{typography.label}"
    rounded: "{rounded.pill}"
    padding: "14dp 22dp"
  icon-button-glass:
    rounded: "{rounded.pill}"
    size: "46dp"
  song-row:
    rounded: "{rounded.row}"
    padding: "8dp"
  dialog:
    backgroundColor: "{colors.deep-space}"
    rounded: "{rounded.dialog}"
    padding: "24dp"
  menu:
    backgroundColor: "{colors.deep-space}"
    rounded: "{rounded.menu}"
  island:
    backgroundColor: "{colors.island-black}"
    textColor: "{colors.pure-white}"
    rounded: "{rounded.pill}"
    height: "34dp"
    width: "150dp"
---

# Design System: Iris

## Overview

**Creative North Star: "Glass Over the Cover"**

Iris is a pane of clear glass laid over the song that's playing. Every screen draws a backdrop first: on the player and detail pages that's the song's own cover, blurred until only its colour remains. With nothing to show, it's a slow aurora of the accent pair. Glass floats on top of that light. It's thin, clear and lightly blurred, with a rim that catches light at its top-left edge and glints again at the bottom-right. With "Colors from song cover" on, the accent, its partner hue and the background tint are all taken from the artwork and blend over 700ms when the song changes, so the music sets the colour of the whole app.

The feel is tactile and springy. Solid buttons squish under the finger and glass swells, and both spring back with a little overshoot. Screens slide in and the player rises from the bottom. The tab lens stretches like a drop of liquid between tabs. The one exception is the Dynamic island: it's pure black so it blends with the camera hole, and it never wears glass.

The default world is dark ("Deep Space"), and light mode keeps the same glass grammar on pale lilac. The interface is in English, but Arabic titles and lyrics are first-class: lines follow their own text direction.

**Key Characteristics:**
- Backdrops come from the blurred cover or a colour aurora; nothing is a flat solid colour.
- Glass = thin tint + light blur + rim gradient + top sheen.
- The accent pair is a gradient reserved for the main action.
- Pills for every button; generous rounded corners for every pane.
- Spring physics on every touch.

## Colors

One luminous accent pair over deep, nearly black space. Either colour can be swapped for the song's cover colours at runtime.

### Primary
- **Amethyst Glow:** the default accent. It's the gradient start on primary buttons, the colour of the selected tab lens and active lyric line, and the tint of glows under covers and buttons. When cover colours are on, it's replaced by a vivid colour sampled from the artwork (pushed to at least 55% saturation and 50–90% value), kept readable against the background.

### Secondary
- **Glacier Cyan:** the gradient partner of Amethyst Glow on primary buttons and artist rings, and the second aurora blob. When it follows the cover, it's the accent's hue shifted 40°.

### Neutral
- **Deep Space:** the dark background behind everything, deeper than Material's default so glass glows read. With cover colours on, it gets a 16% tint of the cover.
- **Lilac Paper:** the light-mode background (12% cover tint in cover mode).
- **Pure White:** text and icons on dark, and the solid circle of the player's play button (it inverts to dark ink in light mode). Secondary text is the same colour at 70%.
- **Island Black:** the Dynamic island only.

### Named Rules
**The Cover Leads Rule.** When a song is playing and cover colours are on, its artwork decides the accent, the partner hue and the background tint. Never hard-code a colour where a theme role exists.

**The Monochrome Fallback Rule.** Near-grey covers (saturation under 12%) don't produce a muddy grey accent. They switch to a clean monochrome theme (#ECECEC / #A8A8B0 on dark), and text on accent buttons flips between black and white to stay readable.

## Typography

**Display Font:** Outfit (variable, weights 400–800), with Sora, Space Grotesk, Manrope or the phone's font as user choices.
**Body Font:** the same family; one typeface carries the whole app.

**Character:** a geometric, friendly sans whose heaviest weights give screen titles real weight. Material's type scale, with headlines made heavier and tighter.

### Hierarchy
- **Headline:** screen titles ("Good evening", "Settings", "Up next").
- **Headline Small:** dialog titles and the player's song title.
- **Title Large** (600, 22sp, 28sp line height): shelf headers on For you, and lyric lines in the small lyrics view.
- **Title:** song and item names in rows, cards and the glass rows in menus.
- **Body:** descriptive text in dialogs and settings. Small body (12sp) holds subtitles: artist • album, song counts, hints.
- **Label:** button text (12sp on small buttons). Small label (11sp) is used for tab names.
- **Lyrics:** in full-screen lyrics, the active line steps up to headline large (800, 32sp, -1sp) and other lines sit at headline small.

### Named Rules
**The Content Direction Rule.** Any text that can contain song data (titles, lyrics, lyric cards) takes its direction from the text itself, so Arabic lines start on the right even in an English interface.

## Layout

Single column, one hand. Lists run full width with 12dp side gutters and 6dp between rows. Headers and shelves sit 20dp from the screen edge, and shelves are 22dp apart. Floating glass bars cover the content: the top bar holds the search pill and icon buttons, and one bottom dock (12dp from the sides, 8dp above the navigation bar) holds the mini player and the tabs. Content gets their measured heights as padding, and the top and bottom edges fade into the background so nothing scrolls harshly under the status bar.

The player is a full-screen stack:
- top bar
- a square cover that fits both directions, with 28dp margins
- title row (title, lyrics button, heart)
- thin seek bar
- five-button transport row

Dialogs are centred panes up to 440dp wide with 24dp outer and inner padding, and their content is spaced 20dp apart. They scroll when the content or the keyboard needs it.

## Elevation & Depth

Depth comes from layered light, not stacked grey surfaces. There are three layers:
- **Backdrop:** the blurred cover or the aurora.
- **Glass:** bars, dock and buttons.
- **Content:** frosted list cards.

Material's tonal elevation is set to zero everywhere. Shadows are coloured glows, not grey drops: covers glow with their own colour, gradient buttons glow with the accent. Glass that has nothing behind it to blur (dialogs, menus, sheets, a bar floating inside scrolling content) becomes a nearly solid pane (95–97% background) with the same rim and sheen.

### Shadow Vocabulary
- **Cover glow** (48dp, ambient and spot in the cover's colour): the player's cover. Shelf covers use 12dp in the accent.
- **Action glow** (18dp, accent; 10dp on small buttons): under gradient buttons.
- **Menu lift** (18dp, neutral): pop-up menus over content.

### Named Rules
**The One Live Blur Rule.** Live blur belongs only to the floating bars (the dock and the top bar) at a 22dp radius, sampled at half resolution. Small buttons, list cards and anything inside scrolling content use tinted panes. Every live blur redraws what's behind it each frame; on the 120Hz test phone this was the difference between 52% and about 3% late frames.

**The Rim Light Rule.** Every glass edge gets the rim gradient (white at 55% at the top-left, 8% and 4% along the sides, 28% at the bottom-right, on dark) and a top sheen (white at 10%, fading out by 55% of the height). There are no plain grey 1dp outlines on glass.

## Shapes

Soft and generous. Every button, chip, search pill and the island is a full pill. Panes grow rounder as they grow larger:
- art thumbnails 14dp
- glass choice rows 18dp
- list cards and text fields 20dp
- menus 24dp
- the player cover, the dock and the bottom sheet's top corners 32dp
- dialogs 36dp
- the expanded island 42dp

Artist pictures are circles inside a 2dp ring in the accent gradient. Selection states are rounded too: the tab lens is a pill and tick marks are circles.

## Components

### Buttons
Squishy and bright.
- **Shape:** full pill.
- **Primary (gradient):** a horizontal gradient from the accent to its partner, white text and icon, with the action glow. Used once per view for the main action (Play, Shuffle all, Create, Save, Done). It squishes to 0.92 on press (spring: damping 0.45, stiffness 500).
- **Glass:** a clear glass pill with rim and sheen, for the secondary action (Cancel, Reset, Turn off). It swells to 1.06 on press.
- **Icon glass:** 46dp glass circles on top bars. They swell to 1.1 and use a tinted pane instead of live blur.
- **Play/pause:** a 68dp solid circle in the text colour with an icon in the background colour. The icon morphs between play and pause.
- **Faded state:** an action that isn't available yet sits at 45% opacity and ignores taps.

### Chips
- **Style:** Material filter chips with full-pill shape for genre and speed filters. The selected chip fills with the accent container.

### Cards / Containers
- **Song rows:** a frosted card with a 20dp radius and 8dp padding: white at 4% with a faint rim (60% strength). The playing or selected row tints with the accent at 20% and gets a solid accent border at 60%. Rows hold a 54dp cover, title and subtitle, and a trailing ⋮ (or a selection tick).
- **Shelf covers:** 140dp squares with a 22dp radius and an accent glow, title and artist underneath.
- **Quick tiles:** a 2×2 grid of gradient-tinted tiles for Favorites and the smart playlists.

### Inputs / Fields
- **Style:** outlined fields with a 20dp radius on a faint white wash (5%, rising to 8% when focused). Borders are white at 16% until focused, when they turn the accent. Single-line fields finish with the keyboard's Done key.
- **Search:** a 46dp glass pill on the top bar (a tinted pane, no live blur) that opens the search screen.

### Navigation
- **Dock:** one glass pane (32dp radius, live blur) holding the mini player and the tab row, so only one blurred panel redraws while lists scroll.
- **Tabs:** For you, Songs, Albums, Artists, Playlists, each with an icon and an 11sp label. The selected tab sits under a glass lens tinted 22% with the accent. While swiping, the lens's leading edge springs fast (stiffness 1400) and its trailing edge slow (stiffness 300), so it stretches like liquid and settles back into a pill.
- **Screen transitions:** forward screens slide in from a third of the width while the old one drifts back; 360ms, standard easing. The player rises from the bottom and the screen behind shrinks to 0.94.

### Dialogs, menus and sheets
- **Glass dialog:** a centred solid-glass pane (36dp) that springs in from 0.88 scale (damping 0.7, stiffness 420). It has a headline-small title, content, then right-aligned buttons: glass Cancel, then the gradient action. On phones that support it, the app behind is blurred; elsewhere it's dimmed by 50%.
- **Glass menu:** pop-up menus are 24dp solid glass, tinted 12% with the accent, with the rim and menu lift.
- **Glass sheet:** the long-press sheet has 32dp top corners and solid glass. The item's cover and title sit on top, and its actions are 18dp frosted rows with icons.
- **Glass choice:** the frosted row used in dialogs and sheets (18dp, 14 × 12dp padding, optional leading icon). It squishes to 0.97 on press.

### Dynamic island (signature)
- **Compact:** a pure black pill wrapped around the camera hole (34dp tall or more, 150dp wide). It holds the cover in a progress ring (a 2dp accent arc) on the left and four audio-reactive bars on the right (bass to treble).
- **Peek:** widens to 80dp tall when a song changes, showing title and artist beside the cover, then shrinks back after 3 seconds.
- **Expanded:** a black card (up to 420dp wide, 216dp tall, 42dp radius) with the cover, title, the current synced lyric line in the accent, a draggable seek bar, then heart, previous, play (a 52dp white circle), next and open-app.
- **Motion:** opening springs with a slight overshoot (damping 0.8, stiffness 420); closing has no bounce (damping 1.0, stiffness 520). The decorative motion ticks at about 30 fps to save battery.

## Do's and Don'ts

### Do:
- **Do** start every screen with a backdrop (blurred cover, aurora or the user's picture) and put glass over it.
- **Do** give every glass edge the rim gradient and the top sheen (The Rim Light Rule).
- **Do** make glass nearly solid (95–97%) when there's nothing behind it to blur: dialogs, menus, sheets, and bars floating inside content.
- **Do** keep the accent gradient for the one main action on a surface; secondary actions are glass.
- **Do** let solid things squish (0.86–0.92) and glass swell (1.06–1.1) under the finger, springing back.
- **Do** take colours from theme roles, so the cover-colours mode recolours everything.
- **Do** make placeholder covers opaque. A translucent placeholder lets its own shadow show through as a dark square.
- **Do** let text that can hold song data take its direction from its content, so Arabic lines start on the right.

### Don't:
- **Don't** use Material's stock dialogs, pop-up menus or bottom sheets. Every one the app controls is glass.
- **Don't** put live blur on list items, small buttons or anything inside scrolling content (The One Live Blur Rule).
- **Don't** add a bounce to closing animations; an overshoot when the island folds back read as shaking.
- **Don't** rotate the island's cover or add other motion that isn't music-driven.
- **Don't** give the Dynamic island glass, tint or colour; it stays pure black so it blends with the camera hole.
- **Don't** use grey drop shadows; depth comes from coloured glows and the glass layers.

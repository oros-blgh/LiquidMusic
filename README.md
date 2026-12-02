# Liquid Music 2.1 — Kotlin / Jetpack Compose

Open-source Android music player and downloader for YouTube and local music.

## Features
- **Premium UI**: true-black design, Home feed (mood chips, Listen again, Quick picks, your library), floating mini player (swipe up to open, sideways to skip), full-screen player tinted by the album art with Up next / Lyrics / Related sheet, album-style collection pages, one shared song menu (radio, play next, like, save to playlist, download, go to artist, share)
- **Liked songs** works for streamed songs too, and listening **history** powers Home
- **Search** YouTube (NewPipe Extractor), or paste / share a **video or playlist link** straight into the app
- **Instant streaming** with gapless playback, a 512 MB stream cache and automatic re-resolving of expired stream URLs
- Real **queue** handled by the player: auto-advance, proper shuffle, repeat all / one, drag-free reordering, undo on remove, save as playlist
- **Lockscreen, notification, Bluetooth & headset controls** (Media3 MediaSession), pause on headphone unplug, audio focus
- **Resumes where you left off** — queue and position survive restarts; headset "play" works even after the app was closed
- **Synced lyrics** from LRCLIB (tap a line to jump to it)
- **Background downloads** (WorkManager): progress, retry, cancel, Wi-Fi-only option, download a whole playlist/queue at once
- Downloaded songs **play offline automatically**, even from saved queues and playlists
- **Library**: liked songs, sort by title / artist / recently added / most played / recently played, import files (reads their tags & cover), **scan the phone's own music**
- Playlists can hold streamed *and* local songs
- Sleep timer (incl. "end of this song"), playback speed, skip silence
- Home-screen widget with cover, previous / play-pause / next
- Accent colour presets + custom picker
- Stops playback when swiped away from recents (by design)

## Build
Open the folder in Android Studio → Build APK. Needs JDK 17 (see GRADLE_JDK_FIX.md).

## Notes
- NewPipeExtractor breaks whenever YouTube changes things — update its version in `app/build.gradle.kts` regularly.
- R8/minify is off: NewPipe needs keep rules before it can be enabled.

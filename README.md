# Liquid Music

An open-source Android music player for YouTube and local music, built with Kotlin, Jetpack Compose and Media3.

## Features
- Search YouTube for songs, artists and playlists, or paste/share a video or playlist link
- "Keep playing similar songs" built on YouTube's radio mixes, without remixes, reuploads or non-music
- Long-press songs in your library to select several: play, queue, save to a playlist, download or remove
- Instant streaming with a disk cache; downloads that keep running in the background
- Lockscreen, notification, Bluetooth and home-screen widget controls
- Playlists with custom covers, Liked songs, listening history
- Synced lyrics (LRCLIB), sleep timer, system equalizer, skip silence
- Themes (Deep, Black, Ink) and any accent colour
- Editable mood chips, adjustable interface and text size, and a long list of player, queue and Home options
- Queue tools (clear upcoming or played, remove repeats, clear all with undo)
- Storage breakdown and a danger zone (delete downloads, reset settings, erase all data)

## Building
Open the folder in Android Studio and run. Gradle must run on **JDK 17–21**
(the project pins 21 in `gradle/gradle-daemon-jvm.properties`). If you see
"Unsupported class file major version 69", set *Settings → Build Tools → Gradle → Gradle JDK* to JDK 21.

## Project layout
```
app/src/main/java/com/liquidmusic/app/
├── MainActivity.kt, LiquidApp.kt
├── data/        AppState (UI + playback state), Settings, Prefs, Moods, MusicDb, Extractor (NewPipe),
│                Covers, Downloads (WorkManager), Lyrics, LocalMedia, Storage, Http
├── player/      PlaybackService (ExoPlayer + MediaSession), stream resolving and caching
├── widget/      Home-screen widget
└── ui/
    ├── navigation/  App shell, routes, bottom dock, mini player, screen transitions
    ├── screens/     Home, Search, Library, Collection, Player, Song picker, settings/
    ├── sheets/      Song menu and playlist sheets
    ├── components/  Reusable UI: artwork, rows, controls, motion, dialogs, brand
    └── theme/       Colours and typography
```

## Credits
- [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) for YouTube data
- [LRCLIB](https://lrclib.net) for lyrics
- Bricolage Grotesque font (SIL Open Font License, see `FONT_LICENSE_OFL.txt`)

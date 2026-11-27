# Sur for Android

A sleek, minimalist, ad-free music player for Android (Android 8.0+ / API 26+) inspired by desktop **[Sur](https://github.com/dashaneka/Sur)** — built in Kotlin with Jetpack Compose, Material 3, AndroidX Media3 (`ExoPlayer` + `MediaSessionService`), and `NewPipeExtractor`.

## Features

- **Adaptive AMOLED Now Playing:** Dynamic cover-art color extraction (`Palette`) with smooth vertical/radial tint, slim seekbar, marquee titles, codec badge (`OPUS` / `M4A` / `FLAC` / `MP3`), and gesture controls (**swipe down** to collapse, **swipe left/right on cover art** to skip tracks).
- **Gapless Playback & Pre-Buffering:** Proactively resolves and queues the next track into ExoPlayer for seamless transitions across local and online audio.
- **Online Search, Auto-Radio & Offline Saving:** Search YouTube / YouTube Music or paste URLs, keep music flowing with **Auto-Radio** related tracks, and download best-quality audio directly to `Music/Sur` with **live % progress** and **embedded title, artist & square cover art** in `.m4a` files. Already-downloaded tracks automatically play offline with zero mobile data.
- **Synced Lyrics:** Live time-synced lyrics powered by [LRCLIB](https://lrclib.net) — auto-scrolls with playback and tap any line to seek.
- **Sleep Timer:** 15 / 30 / 45 / 60 min or *End of current track* with a gentle 3-second volume fade-out.
- **Universal Home Screen Widget & Lock-Screen Controls:** Compact 4×1 / resizable dark glass home-screen widget plus full Android lock-screen, Quick Settings, and Bluetooth `⏮` / `⏯` / `⏭` media controls.

## Build

```bash
./gradlew testDebugUnitTest assembleRelease
```

The shrunk universal release APK is written to `app/build/outputs/apk/release/app-release.apk`.

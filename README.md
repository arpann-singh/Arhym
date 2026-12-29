<p align="center">
  <img src="desktop/packaging/icons/AppIcon.png" alt="Arhym Logo" width="96" height="96">
</p>

<h1 align="center">
  <img src="https://fonts.gstatic.com/s/e/notoemoji/latest/1f3b5/512.webp" width="34" height="34" align="absmiddle" alt="🎵">
  Arhym — Your Sound, Your Rhythm
  <img src="https://fonts.gstatic.com/s/e/notoemoji/latest/2728/512.webp" width="34" height="34" align="absmiddle" alt="✨">
</h1>

<p align="center">
  <b>A cross-platform, ad-free, audiophile-grade music ecosystem across Android, Windows 11, Web, and Discord.</b><br>
  Built with Kotlin, Jetpack Compose, Liquid Glass UI, Native C/C++ Audio Engines, End-to-End Encrypted Multi-Device Sync, and JDA 6 + DAVE Voice.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-v2.4.1-9E1B32?style=for-the-badge&logo=android&logoColor=white" alt="Android v2.4.1">
  <img src="https://img.shields.io/badge/Windows-v2.1-9E1B32?style=for-the-badge&logo=windows11&logoColor=white" alt="Windows v2.1">
  <img src="https://img.shields.io/badge/Discord%20Bot-JDA%206%20%2B%20DAVE-5865F2?style=for-the-badge&logo=discord&logoColor=white" alt="Discord Bot">
  <img src="https://img.shields.io/badge/Web%20App-React%2019%20%2B%20Vite%208-0EA5E9?style=for-the-badge&logo=react&logoColor=white" alt="Web Player">
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.4.10-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose">
  <img src="https://img.shields.io/badge/Audio-FFmpeg%207.1.1%20%7C%20miniaudio%20%7C%20AAudio-10B981?style=flat-square" alt="Audio Engine">
  <img src="https://img.shields.io/badge/License-GPL--3.0-blue?style=flat-square" alt="GPL-3.0">
</p>

<p align="center">
  <img src="docs/arhym/hero-cover.jpg" alt="Arhym Cross-Platform Hero — Android v2.4 & Windows 11 v2.1" width="100%">
</p>

<p align="center">
  <img src="docs/wave-loop.webp" alt="Arhym Soundwave" width="220">
</p>

---

## <img src="https://fonts.gstatic.com/s/e/notoemoji/latest/1f4bb/512.webp" width="28" height="28" align="absmiddle" alt="💻"> Real Screenshots — Windows, Android & Discord

### Windows Desktop (`Arhym 2.1` — Velvet Crimson & Mica Frame)

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/arhym/windows-home.png" alt="Arhym Windows Home Screen" width="100%"><br>
      <b>Home Dashboard, Collapsible Sidebar & Top Picks</b>
    </td>
    <td width="50%" align="center">
      <img src="docs/arhym/windows-greeting.png" alt="Arhym Windows Greeting Card & Evening Mix" width="100%"><br>
      <b>Dynamic Greeting Header, Mood Chips & Recents</b>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/arhym/windows-mini-player.jpg" alt="Arhym Windows Mini-Player" width="100%"><br>
      <b>Floating Windows 11 Mini-Player</b>
    </td>
    <td width="50%" align="center">
      <img src="docs/arhym/qr-sync-lyrics.jpg" alt="QR LAN Pairing & Synced Lyrics" width="100%"><br>
      <b>QR LAN Account Pairing & Real-Time Synced Lyrics</b>
    </td>
  </tr>
</table>

### Android App (`Arhym 2.4.1` — Liquid Glass, Lyrics, Radio & Widgets)

<p align="center">
  <img src="docs/screenshots/01-player.jpg" alt="Android Now Playing" width="18%">
  <img src="docs/screenshots/02-lyrics.jpg" alt="Android Synced Lyrics" width="18%">
  <img src="docs/screenshots/03-explore.jpg" alt="Android Explore" width="18%">
  <img src="docs/screenshots/04-radio.jpg" alt="Android Radio" width="18%">
  <img src="docs/screenshots/05-together.jpg" alt="Android Listen Together" width="18%">
</p>

<p align="center">
  <img src="docs/arhym/android-widgets.jpg" alt="Arhym Android 13 Home Screen Widgets" width="68%"><br>
  <b>13 Custom Android Home-Screen Widgets + Song Recognition Card</b>
</p>

### Arhym Discord Bot (`:discord-bot` — Voice Channels & Multi-Device Sync)

<p align="center">
  <img src="docs/arhym/discord-bot.jpg" alt="Arhym Discord Bot in Voice Channel" width="46%"><br>
  <b>Exact-Title Search, Interactive Now Playing Controls, Liked Songs, Playlists & Connect Sync</b>
</p>

---

## <img src="https://fonts.gstatic.com/s/e/notoemoji/latest/1f525/512.webp" width="28" height="28" align="absmiddle" alt="🔥"> Core Features

### <img src="https://fonts.gstatic.com/s/e/notoemoji/latest/1f3a7/512.webp" width="22" height="22" align="absmiddle" alt="🎧"> Multi-Source Music & Media Hub
- **YouTube Music (InnerTube):** Home feed, Quick Picks, Charts, Moods & Genres, Artist pages (with Apple Music headers & SVG signatures), Albums, Comments, and authenticated library/playlists.
- **Exact-Title Search Engine (`SearchEngine.kt`):** Promotes exact title matches to the top on both Android, Windows, and Discord.
- **Spotify Integration:** Live Spotify catalog search, liked-songs & library sync, and CSV playlist import/export.
- **Lossless FLAC & High-Res Sources:** Built-in JioSaavn high-bitrate source + modular Add-on protocol with Wi-Fi / wired-output policies.
- **Local Music Library:** Android `MediaStore` scanning and Windows recursive folder scanning + full-window Drag-and-Drop.
- **Self-Hosted & Extended Media:** Subsonic / Navidrome client, Icecast & HLS Internet Radio, Podcasts with transcripts, SponsorBlock auto-skip, and floating Song Recognition (`Recognize.kt`).

### <img src="https://fonts.gstatic.com/s/e/notoemoji/latest/1f39b/512.webp" width="22" height="22" align="absmiddle" alt="🎛️"> Audiophile Audio Engine & DSP
- **Bit-Perfect Android Output (`C++17` NDK):** Direct USB-C DAC (`usb_iso.cpp`) and Exclusive `AAudio` (`aaudio_out.cpp`) bypassing Android's system resampler.
- **Native Windows Audio (`C` + `FFmpeg`):** Custom `otaudio.dll` (`miniaudio.h` WASAPI) + `otmedia.dll` (Windows 11 SMTC lock-screen & media keys) + JavaCV/FFmpeg `7.1.1` & `jFLAC`.
- **15-Band EQ & AutoEQ:** Built-in 15-band equalizer, preamp, stereo balance, and AutoEQ headphone profiles.
- **Custom DSP Pipeline:** `Space3D` spatial soundstage, ReplayGain loudness normalization, `0–12 s` Crossfade, Gapless Albums, and `900 ms` Fast Playback Start.

### <img src="https://fonts.gstatic.com/s/e/notoemoji/latest/1f4dd/512.webp" width="22" height="22" align="absmiddle" alt="📝"> 8-Provider Synced Lyrics Engine
- Aggregates word-synced, line-synced, and plain lyrics from **BetterLyrics, LyricsPlus, LrcRed, Paxsenix, SimpMusic, KuGou, NetEase, and YouTube Captions**.
- Includes automatic quality scoring, gap indicators, on-device translation, romanization & Japanese furigana readings, and offline disk caching.

### <img src="https://fonts.gstatic.com/s/e/notoemoji/latest/1f517/512.webp" width="22" height="22" align="absmiddle" alt="🔗"> Multi-Device Sync, QR Pairing & Listen Together
- **QR LAN Account Pairing (`SessionPairing.kt`):** Scan a QR code from Arhym Mobile to sign in on Windows Desktop or the Discord Bot and transfer your encrypted session + Connect group.
- **End-to-End Encrypted Connect (`ConnectSession.kt`):** `Schnorr` (`secp256k1`) + `HKDF` + `AES-GCM` device-to-device control and playback handoff over Nostr relays.
- **Listen Together (`RoomSession.kt`):** Real-time synchronized listening rooms with shared queue and voice frames.

### <img src="https://fonts.gstatic.com/s/e/notoemoji/latest/1f916/512.webp" width="22" height="22" align="absmiddle" alt="🤖"> Arhym Discord Bot (`:discord-bot`)
- **DAVE E2EE Voice (`JDA 6.3.1` + `libdave`):** Full Discord encrypted voice/video channel streaming via bundled FFmpeg (`48 kHz` stereo PCM).
- **Reliable Chunked Streaming:** `256 KB` HTTP `Range` chunked piping prevents YouTube mid-song stream drops.
- **Smart Playback & Account Commands:**
  - `/play <query> [artist] [mode]` · `/search` (top 5 buttons) · `/autoplay` (YouTube Music radio)
  - `/login` (QR pairing or cookie) · `/account` · `/liked` · `/like` · `/playlists` (25-playlist dropdown) · `/playlist <name>`
  - `/sync` (Connect multi-device handoff) · `/volume` · `/loop` · `/shuffle` · `/remove` · `/clear` · `/lyrics` · `/nowplaying`

---

## <img src="https://fonts.gstatic.com/s/e/notoemoji/latest/1f6e0/512.webp" width="28" height="28" align="absmiddle" alt="🛠️"> Tech Stack & Tools

| Module / Layer | Technologies & Libraries |
| :--- | :--- |
| **Shared Backbone (`:shared`, `:core`)** | Kotlin `2.4.10`, Ktor `3.5.2`, `kotlinx-serialization-json` `1.11.0`, `NewPipeExtractor` `v0.26.3`, `InnerTubeX` `v0.8.6`, Mozilla Rhino `1.8.1`, GraalJS `24.1.2`, Custom `secp256k1` + `AES-GCM` |
| **Android App (`:app`)** | Jetpack Compose BOM `2026.03.01`, Material 3, `MaterialKolor` `4.0.0`, `Haze` `1.7.1`, `Backdrop`, Coil 3 `3.0.4`, Media3 / ExoPlayer `1.11.0`, NDK `27.2` + CMake C++17, CameraX + ZXing, R8 + ART Profiles |
| **Windows Desktop (`:desktop`)** | Compose Multiplatform `1.12.2` (Skiko), JavaCV / FFmpeg `7.1.1-1.5.12`, `jFLAC` `1.5.2`, Native C `otaudio.dll` (`miniaudio.h`) & `otmedia.dll` (SMTC), Win32 DPAPI + DWM Mica (`JNA 5.17.0`), SQLite JDBC, **Inno Setup** |
| **Discord Bot (`:discord-bot`)** | JDA `6.3.1`, `moe.kyokobot.libdave` (`0.1.2`/`0.1.3`), Bundled FFmpeg `7.1.1`, `NewPipeExtractor`, ZXing QR |
| **Web Ecosystem (`web/`)** | React `19.3.1`, TypeScript `7.0.2`, Vite `8.3.4`, Tailwind CSS `4.3.3`, Zustand `5.0.15`, TanStack Query, `youtubei.js`, `shaka-player`, `hls.js`, WXT Browser Extension |

---

## <img src="https://fonts.gstatic.com/s/e/notoemoji/latest/1f680/512.webp" width="28" height="28" align="absmiddle" alt="🚀"> Building & Running

> **Prerequisite:** JDK 21 (`JAVA_HOME` pointing to JBR/JDK 21).

### Android APK (`Arhym 2.4.1`)
```powershell
.\gradlew.bat :app:assembleRelease
```
Signed APKs are generated under `app/build/outputs/apk/release/`.

### Windows Desktop (`Arhym 2.1`)
```powershell
.\gradlew.bat :desktop:run
# Or package portable / installer:
.\gradlew.bat :desktop:createReleaseDistributable
```

### Arhym Discord Bot (`:discord-bot`)
1. Set `DISCORD_BOT_TOKEN` or paste your bot token into `discord-bot/bot_token.txt`.
2. Build & run:
```powershell
.\gradlew.bat :discord-bot:installDist
.\discord-bot\run-bot.bat
```

---

<p align="center">
  <b>Arhym</b> — <i>Your Sound, Your Rhythm</i><br>
  Licensed under <a href="LICENSE">GPL-3.0</a>
</p>

# Arhym Discord Bot

Plays music in Discord **Voice & Video** channels using **Arhym's exact-title search engine**, **NewPipe stream resolver**, **bundled FFmpeg (48 kHz stereo)**, and **synced lyrics**.

## Setup & Run
1. Create a bot in the [Discord Developer Portal](https://discord.com/developers/applications) and enable **Voice** permissions (`Connect`, `Speak`, `Use Voice Activity`).
2. Save your token in `discord-bot/bot_token.txt` (or set `DISCORD_BOT_TOKEN` env var).
3. Run from `G:\arhym\Opentune`:
   ```powershell
   $env:JAVA_HOME = "C:\Users\Candy\.jdks\jbr-21.0.11"
   .\gradlew.bat :discord-bot:run --no-daemon
   ```

## Slash Commands
- `/play <query>` — Exact-title search & stream into your current Voice/Video channel
- `/pause` — Pause / resume playback
- `/skip` — Skip to next track
- `/queue` — View current & queued tracks
- `/lyrics` — Fetch lyrics via Arhym's `LyricsRepository`
- `/stop` — Stop & disconnect

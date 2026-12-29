package com.arhym.discord

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.opentune.data.Http
import com.opentune.data.SecretSealer
import com.opentune.data.account.AccountStore
import com.opentune.data.account.Lan
import com.opentune.data.account.PairingOffer
import com.opentune.data.account.PairingReceiver
import com.opentune.data.connect.CTrack
import com.opentune.data.connect.ConnectGroup
import com.opentune.data.connect.ConnectPlayer
import com.opentune.data.connect.ConnectSession
import com.opentune.data.connect.ConnectView
import com.opentune.data.connect.Snapshot
import com.opentune.data.innertube.Innertube
import com.opentune.data.innertube.InnertubeParser
import com.opentune.data.lyrics.Lyrics
import com.opentune.data.lyrics.LyricsRepository
import com.opentune.data.model.LikeStatus
import com.opentune.data.model.SearchResult
import com.opentune.data.model.Song
import com.opentune.data.model.UserPlaylist
import com.opentune.data.search.SearchEngine
import com.opentune.data.together.RelayPool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import moe.kyokobot.libdave.NativeDaveFactory
import moe.kyokobot.libdave.jda.LDJDADaveSessionFactory
import net.dv8tion.jda.api.EmbedBuilder
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.JDABuilder
import net.dv8tion.jda.api.audio.AudioModuleConfig
import net.dv8tion.jda.api.audio.AudioSendHandler
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.selections.StringSelectMenu
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import net.dv8tion.jda.api.interactions.commands.OptionType
import net.dv8tion.jda.api.interactions.commands.build.Commands
import net.dv8tion.jda.api.interactions.commands.build.OptionData
import net.dv8tion.jda.api.requests.GatewayIntent
import net.dv8tion.jda.api.utils.FileUpload
import okhttp3.RequestBody.Companion.toRequestBody
import org.bytedeco.javacpp.Loader
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.concurrent.thread
import kotlin.math.roundToInt

private val VELVET_CRIMSON = Color(0x9E, 0x1B, 0x32)
private val botScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private val botDataDir = File(System.getProperty("user.home"), ".ArhymDiscordBot").apply { mkdirs() }
private val connectKeyFile = File(botDataDir, "connect.key")

private val NOSTR_RELAYS = listOf(
    "wss://relay.damus.io",
    "wss://nos.lol",
    "wss://relay.snort.social",
)

enum class LoopMode { OFF, TRACK, QUEUE }

/** Resolves YouTube Music audio stream URLs via NewPipeExtractor (same engine as Arhym Desktop/Android). */
object BotStreamResolver {
    private val initialized by lazy {
        NewPipe.init(object : Downloader() {
            override fun execute(request: Request): Response {
                val builder = okhttp3.Request.Builder().url(request.url())
                request.headers().forEach { (k, vals) -> vals.forEach { v -> builder.addHeader(k, v) } }
                val body = request.dataToSend()?.toRequestBody()
                when (request.httpMethod()) {
                    "POST" -> builder.post(body ?: ByteArray(0).toRequestBody())
                    "HEAD" -> builder.head()
                    else -> builder.get()
                }
                Http.client.newCall(builder.build()).execute().use { res ->
                    return Response(res.code, res.message, res.headers.toMultimap(), res.body?.string(), res.request.url.toString())
                }
            }
        })
    }

    fun resolveAudioUrls(videoId: String): List<String> {
        initialized
        val extractor = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
        extractor.fetchPage()
        val streams = extractor.audioStreams.filter {
            !it.content.isNullOrBlank() && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
        }
        val webm = streams.filter { it.format?.mimeType == "audio/webm" }.sortedByDescending { it.averageBitrate }
        val mp4 = streams.filter { it.format?.mimeType == "audio/mp4" }.sortedByDescending { it.averageBitrate }
        val rest = streams.filter { it.format?.mimeType != "audio/webm" && it.format?.mimeType != "audio/mp4" }
            .sortedByDescending { it.averageBitrate }
        val urls = (webm + mp4 + rest).mapNotNull { it.content }.distinct()
        if (urls.isEmpty()) error("No playable stream found for $videoId")
        return urls
    }
}

/**
 * Per-guild voice player streaming 20ms 48kHz 16-bit big-endian stereo PCM frames via bundled FFmpeg.
 */
class GuildMusicPlayer(
    private val guild: Guild,
    private val onTrackStart: (Song) -> Unit,
    private val onQueueEnd: () -> Unit,
) : AudioSendHandler {
    val queue = CopyOnWriteArrayList<Song>()
    @Volatile var current: Song? = null
    @Volatile var paused: Boolean = false
    @Volatile var autoplay: Boolean = true
    @Volatile var loopMode: LoopMode = LoopMode.OFF
    @Volatile var volumePercent: Int = 100
    @Volatile var startedAtMs: Long = 0L

    private val playedHistory = LinkedHashSet<String>()
    @Volatile private var ffmpegProc: Process? = null
    @Volatile private var audioStream: InputStream? = null
    @Volatile private var readerThread: Thread? = null
    @Volatile private var stopping = false
    @Volatile private var loggedFirstFrame = false

    private val frameBytes = 3840 // 20ms @ 48kHz stereo 16-bit
    private val frameBuf = ByteArray(frameBytes)
    private val byteBuf: ByteBuffer = ByteBuffer.wrap(frameBuf)

    @Synchronized
    fun enqueue(song: Song, playNext: Boolean = false, playNow: Boolean = false): Boolean {
        if (playNow) {
            queue.add(0, song)
            playNextTrack()
            return true
        }
        if (current == null && ffmpegProc == null) {
            queue.add(song)
            playNextTrack()
            return true
        }
        if (playNext) queue.add(0, song) else queue.add(song)
        return false
    }

    @Synchronized
    fun enqueueAll(songs: List<Song>, replaceQueue: Boolean = false) {
        if (songs.isEmpty()) return
        if (replaceQueue) {
            queue.clear()
            queue.addAll(songs)
            playNextTrack()
        } else {
            val idle = current == null && ffmpegProc == null
            queue.addAll(songs)
            if (idle) playNextTrack()
        }
    }

    @Synchronized
    fun playNextTrack() {
        stopCurrentProcess()
        val prev = current
        val next = when {
            loopMode == LoopMode.TRACK && prev != null -> prev
            else -> {
                if (loopMode == LoopMode.QUEUE && prev != null) queue.add(prev)
                if (queue.isNotEmpty()) queue.removeAt(0) else null
            }
        }
        current = next
        if (next == null) {
            if (autoplay && prev != null && !stopping) {
                botScope.launch {
                    try {
                        val upNext = InnertubeParser.parseWatchQueue(Innertube.next(prev.videoId))
                            .firstOrNull { it.videoId != prev.videoId && it.videoId !in playedHistory }
                            ?: InnertubeParser.parseWatchQueue(Innertube.next(prev.videoId))
                                .firstOrNull { it.videoId != prev.videoId }
                        if (upNext != null && current == null && !stopping) {
                            println("[ArhymAutoplay] Queuing next: ${upNext.title}")
                            enqueue(upNext)
                        } else {
                            onQueueEnd()
                        }
                    } catch (t: Throwable) {
                        System.err.println("[ArhymAutoplay] Failed: ${t.message}")
                        onQueueEnd()
                    }
                }
            } else {
                onQueueEnd()
            }
            return
        }
        playedHistory.add(next.videoId)
        if (playedHistory.size > 60) playedHistory.remove(playedHistory.first())
        paused = false
        loggedFirstFrame = false
        startedAtMs = System.currentTimeMillis()
        onTrackStart(next)
        readerThread = thread(start = true, isDaemon = true, name = "arhym-voice-${guild.id}") {
            try {
                val urls = BotStreamResolver.resolveAudioUrls(next.videoId)
                val probeUrl = selectWorkingUrl(urls, next.title)
                val ffmpegBin = Loader.load(org.bytedeco.ffmpeg.ffmpeg::class.java)
                val proc = ProcessBuilder(
                    ffmpegBin,
                    "-loglevel", "warning",
                    "-i", "pipe:0",
                    "-vn",
                    "-f", "s16be",
                    "-ar", "48000",
                    "-ac", "2",
                    "pipe:1",
                ).start()
                ffmpegProc = proc
                audioStream = proc.inputStream
                thread(start = true, isDaemon = true, name = "arhym-ffmpeg-in-${guild.id}") {
                    try {
                        proc.outputStream.use { out ->
                            streamWithRanges(probeUrl, out) { stopping || current !== next }
                        }
                    } catch (t: Throwable) {
                        if (!stopping && current === next) {
                            System.err.println("[ArhymStream] Stream interrupted for ${next.title}: ${t.message}")
                        }
                        runCatching { proc.outputStream.close() }
                    }
                }
                thread(start = true, isDaemon = true, name = "arhym-ffmpeg-err-${guild.id}") {
                    proc.errorStream.bufferedReader().forEachLine { line ->
                        System.err.println("[ArhymFFmpeg] $line")
                    }
                }
                val code = proc.waitFor()
                println("[ArhymVoice] FFmpeg exited with code $code for ${next.title}")
            } catch (t: Throwable) {
                System.err.println("[ArhymVoice] Playback error for ${next.title}: ${t.message}")
                t.printStackTrace()
            } finally {
                val wasStopping = stopping
                ffmpegProc = null
                audioStream = null
                if (!wasStopping && current === next) {
                    playNextTrack()
                }
            }
        }
    }

    private fun selectWorkingUrl(urls: List<String>, title: String): String {
        for (u in urls) {
            val req = okhttp3.Request.Builder()
                .url(u)
                .header("Range", "bytes=0-1023")
                .header("Referer", "https://www.youtube.com/")
                .header("Origin", "https://www.youtube.com")
                .build()
            Http.client.newCall(req).execute().use { res ->
                if (res.isSuccessful || res.code == 206) {
                    println("[ArhymVoice] Streaming $title (${res.code}) via chunked Range -> FFmpeg")
                    return u
                }
                System.err.println("[ArhymVoice] Stream candidate returned HTTP ${res.code}, trying next...")
            }
        }
        error("All stream URLs returned HTTP 403/error for $title")
    }

    private fun streamWithRanges(url: String, out: java.io.OutputStream, isStopped: () -> Boolean) {
        val chunkSize = 256L * 1024L
        var offset = 0L
        var totalSize = -1L
        while (!isStopped() && (totalSize < 0L || offset < totalSize)) {
            val end = if (totalSize > 0L) minOf(offset + chunkSize - 1, totalSize - 1) else offset + chunkSize - 1
            var bytes: ByteArray? = null
            var isFullResponse = false
            var lastErr: Throwable? = null
            for (attempt in 1..4) {
                if (isStopped()) return
                try {
                    val req = okhttp3.Request.Builder()
                        .url(url)
                        .header("Range", "bytes=$offset-$end")
                        .header("Referer", "https://www.youtube.com/")
                        .header("Origin", "https://www.youtube.com")
                        .build()
                    Http.client.newCall(req).execute().use { res ->
                        if (!res.isSuccessful && res.code != 206) error("HTTP ${res.code}")
                        if (totalSize < 0L) {
                            val cr = res.header("Content-Range")
                            val parsedTotal = cr?.substringAfterLast('/')?.toLongOrNull()
                            if (parsedTotal != null) totalSize = parsedTotal
                        }
                        isFullResponse = res.code == 200
                        bytes = res.body.bytes()
                    }
                    break
                } catch (t: Throwable) {
                    lastErr = t
                    Thread.sleep(250L * attempt)
                }
            }
            val chunk = bytes ?: throw (lastErr ?: error("Chunk download failed at offset $offset"))
            if (chunk.isEmpty()) break
            out.write(chunk)
            out.flush()
            offset += chunk.size
            if (isFullResponse) break
        }
    }

    @Synchronized
    fun stopAll() {
        stopping = true
        queue.clear()
        current = null
        loopMode = LoopMode.OFF
        stopCurrentProcess()
        stopping = false
    }

    private fun stopCurrentProcess() {
        ffmpegProc?.destroyForcibly()
        ffmpegProc?.waitFor(500, TimeUnit.MILLISECONDS)
        ffmpegProc = null
        runCatching { audioStream?.close() }
        audioStream = null
    }

    override fun canProvide(): Boolean {
        if (paused) return false
        val stream = audioStream ?: return false
        return try {
            var read = 0
            while (read < frameBytes) {
                val n = stream.read(frameBuf, read, frameBytes - read)
                if (n < 0) return false
                read += n
            }
            val vol = volumePercent
            if (vol != 100) {
                val scale = vol / 100.0
                var i = 0
                while (i < frameBytes) {
                    val sample = ((frameBuf[i].toInt() shl 8) or (frameBuf[i + 1].toInt() and 0xFF)).toShort()
                    val scaled = (sample * scale).roundToInt().coerceIn(-32768, 32767)
                    frameBuf[i] = (scaled shr 8).toByte()
                    frameBuf[i + 1] = (scaled and 0xFF).toByte()
                    i += 2
                }
            }
            byteBuf.position(0)
            byteBuf.limit(frameBytes)
            if (!loggedFirstFrame) {
                loggedFirstFrame = true
                println("[ArhymVoice] First 20ms PCM frame ready for ${current?.title}")
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    override fun provide20MsAudio(): ByteBuffer = byteBuf

    override fun isOpus(): Boolean = false
}

/**
 * Bridges Arhym's Connect multi-device sync protocol (over Nostr relays) to the Discord bot.
 */
object BotConnectManager {
    private val myId = "discord-" + UUID.randomUUID().toString().take(8)
    val view = MutableStateFlow(ConnectView(myId, "Arhym Discord Bot"))
    @Volatile var group: ConnectGroup? = null
        private set
    @Volatile private var session: ConnectSession? = null
    @Volatile private var pool: RelayPool? = null
    @Volatile private var activeGuildPlayer: (() -> GuildMusicPlayer?)? = null

    fun restore(playerLookup: () -> GuildMusicPlayer?) {
        activeGuildPlayer = playerLookup
        if (connectKeyFile.isFile) {
            ConnectGroup.parse(runCatching { connectKeyFile.readText() }.getOrNull())?.let { join(it) }
        }
    }

    fun join(newGroup: ConnectGroup) {
        disconnect(clearFile = false)
        group = newGroup
        runCatching { connectKeyFile.writeText(newGroup.encoded) }
        val filter = buildJsonObject {
            put("kinds", JsonArray(listOf(JsonPrimitive(ConnectSession.KIND))))
            put("#t", JsonArray(listOf(JsonPrimitive(newGroup.tag))))
            put("since", JsonPrimitive(System.currentTimeMillis() / 1000 - 10))
        }
        val rPool = RelayPool(NOSTR_RELAYS, listOf(filter))
        pool = rPool
        val bridgePlayer = object : ConnectPlayer {
            override fun snapshot(): Snapshot? {
                val p = activeGuildPlayer?.invoke() ?: return null
                val cur = p.current
                val pos = if (cur != null && !p.paused) (System.currentTimeMillis() - p.startedAtMs).coerceAtLeast(0L) else 0L
                return Snapshot(
                    track = cur?.toCTrack(),
                    private = false,
                    playing = cur != null && !p.paused,
                    pos = pos,
                    queue = p.queue.map { it.toCTrack() },
                    volume = (p.volumePercent / 100f).coerceIn(0f, 1.5f),
                    shuffle = false,
                    repeat = when (p.loopMode) {
                        LoopMode.OFF -> "off"
                        LoopMode.TRACK -> "one"
                        LoopMode.QUEUE -> "all"
                    },
                )
            }

            override fun play() { activeGuildPlayer?.invoke()?.paused = false }
            override fun pause() { activeGuildPlayer?.invoke()?.paused = true }
            override fun next() { activeGuildPlayer?.invoke()?.playNextTrack() }
            override fun previous() {}
            override fun seekTo(ms: Long) {}
            override fun setVolume(v: Float) {
                activeGuildPlayer?.invoke()?.volumePercent = (v * 100).roundToInt().coerceIn(1, 150)
            }
            override fun setShuffle(on: Boolean, smart: Boolean) {
                if (on) activeGuildPlayer?.invoke()?.queue?.shuffle()
            }
            override fun setAutoplay(on: Boolean) {}
            override fun setRepeat(mode: String) {
                activeGuildPlayer?.invoke()?.loopMode = when (mode) {
                    "one" -> LoopMode.TRACK
                    "all" -> LoopMode.QUEUE
                    else -> LoopMode.OFF
                }
            }
            override fun playTrack(t: CTrack) {
                activeGuildPlayer?.invoke()?.enqueue(t.toSong(), playNow = true)
            }
            override fun addToQueue(ts: List<CTrack>) {
                activeGuildPlayer?.invoke()?.enqueueAll(ts.map { it.toSong() }, replaceQueue = false)
            }
            override fun playNext(ts: List<CTrack>) {
                val p = activeGuildPlayer?.invoke() ?: return
                ts.asReversed().forEach { p.enqueue(it.toSong(), playNext = true) }
            }
            override fun playQueued(at: Int, id: String): Boolean {
                val p = activeGuildPlayer?.invoke() ?: return false
                if (at !in p.queue.indices) return false
                val target = p.queue.removeAt(at)
                p.enqueue(target, playNow = true)
                return true
            }
            override fun removeQueued(at: Int, id: String): Boolean {
                val p = activeGuildPlayer?.invoke() ?: return false
                if (at !in p.queue.indices) return false
                p.queue.removeAt(at)
                return true
            }
            override fun load(queue: List<CTrack>, index: Int, pos: Long, playing: Boolean): Boolean {
                val p = activeGuildPlayer?.invoke() ?: return false
                val sliced = queue.drop(index.coerceAtLeast(0)).map { it.toSong() }
                p.enqueueAll(sliced, replaceQueue = true)
                p.paused = !playing
                return true
            }
        }
        session = ConnectSession(
            group = newGroup,
            myId = myId,
            myName = "Arhym Discord Bot",
            form = "desktop",
            player = bridgePlayer,
            transport = rPool,
            view = view,
            notice = { _, _ -> },
            scope = botScope,
            moved = { secret -> ConnectGroup.parse(secret)?.let { join(it) } },
        ).also { it.start() }
    }

    fun disconnect(clearFile: Boolean = true) {
        session?.stop()
        session = null
        pool?.close()
        pool = null
        group = null
        if (clearFile) runCatching { connectKeyFile.delete() }
        view.value = ConnectView(myId, "Arhym Discord Bot")
    }
}

private fun Song.toCTrack() = CTrack(
    id = videoId,
    title = title,
    artist = artist,
    thumb = thumbnailUrl,
    length = durationText,
)

private fun CTrack.toBotSong() = Song(
    videoId = id,
    title = title,
    artist = artist,
    thumbnailUrl = thumb,
    durationText = length,
)

private fun parseDurationMs(text: String): Long {
    val parts = text.split(':').mapNotNull { it.toLongOrNull() }
    return when (parts.size) {
        2 -> (parts[0] * 60 + parts[1]) * 1000L
        3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
        else -> 0L
    }
}

private fun renderQrPng(text: String, size: Int = 320): ByteArray {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val img = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
    for (x in 0 until size) {
        for (y in 0 until size) {
            img.setRGB(x, y, if (matrix.get(x, y)) 0x111111 else 0xFFFFFF)
        }
    }
    return ByteArrayOutputStream().use { out ->
        ImageIO.write(img, "png", out)
        out.toByteArray()
    }
}

class ArhymBotListener : ListenerAdapter() {
    val players = ConcurrentHashMap<Long, GuildMusicPlayer>()
    private val textChannels = ConcurrentHashMap<Long, MessageChannel>()
    private val pendingSearches = ConcurrentHashMap<String, List<Song>>()
    private val pendingPlaylists = ConcurrentHashMap<String, List<UserPlaylist>>()
    @Volatile var lastActiveGuildId: Long? = null

    fun playerFor(guild: Guild): GuildMusicPlayer {
        lastActiveGuildId = guild.idLong
        return players.computeIfAbsent(guild.idLong) {
            GuildMusicPlayer(
                guild = guild,
                onTrackStart = { song ->
                    textChannels[guild.idLong]?.let { ch -> sendNowPlaying(ch, song, guild) }
                },
                onQueueEnd = {
                    textChannels[guild.idLong]?.sendMessage("Queue finished. Use `/play` or `/liked` to keep playing.")?.queue()
                },
            )
        }
    }

    private fun sendNowPlaying(channel: MessageChannel, song: Song, guild: Guild) {
        val p = players[guild.idLong]
        val loopLabel = when (p?.loopMode ?: LoopMode.OFF) {
            LoopMode.OFF -> "Off"
            LoopMode.TRACK -> "Track"
            LoopMode.QUEUE -> "Queue"
        }
        val embed = EmbedBuilder()
            .setColor(VELVET_CRIMSON)
            .setTitle(song.title)
            .setDescription("by **${song.artist}**" + (song.durationText?.let { "  •  `$it`" } ?: ""))
            .setThumbnail(song.thumbnailUrl)
            .setFooter("Arhym • Vol ${p?.volumePercent ?: 100}% • Loop: $loopLabel • Autoplay: ${if (p?.autoplay != false) "On" else "Off"} • Queue: ${p?.queue?.size ?: 0}")
            .build()
        channel.sendMessageEmbeds(embed)
            .setComponents(
                ActionRow.of(
                    Button.primary("arhym:pause", if (p?.paused == true) "Resume" else "Pause"),
                    Button.secondary("arhym:skip", "Skip"),
                    Button.success("arhym:like", "Like"),
                    Button.secondary("arhym:lyrics", "Lyrics"),
                    Button.danger("arhym:stop", "Stop"),
                ),
            )
            .queue()
    }

    private suspend fun searchSongs(query: String, artistFilter: String?): List<Song> {
        val raw = InnertubeParser.parseSearch(Innertube.search(query))
        val promoted = SearchEngine.promoteExactTitleMatches(raw, query)
        val songs = promoted.mapNotNull { r ->
            (r as? SearchResult.TopTrack)?.song ?: (r as? SearchResult.Track)?.song
        }.distinctBy { it.videoId }
        if (artistFilter.isNullOrBlank()) return songs
        val needle = artistFilter.trim().lowercase()
        val matching = songs.filter { it.artist.lowercase().contains(needle) }
        return matching.ifEmpty { songs }
    }

    private fun connectVoiceOrExplain(
        guild: Guild,
        player: GuildMusicPlayer,
        vc: net.dv8tion.jda.api.entities.channel.middleman.AudioChannel,
        replyError: (String) -> Unit,
    ): Boolean {
        return try {
            guild.audioManager.sendingHandler = player
            guild.audioManager.openAudioConnection(vc)
            true
        } catch (e: net.dv8tion.jda.api.exceptions.InsufficientPermissionException) {
            replyError(
                "Missing Discord permission **`${e.permission.getName()}`** in **${vc.name}**! " +
                    "Give the **Arhym** role **Connect** & **Speak** permissions (or check the channel's permission overrides)."
            )
            false
        } catch (t: Throwable) {
            replyError("Could not join **${vc.name}**: ${t.message}")
            false
        }
    }

    private fun ensureVoiceChannel(event: SlashCommandInteractionEvent): net.dv8tion.jda.api.entities.channel.middleman.AudioChannel? {
        val vc = event.member?.voiceState?.channel
        if (vc == null) {
            event.hook.sendMessage("Join a Discord Voice/Video channel first!").queue()
            return null
        }
        val guild = event.guild ?: return null
        val player = playerFor(guild)
        return if (connectVoiceOrExplain(guild, player, vc) { msg -> event.hook.sendMessage(msg).queue() }) vc else null
    }

    override fun onSlashCommandInteraction(event: SlashCommandInteractionEvent) {
        val guild = event.guild ?: return
        textChannels[guild.idLong] = event.channel
        val player = playerFor(guild)

        when (event.name) {
            "play" -> {
                val query = event.getOption("query")?.asString?.trim().orEmpty()
                val artist = event.getOption("artist")?.asString?.trim()
                val mode = event.getOption("mode")?.asString ?: "queue"
                if (query.isEmpty()) {
                    event.reply("Provide a song name or query.").setEphemeral(true).queue()
                    return
                }
                val vc = event.member?.voiceState?.channel
                if (vc == null) {
                    event.reply("Join a Voice or Video channel first!").setEphemeral(true).queue()
                    return
                }
                event.deferReply().queue()
                botScope.launch {
                    try {
                        val song = searchSongs(query, artist).firstOrNull()
                        if (song == null) {
                            event.hook.sendMessage("No matching track found for **$query**.").queue()
                            return@launch
                        }
                        if (!connectVoiceOrExplain(guild, player, vc) { msg -> event.hook.sendMessage(msg).queue() }) return@launch
                        val startedNow = player.enqueue(
                            song = song,
                            playNext = mode == "play_next",
                            playNow = mode == "play_now",
                        )
                        when {
                            startedNow -> event.hook.sendMessage("Playing **${song.title}** by ${song.artist} in **${vc.name}**.").queue()
                            mode == "play_next" -> event.hook.sendMessage("Up next: **${song.title}** by ${song.artist}.").queue()
                            else -> event.hook.sendMessage("Queued **${song.title}** by ${song.artist} (#${player.queue.size}).").queue()
                        }
                    } catch (t: Throwable) {
                        event.hook.sendMessage("Error: ${t.message}").queue()
                    }
                }
            }

            "search" -> {
                val query = event.getOption("query")?.asString?.trim().orEmpty()
                val artist = event.getOption("artist")?.asString?.trim()
                if (query.isEmpty()) {
                    event.reply("Provide a search query.").setEphemeral(true).queue()
                    return
                }
                event.deferReply().queue()
                botScope.launch {
                    val top5 = searchSongs(query, artist).take(5)
                    if (top5.isEmpty()) {
                        event.hook.sendMessage("No songs found for **$query**.").queue()
                        return@launch
                    }
                    val token = UUID.randomUUID().toString().take(8)
                    pendingSearches[token] = top5
                    val desc = top5.mapIndexed { idx, s ->
                        "**${idx + 1}.** ${s.title} — *${s.artist}*" + (s.durationText?.let { " (`$it`)" } ?: "")
                    }.joinToString("\n")
                    val buttons = top5.indices.map { idx ->
                        Button.primary("arhym:pick:$token:$idx", "${idx + 1}")
                    }
                    event.hook.sendMessageEmbeds(
                        EmbedBuilder().setColor(VELVET_CRIMSON).setTitle("Search: $query").setDescription(desc).build(),
                    ).setComponents(ActionRow.of(buttons)).queue()
                }
            }

            "login" -> {
                val cookie = event.getOption("cookie")?.asString?.trim()
                event.deferReply(true).queue()
                botScope.launch {
                    if (!cookie.isNullOrBlank()) {
                        if (!AccountStore.hasSession(cookie)) {
                            event.hook.sendMessage("Invalid YouTube Music cookie — missing required session cookies (`SAPISID`/`__Secure-3PAPISID`).").queue()
                            return@launch
                        }
                        AccountStore.signIn(cookie)
                        AccountStore.refreshProfile()
                        val acc = AccountStore.account.value
                        event.hook.sendMessage("Signed in to Arhym as **${acc?.name ?: "YouTube Music User"}** (${acc?.email ?: "connected"}).").queue()
                        return@launch
                    }

                    val receiver = PairingReceiver(take = setOf("connect"))
                    val offer = receiver.offer
                    val qrPng = renderQrPng(offer.link)
                    val embed = EmbedBuilder()
                        .setColor(VELVET_CRIMSON)
                        .setTitle("Pair Arhym Account")
                        .setDescription(
                            "Scan this QR code in **Arhym Mobile** → **Settings → Pair / Connect**.\n\n" +
                                "Not on the same Wi-Fi? Use `/login cookie:<your_ytm_cookie>`."
                        )
                        .setImage("attachment://arhym-pair.png")
                        .build()
                    event.hook.sendMessageEmbeds(embed)
                        .addFiles(FileUpload.fromData(qrPng, "arhym-pair.png"))
                        .queue()

                    botScope.launch {
                        try {
                            receiver.receive(extras = { ex ->
                                ex.connect?.let { ConnectGroup.parse(it)?.let(BotConnectManager::join) }
                                setOf("connect")
                            }) { receivedCookie ->
                                if (!AccountStore.hasSession(receivedCookie)) return@receive false
                                AccountStore.signIn(receivedCookie)
                                true
                            }
                            AccountStore.refreshProfile()
                            val acc = AccountStore.account.value
                            event.hook.sendMessage("Paired & signed in as **${acc?.name ?: "Arhym User"}**!").setEphemeral(true).queue()
                        } catch (_: Throwable) {
                        } finally {
                            runCatching { receiver.close() }
                        }
                    }
                }
            }

            "account" -> {
                val signedIn = AccountStore.signedIn.value
                val acc = AccountStore.account.value
                val connectCount = BotConnectManager.view.value.devices.size
                val msg = if (signedIn) {
                    "Signed in as **${acc?.name ?: "Arhym User"}** (${acc?.email ?: "no email"})\n" +
                        "Connect Multi-Device Sync: ${if (BotConnectManager.group != null) "Active ($connectCount other devices)" else "Not paired (`/sync`)"}"
                } else {
                    "Not signed in. Run `/login` to pair with Arhym Mobile or sign in with your YouTube Music cookie."
                }
                event.reply(msg).setEphemeral(true).queue()
            }

            "logout" -> {
                AccountStore.signOut()
                BotConnectManager.disconnect()
                event.reply("Signed out of Arhym account and disconnected multi-device sync.").setEphemeral(true).queue()
            }

            "liked" -> {
                if (!AccountStore.signedIn.value) {
                    event.reply("Sign in first with `/login` to access your Liked Songs.").setEphemeral(true).queue()
                    return
                }
                val shuffle = event.getOption("shuffle")?.asBoolean ?: false
                event.deferReply().queue()
                botScope.launch {
                    try {
                        val vc = ensureVoiceChannel(event) ?: return@launch
                        val res = Innertube.browse("FEmusic_liked_videos")
                        val songs = InnertubeParser.parsePlaylistShelf(res)?.songs.orEmpty().toMutableList()
                        if (songs.isEmpty()) {
                            event.hook.sendMessage("No liked songs found on this account.").queue()
                            return@launch
                        }
                        if (shuffle) songs.shuffle()
                        player.enqueueAll(songs, replaceQueue = true)
                        event.hook.sendMessage("Playing **${songs.size} Liked Songs**${if (shuffle) " (shuffled)" else ""} in **${vc.name}**.").queue()
                    } catch (t: Throwable) {
                        event.hook.sendMessage("Failed to load Liked Songs: ${t.message}").queue()
                    }
                }
            }

            "like" -> {
                val cur = player.current
                if (cur == null) {
                    event.reply("Nothing is playing right now.").setEphemeral(true).queue()
                    return
                }
                if (!AccountStore.signedIn.value) {
                    event.reply("Sign in first with `/login` to like tracks.").setEphemeral(true).queue()
                    return
                }
                event.deferReply(true).queue()
                botScope.launch {
                    runCatching { Innertube.rate(cur.videoId, LikeStatus.LIKE) }
                        .onSuccess { event.hook.sendMessage("Liked **${cur.title}** on your Arhym account.").queue() }
                        .onFailure { event.hook.sendMessage("Failed to like track: ${it.message}").queue() }
                }
            }

            "playlists" -> {
                if (!AccountStore.signedIn.value) {
                    event.reply("Sign in first with `/login` to view your playlists.").setEphemeral(true).queue()
                    return
                }
                event.deferReply().queue()
                botScope.launch {
                    try {
                        val lists = InnertubeParser.parseUserPlaylists(Innertube.browse("FEmusic_liked_playlists")).take(25)
                        if (lists.isEmpty()) {
                            event.hook.sendMessage("No playlists found on your account.").queue()
                            return@launch
                        }
                        val token = UUID.randomUUID().toString().take(8)
                        pendingPlaylists[token] = lists
                        val menuBuilder = StringSelectMenu.create("arhym:plselect:$token")
                            .setPlaceholder("Choose a playlist to play (${lists.size} found)...")
                        lists.forEachIndexed { idx, pl ->
                            menuBuilder.addOption(
                                pl.title.take(100),
                                idx.toString(),
                                pl.subtitle?.takeIf { it.isNotBlank() }?.take(100) ?: "Arhym Playlist",
                            )
                        }
                        val desc = lists.mapIndexed { idx, pl ->
                            "**${idx + 1}.** ${pl.title}" + (pl.subtitle?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
                        }.joinToString("\n").take(3800)
                        event.hook.sendMessageEmbeds(
                            EmbedBuilder().setColor(VELVET_CRIMSON).setTitle("Your Arhym Playlists").setDescription(desc).build(),
                        ).setComponents(ActionRow.of(menuBuilder.build())).queue()
                    } catch (t: Throwable) {
                        event.hook.sendMessage("Failed to load playlists: ${t.message}").queue()
                    }
                }
            }

            "autoplay" -> {
                val enabled = event.getOption("enabled")?.asBoolean
                player.autoplay = enabled ?: !player.autoplay
                event.reply("Autoplay is now **${if (player.autoplay) "On" else "Off"}**.").queue()
            }

            "playlist" -> {
                if (!AccountStore.signedIn.value) {
                    event.reply("Sign in first with `/login` to play your playlists.").setEphemeral(true).queue()
                    return
                }
                val name = event.getOption("name")?.asString?.trim().orEmpty()
                val shuffle = event.getOption("shuffle")?.asBoolean ?: false
                event.deferReply().queue()
                botScope.launch {
                    val vc = ensureVoiceChannel(event) ?: return@launch
                    val lists = InnertubeParser.parseUserPlaylists(Innertube.browse("FEmusic_liked_playlists"))
                    val match = lists.firstOrNull { it.title.equals(name, ignoreCase = true) }
                        ?: lists.firstOrNull { it.title.contains(name, ignoreCase = true) }
                    if (match == null) {
                        event.hook.sendMessage("No playlist matching **$name** found. Try `/playlists` to list yours.").queue()
                        return@launch
                    }
                    val page = InnertubeParser.parsePlaylistShelf(Innertube.browse(match.browseId))
                    val tracks = page?.songs.orEmpty().toMutableList()
                    if (tracks.isEmpty()) {
                        event.hook.sendMessage("Playlist **${match.title}** has no playable tracks.").queue()
                        return@launch
                    }
                    if (shuffle) tracks.shuffle()
                    player.enqueueAll(tracks, replaceQueue = true)
                    event.hook.sendMessage("Playing playlist **${match.title}** (${tracks.size} tracks) in **${vc.name}**.").queue()
                }
            }

            "sync" -> {
                val code = event.getOption("code")?.asString?.trim()
                event.deferReply(true).queue()
                botScope.launch {
                    if (!code.isNullOrBlank()) {
                        val parsed = ConnectGroup.parse(code)
                        if (parsed == null) {
                            event.hook.sendMessage("Invalid Connect sync link or key. Paste the `arhym://connect/#...` link or 43-char key from Arhym.").queue()
                            return@launch
                        }
                        BotConnectManager.join(parsed)
                        event.hook.sendMessage("Joined Arhym Multi-Device Sync! Your Phone and Desktop will now see **Arhym Discord Bot**.").queue()
                        return@launch
                    }
                    val activeGroup = BotConnectManager.group ?: ConnectGroup.generate().also { BotConnectManager.join(it) }
                    val v = BotConnectManager.view.value
                    val devicesText = if (v.devices.isEmpty()) {
                        "No other Arhym devices online in this sync group right now."
                    } else {
                        v.devices.joinToString("\n") { d ->
                            val track = d.state?.track?.let { "${it.title} — ${it.artist}" } ?: "Idle"
                            "• **${d.name}** (${d.form}): $track"
                        }
                    }
                    val qrPng = renderQrPng(activeGroup.appLink)
                    val embed = EmbedBuilder()
                        .setColor(VELVET_CRIMSON)
                        .setTitle("Arhym Multi-Device Sync")
                        .setDescription(
                            "$devicesText\n\n" +
                                "**Sync Key:** `${activeGroup.encoded}`\n" +
                                "Run `/sync code:<key>` or scan this QR on Arhym Phone/Desktop."
                        )
                        .setImage("attachment://arhym-sync.png")
                        .build()
                    event.hook.sendMessageEmbeds(embed)
                        .addFiles(FileUpload.fromData(qrPng, "arhym-sync.png"))
                        .setComponents(ActionRow.of(Button.primary("arhym:pull_sync", "Pull Track From Active Device")))
                        .queue()
                }
            }

            "volume" -> {
                val pct = event.getOption("percent")?.asInt ?: 100
                val clamped = pct.coerceIn(1, 150)
                player.volumePercent = clamped
                event.reply("Volume set to **$clamped%**.").queue()
            }

            "loop" -> {
                val modeStr = event.getOption("mode")?.asString ?: "track"
                val mode = when (modeStr.lowercase()) {
                    "track" -> LoopMode.TRACK
                    "queue" -> LoopMode.QUEUE
                    else -> LoopMode.OFF
                }
                player.loopMode = mode
                event.reply("Loop mode: **${mode.name.lowercase().replaceFirstChar { it.uppercase() }}**.").queue()
            }

            "shuffle" -> {
                if (player.queue.isEmpty()) {
                    event.reply("Queue is empty.").setEphemeral(true).queue()
                    return
                }
                player.queue.shuffle()
                event.reply("Shuffled **${player.queue.size}** upcoming tracks.").queue()
            }

            "remove" -> {
                val pos = event.getOption("position")?.asInt ?: 0
                if (pos < 1 || pos > player.queue.size) {
                    event.reply("Invalid position. Queue has ${player.queue.size} tracks.").setEphemeral(true).queue()
                    return
                }
                val removed = player.queue.removeAt(pos - 1)
                event.reply("Removed **${removed.title}** from position #$pos.").queue()
            }

            "clear" -> {
                val count = player.queue.size
                player.queue.clear()
                event.reply("Cleared **$count** queued tracks.").queue()
            }

            "nowplaying" -> {
                val cur = player.current
                if (cur == null) {
                    event.reply("Nothing is playing right now.").setEphemeral(true).queue()
                    return
                }
                event.reply("Current track:").queue()
                sendNowPlaying(event.channel, cur, guild)
            }

            "pause" -> {
                player.paused = !player.paused
                event.reply(if (player.paused) "Paused playback." else "Resumed playback.").queue()
            }

            "skip" -> {
                player.playNextTrack()
                event.reply("Skipped to next track.").queue()
            }

            "stop" -> {
                player.stopAll()
                guild.audioManager.closeAudioConnection()
                event.reply("Stopped playback and disconnected.").queue()
            }

            "queue" -> {
                val cur = player.current
                val upcoming = player.queue.take(12)
                val sb = StringBuilder()
                if (cur != null) sb.append("**Now Playing:** ${cur.title} — ${cur.artist}\n\n")
                if (upcoming.isEmpty()) {
                    sb.append("*Queue is empty.*")
                } else {
                    upcoming.forEachIndexed { idx, s -> sb.append("`${idx + 1}.` ${s.title} — ${s.artist}\n") }
                    if (player.queue.size > 12) sb.append("\n*...and ${player.queue.size - 12} more*")
                }
                event.replyEmbeds(
                    EmbedBuilder().setColor(VELVET_CRIMSON).setTitle("Arhym Queue").setDescription(sb.toString()).build(),
                ).queue()
            }

            "lyrics" -> {
                val cur = player.current
                if (cur == null) {
                    event.reply("Nothing is playing right now.").setEphemeral(true).queue()
                    return
                }
                event.deferReply().queue()
                botScope.launch {
                    val lyrics = LyricsRepository.lyricsUpdates(cur.videoId, cur.title, cur.artist, 0L).firstOrNull()
                    val text = when (lyrics) {
                        is Lyrics.Synced -> lyrics.lines.joinToString("\n") { it.text }.take(3800)
                        is Lyrics.Plain -> lyrics.text.take(3800)
                        null -> "No lyrics found for **${cur.title}**."
                    }
                    event.hook.sendMessageEmbeds(
                        EmbedBuilder().setColor(VELVET_CRIMSON).setTitle("Lyrics — ${cur.title}").setDescription(text).build(),
                    ).queue()
                }
            }
        }
    }

    override fun onStringSelectInteraction(event: StringSelectInteractionEvent) {
        val guild = event.guild ?: return
        textChannels[guild.idLong] = event.channel
        val player = playerFor(guild)
        val id = event.componentId
        if (!id.startsWith("arhym:plselect:")) return
        val token = id.removePrefix("arhym:plselect:")
        val idx = event.values.firstOrNull()?.toIntOrNull() ?: return
        val pl = pendingPlaylists[token]?.getOrNull(idx)
            ?: return event.reply("Playlist list expired — run `/playlists` again.").setEphemeral(true).queue()
        val vc = event.member?.voiceState?.channel
            ?: return event.reply("Join a Voice/Video channel first!").setEphemeral(true).queue()
        event.deferReply().queue()
        botScope.launch {
            try {
                val tracks = InnertubeParser.parsePlaylistShelf(Innertube.browse(pl.browseId))?.songs.orEmpty()
                if (tracks.isEmpty()) {
                    event.hook.sendMessage("Playlist **${pl.title}** has no playable tracks.").queue()
                    return@launch
                }
                if (!connectVoiceOrExplain(guild, player, vc) { msg -> event.hook.sendMessage(msg).queue() }) return@launch
                player.enqueueAll(tracks, replaceQueue = true)
                event.hook.sendMessage("Playing playlist **${pl.title}** (${tracks.size} tracks) in **${vc.name}**.").queue()
            } catch (t: Throwable) {
                event.hook.sendMessage("Failed to play playlist: ${t.message}").queue()
            }
        }
    }

    override fun onButtonInteraction(event: ButtonInteractionEvent) {
        val guild = event.guild ?: return
        textChannels[guild.idLong] = event.channel
        val player = playerFor(guild)
        val id = event.componentId

        when {
            id == "arhym:pause" -> {
                player.paused = !player.paused
                event.reply(if (player.paused) "Paused." else "Resumed.").setEphemeral(true).queue()
            }
            id == "arhym:skip" -> {
                player.playNextTrack()
                event.reply("Skipped.").setEphemeral(true).queue()
            }
            id == "arhym:stop" -> {
                player.stopAll()
                guild.audioManager.closeAudioConnection()
                event.reply("Stopped.").setEphemeral(true).queue()
            }
                        id == "arhym:like" -> {
                val cur = player.current ?: return event.reply("Nothing playing.").setEphemeral(true).queue()
                if (!AccountStore.signedIn.value) {
                    return event.reply("Sign in first with `/login` to like tracks.").setEphemeral(true).queue()
                }
                event.deferReply(true).queue()
                botScope.launch {
                    runCatching { Innertube.rate(cur.videoId, LikeStatus.LIKE) }
                        .onSuccess { event.hook.sendMessage("Liked **${cur.title}**!").queue() }
                        .onFailure { event.hook.sendMessage("Failed to like: ${it.message}").queue() }
                }
            }
            id == "arhym:lyrics" -> {
                val cur = player.current ?: return event.reply("Nothing playing.").setEphemeral(true).queue()
                event.deferReply(true).queue()
                botScope.launch {
                    val lyrics = LyricsRepository.lyricsUpdates(cur.videoId, cur.title, cur.artist, 0L).firstOrNull()
                    val text = when (lyrics) {
                        is Lyrics.Synced -> lyrics.lines.joinToString("\n") { it.text }.take(3800)
                        is Lyrics.Plain -> lyrics.text.take(3800)
                        null -> "No lyrics found for **${cur.title}**."
                    }
                    event.hook.sendMessageEmbeds(
                        EmbedBuilder().setColor(VELVET_CRIMSON).setTitle("Lyrics — ${cur.title}").setDescription(text).build(),
                    ).setEphemeral(true).queue()
                }
            }
            id == "arhym:pull_sync" -> {
                val vc = event.member?.voiceState?.channel
                    ?: return event.reply("Join a Voice/Video channel first!").setEphemeral(true).queue()
                val activeDevice = BotConnectManager.view.value.devices.firstOrNull { it.state?.track != null }
                    ?: return event.reply("No active playback found on other Arhym devices.").setEphemeral(true).queue()
                val track = activeDevice.state!!.track!!
                if (!connectVoiceOrExplain(guild, player, vc) { msg -> event.reply(msg).setEphemeral(true).queue() }) return
                player.enqueue(track.toSong(), playNow = true)
                event.reply("Pulled **${track.title}** from **${activeDevice.name}** into **${vc.name}**!").queue()
            }
            id.startsWith("arhym:pick:") -> {
                val parts = id.split(':')
                val token = parts.getOrNull(2) ?: return
                val idx = parts.getOrNull(3)?.toIntOrNull() ?: return
                val song = pendingSearches[token]?.getOrNull(idx)
                    ?: return event.reply("Search expired — run `/search` again.").setEphemeral(true).queue()
                val vc = event.member?.voiceState?.channel
                    ?: return event.reply("Join a Voice/Video channel first!").setEphemeral(true).queue()
                if (!connectVoiceOrExplain(guild, player, vc) { msg -> event.reply(msg).setEphemeral(true).queue() }) return
                val now = player.enqueue(song)
                event.reply(
                    if (now) "Playing **${song.title}** by ${song.artist} in **${vc.name}**."
                    else "Queued **${song.title}** by ${song.artist}.",
                ).queue()
            }
            id.startsWith("arhym:pl:") -> {
                val parts = id.split(':')
                val token = parts.getOrNull(2) ?: return
                val idx = parts.getOrNull(3)?.toIntOrNull() ?: return
                val pl = pendingPlaylists[token]?.getOrNull(idx)
                    ?: return event.reply("Playlist list expired — run `/playlists` again.").setEphemeral(true).queue()
                val vc = event.member?.voiceState?.channel
                    ?: return event.reply("Join a Voice/Video channel first!").setEphemeral(true).queue()
                event.deferReply().queue()
                botScope.launch {
                    try {
                        val tracks = InnertubeParser.parsePlaylistShelf(Innertube.browse(pl.browseId))?.songs.orEmpty()
                        if (tracks.isEmpty()) {
                            event.hook.sendMessage("Playlist **${pl.title}** has no playable tracks.").queue()
                            return@launch
                        }
                        if (!connectVoiceOrExplain(guild, player, vc) { msg -> event.hook.sendMessage(msg).queue() }) return@launch
                        player.enqueueAll(tracks, replaceQueue = true)
                        event.hook.sendMessage("Playing playlist **${pl.title}** (${tracks.size} tracks) in **${vc.name}**.").queue()
                    } catch (t: Throwable) {
                        event.hook.sendMessage("Failed to play playlist: ${t.message}").queue()
                    }
                }
            }
        }
    }
}

fun main() {
    val ctx = android.content.Context(botDataDir)
    AccountStore.init(
        ctx,
        object : SecretSealer {
            override fun seal(plain: String): String = Base64.getEncoder().encodeToString(plain.toByteArray())
            override fun open(sealed: String): String = String(Base64.getDecoder().decode(sealed))
            override fun forget() {}
        },
    )

    val token = System.getenv("DISCORD_BOT_TOKEN")?.trim()?.takeIf { it.isNotEmpty() }
        ?: File("discord-bot/bot_token.txt").takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
        ?: File("bot_token.txt").takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
        ?: error("Set DISCORD_BOT_TOKEN or create discord-bot/bot_token.txt with your Discord bot token.")

    val listener = ArhymBotListener()
    BotConnectManager.restore {
        listener.lastActiveGuildId?.let { listener.players[it] } ?: listener.players.values.firstOrNull()
    }

    val jda: JDA = JDABuilder.createDefault(token, GatewayIntent.GUILD_VOICE_STATES)
        .setAudioModuleConfig(AudioModuleConfig().withDaveSessionFactory(LDJDADaveSessionFactory(NativeDaveFactory())))
        .addEventListeners(listener)
        .build()
        .awaitReady()

    val modeOpt = OptionData(OptionType.STRING, "mode", "Where to place the track", false)
        .addChoice("Queue (end)", "queue")
        .addChoice("Play Next", "play_next")
        .addChoice("Play Now", "play_now")
    val loopOpt = OptionData(OptionType.STRING, "mode", "Loop mode", true)
        .addChoice("Off", "off")
        .addChoice("Track", "track")
        .addChoice("Queue", "queue")

    jda.updateCommands().addCommands(
        Commands.slash("play", "Play a song in your voice/video channel")
            .addOption(OptionType.STRING, "query", "Song title or query", true)
            .addOption(OptionType.STRING, "artist", "Optional artist filter for exact match", false)
            .addOptions(modeOpt),
        Commands.slash("search", "Pick from the top 5 exact search results")
            .addOption(OptionType.STRING, "query", "Song title or query", true)
            .addOption(OptionType.STRING, "artist", "Optional artist filter", false),
        Commands.slash("login", "Sign in to your Arhym / YouTube Music account")
            .addOption(OptionType.STRING, "cookie", "Optional YouTube Music cookie (leave empty for QR pairing)", false),
        Commands.slash("account", "Show signed-in Arhym account & sync status"),
        Commands.slash("logout", "Sign out of your Arhym account"),
        Commands.slash("liked", "Play your Arhym / YouTube Music Liked Songs")
            .addOption(OptionType.BOOLEAN, "shuffle", "Shuffle liked songs", false),
        Commands.slash("like", "Like the currently playing track on your Arhym account"),
        Commands.slash("playlists", "Browse and pick from your Arhym playlists"),
        Commands.slash("autoplay", "Toggle automatic YouTube Music radio when queue ends")
            .addOption(OptionType.BOOLEAN, "enabled", "Turn autoplay On or Off (omit to toggle)", false),
        Commands.slash("playlist", "Play one of your playlists by name")
            .addOption(OptionType.STRING, "name", "Playlist name", true)
            .addOption(OptionType.BOOLEAN, "shuffle", "Shuffle playlist tracks", false),
        Commands.slash("sync", "Connect & sync playback with your Arhym Phone / Desktop")
            .addOption(OptionType.STRING, "code", "Optional Connect link or key from Arhym", false),
        Commands.slash("volume", "Set playback volume (1-150%)")
            .addOption(OptionType.INTEGER, "percent", "Volume percent (1-150)", true),
        Commands.slash("loop", "Set loop mode").addOptions(loopOpt),
        Commands.slash("shuffle", "Shuffle the upcoming queue"),
        Commands.slash("remove", "Remove a track from the queue")
            .addOption(OptionType.INTEGER, "position", "Queue position (1, 2, ...)", true),
        Commands.slash("clear", "Clear the upcoming queue"),
        Commands.slash("nowplaying", "Show the currently playing track and controls"),
        Commands.slash("pause", "Pause or resume playback"),
        Commands.slash("skip", "Skip the current track"),
        Commands.slash("queue", "Show the current playback queue"),
        Commands.slash("lyrics", "Show lyrics for the currently playing track"),
        Commands.slash("stop", "Stop playback and leave the voice channel"),
    ).queue()

    println("Arhym Discord Bot is online as ${jda.selfUser.asTag}!")
}

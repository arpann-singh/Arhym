package com.opentune.data.search

import com.opentune.data.lyrics.LyricsRepository
import com.opentune.data.model.SearchResult
import com.opentune.data.model.Song
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * Shared smart search engine for both Android and Windows Desktop:
 * 1. Query operator parsing (`artist:`, `offline:`, `local:`, `lyrics:`).
 * 2. Typo-tolerant fuzzy scoring (prefix + Levenshtein <= 2).
 * 3. Instant local/library/lyrics ranking before network results arrive.
 * 4. 5-minute TTL response cache for instant backspacing & filter switching.
 * 5. Substring match range helper for UI highlighting.
 */
object SearchEngine {

    enum class QuickFilter(val label: String) {
        ALL("All"),
        OFFLINE("Offline"),
        LOCAL("Local"),
        SHORT("Short (<3m)"),
        LYRICS("In Lyrics"),
    }

    data class ParsedQuery(
        val raw: String,
        val text: String,
        val artistFilter: String? = null,
        val lyricsFilter: String? = null,
        val offlineOnly: Boolean = false,
        val localOnly: Boolean = false,
    )

    data class InstantHit(
        val song: Song,
        val score: Int,
        val sourceTag: String, // "LOCAL", "LIKED", "LYRICS", "LIBRARY"
        val lyricSnippet: String? = null,
    )

    private data class CacheEntry<T>(val value: T, val storedAtMs: Long)
    private const val CACHE_TTL_MS = 5 * 60 * 1000L
    private val onlineCache = ConcurrentHashMap<String, CacheEntry<List<SearchResult>>>()
    private val suggestCache = ConcurrentHashMap<String, CacheEntry<List<String>>>()

    fun getCachedResults(key: String): List<SearchResult>? {
        val entry = onlineCache[key] ?: return null
        if (System.currentTimeMillis() - entry.storedAtMs > CACHE_TTL_MS) {
            onlineCache.remove(key)
            return null
        }
        return entry.value
    }

    fun putCachedResults(key: String, results: List<SearchResult>) {
        if (onlineCache.size > 64) onlineCache.clear()
        onlineCache[key] = CacheEntry(results, System.currentTimeMillis())
    }

    fun getCachedSuggestions(query: String): List<String>? {
        val k = query.trim().lowercase(Locale.ROOT)
        val entry = suggestCache[k] ?: return null
        if (System.currentTimeMillis() - entry.storedAtMs > CACHE_TTL_MS) {
            suggestCache.remove(k)
            return null
        }
        return entry.value
    }

    fun putCachedSuggestions(query: String, suggestions: List<String>) {
        val k = query.trim().lowercase(Locale.ROOT)
        if (suggestCache.size > 64) suggestCache.clear()
        suggestCache[k] = CacheEntry(suggestions, System.currentTimeMillis())
    }

    /** Parses inline search operators such as `artist:anirudh offline:true lyrics:"stay here"`. */
    fun parse(rawQuery: String): ParsedQuery {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return ParsedQuery(rawQuery, "")
        var artist: String? = null
        var lyrics: String? = null
        var offline = false
        var local = false
        val remaining = StringBuilder()

        val regex = Regex("""(\w+):("([^"]*)"|(\S+))|(\S+)""")
        for (m in regex.findAll(trimmed)) {
            val key = m.groupValues[1].lowercase(Locale.ROOT)
            val valStr = m.groupValues[3].ifEmpty { m.groupValues[4] }
            val plain = m.groupValues[5]
            if (key.isNotEmpty()) {
                when (key) {
                    "artist" -> artist = valStr.lowercase(Locale.ROOT)
                    "lyrics", "lyric" -> lyrics = valStr.lowercase(Locale.ROOT)
                    "offline" -> offline = valStr.equals("true", true) || valStr == "1" || valStr.equals("yes", true)
                    "local" -> local = valStr.equals("true", true) || valStr == "1" || valStr.equals("yes", true)
                    else -> remaining.append(m.value).append(' ')
                }
            } else if (plain.isNotEmpty()) {
                remaining.append(plain).append(' ')
            }
        }
        return ParsedQuery(
            raw = rawQuery,
            text = remaining.toString().trim(),
            artistFilter = artist,
            lyricsFilter = lyrics,
            offlineOnly = offline,
            localOnly = local,
        )
    }

    /** Ranks local, liked, playlist, and cached-lyric songs instantaneously with fuzzy tolerance. */
    fun searchInstant(
        rawQuery: String,
        librarySongs: List<Song>,
        likedIds: Set<String> = emptySet(),
        downloadedIds: Set<String> = emptySet(),
        filter: QuickFilter = QuickFilter.ALL,
        limit: Int = 12,
    ): List<InstantHit> {
        val parsed = parse(rawQuery)
        val needle = parsed.text.lowercase(Locale.ROOT)
        val lyricNeedle = (parsed.lyricsFilter ?: needle).trim()
        if (needle.isEmpty() && parsed.artistFilter == null && parsed.lyricsFilter == null && !parsed.offlineOnly && !parsed.localOnly) {
            return emptyList()
        }

        val byId = HashMap<String, Song>(librarySongs.size)
        for (s in librarySongs) byId.putIfAbsent(s.videoId, s)

        val lyricMatches = if (lyricNeedle.length >= 3) {
            LyricsRepository.searchCachedSnippets(lyricNeedle, limit = 10).toMap()
        } else {
            emptyMap()
        }

        val out = ArrayList<InstantHit>(limit * 2)
        for ((id, song) in byId) {
            val isLocal = id.startsWith("local:")
            val isDownloaded = id in downloadedIds || isLocal
            if ((parsed.offlineOnly || filter == QuickFilter.OFFLINE) && !isDownloaded) continue
            if ((parsed.localOnly || filter == QuickFilter.LOCAL) && !isLocal) continue
            if (filter == QuickFilter.SHORT && !isShortTrack(song.durationText)) continue
            if (parsed.artistFilter != null && !song.artist.lowercase(Locale.ROOT).contains(parsed.artistFilter)) continue

            val snippet = lyricMatches[id]
            if ((filter == QuickFilter.LYRICS || parsed.lyricsFilter != null) && snippet == null) continue

            var score = 0
            if (needle.isNotEmpty()) {
                score = fuzzyScore(song.title, song.artist, song.albumName.orEmpty(), needle)
            } else {
                score = 40
            }
            if (snippet != null) score += 55
            if (score <= 0) continue
            if (id in likedIds) score += 12
            if (isLocal) score += 8

            val tag = when {
                isLocal -> "LOCAL"
                snippet != null -> "LYRICS"
                id in likedIds -> "LIKED"
                isDownloaded -> "OFFLINE"
                else -> "LIBRARY"
            }
            out += InstantHit(song, score, tag, snippet)
        }
        return out.sortedByDescending { it.score }.take(limit)
    }

    fun isShortTrack(durationText: String?): Boolean {
        if (durationText.isNullOrBlank()) return false
        val parts = durationText.trim().split(":").mapNotNull { it.toIntOrNull() }
        val seconds = when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> return false
        }
        return seconds in 1..180
    }

    /** Returns 0 if no match, higher is better. Supports exact, prefix, token, and edit distance <= 2. */
    fun fuzzyScore(title: String, artist: String, album: String, query: String): Int {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return 0
        val t = title.lowercase(Locale.ROOT)
        val a = artist.lowercase(Locale.ROOT)
        val al = album.lowercase(Locale.ROOT)

        var score = 0
        when {
            t == q -> score += 140
            t.startsWith(q) -> score += 110
            t.contains(q) -> score += 85
        }
        when {
            a == q -> score += 100
            a.startsWith(q) -> score += 80
            a.contains(q) -> score += 60
        }
        if (al.contains(q)) score += 35

        if (score > 0) return score

        // Token & typo-tolerant matching (edit distance <= 2 on words >= 4 chars)
        val qTokens = q.split(Regex("\\s+")).filter { it.length >= 2 }
        if (qTokens.isEmpty()) return 0
        val haystackWords = ("$t $a").split(Regex("[\\s()\\-\\[\\],.&]+")).filter { it.length >= 2 }

        var matchedTokens = 0
        for (qt in qTokens) {
            var tokenMatched = false
            for (hw in haystackWords) {
                if (hw.startsWith(qt) || hw.contains(qt)) {
                    score += 38
                    tokenMatched = true
                    break
                }
                if (qt.length >= 4 && kotlin.math.abs(qt.length - hw.length) <= 2) {
                    val dist = levenshtein(qt, hw, maxDist = 2)
                    if (dist <= 2) {
                        score += (30 - dist * 8)
                        tokenMatched = true
                        break
                    }
                }
            }
            if (tokenMatched) matchedTokens++
        }
        return if (matchedTokens == qTokens.size) score else if (matchedTokens > 0) score / 2 else 0
    }

    /** Finds start..endExclusive ranges in [text] matching tokens in [query] for UI bold/accent highlighting. */
    fun findMatchRanges(text: String, query: String): List<IntRange> {
        val tokens = parse(query).text.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.length >= 2 }
        if (tokens.isEmpty() || text.isEmpty()) return emptyList()
        val lower = text.lowercase(Locale.ROOT)
        val ranges = ArrayList<IntRange>()
        for (tok in tokens) {
            var idx = lower.indexOf(tok)
            while (idx >= 0) {
                ranges += idx until (idx + tok.length)
                idx = lower.indexOf(tok, idx + tok.length)
            }
        }
        return ranges
    }

    private fun cleanTitle(title: String): String =
        title.replace(Regex("\\s*[\\(\\[].*?[\\)\\]]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase(Locale.ROOT)

    private val variantWords = listOf("slowed", "reverb", "lofi", "lo-fi", "8d", "sped up", "nightcore", "karaoke", "instrumental", "cover", "remix")

    private fun songTitleRank(song: Song, rawQuery: String): Int {
        val q = cleanTitle(rawQuery)
        if (q.isEmpty()) return 99
        val rawTitle = song.title.trim().lowercase(Locale.ROOT)
        val cleaned = cleanTitle(song.title)
        val qLower = rawQuery.trim().lowercase(Locale.ROOT)
        val isVariant = variantWords.any { v -> v in rawTitle && v !in qLower }
        val base = when {
            rawTitle == qLower || cleaned == q -> 0
            cleaned.startsWith("$q ") || cleaned.startsWith("$q:") || cleaned.startsWith("$q-") -> 1
            cleaned.startsWith(q) -> 2
            q in cleaned -> 3
            else -> 4
        }
        return base * 2 + (if (isVariant) 1 else 0)
    }

    /**
     * Promotes songs whose title matches [query] to the very top of online results
     * (preserving relative order for everything else) so searching a song name without
     * the artist puts the exact song at #1.
     */
    fun promoteExactTitleMatches(results: List<SearchResult>, query: String): List<SearchResult> {
        if (results.isEmpty() || query.isBlank()) return results
        val songs = results.mapNotNull { r ->
            when (r) {
                is SearchResult.TopTrack -> r.song
                is SearchResult.Track -> r.song
                else -> null
            }
        }
        if (songs.isEmpty()) return results
        val rankedSongs = songs.withIndex().sortedWith(
            compareBy<IndexedValue<Song>> { songTitleRank(it.value, query) }.thenBy { it.index },
        ).map { it.value }
        val bestSong = rankedSongs.first()
        val bestRank = songTitleRank(bestSong, query)
        if (bestRank > 3) return results

        val promotedTop = SearchResult.TopTrack(bestSong)
        val remaining = ArrayList<SearchResult>(results.size)
        remaining += promotedTop
        rankedSongs.drop(1).forEach { s -> remaining += SearchResult.Track(s) }
        results.forEach { r ->
            if (r is SearchResult.Browse) remaining += r
        }
        return remaining
    }

    /** Sorts a song list so exact-title matches appear first (used by Desktop SearchPage). */
    fun promoteExactSongs(songs: List<Song>, query: String): List<Song> {
        if (songs.size <= 1 || query.isBlank()) return songs
        return songs.withIndex().sortedWith(
            compareBy<IndexedValue<Song>> { songTitleRank(it.value, query) }.thenBy { it.index },
        ).map { it.value }
    }

    private fun levenshtein(a: String, b: String, maxDist: Int): Int {
        val m = a.length
        val n = b.length
        if (kotlin.math.abs(m - n) > maxDist) return maxDist + 1
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            var rowMin = curr[0]
            val ca = a[i - 1]
            for (j in 1..n) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
                if (curr[j] < rowMin) rowMin = curr[j]
            }
            if (rowMin > maxDist) return maxDist + 1
            val tmp = prev; prev = curr; curr = tmp
        }
        return prev[n]
    }
}

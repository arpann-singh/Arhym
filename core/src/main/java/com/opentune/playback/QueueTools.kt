package com.opentune.playback

import com.opentune.data.model.Song

/**
 * F1 & C4: Cross-platform queue utilities for Mood Arc energy-curve ordering
 * and instant duplicate removal.
 */
object QueueTools {
    /**
     * F1: Reorders upcoming tracks (keeping [currentIndex] anchored) into a smooth
     * Warm-Up -> Peak -> Cool-Down energy arc using duration/title cues so sessions
     * build naturally and wind down cleanly.
     */
    fun moodArcOrder(queue: List<Song>, currentIndex: Int): List<Song> {
        if (queue.size <= 3 || currentIndex !in queue.indices) return queue
        val beforeAndCurrent = queue.subList(0, currentIndex + 1)
        val upcoming = queue.subList(currentIndex + 1, queue.size)
        if (upcoming.size <= 2) return queue

        val scored = upcoming.map { s ->
            val t = "${s.title} ${s.artist}".lowercase()
            val energy = when {
                "acoustic" in t || "lofi" in t || "chill" in t || "ambient" in t || "slowed" in t -> 1
                "remix" in t || "club" in t || "workout" in t || "rock" in t || "bass" in t || "phonk" in t -> 5
                "live" in t || "dance" in t || "pop" in t -> 4
                else -> 3
            }
            s to energy
        }
        val ascending = scored.sortedBy { it.second }
        val mid = ascending.size / 2
        val warmUp = ascending.take(mid).map { it.first }
        val peakAndCool = ascending.drop(mid).sortedByDescending { it.second }.map { it.first }
        return beforeAndCurrent + warmUp + peakAndCool
    }

    /**
     * C4: Removes duplicate tracks by videoId while preserving the currently playing index.
     */
    fun deduplicate(queue: List<Song>, currentIndex: Int): Pair<List<Song>, Int> {
        if (queue.size <= 1) return queue to currentIndex
        val seen = HashSet<String>(queue.size)
        val result = ArrayList<Song>(queue.size)
        var newIndex = currentIndex.coerceIn(0, queue.lastIndex)
        queue.forEachIndexed { idx, song ->
            val key = song.videoId.ifBlank { "${song.title}::${song.artist}" }
            if (idx == currentIndex || seen.add(key)) {
                if (idx == currentIndex) newIndex = result.size
                result.add(song)
            }
        }
        return result to newIndex
    }
}

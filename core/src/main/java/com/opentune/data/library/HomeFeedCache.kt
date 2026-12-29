package com.opentune.data.library

import com.opentune.data.model.HomeShelf
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * A2 / A4: Lightweight disk snapshot of the last loaded Home shelves so cold launches
 * on both Android and Windows render Home immediately before network refresh completes.
 */
object HomeFeedCache {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun save(cacheDir: File, shelves: List<HomeShelf>) {
        if (shelves.isEmpty()) return
        runCatching {
            cacheDir.mkdirs()
            File(cacheDir, "home_shelves_cache.json").writeText(json.encodeToString(shelves))
        }
    }

    fun load(cacheDir: File): List<HomeShelf> = runCatching {
        val f = File(cacheDir, "home_shelves_cache.json")
        if (!f.isFile || f.length() == 0L) return emptyList()
        json.decodeFromString<List<HomeShelf>>(f.readText())
    }.getOrDefault(emptyList())
}

package com.opentune.data.spotify

import com.opentune.data.Http
import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * Spotify catalog search via the official Spotify Web API (Client Credentials).
 * Returns official track metadata and artwork so Arhym can match and play tracks
 * through its own audio engine (lossless add-ons or YouTube Music).
 */
object SpotifyCatalogSearch {
    private const val CLIENT_ID = "5931d7919567486692abb1fb1db10bc5"
    private const val CLIENT_SECRET = "5458d81e1e3d4522a81bb7e7c3667cba"
    private const val TOKEN_URL = "https://accounts.spotify.com/api/token"
    private const val SEARCH_URL = "https://api.spotify.com/v1/search"

    private val json = Json { ignoreUnknownKeys = true }
    private val tokenLock = Mutex()
    @Volatile private var cachedToken: String? = null
    @Volatile private var tokenExpiresAtMs: Long = 0L

    data class TrackHit(
        val id: String,
        val uri: String,
        val title: String,
        val artist: String,
        val album: String?,
        val durationMs: Long,
        val artworkUrl: String?,
    )

    data class NewReleaseHit(
        val id: String,
        val name: String,
        val artist: String,
        val artworkUrl: String?,
        val releaseDate: String?,
    )

    suspend fun browseNewReleases(limit: Int = 10): List<NewReleaseHit> =
        newReleasesOnce(limit, retried = false)

    private suspend fun newReleasesOnce(limit: Int, retried: Boolean): List<NewReleaseHit> {
        val token = accessToken(forceRefresh = retried)
        val url = SEARCH_URL.toHttpUrl().newBuilder()
            .addQueryParameter("q", "year:2026")
            .addQueryParameter("type", "album")
            .addQueryParameter("limit", limit.coerceIn(1, 10).toString())
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .build()
        val (code, body) = runInterruptible(Dispatchers.IO) {
            Http.client.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
        }
        if (code == 401 && !retried) {
            cachedToken = null
            return newReleasesOnce(limit, retried = true)
        }
        if (code !in 200..299) throw IOException("Spotify new releases failed (HTTP $code)")
        val root = json.parseToJsonElement(body) as? JsonObject ?: return emptyList()
        val items = ((root["albums"] as? JsonObject)?.get("items") as? JsonArray).orEmpty()
        return items.mapNotNull { parseRelease(it as? JsonObject) }
    }

    private fun parseRelease(obj: JsonObject?): NewReleaseHit? {
        obj ?: return null
        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val artists = (obj["artists"] as? JsonArray).orEmpty()
            .mapNotNull { ((it as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
        val artist = artists.joinToString(", ").ifBlank { "Unknown artist" }
        val images = (obj["images"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val artworkUrl = images
            .sortedByDescending { (it["width"] as? JsonPrimitive)?.intOrNull ?: 0 }
            .firstNotNullOfOrNull { (it["url"] as? JsonPrimitive)?.contentOrNull }
        val releaseDate = (obj["release_date"] as? JsonPrimitive)?.contentOrNull
        return NewReleaseHit(id, name, artist, artworkUrl, releaseDate)
    }

    suspend fun searchTracks(query: String, limit: Int = 10): List<TrackHit> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        return searchOnce(clean, limit, retried = false)
    }

    private suspend fun searchOnce(query: String, limit: Int, retried: Boolean): List<TrackHit> {
        val token = accessToken(forceRefresh = retried)
        val url = SEARCH_URL.toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("type", "track")
            .addQueryParameter("limit", limit.coerceIn(1, 10).toString())
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .build()
        val (code, body) = runInterruptible(Dispatchers.IO) {
            Http.client.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
        }
        if (code == 401 && !retried) {
            cachedToken = null
            return searchOnce(query, limit, retried = true)
        }
        if (code !in 200..299) throw IOException("Spotify search failed (HTTP $code)")
        val root = json.parseToJsonElement(body) as? JsonObject ?: return emptyList()
        val items = ((root["tracks"] as? JsonObject)?.get("items") as? JsonArray).orEmpty()
        return items.mapNotNull { el -> parseTrack(el as? JsonObject) }
    }

    private suspend fun accessToken(forceRefresh: Boolean): String = tokenLock.withLock {
        val now = System.currentTimeMillis()
        val current = cachedToken
        if (!forceRefresh && current != null && now < tokenExpiresAtMs - 30_000L) {
            return current
        }
        val basic = Base64.getEncoder().encodeToString("$CLIENT_ID:$CLIENT_SECRET".toByteArray(Charsets.UTF_8))
        val request = Request.Builder()
            .url(TOKEN_URL)
            .header("Authorization", "Basic $basic")
            .post(FormBody.Builder().add("grant_type", "client_credentials").build())
            .build()
        val (code, body) = runInterruptible(Dispatchers.IO) {
            Http.client.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
        }
        if (code !in 200..299) throw IOException("Spotify token failed (HTTP $code)")
        val obj = json.parseToJsonElement(body) as? JsonObject
            ?: throw IOException("Invalid Spotify token response")
        val token = (obj["access_token"] as? JsonPrimitive)?.contentOrNull
            ?: throw IOException("Missing Spotify access token")
        val expiresIn = (obj["expires_in"] as? JsonPrimitive)?.longOrNull ?: 3600L
        cachedToken = token
        tokenExpiresAtMs = now + expiresIn * 1000L
        token
    }

    private fun parseTrack(obj: JsonObject?): TrackHit? {
        obj ?: return null
        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val uri = (obj["uri"] as? JsonPrimitive)?.contentOrNull ?: "spotify:track:$id"
        val title = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val artists = (obj["artists"] as? JsonArray).orEmpty()
            .mapNotNull { ((it as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
        val artist = artists.joinToString(", ").ifBlank { "Unknown artist" }
        val albumObj = obj["album"] as? JsonObject
        val album = (albumObj?.get("name") as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val durationMs = (obj["duration_ms"] as? JsonPrimitive)?.longOrNull ?: 0L
        val images = (albumObj?.get("images") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val artworkUrl = images
            .sortedByDescending { (it["width"] as? JsonPrimitive)?.intOrNull ?: 0 }
            .firstNotNullOfOrNull { (it["url"] as? JsonPrimitive)?.contentOrNull }
        return TrackHit(
            id = id,
            uri = uri,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            artworkUrl = artworkUrl,
        )
    }
}

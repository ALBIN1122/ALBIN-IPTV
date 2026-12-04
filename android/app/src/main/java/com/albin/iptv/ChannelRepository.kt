package com.albin.iptv

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads the main playlist from GitHub plus any playlists the user added,
 * and keeps a copy of each on the device for when the internet is down.
 */
object ChannelRepository {
    const val PLAYLIST_URL =
        "https://raw.githubusercontent.com/ALBIN1122/ALBIN-IPTV/master/tamil_live_tv.m3u"
    const val MY_CHANNELS = "My channels"

    var channels: List<Channel> = emptyList()
        private set

    /** Channels the player can move through with up / down (the list the user opened it from). */
    var queue: List<Channel> = emptyList()

    class Result(
        val channels: List<Channel>,
        val fromCache: Boolean,
        /** Names of added playlists that could not be loaded. */
        val failed: List<String>,
    )

    suspend fun load(context: Context): Result? = withContext(Dispatchers.IO) {
        val main = fetch(context, PLAYLIST_URL, "playlist.m3u")
        val sources = CustomSources(context).all()

        val mine = sources.filter { !it.isPlaylist }.map {
            Channel(it.name, null, MY_CHANNELS, it.url, null, null, custom = true)
        }
        val failed = mutableListOf<String>()
        val extra = sources.filter { it.isPlaylist }.flatMap { source ->
            val loaded = fetch(context, source.url, "added_${source.url.hashCode()}.m3u")
            if (loaded == null) failed += source.name
            // Each added playlist gets its own category, named by the user.
            loaded?.first?.map { it.copy(group = source.name) } ?: emptyList()
        }

        val all = mine + extra + (main?.first ?: emptyList())
        if (all.isEmpty()) return@withContext null
        channels = all
        Result(all, main?.second ?: true, failed)
    }

    /** Returns the playlist's channels and whether they came from the saved copy, or null. */
    private fun fetch(context: Context, url: String, cacheName: String): Pair<List<Channel>, Boolean>? {
        val cache = File(context.filesDir, cacheName)
        try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.useCaches = false
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) ALBIN-IPTV")
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            val parsed = M3uParser.parse(text)
            if (parsed.isNotEmpty()) {
                cache.writeText(text)
                return parsed to false
            }
        } catch (_: Exception) {
            // Fall through to the saved copy.
        }
        if (cache.exists()) {
            val parsed = M3uParser.parse(cache.readText())
            if (parsed.isNotEmpty()) return parsed to true
        }
        return null
    }
}

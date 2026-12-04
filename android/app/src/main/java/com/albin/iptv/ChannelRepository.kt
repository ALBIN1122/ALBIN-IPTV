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
            val text = readLimited(connection)
            // Only accept real playlists (a video link added as a playlist is not one).
            if (text != null && text.contains("#EXTINF")) {
                val parsed = M3uParser.parse(text)
                if (parsed.isNotEmpty()) {
                    cache.writeText(text)
                    return parsed to false
                }
            }
        } catch (_: Throwable) {
            // Fall through to the saved copy.
        }
        try {
            if (cache.exists() && cache.length() <= MAX_PLAYLIST_BYTES) {
                val parsed = M3uParser.parse(cache.readText())
                if (parsed.isNotEmpty()) return parsed to true
            }
        } catch (_: Throwable) {
            cache.delete()
        }
        return null
    }

    /** Playlists are text; stop reading at 20 MB so a video link can't fill the phone's memory. */
    private const val MAX_PLAYLIST_BYTES = 20L * 1024 * 1024

    private fun readLimited(connection: HttpURLConnection): String? {
        // contentLength is -1 when unknown or over 2 GB; both are checked while reading.
        if (connection.contentLength > MAX_PLAYLIST_BYTES) return null
        val type = connection.contentType.orEmpty().lowercase()
        if (type.startsWith("video/") || type.startsWith("audio/") || type.contains("mp2t")) return null
        connection.inputStream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                val checkStart = total < 8192
                total += read
                if (total > MAX_PLAYLIST_BYTES) return null
                out.write(buffer, 0, read)
                // A playlist is text that starts with #EXTM3U or #EXTINF; give up early on anything else.
                if (checkStart && total >= 8192) {
                    val start = String(out.toByteArray(), 0, 8192, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\r', '\n')
                    if (!start.startsWith("#EXTM3U") && !start.contains("#EXTINF")) return null
                }
            }
            return out.toString("UTF-8")
        }
    }
}

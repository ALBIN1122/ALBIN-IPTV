package com.albin.iptv

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Downloads the playlist from GitHub and keeps a copy on the device for when the internet is down. */
object ChannelRepository {
    const val PLAYLIST_URL =
        "https://raw.githubusercontent.com/ALBIN1122/ALBIN-IPTV/master/tamil_live_tv.m3u"

    var channels: List<Channel> = emptyList()
        private set

    /** Channels the player can move through with up / down (the list the user opened it from). */
    var queue: List<Channel> = emptyList()

    class Result(val channels: List<Channel>, val fromCache: Boolean)

    suspend fun load(context: Context): Result? = withContext(Dispatchers.IO) {
        val cache = File(context.filesDir, "playlist.m3u")
        try {
            val connection = URL(PLAYLIST_URL).openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.useCaches = false
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            val parsed = M3uParser.parse(text)
            if (parsed.isNotEmpty()) {
                cache.writeText(text)
                channels = parsed
                return@withContext Result(parsed, false)
            }
        } catch (_: Exception) {
            // Fall through to the saved copy.
        }
        if (cache.exists()) {
            val parsed = M3uParser.parse(cache.readText())
            if (parsed.isNotEmpty()) {
                channels = parsed
                return@withContext Result(parsed, true)
            }
        }
        null
    }
}

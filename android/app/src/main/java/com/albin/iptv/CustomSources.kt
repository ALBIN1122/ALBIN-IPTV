package com.albin.iptv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Channels and M3U playlists the user added in the app, saved on the device. */
class CustomSources(context: Context) {

    data class Source(val name: String, val url: String, val isPlaylist: Boolean)

    private val prefs = context.getSharedPreferences("custom_sources", Context.MODE_PRIVATE)

    fun all(): List<Source> {
        val json = JSONArray(prefs.getString("items", "[]"))
        return (0 until json.length()).map {
            val o = json.getJSONObject(it)
            Source(o.getString("name"), o.getString("url"), o.optBoolean("playlist"))
        }
    }

    fun add(source: Source) = save(all().filterNot { it.url == source.url } + source)

    fun remove(urls: Set<String>) = save(all().filterNot { it.url in urls })

    private fun save(items: List<Source>) {
        val json = JSONArray()
        items.forEach {
            json.put(JSONObject().put("name", it.name).put("url", it.url).put("playlist", it.isPlaylist))
        }
        prefs.edit().putString("items", json.toString()).apply()
    }
}

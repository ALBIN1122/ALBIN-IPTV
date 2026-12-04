package com.albin.iptv

import android.content.Context

/** Favourite channels, remembered by stream address. */
class Favourites(context: Context) {
    private val prefs = context.getSharedPreferences("favourites", Context.MODE_PRIVATE)

    fun contains(channel: Channel): Boolean = channel.url in urls()

    /** Returns true if the channel is now a favourite. */
    fun toggle(channel: Channel): Boolean {
        val set = urls().toMutableSet()
        val added = set.add(channel.url)
        if (!added) set.remove(channel.url)
        prefs.edit().putStringSet("urls", set).apply()
        return added
    }

    private fun urls(): Set<String> = prefs.getStringSet("urls", emptySet()) ?: emptySet()
}

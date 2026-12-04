package com.albin.iptv

data class Channel(
    val name: String,
    val logo: String?,
    val group: String,
    val url: String,
    val userAgent: String?,
    val referrer: String?,
    /** True for a single channel the user added by hand (it can be removed from the app). */
    val custom: Boolean = false,
)

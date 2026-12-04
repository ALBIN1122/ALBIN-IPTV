package com.albin.iptv

data class Channel(
    val name: String,
    val logo: String?,
    val group: String,
    val url: String,
    val userAgent: String?,
    val referrer: String?,
)

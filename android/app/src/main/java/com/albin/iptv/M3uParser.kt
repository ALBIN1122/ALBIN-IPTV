package com.albin.iptv

/** Reads an M3U playlist, including the user-agent and referrer lines some streams need. */
object M3uParser {
    private val attribute = Regex("""([\w-]+)="([^"]*)"""")
    private val quality = Regex("""\s*\(\d{3,4}[pi]\)""")

    fun parse(text: String): List<Channel> {
        val channels = mutableListOf<Channel>()
        var name: String? = null
        var logo: String? = null
        var group = "Other"
        var userAgent: String? = null
        var referrer: String? = null

        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXTINF") -> {
                    val attrs = attribute.findAll(line).associate { it.groupValues[1] to it.groupValues[2] }
                    logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() }
                    group = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: "Other"
                    val afterAttributes = line.lastIndexOf('"').coerceAtLeast(0)
                    val comma = line.indexOf(',', afterAttributes)
                    name = if (comma >= 0) line.substring(comma + 1).replace(quality, "").trim() else "Channel"
                    userAgent = null
                    referrer = null
                }
                line.startsWith("#EXTVLCOPT:http-user-agent=") -> userAgent = line.substringAfter("=")
                line.startsWith("#EXTVLCOPT:http-referrer=") -> referrer = line.substringAfter("=")
                line.isNotEmpty() && !line.startsWith("#") && name != null -> {
                    channels += Channel(name!!, logo, group, line, userAgent, referrer)
                    name = null
                }
            }
        }
        return channels
    }
}

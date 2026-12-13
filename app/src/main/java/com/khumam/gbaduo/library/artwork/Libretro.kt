package com.khumam.gbaduo.library.artwork

import com.khumam.gbaduo.library.Platform
import java.io.IOException
import java.net.URLEncoder

/**
 * Covers from libretro, free and with no account: the game is recognised by its ROM checksum in
 * libretro's No-Intro database (so a ROM named anything, Spanish releases included, still matches),
 * and the box art is fetched from the libretro-thumbnails repos on GitHub. Pure over [Http].
 */
object Libretro {

    private const val DB = "https://raw.githubusercontent.com/libretro/libretro-database/master/metadat/no-intro/"
    private const val THUMBS = "https://raw.githubusercontent.com/libretro-thumbnails/"

    fun system(platform: Platform): String = when (platform) {
        Platform.GBA -> "Nintendo - Game Boy Advance"
        Platform.GBC -> "Nintendo - Game Boy Color"
        Platform.GB -> "Nintendo - Game Boy"
    }

    fun datUrl(platform: Platform): String = DB + path(system(platform)) + ".dat"

    /** The box art of [gameName] (a No-Intro name) in the platform's thumbnails repo. */
    fun boxartUrl(platform: Platform, gameName: String): String =
        THUMBS + system(platform).replace(' ', '_') + "/master/Named_Boxarts/" + path(ArtworkNames.retroArch(gameName)) + ".png"

    private fun path(segment: String): String = URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

    private val NAME = Regex("""^\s*name\s+"(.*)"\s*$""")
    private val CRC = Regex("""\bcrc\s+([0-9A-Fa-f]{8})\b""")

    /** A No-Intro DAT (clrmamepro text) as ROM CRC32 -> game name. */
    fun parseDat(text: String): Map<Long, String> {
        val out = HashMap<Long, String>()
        var name: String? = null
        for (line in text.lineSequence()) {
            val trimmed = line.trimStart()
            if (trimmed.startsWith("game (")) { name = null; continue }
            if (trimmed.startsWith("rom (")) {
                val crc = CRC.find(trimmed)?.groupValues?.get(1)?.toLong(16) ?: continue
                name?.let { out.putIfAbsent(crc, it) }
                continue
            }
            NAME.find(line)?.let { if (name == null) name = it.groupValues[1] }
        }
        return out
    }

    /**
     * Looks a game up by checksum and downloads its box art. [dat] gives the parsed database for a
     * platform, or null when it can't be had (offline, never downloaded).
     */
    class Covers(private val http: Http, private val dat: (Platform) -> Map<Long, String>?) {
        fun cover(target: ScrapeTarget, crc: Long): Sgdb<Found> {
            val names = dat(target.platform) ?: return Sgdb.Failed(Sgdb.Reason.OFFLINE)
            val name = names[crc and 0xFFFFFFFFL] ?: return Sgdb.Failed(Sgdb.Reason.NOT_FOUND)
            val url = boxartUrl(target.platform, name)
            return try {
                val response = http.get(url, emptyMap())
                when {
                    response.code == 200 && response.body.isNotEmpty() -> Sgdb.Ok(Found(response.body, "libretro", name))
                    response.code == 404 -> Sgdb.Failed(Sgdb.Reason.NOT_FOUND)
                    response.code == 429 -> Sgdb.Failed(Sgdb.Reason.SLOW_DOWN)
                    else -> Sgdb.Failed(Sgdb.Reason.OFFLINE)
                }
            } catch (e: IOException) {
                Sgdb.Failed(Sgdb.Reason.OFFLINE)
            }
        }
    }
}

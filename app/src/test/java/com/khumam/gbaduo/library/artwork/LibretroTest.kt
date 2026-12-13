package com.khumam.gbaduo.library.artwork

import com.khumam.gbaduo.library.Platform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.nio.file.Files

class LibretroTest {

    private val dat = """
        clrmamepro (
        	name "Nintendo - Game Boy Advance"
        )

        game (
        	name "Pokemon - Edicion Esmeralda (Spain)"
        	region "Spain"
        	serial "BPES"
        	rom ( name "Pokemon - Edicion Esmeralda (Spain).gba" size 16777216 crc 8C4D3108 md5 67B7 serial "BPES" )
        )

        game (
        	name "Mario & Luigi - Superstar Saga (USA)"
        	rom ( name "Mario & Luigi - Superstar Saga (USA).gba" size 8388608 crc 5DD0E7FA )
        )
    """.trimIndent()

    @Test
    fun parsesCrcToGameName() {
        val map = Libretro.parseDat(dat)
        assertEquals("Pokemon - Edicion Esmeralda (Spain)", map[0x8C4D3108L])
        assertEquals("Mario & Luigi - Superstar Saga (USA)", map[0x5DD0E7FAL])
        assertEquals(2, map.size)
    }

    @Test
    fun boxartUrlUsesRetroArchNamesAndEncodesSpaces() {
        val url = Libretro.boxartUrl(Platform.GBA, "Mario & Luigi - Superstar Saga (USA)")
        assertEquals(
            "https://raw.githubusercontent.com/libretro-thumbnails/Nintendo_-_Game_Boy_Advance/master/Named_Boxarts/" +
                "Mario%20_%20Luigi%20-%20Superstar%20Saga%20%28USA%29.png",
            url,
        )
        assertTrue(Libretro.datUrl(Platform.GBC).endsWith("/no-intro/Nintendo%20-%20Game%20Boy%20Color.dat"))
    }

    private class FakeHttp(private val code: Int, private val fail: Boolean = false) : Http {
        val urls = mutableListOf<String>()
        override fun get(url: String, headers: Map<String, String>): HttpResponse {
            urls += url
            if (fail) throw IOException("offline")
            return HttpResponse(code, if (code == 200) byteArrayOf(1, 2, 3) else ByteArray(0))
        }
    }

    private val target = ScrapeTarget(Platform.GBA, "Pokemon Esmeralda.gba", "Pokemon Esmeralda", "BPES", 0x8C4D3108L)

    @Test
    fun findsCoverByChecksumWhateverTheFileName() {
        val http = FakeHttp(200)
        val result = Libretro.Covers(http) { Libretro.parseDat(dat) }.cover(target, 0x8C4D3108L)
        assertTrue(result is Sgdb.Ok)
        assertEquals("libretro", (result as Sgdb.Ok).value.source)
        assertTrue(http.urls.single().contains("Pokemon%20-%20Edicion%20Esmeralda%20%28Spain%29.png"))
    }

    @Test
    fun unknownChecksumIsNotFoundWithoutGoingOnline() {
        val http = FakeHttp(200)
        val result = Libretro.Covers(http) { Libretro.parseDat(dat) }.cover(target, 0x12345678L)
        assertEquals(Sgdb.Failed(Sgdb.Reason.NOT_FOUND), result)
        assertTrue(http.urls.isEmpty())
    }

    @Test
    fun missingImageAndNoConnection() {
        assertEquals(Sgdb.Failed(Sgdb.Reason.NOT_FOUND), Libretro.Covers(FakeHttp(404)) { Libretro.parseDat(dat) }.cover(target, 0x8C4D3108L))
        assertEquals(Sgdb.Failed(Sgdb.Reason.OFFLINE), Libretro.Covers(FakeHttp(200, fail = true)) { Libretro.parseDat(dat) }.cover(target, 0x8C4D3108L))
        assertEquals(Sgdb.Failed(Sgdb.Reason.OFFLINE), Libretro.Covers(FakeHttp(200)) { null }.cover(target, 0x8C4D3108L))
    }

    @Test
    fun scraperTriesLibretroBeforeSteamGridDb() {
        val store = ArtworkStore(Files.createTempDirectory("libretro").toFile())
        var webCalls = 0
        val scraper = ArtworkScraper(
            store, folder = null,
            web = { webCalls++; Sgdb.Failed(Sgdb.Reason.NOT_FOUND) },
            lock = { _, _ -> null }, encode = { it }, now = { 1L },
            libretro = { _, _ -> Sgdb.Ok(Found(byteArrayOf(9), "libretro", "x")) },
        )
        assertEquals(Outcome.FOUND, scraper.scrapeOne(target, replace = false))
        assertEquals("libretro", store.meta("gba", 0x8C4D3108L)!!.source)
        assertEquals(0, webCalls)
    }
}

package com.khumam.gbaduo.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** GBADuo ES: packs pinned to one ROM still offered (with a warning) for another build of the same game. */
class OtherBuildTest {

    private fun manifest(id: String, crc: String?) = PackManifest.parse(
        """{"id":"$id","name":"$id","version":"1.0.0","author":"a","formatVersion":1,
            "match":{"gameCode":["BPRE"],"crc32":[${crc?.let { "\"$it\"" } ?: ""}]},"tickHz":4,"layout":"layout.json","values":{}}""",
    )

    private fun web(id: String, title: String, code: String = "BPRE") = CatalogPack(
        id = id, title = id, description = "", version = "1.0.0", author = "a", official = true,
        download = "https://x/$id.zip", sha256 = null, games = listOf(CatalogGame(title, code)),
        minAppVersion = null, canModifyGame = false, overview = null,
    )

    private val unbound = manifest("unbound", "d8900587")
    private val firered = manifest("firered", null)

    @Test
    fun aPinnedPackIsAnotherBuildForOtherChecksumsOnly() {
        assertTrue(unbound.matchesOtherBuild("BPRE", 0x12345678L))
        assertFalse(unbound.matchesOtherBuild("BPRE", 0xD8900587L))
        assertFalse(unbound.matchesOtherBuild("BPEE", 0x12345678L))
        assertFalse(firered.matchesOtherBuild("BPRE", 0x12345678L))
    }

    @Test
    fun otherBuildPacksAreListedAndMarked() {
        val cards = CompanionCards.build(listOf(firered), emptyList(), null, "1.0.6", installedOtherBuild = listOf(unbound))
        assertEquals(
            listOf(
                CompanionCard.Installed(firered, assigned = false),
                CompanionCard.Installed(unbound, assigned = false, otherBuild = true),
                CompanionCard.Import,
            ),
            cards,
        )
    }

    @Test
    fun theOfferFollowsTheRomTitle() {
        val packs = listOf(web("firered", "Pokémon FireRed"), web("unbound", "Pokémon Unbound"))
        assertEquals("unbound", PackCatalog.bestForTitle(packs, "BPRE", "Pokemon Unbound (ES) v2.1")?.id)
        assertEquals("firered", PackCatalog.bestForTitle(packs, "BPRE", "Pokemon - Fire Red Version (USA)")?.id)
        assertNull(PackCatalog.bestForTitle(packs, "BPRE", "Pokemon Saiph"))
        assertEquals("only", PackCatalog.bestForTitle(listOf(web("only", "Golden Sun", "AGSE")), "AGSE", "GS")?.id)
    }
}

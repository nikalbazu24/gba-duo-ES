package com.khumam.gbaduo.welcome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveFinderTest {

    private val emerald = GameRef("1", "Pokemon - Emerald Version (USA, Europe).gba", "Pokémon Emerald")
    private val esmeralda = GameRef("2", "Pokemon Esmeralda.gba", "POKEMON EMER")
    private val unbound = GameRef("3", "Pokemon Unbound v2.1.gba", "POKEMON FIRE")

    private fun save(path: String, modified: Long = 1L) = FoundSave(path, path, 8192, modified)

    @Test
    fun knowsSaveFiles() {
        assertTrue(SaveFinder.isSaveFile("Game.sav", 65536))
        assertTrue(SaveFinder.isSaveFile("Game.SRM", 512))
        assertFalse(SaveFinder.isSaveFile("Game.sav", 10))
        assertFalse(SaveFinder.isSaveFile("Game.gba", 65536))
        assertFalse(SaveFinder.isSaveFile(".hidden.sav", 65536))
    }

    @Test
    fun guessesTheEmulatorFromTheFolder() {
        assertEquals("RetroArch", SaveFinder.emulatorOf("RetroArch/saves/x.srm"))
        assertEquals("My Boy!", SaveFinder.emulatorOf("MyBoy/save/x.sav"))
        assertEquals("Pizza Boy", SaveFinder.emulatorOf("Pizza Boy GBA/x.sav"))
        assertEquals("Lemuroid", SaveFinder.emulatorOf("lemuroid/saves/x.srm"))
        assertEquals("Otro emulador", SaveFinder.emulatorOf("Partidas/x.sav"))
    }

    @Test
    fun matchesByRomNameIgnoringRegionTagsAndCase() {
        val result = SaveFinder.match(
            listOf(save("RetroArch/saves/Pokemon - Emerald Version (USA, Europe).srm"), save("MyBoy/pokemon esmeralda.sav")),
            listOf(emerald, esmeralda, unbound),
        )
        assertEquals(listOf(emerald, esmeralda).map { it.id }.toSet(), result.mapNotNull { it.game?.id }.toSet())
        assertEquals("RetroArch", result.first { it.game == emerald }.emulator)
    }

    @Test
    fun matchesByTitleWhenNamesDiffer() {
        val result = SaveFinder.match(listOf(save("x/Pokémon Emerald.sav")), listOf(emerald))
        assertEquals(emerald, result.single().game)
    }

    @Test
    fun keepsOnlyTheNewestSaveOfAGameAndListsUnknownSavesLast() {
        val result = SaveFinder.match(
            listOf(save("a/Pokemon Esmeralda.sav", 1), save("b/Pokemon Esmeralda.srm", 5), save("c/partida_vieja.sav", 3)),
            listOf(esmeralda),
        )
        assertEquals(2, result.size)
        assertEquals("b/Pokemon Esmeralda.srm", result[0].save.path)
        assertNull(result[1].game)
        assertEquals("partida_vieja.sav", result[1].save.name)
    }

    @Test
    fun hackNamedWithVersionStillMatches() {
        val result = SaveFinder.match(listOf(save("RetroArch/saves/Pokemon Unbound v2.1.srm")), listOf(unbound))
        assertEquals(unbound, result.single().game)
    }
}

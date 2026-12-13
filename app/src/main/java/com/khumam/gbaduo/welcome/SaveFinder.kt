package com.khumam.gbaduo.welcome

import com.khumam.gbaduo.library.artwork.ArtworkNames

/** A save file found in another emulator's folder. [id] locates it (a document URI); [path] is readable, for showing. */
data class FoundSave(val id: String, val path: String, val size: Long, val modified: Long) {
    val name: String get() = path.substringAfterLast('/')
}

/** A library game a save may belong to. [id] is the caller's own handle for it. */
data class GameRef(val id: String, val fileName: String, val title: String)

/** A save and the game it goes with, or null when no game matched; [emulator] is a guess from its folder. */
data class SaveMatch(val save: FoundSave, val game: GameRef?, val emulator: String)

/**
 * Pairs save files from other emulators (RetroArch, My Boy!, Pizza Boy, Lemuroid...) with the
 * library's games. They all name a save after its ROM, so a save matches a game whose ROM file
 * name or title is the same once region tags, punctuation, accents and case are set aside.
 * Pure, no Android.
 */
object SaveFinder {

    /** Battery saves; RetroArch and Lemuroid write .srm, the others .sav. Both are the raw save. */
    val EXTENSIONS = setOf("sav", "srm")
    const val MIN_SIZE = 512L
    const val MAX_SIZE = 1024L * 1024

    fun isSaveFile(name: String, size: Long): Boolean =
        name.substringAfterLast('.', "").lowercase() in EXTENSIONS && size in MIN_SIZE..MAX_SIZE && !name.startsWith(".")

    fun emulatorOf(path: String): String {
        val p = path.lowercase().replace(" ", "").replace("_", "").replace("-", "")
        return when {
            "retroarch" in p -> "RetroArch"
            "myboy" in p -> "My Boy!"
            "pizzaboy" in p -> "Pizza Boy"
            "lemuroid" in p -> "Lemuroid"
            "johngba" in p -> "John GBA"
            "mgba" in p -> "mGBA"
            else -> "Otro emulador"
        }
    }

    private val TAGS = Regex("""\([^)]*\)|\[[^]]*]""")

    /** The whole name, normalized: "Pokemon - Emerald (USA).srm" -> "pokemonemeraldusa". */
    fun exactKey(fileName: String): String = ArtworkNames.normalize(ArtworkNames.stem(fileName))

    /** Without region and dump tags: "Pokemon - Emerald (USA) [!].sav" -> "pokemonemerald". */
    fun looseKey(fileName: String): String {
        val stem = ArtworkNames.stem(fileName)
        return ArtworkNames.normalize(stem.replace(TAGS, "")).ifEmpty { ArtworkNames.normalize(stem) }
    }

    /**
     * Every save with its game. A game gets only its newest save; saves for no game come last,
     * so the player can pick one by hand.
     */
    fun match(saves: List<FoundSave>, games: List<GameRef>): List<SaveMatch> {
        val exact = HashMap<String, GameRef>()
        val loose = HashMap<String, GameRef>()
        for (game in games) {
            exact.putIfAbsent(exactKey(game.fileName), game)
            loose.putIfAbsent(looseKey(game.fileName), game)
            loose.putIfAbsent(looseKey(game.title), game)
        }
        val newestPerGame = LinkedHashMap<String, SaveMatch>()
        val unmatched = ArrayList<SaveMatch>()
        for (save in saves.sortedByDescending { it.modified }) {
            val game = exact[exactKey(save.name)] ?: loose[looseKey(save.name)]
            val match = SaveMatch(save, game, emulatorOf(save.path))
            if (game == null) unmatched += match
            else newestPerGame.putIfAbsent(game.id, match)
        }
        return newestPerGame.values.sortedBy { it.game!!.title.lowercase() } + unmatched.sortedBy { it.save.name.lowercase() }
    }
}

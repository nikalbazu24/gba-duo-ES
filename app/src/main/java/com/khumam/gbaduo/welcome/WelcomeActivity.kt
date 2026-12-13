package com.khumam.gbaduo.welcome

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.khumam.gbaduo.R
import com.khumam.gbaduo.library.GameTitle
import com.khumam.gbaduo.library.Platform
import com.khumam.gbaduo.library.RomEntry
import com.khumam.gbaduo.library.RomLibrary
import com.khumam.gbaduo.library.artwork.Artwork
import com.khumam.gbaduo.library.artwork.ArtworkPrefs
import com.khumam.gbaduo.library.ui.Fonts
import com.khumam.gbaduo.library.ui.Pixel
import com.khumam.gbaduo.library.ui.PixelBoxDrawable
import com.khumam.gbaduo.settings.ArtworkFolderActivity
import com.khumam.gbaduo.settings.PixelPage
import com.khumam.gbaduo.settings.SteamGridDbActivity
import com.khumam.gbaduo.storage.GameStorage
import com.khumam.gbaduo.storage.LegacyMigration
import com.khumam.gbaduo.storage.SaveFolder
import com.khumam.gbaduo.storage.SaveImport
import com.khumam.gbaduo.storage.SaveLibrary
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors

/**
 * First steps, in five pages: welcome, games (ROM folders), saves from another emulator, covers, done.
 * Opens by itself on a fresh install (no ROM folder yet) and again from Settings › Primeros pasos.
 * Every step can be skipped; nothing is replaced without the player ticking it, and a replaced save
 * is backed up first (see [SaveImport]).
 */
class WelcomeActivity : PixelPage() {

    private val io = Executors.newSingleThreadExecutor()
    private lateinit var library: RomLibrary
    private var step = 0
    @Volatile private var busy = false

    // Games
    private var games: List<RomEntry>? = null
    private var hudView: TextView? = null

    // Saves
    private var saves: List<SaveRow>? = null
    private var scanning = false
    private var importedCount = 0
    private var importFailed = 0

    // Covers
    private var coverResult: String? = null
    private var coverProgress: TextView? = null

    /** A save as the saves page shows it. [game] is set by matching or by the player's own pick. */
    private class SaveRow(val match: SaveMatch, var game: GameRef?, var picked: Boolean, var hasSave: Boolean)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        library = RomLibrary(this)
        step = savedInstanceState?.getInt(KEY_STEP) ?: 0
        show()
        loadGames()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_STEP, step)
    }

    override fun onRestart() {
        super.onRestart()
        // Back from a provider's settings page: its summary may have changed.
        if (step == STEP_COVERS) show()
    }

    // ---- frame ------------------------------------------------------------------------

    private fun show() {
        val titles = intArrayOf(R.string.welcome_title, R.string.welcome_games_title, R.string.welcome_saves_title,
            R.string.welcome_covers_title, R.string.welcome_done_title)
        val back = page(
            getString(titles[step]) + "  ${step + 1}/5",
            listOf("▲ ▼" to getString(R.string.welcome_hint_choose), "A" to getString(R.string.welcome_hint_ok),
                "B" to getString(R.string.back)),
        )
        back.setOnClickListener { previous() }
        hudView = null
        coverProgress = null
        when (step) {
            STEP_WELCOME -> welcomePage()
            STEP_GAMES -> gamesPage()
            STEP_SAVES -> savesPage()
            STEP_COVERS -> coversPage()
            else -> donePage()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && event.keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            previous()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    @Deprecated("Android Back")
    override fun onBackPressed() = previous()

    private fun previous() {
        if (busy) return
        if (step == 0) finishWizard() else { step--; show() }
    }

    private fun next() {
        if (busy) return
        step = (step + 1).coerceAtMost(STEP_DONE)
        show()
    }

    private fun finishWizard() {
        markDone(this)
        finish()
    }

    /** The bottom row: an optional secondary button, then the main one. Returns the main one. */
    private fun navRow(primary: String, onPrimary: () -> Unit, secondary: String? = null, onSecondary: (() -> Unit)? = null): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            clipChildren = false
            clipToPadding = false
        }
        if (secondary != null) {
            row.addView(button(secondary, Pixel.LAVENDER) { onSecondary?.invoke() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(14) })
        }
        val main = button("$primary ▶", Pixel.YELLOW, onPrimary)
        row.addView(main)
        content.addView(row, spaced(28))
        return main
    }

    // ---- 1. welcome -------------------------------------------------------------------

    private fun welcomePage() {
        dialogBox(getString(R.string.welcome_tab)) {
            addView(boxText(getString(R.string.welcome_intro), size = 16f))
            addView(boxText(getString(R.string.welcome_steps), size = 15f, top = 14))
        }
        note(getString(R.string.welcome_skip_note), top = 16)
        val start = navRow(getString(R.string.welcome_start), ::next, getString(R.string.welcome_later), ::finishWizard)
        focusFirst(start)
    }

    // ---- 2. games ---------------------------------------------------------------------

    private fun loadGames() {
        if (library.folders.isEmpty()) { games = emptyList(); return }
        io.execute {
            val list = runCatching { library.list() }.getOrDefault(emptyList())
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                games = list
                renderHud()
            }
        }
    }

    private fun gamesPage() {
        note(getString(R.string.welcome_games_intro), top = 0)
        val hasFolders = library.folders.isNotEmpty()
        val (card, _) = menuCard(
            R.drawable.ic_folders, Pixel.YELLOW,
            getString(if (hasFolders) R.string.welcome_games_add_more else R.string.welcome_games_pick),
            library.describeFolders().joinToString(", ") { it.name }.ifEmpty { getString(R.string.welcome_games_pick_summary) },
        ) { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQUEST_ROMS) }
        if (hasFolders) {
            hudView = hud(emptyList()).also { content.addView(it, spaced(16, ViewGroup.LayoutParams.WRAP_CONTENT)) }
            renderHud()
        }
        val main = if (hasFolders) navRow(getString(R.string.welcome_next), ::next)
        else navRow(getString(R.string.welcome_next), ::next, getString(R.string.welcome_skip), ::next)
        focusFirst(if (hasFolders) main else card)
    }

    private fun renderHud() {
        val view = hudView ?: return
        val list = games
        if (list == null) {
            view.text = getString(R.string.scanning)
            return
        }
        val counts = list.groupingBy { it.platform }.eachCount()
        view.text = null
        val cells = listOf(
            getString(R.string.hud_games) to list.size.toString(),
            "GBA" to (counts[Platform.GBA] ?: 0).toString(),
            "GBC" to (counts[Platform.GBC] ?: 0).toString(),
            "GB" to (counts[Platform.GB] ?: 0).toString(),
        )
        val fresh = hud(cells)
        view.text = fresh.text
    }

    // ---- 3. saves ---------------------------------------------------------------------

    private fun savesPage() {
        note(getString(R.string.welcome_saves_intro), top = 0)
        val rows = saves
        when {
            scanning -> content.addView(busyRow(getString(R.string.welcome_saves_scanning)), spaced(20))
            rows == null -> {
                val pick = button(getString(R.string.welcome_saves_pick), Pixel.YELLOW) { pickSaveFolder() }
                content.addView(pick, spaced(18, ViewGroup.LayoutParams.WRAP_CONTENT))
                navRow(getString(R.string.welcome_next), ::next, getString(R.string.welcome_skip), ::next)
                focusFirst(pick)
                return
            }
            rows.isEmpty() -> {
                note(getString(R.string.welcome_saves_none), top = 18)
                val again = button(getString(R.string.welcome_saves_other_folder), Pixel.LAVENDER) { pickSaveFolder() }
                content.addView(again, spaced(14, ViewGroup.LayoutParams.WRAP_CONTENT))
                focusFirst(navRow(getString(R.string.welcome_next), ::next))
                return
            }
        }
        if (rows == null || scanning) return

        content.addView(label(getString(R.string.welcome_saves_found, rows.size)), spaced(18))
        var first: View? = null
        for (row in rows) {
            val view = saveRowView(row)
            content.addView(view, spaced(10))
            if (first == null) first = view
        }
        val again = button(getString(R.string.welcome_saves_other_folder), Pixel.LAVENDER) { pickSaveFolder() }
        content.addView(again, spaced(16, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (importedCount > 0 || importFailed > 0) note(importSummary(), top = 12)

        val count = rows.count { it.picked && it.game != null }
        if (count > 0) navRow(getString(R.string.welcome_saves_import, count), ::importSaves, getString(R.string.welcome_skip), ::next)
        else navRow(getString(R.string.welcome_next), ::next)
        focusFirst(first ?: again)
    }

    private fun importSummary(): String =
        if (importFailed == 0) getString(R.string.welcome_saves_imported, importedCount)
        else getString(R.string.welcome_saves_imported_some, importedCount, importFailed)

    private fun saveRowView(row: SaveRow): View {
        val box = PixelBoxDrawable(this, Pixel.LAVENDER, shadowDp = 6f, shadowColor = SHADE, focusedFill = Pixel.YELLOW, focusedBorder = Pixel.PINK)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = box
            setPadding(dp(14), dp(10), dp(14) + box.shadow.toInt(), dp(10) + box.shadow.toInt())
            isClickable = true
            isFocusable = true
        }
        val game = row.game
        val check = TextView(this).apply {
            text = if (row.picked && game != null) "✓" else ""
            gravity = Gravity.CENTER
            typeface = Fonts.body(this@WelcomeActivity, 600)
            textSize = 16f
            setTextColor(Pixel.INK)
            background = PixelBoxDrawable(this@WelcomeActivity, if (row.picked && game != null) Pixel.MINT else Pixel.WHITE_SOFT, shadowDp = 0f, borderDp = 3f)
        }
        card.addView(check, LinearLayout.LayoutParams(dp(34), dp(34)))
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(TextView(this).apply {
            text = (game?.title ?: row.match.save.name).uppercase()
            typeface = Fonts.display(this@WelcomeActivity, bold = true)
            textSize = 14f
            setTextColor(Pixel.INK)
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(row.match.save.modified))
        column.addView(TextView(this).apply {
            text = if (game == null) getString(R.string.welcome_saves_unknown, row.match.emulator)
            else "${row.match.save.name} · ${row.match.emulator} · $date"
            typeface = Fonts.body(this@WelcomeActivity, 500)
            textSize = 12f
            setTextColor(Pixel.INK_SOFT)
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        })
        card.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(14); marginEnd = dp(10) })
        card.addView(TextView(this).apply {
            text = when {
                game == null -> getString(R.string.welcome_saves_choose_game)
                row.hasSave -> getString(R.string.welcome_saves_will_backup)
                else -> getString(R.string.welcome_saves_ready)
            }
            typeface = Fonts.body(this@WelcomeActivity, 600)
            textSize = 11f
            setTextColor(Pixel.INK)
            background = PixelBoxDrawable(this@WelcomeActivity,
                when { game == null -> Pixel.WHITE_SOFT; row.hasSave -> Pixel.YELLOW_SOFT; else -> Pixel.MINT }, shadowDp = 0f, borderDp = 2f)
            setPadding(dp(8), dp(4), dp(8), dp(4))
        })
        card.setOnClickListener {
            if (row.game == null) chooseGame(row) else { row.picked = !row.picked; show() }
        }
        return card
    }

    private fun chooseGame(row: SaveRow) {
        val list = games.orEmpty().sortedBy { title(it).lowercase() }
        if (list.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.welcome_saves_choose_title, row.match.save.name))
            .setItems(list.map(::title).toTypedArray()) { _, which ->
                val entry = list[which]
                row.game = ref(entry)
                row.picked = true
                io.execute {
                    val has = hasSave(entry)
                    runOnUiThread { row.hasSave = has; if (!isDestroyed && step == STEP_SAVES) show() }
                }
                show()
            }
            .setNegativeButton(R.string.controls_cancel, null)
            .show()
    }

    private fun pickSaveFolder() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQUEST_SAVES)
    }

    private fun scanSaves(tree: Uri) {
        scanning = true
        busy = true
        importedCount = 0
        importFailed = 0
        show()
        io.execute {
            val result = runCatching {
                val list = games ?: library.list().also { games = it }
                val found = listSaveFiles(tree)
                val byId = list.associateBy(::refId)
                SaveFinder.match(found, list.map(::ref)).map { match ->
                    val entry = match.game?.let { byId[it.id] }
                    SaveRow(match, match.game, picked = match.game != null, hasSave = entry != null && hasSave(entry))
                }
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                scanning = false
                busy = false
                saves = result.getOrDefault(emptyList())
                if (step == STEP_SAVES) show()
            }
        }
    }

    /** Every save file under [tree] (a few folders deep), with its path inside the tree for showing. */
    private fun listSaveFiles(tree: Uri): List<FoundSave> {
        val out = ArrayList<FoundSave>()
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val rootName = runCatching { androidx.documentfile.provider.DocumentFile.fromTreeUri(this, tree)?.name }.getOrNull().orEmpty()
        fun walk(docId: String, path: String, depth: Int) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            val subfolders = ArrayList<Pair<String, String>>()
            contentResolver.query(children, columns, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    if (name.startsWith(".")) continue
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        subfolders += id to "$path/$name"
                    } else {
                        val size = if (c.isNull(3)) 0 else c.getLong(3)
                        if (SaveFinder.isSaveFile(name, size)) {
                            val modified = if (c.isNull(4)) 0 else c.getLong(4)
                            out += FoundSave(DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), "$path/$name", size, modified)
                        }
                    }
                }
            }
            if (depth < MAX_DEPTH && out.size < MAX_SAVES) subfolders.forEach { (id, p) -> walk(id, p, depth + 1) }
        }
        walk(DocumentsContract.getTreeDocumentId(tree), rootName, 0)
        return out
    }

    private fun importSaves() {
        val rows = saves ?: return
        val chosen = rows.filter { it.picked && it.game != null }
        if (chosen.isEmpty()) { next(); return }
        busy = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        content.addView(busyRow(getString(R.string.welcome_saves_importing)), spaced(16))
        io.execute {
            val byId = games.orEmpty().associateBy(::refId)
            var done = 0
            var failed = 0
            for (row in chosen) {
                val entry = byId[row.game!!.id]
                val ok = entry != null && runCatching { importOne(entry, Uri.parse(row.match.save.id)) }.getOrDefault(false)
                if (ok) { done++; row.picked = false; row.hasSave = true } else failed++
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                busy = false
                importedCount += done
                importFailed = failed
                if (failed == 0) next() else show()
            }
        }
    }

    /** Copies one save in as the game's `game.sav`, backing up any it had. Blocking. */
    private fun importOne(entry: RomEntry, save: Uri): Boolean {
        val bytes = contentResolver.openInputStream(save)?.use(SaveImport::readCapped) ?: return false
        val storage = storageOf(entry) ?: return false
        storage.ensureDirs()
        val folder: Uri? = SaveFolder.uri(this)
        val root = folder?.let { runCatching { SaveFolder.open(this) }.getOrNull() }
        val remote = root?.let {
            runCatching { SaveLibrary.gameDir(it, storage.dir.parentFile?.name.orEmpty(), storage.dir.name, create = true) }.getOrNull()
        }
        return SaveImport.import(storage.dir, bytes, remote, folder?.toString().orEmpty()) is SaveImport.Result.Done
    }

    private fun storageOf(entry: RomEntry): GameStorage? {
        val crc = library.crc32(entry) ?: return null
        val storage = GameStorage.forGame(filesDir, entry.platform, entry.title, entry.gameCode, crc)
        LegacyMigration.migrate(filesDir, entry.fileName, crc, storage)
        return storage
    }

    private fun hasSave(entry: RomEntry): Boolean = runCatching {
        storageOf(entry)?.let { File(it.dir, "game.sav").isFile } ?: false
    }.getOrDefault(false)

    private fun title(entry: RomEntry) = GameTitle.display(entry.fileName, entry.title)
    private fun refId(entry: RomEntry) = entry.uri?.toString() ?: entry.fileName
    private fun ref(entry: RomEntry) = GameRef(refId(entry), entry.fileName, title(entry))

    // ---- 4. covers --------------------------------------------------------------------

    private fun coversPage() {
        note(getString(R.string.welcome_covers_intro), top = 0)
        val libretroOn = ArtworkPrefs.libretro(this)
        val (first, _) = menuCard(R.drawable.ic_trophy, Pixel.MINT, getString(R.string.provider_libretro),
            getString(if (libretroOn) R.string.provider_libretro_on else R.string.provider_libretro_off)) {
            ArtworkPrefs.setLibretro(this, !ArtworkPrefs.libretro(this))
            show()
        }
        menuCard(R.drawable.ic_folders, Pixel.CORAL, getString(R.string.provider_folder),
            ArtworkPrefs.folderName(this) ?: getString(R.string.welcome_covers_folder_summary)) {
            startActivity(Intent(this, ArtworkFolderActivity::class.java))
        }
        menuCard(R.drawable.ic_settings, Pixel.PURPLE_LIGHT, getString(R.string.provider_sgdb),
            getString(if (ArtworkPrefs.sgdbKey(this) != null) R.string.provider_key_saved else R.string.welcome_covers_sgdb_summary)) {
            startActivity(Intent(this, SteamGridDbActivity::class.java))
        }
        coverProgress = TextView(this).apply {
            typeface = Fonts.body(this@WelcomeActivity, 600)
            textSize = 14f
            setTextColor(Pixel.YELLOW)
            text = coverResult
            visibility = if (coverResult == null) View.GONE else View.VISIBLE
        }
        content.addView(coverProgress, spaced(16))
        if (coverResult == null) {
            val count = games?.size ?: 0
            val run = navRow(getString(R.string.welcome_covers_run, count), ::scrapeCovers, getString(R.string.welcome_skip), ::next)
            focusFirst(if (busy) first else run)
        } else {
            focusFirst(navRow(getString(R.string.welcome_next), ::next))
        }
    }

    private fun scrapeCovers() {
        val useFolder = ArtworkPrefs.folderUri(this) != null
        val useWeb = ArtworkPrefs.sgdbKey(this) != null
        val useLibretro = ArtworkPrefs.libretro(this)
        if (!useFolder && !useWeb && !useLibretro) {
            coverProgress?.apply { text = getString(R.string.scraping_nothing_set); visibility = View.VISIBLE }
            return
        }
        busy = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        io.execute {
            val summary = runCatching {
                val list = games ?: library.list().also { games = it }
                val targets = list.map { Artwork.target(library, it) }
                Artwork.scraper(this, useFolder, useWeb, useLibretro = useLibretro).run(targets, replace = false, cancelled = { isDestroyed }) { done, total ->
                    runOnUiThread { coverProgress?.apply { text = getString(R.string.scraping_progress, done, total); visibility = View.VISIBLE } }
                }
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                busy = false
                coverResult = summary.fold(
                    { s -> getString(R.string.scraping_done, s.found, s.notFound, s.skipped) },
                    { getString(R.string.scraping_offline) },
                )
                if (step == STEP_COVERS) show()
            }
        }
    }

    // ---- 5. done ----------------------------------------------------------------------

    private fun donePage() {
        val count = games?.size ?: 0
        val art = Artwork.store(this).count()
        dialogBox(getString(R.string.welcome_done_tab)) {
            addView(boxText("✓ " + if (count > 0) getString(R.string.welcome_done_games, count) else getString(R.string.welcome_done_games_none), size = 16f))
            addView(boxText("✓ " + if (importedCount > 0) getString(R.string.welcome_done_saves, importedCount) else getString(R.string.welcome_done_saves_none), size = 16f, top = 8))
            addView(boxText("✓ " + if (art > 0) getString(R.string.welcome_done_covers, art) else getString(R.string.welcome_done_covers_none), size = 16f, top = 8))
        }
        note(getString(R.string.welcome_done_note), top = 16)
        focusFirst(navRow(getString(R.string.welcome_done_go), ::finishWizard))
    }

    // ---- results ----------------------------------------------------------------------

    @Deprecated("Activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQUEST_ROMS -> {
                runCatching {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                }
                library.addFolder(uri)
                games = null
                saves = null
                show()
                loadGames()
            }
            REQUEST_SAVES -> scanSaves(uri)
        }
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val PREFS = "welcome"
        private const val KEY_DONE = "done"
        private const val KEY_STEP = "step"
        private const val REQUEST_ROMS = 41
        private const val REQUEST_SAVES = 42
        private const val MAX_DEPTH = 5
        private const val MAX_SAVES = 2000
        private const val STEP_WELCOME = 0
        private const val STEP_GAMES = 1
        private const val STEP_SAVES = 2
        private const val STEP_COVERS = 3
        private const val STEP_DONE = 4

        fun isDone(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DONE, false)

        fun markDone(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DONE, true).apply()
        }

        /** On a fresh install: the wizard, before the empty library. */
        fun openIfFirstRun(context: Context, library: RomLibrary) {
            if (!isDone(context) && library.folders.isEmpty()) context.startActivity(Intent(context, WelcomeActivity::class.java))
        }
    }
}

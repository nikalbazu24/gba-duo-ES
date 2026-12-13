package com.khumam.gbaduo.companion.universal

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.khumam.gbaduo.R
import com.khumam.gbaduo.library.PlayStats
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** What the universal companion shows. The player fills it in and updates it; Compose redraws on each change. */
class UniversalState {
    var title by mutableStateOf("")
    var platform by mutableStateOf("GBA")
    var cover by mutableStateOf<ImageBitmap?>(null)
    /** Play time saved for this game before this session. */
    var playtimeMs by mutableStateOf(0L)
    /** [SystemClock.elapsedRealtime] when this session's play began. */
    var sessionStart by mutableStateOf(SystemClock.elapsedRealtime())
    var lastPlayed by mutableStateOf(0L)
    var gameSaveModified by mutableStateOf(0L)
    /** Modified time of save-state slots 1–9; 0 = empty. */
    var slots by mutableStateOf(List(9) { 0L })
    var selectedSlot by mutableIntStateOf(1)
    var fastForward by mutableStateOf(false)
    /** A companion pack made for this game that isn't installed: its name. */
    var offer by mutableStateOf<String?>(null)
    var offerBusy by mutableStateOf(false)
    var offerError by mutableStateOf<String?>(null)
    var cheats by mutableStateOf<List<String>>(emptyList())
    var achievements by mutableStateOf<Achievements?>(null)
    /** A short message about the last tap (saved, loaded...), shown under the tabs. */
    var message by mutableStateOf<String?>(null)
}

data class Achievements(val title: String?, val total: Int, val unlocked: Int, val recent: List<String>)

/** What a tap on the universal companion asks the player to do. */
interface UniversalActions {
    fun saveSlot(slot: Int)
    fun loadSlot(slot: Int)
    fun toggleFastForward()
    fun openMenu()
    fun installOffer()
    fun dismissOffer()
    fun refreshSlots()
}

private val INK = Color(0xFF241A45)
private val INK_SOFT = Color(0xFF4A3F6B)
private val SHADE = Color(0xFF120C26)
private val PURPLE = Color(0xFF5B4B95)
private val PURPLE_DARK = Color(0xFF3D2F6E)
private val PURPLE_LIGHT = Color(0xFF7B6BB5)
private val LAVENDER = Color(0xFFF1EEFB)
private val ON_INK_SOFT = Color(0xFFB3ABD3)
private val YELLOW = Color(0xFFF3C234)
private val YELLOW_SOFT = Color(0xFFFFE9A3)
private val CORAL = Color(0xFFF2707A)
private val PINK = Color(0xFFF25C8A)
private val MINT = Color(0xFFA8E6B0)
private val WHITE_SOFT = Color(0xFFFFFDF7)
private val SCREEN = Color(0xFFE4E1EA)

private val DisplayFont = FontFamily(Font(R.font.silkscreen), Font(R.font.silkscreen_bold, FontWeight.Bold))
private val BodyFont = FontFamily(
    Font(R.font.plex_mono), Font(R.font.plex_mono_medium, FontWeight.Medium), Font(R.font.plex_mono_semibold, FontWeight.SemiBold),
)

private fun Modifier.pixelBox(fill: Color, border: Color = INK, width: Dp = 3.dp) = background(fill).border(width, border)

@Composable
private fun Label(text: String, color: Color = INK, size: TextUnit = 12.sp, modifier: Modifier = Modifier, align: TextAlign? = null) =
    BasicText(
        text.uppercase(), modifier,
        style = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = size, color = color, letterSpacing = 0.5.sp, textAlign = align ?: TextAlign.Start),
        maxLines = 2, overflow = TextOverflow.Ellipsis,
    )

@Composable
private fun Body(text: String, color: Color = INK, size: TextUnit = 13.sp, weight: FontWeight = FontWeight.Medium, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) =
    BasicText(text, modifier, style = TextStyle(fontFamily = BodyFont, fontWeight = weight, fontSize = size, color = color, lineHeight = size * 1.35f),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis)

@Composable
private fun PixelButton(text: String, fill: Color, modifier: Modifier = Modifier, size: TextUnit = 12.sp, onClick: () -> Unit) {
    Box(
        modifier.pixelBox(fill).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Label(text, size = size, align = TextAlign.Center) }
}

/** The second screen for a game without a companion pack of its own. */
@Composable
fun UniversalCompanion(state: UniversalState, actions: UniversalActions) {
    var tab by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); tick++ } }
    LaunchedEffect(state.message) { if (state.message != null) { delay(3_000); state.message = null } }

    Column(Modifier.fillMaxSize().background(INK)) {
        state.offer?.let { pack ->
            Row(
                Modifier.fillMaxWidth().background(YELLOW).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Body(
                    state.offerError ?: if (state.offerBusy) stringResource(R.string.universal_offer_installing, pack)
                    else stringResource(R.string.universal_offer, pack),
                    weight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 2,
                )
                if (!state.offerBusy) {
                    PixelButton(stringResource(R.string.universal_offer_install), LAVENDER) { actions.installOffer() }
                    PixelButton(stringResource(R.string.universal_offer_dismiss), YELLOW_SOFT) { actions.dismissOffer() }
                }
            }
        }

        // Title row
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Cartridge(state, Modifier.size(width = 34.dp, height = 42.dp), mini = true)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Label(state.title, color = YELLOW, size = 16.sp)
                val session = ((SystemClock.elapsedRealtime() - state.sessionStart) / 60_000).toInt().also { tick }
                Body(stringResource(R.string.universal_session, state.platform, session), color = ON_INK_SOFT, size = 12.sp)
            }
        }

        // Tabs
        val tabs = listOf(R.string.universal_tab_game, R.string.universal_tab_slots, R.string.universal_tab_cheats, R.string.universal_tab_achievements)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            tabs.forEachIndexed { i, res ->
                val on = i == tab
                Box(
                    Modifier.weight(1f).pixelBox(if (on) YELLOW else PURPLE_DARK, SHADE)
                        .clickable { tab = i; if (i == 1) actions.refreshSlots() }.padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) { Label(stringResource(res), color = if (on) INK else LAVENDER, size = 11.sp, align = TextAlign.Center) }
            }
        }

        // Panel
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp).pixelBox(LAVENDER, SHADE).padding(12.dp)) {
            when (tab) {
                0 -> GameTab(state, tick)
                1 -> SlotsTab(state, actions)
                2 -> CheatsTab(state)
                else -> AchievementsTab(state)
            }
        }

        state.message?.let {
            Body(it, color = YELLOW, size = 12.sp, weight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp, top = 6.dp), maxLines = 1)
        }

        // Quick actions
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val quick = state.selectedSlot
            PixelButton(stringResource(R.string.universal_quick_save, quick), YELLOW, Modifier.weight(1f)) { actions.saveSlot(quick) }
            PixelButton(stringResource(R.string.universal_quick_load, quick), MINT, Modifier.weight(1f)) { actions.loadSlot(quick) }
            PixelButton(
                stringResource(if (state.fastForward) R.string.universal_fast_on else R.string.universal_fast_off),
                if (state.fastForward) PINK else LAVENDER, Modifier.weight(1f),
            ) { actions.toggleFastForward() }
            PixelButton(stringResource(R.string.universal_menu), CORAL, Modifier.weight(1f)) { actions.openMenu() }
        }
    }
}

@Composable
private fun Cartridge(state: UniversalState, modifier: Modifier, mini: Boolean = false) {
    val shell = when (state.platform) { "GBC" -> YELLOW; "GB" -> SCREEN; else -> PURPLE }
    Box(modifier.pixelBox(shell, SHADE).padding(start = if (mini) 4.dp else 12.dp, end = if (mini) 4.dp else 12.dp, top = if (mini) 4.dp else 12.dp, bottom = if (mini) 8.dp else 22.dp)) {
        val cover = state.cover
        if (cover != null) {
            Image(cover, null, Modifier.fillMaxSize().border(2.dp, SHADE), contentScale = ContentScale.Fit)
        } else {
            Box(Modifier.fillMaxSize().pixelBox(PURPLE_LIGHT, SHADE, 2.dp), contentAlignment = Alignment.BottomStart) {
                if (!mini) Label(state.platform, color = LAVENDER, size = 10.sp, modifier = Modifier.background(INK).padding(horizontal = 4.dp, vertical = 2.dp))
            }
        }
    }
}

@Composable
private fun Stat(title: String, value: String, modifier: Modifier) {
    Column(modifier.pixelBox(WHITE_SOFT).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Label(title, color = INK_SOFT, size = 10.sp)
        Body(value, size = 16.sp, weight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun GameTab(state: UniversalState, tick: Int) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Cartridge(state, Modifier.width(130.dp).fillMaxHeight())
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tick
            val live = state.playtimeMs + (SystemClock.elapsedRealtime() - state.sessionStart)
            val used = state.slots.count { it > 0 }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(stringResource(R.string.universal_playtime), PlayStats.formatPlaytime(live), Modifier.weight(1f))
                Stat(stringResource(R.string.universal_last_played), whenText(state.lastPlayed), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(stringResource(R.string.universal_game_save), whenText(state.gameSaveModified), Modifier.weight(1f))
                Stat(stringResource(R.string.universal_slots_used), stringResource(R.string.universal_slots_count, used), Modifier.weight(1f))
            }
            state.achievements?.let { a ->
                Stat(stringResource(R.string.universal_tab_achievements), stringResource(R.string.universal_ach_count, a.unlocked, a.total), Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun whenText(millis: Long): String = if (millis <= 0) stringResource(R.string.universal_never) else Times.relative(millis)

@Composable
private fun SlotsTab(state: UniversalState, actions: UniversalActions) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in 0 until 3) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (col in 0 until 3) {
                    val slot = row * 3 + col + 1
                    val modified = state.slots.getOrElse(slot - 1) { 0L }
                    val on = slot == state.selectedSlot
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .pixelBox(WHITE_SOFT, if (on) PINK else INK, if (on) 4.dp else 3.dp)
                            .clickable { state.selectedSlot = slot },
                    ) {
                        Box(Modifier.weight(1f).fillMaxWidth().background(if (modified > 0) SLOT_COLORS[slot % SLOT_COLORS.size] else SCREEN)) {
                            Label("$slot", color = LAVENDER, size = 11.sp, modifier = Modifier.background(INK).padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                        Body(
                            if (modified > 0) Times.relative(modified) else stringResource(R.string.universal_slot_empty),
                            size = 11.sp, weight = FontWeight.SemiBold, maxLines = 1,
                            modifier = Modifier.fillMaxWidth().background(WHITE_SOFT).padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val slot = state.selectedSlot
            PixelButton(stringResource(R.string.universal_save_in, slot), YELLOW, Modifier.weight(1f)) { actions.saveSlot(slot) }
            PixelButton(stringResource(R.string.universal_load_from, slot), MINT, Modifier.weight(1f)) { actions.loadSlot(slot) }
        }
    }
}

private val SLOT_COLORS = listOf(Color(0xFF3B6FB6), Color(0xFF2E7D5B), Color(0xFFB8862E), Color(0xFFC2452F), Color(0xFF5A8FA8))

@Composable
private fun CheatsTab(state: UniversalState) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.cheats.isEmpty()) {
            Body(stringResource(R.string.universal_cheats_none))
        } else {
            Label(stringResource(R.string.universal_cheats_active, state.cheats.size), size = 11.sp, color = INK_SOFT)
            for (name in state.cheats) {
                Row(Modifier.fillMaxWidth().pixelBox(WHITE_SOFT).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(18.dp).pixelBox(MINT, INK, 2.dp))
                    Spacer(Modifier.width(10.dp))
                    Body(name, weight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
        Body(stringResource(R.string.universal_cheats_how), color = INK_SOFT, size = 12.sp)
    }
}

@Composable
private fun AchievementsTab(state: UniversalState) {
    val a = state.achievements
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (a == null) {
            Body(stringResource(R.string.universal_ach_none))
            return@Column
        }
        Label(stringResource(R.string.universal_ach_count, a.unlocked, a.total), size = 20.sp)
        val fraction = if (a.total > 0) a.unlocked.toFloat() / a.total else 0f
        Box(Modifier.fillMaxWidth().height(20.dp).pixelBox(WHITE_SOFT)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(MINT))
        }
        if (a.recent.isNotEmpty()) {
            Label(stringResource(R.string.universal_ach_recent), size = 11.sp, color = INK_SOFT)
            for (title in a.recent) {
                Row(Modifier.fillMaxWidth().pixelBox(WHITE_SOFT).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label("✓", size = 12.sp)
                    Spacer(Modifier.width(10.dp))
                    Body(title, weight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

/** "Hoy 10:31", "Ayer 21:10", "12 dic 18:44". */
object Times {
    fun relative(millis: Long, now: Long = System.currentTimeMillis()): String {
        val day = Calendar.getInstance().apply { timeInMillis = millis }
        val today = Calendar.getInstance().apply { timeInMillis = now }
        val time = SimpleDateFormat("HH:mm", Locale.US).format(Date(millis))
        val sameYear = day.get(Calendar.YEAR) == today.get(Calendar.YEAR)
        val diff = today.get(Calendar.DAY_OF_YEAR) - day.get(Calendar.DAY_OF_YEAR)
        return when {
            sameYear && diff == 0 -> "Hoy $time"
            sameYear && diff == 1 -> "Ayer $time"
            else -> SimpleDateFormat("d MMM HH:mm", Locale("es")).format(Date(millis))
        }
    }
}

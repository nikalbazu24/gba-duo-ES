package com.khumam.gbaduo.companion.universal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class TimesTest {

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply { clear(); set(year, month, day, hour, minute) }.timeInMillis

    @Test
    fun todayAndYesterday() {
        val now = at(2026, Calendar.DECEMBER, 13, 20, 0)
        assertEquals("Hoy 10:31", Times.relative(at(2026, Calendar.DECEMBER, 13, 10, 31), now))
        assertEquals("Ayer 21:10", Times.relative(at(2026, Calendar.DECEMBER, 12, 21, 10), now))
    }

    @Test
    fun olderDatesShowTheDay() {
        val now = at(2026, Calendar.DECEMBER, 13, 20, 0)
        val text = Times.relative(at(2026, Calendar.DECEMBER, 1, 18, 44), now)
        assertTrue(text, text.startsWith("1 ") && text.endsWith("18:44"))
    }
}

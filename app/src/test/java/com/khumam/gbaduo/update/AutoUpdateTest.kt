package com.khumam.gbaduo.update

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoUpdateTest {
    @Test
    fun releaseNotesBecomePlainText() {
        assertEquals("GBADuo ES 1.0.6.5\n\n• Pantalla completa en el menú", AutoUpdate.plain("## GBADuo ES 1.0.6.5\n\n- **Pantalla completa** en el menú"))
    }
}

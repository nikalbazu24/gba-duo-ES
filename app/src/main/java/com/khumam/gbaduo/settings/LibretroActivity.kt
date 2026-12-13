package com.khumam.gbaduo.settings

import android.os.Bundle
import android.view.ViewGroup
import com.khumam.gbaduo.R
import com.khumam.gbaduo.library.artwork.ArtworkPrefs
import com.khumam.gbaduo.library.ui.Pixel
import com.khumam.gbaduo.library.ui.PixelButton

/** Providers > libretro: free covers found by ROM checksum. On by default; one switch. */
class LibretroActivity : PixelPage() {

    private lateinit var toggle: PixelButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page(getString(R.string.provider_libretro))
        note(getString(R.string.libretro_intro), top = 0)
        toggle = button("", Pixel.YELLOW) {
            ArtworkPrefs.setLibretro(this, !ArtworkPrefs.libretro(this))
            render()
        }
        content.addView(toggle, spaced(16, ViewGroup.LayoutParams.WRAP_CONTENT))
        note(getString(R.string.libretro_note), top = 14)
        render()
        focusFirst(toggle)
    }

    private fun render() {
        val on = ArtworkPrefs.libretro(this)
        toggle.text = getString(R.string.libretro_use, getString(if (on) R.string.scraping_on else R.string.scraping_off))
        toggle.style(if (on) Pixel.YELLOW else Pixel.LAVENDER)
    }
}

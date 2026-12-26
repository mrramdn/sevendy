package io.github.mrramdn.sevendy.settings

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.ui.IndonesianActivity
import io.github.mrramdn.sevendy.ui.ScreenOpener
import io.github.mrramdn.sevendy.ui.keepClearOfBars
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Lisensi": what others made and Sevendy uses. */
class LicencesActivity : IndonesianActivity(R.layout.settings_licences_screen) {

    private val screens = ScreenOpener(this, { findViewById(R.id.licences_screen) })

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        findViewById<View>(R.id.licences_screen).keepClearOfBars(top = true, bottom = true)
        link(R.id.licences_font, R.string.settings_font_link)
        link(R.id.licences_androidx, R.string.settings_androidx_link)
        link(R.id.licences_material, R.string.settings_material_link)
        link(R.id.licences_kotlin, R.string.settings_kotlin_link)
        link(R.id.licences_apache, R.string.settings_apache_link)

        // Whoever gives the font to others has to give its whole licence along.
        val licence: TextView = findViewById(R.id.licences_ofl)
        lifecycleScope.launch {
            licence.text = withContext(Dispatchers.IO) {
                assets.open("instrument_sans_ofl.txt").use { it.readBytes().decodeToString() }
            }
        }
    }

    private fun link(@IdRes row: Int, @StringRes address: Int) {
        findViewById<View>(row).setOnClickListener {
            screens.open { startActivity(Intent(Intent.ACTION_VIEW, getString(address).toUri())) }
        }
    }
}

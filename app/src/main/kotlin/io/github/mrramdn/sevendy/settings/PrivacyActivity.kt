package io.github.mrramdn.sevendy.settings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.ui.IndonesianActivity
import io.github.mrramdn.sevendy.ui.ScreenOpener
import io.github.mrramdn.sevendy.ui.keepClearOfBars

/** "Kebijakan privasi". All of it stands in the layout; only the address at the end can be tapped. */
class PrivacyActivity : IndonesianActivity(R.layout.settings_privacy_screen) {

    private val screens = ScreenOpener(this, { findViewById(R.id.privacy_screen) })

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        findViewById<View>(R.id.privacy_screen).keepClearOfBars(top = true, bottom = true)
        findViewById<View>(R.id.privacy_mail).setOnClickListener {
            // "mailto:" keeps apps that do not send mail out of the choice.
            val address = Uri.fromParts("mailto", getString(R.string.privacy_contact_address), null)
            screens.open { startActivity(Intent(Intent.ACTION_SENDTO, address)) }
        }
    }
}

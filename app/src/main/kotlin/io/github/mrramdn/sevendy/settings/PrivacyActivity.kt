package io.github.mrramdn.sevendy.settings

import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.ui.IndonesianActivity
import io.github.mrramdn.sevendy.ui.keepClearOfBars

/** "Kebijakan privasi". All of it stands in the layout. */
class PrivacyActivity : IndonesianActivity(R.layout.settings_privacy_screen) {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        findViewById<View>(R.id.privacy_screen).keepClearOfBars(top = true, bottom = true)
    }
}

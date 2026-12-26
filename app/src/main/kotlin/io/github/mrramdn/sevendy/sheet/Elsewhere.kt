package io.github.mrramdn.sevendy.sheet

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.settings.PrivacyActivity

fun Context.openPrivacy() = startActivity(Intent(this, PrivacyActivity::class.java))

/** For whoever asks for help with an error. */
fun Context.copyCode(code: String) {
    getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), code))
    // From Android 13 on the phone says so itself.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(this, R.string.sheet_code_copied, Toast.LENGTH_SHORT).show()
    }
}

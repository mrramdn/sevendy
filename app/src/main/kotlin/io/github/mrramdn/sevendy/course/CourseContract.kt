package io.github.mrramdn.sevendy.course

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import io.github.mrramdn.sevendy.ui.Said

private const val TEXT = "text"
private const val VERSION = "version"

/**
 * Opens the page about the course of the weekly class with this number. When the course was deleted there, the page
 * closes by itself, and this gives the line with "Urungkan" for the screen that comes back.
 */
class CourseContract : ActivityResultContract<Long, Said?>() {

    override fun createIntent(context: Context, input: Long): Intent = CourseActivity.intent(context, input)

    override fun parseResult(resultCode: Int, intent: Intent?): Said? =
        intent?.takeIf { resultCode == Activity.RESULT_OK && it.hasExtra(TEXT) }
            ?.let { Said(it.getIntExtra(TEXT, 0), it.getIntExtra(VERSION, 0)) }

    companion object {
        fun closedAfter(line: Said): Intent = Intent().putExtra(TEXT, line.text).putExtra(VERSION, line.undo)
    }
}

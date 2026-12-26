package io.github.mrramdn.sevendy.data

import android.content.Context
import java.time.LocalDate

private const val GIVEN_ON = "given_on"
private const val VERSION = "version"

/** Goes up when the text on the screen promises something else than before. Then everybody is asked again. */
private const val TEXT_VERSION = 1

/** Whether messages may go to the server and to Claude. Nothing is sent without it. */
class Consent(context: Context) {

    private val preferences = context.getSharedPreferences("consent", Context.MODE_PRIVATE)

    /** Null when it was never given, was withdrawn, or was given for an older text. */
    val givenOn: LocalDate?
        get() {
            val day = preferences.getString(GIVEN_ON, null)
            return if (day == null || preferences.getInt(VERSION, 0) < TEXT_VERSION) null else LocalDate.parse(day)
        }

    fun give(today: LocalDate) {
        preferences.edit().putString(GIVEN_ON, today.toString()).putInt(VERSION, TEXT_VERSION).apply()
    }

    /** SevendyApp.withdrawConsent is the one to call from a screen, because it also forgets the last answer. */
    fun withdraw() {
        preferences.edit().clear().apply()
    }
}

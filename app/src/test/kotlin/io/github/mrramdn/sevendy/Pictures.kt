package io.github.mrramdn.sevendy

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.graphics.createBitmap
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.mrramdn.sevendy.data.EventDb
import io.github.mrramdn.sevendy.data.EventStore
import java.io.File
import org.junit.Assert.assertEquals
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers

/** Lets everything that waits run, until [condition] is true. */
fun waitUntil(what: String, condition: () -> Boolean) {
    repeat(1_000) {
        shadowOf(Looper.getMainLooper()).idle()
        if (condition()) return
        Thread.sleep(5)
    }
    error("Waited too long until $what")
}

/** As long as the phone [isFull], the file with the agenda cannot grow. */
fun EventStore.setFull(isFull: Boolean) {
    val database = ReflectionHelpers.getField<EventDb>(this, "db").writableDatabase
    // SQLite never makes it less than there is now.
    database.maximumSize = if (isFull) database.pageSize else 1L shl 30
}

/** The words that every screen has for a page or a picker that the phone misses. */
const val NO_APP = "Ponsel ini tidak punya aplikasi untuk membukanya."

/** Waits until [words] stand at the bottom of the window that [view] is in. */
fun waitForLine(view: View, words: String) = waitUntil("it says: $words") {
    view.rootView.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)?.text == words
}

/** Draws screens as they are on a phone into app/build/pictures, to look at them on the laptop. */
object Pictures {

    private val folder = File("build/pictures").apply { mkdirs() }

    /** The bars of a phone with three buttons at the bottom, and over that a [keyboard] of so many dp. */
    fun Activity.insets(keyboard: Int = 0): WindowInsetsCompat {
        val density = resources.displayMetrics.density
        return WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (36 * density).toInt(), 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (48 * density).toInt()))
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (keyboard * density).toInt()))
            .setVisible(WindowInsetsCompat.Type.ime(), keyboard > 0)
            .build()
    }

    /** Opens a [keyboard] of so many dp. With 0 it is closed. The picture then only has its place. */
    fun openKeyboard(activity: Activity, keyboard: Int) {
        ViewCompat.dispatchApplyWindowInsets(activity.window.decorView, activity.insets(keyboard))
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** With the dialog or the sheet that lies over it, if there is one. Nothing on it may be cut off or too small. */
    fun save(activity: Activity, name: String, keyboard: Int = 0) {
        val dialog = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
        val windows = listOfNotNull(activity.window, dialog?.window).map { it.decorView }
        for (window in windows) {
            ViewCompat.dispatchApplyWindowInsets(window, activity.insets(keyboard))
        }
        shadowOf(Looper.getMainLooper()).idle()
        val screen = windows.first()
        val picture = createBitmap(screen.width, screen.height)
        val canvas = Canvas(picture)
        canvas.drawColor(Color.GRAY)
        windows.forEachIndexed { index, window ->
            val dim = if (index == 0) 0f else checkNotNull(dialog?.window).attributes.dimAmount
            canvas.drawColor(Color.argb((255 * dim).toInt(), 0, 0, 0))
            window.drawAt(canvas)
        }
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertEquals("What is wrong on $name", emptyList<String>(), Flaws.on(windows.last()))
    }

    private fun View.drawAt(canvas: Canvas) {
        val place = IntArray(2).also { getLocationOnScreen(it) }
        val saved = canvas.save()
        canvas.translate(place[0].toFloat(), place[1].toFloat())
        draw(canvas)
        canvas.restoreToCount(saved)
    }
}

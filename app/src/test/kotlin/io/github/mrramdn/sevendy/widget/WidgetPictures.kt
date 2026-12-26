package io.github.mrramdn.sevendy.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.graphics.createBitmap
import androidx.core.view.children
import io.github.mrramdn.sevendy.SevendyApp
import java.io.File
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue

/**
 * For the end of a test that puts a widget on the home screen. The app draws those on other threads, and would still do
 * that while the next test begins with another phone.
 */
fun SevendyApp.stopWork() = runBlocking { scope.coroutineContext.job.cancelAndJoin() }

private val View.density: Float get() = resources.displayMetrics.density

/** As large as the home screen makes it, in dp. */
fun View.laidOut(width: Int, height: Int): View {
    val (wide, high) = listOf(width, height).map { (it * density).toInt() }
    measure(
        View.MeasureSpec.makeMeasureSpec(wide, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(high, View.MeasureSpec.EXACTLY),
    )
    layout(0, 0, wide, high)
    return this
}

/** Into app/build/pictures, on a wallpaper with [edge] dp of it around the widget. */
fun View.save(name: String, edge: Int = 16) {
    val around = (edge * density).toInt()
    val picture = createBitmap(width + 2 * around, height + 2 * around)
    val canvas = Canvas(picture)
    if (edge > 0) canvas.drawColor(0xFF7A8794.toInt())
    canvas.translate(around.toFloat(), around.toFloat())
    draw(canvas)
    File("build/pictures").mkdirs()
    File("build/pictures/$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

fun View.words(id: Int): String = findViewById<TextView>(id).text.toString().replace('\u00A0', ' ')

/** All texts that can be seen in it. */
fun View.texts(): List<TextView> = when {
    visibility != View.VISIBLE -> emptyList()
    this is TextView -> listOf(this)
    this is ViewGroup -> children.flatMap { it.texts() }.toList()
    else -> emptyList()
}

/** No line of text may be cut in half, and nothing may stick out of the widget. */
fun View.assertNothingIsCut(what: String) {
    for (text in texts()) {
        val room = text.height - text.compoundPaddingTop - text.compoundPaddingBottom
        assertTrue("$what: ${text.text} is cut off, ${text.layout.height} in $room", text.layout.height <= room)
        val top = generateSequence(text as View) { it.parent as? View }.takeWhile { it !== this }.sumOf { it.top }
        assertTrue("$what: ${text.text} sticks out", top >= 0 && top + text.height <= height)
    }
}

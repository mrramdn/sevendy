package io.github.mrramdn.sevendy.main

import android.view.View
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.waitUntil
import org.robolectric.Robolectric

/** Opens the app, and goes to [place] as soon as there is something to see. */
fun openAt(place: Place): MainActivity =
    Robolectric.buildActivity(MainActivity::class.java).setup().get().apply { tap(place) }

fun MainActivity.tap(place: Place) {
    waitUntil("the agenda is read") { findViewById<View>(R.id.places).isShown }
    findViewById<View>(place.button).performClick()
    waitUntil("$place is open") { findViewById<View>(place.button).isSelected }
}

/** The page of a place that is one list, once there are rows on it. */
fun MainActivity.list(): RecyclerView {
    var list: RecyclerView? = null
    waitUntil("there are rows") {
        val page = supportFragmentManager.findFragmentById(R.id.content)?.view
        list = page as? RecyclerView ?: page?.findViewById(R.id.note_rows)
        (list?.childCount ?: 0) > 0
    }
    return checkNotNull(list)
}

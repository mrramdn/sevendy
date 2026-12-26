package io.github.mrramdn.sevendy.details

import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.isOnline
import io.github.mrramdn.sevendy.data.Campus
import java.net.URLEncoder
import java.util.Locale

/** Where a map can go to. [address] is the one that every app with a map understands. */
data class Route(val name: String, val address: String)

/**
 * A class or an exam is held on the campus, and a map does not know "Ruang 305". For anything else its place is
 * searched for. Null when there is nothing to go to, or when nobody pointed out where the campus is.
 */
fun routeTo(event: Event, campus: Campus?): Route? = when {
    event.isOnline -> null
    event.kind == Kind.CLASS || event.kind == Kind.EXAM -> campus?.route()
    event.place.isBlank() -> null
    else -> Route(event.place, "geo:0,0?q=${event.place.forAddress()}")
}

private fun Campus.route(): Route {
    // Never "-5.0E-4", as a number that is close to the equator would become.
    val position = String.format(Locale.ROOT, "%.6f,%.6f", latitude, longitude)
    return Route(name, "geo:$position?q=$position(${name.forAddress()})")
}

/** URLEncoder writes a space as a plus, and that is only right in a form. */
private fun String.forAddress(): String = URLEncoder.encode(this, "UTF-8").replace("+", "%20")

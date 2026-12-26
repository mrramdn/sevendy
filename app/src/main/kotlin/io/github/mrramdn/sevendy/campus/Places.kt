package io.github.mrramdn.sevendy.campus

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.os.Build
import androidx.annotation.RequiresApi
import io.github.mrramdn.sevendy.ui.INDONESIAN
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val MOST_PLACES = 5
private const val PATIENCE_MS = 15_000L

/** A place on the map. [address] is what comes after the name, and can be empty. */
data class Place(val name: String, val address: String, val latitude: Double, val longitude: Double)

/**
 * Looks up addresses with the service that the phone has for it. That is no part of Sevendy, and on most phones one of
 * Google: what is looked up is sent there. So this only happens when the user asks for it.
 */
object Places {

    /** At most five. Throws an IOException when the service gives no answer. */
    suspend fun search(context: Context, words: String): List<Place> {
        val geocoder = Geocoder(context, INDONESIAN)
        val found = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            later { geocoder.getFromLocationName(words, MOST_PLACES, it) }
        } else {
            @Suppress("DEPRECATION") // The new one is only there since Android 13.
            now { geocoder.getFromLocationName(words, MOST_PLACES) }
        }
        return found.mapNotNull { it.toPlace() }.distinct()
    }

    /** What is at [point], or null when that has no name. Throws an IOException when the service gives no answer. */
    suspend fun at(context: Context, point: Location): Place? {
        val geocoder = Geocoder(context, INDONESIAN)
        val found = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            later { geocoder.getFromLocation(point.latitude, point.longitude, 1, it) }
        } else {
            @Suppress("DEPRECATION") // The new one is only there since Android 13.
            now { geocoder.getFromLocation(point.latitude, point.longitude, 1) }
        }
        // The address can be that of the building next door, and the point itself is what counts.
        return found.firstOrNull()?.toPlace()?.copy(latitude = point.latitude, longitude = point.longitude)
    }

    /** The thread waits for the answer, so it may not be the one that draws the screen. */
    private suspend fun now(ask: () -> List<Address>?): List<Address> =
        withContext(Dispatchers.IO) { ask().orEmpty() }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun later(ask: (Geocoder.GeocodeListener) -> Unit): List<Address> =
        withTimeoutOrNull(PATIENCE_MS) {
            suspendCancellableCoroutine { waiting -> ask(AnswerTo(waiting)) }
        } ?: throw IOException("no answer")
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AnswerTo(private val waiting: CancellableContinuation<List<Address>>) : Geocoder.GeocodeListener {
    override fun onGeocode(addresses: List<Address>) = waiting.resume(addresses)
    override fun onError(message: String?) = waiting.resumeWithException(IOException(message))
}

private fun Address.toPlace(): Place? =
    if (hasLatitude() && hasLongitude()) placeOf(featureName, getAddressLine(0), latitude, longitude) else null

/**
 * [feature] is the name of the building, but often only the number of the house or a code such as "QQXJ+2X". Then the
 * place is called after the beginning of its [line]. Null when there is nothing to call it.
 */
internal fun placeOf(feature: String?, line: String?, latitude: Double, longitude: Double): Place? {
    val parts = line.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
    val name = listOfNotNull(feature).plus(parts).firstOrNull { it.isName() } ?: return null
    return Place(name, parts.filter { it != name && '+' !in it }.joinToString(", "), latitude, longitude)
}

private fun String.isName(): Boolean = '+' !in this && count { it.isLetter() } >= 3

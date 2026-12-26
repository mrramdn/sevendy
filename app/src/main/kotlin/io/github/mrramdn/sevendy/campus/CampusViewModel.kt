package io.github.mrramdn.sevendy.campus

import android.app.Application
import android.location.Geocoder
import android.location.Location
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.data.Campus
import io.github.mrramdn.sevendy.remind.ReminderWork
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Less than for the distance, because here the point itself is saved. */
private val RECENT_FOR_CAMPUS = Duration.ofMinutes(10)

/** How far the search for the campus is. */
data class CampusSearch(
    val isLooking: Boolean = false,
    val found: List<Place> = emptyList(),
    val chosen: Place? = null,
    /** Why there is nothing to choose from, or null. */
    @StringRes val problem: Int? = null,
)

class CampusViewModel(app: Application) : AndroidViewModel(app) {

    private val sevendy = app as SevendyApp
    private val current = MutableStateFlow(CampusSearch())
    val search: StateFlow<CampusSearch> = current.asStateFlow()

    private var looking: Job? = null

    /** What the user searches for, by its name. */
    fun find(words: String) {
        if (words.isBlank()) return
        look {
            if (!Geocoder.isPresent()) return@look CampusSearch(problem = R.string.campus_no_search)
            try {
                val places = Places.search(sevendy, words.trim())
                // One place is the answer already. Of several the user has to pick the right one.
                CampusSearch(
                    found = places,
                    chosen = places.singleOrNull(),
                    problem = if (places.isEmpty()) R.string.campus_not_found else null,
                )
            } catch (e: IOException) {
                CampusSearch(problem = R.string.campus_offline)
            }
        }
    }

    /** Where the phone is now. The user has allowed that already. */
    fun findHere() = look {
        val here = Whereabouts.find(sevendy, RECENT_FOR_CAMPUS)
        if (here == null) {
            CampusSearch(problem = R.string.campus_no_location)
        } else {
            val place = nameOf(here)
            CampusSearch(found = listOf(place), chosen = place)
        }
    }

    /** Without a name it is still the right place. */
    private suspend fun nameOf(here: Location): Place {
        val named = try {
            if (Geocoder.isPresent()) Places.at(sevendy, here) else null
        } catch (e: IOException) {
            null
        }
        return named ?: Place(sevendy.getString(R.string.campus_unnamed), "", here.latitude, here.longitude)
    }

    /** Only the last search counts. */
    private fun look(search: suspend () -> CampusSearch) {
        looking?.cancel()
        current.value = CampusSearch(isLooking = true)
        looking = viewModelScope.launch { current.value = search() }
    }

    fun locationRefused() {
        looking?.cancel()
        current.value = CampusSearch(problem = R.string.campus_refused)
    }

    /** After a trip to the settings of the phone the search goes on by itself. */
    fun goOnIfAllowed() {
        if (current.value.problem == R.string.campus_refused && Whereabouts.isAllowed(sevendy)) findHere()
    }

    fun choose(place: Place) {
        current.value = current.value.copy(chosen = place)
    }

    fun useChosen() {
        val place = current.value.chosen ?: return
        sevendy.changeCampus(Campus(place.name, place.latitude, place.longitude))
    }

    fun switchOff() = sevendy.changeCampus(null)
}

/** With null the app no longer looks where the phone is, and nothing of the place is left. */
fun SevendyApp.changeCampus(campus: Campus?) {
    choices.campus = campus
    // The next alarm is another one now. It has to be set, also when the screen is closed at once.
    scope.launch { ReminderWork.refresh(this@changeCampus) }
}

package io.github.mrramdn.sevendy.data

import android.content.Context
import android.content.SharedPreferences
import io.github.mrramdn.sevendy.core.ReminderRules
import io.github.mrramdn.sevendy.core.Timetable

private const val REMINDS_OF_CLASSES = "reminds_of_classes"
private const val WANTS_NO_REMINDERS = "wants_no_reminders"
private const val KNOWS_COURSES = "knows_courses"
private const val KNOWS_SQUARES = "knows_squares"
private const val KNOWS_WIDGETS = "knows_widgets"
private const val CAMPUS_NAME = "campus_name"
private const val CAMPUS_LATITUDE = "campus_latitude"
private const val CAMPUS_LONGITUDE = "campus_longitude"

/** Where the campus is, as the user pointed it out. */
data class Campus(val name: String, val latitude: Double, val longitude: Double)

/** What the user chose in the settings. */
class Choices(context: Context) {

    private val preferences: SharedPreferences = context.getSharedPreferences("choices", Context.MODE_PRIVATE)

    var remindsOfClasses: Boolean
        get() = preferences.getBoolean(REMINDS_OF_CLASSES, true)
        set(value) = preferences.edit().putBoolean(REMINDS_OF_CLASSES, value).apply()

    /** The user said "Biarkan mati" where the agenda says that there are no reminders, so it is not said again. */
    var wantsNoReminders: Boolean
        get() = preferences.getBoolean(WANTS_NO_REMINDERS, false)
        set(value) = preferences.edit().putBoolean(WANTS_NO_REMINDERS, value).apply()

    /** True once a course was opened. From then on "Beranda" no longer explains how classes are counted. */
    var knowsCourses: Boolean
        get() = preferences.getBoolean(KNOWS_COURSES, false)
        set(value) = preferences.edit().putBoolean(KNOWS_COURSES, value).apply()

    /** True once a class was marked on the page of its course, and then that page no longer says how. */
    var knowsSquares: Boolean
        get() = preferences.getBoolean(KNOWS_SQUARES, false)
        set(value) = preferences.edit().putBoolean(KNOWS_SQUARES, value).apply()

    /** True once the page "Widget" was opened. From then on "Beranda" no longer offers it. */
    var knowsWidgets: Boolean
        get() = preferences.getBoolean(KNOWS_WIDGETS, false)
        set(value) = preferences.edit().putBoolean(KNOWS_WIDGETS, value).apply()

    /** Null as long as the user does not want the app to look where the phone is. */
    var campus: Campus?
        get() {
            val name = preferences.getString(CAMPUS_NAME, null) ?: return null
            return Campus(name, preferences.degrees(CAMPUS_LATITUDE), preferences.degrees(CAMPUS_LONGITUDE))
        }
        set(value) = preferences.edit()
            .putString(CAMPUS_NAME, value?.name)
            .putString(CAMPUS_LATITUDE, value?.latitude?.toString())
            .putString(CAMPUS_LONGITUDE, value?.longitude?.toString())
            .apply()

    fun rules(timetable: Timetable) =
        ReminderRules(timetable, remindsOfClasses, looksAtDistance = campus != null)

    fun forget() {
        preferences.edit().clear().apply()
    }
}

/** As text, because preferences only know a Float, and that is too coarse for a place on the map. */
private fun SharedPreferences.degrees(key: String): Double = getString(key, null)?.toDoubleOrNull() ?: 0.0

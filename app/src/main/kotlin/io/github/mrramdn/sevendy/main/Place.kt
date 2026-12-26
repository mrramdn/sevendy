package io.github.mrramdn.sevendy.main

import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import io.github.mrramdn.sevendy.R

/** The places of the app, in the order in which they stand at the bottom of the screen. */
enum class Place(
    @IdRes val button: Int,
    @StringRes val title: Int,
    /** Null for the agenda, that can be shown in three ways. See [Range]. */
    val content: Class<out Fragment>?,
) {
    HOME(R.id.place_home, R.string.place_home, HomeFragment::class.java),
    AGENDA(R.id.place_agenda, R.string.place_agenda, null),
    TASKS(R.id.place_tasks, R.string.place_tasks, TasksFragment::class.java),
    NOTES(R.id.place_notes, R.string.place_notes, NotesFragment::class.java),
}

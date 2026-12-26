package io.github.mrramdn.sevendy.campus

import android.os.Build

/** What the sheet about the campus has to ask next. */
enum class CampusStep {
    /** Where the campus is. */
    FIND,

    /** The approximate location, for whoever found the campus by its name. */
    ALLOW_LOCATION,

    /** Android 10 has "all the time" in the question itself. */
    ALLOW_ALWAYS_IN_QUESTION,

    /** From Android 11 on the question opens a page of the settings. */
    ALLOW_ALWAYS_IN_SETTINGS,
    DONE,
}

/** [android] is the version of Android as a number. */
fun nextStep(hasCampus: Boolean, isAllowed: Boolean, isAllowedInBackground: Boolean, android: Int): CampusStep = when {
    !hasCampus -> CampusStep.FIND
    // Android 8 and 9 make no difference between the two.
    isAllowedInBackground -> CampusStep.DONE
    !isAllowed -> CampusStep.ALLOW_LOCATION
    android <= Build.VERSION_CODES.Q -> CampusStep.ALLOW_ALWAYS_IN_QUESTION
    else -> CampusStep.ALLOW_ALWAYS_IN_SETTINGS
}

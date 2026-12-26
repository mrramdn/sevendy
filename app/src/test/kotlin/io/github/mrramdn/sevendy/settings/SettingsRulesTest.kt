package io.github.mrramdn.sevendy.settings

import io.github.mrramdn.sevendy.data.Campus
import io.github.mrramdn.sevendy.ui.PermissionAnswer
import io.github.mrramdn.sevendy.ui.answerOf
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsRulesTest {

    @Test
    fun `only a question that was shown can be refused`() {
        assertEquals(PermissionAnswer.ALLOWED, answerOf(isAllowed = true, couldExplain = false, canExplain = false))
        val firstTime = answerOf(isAllowed = false, couldExplain = false, canExplain = true)
        val lastTime = answerOf(isAllowed = false, couldExplain = true, canExplain = false)
        assertEquals(listOf(PermissionAnswer.REFUSED, PermissionAnswer.REFUSED), listOf(firstTime, lastTime))
        assertEquals(PermissionAnswer.NOT_ASKED, answerOf(false, couldExplain = false, canExplain = false))
    }

    @Test
    fun `what the row about the distance says`() {
        val campus = Campus("Binus Anggrek", -6.2, 106.8)
        fun check(campus: Campus?, classes: Boolean = true, isAllowed: Boolean = true, isLocationOn: Boolean = true) =
            distanceCheckOf(campus, classes, isAllowed, isLocationOn)
        assertEquals(DistanceCheck.OFF, check(null, isLocationOn = false))
        assertEquals(DistanceCheck.ON, check(campus))
        assertEquals(DistanceCheck.LOCATION_OFF, check(campus, isLocationOn = false))
        assertEquals(DistanceCheck.NEEDS_PERMISSION, check(campus, isAllowed = false, isLocationOn = false))
        assertEquals(DistanceCheck.NEEDS_CLASSES, check(campus, classes = false, isAllowed = false))
    }
}

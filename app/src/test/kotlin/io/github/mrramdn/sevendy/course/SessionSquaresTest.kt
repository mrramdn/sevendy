package io.github.mrramdn.sevendy.course

import io.github.mrramdn.sevendy.core.Attendance
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Presence
import io.github.mrramdn.sevendy.core.Session
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionSquaresTest {

    private val monday = LocalDate.of(2027, 1, 4)

    private fun squaresInRow(vararg classes: Int): Int = classes.map { count ->
        val sessions = List(count) { Session(Event(title = "Basis Data", date = monday), Presence.AHEAD) }
        Attendance(1, "Basis Data", 0, sessions)
    }.squaresInRow()

    @Test
    fun `a usual term stands in one row, and rows are equally long`() {
        assertEquals(13, squaresInRow(13))
        assertEquals(16, squaresInRow(13, 16, 14))
        // Two and three times a week.
        assertEquals(13, squaresInRow(26))
        assertEquals(16, squaresInRow(32, 14))
        assertEquals(16, squaresInRow(48))
        // A course can have none left, when all of its days are in a break.
        assertEquals(1, squaresInRow(0))
    }
}

package io.github.mrramdn.sevendy.course

import android.view.ContextThemeWrapper
import android.view.View.MeasureSpec
import androidx.core.view.children
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Presence
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class SessionGridTest {

    private val monday = LocalDate.of(2027, 1, 4)

    private fun squares(presence: Presence) = List(14) { week ->
        val event = Event(title = "Basis Data", kind = Kind.CLASS, date = monday.plusWeeks(week.toLong()))
        SessionSquare(event, presence, today = monday, canBeMissed = true)
    }

    private fun grid(presence: Presence): SessionGrid {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Sevendy)
        return SessionGrid(context).apply { show(SessionsRow(squares(presence), color = 0)) {} }
    }

    /** How many stand in the first row on a phone that is so many dp wide. */
    private fun SessionGrid.inRow(wide: Int): Int {
        measure(MeasureSpec.makeMeasureSpec(wide * 2, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
        layout(0, 0, measuredWidth, measuredHeight)
        return children.count { it.top == 0 }
    }

    @Test
    fun `the dates stay where they are when one of them is marked`() {
        for (scale in listOf(1f, 1.15f, 1.3f, 1.5f, 2f)) {
            RuntimeEnvironment.setFontScale(scale)
            val before = grid(Presence.ATTENDED)
            val after = grid(Presence.MISSED)
            for (wide in 280..600 step 2) assertEquals("$scale, $wide dp", before.inRow(wide), after.inRow(wide))
        }
    }
}

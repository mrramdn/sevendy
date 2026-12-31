package io.github.mrramdn.sevendy.details

import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.data.Campus
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteTest {

    private val campus = Campus("Binus Anggrek", latitude = -6.2018, longitude = 106.7816)

    private fun event(kind: Kind, place: String, link: String = "") =
        Event(title = "A", kind = kind, date = LocalDate.of(2027, 1, 4), place = place, link = link)

    @Test
    fun `a class and an exam are on the campus`() {
        val route = Route("Binus Anggrek", "geo:-6.201800,106.781600?q=-6.201800,106.781600(Binus%20Anggrek)")

        assertEquals(route, routeTo(event(Kind.CLASS, "Ruang 305"), campus))
        assertEquals(route, routeTo(event(Kind.EXAM, ""), campus))
        assertNull(routeTo(event(Kind.CLASS, "Ruang 305"), campus = null))
    }

    @Test
    fun `anything else is searched for by its place`() {
        assertEquals(
            Route("Kopi & Buku", "geo:0,0?q=Kopi%20%26%20Buku"), routeTo(event(Kind.MEETING, "Kopi & Buku"), campus),
        )
        assertNull(routeTo(event(Kind.MEETING, ""), campus))
    }

    @Test
    fun `nobody goes to a place online`() {
        val places = listOf(
            "Zoom", "online", "Google Meet", "meet.google.com/abc", "via Zoom Meeting", "Grup WA", "E-Learning",
        )
        for (place in places) {
            assertNull(place, routeTo(event(Kind.OTHER, place), campus))
            assertNull(place, routeTo(event(Kind.CLASS, place), campus))
        }
        assertNull(routeTo(event(Kind.CLASS, "Ruang 305", link = "https://zoom.us/j/1"), campus))
        assertEquals("Ruang Meeting 2", routeTo(event(Kind.OTHER, "Ruang Meeting 2"), campus)?.name)
        assertEquals("Learning Center", routeTo(event(Kind.OTHER, "Learning Center"), campus)?.name)
    }

    @Test
    fun `a position close to the equator is written in full`() {
        val address = checkNotNull(routeTo(event(Kind.CLASS, ""), Campus("Tugu", 0.0004, 109.3))).address

        assertEquals("geo:0.000400,109.300000?q=0.000400,109.300000(Tugu)", address)
    }
}

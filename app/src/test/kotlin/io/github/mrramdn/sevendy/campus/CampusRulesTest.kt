package io.github.mrramdn.sevendy.campus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CampusRulesTest {

    @Test
    fun `first the campus, whatever is allowed already`() {
        assertEquals(CampusStep.FIND, nextStep(false, isAllowed = true, isAllowedInBackground = true, android = 35))
    }

    @Test
    fun `whoever searched by name still has to allow the location`() {
        for (android in listOf(26, 28, 29, 30, 35)) {
            assertEquals(CampusStep.ALLOW_LOCATION, nextStep(true, false, false, android))
        }
    }

    @Test
    fun `each version of Android has its own way to allow it all the time`() {
        assertEquals(CampusStep.DONE, nextStep(true, true, true, android = 28))
        assertEquals(CampusStep.ALLOW_ALWAYS_IN_QUESTION, nextStep(true, true, false, android = 29))
        assertEquals(CampusStep.ALLOW_ALWAYS_IN_SETTINGS, nextStep(true, true, false, android = 30))
        assertEquals(CampusStep.ALLOW_ALWAYS_IN_SETTINGS, nextStep(true, true, false, android = 35))
        assertEquals(CampusStep.DONE, nextStep(true, true, true, android = 35))
    }

    @Test
    fun `a building keeps its own name`() {
        val place = placeOf("Binus Anggrek", "Binus Anggrek, Jl. Kebon Jeruk Raya No.27, Jakarta Barat", -6.2, 106.8)
        assertEquals(Place("Binus Anggrek", "Jl. Kebon Jeruk Raya No.27, Jakarta Barat", -6.2, 106.8), place)
    }

    @Test
    fun `the number of a house or a code is no name`() {
        val address = "Jl. Kebon Jeruk Raya No.27, Kebon Jeruk"
        val street = Place("Jl. Kebon Jeruk Raya No.27", "Kebon Jeruk", 1.0, 2.0)
        assertEquals(street, placeOf("27", address, 1.0, 2.0))
        assertEquals(street, placeOf("QQXJ+2X", "QQXJ+2X, $address", 1.0, 2.0))
        assertNull(placeOf("27", null, 1.0, 2.0))
    }
}

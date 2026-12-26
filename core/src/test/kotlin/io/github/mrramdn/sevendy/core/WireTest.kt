package io.github.mrramdn.sevendy.core

import org.junit.Assert.assertEquals
import org.junit.Test

class WireTest {

    private fun read(json: String): ReadReply = sevendyJson.decodeFromString(ReadReply.serializer(), json)

    @Test
    fun `every name of the server arrives in its own field`() {
        val reply = read(
            """
            {"source_text": "teks", "items": [{
              "action": "change", "kind": "deadline", "title": "Laporan Jarkom", "course": "Jarkom",
              "date": {"weekday": "friday", "day": 9, "month": 1, "year": 2027, "relative": "in_days", "in_days": 3},
              "start_time": "10:00", "end_time": "11:40", "time_words": "ba'da Isya",
              "old_date": {"weekday": "monday", "day": 4, "month": 2, "year": 2028,
                "relative": "next_week", "in_days": 5},
              "old_start_time": "08:00", "shift_days": 7, "shift_minutes": -30, "weekly": true,
              "place": "Lab 3B", "link": "s.id/a", "bring": ["laptop", "KTM"], "note": "Pakai kemeja.",
              "quotes": {"title": "a", "date": "b", "time": "c", "place": "d", "bring": "e", "old": "f"},
              "unsure": ["title", "date", "time", "place", "bring"]
            }]}
            """,
        )
        val item = FoundItem(
            action = Action.CHANGE,
            kind = Kind.DEADLINE,
            title = "Laporan Jarkom",
            course = "Jarkom",
            date = SaidDate(SaidWeekday.FRIDAY, 9, 1, 2027, Relative.IN_DAYS, 3),
            startTime = "10:00",
            endTime = "11:40",
            timeWords = "ba'da Isya",
            oldDate = SaidDate(SaidWeekday.MONDAY, 4, 2, 2028, Relative.NEXT_WEEK, 5),
            oldStartTime = "08:00",
            shiftDays = 7,
            shiftMinutes = -30,
            weekly = true,
            place = "Lab 3B",
            link = "s.id/a",
            bring = listOf("laptop", "KTM"),
            note = "Pakai kemeja.",
            quotes = Quotes("a", "b", "c", "d", "e", "f"),
            unsure = Field.entries,
        )
        assertEquals(ReadReply(listOf(item), "teks"), reply)
    }

    @Test
    fun `every word of the server is known`() {
        fun item(words: String): FoundItem = read("""{"items": [{$words}]}""").items.single()

        val relatives = "none today tomorrow day_after_tomorrow in_days this next this_week next_week " +
            "this_month next_month"
        val weekdays = "none monday tuesday wednesday thursday friday saturday sunday"
        assertEquals(
            Relative.entries,
            relatives.split(" ").map { item(""""date": {"relative": "$it"}""").date.relative },
        )
        assertEquals(
            SaidWeekday.entries,
            weekdays.split(" ").map { item(""""date": {"weekday": "$it"}""").date.weekday },
        )
        assertEquals(
            Kind.entries,
            "class exam deadline meeting other".split(" ").map { item(""""kind": "$it"""").kind },
        )
        assertEquals(
            Action.entries,
            "new change cancel".split(" ").map { item(""""action": "$it"""").action },
        )
    }

    @Test
    fun `what the phone does not know is empty instead of an error`() {
        val item = """{"action": "postpone", "kind": "lomba", "date": null, "bring": null, "quotes": null, "new": 1}"""
        assertEquals(ReadReply(listOf(FoundItem())), read("""{"items": [$item], "source_text": null}"""))
        assertEquals(ReadReply(), read("""{"items": null}"""))
    }
}

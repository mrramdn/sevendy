package io.github.mrramdn.sevendy

import io.github.mrramdn.sevendy.core.Break
import io.github.mrramdn.sevendy.core.Changed
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.Priority
import io.github.mrramdn.sevendy.core.Quotes
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.data.Written
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.runBlocking

/** The same week in every picture of the app: Monday 4 January 2027, half past ten in the morning. */
object Sample {

    val now: LocalDateTime = LocalDateTime.of(2027, 1, 4, 10, 32)

    private val classes = listOf(
        weekly("Statistika", DayOfWeek.MONDAY, "09:20", "11:00", "Ruang 305"),
        weekly("Basis Data", DayOfWeek.MONDAY, "13:20", "15:00", "Ruang 401"),
        weekly("Jaringan Komputer", DayOfWeek.TUESDAY, "07:20", "09:00", "Ruang 512"),
        weekly("Mobile Programming", DayOfWeek.WEDNESDAY, "09:20", "11:00", "Ruang 305"),
        weekly("PBO", DayOfWeek.WEDNESDAY, "13:20", "15:00", "Ruang 420"),
        weekly("IMK", DayOfWeek.THURSDAY, "13:20", "15:00", "Ruang 620"),
        weekly("Pemweb", DayOfWeek.FRIDAY, "07:20", "09:00", "Ruang 511"),
    )

    private val exam = event(
        "Ujian praktikum Jarkom", Kind.EXAM, 8, "10:00", "12:00", "Lab 3B", listOf("laptop", "KTM"), course = "Jarkom",
    ).copy(
        message = "Guys, ujian praktikum Jarkom hari Jumat jam 10 sampai 12 di Lab 3B, bawa laptop dan KTM ya",
        quotes = Quotes(
            title = "ujian praktikum Jarkom", date = "hari Jumat", time = "jam 10 sampai 12", place = "Lab 3B",
            bring = "bawa laptop dan KTM",
        ),
    )

    private val events = listOf(
        event("Kelas pengganti Basis Data", Kind.CLASS, 5, "13:00", "14:40", "Ruang 401", listOf("laptop"), "basdat"),
        event("Laporan praktikum", Kind.DEADLINE, 6, "23:59", course = "Jaringan Komputer"),
        event("Tugas 3 Statistika", Kind.DEADLINE, 7, "23:59", course = "Statistika"),
        exam,
        event("Kuis Mobile Programming", Kind.EXAM, 11, "17:20", "19:00", "Ruang 305", course = "Mobile Programming")
            .copy(movedFrom = LocalDate.of(2027, 1, 8)),
        event("Rapat himpunan", Kind.MEETING, 13, "19:00", place = "Zoom"),
        event("Kerja kelompok IMK", Kind.OTHER, 16, "09:30", place = "Perpustakaan"),
        event("UAS Statistika", Kind.EXAM, 32, "08:00", "09:40", "Ruang 305", course = "Statistika"),
    )

    /** Puts everything into the agenda of [app], and lets the app think that it is [now]. */
    fun fill(app: SevendyApp) {
        app.now = { now }
        for (form in classes) {
            save(app) { app.store.agenda().adding(form, now.toLocalDate()) }
        }
        save(app) { Changes(added = events) }
    }

    /** The same timetable in the sixth week: Monday 8 February 2027, half past ten in the morning. */
    val midterm: LocalDateTime = LocalDateTime.of(2027, 2, 8, 10, 32)

    /** With classes that were missed, tasks that were handed in, and notes. The app thinks that it is [midterm]. */
    fun fillMidterm(app: SevendyApp) {
        app.now = { now }
        for (form in classes) {
            save(app) { app.store.agenda().adding(form, now.toLocalDate()) }
        }
        val exams = Break(LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 13))
        save(app) { app.store.agenda().withBreaks(listOf(exams)) }
        for ((course, day) in listOf("Basis Data" to 11, "Basis Data" to 32, "Pemweb" to 29)) {
            change(app, course, day) { copy(state = State.MISSED) }
        }
        for (day in listOf(21, 42)) {
            change(app, "IMK", day) { copy(state = State.CANCELLED) }
        }
        change(app, "Basis Data", 46) {
            copy(date = date.minusDays(2), start = LocalTime.of(13, 0), end = LocalTime.of(14, 40))
        }
        save(app) { Changes(added = midtermEvents) }
        for (note in midtermNotes) {
            runBlocking { app.store.save(note) }
        }
        app.now = { midterm }
    }

    /** What happened to the class of [course] on [day], which is counted as in [event]. */
    private fun change(app: SevendyApp, course: String, day: Int, change: Event.() -> Event) = save(app) {
        val date = LocalDate.of(2026, 12, 31).plusDays(day.toLong())
        val session = app.store.agenda().events.single { it.title == course && it.date == date }
        Changes(changed = listOf(Changed(session, session.change())))
    }

    private val midtermEvents = listOf(
        event("Tugas 2 Statistika", Kind.DEADLINE, 28, "23:59", course = "Statistika").copy(state = State.DONE),
        event("Resume bab 2", Kind.DEADLINE, 32, "23:59", course = "IMK").copy(state = State.DONE),
        event("Laporan praktikum", Kind.DEADLINE, 41, "23:59", course = "Jaringan Komputer")
            .copy(priority = Priority.HIGH),
        event("Tugas 3 Statistika", Kind.DEADLINE, 42, "23:59", course = "Statistika"),
        event("Kuis Mobile Programming", Kind.EXAM, 43, "17:20", "18:20", "Ruang 305", course = "Mobile Programming"),
        event("Rapat himpunan", Kind.MEETING, 43, "19:00", place = "Zoom"),
        event("Makalah PBO", Kind.DEADLINE, 53, "17:00", course = "PBO").copy(priority = Priority.LOW),
        event("UTS Basis Data", Kind.EXAM, 60, "08:00", "09:40", "Aula", course = "Basis Data"),
    )

    private val midtermNotes = listOf(
        Note(
            text = "Aturan kelas\nTelat lebih dari 15 menit tidak boleh masuk. Kode kelas LMS: BD-2027.",
            course = "Basis Data", date = LocalDate.of(2027, 1, 4),
        ),
        Note(text = "Beli kertas A4 dan map biru", date = LocalDate.of(2027, 1, 30)),
        Note(
            text = "Bab 4: uji hipotesis\nH0 ditolak kalau p < 0,05.\nKuis minggu depan, bab 3 dan 4, boleh bawa " +
                "kalkulator.",
            course = "Statistika", date = LocalDate.of(2027, 2, 1),
        ),
        Note(
            text = "Proyek akhir\nKelompok 6 orang, demo minggu 13.",
            course = "Mobile Programming", date = LocalDate.of(2027, 2, 3),
        ),
    )

    fun save(app: SevendyApp, changes: suspend () -> Changes): Written =
        runBlocking { checkNotNull(app.store.apply(changes())) }

    private fun weekly(name: String, day: DayOfWeek, start: String, end: String, place: String) = EventForm(
        kind = Kind.CLASS, title = name, start = LocalTime.parse(start), end = LocalTime.parse(end), place = place,
        isWeekly = true, weekdays = setOf(day),
    )

    /** [day] is counted from the last day of December. */
    private fun event(
        title: String, kind: Kind, day: Long, start: String, end: String? = null, place: String = "",
        bring: List<String> = emptyList(), course: String = "",
    ) = Event(
        title = title, kind = kind, date = LocalDate.of(2026, 12, 31).plusDays(day), start = LocalTime.parse(start),
        end = end?.let { LocalTime.parse(it) }, place = place, bring = bring, course = course,
    )
}

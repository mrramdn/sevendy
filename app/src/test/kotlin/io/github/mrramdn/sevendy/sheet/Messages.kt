package io.github.mrramdn.sevendy.sheet

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import io.github.mrramdn.sevendy.core.Action
import io.github.mrramdn.sevendy.core.Field
import io.github.mrramdn.sevendy.core.FoundItem
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Quotes
import io.github.mrramdn.sevendy.core.Relative
import io.github.mrramdn.sevendy.core.SaidDate
import io.github.mrramdn.sevendy.core.SaidWeekday
import java.io.ByteArrayOutputStream

/** Messages of a class group, with what Claude finds in them. */
object Messages {

    private val DAYS = mapOf(
        SaidWeekday.MONDAY to "Senin", SaidWeekday.TUESDAY to "Selasa", SaidWeekday.WEDNESDAY to "Rabu",
        SaidWeekday.THURSDAY to "Kamis", SaidWeekday.FRIDAY to "Jumat",
    )

    /** A class for tomorrow and a report for Wednesday. */
    const val TWO = "Selamat pagi. Kelas Basis Data besok diganti jam 13.00 di Ruang 401, bawa laptop. " +
        "Laporan praktikum Jarkom dikumpulkan Rabu 23.59."

    val replacement = FoundItem(
        kind = Kind.CLASS, title = "Kelas pengganti Basis Data", course = "Basis Data",
        date = SaidDate(relative = Relative.TOMORROW), startTime = "13:00", endTime = "14:40", place = "Ruang 401",
        bring = listOf("laptop"),
        quotes = Quotes(
            title = "Kelas Basis Data", date = "besok", time = "jam 13.00", place = "Ruang 401", bring = "bawa laptop",
        ),
    )
    val report = FoundItem(
        kind = Kind.DEADLINE, title = "Laporan praktikum Jarkom", course = "Jarkom",
        date = SaidDate(weekday = SaidWeekday.WEDNESDAY), startTime = "23:59",
        quotes = Quotes(title = "Laporan praktikum Jarkom", date = "Rabu", time = "23.59"),
    )

    /** The 9th of January is no Friday. */
    const val WHICH_DAY =
        "Ujian praktikum Jarkom hari Jumat tanggal 9 Januari jam 10 sampai 12 di Lab 3B, bawa laptop dan KTM ya"

    val exam = FoundItem(
        kind = Kind.EXAM, title = "Ujian praktikum Jarkom", course = "Jarkom",
        date = SaidDate(weekday = SaidWeekday.FRIDAY, day = 9, month = 1), startTime = "10:00", endTime = "12:00",
        place = "Lab 3B", bring = listOf("laptop", "KTM"),
        quotes = Quotes(
            title = "Ujian praktikum Jarkom", date = "hari Jumat tanggal 9 Januari", time = "jam 10 sampai 12",
            place = "Lab 3B", bring = "bawa laptop dan KTM",
        ),
    )

    const val MOVES = "info: kelas Pemweb hari Jumat ini pindah ke Kamis jam 15.20, ruangan tetap"

    val moved = FoundItem(
        action = Action.CHANGE, kind = Kind.CLASS, title = "Kelas Pemweb", course = "Pemweb",
        date = SaidDate(weekday = SaidWeekday.THURSDAY, relative = Relative.THIS), startTime = "15:20",
        oldDate = SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.THIS),
        quotes = Quotes(title = "kelas Pemweb", date = "Kamis", time = "jam 15.20", old = "hari Jumat"),
    )

    const val EXCEPT_NEXT_WEEK = "Mulai sekarang kelas Pemweb jam 10, tapi minggu depan masih jam 07.20"

    val fromNowOn = moved.copy(
        date = SaidDate(), oldDate = SaidDate(), startTime = "10:00", weekly = true,
        quotes = Quotes(title = "kelas Pemweb", time = "jam 10"),
    )
    val stillNextWeek = fromNowOn.copy(
        oldDate = SaidDate(relative = Relative.NEXT_WEEK), startTime = "07:20", weekly = false,
        quotes = Quotes(title = "kelas Pemweb", time = "jam 07.20", old = "minggu depan"),
    )

    const val CANCELLED = "Guys kelas IMK Kamis ini kosong ya, dosennya ke luar kota"

    val cancelled = FoundItem(
        action = Action.CANCEL, kind = Kind.CLASS, title = "Kelas IMK", course = "IMK",
        oldDate = SaidDate(weekday = SaidWeekday.THURSDAY, relative = Relative.THIS),
        quotes = Quotes(title = "kelas IMK", old = "Kamis ini"),
    )

    const val CANCELLED_FOR_GOOD = "Kelas IMK hari Kamis ditiadakan mulai minggu ini sampai akhir semester"

    val cancelledForGood = cancelled.copy(
        oldDate = SaidDate(weekday = SaidWeekday.THURSDAY), weekly = true,
        quotes = Quotes(title = "Kelas IMK", old = "hari Kamis"),
    )

    const val EVERY_WEEK = "Kelas Kalkulus tiap Selasa jam 10.00-11.40 di Ruang 420"

    val everyWeek = FoundItem(
        kind = Kind.CLASS, title = "Kalkulus", course = "Kalkulus", date = SaidDate(weekday = SaidWeekday.TUESDAY),
        startTime = "10:00", endTime = "11:40", place = "Ruang 420", weekly = true,
        quotes = Quotes(title = "Kalkulus", date = "Selasa", time = "jam 10.00-11.40", place = "Ruang 420"),
    )

    /** In the sample there is Mobile Programming at that hour. */
    const val WITH_CLASH = "Mulai minggu depan kelas Basis Data jadi Rabu jam 09.20"

    val withClash = FoundItem(
        action = Action.CHANGE, kind = Kind.CLASS, title = "Kelas Basis Data", course = "Basis Data",
        date = SaidDate(weekday = SaidWeekday.WEDNESDAY, relative = Relative.NEXT_WEEK), startTime = "09:20",
        weekly = true, quotes = Quotes(title = "kelas Basis Data", date = "minggu depan", time = "jam 09.20"),
    )

    /** The 13th of January is a Wednesday, so the first one is a day later. */
    const val LATER_CLASS = "Kelas tambahan Kalkulus tiap Kamis mulai 13 Januari jam 15.20 di 420, bawa kalkulator"

    val laterClass = FoundItem(
        kind = Kind.CLASS, title = "Kelas tambahan Kalkulus", course = "Kalkulus",
        date = SaidDate(weekday = SaidWeekday.THURSDAY, day = 13, month = 1), startTime = "15:20", place = "Ruang 420",
        bring = listOf("kalkulator"), weekly = true,
        quotes = Quotes(
            title = "Kelas tambahan Kalkulus", date = "tiap Kamis mulai 13 Januari", time = "jam 15.20", place = "420",
            bring = "bawa kalkulator",
        ),
    )

    /** Nobody knows when "ba'da Isya" is, so an hour later is no hour either. */
    const val LATER = "Rapat angkatan besok diundur 1 jam"

    val later = FoundItem(
        action = Action.CHANGE, kind = Kind.MEETING, title = "Rapat angkatan", shiftMinutes = 60,
        oldDate = SaidDate(relative = Relative.TOMORROW),
        quotes = Quotes(title = "Rapat angkatan", time = "diundur 1 jam", old = "besok"),
    )

    /** In the morning or in the evening. */
    const val SEVEN = "Rapat himpunan besok jam 7 di Zoom"

    val seven = FoundItem(
        kind = Kind.MEETING, title = "Rapat himpunan", date = SaidDate(relative = Relative.TOMORROW),
        startTime = "07:00", place = "Zoom", unsure = listOf(Field.TIME),
        quotes = Quotes(title = "Rapat himpunan", date = "besok", time = "jam 7", place = "Zoom"),
    )

    /** The timetable of a term, as it stands on a picture. */
    val timetable: List<FoundItem> = listOf(
        weekly("Statistika", SaidWeekday.MONDAY, "09:20", "11:00", "Ruang 305"),
        weekly("Basis Data", SaidWeekday.MONDAY, "13:20", "15:00", "Ruang 401"),
        weekly("Jaringan Komputer", SaidWeekday.TUESDAY, "07:20", "09:00", "Ruang 512"),
        weekly("Mobile Programming", SaidWeekday.WEDNESDAY, "09:20", "11:00", "Ruang 305"),
        weekly("PBO", SaidWeekday.WEDNESDAY, "13:20", "15:00", "Ruang 420"),
        weekly("IMK", SaidWeekday.THURSDAY, "13:20", "15:00", "Ruang 620"),
        weekly("Pemweb", SaidWeekday.FRIDAY, "07:20", "09:00", "Ruang 511"),
    )

    /** The one of the next term. The first class is at an hour and in a room that another class has now. */
    val nextTimetable: List<FoundItem> = listOf(
        weekly("Kalkulus Lanjut", SaidWeekday.MONDAY, "09:20", "11:00", "Ruang 305"),
        weekly("Kecerdasan Buatan", SaidWeekday.TUESDAY, "09:20", "11:00", "Ruang 401"),
        weekly("Rekayasa Perangkat Lunak", SaidWeekday.THURSDAY, "07:20", "09:00", "Ruang 512"),
        weekly("Statistika Terapan", SaidWeekday.FRIDAY, "13:20", "15:00", "Ruang 620"),
    )

    val timetableText: String = timetable.asText()
    val nextTimetableText: String = nextTimetable.asText()

    private fun List<FoundItem>.asText(): String =
        joinToString("\n") { "${it.quotes.date} ${it.quotes.time} ${it.title}, ${it.place}" }

    private fun weekly(name: String, day: SaidWeekday, start: String, end: String, place: String) = FoundItem(
        kind = Kind.CLASS, title = name, course = name, date = SaidDate(weekday = day), startTime = start,
        endTime = end, place = place, weekly = true,
        quotes = Quotes(title = name, date = DAYS.getValue(day), time = "$start-$end", place = place),
    )

    /** A screenshot of a whole chat. */
    fun longPicture(): ByteArray = createBitmap(300, 3000).asPng()

    /** A photo of a paper on the wall. */
    fun photo(text: String = timetableText): ByteArray {
        val picture = createBitmap(900, 1200)
        val canvas = Canvas(picture)
        canvas.drawColor(Color.rgb(250, 246, 236))
        val pen = Paint(Paint.ANTI_ALIAS_FLAG)
        pen.textSize = 36f
        text.lines().forEachIndexed { index, line -> canvas.drawText(line, 60f, 160f + index * 140f, pen) }
        return picture.asPng()
    }

    private fun Bitmap.asPng(): ByteArray =
        ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}

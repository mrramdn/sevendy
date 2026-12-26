package io.github.mrramdn.sevendy.core

import java.time.LocalDate

/** Words that a question can begin with, see [SheetWording.question]. */
private val TYPES = TYPE_WORDS + "quiz"
private val ABBREVIATIONS = setOf("uts", "uas")

/** What a row does to the agenda. A question counts as what it will become. */
private enum class Effect { ADD, MOVE, ADJUST, CANCEL, COMPLETE, ADD_CLASS, ADD_WEEKLY, CHANGE_CLASS }

/** The words on the sheet that depend on what is in it. */
object SheetWording {

    fun title(sheet: MessageSheet): String {
        val rows = sheet.rows.filter { it.isIncluded }
        val questions = rows.filterIsInstance<Row.WhichEntry>()
        val effects = effects(rows)
        val count = Wording.number(effects.size)
        return when {
            effects.isEmpty() -> {
                val isAllKnown = sheet.rows.isNotEmpty() && sheet.rows.all { it is Row.Known }
                if (isAllKnown) "Sudah ada di jadwalmu" else "Tidak ada yang disimpan"
            }
            effects.distinct().size > 1 -> "Ada $count perubahan"
            questions.size == rows.size -> question(questions.first())
            else -> when (effects.first()) {
                Effect.ADD -> "Ada $count jadwal"
                Effect.MOVE -> "$count jadwal pindah"
                Effect.ADJUST -> "$count jadwal berubah"
                Effect.CANCEL -> "$count jadwal batal"
                Effect.COMPLETE -> "$count jadwal dilengkapi"
                Effect.ADD_CLASS -> "Ada $count kelas mingguan"
                Effect.ADD_WEEKLY -> "Ada $count jadwal mingguan"
                Effect.CHANGE_CLASS -> "$count kelas mingguan berubah"
            }.replaceFirstChar { it.uppercase() }
        }
    }

    /** Names the first thing that waits for an answer, or what saving does. */
    fun saveButton(sheet: MessageSheet): String {
        val rows = sheet.rows.filter { it.isIncluded }
        val question = rows.firstOrNull { it is Row.Question }
        return when {
            sheet.needsSendingDay -> "Pilih hari kirimnya dulu"
            sheet.needsTerm -> "Pilih semesternya dulu"
            question is Row.WhichDay -> "Pilih harinya dulu"
            question is Row.WhichEntry -> "Pilih jadwalnya dulu"
            question is Row.WhichHour -> "Pilih jamnya dulu"
            else -> saving(effects(rows))
        }
    }

    private fun saving(effects: List<Effect>): String {
        val number = if (effects.size == 1) "" else "${effects.size} "
        return when {
            effects.isEmpty() -> "Tutup"
            effects.distinct().size > 1 -> "Simpan ${number}perubahan"
            else -> when (effects.first()) {
                Effect.ADD, Effect.ADD_WEEKLY -> "Simpan ${number}jadwal"
                Effect.MOVE -> "Pindahkan ${number}jadwal"
                Effect.ADJUST -> "Simpan ${number}perubahan"
                Effect.CANCEL -> "Tandai batal"
                Effect.COMPLETE -> "Lengkapi ${number}jadwal"
                Effect.ADD_CLASS -> "Simpan ${number}kelas"
                Effect.CHANGE_CLASS -> "Ubah ${number}kelas"
            }
        }
    }

    /** One for each entry that the [rows] add or change. Two rows about the same entry are saved as one change. */
    private fun effects(rows: List<Row>): List<Effect> {
        val (changes, others) = rows.partition { it.news().isNotEmpty() }
        val byEntry = changes.flatMap { row -> row.news().map { it.before.id to effect(row) } }
            .groupBy({ (entry, _) -> entry }, { (_, effect) -> effect })
        return (byEntry.values.map { together(it.filterNotNull()) } + others.map { effect(it) }).filterNotNull()
    }

    /** What happens to one entry. The last word counts, and another hour says more than another room. */
    private fun together(effects: List<Effect>): Effect? =
        if (effects.lastOrNull() == Effect.CANCEL) Effect.CANCEL else effects.filter { it != Effect.CANCEL }.minOrNull()

    /** Null when saving does nothing for this row. */
    private fun effect(row: Row): Effect? = when (row) {
        is Row.New -> Effect.ADD
        is Row.Moved -> when {
            row.stays -> null
            isAtOtherTime(row.before, row.after) -> Effect.MOVE
            else -> Effect.ADJUST
        }
        is Row.Completed -> Effect.COMPLETE
        is Row.Cancelled -> Effect.CANCEL
        is Row.NewClass -> addingWeekly(row.new.kind)
        is Row.ClassChanged -> Effect.CHANGE_CLASS
        is Row.Known, is Row.NotThere -> null
        is Row.WhichEntry -> if (row.draft.action == Action.CANCEL) Effect.CANCEL else Effect.MOVE
        is Row.WhichDay -> when {
            row.event != null -> Effect.MOVE
            row.isWeekly -> addingWeekly(row.draft.kind)
            else -> Effect.ADD
        }
        is Row.WhichHour -> Effect.MOVE
    }

    private fun addingWeekly(kind: Kind): Effect = if (kind == Kind.CLASS) Effect.ADD_CLASS else Effect.ADD_WEEKLY

    private fun isAtOtherTime(before: Event, after: Event): Boolean =
        before.date != after.date || before.start != after.start || before.timeWords != after.timeWords

    fun question(row: Row.Question): String = when (row) {
        is Row.WhichEntry ->
            if (row.draft.action == Action.CANCEL) "Yang mana yang batal?" else "Yang mana yang pindah?"
        is Row.WhichHour -> "Jam barunya?"
        is Row.WhichDay -> whichDay(row)
    }

    /** "Ujiannya Jumat atau Sabtu?" */
    private fun whichDay(row: Row.WhichDay): String {
        val type = typeIn(row.event?.title ?: row.draft.title)
        if (row.ask.options.isEmpty()) return if (type == null) "Hari apa?" else "$type hari apa?"
        val options = row.ask.options.joinToString(" atau ") { option(it, row.ask.why) }
        return "${type ?: "Harinya"} $options?"
    }

    /** "Ujiannya" for "Ujian praktikum Jarkom", or null when the title begins with something else. */
    private fun typeIn(title: String): String? {
        val word = title.trim().takeWhile { it.isLetter() }.lowercase()
        return when (word) {
            !in TYPES -> null
            in ABBREVIATIONS -> "${word.uppercase()}-nya"
            else -> "${word.replaceFirstChar { it.uppercase() }}nya"
        }
    }

    /** Only the part of the date in which the options differ. */
    private fun option(day: LocalDate, why: Why): String = when (why) {
        Why.WHICH_WEEK -> "${Wording.day(day)} ${dayAndMonth(day)}"
        Why.WHICH_MONTH -> dayAndMonth(day)
        Why.WHICH_YEAR -> "${dayAndMonth(day)} ${day.year}"
        else -> Wording.day(day)
    }

    private fun dayAndMonth(day: LocalDate): String = "${day.dayOfMonth} ${Wording.month(day)}"

    /** Why the app asks. [said] is `date` of the item. When that is empty, the question is about the old day. */
    fun reason(row: Row.WhichDay, said: SaidDate): String {
        val day = if (said.isEmpty) row.draft.oldDate else said
        val quote = if (day == row.draft.oldDate) row.draft.quotes.old else row.draft.quotes.date
        return when (row.ask.why) {
            Why.WEEKDAY_MISMATCH -> mismatch(row, day)
            Why.WHICH_WEEK, Why.WHICH_MONTH, Why.WHICH_YEAR ->
                if (quote.isBlank()) {
                    "Harinya kurang jelas di pesan."
                } else {
                    "Di pesan hanya tertulis \"${quote.trim()}\"."
                }
            Why.SAME_DAY_OR_NEXT -> "Jam barunya bisa di hari yang sama atau besoknya."
            Why.NO_SUCH_DATE -> when (day.month) {
                0 -> "Tanggal ${day.day} tidak ada di bulan itu."
                in 1..12 -> "Tanggal ${day.day} ${Wording.month(LocalDate.of(2000, day.month, 1))} tidak ada."
                else -> "Bulan ${day.month} tidak ada."
            }
            Why.NOT_SAID -> "Harinya tidak disebut di pesan."
        }
    }

    /** "Tanggal 9 Januari itu Sabtu, bukan Jumat." */
    private fun mismatch(row: Row.WhichDay, said: SaidDate): String {
        val weekday = said.weekday.toDayOfWeek()
        // The options of "H-1" and "diundur seminggu" are counted on from the day in the message.
        val days = row.ask.options.map { it.minusDays(row.draft.shiftDays.toLong()) }
        val written = days.first { it.dayOfWeek != weekday }
        val other = days.first { it != written }
        val name = if (said.day == 0) "Hari itu" else "Tanggal ${dayAndMonth(written)} itu"
        return "$name ${Wording.day(written)}, bukan ${Wording.day(other)}."
    }

    /** "Ruang 305, bawa kalkulator" */
    fun additions(row: Row.Completed): String {
        val before = row.before
        val after = row.after
        val bring = after.bring - before.bring.toSet()
        return buildList {
            if (before.state == State.CANCELLED && after.state == State.ACTIVE) add("tidak jadi batal")
            if (Wording.hours(after) != Wording.hours(before)) add(Wording.hours(after))
            if (after.place != before.place) add(after.place)
            if (bring.isNotEmpty()) add("bawa ${Wording.list(bring)}")
            if (after.link != before.link) add("tautan")
            if (after.note != before.note) add("keterangan")
            if (after.priority != before.priority) add("prioritas ${after.priority.words}")
        }.filter { it.isNotEmpty() }.joinToString(", ")
    }
}

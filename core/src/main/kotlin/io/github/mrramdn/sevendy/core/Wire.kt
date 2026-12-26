package io.github.mrramdn.sevendy.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * What the server sends back for one announcement (POST /v1/read).
 *
 * Claude only reports what the message SAYS: the weekday, the day of the month and words such as "besok" arrive as they
 * were written. Turning them into a real date is the phone's job, see DateResolver.
 *
 * A value the message does not give is empty ("", 0, NONE or an empty list), never null.
 */

@Serializable
data class ReadReply(
    val items: List<FoundItem> = emptyList(),
    /** The text read from a picture. Empty when the announcement was already text. */
    @SerialName("source_text") val sourceText: String = "",
)

@Serializable
data class FoundItem(
    val action: Action = Action.NEW,
    val kind: Kind = Kind.OTHER,
    val title: String = "",
    /** The course as the message names it, for example "Jarkom". */
    val course: String = "",
    val date: SaidDate = SaidDate(),
    /** "HH:MM" on a 24-hour clock, or empty. */
    @SerialName("start_time") val startTime: String = "",
    @SerialName("end_time") val endTime: String = "",
    /** A time given only in words, such as "ba'da Isya". */
    @SerialName("time_words") val timeWords: String = "",
    /** Only for CHANGE and CANCEL: when it was going to be, as far as the message says. */
    @SerialName("old_date") val oldDate: SaidDate = SaidDate(),
    @SerialName("old_start_time") val oldStartTime: String = "",
    /**
     * For CHANGE: "diundur seminggu" is 7, "dimajukan sehari" is -1. For NEW: "H-1" of an event in the same message is
     * -1, and [date] is the day of that event.
     */
    @SerialName("shift_days") val shiftDays: Int = 0,
    /** Only for CHANGE: "mundur 30 menit" is 30. */
    @SerialName("shift_minutes") val shiftMinutes: Int = 0,
    /** Every week from then on, and not only once: a line of a timetable, or "mulai minggu depan jadi Rabu". */
    val weekly: Boolean = false,
    val place: String = "",
    val link: String = "",
    val bring: List<String> = emptyList(),
    val note: String = "",
    val quotes: Quotes = Quotes(),
    /** Fields Claude itself is not sure about. */
    val unsure: List<Field> = emptyList(),
) {
    /**
     * With each day in the field where it belongs. The prompt says which one that is, but a day in the other field
     * would change another class than the one that is meant, and nobody would be asked.
     */
    fun withDaysInPlace(): FoundItem {
        if (action != Action.CANCEL) return this
        // What is cancelled gets no new day or hour.
        return copy(
            date = SaidDate(),
            startTime = "",
            oldDate = if (oldDate.isEmpty) date else oldDate,
            oldStartTime = oldStartTime.ifEmpty { startTime },
        )
    }
}

@Serializable
data class SaidDate(
    val weekday: SaidWeekday = SaidWeekday.NONE,
    val day: Int = 0,
    val month: Int = 0,
    val year: Int = 0,
    val relative: Relative = Relative.NONE,
    /** Only with [Relative.IN_DAYS]: "3 hari lagi" is 3. */
    @SerialName("in_days") val inDays: Int = 0,
) {
    val isEmpty: Boolean get() = this == SaidDate()

    /** "Januari", "bulan ini" or "bulan depan". */
    val namesMonth: Boolean
        get() = month != 0 || relative == Relative.THIS_MONTH || relative == Relative.NEXT_MONTH
}

/** The exact words each field was taken from, so the phone can mark them and check that they are in the message. */
@Serializable
data class Quotes(
    val title: String = "",
    val date: String = "",
    val time: String = "",
    val place: String = "",
    val bring: String = "",
    val old: String = "",
)

@Serializable
enum class Action {
    @SerialName("new") NEW,
    @SerialName("change") CHANGE,
    @SerialName("cancel") CANCEL,
}

@Serializable
enum class Kind {
    @SerialName("class") CLASS,
    @SerialName("exam") EXAM,
    @SerialName("deadline") DEADLINE,
    @SerialName("meeting") MEETING,
    @SerialName("other") OTHER,
}

@Serializable
enum class Field {
    @SerialName("title") TITLE,
    @SerialName("date") DATE,
    @SerialName("time") TIME,
    @SerialName("place") PLACE,
    @SerialName("bring") BRING,
}

@Serializable
enum class SaidWeekday {
    @SerialName("none") NONE,
    @SerialName("monday") MONDAY,
    @SerialName("tuesday") TUESDAY,
    @SerialName("wednesday") WEDNESDAY,
    @SerialName("thursday") THURSDAY,
    @SerialName("friday") FRIDAY,
    @SerialName("saturday") SATURDAY,
    @SerialName("sunday") SUNDAY,
}

/** The words that place a day next to the day the message was sent. */
@Serializable
enum class Relative {
    @SerialName("none") NONE,

    /** hari ini, nanti malam */
    @SerialName("today") TODAY,

    /** besok */
    @SerialName("tomorrow") TOMORROW,

    /** lusa */
    @SerialName("day_after_tomorrow") DAY_AFTER_TOMORROW,

    /** 3 hari lagi, seminggu lagi */
    @SerialName("in_days") IN_DAYS,

    /** Jumat ini, Jumat besok */
    @SerialName("this") THIS,

    /** Jumat depan: students use it both for the coming Friday and for the one after it */
    @SerialName("next") NEXT,

    /** minggu ini */
    @SerialName("this_week") THIS_WEEK,

    /** minggu depan, Jumat minggu depan */
    @SerialName("next_week") NEXT_WEEK,

    /** tanggal 20 bulan ini */
    @SerialName("this_month") THIS_MONTH,

    /** tanggal 5 bulan depan */
    @SerialName("next_month") NEXT_MONTH,
}

/**
 * Reads replies leniently: an unknown field is skipped and an unknown word falls back to the default. Not inside a
 * list, so the server takes unknown words out of `unsure`.
 */
val sevendyJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

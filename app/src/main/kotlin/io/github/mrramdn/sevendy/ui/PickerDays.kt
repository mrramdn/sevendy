package io.github.mrramdn.sevendy.ui

import com.google.android.material.datepicker.CalendarConstraints
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Calendar

// The date picker of Material counts a day as the milliseconds of its midnight in UTC, wherever the phone is.

fun LocalDate.toPicker(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

fun dayFromPicker(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

/** A calendar whose week begins on Monday, as in the rest of the app. The language of the phone may say Sunday. */
fun mondayFirst(): CalendarConstraints.Builder = CalendarConstraints.Builder().setFirstDayOfWeek(Calendar.MONDAY)

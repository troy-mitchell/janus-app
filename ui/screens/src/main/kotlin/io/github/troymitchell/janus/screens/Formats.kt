// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import android.content.Context
import android.icu.number.NumberFormatter
import android.icu.number.Precision
import android.icu.text.NumberFormat
import android.icu.util.LocaleData
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import java.text.CharacterIterator
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

private const val NO_BREAK_SPACE = "\u00A0"

/** Every number, date and unit the app shows, as the user's language and region write it. */
@Immutable
internal class Formats(private val locale: Locale, private val hours24: Boolean, private val zone: ZoneId) {
    private val integer = NumberFormat.getIntegerInstance(locale)
    private val share = NumberFormat.getPercentInstance(locale)

    val firstDay: DayOfWeek = WeekFields.of(locale).firstDayOfWeek

    fun number(value: Int): String = integer.format(value.toLong())

    fun percent(value: Int): String = share.format(value / 100.0)

    /** Hours and minutes, with 12 or 24 hours as the phone is set. Stays in one line. */
    fun time(at: LocalTime): String = pattern(if (hours24) "Hm" else "hm").format(at).replace(" ", NO_BREAK_SPACE)

    /** An hour as a sentence names it: "18:00" or "6 PM". */
    fun hourSpoken(hour: Int): String = if (hours24) time(LocalTime.of(hour % 24, 0)) else hour(hour)

    /** The hour alone, for an axis: "18" or "6 PM". Stays in one line. */
    fun hour(
        hour: Int,
    ): String = pattern(if (hours24) "H" else "h").format(LocalTime.of(hour % 24, 0)).replace(" ", NO_BREAK_SPACE)

    /** The time, and before it the day if that is not today. */
    fun moment(at: Instant, today: LocalDate): String {
        val then = at.atZone(zone)
        val time = time(then.toLocalTime())
        return if (then.toLocalDate() == today) time else pattern(if (hours24) "MMMdHm" else "MMMdhm").format(then)
    }

    /** "Wednesday, December 23". */
    fun day(day: LocalDate): String = pattern("EEEEMMMMd").format(day)

    fun weekday(day: LocalDate): String = pattern("EEEE").format(day)

    /** The shortest name of a weekday, for an axis. */
    fun weekdayMark(day: LocalDate): String = day.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, locale)

    fun dayOfMonth(day: LocalDate): String = integer.format(day.dayOfMonth.toLong())

    fun shortDay(day: LocalDate): String = pattern("MMMd").format(day)

    fun month(day: LocalDate): String = pattern("yyyyMMMM").format(day)

    /** "Dec 14 – 20", with the month once if it is the same. */
    fun days(
        first: LocalDate,
        last: LocalDate,
    ): String = android.icu.text.DateIntervalFormat.getInstance("MMMd", locale).format(
        android.icu.util.DateInterval(first.utc(), last.utc()),
    )

    fun seconds(value: Int): String =
        if (value % 60 == 0) {
            unit(value / 60.0, MeasureUnit.MINUTE, 0, NumberFormatter.UnitWidth.FULL_NAME).toString()
        } else {
            unit(value.toDouble(), MeasureUnit.SECOND, 0, NumberFormatter.UnitWidth.FULL_NAME).toString()
        }

    /** Kilometers or miles, as the region has it. The unit wears [small]. */
    fun distance(meters: Int, small: SpanStyle): AnnotatedString {
        val miles = LocaleData.getMeasurementSystem(ULocale.forLocale(locale)) != LocaleData.MeasurementSystem.SI
        return if (miles) {
            measure(
                meters / 1609.344,
                MeasureUnit.MILE,
                1,
                small,
            )
        } else {
            measure(meters / 1000.0, MeasureUnit.KILOMETER, 1, small)
        }
    }

    fun energy(kcal: Int, small: SpanStyle): AnnotatedString = measure(
        kcal.toDouble(),
        MeasureUnit.KILOCALORIE,
        0,
        small,
    )

    /** Beats per minute, whose name is a text of the app: ICU has no short one. */
    fun rate(
        bpm: Int,
        name: String,
        small: SpanStyle,
    ): AnnotatedString = joined(number(bpm), name, unitFirst = false, small)

    private fun measure(value: Double, unit: MeasureUnit, digits: Int, small: SpanStyle): AnnotatedString {
        val text = unit(value, unit, digits, NumberFormatter.UnitWidth.SHORT)
        val runs = text.toCharacterIterator()
        runs.first()
        while (runs.current() != CharacterIterator.DONE &&
            runs.getAttribute(NumberFormat.Field.MEASURE_UNIT) == null
        ) {
            runs.index = runs.runLimit
        }
        if (runs.current() == CharacterIterator.DONE) return AnnotatedString(text.toString())
        val whole = text.toString()
        val number = whole.removeRange(runs.runStart, runs.runLimit).trim { it.isSpace() }
        return joined(
            number,
            whole.substring(runs.runStart, runs.runLimit).trim { it.isSpace() },
            unitFirst = runs.runStart == 0,
            small,
        )
    }

    /**
     * A large number and its unit in [small], with a gap of that size between them. Chinese has none
     * in a sentence, but here the two are of different sizes, and all tiles should look alike.
     */
    private fun joined(
        number: String,
        unit: String,
        unitFirst: Boolean,
        small: SpanStyle,
    ): AnnotatedString = buildAnnotatedString {
        if (unitFirst) {
            withStyle(small) { append(unit + NO_BREAK_SPACE) }
            append(number)
        } else {
            append(number)
            withStyle(small) { append(NO_BREAK_SPACE + unit) }
        }
    }

    /** Kotlin does not count the spaces that keep a line together. */
    private fun Char.isSpace() = isWhitespace() || Character.isSpaceChar(this)

    private fun unit(value: Double, unit: MeasureUnit, digits: Int, width: NumberFormatter.UnitWidth) =
        NumberFormatter.withLocale(
            locale,
        ).unit(unit).unitWidth(width).precision(Precision.fixedFraction(digits)).format(value)

    private fun pattern(skeleton: String) = DateTimeFormatter.ofPattern(
        DateFormat.getBestDateTimePattern(locale, skeleton),
        locale,
    )

    /** ICU formats an interval in the zone of the phone; noon keeps the day whatever that is. */
    private fun LocalDate.utc() = atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

@Composable
internal fun rememberFormats(zone: ZoneId): Formats {
    val context: Context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val hours24 = DateFormat.is24HourFormat(context)
    return remember(locale, hours24, zone) { Formats(locale, hours24, zone) }
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.compose.ui.text.SpanStyle
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FormatsTest {
    private val small = SpanStyle()
    private val american = Formats(Locale.US, hours24 = false, Zone)
    private val german = Formats(Locale.GERMANY, hours24 = true, Zone)
    private val chinese = Formats(Locale.SIMPLIFIED_CHINESE, hours24 = true, Zone)

    /** Spaces that keep a line together count as spaces here. */
    private fun assertText(
        expected: String,
        text: CharSequence,
    ) = assertEquals(expected, text.toString().replace('\u00A0', ' ').replace('\u202F', ' ').replace('\u2009', ' '))

    @Test
    fun `numbers as the region writes them`() {
        assertText("6,240", american.number(6240))
        assertText("6.240", german.number(6240))
        assertText("82%", american.percent(82))
        assertText("82 %", german.percent(82))
    }

    @Test
    fun `distance in the unit of the region`() {
        assertText("2.6 mi", american.distance(4210, small))
        assertText("4,2 km", german.distance(4210, small))
        assertText("4.2 公里", chinese.distance(4210, small))
    }

    @Test
    fun `every tile has the same gap before its unit, in the size of the unit`() = listOf(
        american,
        german,
        chinese,
    ).forEach { formats ->
        listOf(
            formats.distance(4210, small),
            formats.energy(210, small),
            formats.rate(72, "bpm", small),
        ).forEach { text ->
            val unit = text.spanStyles.single()
            assertEquals("$text", '\u00A0', text[unit.start])
            assertEquals("$text", text.length, unit.end)
            assertEquals("$text", 1, text.count { Character.isSpaceChar(it) })
        }
    }

    @Test
    fun `the hours of the phone, 12 or 24, in one line`() {
        val at = LocalTime.of(18, 5)
        assertText("6:05 PM", american.time(at))
        assertText("18:05", german.time(at))
        assertText("6 PM", american.hour(18))
        assertText("12 AM", american.hourSpoken(24))
        assertText("18:00", german.hourSpoken(18))
        listOf(american.time(at), american.hour(18)).forEach { assertFalse(it.contains(' ')) }
    }

    @Test
    fun `the day is told when it is not today`() {
        assertText("10:09 AM", american.moment(Now.toInstant(), Day))
        assertText("Dec 22, 10:09 AM", american.moment(Now.minusDays(1).toInstant(), Day))
        assertText("12月22日 10:09", chinese.moment(Now.minusDays(1).toInstant(), Day))
    }

    @Test
    fun `days, weeks and months`() {
        assertEquals(DayOfWeek.SUNDAY, american.firstDay)
        assertEquals(DayOfWeek.MONDAY, german.firstDay)
        assertText("Wednesday, December 23", american.day(Day))
        assertText("12月23日星期三", chinese.day(Day))
        assertText("2026年12月", chinese.month(Day))
        assertText("Dec 20 – 26", american.days(Day.minusDays(3), Day.plusDays(3)))
    }

    @Test
    fun `seconds become minutes when they are`() {
        assertText("15 seconds", american.seconds(15))
        assertText("1 minute", american.seconds(60))
        assertText("15秒钟", chinese.seconds(15).replace(" ", ""))
    }
}

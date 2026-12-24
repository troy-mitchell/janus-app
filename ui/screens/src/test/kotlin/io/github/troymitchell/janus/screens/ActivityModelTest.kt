// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Today is Wednesday, December 23. */
@OptIn(ExperimentalCoroutinesApi::class)
class ActivityModelTest {
    private val today = MutableStateFlow(Day)
    private var monday = true

    private fun TestScope.model(history: PlayHistory = PlayHistory()) =
        ActivityModel(history, today, { if (monday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY }, backgroundScope).also {
            it.view.launchIn(backgroundScope)
            runCurrent()
        }

    private val ActivityModel.shown: ActivityView get() = (view.value as ActivityModel.Days).view

    @Test
    fun `a week begins as the region has it`() = runTest {
        assertEquals(LocalDate.of(2026, 12, 21), model().shown.first)
        monday = false
        val week = model().shown
        assertEquals(LocalDate.of(2026, 12, 20), week.first)
        assertEquals(LocalDate.of(2026, 12, 26), week.last)
        assertEquals(7, week.days.size)
    }

    @Test
    fun `without a single day there is nothing to show`() = runTest {
        assertEquals(ActivityModel.None, model(PlayHistory(first = null)).view.value)
    }

    @Test
    fun `the average is that of the days that are over and known`() = runTest {
        val history = PlayHistory(first = Day.minusDays(2))
        monday = false
        val week = model(history).shown
        assertEquals((history.stepsOf(Day.minusDays(1)) + history.stepsOf(Day.minusDays(2))) / 2, week.average)
        assertNull("today is not over", model(PlayHistory(first = Day)).shown.average)
    }

    @Test
    fun `one goes back as far as there are days, and never past today`() = runTest {
        val model = model(PlayHistory(first = Day.minusDays(9)))
        assertFalse(model.shown.later)
        model.turn(-1)
        runCurrent()
        assertEquals(LocalDate.of(2026, 12, 14), model.shown.first)
        assertEquals(LocalDate.of(2026, 12, 16), model.shown.chosen)
        assertFalse(model.shown.earlier)
        assertTrue(model.shown.later)
        model.choose(LocalDate.of(2026, 12, 20))
        runCurrent()
        // A week later would be the 27th
        model.turn(1)
        runCurrent()
        assertEquals(Day, model.shown.chosen)
    }

    @Test
    fun `a month has all its days, also from the end of a longer one`() = runTest {
        today.value = LocalDate.of(2026, 3, 31)
        val model = model(PlayHistory(LocalDate.of(2026, 3, 31).atTime(10, 0).atZone(Zone)))
        model.show(Range.MONTH)
        runCurrent()
        assertEquals(31, model.shown.days.size)
        model.turn(-1)
        runCurrent()
        assertEquals(28, model.shown.days.size)
        assertEquals(LocalDate.of(2026, 2, 28), model.shown.chosen)
    }

    @Test
    fun `at midnight today is another day, a chosen day stays`() = runTest {
        val model = model()
        today.value = Day.plusDays(1)
        runCurrent()
        assertEquals(Day.plusDays(1), model.shown.chosen)
        model.choose(Day.minusDays(1))
        today.value = Day.plusDays(2)
        runCurrent()
        assertEquals(Day.minusDays(1), model.shown.chosen)
    }

    @Test
    fun `the hours belong to the chosen day`() = runTest {
        val model = model()
        assertEquals(8, model.shown.busiest?.hour)
        model.choose(Day.minusDays(1))
        runCurrent()
        assertEquals(18, model.shown.busiest?.hour)
        assertEquals(PlayHistory().stepsOf(Day.minusDays(1)), model.shown.steps)
    }
}

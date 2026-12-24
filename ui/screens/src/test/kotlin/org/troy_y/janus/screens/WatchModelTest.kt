// SPDX-License-Identifier: GPL-3.0-only
package org.troy_y.janus.screens

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.troy_y.janus.model.Outcome
import org.troy_y.janus.model.Problem
import org.troy_y.janus.model.SettingsChange

@OptIn(ExperimentalCoroutinesApi::class)
class WatchModelTest {
    private val center = PlayCenter(Connected)

    private fun TestScope.model() = WatchModel(center, backgroundScope)

    private fun TestScope.problems(model: WatchModel) = mutableListOf<Problem>().also { list ->
        model.failures.onEach { list += it }.launchIn(backgroundScope)
    }

    @Test
    fun `a wish is open until the watch has answered`() = runTest {
        center.answer = null
        val model = model()
        model.change(SettingsChange(brightness = 40))
        model.change(SettingsChange(raiseToWake = false))
        runCurrent()
        assertEquals(SettingsChange(brightness = 40, raiseToWake = false), model.wishes.value)
        center.release(Outcome.Done)
        runCurrent()
        assertEquals(SettingsChange(), model.wishes.value)
    }

    @Test
    fun `the answer to an earlier wish leaves the later one open`() = runTest {
        center.answer = null
        val model = model()
        model.change(SettingsChange(brightness = 40))
        runCurrent()
        // Asked for after the first has its answer, before that is dealt with
        center.release(Outcome.Done)
        model.change(SettingsChange(brightness = 70))
        runCurrent()
        assertEquals(SettingsChange(brightness = 70), model.wishes.value)
        center.release(Outcome.Done)
        runCurrent()
        assertEquals(SettingsChange(), model.wishes.value)
    }

    @Test
    fun `a no from the watch takes the wish back and is told`() = runTest {
        center.answer = Outcome.Failed(Problem.REFUSED_BY_WATCH)
        val model = model()
        val problems = problems(model)
        model.change(SettingsChange(raiseToWake = false))
        runCurrent()
        assertEquals(SettingsChange(), model.wishes.value)
        assertEquals(listOf(Problem.REFUSED_BY_WATCH), problems)
    }

    @Test
    fun `the watch buzzes for half a minute, unless somebody finds it first`() = runTest {
        val model = model()
        model.locate(true)
        advanceTimeBy(29_000)
        assertTrue(model.locating.value)
        advanceTimeBy(2_000)
        assertFalse(model.locating.value)

        model.locate(true)
        runCurrent()
        model.locate(false)
        runCurrent()
        assertFalse(model.locating.value)
        assertEquals(listOf("locate true", "locate true", "locate false"), center.asked)
    }

    @Test
    fun `a watch that cannot be found does not pretend to buzz`() = runTest {
        center.answer = Outcome.Failed(Problem.NOT_CONNECTED)
        val model = model()
        model.locate(true)
        runCurrent()
        assertFalse(model.locating.value)
        assertEquals(Problem.NOT_CONNECTED, model.failures.first())
    }

    @Test
    fun `a sync that fails is told, one that works is not`() = runTest {
        val model = model()
        val problems = problems(model)
        model.sync()
        runCurrent()
        assertEquals(emptyList<Problem>(), problems)
        center.answer = Outcome.Failed(Problem.NOT_REACHED)
        model.sync()
        runCurrent()
        assertEquals(listOf(Problem.NOT_REACHED), problems)
    }
}

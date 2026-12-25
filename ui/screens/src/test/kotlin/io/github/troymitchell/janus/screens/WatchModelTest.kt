// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import io.github.troymitchell.janus.model.Outcome
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.SettingsChange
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
    fun `each setting is a wish of its own`() = runTest {
        center.answer = null
        val model = model()
        val wishes = listOf(
            SettingsChange(name = "Mine"),
            SettingsChange(brightness = 40),
            SettingsChange(raiseToWake = false),
            SettingsChange(screenTimeout = 5),
            SettingsChange(language = "zh"),
            SettingsChange(automaticLanguage = true),
            SettingsChange(language = "zh", automaticLanguage = false),
            SettingsChange(hour12 = true),
            SettingsChange(automaticTime = false),
            SettingsChange(stepGoal = 9000),
        )
        for (wish in wishes) {
            model.change(wish)
            runCurrent()
            assertEquals(wish, model.wishes.value)
            center.release(Outcome.Done)
            runCurrent()
            assertEquals(SettingsChange(), model.wishes.value)
        }
    }

    @Test
    fun `who goes back to the phone's language wishes for no other any more`() = runTest {
        center.answer = null
        val model = model()
        model.change(SettingsChange(language = "zh", automaticLanguage = false))
        model.change(SettingsChange(automaticLanguage = true))
        assertEquals(SettingsChange(automaticLanguage = true), model.wishes.value)
        // And the other way round the last one counts as well
        model.change(SettingsChange(language = "zh", automaticLanguage = false))
        assertEquals(SettingsChange(language = "zh", automaticLanguage = false), model.wishes.value)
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
    fun `a watch that cannot be found is told`() = runTest {
        center.answer = Outcome.Failed(Problem.NOT_CONNECTED)
        val model = model()
        val problems = problems(model)
        model.locate(true)
        runCurrent()
        assertEquals(listOf("locate true"), center.asked)
        assertEquals(listOf(Problem.NOT_CONNECTED), problems)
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

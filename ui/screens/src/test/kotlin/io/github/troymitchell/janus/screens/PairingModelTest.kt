// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import io.github.troymitchell.janus.model.PairingStep
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.WatchId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PairingModelTest {
    private val center = PlayCenter()
    private val id = WatchId("1")

    private fun TestScope.model() = PairingModel(center, backgroundScope).also { runCurrent() }

    @Test
    fun `without a watch it begins with the welcome, with one there is nothing to do`() = runTest {
        assertEquals(PairingView.Welcome(), model().view.value)
        center.watch.value = Connected
        assertNull(model().view.value)
    }

    @Test
    fun `the first button asks for what is missing and goes on`() = runTest {
        center.radio.value = RadioState.NOT_ALLOWED
        val access = PlayAccess { center.radio.value = RadioState.OFF }
        val model = model()
        model.begin(access)
        runCurrent()
        assertEquals(listOf("allow", "turn on"), access.asked)
        assertEquals(PairingView.Find, model.view.value)
    }

    @Test
    fun `with all there it asks nothing`() = runTest {
        val access = PlayAccess()
        val model = model()
        model.begin(access)
        runCurrent()
        assertEquals(emptyList<String>(), access.asked)
        assertEquals(PairingView.Find, model.view.value)
    }

    @Test
    fun `a no stays at the welcome and says why`() = runTest {
        center.radio.value = RadioState.NOT_ALLOWED
        val model = model()
        model.begin(PlayAccess(BluetoothAccess.Answer.DENIED))
        runCurrent()
        assertEquals(PairingView.Welcome(refused = true), model.view.value)
        model.begin(PlayAccess(BluetoothAccess.Answer.NOT_ASKED))
        runCurrent()
        assertEquals(PairingView.Welcome(refused = true, blocked = true), model.view.value)
    }

    @Test
    fun `Bluetooth left off stays at the welcome`() = runTest {
        center.radio.value = RadioState.OFF
        val model = model()
        model.begin(PlayAccess(turnsOn = false))
        runCurrent()
        assertEquals(PairingView.Welcome(), model.view.value)
    }

    @Test
    fun `a pairing shows its steps, and at the end that it is done`() = runTest {
        center.steps = flow {
            emit(PairingStep.Comparing)
            // The watch is known before the pairing is over
            center.watch.value = Connected
            emit(PairingStep.SettingUp)
            emit(PairingStep.Paired(Identity))
        }
        val model = model()
        model.pair(id, "Ada's watch")
        runCurrent()
        assertEquals(PairingView.Running(id, "Ada's watch", PairingStep.Paired(Identity)), model.view.value)
        advanceTimeBy(1_500)
        assertNull(model.view.value)
    }

    @Test
    fun `a failure stays until the user decides`() = runTest {
        center.steps = flow { emit(PairingStep.Failed(Problem.NOT_REACHED)) }
        val model = model()
        model.pair(id, "Ada's watch")
        advanceTimeBy(60_000)
        assertEquals(PairingStep.Failed(Problem.NOT_REACHED), (model.view.value as PairingView.Running).step)
        model.again()
        runCurrent()
        assertEquals(listOf("pair 1", "pair 1"), center.asked)
    }

    @Test
    fun `an unexpected end is a failure one can try again`() = runTest {
        center.steps = flow { error("broken") }
        val model = model()
        model.pair(id, "Ada's watch")
        runCurrent()
        assertEquals(PairingStep.Failed(Problem.FAILED), (model.view.value as PairingView.Running).step)
    }

    @Test
    fun `back gives up the pairing and leads to the search, then to the start`() = runTest {
        var given = false
        center.steps = flow {
            try {
                emit(PairingStep.Comparing)
                awaitCancellation()
            } finally {
                given = true
            }
        }
        val model = model()
        model.pair(id, "Ada's watch")
        runCurrent()
        model.back()
        runCurrent()
        assertTrue(given)
        assertEquals(PairingView.Find, model.view.value)
        model.back()
        assertEquals(PairingView.Welcome(), model.view.value)
    }

    @Test
    fun `back from pairing a known watch again leads to that watch`() = runTest {
        center.watch.value = Connected
        center.steps = flow { emit(PairingStep.Failed(Problem.PAIRING_REFUSED)) }
        val model = model()
        model.pair(id, "Ada's watch")
        runCurrent()
        model.back()
        assertNull(model.view.value)
    }

    @Test
    fun `a watch that is forgotten leads to the welcome`() = runTest {
        center.watch.value = Connected
        val model = model()
        center.watch.value = null
        runCurrent()
        assertEquals(PairingView.Welcome(), model.view.value)
    }
}

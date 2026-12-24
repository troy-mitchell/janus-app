// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.watch

import app.cash.turbine.test
import io.github.troymitchell.janus.fakes.FakeRadio
import io.github.troymitchell.janus.fakes.FakeWatch
import io.github.troymitchell.janus.model.Ability
import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.Outcome
import io.github.troymitchell.janus.model.PairingStep
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.SyncState
import io.github.troymitchell.janus.model.WatchId
import io.github.troymitchell.janus.protocol.CoreService
import io.github.troymitchell.janus.protocol.Status
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PairingTest {
    @Test
    fun `the first pairing goes from connecting to a watch with all it says`() = runTest {
        val world = World(this)
        world.watch.walk(300)
        val steps = world.pair()
        assertEquals(
            listOf(
                PairingStep.Connecting,
                PairingStep.Comparing,
                PairingStep.SettingUp,
                PairingStep.Paired(world.snapshot.identity),
            ),
            steps,
        )
        runCurrent()
        with(world.snapshot) {
            assertEquals("Fake Watch", identity.model)
            assertEquals("F-0001", identity.serial)
            assertEquals(Ability.entries.toSet(), abilities)
            assertEquals(80, battery?.percent)
            assertEquals(300, today?.steps)
            assertEquals(40, settings?.brightness)
            assertEquals(2, settings?.languages?.size)
            assertEquals(SyncState.Idle, sync)
            assertEquals(world.clock.now(), syncedAt)
        }
        assertEquals(world.counted(), world.copied())
        assertEquals(world.snapshot.identity, world.known.known?.identity)
        assertTrue(world.known.known!!.keepConnected)
    }

    @Test
    fun `after Hello comes what a user looks at, then what takes long`() = runTest {
        val world = World(this).paired()
        assertEquals(
            listOf("Hello", "SetTime", "GetBattery", "GetToday", "GetSettings", "Subscribe", "ReadHistory"),
            world.watch.asked,
        )
    }

    @Test
    fun `a refusal, a timeout and a watch out of range end in a failure with nothing kept`() = runTest {
        val world = World(this)
        world.radio.answer = FakeRadio.Answer.NO
        assertEquals(PairingStep.Failed(Problem.PAIRING_REFUSED), world.pair().last())
        world.radio.take(world.watch)
        assertEquals(
            listOf(PairingStep.Connecting, PairingStep.Failed(Problem.NOT_REACHED)),
            world.center.pair(world.watch.id).toList(),
        )
        assertNull(world.center.watch.value)
        assertNull(world.known.known)
    }

    @Test
    fun `a watch that is lost before Hello is not known`() = runTest {
        val world = World(this)
        world.watch.script.loseAfter = 1
        assertTrue(world.pair().last() is PairingStep.Failed)
        assertNull(world.center.watch.value)
    }

    @Test
    fun `a watch that is lost while it is set up is paired and comes back`() = runTest {
        val world = World(this)
        world.watch.script.loseAfter = 6
        assertTrue(world.pair().last() is PairingStep.Paired)
        runCurrent()
        assertTrue(world.link is LinkState.Searching)
        world.pass(5.seconds)
        world.assertConnected()
        assertEquals(80, world.snapshot.battery?.percent)
    }

    @Test
    fun `to stop looking gives up while the users compare`() = runTest {
        val world = World(this)
        world.radio.answer = FakeRadio.Answer.NOTHING
        world.radio.bring(world.watch)
        val screen = launch { world.center.pair(world.watch.id).collect { } }
        world.pass(10.minutes)
        assertEquals(1, world.radio.opened)
        screen.cancel()
        runCurrent()
        assertNull(world.center.watch.value)
        // And the next attempt is not disturbed by it
        world.radio.answer = FakeRadio.Answer.YES
        assertTrue(world.pair().last() is PairingStep.Paired)
        runCurrent()
        world.assertConnected()
    }

    @Test
    fun `to leave the screen once both have the key changes nothing`() = runTest {
        val world = World(this)
        world.radio.bring(world.watch)
        world.center.pair(world.watch.id).first { it is PairingStep.Paired }
        world.pass(1.seconds)
        world.assertConnected()
    }

    @Test
    fun `another watch replaces the known one only if it pairs`() = runTest {
        val world = World(this).paired()
        val other = FakeWatch(backgroundScope, world::time, WatchId("other"))
        world.radio.bring(other)
        world.radio.answer = FakeRadio.Answer.NO
        assertTrue(world.center.pair(other.id).toList().last() is PairingStep.Failed)
        world.pass(2.seconds)
        world.assertConnected()
        assertEquals(world.watch.id, world.snapshot.identity.id)

        world.radio.answer = FakeRadio.Answer.YES
        assertTrue(world.center.pair(other.id).toList().last() is PairingStep.Paired)
        runCurrent()
        world.assertConnected()
        assertEquals(other.id, world.snapshot.identity.id)
        assertEquals(other.id, world.known.known?.identity?.id)
        assertFalse(world.watch.connected)
    }

    @Test
    fun `during a pairing the known watch is not connected`() = runTest {
        val world = World(this).paired()
        world.center.pair(WatchId("nobody")).test {
            assertEquals(PairingStep.Connecting, awaitItem())
            runCurrent()
            assertTrue(world.link is LinkState.Searching)
            assertFalse(world.watch.connected)
            assertEquals(PairingStep.Failed(Problem.NOT_REACHED), awaitItem())
            awaitComplete()
        }
        world.pass(2.seconds)
        world.assertConnected()
    }

    @Test
    fun `forgetting tells the watch and leaves the history on the phone`() = runTest {
        val world = World(this)
        world.watch.walk(50)
        world.paired()
        assertEquals(Outcome.Done, world.center.forget())
        assertNull(world.center.watch.value)
        assertNull(world.known.known)
        assertFalse(world.watch.knowsPhone)
        assertTrue(world.radio.keys.isEmpty())
        assertEquals("Forget", world.watch.asked.last())
        assertEquals(1, world.history.buckets.size)
        world.pass(10.minutes)
        assertEquals(1, world.radio.opened)
    }

    @Test
    fun `the key goes in whichever order the watch's answer, CLOSE and end arrive`() = runTest {
        for (order in FakeWatch.Farewell.entries) {
            val world = World(this).paired()
            world.watch.script.farewell = order
            assertEquals(Outcome.Done, world.center.forget())
            assertTrue("$order", world.radio.keys.isEmpty())
            assertNull("$order", world.center.watch.value)
            assertNull("$order", world.known.known)
            assertFalse("$order", world.watch.knowsPhone)
            // Nothing is left that would connect again, or tell of a refused key
            world.pass(10.minutes)
            assertNull("$order", world.center.watch.value)
            assertEquals("$order", 1, world.radio.opened)
        }
    }

    @Test
    fun `a watch that will not forget is forgotten all the same`() = runTest {
        val world = World(this).paired()
        world.watch.script.refusals[CoreService.FORGET] = Status.FAILED
        assertEquals(Outcome.Done, world.center.forget())
        assertTrue(world.radio.keys.isEmpty())
        assertNull(world.center.watch.value)
    }

    @Test
    fun `forgetting a watch that is away works on the phone alone`() = runTest {
        val world = World(this).paired()
        world.radio.take(world.watch)
        runCurrent()
        assertEquals(Outcome.Done, world.center.forget())
        assertNull(world.center.watch.value)
        assertTrue(world.watch.knowsPhone)
        assertTrue(world.radio.keys.isEmpty())
        // Nothing known: done as well
        assertEquals(Outcome.Done, world.center.forget())
    }

    @Test
    fun `forgetting a watch that is stuck takes no longer than a farewell`() = runTest {
        val world = World(this).paired()
        world.watch.script.silent = true
        val before = testScheduler.currentTime
        assertEquals(Outcome.Done, world.center.forget())
        assertTrue(testScheduler.currentTime - before <= 7_000)
        assertNull(world.center.watch.value)
    }

    @Test
    fun `no pairing without Bluetooth`() = runTest {
        val world = World(this)
        world.radio.set(RadioState.OFF)
        assertEquals(PairingStep.Failed(Problem.NOT_REACHED), world.pair().last())
        assertNotNull(world.center.radio)
        assertEquals(RadioState.OFF, world.center.radio.value)
    }

    @Test
    fun `the watches nearby are those of the radio`() = runTest {
        val world = World(this)
        world.radio.bring(world.watch, signal = -70)
        world.radio.bring(FakeWatch(backgroundScope, world::time, WatchId("near")), signal = -40)
        assertEquals(listOf("near", "fake"), world.center.nearby().first().map { it.id.value })
    }
}

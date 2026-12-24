// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.watch

import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.Outcome
import io.github.troymitchell.janus.model.PairingStep
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.protocol.CloseReason
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The life of a connection, after the first pairing. */
@OptIn(ExperimentalCoroutinesApi::class)
class LifeTest {
    @Test
    fun `a new start of the app connects to the known watch and shows what was last heard`() = runTest {
        val world = World(this)
        world.watch.walk(120)
        world.paired()
        world.pass(10.seconds)
        world.radio.take(world.watch)
        world.restartApp()
        runCurrent()
        assertTrue(world.link is LinkState.Searching)
        assertEquals(120, world.snapshot.today?.steps)
        assertEquals(80, world.snapshot.battery?.percent)
        world.radio.bring(world.watch)
        world.pass(1.seconds)
        world.assertConnected()
        assertEquals(1, world.radio.keys.size)
    }

    @Test
    fun `a user who wants no connection has none, also after a new start`() = runTest {
        val world = World(this).paired()
        world.center.keepConnected(false)
        runCurrent()
        assertEquals(LinkState.Off, world.link)
        assertFalse(world.watch.connected)
        assertEquals(false, world.known.known?.keepConnected)
        world.restartApp()
        world.pass(1.hours)
        assertEquals(LinkState.Off, world.link)
        assertEquals(1, world.radio.opened)
        assertEquals(Outcome.Failed(Problem.NOT_CONNECTED), world.center.sync())
        world.center.keepConnected(true)
        world.pass(1.seconds)
        world.assertConnected()
        assertEquals(true, world.known.known?.keepConnected)
    }

    @Test
    fun `the end on purpose tells the watch`() = runTest {
        val world = World(this).paired()
        world.center.keepConnected(false)
        world.center.keepConnected(true)
        world.center.keepConnected(false)
        runCurrent()
        assertEquals(LinkState.Off, world.link)
        assertFalse(world.watch.connected)
    }

    @Test
    fun `a lost watch is waited for as long as it takes and says since when`() = runTest {
        val world = World(this).paired()
        world.pass(2.minutes)
        world.radio.take(world.watch)
        runCurrent()
        val since = world.clock.now()
        assertEquals(LinkState.Searching(since), world.link)
        world.pass(48.hours)
        assertEquals(LinkState.Searching(since), world.link)
        assertEquals(1, world.radio.opened)
        // One wait in the background, not one after the other
        assertEquals(1, world.radio.awaited)
        world.radio.bring(world.watch)
        world.pass(1.seconds)
        world.assertConnected()
    }

    /** When the radio was asked to connect, in ms from the start. */
    private fun World.attempts(test: kotlinx.coroutines.test.TestScope, count: Int): List<Long> {
        val times = mutableListOf<Long>()
        var opened = radio.opened
        while (times.size < count) {
            pass(100.milliseconds)
            if (radio.opened > opened) {
                opened = radio.opened
                times += test.currentTime / 1000
            }
        }
        return times
    }

    @Test
    fun `each failure waits twice as long, up to five minutes`() = runTest {
        val world = World(this).paired()
        world.radio.connecting = kotlin.time.Duration.ZERO
        world.radio.failure = Problem.NOT_REACHED
        world.watch.lose()
        runCurrent()
        val times = world.attempts(this, 12)
        val gaps = times.zipWithNext { a, b -> b - a }
        assertEquals(listOf<Long>(2, 4, 8, 16, 32, 64, 128, 256, 300, 300, 300), gaps)
    }

    @Test
    fun `a scan that fails is a failure like any other and is tried again`() = runTest {
        val world = World(this).paired()
        world.radio.failingScans = 3
        world.watch.lose()
        runCurrent()
        // It waits 1, 2, 4 and 8 s: for the lost connection and for each scan
        world.pass(14.seconds)
        assertTrue(world.link is LinkState.Searching)
        world.pass(2.seconds)
        world.assertConnected()
    }

    @Test
    fun `a session of a minute starts the waiting over, a shorter one does not`() = runTest {
        val world = World(this).paired()
        world.radio.connecting = kotlin.time.Duration.ZERO
        // Six short ones: 1, 2, 4, 8, 16, 32
        repeat(6) {
            world.watch.lose()
            world.attempts(this, 1)
            runCurrent()
            world.assertConnected()
        }
        world.watch.lose()
        var before = currentTime
        world.attempts(this, 1)
        assertTrue(currentTime - before >= 64_000)
        world.pass(61.seconds)
        world.watch.lose()
        before = currentTime
        world.attempts(this, 1)
        assertTrue(currentTime - before <= 1_100)
    }

    @Test
    fun `the user's wish cuts the waiting short`() = runTest {
        val world = World(this).paired()
        world.radio.failure = Problem.NOT_REACHED
        world.watch.lose()
        world.pass(10.minutes)
        world.radio.failure = null
        val opened = world.radio.opened
        assertEquals(Outcome.Failed(Problem.NOT_CONNECTED), world.center.sync())
        world.pass(1.seconds)
        assertEquals(opened + 1, world.radio.opened)
        world.assertConnected()
    }

    @Test
    fun `Bluetooth off ends the connection, and its return starts it at once`() = runTest {
        val world = World(this).paired()
        world.radio.failure = Problem.NOT_REACHED
        world.watch.lose()
        world.pass(10.minutes)
        world.radio.set(RadioState.OFF)
        val opened = world.radio.opened
        world.pass(1.hours)
        assertTrue(world.radio.opened <= opened + 1)
        assertTrue(world.link is LinkState.Searching)
        world.radio.failure = null
        world.radio.set(RadioState.READY)
        world.pass(1.seconds)
        world.assertConnected()
    }

    @Test
    fun `a watch that does not know the phone blocks until the user pairs again`() = runTest {
        val world = World(this)
        world.watch.walk(77)
        world.paired()
        world.watch.knowsPhone = false
        world.watch.lose()
        world.pass(5.seconds)
        assertEquals(LinkState.Blocked(Problem.KEY_REFUSED), world.link)
        val opened = world.radio.opened
        world.pass(24.hours)
        assertEquals(opened, world.radio.opened)
        assertEquals(Outcome.Failed(Problem.KEY_REFUSED), world.center.sync())

        assertTrue(world.center.pair(world.watch.id).toList().last() is PairingStep.Paired)
        runCurrent()
        world.assertConnected()
        assertEquals(world.counted(), world.copied())
    }

    @Test
    fun `forgotten by the watch is the same, at once`() = runTest {
        val world = World(this).paired()
        world.watch.forgetPhone()
        runCurrent()
        assertEquals(LinkState.Blocked(Problem.KEY_REFUSED), world.link)
        assertEquals(world.snapshot.identity, world.known.known?.identity)
    }

    @Test
    fun `another major version blocks and says which side is older`() = runTest {
        val world = World(this).paired()
        for ((major, problem) in listOf(2 to Problem.APP_TOO_OLD, 0 to Problem.WATCH_TOO_OLD)) {
            world.watch.script.major = major
            world.watch.lose()
            world.pass(5.seconds)
            assertEquals(LinkState.Blocked(problem), world.link)
            // The watch was updated, and the user tries again
            world.watch.script.major = 1
            world.center.keepConnected(true)
            world.pass(5.seconds)
            world.assertConnected()
        }
    }

    @Test
    fun `a session the watch closes comes back, with a reason that needs the user it does not`() = runTest {
        for (reason in CloseReason.entries) {
            val world = World(this).paired()
            world.watch.close(reason)
            world.pass(5.seconds)
            when (reason) {
                CloseReason.FORGOTTEN, CloseReason.SECURITY ->
                    assertEquals("$reason", LinkState.Blocked(Problem.KEY_REFUSED), world.link)

                CloseReason.VERSION ->
                    assertEquals("$reason", LinkState.Blocked(Problem.APP_TOO_OLD), world.link)

                else -> world.assertConnected()
            }
            world.center.keepConnected(false)
            runCurrent()
        }
    }

    @Test
    fun `a watch that falls silent is given up at the next question, and comes back`() = runTest {
        val world = World(this).paired()
        world.watch.script.silent = true
        assertEquals(Outcome.Failed(Problem.NOT_REACHED), world.center.locate(true))
        world.watch.script.silent = false
        world.pass(5.seconds)
        world.assertConnected()
        assertEquals(2, world.watch.connections)
    }

    @Test
    fun `a watch that says nothing to Hello is a failure like any other`() = runTest {
        val world = World(this).paired()
        world.watch.script.silent = true
        world.watch.lose()
        world.pass(2.minutes)
        assertTrue(world.watch.connections in 4..8)
        world.watch.script.silent = false
        world.pass(2.minutes)
        world.assertConnected()
    }

    @Test
    fun `lost at any packet, the next connection has everything exactly once`() = runTest {
        for (packets in 1..60) {
            val world = World(this)
            world.watch.script.page = 3
            world.watch.script.packetSize = 40
            repeat(20) { world.watch.walked(world.clock.now().minusSeconds(900L * (it + 1)), 10 + it) }
            world.watch.script.loseAfter = packets
            world.pair()
            if (world.center.watch.value == null) assertTrue(world.pair().last() is PairingStep.Paired)
            world.pass(10.seconds)
            world.assertConnected()
            val about = "lost after $packets, ${world.snapshot}, ${world.log}, ${world.watch.asked}"
            assertEquals(about, world.counted(), world.copied())
            assertEquals(40, world.snapshot.settings?.brightness)
            world.center.keepConnected(false)
            runCurrent()
        }
    }

    @Test
    fun `the store is written at once for what the user chose and seldom for what the watch says`() = runTest {
        val world = World(this).paired()
        world.pass(10.seconds)
        val saves = world.known.saves
        repeat(100) {
            world.watch.walk(1)
            world.pass(1.seconds)
        }
        assertEquals(saves, world.known.saves)
        world.pass(5.seconds)
        assertEquals(100, world.known.known?.today?.steps)
        world.center.keepConnected(false)
        runCurrent()
        assertEquals(false, world.known.known?.keepConnected)
    }
}

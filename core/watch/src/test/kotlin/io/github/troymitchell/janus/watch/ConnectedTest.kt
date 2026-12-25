// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.watch

import io.github.troymitchell.janus.model.Ability
import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.Outcome
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.SettingsChange
import io.github.troymitchell.janus.model.SyncState
import io.github.troymitchell.janus.protocol.ActivityService
import io.github.troymitchell.janus.protocol.DeviceService
import io.github.troymitchell.janus.protocol.RefusedException
import io.github.troymitchell.janus.protocol.SettingsService
import io.github.troymitchell.janus.protocol.Status
import io.github.troymitchell.janus.protocol.TimeService
import janus.companion.v1.DisplaySettings
import janus.companion.v1.HeartRate
import janus.companion.v1.Settings
import janus.companion.v1.TimeSettings
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What happens between a phone and a watch that are connected. */
@OptIn(ExperimentalCoroutinesApi::class)
class ConnectedTest {
    private fun World.asked(name: String) = watch.asked.count { it == name }

    // Settings

    @Test
    fun `a setting changes when the watch has confirmed it`() = runTest {
        val world = World(this).paired()
        assertEquals(Outcome.Done, world.center.change(SettingsChange(brightness = 70, name = "Mine")))
        assertEquals(70, world.snapshot.settings?.brightness)
        assertEquals("Mine", world.snapshot.identity.name)
        assertEquals(2, world.snapshot.settings?.languages?.size)
        // The others are as before
        assertEquals(true, world.snapshot.settings?.raiseToWake)
        assertEquals(70, world.watch.settings.value.display?.brightness)
    }

    @Test
    fun `a setting the watch refuses stays as it was`() = runTest {
        val world = World(this).paired()
        val refused = Outcome.Failed(Problem.REFUSED_BY_WATCH)
        assertEquals(refused, world.center.change(SettingsChange(brightness = 101)))
        assertEquals(refused, world.center.change(SettingsChange(language = "tlh")))
        world.watch.script.refusals[SettingsService.SET] = Status.FAILED
        assertEquals(Outcome.Failed(Problem.FAILED), world.center.change(SettingsChange(brightness = 50)))
        assertEquals(40, world.snapshot.settings?.brightness)
        world.assertConnected()
    }

    @Test
    fun `a change on the watch is seen, and the last one wins`() = runTest {
        val world = World(this).paired()
        world.watch.changeSettings(Settings(display = DisplaySettings(brightness = 11)))
        runCurrent()
        assertEquals(11, world.snapshot.settings?.brightness)
        // Both at the same time, over and over
        repeat(50) {
            val change = async { world.center.change(SettingsChange(brightness = 20 + it)) }
            if (it % 3 == 0) runCurrent()
            world.watch.changeSettings(Settings(display = DisplaySettings(raise_to_wake = it % 2 == 0)))
            assertEquals(Outcome.Done, change.await())
            runCurrent()
            assertEquals(20 + it, world.snapshot.settings?.brightness)
            assertEquals(world.watch.settings.value.display?.raise_to_wake, world.snapshot.settings?.raiseToWake)
        }
    }

    @Test
    fun `a change without a connection fails at once`() = runTest {
        val world = World(this).paired()
        world.radio.take(world.watch)
        runCurrent()
        assertEquals(Outcome.Failed(Problem.NOT_CONNECTED), world.center.change(SettingsChange(brightness = 1)))
        assertEquals(40, world.snapshot.settings?.brightness)
    }

    @Test
    fun `a connection lost during a change fails it`() = runTest {
        val world = World(this).paired()
        world.watch.script.unanswered += SettingsService.SET
        val change = async { world.center.change(SettingsChange(brightness = 90)) }
        world.pass(1.seconds)
        world.watch.lose()
        assertEquals(Outcome.Failed(Problem.NOT_REACHED), change.await())
    }

    // Changes that meet: the watch is at one for a while and refuses another one as long

    private fun brightness(value: Int) = SettingsChange(brightness = value)

    /** In the background, as nothing can cancel a change: a test would wait for ever for one that hangs. */
    private fun TestScope.wish(world: World, change: SettingsChange) =
        backgroundScope.async { world.center.change(change) }

    @Test
    fun `changes at once are all done, in their order, and one that is refused holds up no other`() = runTest {
        val world = World(this).paired()
        world.watch.script.changing = 2.seconds
        val seen = mutableListOf<Int?>()
        backgroundScope.launch { world.watch.settings.collect { seen += it.display?.brightness } }
        val wishes = listOf(brightness(10), brightness(20), SettingsChange(language = "tlh"), brightness(30))
        val changes = wishes.map { wish(world, it) }
        world.pass(10.seconds)
        val refused = Outcome.Failed(Problem.REFUSED_BY_WATCH)
        assertEquals(listOf(Outcome.Done, Outcome.Done, refused, Outcome.Done), changes.map { it.getCompleted() })
        assertEquals(listOf(40, 10, 20, 30), seen)
        assertEquals(30, world.snapshot.settings?.brightness)
    }

    @Test
    fun `a change goes on when the screen closes, and the next one waits for it`() = runTest {
        val world = World(this).paired()
        world.watch.script.changing = 2.seconds
        val underWay = wish(world, brightness(10))
        val waiting = wish(world, SettingsChange(stepGoal = 5000))
        world.pass(1.seconds)
        underWay.cancel()
        waiting.cancel()
        val next = wish(world, SettingsChange(screenTimeout = 30))
        world.pass(10.seconds)
        assertEquals(Outcome.Done, next.getCompleted())
        val settings = world.snapshot.settings
        assertEquals(listOf(10, 5000, 30), settings?.run { listOf(brightness, stepGoal, screenTimeout) })
    }

    @Test
    fun `when the session ends all changes fail at once, and the next session takes others`() = runTest {
        val world = World(this).paired()
        world.watch.script.changing = 5.seconds
        val changes = listOf(brightness(10), brightness(20)).map { wish(world, it) }
        world.language.change("zh-CN")
        world.pass(1.seconds)
        world.watch.lose()
        runCurrent()
        assertEquals(List(2) { Outcome.Failed(Problem.NOT_REACHED) }, changes.map { it.getCompleted() })
        world.pass(1.minutes)
        world.assertConnected()
        val next = wish(world, brightness(30))
        world.pass(10.seconds)
        assertEquals(Outcome.Done, next.getCompleted())
        assertEquals("zh", world.snapshot.settings?.language)
    }

    // A watch that has less

    @Test
    fun `a watch without settings, history or a motor is a watch`() = runTest {
        val world = World(this)
        world.watch.services = setOf(TimeService.ID)
        world.paired()
        assertEquals(emptySet<Ability>(), world.snapshot.abilities)
        assertNull(world.snapshot.settings)
        assertNull(world.snapshot.battery)
        assertNull(world.snapshot.today)
        assertEquals(SyncState.Idle, world.snapshot.sync)
        assertEquals(Outcome.Failed(Problem.REFUSED_BY_WATCH), world.center.locate(true))
        assertEquals(Outcome.Done, world.center.sync())
    }

    @Test
    fun `a watch without a value yet does not hold up the rest`() = runTest {
        val world = World(this)
        world.watch.script.refusals[DeviceService.GET_BATTERY] = Status.NOT_READY
        world.watch.script.refusals[TimeService.SET] = Status.INVALID
        world.watch.setClock(world.clock.now())
        world.watch.walk(5)
        world.paired()
        assertEquals(5, world.snapshot.today?.steps)
        assertEquals(world.counted(), world.copied())
    }

    @Test
    fun `a watch that does not take the time and has none has no history yet`() = runTest {
        val world = World(this)
        world.watch.script.refusals[TimeService.SET] = Status.FAILED
        world.paired()
        assertEquals(SyncState.Failed(Problem.FAILED), world.snapshot.sync)
        world.watch.script.refusals.clear()
        // The time comes first again, and then there is one
        assertEquals(Outcome.Done, world.center.sync())
    }

    @Test
    fun `what the watch does not measure is absent and not 0`() = runTest {
        val world = World(this)
        world.watch.today.value = world.watch.today.value.copy(steps = null, step_goal = null)
        world.paired()
        assertNull(world.snapshot.today?.steps)
        assertNull(world.snapshot.today?.heart)
        world.watch.today.value = world.watch.today.value.copy(heart = HeartRate(64, 1_798_094_400))
        world.pass(1.seconds)
        assertEquals(64, world.snapshot.today?.heart?.bpm)
        assertEquals(Instant.ofEpochSecond(1_798_094_400), world.snapshot.today?.heart?.at)
    }

    // Time

    @Test
    fun `the watch gets the phone's time and zone, after a change again, and once a day`() = runTest {
        val world = World(this)
        world.watch.loseTime()
        world.paired()
        assertEquals(Duration.ZERO, world.watch.clockError)
        assertEquals(ZoneId.of("Europe/London"), world.watch.zone)
        world.clock.change(zone = ZoneId.of("Asia/Shanghai"))
        runCurrent()
        assertEquals(ZoneId.of("Asia/Shanghai"), world.watch.zone)
        assertEquals(2, world.asked("SetTime"))
        world.visible.value = false
        world.pass(23.hours)
        assertEquals(2, world.asked("SetTime"))
        world.watch.setClock(world.clock.now().plusSeconds(3))
        world.pass(2.hours)
        assertEquals(3, world.asked("SetTime"))
        assertEquals(Duration.ZERO, world.watch.clockError)
    }

    @Test
    fun `after a day of sleep the first word of the watch brings the time`() = runTest {
        val world = World(this).paired()
        // The phone's clock went on while its processor, and with it every delay, stood still
        val changes = world.asked("SetTime")
        world.clock.sleep(Duration.ofHours(25))
        world.watch.walk(1)
        world.pass(1.seconds)
        assertEquals(changes + 1, world.asked("SetTime"))
    }

    @Test
    fun `when summer time begins and ends the watch gets the offset again`() = runTest {
        for (knows in listOf(false, true)) {
            val world = World(this)
            world.watch.script.knowsZones = knows
            // London, 28 March 2027: one hour after midnight, clocks go on by one hour
            val change = Instant.parse("2027-03-28T01:00:00Z")
            world.clock.sleep(Duration.between(world.clock.now(), change.minusSeconds(3_600)))
            world.paired()
            world.visible.value = false
            fun offset() = world.watch.zone.rules.getOffset(world.clock.now())
            assertEquals(ZoneOffset.UTC, offset())
            val asked = world.asked("SetTime")
            world.pass(59.minutes)
            assertEquals(asked, world.asked("SetTime"))
            world.pass(1.minutes)
            assertEquals(ZoneOffset.ofHours(1), offset())
            assertEquals(asked + 1, world.asked("SetTime"))
            // And from there once a day again
            world.pass(23.hours)
            assertEquals(asked + 1, world.asked("SetTime"))

            // In October the phone sleeps through it. The first word of the watch wakes it
            val back = Instant.parse("2027-10-31T01:00:00Z")
            world.clock.sleep(Duration.between(world.clock.now(), back.minusSeconds(3_600)))
            world.center.sync()
            assertEquals(ZoneOffset.ofHours(1), offset())
            world.clock.sleep(Duration.ofHours(2))
            world.watch.walk(1)
            world.pass(16.minutes)
            assertEquals(ZoneOffset.UTC, offset())
            world.center.forget()
        }
    }

    @Test
    fun `the time is due after a day or at the zone's next change`() {
        val now = Instant.parse("2027-03-27T12:00:00Z")
        assertEquals(Instant.parse("2027-03-28T01:00:00Z"), timeDue(now, ZoneId.of("Europe/London")))
        assertEquals(Instant.parse("2027-03-28T12:00:00Z"), timeDue(now, ZoneId.of("Asia/Shanghai")))
        assertEquals(Instant.parse("2027-03-28T12:00:00Z"), timeDue(now, ZoneOffset.ofHours(2)))
        // At the very moment it is the next one that counts
        val change = Instant.parse("2027-03-28T01:00:00Z")
        assertEquals(change + Duration.ofDays(1), timeDue(change, ZoneId.of("Europe/London")))
    }

    @Test
    fun `a zone the watch does not know becomes an offset`() = runTest {
        val world = World(this)
        world.clock.change(zone = ZoneOffset.ofHoursMinutes(5, 45))
        world.paired()
        assertEquals(ZoneOffset.ofHoursMinutes(5, 45), world.watch.zone.rules.getOffset(world.clock.now()))
    }

    // Who sets the clock

    private fun World.turnOnWatch(automatic: Boolean) =
        watch.changeSettings(Settings(time = TimeSettings(automatic)))

    @Test
    fun `while the switch is off the watch is not asked, by the day, on a journey or by hand`() = runTest {
        val world = World(this).paired()
        assertEquals(true, world.snapshot.settings?.automaticTime)
        assertEquals(Outcome.Done, world.center.change(SettingsChange(automaticTime = false)))
        assertEquals(false, world.snapshot.settings?.automaticTime)
        world.watch.setClock(world.clock.now().plusSeconds(600))
        val asked = world.asked("SetTime")

        world.clock.change(zone = ZoneId.of("Asia/Shanghai"))
        runCurrent()
        assertEquals("a journey", asked, world.asked("SetTime"))
        assertEquals(Outcome.Done, world.center.sync())
        assertEquals("by hand", asked, world.asked("SetTime"))
        world.pass(50.hours)
        assertEquals("two days", asked, world.asked("SetTime"))
        world.clock.sleep(Duration.ofHours(25))
        world.watch.walk(1)
        world.pass(1.seconds)
        assertEquals("the first word after a sleep", asked, world.asked("SetTime"))
        assertEquals(ZoneId.of("Europe/London"), world.watch.zone)
        world.assertConnected()
    }

    @Test
    fun `the switch goes on, here or on the watch, and the time comes at once and once`() = runTest {
        for (here in listOf(true, false)) {
            for (visible in listOf(true, false)) {
                val world = World(this).paired()
                world.visible.value = visible
                world.turnOnWatch(false)
                world.pass(5.minutes)
                val zone = ZoneId.of("Asia/Shanghai")
                world.clock.change(zone = zone)
                runCurrent()
                world.watch.setClock(world.clock.now().plusSeconds(600))
                val asked = world.asked("SetTime")

                if (here) world.center.change(SettingsChange(automaticTime = true)) else world.turnOnWatch(true)
                runCurrent()
                assertEquals("here: $here, visible: $visible", asked + 1, world.asked("SetTime"))
                assertEquals(zone, world.watch.zone)
                assertEquals(Duration.ZERO, world.watch.clockError)
                // The answer, the event and other changes after it say the same again
                world.watch.changeSettings(Settings(display = DisplaySettings(brightness = 12)))
                world.pass(23.hours)
                assertEquals("here: $here, visible: $visible", asked + 1, world.asked("SetTime"))
                // And from there once a day again
                world.pass(2.hours)
                assertEquals(asked + 2, world.asked("SetTime"))
                world.center.forget()
            }
        }
    }

    @Test
    fun `a watch that refuses the first time after Hello is connected as any other`() = runTest {
        val world = World(this).paired()
        world.turnOnWatch(false)
        world.watch.setClock(world.clock.now().plusSeconds(600))
        world.watch.walk(7)
        world.watch.lose()
        world.pass(10.seconds)
        world.assertConnected()
        assertEquals(2, world.watch.connections)
        assertEquals("asked before the settings were read", 2, world.asked("SetTime"))
        assertEquals(Duration.ofMinutes(10), world.watch.clockError)
        assertEquals(SyncState.Idle, world.snapshot.sync)
        assertEquals(7, world.snapshot.today?.steps)
        assertEquals(false, world.snapshot.settings?.automaticTime)
        world.pass(30.hours)
        assertEquals(2, world.asked("SetTime"))
    }

    @Test
    fun `a switch that goes on between the refusal and the settings brings the time`() = runTest {
        val world = World(this).paired()
        world.turnOnWatch(false)
        world.watch.setClock(world.clock.now().plusSeconds(600))
        world.watch.lose()
        // The answer about the battery comes after that about the time and before the settings
        val battery = backgroundScope.launch {
            world.watch.battery.value = world.watch.battery.value.copy(percent = 79)
            world.center.watch.first { it?.battery?.percent == 79 }
            world.turnOnWatch(true)
        }
        world.pass(10.seconds)
        assertTrue(battery.isCompleted)
        assertEquals(true, world.snapshot.settings?.automaticTime)
        assertEquals(Duration.ZERO, world.watch.clockError)
        assertEquals("one was refused", 3, world.asked("SetTime"))
    }

    @Test
    fun `a switch that goes off at the same moment leaves the watch's clock alone`() = runTest {
        val world = World(this).paired()
        world.watch.setClock(world.clock.now().plusSeconds(600))
        world.turnOnWatch(false)
        // Asked before the phone has heard of it
        world.clock.change(zone = ZoneId.of("Asia/Shanghai"))
        runCurrent()
        assertEquals(2, world.asked("SetTime"))
        assertEquals(Duration.ofMinutes(10), world.watch.clockError)
        assertEquals(ZoneId.of("Europe/London"), world.watch.zone)
        world.assertConnected()
        assertEquals(false, world.snapshot.settings?.automaticTime)
    }

    @Test
    fun `a watch without the switch gets the time as ever`() = runTest {
        val world = World(this)
        world.watch.settings.value = world.watch.settings.value.copy(time = null)
        world.paired()
        assertNull(world.snapshot.settings?.automaticTime)
        world.clock.change(zone = ZoneId.of("Asia/Shanghai"))
        runCurrent()
        assertEquals(ZoneId.of("Asia/Shanghai"), world.watch.zone)
        assertEquals(Outcome.Done, world.center.sync())
        world.pass(25.hours)
        assertEquals(4, world.asked("SetTime"))
    }

    @Test
    fun `a phone that is paired again begins with the switch on`() = runTest {
        val world = World(this).paired()
        world.turnOnWatch(false)
        world.center.forget()
        world.paired()
        assertEquals(true, world.snapshot.settings?.automaticTime)
        world.clock.change(zone = ZoneId.of("Asia/Shanghai"))
        runCurrent()
        assertEquals(ZoneId.of("Asia/Shanghai"), world.watch.zone)
    }

    // Listening

    @Test
    fun `the watch tells at once while the user looks and rarely when not`() = runTest {
        val world = World(this).paired()
        world.watch.walk(10)
        world.pass(1.seconds)
        assertEquals(10, world.snapshot.today?.steps)

        world.visible.value = false
        world.pass(1.minutes)
        world.watch.walk(10)
        world.pass(5.minutes)
        assertEquals(10, world.snapshot.today?.steps)
        world.pass(10.minutes)
        assertEquals(20, world.snapshot.today?.steps)

        world.watch.walk(10)
        world.visible.value = true
        world.pass(1.seconds)
        assertEquals(30, world.snapshot.today?.steps)
        assertEquals(world.clock.now().minusSeconds(1), world.snapshot.heardAt)
    }

    // The history

    @Test
    fun `the history is copied page by page and only once`() = runTest {
        val world = World(this)
        world.watch.script.page = 7
        repeat(30) { world.watch.walked(world.clock.now().minusSeconds(900L * (it + 1)), 100 + it) }
        world.paired()
        assertEquals(world.counted(), world.copied())
        assertEquals(5, world.history.puts)
        val asked = world.asked("ReadHistory")
        assertEquals(Outcome.Done, world.center.sync())
        assertEquals(asked + 1, world.asked("ReadHistory"))
    }

    @Test
    fun `a bucket that grows is replaced, and an empty history is no error`() = runTest {
        val world = World(this).paired()
        assertEquals(emptyList<Any>(), world.copied())
        world.watch.walk(10)
        world.center.sync()
        world.watch.walk(15)
        world.center.sync()
        assertEquals(listOf(25), world.history.buckets.map { it.steps })
        world.pass(15.minutes)
        world.watch.walk(5)
        world.center.sync()
        assertEquals(listOf(25, 5), world.history.buckets.map { it.steps })
        assertEquals(world.counted(), world.copied())
    }

    @Test
    fun `while the user looks the history follows the steps, without a word on the screen`() = runTest {
        val world = World(this).paired()
        world.pass(2.minutes)
        world.watch.walk(33)
        world.pass(1.seconds)
        assertEquals(listOf(33), world.history.buckets.map { it.steps })
        val asked = world.asked("ReadHistory")
        // Once a minute at most, and not at all when nothing happens
        repeat(30) {
            world.watch.walk(1)
            world.pass(1.seconds)
        }
        assertEquals(asked, world.asked("ReadHistory"))
        world.pass(3.hours)
        assertEquals(asked, world.asked("ReadHistory"))
    }

    @Test
    fun `a watch that has lost its history starts a new one, and the phone keeps the old`() = runTest {
        val world = World(this)
        world.watch.walked(world.clock.now().minusSeconds(86_400), 500)
        world.paired()
        world.watch.loseHistory()
        world.watch.walked(world.clock.now().minusSeconds(900), 9)
        assertEquals(Outcome.Done, world.center.sync())
        assertEquals(listOf(500, 9), world.history.buckets.map { it.steps })
        assertEquals(world.watch.historyId.toLong(), world.history.cursor(world.watch.id)?.historyId)
    }

    @Test
    fun `a clock set back is followed, and what would lie in the future is gone on both sides`() = runTest {
        val world = World(this)
        world.watch.walked(world.clock.now().minusSeconds(4 * 3_600), 100)
        world.watch.walked(world.clock.now().minusSeconds(3_600), 20)
        world.paired()
        world.watch.walk(40)
        world.center.sync()
        assertEquals(listOf(100, 20, 40), world.history.buckets.map { it.steps })
        val cursor = world.history.cursor(world.watch.id)!!
        world.clock.change(by = Duration.ofHours(-3))
        runCurrent()
        world.watch.walk(4)
        assertEquals(Outcome.Done, world.center.sync())
        assertTrue(world.history.cursor(world.watch.id)!!.next < cursor.next)
        assertEquals(listOf(100, 4), world.history.buckets.map { it.steps })
        assertEquals(world.counted(), world.copied())
    }

    @Test
    fun `a history that cannot be read fails the sync and nothing else`() = runTest {
        val world = World(this).paired()
        world.watch.script.refusals[ActivityService.READ_HISTORY] = Status.FAILED
        assertEquals(Outcome.Failed(Problem.FAILED), world.center.sync())
        assertEquals(SyncState.Failed(Problem.FAILED), world.snapshot.sync)
        world.assertConnected()
        world.watch.script.refusals.clear()
        assertEquals(Outcome.Done, world.center.sync())
        assertEquals(SyncState.Idle, world.snapshot.sync)
    }

    @Test
    fun `a sync goes on when the screen closes, and says so while it runs`() = runTest {
        val world = World(this).paired()
        world.watch.walk(12)
        val screen = backgroundScope.async { world.center.sync() }
        world.center.watch.first { it?.sync == SyncState.Running }
        screen.cancel()
        runCurrent()
        assertEquals(SyncState.Idle, world.snapshot.sync)
        assertEquals(world.counted(), world.copied())
    }

    @Test
    fun `a sync that loses the watch fails for who asked`() = runTest {
        val world = World(this).paired()
        world.watch.script.unanswered += ActivityService.READ_HISTORY
        val sync = async { world.center.sync() }
        world.pass(1.seconds)
        world.watch.lose()
        assertEquals(Outcome.Failed(Problem.NOT_REACHED), sync.await())
        runCurrent()
        assertTrue(world.link is LinkState.Searching)
        assertEquals(SyncState.Idle, world.snapshot.sync)
    }

    // Finding each other

    @Test
    fun `the watch draws attention and stops`() = runTest {
        val world = World(this).paired()
        assertFalse(world.snapshot.locating)
        assertEquals(Outcome.Done, world.center.locate(true))
        runCurrent()
        assertEquals(30, world.watch.locating.value)
        assertTrue(world.snapshot.locating)
        assertEquals(Outcome.Done, world.center.locate(false))
        runCurrent()
        assertEquals(0, world.watch.locating.value)
        assertFalse(world.snapshot.locating)
    }

    @Test
    fun `the phone hears at once that the watch was found, in the background as well`() = runTest {
        val world = World(this).paired()
        for (visible in listOf(true, false)) {
            world.visible.value = visible
            world.pass(5.seconds)
            assertEquals(Outcome.Done, world.center.locate(true))
            world.pass(4.seconds)
            assertTrue("visible: $visible", world.snapshot.locating)
            world.watch.find()
            runCurrent()
            assertFalse("visible: $visible", world.snapshot.locating)
        }
    }

    @Test
    fun `nobody finds the watch, or it is lost meanwhile`() = runTest {
        val world = World(this).paired()
        world.center.locate(true)
        world.pass(29.seconds)
        assertTrue(world.snapshot.locating)
        world.pass(1.seconds)
        assertFalse(world.snapshot.locating)

        world.center.locate(true)
        runCurrent()
        world.watch.lose()
        runCurrent()
        assertFalse("nobody knows", world.snapshot.locating)
        // It still does so when the phone is back
        world.pass(5.seconds)
        world.assertConnected()
        assertTrue(world.snapshot.locating)
    }

    @Test
    fun `the phone rings until the time is over, the watch or the user stops it`() = runTest {
        val world = World(this).paired()
        world.watch.ring(20)
        runCurrent()
        assertEquals(world.clock.now().plusSeconds(20), world.center.ringUntil.value)
        world.pass(19.seconds)
        assertTrue(world.center.ringUntil.value != null)
        world.pass(1.seconds)
        assertNull(world.center.ringUntil.value)

        world.watch.ring(60)
        world.pass(1.seconds)
        world.watch.ring(0)
        runCurrent()
        assertNull(world.center.ringUntil.value)

        world.watch.ring(60)
        world.pass(1.seconds)
        world.center.stopRinging()
        assertNull(world.center.ringUntil.value)
    }

    @Test
    fun `ringing goes on without the watch, and again means longer`() = runTest {
        val world = World(this).paired()
        world.watch.ring(10)
        world.pass(5.seconds)
        world.watch.ring(10)
        world.radio.take(world.watch)
        world.pass(9.seconds)
        assertTrue(world.center.ringUntil.value != null)
        world.pass(1.seconds)
        assertNull(world.center.ringUntil.value)
    }

    @Test
    fun `a phone that may make no sound says so`() = runTest {
        val world = World(this).paired()
        world.mayRing = false
        val refused = try {
            world.watch.ring(10)
            null
        } catch (e: RefusedException) {
            e.status
        }
        assertEquals(Status.DENIED, refused)
        assertNull(world.center.ringUntil.value)
        world.watch.ring(0)
    }

    @Test
    fun `an impossible duration is refused by the phone`() = runTest {
        val world = World(this).paired()
        val refused = async {
            try {
                world.watch.ring(61)
                null
            } catch (e: RefusedException) {
                e.status
            }
        }
        assertEquals(Status.INVALID, refused.await())
    }

    @Test
    fun `the times to wait are those of the specification`() {
        val backoff = Backoff()
        val waits = List(11) { backoff.next().inWholeSeconds.toInt() }
        assertEquals(listOf(1, 2, 4, 8, 16, 32, 64, 128, 256, 300, 300), waits)
        repeat(100) { assertEquals(5.minutes, backoff.next()) }
        backoff.reset()
        assertEquals(1.seconds, backoff.next())
    }
}

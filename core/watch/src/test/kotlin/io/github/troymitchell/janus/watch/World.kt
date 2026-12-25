// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.watch

import io.github.troymitchell.janus.fakes.FakePhoneClock
import io.github.troymitchell.janus.fakes.FakePhoneLanguage
import io.github.troymitchell.janus.fakes.FakeRadio
import io.github.troymitchell.janus.fakes.FakeWatch
import io.github.troymitchell.janus.fakes.InMemoryHistoryStore
import io.github.troymitchell.janus.fakes.InMemoryKnownWatchStore
import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.PairingStep
import java.time.Instant
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertTrue

/** A phone, a watch and their users, in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class World(private val test: TestScope) {
    /** The true time, which the phone's clock shows until somebody changes that. */
    fun time(): Instant = Instant.parse("2026-12-24T08:00:00Z").plusMillis(test.currentTime)

    val clock = FakePhoneClock(time()) { test.currentTime - started }
    private val started = test.currentTime
    val language = FakePhoneLanguage()
    val watch = FakeWatch(test.backgroundScope, ::time)
    val radio = FakeRadio()
    val history = InMemoryHistoryStore()
    val known = InMemoryKnownWatchStore()
    val visible = MutableStateFlow(true)
    val log = mutableListOf<String>()
    var mayRing = true

    private var process = newProcess()
    var center = newCenter()
        private set

    private fun newProcess() =
        CoroutineScope(test.backgroundScope.coroutineContext + SupervisorJob(test.backgroundScope.coroutineContext.job))

    private fun newCenter() = LiveWatchCenter(
        scope = process,
        bluetooth = radio,
        driver = JanusDriver(process, PhoneIdentity("Test", "Janus", "1.0")) { mayRing },
        history = history,
        known = known,
        clock = clock,
        language = language,
        visible = visible,
        log = log::add,
    )

    /** The system stops the app and starts it again. */
    fun restartApp() {
        process.cancel()
        test.runCurrent()
        process = newProcess()
        center = newCenter()
    }

    val snapshot get() = checkNotNull(center.watch.value) { "no watch is known" }
    val link get() = snapshot.link

    fun pass(time: Duration) {
        test.advanceTimeBy(time)
        test.runCurrent()
    }

    /** Steps in the store, in the watch's order. */
    fun copied() = history.buckets.map { it.start.epochSecond to it.steps }

    fun counted() = watch.history.map { it.start.toLong() to it.steps }

    suspend fun pair(): List<PairingStep> {
        radio.bring(watch)
        return center.pair(watch.id).toList()
    }

    /** Paired, connected and everything copied. */
    suspend fun paired() = apply {
        assertTrue(pair().last() is PairingStep.Paired)
        test.runCurrent()
        assertConnected()
    }

    fun assertConnected() = assertTrue("$link, log $log", link is LinkState.Connected)
}

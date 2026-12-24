// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.fakes

import io.github.troymitchell.janus.model.FoundWatch
import io.github.troymitchell.janus.model.LinkException
import io.github.troymitchell.janus.model.PacketPipe
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.Radio
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.WatchId
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/** Bluetooth in memory, with [FakeWatch]es that come and go. */
class FakeRadio : Radio {
    override val state = MutableStateFlow(RadioState.READY)

    private class Near(val watch: FakeWatch, val signal: Int)

    private val near = MutableStateFlow<Map<WatchId, Near>>(emptyMap())

    /** The phone's own keys. */
    val keys = mutableSetOf<WatchId>()

    /** How the two users answer to the number. */
    enum class Answer { YES, NO, NOTHING }

    var answer = Answer.YES

    /** How long connecting takes, and the users to compare. */
    var connecting: Duration = 500.milliseconds
    var comparing: Duration = 3.seconds

    /** The next attempts to connect fail with this. */
    var failure: Problem? = null

    /** The next this many scans in the background fail at once. */
    var failingScans = 0

    /** How many times [open] was called. */
    var opened = 0
        private set

    /** How many times someone began to wait for a watch in the background. */
    var awaited = 0
        private set

    fun bring(watch: FakeWatch, signal: Int = -60) = near.update { it + (watch.id to Near(watch, signal)) }

    /** Out of range. A connection to it is lost. */
    fun take(watch: FakeWatch) {
        near.update { it - watch.id }
        watch.lose()
    }

    /** Switch Bluetooth off, or on with [RadioState.READY]. */
    fun set(state: RadioState) {
        this.state.value = state
        if (state != RadioState.READY) near.value.values.forEach { it.watch.lose() }
    }

    override fun nearby(): Flow<List<FoundWatch>> = combine(state, near) { state, near ->
        if (state != RadioState.READY) return@combine emptyList()
        near.values.filterNot { it.watch.connected }.sortedByDescending(Near::signal).map {
            FoundWatch(it.watch.id, it.watch.device.name.take(11), it.signal, it.watch.id in keys)
        }
    }

    override suspend fun awaitNearby(id: WatchId) {
        awaited++
        if (failingScans > 0) {
            failingScans--
            throw LinkException(Problem.NOT_REACHED, "scripted scan")
        }
        near.first { id in it }
    }

    override suspend fun open(id: WatchId, mayPair: Boolean, onPairing: () -> Unit): PacketPipe {
        opened++
        delay(connecting)
        failure?.let { throw LinkException(it, "scripted") }
        val watch = near.value[id]?.watch
        if (state.value != RadioState.READY || watch == null || watch.connected) {
            throw LinkException(Problem.NOT_REACHED, "not there")
        }
        if (id !in keys || !watch.knowsPhone) {
            if (!mayPair) throw LinkException(Problem.KEY_REFUSED, "no common key")
            onPairing()
            when (answer) {
                Answer.YES -> delay(comparing)

                Answer.NO -> {
                    delay(comparing)
                    throw LinkException(Problem.PAIRING_REFUSED, "the user said no")
                }

                Answer.NOTHING -> awaitCancellation()
            }
            watch.knowsPhone = true
            keys += id
        }
        return watch.connect()
    }

    override suspend fun unpair(id: WatchId) {
        keys -= id
    }
}

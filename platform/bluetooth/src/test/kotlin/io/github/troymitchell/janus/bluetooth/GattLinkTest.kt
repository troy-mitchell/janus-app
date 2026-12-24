// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.bluetooth

import io.github.troymitchell.janus.model.LinkException
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A system and a watch as [GattLink] sees them. Every answer takes [pace]. */
private class PlayGatt(private val scope: CoroutineScope) : Bond {
    private val time = checkNotNull(scope.coroutineContext[TestCoroutineScheduler]).timeSource
    var signal: (GattSignal) -> Unit = {}
    val calls = CopyOnWriteArrayList<String>()
    val written = CopyOnWriteArrayList<ByteArray>()

    var pace: Duration = 5.milliseconds
    var mtu = 247
    var companion = true
    var info = byteArrayOf(1, 0, 1, 0)

    /** The watch has the key of this phone. */
    var known = false

    /** What the users say, or null for nothing. */
    var agreed: Boolean? = true

    /** Which call gets no answer. */
    var mute: String? = null

    /** Which call does not begin, because the system hangs up at this moment for a refused key. */
    var ending: String? = null

    /** Which call fails with Android's general status, once, and what happens after that. */
    var failing: String? = null
    var afterwards: suspend PlayGatt.() -> Unit = {}

    /** How a refused key shows itself: by a status up to Android 15, by hanging up from 16 on. */
    var newSystem = true
    var removable = true

    /**
     * Refuse a pairing within 3 s of the end of the last one, as the watch does. And find no services
     * for 2 s, as the system does while it still has the old connection.
     */
    var restful = false
    private var ended: TimeMark? = null

    /** Busy answers before a write begins. */
    var busy = 0

    /** Calls whose answer has not come. Two at once is what must never happen. */
    private var pending = 0

    override val state = MutableStateFlow(BondState.NONE)
    override val refused = MutableStateFlow(false)

    private fun answer(call: String, vararg signals: GattSignal, then: () -> Unit = {}): Boolean {
        calls += call
        check(pending == 0) { "$call while another waits: $calls" }
        if (call == mute) return true
        if (call == ending) {
            scope.launch {
                delay(200)
                signal(GattSignal.Disconnected(5))
            }
            return false
        }
        pending++
        val fails = (call == failing).also { if (it) failing = null }
        scope.launch {
            delay(pace)
            pending--
            signals.map { if (fails) it.failed() else it }.forEach(signal)
            if (fails) afterwards() else then()
        }
        return true
    }

    private fun GattSignal.failed(status: Int = 133) = when (this) {
        is GattSignal.Services -> GattSignal.Services(companion = false, status)
        is GattSignal.Info -> GattSignal.Info(byteArrayOf(), status)
        is GattSignal.Subscribed -> GattSignal.Subscribed(status)
        is GattSignal.Written -> GattSignal.Written(status)
        else -> error("$this cannot fail")
    }

    /** The system begins to connect. */
    fun connect(): GattCalls {
        calls += "connect"
        scope.launch {
            delay(pace)
            if (mute != "connect") signal(GattSignal.Connected)
        }
        return object : GattCalls {
            override fun requestMtu(size: Int) = answer("mtu $size", GattSignal.Mtu(mtu, 0))

            override fun discoverServices() =
                answer("services", GattSignal.Services(companion && !within(2.seconds), 0))

            override fun readInfo() = answer("info", GattSignal.Info(info, 0))

            override fun subscribe(): Boolean = when {
                failing == "subscribe" -> answer("subscribe", GattSignal.Subscribed(0))

                state.value == BondState.BONDED && known -> answer("subscribe", GattSignal.Subscribed(0))

                state.value == BondState.BONDED && newSystem ->
                    answer("subscribe", GattSignal.Disconnected(19)) {
                        scope.launch {
                            delay(100)
                            refused.value = true
                        }
                    }

                else -> {
                    if (state.value == BondState.BONDED) state.value = BondState.NONE
                    answer("subscribe", GattSignal.Subscribed(5))
                }
            }

            override fun write(packet: ByteArray): WriteStart {
                if (busy > 0) {
                    busy--
                    return WriteStart.BUSY
                }
                written += packet
                answer("write", GattSignal.Written(0))
                return WriteStart.STARTED
            }

            override fun disconnect() {
                calls += "disconnect"
                if (mute != "disconnect") signal(GattSignal.Disconnected(22))
            }

            override fun close() {
                calls += "close"
            }
        }
    }

    private fun within(rest: Duration) = restful && ended?.let { it.elapsedNow() < rest } == true

    override fun create(): Boolean {
        calls += "bond"
        refused.value = false
        state.value = BondState.BONDING
        val tired = within(3.seconds)
        scope.launch {
            delay(3.seconds)
            val agreed = if (tired) false else agreed ?: return@launch
            known = agreed
            state.value = if (agreed) BondState.BONDED else BondState.NONE
            ended = time.markNow()
        }
        return true
    }

    /** The watch has given up, or found out that the phone did. */
    fun endPairing() {
        ended = time.markNow()
        state.value = BondState.NONE
    }

    /** No key on either side. */
    fun forget() {
        known = false
        state.value = BondState.NONE
    }

    override suspend fun remove(mayAsk: Boolean): Boolean {
        assertTrue("the user is there", mayAsk)
        calls += "remove"
        if (removable) state.value = BondState.NONE
        return removable
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class GattLinkTest {
    private val radio = MutableStateFlow(RadioState.READY)
    private var asked = 0

    private suspend fun TestScope.open(
        gatt: PlayGatt,
        mayPair: Boolean = true,
        rest: PairingRest = PairingRest(testTimeSource),
    ) =
        openLink(gatt, mayPair, { asked++ }, rest) {
            GattLink(
                backgroundScope,
                {
                    gatt.signal = it
                    gatt.connect()
                },
                gatt,
                radio,
                oldestMajor = 1,
                rest = rest,
            )
        }

    private suspend fun failure(block: suspend () -> Unit): LinkException {
        try {
            block()
        } catch (e: LinkException) {
            return e
        }
        throw AssertionError("nothing thrown")
    }

    private fun known(scope: CoroutineScope) = PlayGatt(scope).apply {
        known = true
        state.value = BondState.BONDED
    }

    @Test
    fun `a first connection reads what the watch is, then pairs, then listens`() = runTest {
        val gatt = PlayGatt(backgroundScope)
        val link = open(gatt)
        assertEquals(listOf("connect", "mtu 517", "services", "info", "bond", "subscribe"), gatt.calls)
        assertEquals(1, asked)
        assertEquals(244, link.packetSize)
    }

    @Test
    fun `a known watch is connected without a question`() = runTest {
        val gatt = known(backgroundScope)
        open(gatt, mayPair = false)
        assertEquals(listOf("connect", "mtu 517", "services", "info", "subscribe"), gatt.calls)
        assertEquals(0, asked)
    }

    @Test
    fun `the packet size follows the MTU, within what a value may have`() = runTest {
        for ((mtu, size) in listOf(23 to 20, 185 to 182, 515 to 512, 517 to 512)) {
            val gatt = known(backgroundScope).also { it.mtu = mtu }
            val link = open(gatt)
            assertEquals(size, link.packetSize)
        }
        val gatt = known(backgroundScope).also { it.mtu = 23 }
        val link = open(gatt)
        gatt.signal(GattSignal.Mtu(100, 0))
        assertEquals(97, link.packetSize)
        gatt.signal(GattSignal.Mtu(50, 0))
        gatt.signal(GattSignal.Mtu(400, 4))
        assertEquals(97, link.packetSize)
    }

    @Test
    fun `without a key and without leave to pair nobody is asked`() = runTest {
        val gatt = PlayGatt(backgroundScope)
        assertEquals(Problem.KEY_REFUSED, failure { open(gatt, mayPair = false) }.problem)
        assertFalse("bond" in gatt.calls)
        runCurrent()
        assertEquals("close", gatt.calls.last())
    }

    @Test
    fun `the users' no, their silence and a watch that hangs up are a refusal`() = runTest {
        val no = PlayGatt(backgroundScope).apply { agreed = false }
        assertEquals(Problem.PAIRING_REFUSED, failure { open(no) }.problem)

        val silence = PlayGatt(backgroundScope).apply { agreed = null }
        val start = currentTime
        assertEquals(Problem.PAIRING_REFUSED, failure { open(silence) }.problem)
        assertTrue(currentTime - start in 60_000..61_000)

        val gone = PlayGatt(backgroundScope).apply { agreed = null }
        launch {
            delay(1.seconds)
            gone.signal(GattSignal.Disconnected(19))
        }
        assertEquals(Problem.PAIRING_REFUSED, failure { open(gone) }.problem)
        // Out of range while the users compare is not a refusal
        val lost = PlayGatt(backgroundScope).apply { agreed = null }
        launch {
            delay(1.seconds)
            lost.signal(GattSignal.Disconnected(GattLink.HCI_TIMEOUT))
        }
        assertEquals(Problem.NOT_REACHED, failure { open(lost) }.problem)
    }

    @Test
    fun `a pairing right after another waits until the watch is ready for it`() = runTest {
        val gatt = PlayGatt(backgroundScope).apply { restful = true }
        val rest = PairingRest(testTimeSource)
        // Refused, given up by the user and lost: whatever the end was, the watch rests after it
        val ends = listOf<suspend () -> Unit>(
            {
                gatt.agreed = false
                failure { open(gatt, rest = rest) }
            },
            {
                gatt.agreed = null
                val opening = launch { open(gatt, rest = rest) }
                delay(5.seconds)
                opening.cancel()
                opening.join()
                gatt.endPairing()
            },
            {
                gatt.agreed = null
                val opening = async { failure { open(gatt, rest = rest) } }
                delay(5.seconds)
                gatt.endPairing()
                gatt.signal(GattSignal.Disconnected(GattLink.HCI_TIMEOUT))
                opening.await()
            },
        )
        for (end in ends) {
            end()
            // It has hung up
            runCurrent()
            gatt.agreed = true
            val start = currentTime
            open(gatt, rest = rest)
            assertTrue("${currentTime - start}", currentTime - start in 6_000..7_000)
            gatt.forget()
            delay(1.minutes)
        }
        // And nobody waits when there was no pairing lately
        val start = currentTime
        open(gatt, rest = rest)
        assertTrue(currentTime - start < 3_100)
    }

    @Test
    fun `a watch without the companion service is never paired with`() = runTest {
        val gatt = PlayGatt(backgroundScope).apply { companion = false }
        assertEquals(Problem.NOT_REACHED, failure { open(gatt) }.problem)
        assertFalse("bond" in gatt.calls)
    }

    @Test
    fun `an older watch is refused before a dialog, a newer one is asked in Hello`() = runTest {
        val old = PlayGatt(backgroundScope).apply { info = byteArrayOf(0, 9, 0, 0) }
        assertEquals(Problem.WATCH_TOO_OLD, failure { open(old) }.problem)
        assertFalse("bond" in old.calls)
        val broken = PlayGatt(backgroundScope).apply { info = byteArrayOf(1, 0) }
        assertEquals(Problem.FAILED, failure { open(broken) }.problem)
        open(PlayGatt(backgroundScope).apply { info = byteArrayOf(2, 0, 0, 0, 7, 7) })
    }

    @Test
    fun `a key the watch refuses blocks in the background, on every system`() = runTest {
        for (newSystem in listOf(true, false)) {
            val gatt = known(backgroundScope).also {
                it.known = false
                it.newSystem = newSystem
            }
            assertEquals(Problem.KEY_REFUSED, failure { open(gatt, mayPair = false) }.problem)
            assertFalse("$newSystem", "bond" in gatt.calls || "remove" in gatt.calls)
        }
    }

    @Test
    fun `a key the watch refuses is replaced when the user pairs`() = runTest {
        for (newSystem in listOf(true, false)) {
            val gatt = known(backgroundScope).also {
                it.known = false
                it.newSystem = newSystem
            }
            open(gatt)
            assertTrue(gatt.known)
            assertEquals(newSystem, "remove" in gatt.calls)
        }
    }

    @Test
    fun `a key refused between two calls is not taken for a failed call`() = runTest {
        // Android 16 encrypts by itself while the services are read, and hangs up at any moment
        for (step in listOf("mtu 517", "services", "info", "subscribe")) {
            val gatt = known(backgroundScope).apply { ending = step }
            assertEquals(step, Problem.KEY_REFUSED, failure { open(gatt, mayPair = false) }.problem)
        }
    }

    @Test
    fun `an operation that fails right before the end has the reason of the end`() = runTest {
        suspend fun failureOf(gatt: PlayGatt) = failure {
            val link = open(gatt, mayPair = false)
            link.send(byteArrayOf(1))
        }
        // Without an end the operation itself is the reason, after a moment
        val own = mapOf(
            "services" to Problem.NOT_REACHED,
            "info" to Problem.FAILED,
            "subscribe" to Problem.FAILED,
            "write" to Problem.NOT_REACHED,
        )
        for ((step, problem) in own) {
            val start = currentTime
            val alone = failureOf(known(backgroundScope).apply { failing = step })
            assertEquals(step, problem, alone.problem)
            assertTrue(step, alone.message.orEmpty().endsWith("status 133"))
            assertTrue(step, currentTime - start < 2_100)

            val refused = known(backgroundScope).apply {
                failing = step
                afterwards = {
                    delay(300)
                    signal(GattSignal.Disconnected(5))
                }
            }
            assertEquals(step, Problem.KEY_REFUSED, failureOf(refused).problem)
        }
    }

    @Test
    fun `a key refused in the middle of an operation is replaced when the user pairs`() = runTest {
        // The operation fails, the system hangs up, and a broadcast says why
        for (newSystem in listOf(true, false)) {
            for (step in listOf("services", "info", "subscribe")) {
                fun refusing() = known(backgroundScope).apply {
                    known = false
                    failing = step
                    afterwards = {
                        delay(20)
                        signal(GattSignal.Disconnected(22))
                        delay(100)
                        if (newSystem) refused.value = true else state.value = BondState.NONE
                    }
                }
                assertEquals(step, Problem.KEY_REFUSED, failure { open(refusing(), mayPair = false) }.problem)
                val gatt = refusing()
                open(gatt)
                assertTrue(step, gatt.known)
                assertEquals(step, listOf("remove", "bond"), gatt.calls.filter { it == "remove" || it == "bond" })
            }
        }
    }

    @Test
    fun `where an app may not drop a key the refusal is told`() = runTest {
        val gatt = known(backgroundScope).apply {
            known = false
            removable = false
        }
        assertEquals(Problem.KEY_REFUSED, failure { open(gatt) }.problem)
        assertEquals(1, gatt.calls.count { it == "connect" })
    }

    @Test
    fun `whichever answer does not come, the attempt ends and lets the watch go`() = runTest {
        for (step in listOf("connect", "mtu 517", "services", "info", "subscribe")) {
            val gatt = known(backgroundScope).apply { mute = step }
            assertEquals(step, Problem.NOT_REACHED, failure { open(gatt) }.problem)
            delay(3.seconds)
            assertEquals(step, listOf("disconnect", "close"), gatt.calls.takeLast(2))
        }
    }

    @Test
    fun `a connection lost at any step says so`() = runTest {
        for (step in listOf("connect", "mtu 517", "services", "info", "subscribe")) {
            val gatt = known(backgroundScope).apply { mute = step }
            launch {
                delay(1.seconds)
                gatt.signal(GattSignal.Disconnected(133))
            }
            val start = currentTime
            assertEquals(step, Problem.NOT_REACHED, failure { open(gatt) }.problem)
            assertTrue(currentTime - start <= 2_100)
        }
    }

    @Test
    fun `giving up in the middle hangs up`() = runTest {
        val gatt = PlayGatt(backgroundScope).apply { agreed = null }
        val opening = launch { open(gatt) }
        delay(1.seconds)
        opening.cancel()
        opening.join()
        runCurrent()
        assertEquals(listOf("disconnect", "close"), gatt.calls.takeLast(2))
    }

    @Test
    fun `packets are written one after the other, however many want to`() = runTest {
        val gatt = known(backgroundScope)
        val link = open(gatt)
        gatt.busy = 3
        List(50) { async { link.send(byteArrayOf(it.toByte())) } }.awaitAll()
        assertEquals((0 until 50).toList(), gatt.written.map { it.single().toInt() })
    }

    @Test
    fun `what the watch sends arrives in order, and the end after it`() = runTest {
        val gatt = known(backgroundScope)
        val link = open(gatt)
        repeat(300) { gatt.signal(GattSignal.Notified(byteArrayOf(it.toByte()))) }
        gatt.signal(GattSignal.Disconnected(8))
        val got = mutableListOf<Byte>()
        val end = failure { link.incoming.collect { got += it.single() } }
        assertEquals(List(300) { it.toByte() }, got)
        assertEquals(Problem.NOT_REACHED, end.problem)
        assertEquals(Problem.NOT_REACHED, failure { link.send(byteArrayOf(1)) }.problem)
    }

    @Test
    fun `a watch that sends without credit does not fill the memory`() = runTest {
        val gatt = known(backgroundScope)
        val link = open(gatt)
        repeat(100_000) { gatt.signal(GattSignal.Notified(ByteArray(512))) }
        var got = 0
        assertEquals(Problem.FAILED, failure { link.incoming.collect { got++ } }.problem)
        assertEquals(GattLink.MOST_UNREAD, got)
    }

    @Test
    fun `closing ends the pipe without an error and once`() = runTest {
        val gatt = known(backgroundScope)
        val link = open(gatt)
        val reading = async { link.incoming.toList() }
        runCurrent()
        link.close()
        link.close()
        assertEquals(emptyList<Any>(), reading.await())
        runCurrent()
        assertEquals(1, gatt.calls.count { it == "disconnect" })
        assertEquals("close", gatt.calls.last())
    }

    @Test
    fun `a system that never says it has hung up is not waited for`() = runTest {
        val gatt = known(backgroundScope)
        val link = open(gatt)
        gatt.mute = "disconnect"
        link.close()
        delay(3.seconds)
        assertEquals("close", gatt.calls.last())
    }

    @Test
    fun `Bluetooth switched off ends the pipe although the system says nothing`() = runTest {
        val gatt = known(backgroundScope)
        val link = open(gatt)
        val end = async { failure { link.incoming.collect { } } }
        runCurrent()
        radio.value = RadioState.OFF
        assertEquals(Problem.NOT_REACHED, end.await().problem)
    }
}

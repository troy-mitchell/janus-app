// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.bluetooth

import io.github.troymitchell.janus.model.LinkException
import io.github.troymitchell.janus.model.PacketPipe
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One connection to a watch, from the first radio contact to a pipe for packets. [connect] begins it,
 * and what comes of that and of every call is told to the function it is given, on any thread.
 *
 * Android runs one GATT operation at a time and forgets a second one without a word. So all of them
 * go through [operation], which waits for the answer of the one before. Whoever is cancelled in the
 * middle of an operation has to [close]: the answer still to come would be taken for another's.
 */
internal class GattLink(
    private val scope: CoroutineScope,
    connect: ((GattSignal) -> Unit) -> GattCalls,
    private val bond: Bond,
    /** Android does not tell every connection when Bluetooth is switched off. */
    private val radio: StateFlow<RadioState>,
    /** The oldest major version of the protocol that the app speaks. */
    private val oldestMajor: Int,
    private val rest: PairingRest,
) : PacketPipe {
    private class Waiting(val answers: (GattSignal) -> Boolean) {
        val answer = CompletableDeferred<GattSignal>()
    }

    private class Gone(val status: Int?, val reason: LinkException)

    private val turn = Mutex()

    @Volatile
    private var waiting: Waiting? = null
    private val connected = CompletableDeferred<Unit>()
    private val gone = CompletableDeferred<Gone>()
    private val closed = AtomicBoolean()

    // Not bounded, as a callback cannot wait, but counted: credit keeps an honest watch far below
    private val packets = Channel<ByteArray>(Channel.UNLIMITED)
    private val unread = AtomicInteger()

    @Volatile
    override var packetSize = SMALLEST_MTU - ATT_HEADER
        private set

    override val incoming: Flow<ByteArray> = flow {
        for (packet in packets) {
            unread.decrementAndGet()
            emit(packet)
        }
    }

    private val switched = scope.launch {
        radio.first { it != RadioState.READY }
        signal(GattSignal.Disconnected(HCI_LOCAL_HOST))
    }

    // The last one: a signal may come before this returns
    private val calls = connect(::signal)

    private fun signal(signal: GattSignal) {
        when (signal) {
            GattSignal.Connected -> connected.complete(Unit)

            is GattSignal.Disconnected -> {
                val refused = bond.refused.value || signal.status in HCI_KEY_ERRORS
                val problem = if (refused) Problem.KEY_REFUSED else Problem.NOT_REACHED
                end(signal.status, LinkException(problem, "disconnected, status ${signal.status}"))
            }

            is GattSignal.Notified ->
                if (unread.incrementAndGet() > MOST_UNREAD) {
                    end(null, LinkException(Problem.FAILED, "the watch sends without credit"))
                } else {
                    packets.trySend(signal.packet)
                }

            else -> {
                // The size may also change without being asked for
                if (signal is GattSignal.Mtu && signal.status == SUCCESS) {
                    packetSize = maxOf(packetSize, minOf(signal.size - ATT_HEADER, LONGEST_VALUE))
                }
                waiting?.takeIf { it.answers(signal) }?.answer?.complete(signal)
            }
        }
    }

    private fun end(status: Int?, reason: LinkException) {
        gone.complete(Gone(status, reason))
        packets.close(reason)
    }

    /**
     * Wait for the connection and make a pipe of it, pairing if [mayPair] and there is no key. The
     * order is that of the specification: what the watch is comes before a dialog on two screens.
     */
    suspend fun open(mayPair: Boolean, onPairing: () -> Unit) {
        untilGone(CONNECT) { connected.await() }
            ?: throw LinkException(Problem.NOT_REACHED, "no connection in time")
        // Its status does not matter: every size from 20 works
        operation<GattSignal.Mtu>("mtu") { calls.requestMtu(LARGEST_MTU) }
        val services = operation<GattSignal.Services>("services") { calls.discoverServices() }
        if (!services.companion) {
            // The boot manager, for example, has the same address
            fail(Problem.NOT_REACHED, "no companion service", services.status)
        }
        val read = operation<GattSignal.Info>("info") { calls.readInfo() }
        val info = WatchInfo.parse(read.value).takeIf { read.status == SUCCESS }
            ?: fail(Problem.FAILED, "no info", read.status)
        // One that speaks a newer version may speak ours as well. Hello will tell
        if (info.major < oldestMajor) {
            throw LinkException(Problem.WATCH_TOO_OLD, "speaks up to version ${info.major}")
        }
        if (bond.state.value != BondState.BONDED) pair(mayPair, onPairing)
        var status = subscribe()
        if (status in ATT_KEY_ERRORS && bond.state.value != BondState.BONDED) {
            // Up to Android 15 the system drops a key that the watch refuses, and is ready for another
            pair(mayPair, onPairing)
            status = subscribe()
        }
        if (status in ATT_KEY_ERRORS) throw LinkException(Problem.KEY_REFUSED, "not subscribed, status $status")
        if (status != SUCCESS) fail(Problem.FAILED, "not subscribed", status)
    }

    /**
     * Give up because of an answer. When the system ends a connection, for a refused key above all, it
     * may fail the operation in progress a moment before it says so, and refuse to begin another. Its
     * [status] is then a general one, and the end knows the reason: that one counts if it comes soon.
     */
    private suspend fun fail(problem: Problem, message: String, status: Int? = null): Nothing {
        if (status != SUCCESS) withTimeoutOrNull(ENDING) { gone.await() }?.let { throw it.reason }
        throw LinkException(problem, if (status == null) message else "$message, status $status")
    }

    /** With an old key the system may ask the users in the middle of it. */
    private suspend fun subscribe(): Int =
        operation<GattSignal.Subscribed>("subscribe", USERS) { calls.subscribe() }.status

    private suspend fun pair(mayPair: Boolean, onPairing: () -> Unit) {
        if (!mayPair) throw LinkException(Problem.KEY_REFUSED, "no key")
        onPairing()
        // The system may have begun by itself, because the watch asked for it
        if (bond.state.value == BondState.NONE && !bond.create()) {
            throw LinkException(Problem.FAILED, "pairing did not begin")
        }
        val end = try {
            untilGone(
                USERS,
                // A watch that refuses may just hang up. One that is out of range is found out by a timeout
                onGone = { if (it.status == HCI_TIMEOUT) throw it.reason else BondState.NONE },
            ) {
                bond.state.dropWhile { it == BondState.NONE }.first { it != BondState.BONDING }
            }
        } finally {
            rest.begin()
        }
        when (end) {
            BondState.BONDED -> Unit
            null -> throw LinkException(Problem.PAIRING_REFUSED, "nobody answered")
            else -> throw LinkException(Problem.PAIRING_REFUSED, "not paired")
        }
    }

    override suspend fun send(packet: ByteArray) {
        val written = operation<GattSignal.Written>("write") {
            var start = calls.write(packet)
            while (start == WriteStart.BUSY) {
                delay(BUSY)
                start = calls.write(packet)
            }
            start == WriteStart.STARTED
        }
        if (written.status != SUCCESS) fail(Problem.NOT_REACHED, "not written", written.status)
    }

    /** One operation from its start to its answer. Without one the connection is of no use any more. */
    private suspend inline fun <reified S : GattSignal> operation(
        name: String,
        timeout: Duration = OPERATION,
        crossinline start: suspend () -> Boolean,
    ): S = turn.withLock {
        val waiting = Waiting { it is S }
        this.waiting = waiting
        try {
            val answer = untilGone(timeout) {
                if (!start()) fail(Problem.FAILED, "$name did not begin")
                waiting.answer.await()
            }
            if (answer == null) {
                throw LinkException(Problem.NOT_REACHED, "$name: no answer").also { end(null, it) }
            }
            answer as S
        } finally {
            this.waiting = null
        }
    }

    /** What [wait] returns, null after [timeout], and [onGone] if the connection goes first. */
    private suspend fun <T : Any> untilGone(
        timeout: Duration,
        onGone: (Gone) -> T = { throw it.reason },
        wait: suspend () -> T,
    ): T? = withTimeoutOrNull(timeout) {
        coroutineScope {
            val waited = async { wait() }
            select {
                waited.onAwait { it }
                gone.onAwait { onGone(it) }
            }.also { waited.cancel() }
        }
    }

    /** Hang up. Returns at once, and gives the connection back when the system has let go of it. */
    override fun close() {
        if (closed.getAndSet(true)) return
        packets.close()
        switched.cancel()
        scope.launch {
            calls.disconnect()
            withTimeoutOrNull(HANG_UP) { gone.join() }
            calls.close()
        }
    }

    internal companion object {
        const val SUCCESS = 0

        /** What Android asks for in any case, and the least there is. */
        const val LARGEST_MTU = 517
        const val SMALLEST_MTU = 23

        /** Of a write or a notification. */
        const val ATT_HEADER = 3

        /** The longest value of a characteristic. The largest MTU would have room for more. */
        const val LONGEST_VALUE = 512

        /** Windows go up to 127, and credits come in between. */
        const val MOST_UNREAD = 512

        /** The supervision timeout: out of range, or without power. */
        const val HCI_TIMEOUT = 8

        /** This side has hung up. */
        const val HCI_LOCAL_HOST = 22

        /** Authentication failure, key missing, and a wrong key found out by a checksum. */
        val HCI_KEY_ERRORS = setOf(5, 6, 61)

        /** Insufficient authentication, authorization, encryption, and Android's own word for it. */
        val ATT_KEY_ERRORS = setOf(5, 8, 15, 137)

        /** Android gives up a connection after 30 s by itself. */
        val CONNECT = 35.seconds
        val OPERATION = 10.seconds

        /** Two people compare a number. The watch gives them 29 s, the system a little longer. */
        val USERS = 60.seconds
        val BUSY = 10.milliseconds
        val HANG_UP = 2.seconds
        val ENDING = 1.seconds
    }
}

/**
 * The time after a pairing in which the watch refuses the next one, so that nobody guesses at its
 * number in a hurry. A user who tries again at once waits for the end of it instead of failing. The
 * phone needs it too: for a second or two the system keeps the connection of a pairing that failed,
 * lets a new one share it, and finds no services there. One object per watch, for longer than a
 * connection lasts.
 */
internal class PairingRest(private val time: TimeSource = TimeSource.Monotonic) {
    @Volatile
    private var ended: TimeMark? = null

    /** A pairing has ended, however it did. */
    fun begin() {
        ended = time.markNow()
    }

    /** Returns when the watch is ready for a pairing, which is at once if there was none lately. */
    suspend fun await() {
        ended?.let { delay(LENGTH - it.elapsedNow()) }
    }

    companion object {
        /** The watch rests for 3 s. It begins to count when it hears of the end, which takes a moment. */
        val LENGTH = 3500.milliseconds
    }
}

/**
 * Connect with [connect] and open the link, after the [rest] if there is no key. If the watch refuses
 * the key and the user is there to pair, once more without it.
 */
internal suspend fun openLink(
    bond: Bond,
    mayPair: Boolean,
    onPairing: () -> Unit,
    rest: PairingRest,
    connect: () -> GattLink,
): GattLink {
    suspend fun once(): GattLink {
        if (mayPair && bond.state.value != BondState.BONDED) rest.await()
        val link = connect()
        var opened = false
        try {
            link.open(mayPair, onPairing)
            opened = true
            return link
        } finally {
            if (!opened) link.close()
        }
    }

    val hadKey = bond.state.value == BondState.BONDED
    val failure = try {
        return once()
    } catch (e: LinkException) {
        // Android hangs up when the key is refused, and says why in a broadcast that may come later: from
        // 16 on that the key is refused, and before that it has dropped it
        val refused = hadKey && e.problem == Problem.NOT_REACHED && withTimeoutOrNull(BROADCAST) {
            combine(bond.refused, bond.state) { refused, state -> refused || state == BondState.NONE }.first { it }
        } == true
        if (refused) LinkException(Problem.KEY_REFUSED, "${e.message}, key missing", e) else e
    }
    if (!mayPair || !hadKey || failure.problem != Problem.KEY_REFUSED || !bond.remove(mayAsk = true)) throw failure
    withTimeoutOrNull(REMOVAL) { bond.state.first { it == BondState.NONE } } ?: throw failure
    return once()
}

private val BROADCAST = 1.seconds
private val REMOVAL = 5.seconds

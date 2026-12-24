// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.protocol

import com.squareup.wire.ProtoAdapter
import janus.companion.v1.ErrorDetail
import janus.companion.v1.HelloRequest
import janus.companion.v1.Limits
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One session over one [transport], for either side: requests out and in, events out and in, and
 * flow control. The two sides differ only in who says Hello. Until it is answered the first limits
 * hold, and nothing but Hello gets an answer.
 *
 * It lives in its own job under [parent] and ends with the transport, with a CLOSE from either
 * side, or with [parent].
 *
 * [limits] is what this side announces. [onEvent] gets the events that come, in order and before any
 * later message is looked at. While it suspends, the other side gets no credit and slows down. It
 * must not wait for an answer of the same session, which would come later.
 */
class Connection(
    private val transport: Transport,
    parent: CoroutineScope,
    private val limits: Limits,
    private val table: ServiceTable = ServiceTable(),
    private val onEvent: suspend (IncomingEvent) -> Unit = {},
) {
    private val job = SupervisorJob(parent.coroutineContext.job)
    private val scope = CoroutineScope(parent.coroutineContext + job)

    // Guards everything up to `over`. Nothing suspends inside
    private val lock = Any()
    private val sender = PacketSender()
    private val receiver = PacketReceiver()
    private val waiting = mutableMapOf<Int, Waiter>()
    private var lastId = 0

    /** The numbers of the other side's requests that have no answer yet. */
    private val serving = mutableSetOf<Int>()
    private var agreed = false
    private var announcing = false
    private var credit: ByteArray? = null
    private var closing: Closing? = null
    private var over: SessionEnd? = null

    private val ending = CompletableDeferred<SessionEnd>()

    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** How the session ended, once it has. */
    val ended: Deferred<SessionEnd> get() = ending

    init {
        job.invokeOnCompletion { end(SessionEnd.Lost(it)) }
        scope.launch { read() }
        scope.launch { write() }
    }

    /**
     * Hello is answered: from the next message on the other side's limits hold for what goes out and
     * our own for what comes in. Throws a [Violation] if theirs are impossible.
     *
     * [announce] is for the side that asked. A CREDIT with its first, small window may have crossed the
     * response, and would hold the other side to that window until half of the new one is used up,
     * which then never happens. Another CREDIT right away puts it straight. The side that answers owes
     * one at once if its new window is so small that what came for Hello already fills half of it.
     */
    internal fun agree(theirs: Limits?, announce: Boolean = false) {
        if (!theirs.areValid()) throw Violation(CloseReason.PROTOCOL)
        synchronized(lock) {
            sender.window = theirs.window
            sender.maxMessage = theirs.max_message.unsigned()
            receiver.window = limits.window
            receiver.maxMessage = limits.max_message
            agreed = true
            announcing = announce
            if (!announce) receiver.credit()?.let { credit = it }
        }
    }

    /**
     * Ask, and wait for the answer. Throws a [SessionException]. [onAnswer] gets the answer before
     * any later message is looked at, under the same rule as events.
     */
    suspend fun <Q : Any, A : Any> ask(
        method: Method<Q, A>,
        request: Q,
        onAnswer: suspend (A) -> Unit = {},
    ): A {
        val answer = CompletableDeferred<A>()
        val waiter = Waiter(method) { message ->
            val value = message.payload.takeIf { message.status == Status.OK }
                ?.let(method.response::decodeOrNull)
            when {
                message.status != Status.OK -> answer.completeExceptionally(message.refusal())

                value == null -> answer.completeExceptionally(BadAnswerException(method))

                else -> {
                    onAnswer(value)
                    answer.complete(value)
                }
            }
        }
        val payload = method.request.encode(request)
        val id = synchronized(lock) {
            closing?.let { throw SessionEndedException(SessionEnd.Closed(it.reason, byPeer = false)) }
            over?.let { throw SessionEndedException(it) }
            if (Message.HEADER + payload.size > sender.maxMessage) {
                throw RefusedException(Status.TOO_LONG, "request")
            }
            val id = freeId()
            waiting[id] = waiter
            val message = Message(Kind.REQUEST, method.service, method.number, id, payload)
            sender.queue(method.channel, message.encode())
            id
        }
        wake.trySend(Unit)
        try {
            return withTimeoutOrNull(method.timeout) {
                select {
                    answer.onAwait { it }
                    ending.onAwait { throw SessionEndedException(it) }
                }
            } ?: throw NoAnswerException(method)
        } finally {
            synchronized(lock) { waiting.remove(id, waiter) }
        }
    }

    /** Tell the other side something. Nothing happens if the session is over. */
    fun <T : Any> tell(event: Event<T>, value: T) {
        val message = Message(Kind.EVENT, event.service, event.number, 0, event.payload.encode(value))
        send(0, message)
    }

    /**
     * End the session and the connection, telling the other side why. What was said before goes out
     * first as far as there is credit for it. Returns when it is done.
     */
    suspend fun close(reason: CloseReason = CloseReason.DONE) {
        startClosing(Closing(reason, atOnce = false))
        ending.join()
    }

    private fun startClosing(how: Closing) {
        synchronized(lock) {
            if (closing != null) return
            closing = how
        }
        wake.trySend(Unit)
        // A transport that does not take the packet any more must not keep the session
        scope.launch {
            delay(CLOSE_TIMEOUT)
            end(SessionEnd.Closed(how.reason, byPeer = false))
        }
    }

    private fun end(how: SessionEnd) {
        val end = synchronized(lock) {
            if (over != null) return
            waiting.clear()
            // A connection that went away while this side was closing it was not lost
            val reason = closing?.reason?.takeIf { how is SessionEnd.Lost }
            (if (reason == null) how else SessionEnd.Closed(reason, byPeer = false)).also { over = it }
        }
        ending.complete(end)
        transport.close()
        job.cancel()
    }

    private suspend fun read() {
        val end = try {
            transport.incoming.collect(::receive)
            SessionEnd.Lost(null)
        } catch (e: Violation) {
            startClosing(Closing(e.reason, atOnce = true))
            return
        } catch (e: PeerClosed) {
            SessionEnd.Closed(e.reason, byPeer = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SessionEnd.Lost(e)
        }
        end(end)
    }

    private suspend fun receive(bytes: ByteArray) {
        when (val packet = parsePacket(bytes)) {
            is Packet.Close -> throw PeerClosed(packet.reason)

            is Packet.Credit -> synchronized(lock) { sender.credit(packet) }

            is Packet.Data -> {
                val whole = synchronized(lock) { receiver.data(packet) }
                if (whole != null) dispatch(whole.channel, whole.message)
                // Only now is this side done with the packet
                synchronized(lock) {
                    receiver.credit(now = announcing)?.let { credit = it }
                    announcing = false
                }
            }
        }
        wake.trySend(Unit)
    }

    private suspend fun dispatch(channel: Int, bytes: ByteArray) {
        val message = Message.decode(bytes) ?: return
        when (message.kind) {
            Kind.REQUEST -> serve(channel, message)
            Kind.RESPONSE -> answered(message)
            Kind.EVENT -> onEvent(IncomingEvent(message))
        }
    }

    private suspend fun answered(message: Message) {
        val waiter = synchronized(lock) {
            waiting[message.id]?.takeIf {
                it.method.service == message.service && it.method.number == message.method
            }?.also { waiting.remove(message.id) }
        }
        waiter?.answered(message)
    }

    private fun serve(channel: Int, request: Message) {
        val hello = request.service == CoreService.ID && request.method == CoreService.HELLO.number
        val served = table.methods[request.service to request.method]
        val refusal = synchronized(lock) {
            when {
                request.id == 0 -> Status.INVALID
                !agreed && !hello -> Status.NOT_READY
                request.id in serving -> Status.INVALID
                served == null -> Status.UNKNOWN
                agreed && hello -> Status.INVALID
                serving.size >= limits.max_requests -> Status.BUSY
                else -> null.also { serving += request.id }
            }
        }
        if (refusal != null || served == null) {
            respond(channel, request, refusal ?: Status.UNKNOWN)
            return
        }
        // Undispatched, so that two requests take effect in the order in which they came
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                answer(channel, request, served)
            } finally {
                synchronized(lock) { serving -= request.id }
            }
        }
    }

    private suspend fun <Q : Any, A : Any> answer(
        channel: Int,
        request: Message,
        served: ServiceTable.Served<Q, A>,
    ) {
        val method = served.method
        val asked = method.request.decodeOrNull(request.payload)?.takeIf(method.accepts)
        if (asked == null) {
            respond(channel, request, Status.INVALID)
            return
        }
        try {
            val payload = method.response.encode(served.answer(asked))
            respond(channel, request, Status.OK, payload) {
                if (asked is HelloRequest) agree(asked.limits)
            }
        } catch (e: RefusedException) {
            val detail = e.detail?.let { ErrorDetail.ADAPTER.encode(ErrorDetail(it.cutTo(63))) }
            respond(channel, request, e.status, detail ?: Message.NOTHING)
        }
    }

    private fun respond(
        channel: Int,
        to: Message,
        status: Status,
        payload: ByteArray = Message.NOTHING,
        onSent: () -> Unit = {},
    ) {
        val message = Message(Kind.RESPONSE, to.service, to.method, to.id, payload, status)
        send(channel, message, onSent)
    }

    private fun send(channel: Int, message: Message, onSent: () -> Unit = {}) {
        synchronized(lock) {
            if (over != null || closing != null) return
            when {
                Message.HEADER + message.payload.size <= sender.maxMessage ->
                    sender.queue(channel, message.encode(), onSent)

                message.kind == Kind.RESPONSE ->
                    sender.queue(channel, message.refused(Status.TOO_LONG).encode())

                else -> error("an event longer than the other side takes")
            }
        }
        wake.trySend(Unit)
    }

    private suspend fun write() {
        while (true) {
            var last: Closing? = null
            val packet = synchronized(lock) {
                val how = closing
                val next = if (how?.atOnce == true) {
                    null
                } else {
                    credit?.also { credit = null } ?: sender.next(transport.packetSize)
                }
                next ?: how?.let {
                    last = it
                    closePacket(it.reason)
                }
            }
            if (packet == null) {
                wake.receive()
                continue
            }
            try {
                transport.send(packet)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                end(SessionEnd.Lost(e))
                return
            }
            last?.let {
                end(SessionEnd.Closed(it.reason, byPeer = false))
                return
            }
        }
    }

    private fun freeId(): Int {
        do lastId = lastId % 0xffff + 1 while (lastId in waiting)
        return lastId
    }

    private class Waiter(
        val method: Method<*, *>,
        val answered: suspend (Message) -> Unit,
    )

    private class Closing(
        val reason: CloseReason,
        /** The other side broke a rule and is not told anything else any more. */
        val atOnce: Boolean,
    )

    private class PeerClosed(val reason: CloseReason) : Exception()

    private companion object {
        /** The CLOSE of a dying connection is not worth more. */
        val CLOSE_TIMEOUT = 2.seconds
    }
}

/** An event as it came. [read] gives its value if it is the one asked for. */
class IncomingEvent internal constructor(private val message: Message) {
    /** Null if it is another event, or if it does not decode. */
    fun <T : Any> read(event: Event<T>): T? =
        if (message.service == event.service && message.method == event.number) {
            event.payload.decodeOrNull(message.payload)
        } else {
            null
        }
}

internal fun <T : Any> ProtoAdapter<T>.decodeOrNull(payload: ByteArray): T? =
    try {
        decode(payload)
    } catch (_: IOException) {
        null
    }

private fun Message.refusal(): RefusedException {
    val detail = ErrorDetail.ADAPTER.decodeOrNull(payload)?.message
    return RefusedException(status, detail?.ifEmpty { null })
}

private fun Message.refused(status: Status) = Message(kind, service, method, id, status = status)

/** A uint32 above 2^31 arrives as a negative number. As a limit it means "any". */
private fun Int.unsigned() = if (this < 0) Int.MAX_VALUE else this

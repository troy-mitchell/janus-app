// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.protocol

import janus.companion.v1.HelloRequest
import janus.companion.v1.HelloResponse
import janus.companion.v1.Limits
import janus.companion.v1.PhoneInfo
import janus.companion.v1.ServiceInfo
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedSendChannelException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Two ends of a pipe in memory. */
internal class TestLink(size: Int = 64) {
    private val a = Channel<ByteArray>(Channel.UNLIMITED)
    private val b = Channel<ByteArray>(Channel.UNLIMITED)
    val phone = End(a, b, size)
    val watch = End(b, a, size)

    fun lose(cause: Throwable? = IOException("gone")) {
        a.close(cause)
        b.close(cause)
    }

    inner class End(
        private val from: Channel<ByteArray>,
        private val to: Channel<ByteArray>,
        override var packetSize: Int,
    ) : Transport {
        var closed = false
            private set

        /** While set, [send] does not return: a radio that is stuck. */
        var stuck = false

        override val incoming: Flow<ByteArray> = from.receiveAsFlow()

        override suspend fun send(packet: ByteArray) {
            check(packet.size <= packetSize) { "a packet of ${packet.size}" }
            if (stuck) awaitCancellation()
            to.send(packet)
        }

        override fun close() {
            closed = true
            to.close()
            from.close()
        }
    }
}

/** A side made by hand of the two layers, which can do what [Connection] never would. */
internal class HandPeer(private val end: TestLink.End, scope: CoroutineScope) {
    val sender = PacketSender()
    val receiver = PacketReceiver()
    val messages = Channel<Message>(Channel.UNLIMITED)
    val closed = Channel<CloseReason>(Channel.UNLIMITED)
    var credits = 0
        private set

    /** While false the other side gets no credit. */
    var crediting = true

    init {
        scope.launch {
            whileOpen {
                end.incoming.collect { bytes ->
                    when (val packet = parsePacket(bytes)) {
                        is Packet.Data -> receiver.data(packet)?.let {
                            messages.send(checkNotNull(Message.decode(it.message)))
                        }

                        is Packet.Credit -> {
                            credits++
                            sender.credit(packet)
                            flush()
                        }

                        is Packet.Close -> closed.send(packet.reason)
                    }
                    if (crediting) receiver.credit()?.let { end.send(it) }
                }
            }
            closed.close()
        }
    }

    suspend fun send(message: Message, channel: Int = 0) = sendRaw(message.encode(), channel)

    suspend fun sendRaw(message: ByteArray, channel: Int = 0) {
        sender.queue(channel, message)
        flush()
    }

    private suspend fun flush() {
        while (true) end.send(sender.next(end.packetSize) ?: return)
    }

    suspend fun sendPacket(packet: ByteArray) = end.send(packet)

    /** Answer the phone's Hello as a watch does. */
    suspend fun answerHello(
        major: Int = 1,
        limits: Limits? = LIMITS,
        services: List<Int> = listOf(1, 2, 3, 4),
    ): HelloRequest {
        val request = messages.receive()
        val response = HelloResponse(
            major = major,
            limits = limits,
            services = services.map { ServiceInfo(id = it, version = 1, features = 1) },
        )
        send(request.answer(HelloResponse.ADAPTER.encode(response)))
        val hello = HelloRequest.ADAPTER.decode(request.payload)
        hello.limits?.let {
            sender.window = it.window
            sender.maxMessage = it.max_message
        }
        limits?.let {
            receiver.window = it.window
            receiver.maxMessage = if (it.max_message < 0) Int.MAX_VALUE else it.max_message
        }
        return hello
    }

    companion object {
        val LIMITS = Limits(max_message = 2048, window = 8, max_requests = 2)
    }
}

/** What a test's own side does, until the connection is gone. */
internal suspend fun whileOpen(block: suspend () -> Unit) {
    try {
        block()
    } catch (_: IOException) {
        // Lost
    } catch (_: ClosedSendChannelException) {
        // Closed by the other side
    }
}

internal fun Message.answer(payload: ByteArray = Message.NOTHING, status: Status = Status.OK) =
    Message(Kind.RESPONSE, service, method, id, payload, status)

internal val PHONE = PhoneInfo(name = "Test", app = "Janus", app_version = "1")

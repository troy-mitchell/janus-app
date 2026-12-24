// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.fakes

import io.github.troymitchell.janus.model.LinkException
import io.github.troymitchell.janus.model.PacketPipe
import io.github.troymitchell.janus.model.Problem
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedSendChannelException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** A link in memory: two ends that keep the order of packets, and an accident on request. */
class FakeLink(packetSize: Int = 244) {
    private val toPhone = Channel<ByteArray>(Channel.UNLIMITED)
    private val toWatch = Channel<ByteArray>(Channel.UNLIMITED)
    private val left = AtomicInteger(Int.MAX_VALUE)

    val phone: PacketPipe = End(toPhone, toWatch, packetSize)
    val watch: PacketPipe = End(toWatch, toPhone, packetSize)

    /** Packets that were sent, both ways. */
    val packets = AtomicInteger()

    /** Lose the link after this many more packets, both ways counted. */
    fun loseAfter(packets: Int) {
        left.set(packets)
        if (packets == 0) lose()
    }

    fun lose(problem: Problem = Problem.NOT_REACHED) {
        val gone = LinkException(problem, "the link is lost")
        toPhone.close(gone)
        toWatch.close(gone)
    }

    private inner class End(
        private val from: Channel<ByteArray>,
        private val to: Channel<ByteArray>,
        override val packetSize: Int,
    ) : PacketPipe {
        override val incoming: Flow<ByteArray> = from.receiveAsFlow()

        override suspend fun send(packet: ByteArray) {
            check(packet.size in 1..packetSize) { "a packet of ${packet.size}" }
            try {
                to.send(packet)
            } catch (e: ClosedSendChannelException) {
                throw LinkException(Problem.NOT_REACHED, "the link is closed", e)
            }
            packets.incrementAndGet()
            if (left.decrementAndGet() == 0) lose()
        }

        override fun close() {
            toPhone.close()
            toWatch.close()
        }
    }
}

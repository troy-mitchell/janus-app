// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.protocol

import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PacketsTest {
    @Test
    fun `random messages arrive whole and in order at every packet size`() {
        for (size in 20..512) {
            val random = Random(size)
            val sender = PacketSender()
            val receiver = PacketReceiver()
            val limit = random.nextInt(1024, 5000)
            sender.maxMessage = limit
            receiver.maxMessage = limit
            receiver.window = random.nextInt(1, 128)
            sender.window = receiver.window
            val sent = List(2) { mutableListOf<ByteArray>() }
            val received = List(2) { mutableListOf<ByteArray>() }
            repeat(12) {
                val channel = random.nextInt(2)
                val length = when (random.nextInt(4)) {
                    // The edges: nothing, exactly one packet, and the longest
                    0 -> 0

                    1 -> size - 6

                    2 -> limit

                    else -> random.nextInt(limit + 1)
                }
                val message = random.nextBytes(length)
                sent[channel] += message
                sender.queue(channel, message)
                pump(sender, receiver, size, received, random.nextInt(1, 40))
            }
            pump(sender, receiver, size, received, Int.MAX_VALUE)
            for (channel in 0..1) {
                assertEquals("size $size", sent[channel].map { it.hex() }, received[channel].map { it.hex() })
            }
        }
    }

    /** Move up to [count] packets, with the credit that comes back. Checks the window on the way. */
    private fun pump(
        sender: PacketSender,
        receiver: PacketReceiver,
        size: Int,
        received: List<MutableList<ByteArray>>,
        count: Int,
    ) {
        var left = count
        while (left > 0) {
            // As a real link does it: several packets are on their way before the first is credited
            val flying = generateSequence { if (left-- > 0) sender.next(size) else null }.toList()
            assertTrue(flying.size <= receiver.window)
            if (flying.isEmpty()) return
            for (packet in flying) {
                assertTrue(packet.size <= size)
                receiver.data(parsePacket(packet) as Packet.Data)?.let { received[it.channel] += it.message }
                receiver.credit()?.let { sender.credit(parsePacket(it) as Packet.Credit) }
            }
        }
    }

    @Test
    fun `random bytes are refused and nothing else happens`() {
        val random = Random(1)
        repeat(200_000) {
            val receiver = PacketReceiver()
            val sender = PacketSender()
            try {
                while (true) {
                    when (val packet = parsePacket(random.nextBytes(random.nextInt(24)))) {
                        is Packet.Data -> receiver.data(packet)?.let { Message.decode(it.message) }
                        is Packet.Credit -> sender.credit(packet)
                        is Packet.Close -> break
                    }
                }
            } catch (_: Violation) {
                // The only thing that may be thrown
            }
        }
    }

    @Test
    fun `a stream with one bit turned never delivers more than was sent`() {
        val random = Random(2)
        repeat(20_000) {
            val sender = PacketSender().apply { window = 127 }
            val messages = List(3) { random.nextBytes(random.nextInt(60)) }
            messages.forEach { sender.queue(random.nextInt(2), it) }
            val packets = generateSequence { sender.next(20) }.toMutableList()
            val turned = random.nextInt(packets.size)
            val bit = random.nextInt(packets[turned].size * 8)
            packets[turned][bit / 8] = (packets[turned][bit / 8].toInt() xor (1 shl (bit % 8))).toByte()
            val receiver = PacketReceiver().apply { window = 127 }
            var received = 0
            try {
                for (packet in packets) {
                    val data = parsePacket(packet) as? Packet.Data ?: continue
                    receiver.data(data)?.let { received++ }
                }
            } catch (_: Violation) {
                // Found out
            }
            assertTrue(received <= messages.size)
        }
    }

    @Test
    fun `a length above the limit is refused before the message comes`() {
        val huge = byteArrayOf(0x20, 0, -1, -1, -1, 0x7f)
        assertEquals(CloseReason.TOO_LONG, closeOf { PacketReceiver().data(parsePacket(huge) as Packet.Data) })
        val negative = byteArrayOf(0x20, 0, -1, -1, -1, -1)
        assertEquals(CloseReason.TOO_LONG, closeOf { PacketReceiver().data(parsePacket(negative) as Packet.Data) })
    }

    @Test
    fun `the packet size may grow in the middle of a message`() {
        val sender = PacketSender()
        val receiver = PacketReceiver()
        val message = Random(3).nextBytes(300)
        sender.queue(0, message)
        receiver.data(parsePacket(sender.next(20)!!) as Packet.Data)
        val second = sender.next(512)!!
        assertEquals(2 + 300 - 14, second.size)
        assertArrayEquals(message, receiver.data(parsePacket(second) as Packet.Data)!!.message)
    }

    @Test
    fun `a message longer than the other side takes is not queued`() {
        assertThrows(IllegalArgumentException::class.java) { PacketSender().queue(0, ByteArray(1025)) }
    }

    @Test
    fun `credit counts on when the numbers wrap`() {
        val sender = PacketSender().apply { window = 1 }
        repeat(701) { sender.queue(0, ByteArray(8)) }
        repeat(700) {
            assertNotNull(sender.next(20))
            assertNull(sender.next(20))
            sender.credit(Packet.Credit(it and 0xff, 1))
        }
    }

    private fun closeOf(block: () -> Unit) = assertThrows(Violation::class.java, block).reason
}

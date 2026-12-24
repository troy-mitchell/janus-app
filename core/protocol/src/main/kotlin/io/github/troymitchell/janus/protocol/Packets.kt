// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.protocol

/*
 * The packet layer: spec/protocol.md, "Packets". Two state machines without a clock, a thread or a
 * transport. Connection owns one of each and the lock around them.
 */

internal const val FIRST_WINDOW = 4
internal const val FIRST_MAX_MESSAGE = 1024
internal const val MAX_WINDOW = 127

/** The least a transport has to carry: an MTU of 23 less 3. */
internal const val MIN_PACKET = 20

private const val CHANNELS = 2
private const val HEAD = 2
private const val LENGTH = 4
private const val KIND_DATA = 0
private const val KIND_CREDIT = 1
private const val KIND_CLOSE = 2
private const val START = 0x20
private const val END = 0x10
private const val CHANNEL = 0x0f

/** The other side broke a rule of the protocol. The session closes with [reason]. */
internal class Violation(val reason: CloseReason) : Exception("violation: $reason")

internal sealed interface Packet {
    class Data(
        val start: Boolean,
        val end: Boolean,
        val channel: Int,
        val sequence: Int,
        val payload: ByteArray,
    ) : Packet

    class Credit(val sequence: Int, val window: Int) : Packet

    class Close(val reason: CloseReason) : Packet
}

internal fun parsePacket(bytes: ByteArray): Packet {
    if (bytes.size < HEAD) throw Violation(CloseReason.PROTOCOL)
    val control = bytes[0].toInt() and 0xff
    val sequence = bytes[1].toInt() and 0xff
    val kind = control shr 6
    if (kind == KIND_DATA) {
        return Packet.Data(
            start = control and START != 0,
            end = control and END != 0,
            channel = control and CHANNEL,
            sequence = sequence,
            payload = bytes.copyOfRange(HEAD, bytes.size),
        )
    }
    // Bytes after the first are from a later version and ignored
    if (control and 0x3f != 0 || bytes.size == HEAD) throw Violation(CloseReason.PROTOCOL)
    val value = bytes[HEAD].toInt() and 0xff
    return when (kind) {
        KIND_CREDIT -> Packet.Credit(sequence, value)
        KIND_CLOSE -> Packet.Close(CloseReason.of(value))
        else -> throw Violation(CloseReason.PROTOCOL)
    }
}

internal fun closePacket(reason: CloseReason) =
    byteArrayOf((KIND_CLOSE shl 6).toByte(), 0, reason.code.toByte())

/** The way out: messages queued by channel, cut into packets as the window allows. */
internal class PacketSender {
    /** The longest message the other side takes. */
    var maxMessage = FIRST_MAX_MESSAGE

    /** How many DATA packets the other side lets be on their way. */
    var window = FIRST_WINDOW

    // Counted from the session's start and not modulo 256, so that they compare
    private var sent = 0L
    private var credited = 0L
    private val queues = List(CHANNELS) { ArrayDeque<Outgoing>() }

    private class Outgoing(val message: ByteArray, val onSent: () -> Unit) {
        var started = false
        var offset = 0
        val left get() = message.size - offset
    }

    /** [onSent] runs when the last packet of the message is handed out by [next]. */
    fun queue(channel: Int, message: ByteArray, onSent: () -> Unit = {}) {
        require(message.size <= maxMessage) { "longer than the other side takes" }
        queues[channel].addLast(Outgoing(message, onSent))
    }

    /** The next packet that may go now, or null. The lowest channel goes first at every packet. */
    fun next(packetSize: Int): ByteArray? {
        if (sent - credited >= window) return null
        val channel = queues.indexOfFirst { it.isNotEmpty() }
        if (channel < 0) return null
        val out = queues[channel].first()
        val start = !out.started
        val room = maxOf(packetSize, MIN_PACKET) - HEAD - if (start) LENGTH else 0
        val size = minOf(room, out.left)
        val end = size == out.left
        val packet = ByteArray(HEAD + (if (start) LENGTH else 0) + size)
        packet[0] = ((if (start) START else 0) or (if (end) END else 0) or channel).toByte()
        packet[1] = sent.toByte()
        if (start) packet.putInt(HEAD, out.message.size)
        out.message.copyInto(packet, packet.size - size, out.offset, out.offset + size)
        out.started = true
        out.offset += size
        sent++
        if (end) {
            queues[channel].removeFirst()
            out.onSent()
        }
        return packet
    }

    fun credit(credit: Packet.Credit) {
        if (credit.window !in 1..MAX_WINDOW) throw Violation(CloseReason.PROTOCOL)
        // Which packet it names: the newest of the last 256 that has this number
        val newest = sent - 1
        val named = newest - ((newest - credit.sequence) and 0xff)
        if (named < credited - 1) throw Violation(CloseReason.SEQUENCE)
        credited = named + 1
        window = credit.window
    }
}

/** The way in: messages put together from packets, and the credit due for them. */
internal class PacketReceiver(first: Int = 0) {
    /** What was announced to the other side. */
    var maxMessage = FIRST_MAX_MESSAGE
    var window = FIRST_WINDOW

    private var next = first
    private var uncredited = 0
    private val partial = arrayOfNulls<Incoming>(CHANNELS)

    class Whole(val channel: Int, val message: ByteArray)

    private class Incoming(size: Int) {
        val message = ByteArray(size)
        var filled = 0
    }

    /** Take a packet over. Returns the message that it completes, or null. */
    fun data(packet: Packet.Data): Whole? {
        val channel = packet.channel
        if (channel >= CHANNELS) throw Violation(CloseReason.PROTOCOL)
        if (packet.sequence != next) throw Violation(CloseReason.SEQUENCE)
        next = (next + 1) and 0xff
        uncredited++
        val from: Int
        if (packet.start) {
            if (partial[channel] != null || packet.payload.size < LENGTH) {
                throw Violation(CloseReason.PROTOCOL)
            }
            val length = packet.payload.getInt(0)
            // Taken as unsigned. Checked before anything is allocated
            if (length !in 0..maxMessage) throw Violation(CloseReason.TOO_LONG)
            partial[channel] = Incoming(length)
            from = LENGTH
        } else {
            if (packet.payload.isEmpty()) throw Violation(CloseReason.PROTOCOL)
            from = 0
        }
        val into = partial[channel] ?: throw Violation(CloseReason.PROTOCOL)
        val size = packet.payload.size - from
        if (size > into.message.size - into.filled) throw Violation(CloseReason.PROTOCOL)
        packet.payload.copyInto(into.message, into.filled, from)
        into.filled += size
        if (!packet.end) return null
        if (into.filled != into.message.size) throw Violation(CloseReason.PROTOCOL)
        partial[channel] = null
        return Whole(channel, into.message)
    }

    /**
     * The CREDIT that is due once everything received has been dealt with, or null. Half a window is
     * the latest the specification allows, and later is cheaper: one packet back for several. With
     * [now] it is sent in any case, to announce the window.
     */
    fun credit(now: Boolean = false): ByteArray? {
        if (!now && uncredited < (window + 1) / 2) return null
        uncredited = 0
        return byteArrayOf((KIND_CREDIT shl 6).toByte(), (next - 1).toByte(), window.toByte())
    }
}

private fun ByteArray.putInt(at: Int, value: Int) {
    for (i in 0 until 4) this[at + i] = (value shr (8 * i)).toByte()
}

private fun ByteArray.getInt(at: Int): Int =
    (0 until 4).fold(0) { value, i -> value or ((this[at + i].toInt() and 0xff) shl (8 * i)) }

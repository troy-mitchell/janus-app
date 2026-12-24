// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.protocol

/** The answer to a request, in one word. */
enum class Status(internal val code: Int) {
    OK(0),

    /** No such service or method. */
    UNKNOWN(1),

    /** The payload does not decode, or a value is out of range. Nothing was changed. */
    INVALID(2),

    /** Before Hello, or there is no value yet. */
    NOT_READY(3),

    /** Too many requests, or the same thing is under way. */
    BUSY(4),

    /** The response would be longer than the asking side takes. */
    TOO_LONG(5),

    /** The other side's user or policy does not allow it. */
    DENIED(6),

    /** It was tried and did not work. */
    FAILED(7),

    /** The item asked for does not exist. */
    NOT_FOUND(8),
    ;

    internal companion object {
        /** One of a later version counts as [FAILED]. */
        fun of(code: Int) = entries.firstOrNull { it.code == code } ?: FAILED
    }
}

internal enum class Kind(val code: Int) {
    REQUEST(0),
    RESPONSE(1),
    EVENT(2),
}

/** A whole message: its header and a payload that nobody has looked at yet. */
internal class Message(
    val kind: Kind,
    val service: Int,
    val method: Int,
    val id: Int,
    val payload: ByteArray = NOTHING,
    val status: Status = Status.OK,
) {
    fun encode(): ByteArray {
        val bytes = ByteArray(HEADER + payload.size)
        bytes[0] = kind.code.toByte()
        bytes[1] = status.code.toByte()
        bytes.putShort(2, service)
        bytes.putShort(4, method)
        bytes.putShort(6, id)
        payload.copyInto(bytes, HEADER)
        return bytes
    }

    companion object {
        const val HEADER = 8
        val NOTHING = ByteArray(0)

        /** Null for a kind of a later version, which a receiver ignores. */
        fun decode(bytes: ByteArray): Message? {
            if (bytes.size < HEADER) throw Violation(CloseReason.PROTOCOL)
            val kind = Kind.entries.firstOrNull { it.code == bytes[0].toInt() } ?: return null
            return Message(
                kind = kind,
                service = bytes.getShort(2),
                method = bytes.getShort(4),
                id = bytes.getShort(6),
                payload = bytes.copyOfRange(HEADER, bytes.size),
                status = Status.of(bytes[1].toInt() and 0xff),
            )
        }
    }
}

private fun ByteArray.putShort(at: Int, value: Int) {
    this[at] = value.toByte()
    this[at + 1] = (value shr 8).toByte()
}

private fun ByteArray.getShort(at: Int): Int =
    (this[at].toInt() and 0xff) or ((this[at + 1].toInt() and 0xff) shl 8)

/**
 * The longest beginning of this text that is at most [bytes] long in UTF-8, cut between characters.
 * The schemas limit every text this way.
 */
fun String.cutTo(bytes: Int): String {
    var size = 0
    var at = 0
    while (at < length) {
        val point = codePointAt(at)
        size += when {
            point < 0x80 -> 1

            // Half a surrogate pair is sent as "?"
            point in 0xd800..0xdfff -> 1

            point < 0x800 -> 2

            point < 0x10000 -> 3

            else -> 4
        }
        if (size > bytes) break
        at += Character.charCount(point)
    }
    return substring(0, at)
}

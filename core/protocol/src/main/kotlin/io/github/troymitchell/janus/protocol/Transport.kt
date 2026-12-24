// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.protocol

import kotlinx.coroutines.flow.Flow

/** What carries a session: anything that keeps the order of packets and loses none. */
interface Transport {
    /** The longest packet [send] takes, at least 20. One learned later holds from the next packet on. */
    val packetSize: Int

    /** The packets that come. Its end, or its failure, is the end of the connection. */
    val incoming: Flow<ByteArray>

    /** Returns once the next packet may be sent. Throws if the connection is gone. */
    suspend fun send(packet: ByteArray)

    fun close()
}

/** Why a session was closed. */
enum class CloseReason(internal val code: Int) {
    /** On purpose. */
    DONE(0),

    /** A malformed packet or header. */
    PROTOCOL(1),

    /** A missing packet or an impossible credit. */
    SEQUENCE(2),

    /** A message above the announced size. */
    TOO_LONG(3),

    /** No common major version. */
    VERSION(4),

    /** No Hello in time. */
    NO_HELLO(5),

    /** The link is not encrypted and authenticated. */
    SECURITY(6),

    /** The watch's user removed this phone. */
    FORGOTTEN(7),

    /** The watch restarts and will be back. */
    RESTART(8),

    /** The receiver ran out of a resource. */
    OVERLOAD(9),
    ;

    internal companion object {
        /** One of a later version counts as [DONE]. */
        fun of(code: Int) = entries.firstOrNull { it.code == code } ?: DONE
    }
}

/** How a session ended. */
sealed interface SessionEnd {
    /** One side closed it, and [byPeer] tells which. */
    data class Closed(val reason: CloseReason, val byPeer: Boolean) : SessionEnd

    /** The connection went away under it. */
    data class Lost(val cause: Throwable?) : SessionEnd
}

/** What can go wrong with a request. */
sealed class SessionException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** The session is over. Nothing more comes of it. */
class SessionEndedException(val end: SessionEnd) :
    SessionException("session ended: $end", (end as? SessionEnd.Lost)?.cause)

/** The other side answered, but not with [Status.OK]. [detail] is for a log, never for a user. */
class RefusedException(val status: Status, val detail: String? = null) :
    SessionException("$status${detail?.let { ": $it" }.orEmpty()}")

/** No answer in time. */
class NoAnswerException internal constructor(method: Method<*, *>) :
    SessionException("no answer from ${method.service}.${method.number}")

/** An answer whose payload does not decode. */
class BadAnswerException internal constructor(method: Method<*, *>) :
    SessionException("bad answer from ${method.service}.${method.number}")

/** The other side speaks only another major version, [theirs]. Null if it did not say which. */
class VersionException(val theirs: Int?) : SessionException("speaks version ${theirs ?: "unknown"}")

// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.protocol

import janus.companion.v1.DeviceInfo
import janus.companion.v1.HelloRequest
import janus.companion.v1.HelloResponse
import janus.companion.v1.Limits
import janus.companion.v1.PhoneInfo
import janus.companion.v1.ServiceInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** The phone's side of a session, after Hello. */
class PhoneSession private constructor(
    private val connection: Connection,
    hello: HelloResponse,
) {
    val device: DeviceInfo = hello.device ?: DeviceInfo()
    private val services = hello.services.associateBy(ServiceInfo::id)

    // More would be answered with BUSY. They wait here instead
    private val turns = Semaphore(hello.limits?.max_requests?.takeIf { it in 1..MAX_TURNS } ?: MAX_TURNS)

    val ended: Deferred<SessionEnd> get() = connection.ended

    /** The watch answers requests for this service, with all optional parts of [features]. */
    fun serves(service: Int, features: Int = 0): Boolean =
        service == CoreService.ID || services[service]?.let { it.features and features == features } ?: false

    /**
     * Ask the watch. Throws a [SessionException], among them [Status.UNKNOWN] without a word on the
     * radio if the watch does not have the service. See [Connection.ask] for [onAnswer].
     */
    suspend fun <Q : Any, A : Any> ask(
        method: Method<Q, A>,
        request: Q,
        onAnswer: suspend (A) -> Unit = {},
    ): A {
        if (!serves(method.service)) throw RefusedException(Status.UNKNOWN, "not served")
        return turns.withPermit { connection.ask(method, request, onAnswer) }
    }

    suspend fun close(reason: CloseReason = CloseReason.DONE) = connection.close(reason)

    companion object {
        /** More at once is never of use, whatever the watch allows. */
        private const val MAX_TURNS = 16

        /**
         * What this side takes. A page of history of 4096 bytes is a week of an active user. The window
         * keeps a fast link busy between two connection events and stays far below what Android's
         * buffers for notifications hold.
         */
        private val LIMITS = Limits(max_message = 4096, window = 32, max_requests = 4)

        /**
         * Say Hello over an open transport. The session lives in [scope], and [transport] is closed
         * with it, also if this throws a [SessionException].
         */
        suspend fun open(
            transport: Transport,
            scope: CoroutineScope,
            phone: PhoneInfo,
            services: List<ServiceInfo>,
            table: ServiceTable,
            onEvent: suspend (IncomingEvent) -> Unit,
        ): PhoneSession {
            val connection = Connection(transport, scope, LIMITS, table, onEvent)
            val request = HelloRequest(
                major = PROTOCOL_MAJOR,
                minor = PROTOCOL_MINOR,
                limits = LIMITS,
                phone = phone,
                services = services,
            )
            var theirs: Int? = null
            var opened = false
            try {
                val response = connection.ask(CoreService.HELLO, request) {
                    theirs = it.major
                    if (it.major != PROTOCOL_MAJOR) throw Violation(CloseReason.VERSION)
                    connection.agree(it.limits, announce = true)
                }
                opened = true
                return PhoneSession(connection, response)
            } catch (e: SessionEndedException) {
                if ((e.end as? SessionEnd.Closed)?.reason == CloseReason.VERSION) {
                    throw VersionException(theirs)
                }
                throw e
            } finally {
                if (!opened) withContext(NonCancellable) { connection.close() }
            }
        }
    }
}

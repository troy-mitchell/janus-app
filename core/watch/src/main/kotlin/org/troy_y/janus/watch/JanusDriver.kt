// SPDX-License-Identifier: GPL-3.0-only
package org.troy_y.janus.watch

import janus.companion.v1.PhoneInfo
import janus.companion.v1.Platform
import janus.companion.v1.ServiceInfo
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.CoroutineScope
import org.troy_y.janus.model.LinkException
import org.troy_y.janus.model.PacketPipe
import org.troy_y.janus.model.WatchDriver
import org.troy_y.janus.model.WatchEvent
import org.troy_y.janus.model.WatchId
import org.troy_y.janus.model.WatchSession
import org.troy_y.janus.protocol.PROTOCOL_MAJOR
import org.troy_y.janus.protocol.PhoneService
import org.troy_y.janus.protocol.PhoneSession
import org.troy_y.janus.protocol.RefusedException
import org.troy_y.janus.protocol.ServiceTable
import org.troy_y.janus.protocol.SessionException
import org.troy_y.janus.protocol.Status
import org.troy_y.janus.protocol.Transport
import org.troy_y.janus.protocol.cutTo

/** What the watch is told of this phone. */
data class PhoneIdentity(val name: String, val app: String, val appVersion: String)

/**
 * Watches with JanusOS. Sessions live in [scope]. [mayRing] says whether the phone may make a sound
 * now. If not, the watch hears at once that it is no use to wait for one.
 */
class JanusDriver(
    private val scope: CoroutineScope,
    private val phone: PhoneIdentity,
    private val mayRing: () -> Boolean,
) : WatchDriver {
    override suspend fun open(pipe: PacketPipe, id: WatchId): WatchSession {
        val hearing = Hearing()
        val table = ServiceTable {
            on(PhoneService.RING) {
                if (it.duration_s > 0 && !mayRing()) throw RefusedException(Status.DENIED, "silent")
                hearing.told.send(WatchEvent.RingPhone(it.duration_s.seconds.toJavaDuration()))
            }
        }
        val session = try {
            PhoneSession.open(
                transport = PipeTransport(pipe),
                scope = scope,
                phone = PhoneInfo(
                    platform = Platform.PLATFORM_ANDROID,
                    name = phone.name.cutTo(31),
                    app = phone.app.cutTo(23),
                    app_version = phone.appVersion.cutTo(23),
                ),
                services = listOf(ServiceInfo(id = PhoneService.ID, version = 1)),
                table = table,
                onEvent = hearing::hear,
            )
        } catch (e: SessionException) {
            throw e.toLinkException()
        }
        return JanusSession(id, session, hearing, scope)
    }

    companion object {
        /** The one major version of the protocol that this app speaks. */
        const val MAJOR = PROTOCOL_MAJOR
    }
}

private class PipeTransport(private val pipe: PacketPipe) : Transport {
    override val packetSize get() = pipe.packetSize
    override val incoming get() = pipe.incoming

    /** Throws a [LinkException], which comes back as the cause of the session's end. */
    override suspend fun send(packet: ByteArray) = pipe.send(packet)

    override fun close() = pipe.close()
}

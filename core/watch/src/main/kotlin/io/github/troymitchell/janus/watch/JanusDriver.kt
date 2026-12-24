// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.watch

import io.github.troymitchell.janus.model.LinkException
import io.github.troymitchell.janus.model.PacketPipe
import io.github.troymitchell.janus.model.WatchDriver
import io.github.troymitchell.janus.model.WatchEvent
import io.github.troymitchell.janus.model.WatchId
import io.github.troymitchell.janus.model.WatchSession
import io.github.troymitchell.janus.protocol.PROTOCOL_MAJOR
import io.github.troymitchell.janus.protocol.PhoneService
import io.github.troymitchell.janus.protocol.PhoneSession
import io.github.troymitchell.janus.protocol.RefusedException
import io.github.troymitchell.janus.protocol.ServiceTable
import io.github.troymitchell.janus.protocol.SessionException
import io.github.troymitchell.janus.protocol.Status
import io.github.troymitchell.janus.protocol.Transport
import io.github.troymitchell.janus.protocol.cutTo
import janus.companion.v1.PhoneInfo
import janus.companion.v1.Platform
import janus.companion.v1.ServiceInfo
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.CoroutineScope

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

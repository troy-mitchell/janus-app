// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the app needs of Bluetooth, and nothing of what Bluetooth is. platform:bluetooth implements
 * it on Android, testing:fakes in memory. Which service a watch offers and how packets travel is
 * the radio's business; what is in a packet is not.
 */
interface Radio {
    val state: StateFlow<RadioState>

    /** Watches that advertise the companion service. Looks while collected. */
    fun nearby(): Flow<List<FoundWatch>>

    /** Wait until this watch advertises the companion service. Gentle on the battery. */
    suspend fun awaitNearby(id: WatchId)

    /**
     * Connect and get ready to exchange packets, pairing first if the watch does not know this
     * phone and [mayPair]. Throws a [LinkException].
     */
    suspend fun open(id: WatchId, mayPair: Boolean, onPairing: () -> Unit = {}): PacketPipe

    /** Drop the key. Not an error if there is none. */
    suspend fun unpair(id: WatchId)
}

/** An open, encrypted way to a watch that keeps the order of packets and loses none. */
interface PacketPipe {
    /** The longest packet that [send] takes. May grow. */
    val packetSize: Int

    /** What came, until the pipe closes: then it ends, or fails with a [LinkException]. */
    val incoming: Flow<ByteArray>

    /** Returns once the packet is on its way. Throws a [LinkException]. */
    suspend fun send(packet: ByteArray)

    fun close()
}

class LinkException(val problem: Problem, message: String, cause: Throwable? = null) :
    Exception(message, cause)

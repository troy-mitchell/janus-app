// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.bluetooth

import kotlinx.coroutines.flow.StateFlow

/*
 * The edge to Android: what GattLink needs of a BluetoothGatt and of a bond, without their types. The
 * implementations hold no logic, as nothing there can be tested without a radio.
 */

/** Starts operations of one connection. Each answers with a [GattSignal]. */
internal interface GattCalls {
    /** All of these return false if the system did not even begin. */
    fun requestMtu(size: Int): Boolean

    fun discoverServices(): Boolean

    fun readInfo(): Boolean

    fun subscribe(): Boolean

    fun write(packet: ByteArray): WriteStart

    /** Answers with [GattSignal.Disconnected]. */
    fun disconnect()

    /** Give the connection back to the system. Nothing answers after it. */
    fun close()
}

internal enum class WriteStart {
    STARTED,

    /** The system has not got over the one before. */
    BUSY,
    FAILED,
}

/** What the system says of a connection, on any thread. A status is one of ATT, 0 for success. */
internal sealed interface GattSignal {
    data object Connected : GattSignal

    /** [status] is one of HCI here, or one that Android has made up. */
    data class Disconnected(val status: Int) : GattSignal

    data class Mtu(val size: Int, val status: Int) : GattSignal

    data class Services(val companion: Boolean, val status: Int) : GattSignal

    class Info(val value: ByteArray, val status: Int) : GattSignal

    data class Subscribed(val status: Int) : GattSignal

    data class Written(val status: Int) : GattSignal

    class Notified(val packet: ByteArray) : GattSignal
}

internal enum class BondState { NONE, BONDING, BONDED }

/** The key that this phone and one watch have in common, or not. */
internal interface Bond {
    val state: StateFlow<BondState>

    /** The system found out that the watch does not have the key (Android 16 and newer). */
    val refused: StateFlow<Boolean>

    /** Begin to pair. The system asks the user. False if it did not begin. */
    fun create(): Boolean

    /**
     * Forget the key. False if this app may not. With [mayAsk] the system may ask the user for the
     * right to do it.
     */
    suspend fun remove(mayAsk: Boolean): Boolean
}

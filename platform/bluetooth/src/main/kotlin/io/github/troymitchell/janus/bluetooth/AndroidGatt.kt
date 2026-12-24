// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast

/** [GattCalls] on a real [BluetoothGatt]. The connection begins at once. */
@SuppressLint("MissingPermission")
internal class AndroidGatt(
    context: Context,
    device: BluetoothDevice,
    private val signal: (GattSignal) -> Unit,
) : GattCalls {
    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> signal(GattSignal.Connected)
                BluetoothProfile.STATE_DISCONNECTED -> signal(GattSignal.Disconnected(status))
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) =
            signal(GattSignal.Mtu(mtu, status))

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) =
            signal(GattSignal.Services(inbox != null && outbox != null && info != null, status))

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) = signal(GattSignal.Info(value, status))

        @Deprecated("Android 12 calls this one")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (!NEW) signal(GattSignal.Info(characteristic.valueBefore13(), status))
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) =
            signal(GattSignal.Subscribed(status))

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) = signal(GattSignal.Written(status))

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) = signal(GattSignal.Notified(value))

        @Deprecated("Android 12 calls this one")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            if (!NEW) signal(GattSignal.Notified(characteristic.valueBefore13()))
        }
    }

    /**
     * Not `autoConnect`: the watch was just seen, and that way is slow. The call with settings is new
     * in 17 and has nothing that is needed here. This one works everywhere.
     */
    @Suppress("DEPRECATION")
    private val gatt: BluetoothGatt? =
        device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)

    private val service get() = gatt?.getService(CompanionService.SERVICE)
    private val info get() = service?.getCharacteristic(CompanionService.INFO)
    private val inbox get() = service?.getCharacteristic(CompanionService.INBOX)
    private val outbox get() = service?.getCharacteristic(CompanionService.OUTBOX)

    /** The user may take the permission back at any moment. Then nothing begins any more. */
    private inline fun allowed(start: (BluetoothGatt) -> Boolean): Boolean = try {
        gatt?.let(start) ?: false
    } catch (_: SecurityException) {
        false
    }

    override fun requestMtu(size: Int) = allowed { it.requestMtu(size) }

    override fun discoverServices() = allowed { it.discoverServices() }

    override fun readInfo() = allowed { gatt -> info?.let(gatt::readCharacteristic) ?: false }

    override fun subscribe() = allowed { gatt ->
        val outbox = outbox
        val configuration = outbox?.getDescriptor(CompanionService.CONFIGURATION)
        val on = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        when {
            configuration == null || !gatt.setCharacteristicNotification(outbox, true) -> false
            NEW -> gatt.writeDescriptor(configuration, on) == BluetoothStatusCodes.SUCCESS
            else -> gatt.writeBefore13(configuration, on)
        }
    }

    override fun write(packet: ByteArray): WriteStart {
        var start = WriteStart.FAILED
        allowed { gatt ->
            val inbox = inbox ?: return@allowed false
            val type = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            start = if (NEW) {
                when (gatt.writeCharacteristic(inbox, packet, type)) {
                    BluetoothStatusCodes.SUCCESS -> WriteStart.STARTED
                    BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY -> WriteStart.BUSY
                    else -> WriteStart.FAILED
                }
            } else {
                // It does not say why. A refusal of a connection that lives is a busy one
                if (gatt.writeBefore13(inbox, packet, type)) WriteStart.STARTED else WriteStart.BUSY
            }
            true
        }
        return start
    }

    override fun disconnect() {
        allowed {
            it.disconnect()
            true
        }
    }

    override fun close() {
        allowed {
            it.close()
            true
        }
    }

    private companion object {
        /** Until 12L a value was in the characteristic, where the next one could overwrite it. */
        @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
        val NEW = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    }
}

@Suppress("DEPRECATION")
private fun BluetoothGattCharacteristic.valueBefore13(): ByteArray = value?.copyOf() ?: ByteArray(0)

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private fun BluetoothGatt.writeBefore13(descriptor: BluetoothGattDescriptor, value: ByteArray): Boolean {
    descriptor.value = value
    return writeDescriptor(descriptor)
}

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private fun BluetoothGatt.writeBefore13(
    characteristic: BluetoothGattCharacteristic,
    value: ByteArray,
    type: Int,
): Boolean {
    characteristic.writeType = type
    characteristic.value = value
    return writeCharacteristic(characteristic)
}

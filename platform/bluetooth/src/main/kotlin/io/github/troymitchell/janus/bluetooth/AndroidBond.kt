// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanFilter
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.os.Build
import android.os.ParcelUuid
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Shows a dialog that the system has prepared for this app. That needs an activity. */
fun interface SystemDialogs {
    /** Returns when it is gone. False if the user said no, or if nobody looks at the app. */
    suspend fun show(dialog: IntentSender): Boolean
}

/** [Bond] with a real device. Listens to the system from its making until [close]. */
@SuppressLint("MissingPermission")
internal class AndroidBond(
    private val context: Context,
    private val device: BluetoothDevice,
    private val dialogs: SystemDialogs,
) : Bond, AutoCloseable {
    private val states = MutableStateFlow(BondState.NONE)
    private val refusals = MutableStateFlow(false)
    override val state = states.asStateFlow()
    override val refused = refusals.asStateFlow()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val of = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            if (of?.address != device.address) return
            when (intent.action) {
                KEY_MISSING -> refusals.value = true

                else -> {
                    val state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    states.value = state.toBondState()
                }
            }
        }
    }

    init {
        val filter = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED).apply { addAction(KEY_MISSING) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        states.value = device.bondState.toBondState()
    }

    override fun create(): Boolean {
        refusals.value = false
        return device.createBond()
    }

    /**
     * Up to Android 15 this is not needed after a refusal: the system drops a key that the watch
     * refuses. From 16 on it keeps it, and an app may remove it only for a device that is associated
     * with it in the system's companion device manager. That costs the user one more dialog, so it is
     * done when there is a key to replace, and not at the first pairing.
     */
    override suspend fun remove(mayAsk: Boolean): Boolean {
        if (device.bondState == BluetoothDevice.BOND_NONE) return true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return false
        val manager = context.getSystemService(CompanionDeviceManager::class.java) ?: return false
        val mine = manager.association() ?: (if (mayAsk) associate(manager) else null) ?: return false
        return manager.removeBond(mine.id)
    }

    /** The app gives back what [remove] had asked the user for. */
    fun leave() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return
        val manager = context.getSystemService(CompanionDeviceManager::class.java) ?: return
        manager.association()?.let { manager.disassociate(it.id) }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun CompanionDeviceManager.association() = myAssociations.firstOrNull(::isMine)

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun isMine(association: AssociationInfo) =
        association.deviceMacAddress?.toString().equals(device.address, ignoreCase = true)

    /**
     * The system looks for watches by itself and lets the user choose one. It cannot be told which: a
     * filter for an address would have to say of which kind it is, and an app may not.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun associate(manager: CompanionDeviceManager): AssociationInfo? {
        val service = ScanFilter.Builder().setServiceUuid(ParcelUuid(CompanionService.SERVICE)).build()
        val request = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothLeDeviceFilter.Builder().setScanFilter(service).build())
            .build()
        val results = Channel<AssociationInfo?>(Channel.UNLIMITED)
        val prepared = Channel<IntentSender?>(Channel.UNLIMITED)
        val callback = object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) {
                prepared.trySend(intentSender)
            }

            override fun onAssociationCreated(associationInfo: AssociationInfo) {
                results.trySend(associationInfo)
            }

            override fun onFailure(error: CharSequence?) {
                prepared.trySend(null)
                results.trySend(null)
            }
        }
        manager.associate(request, Runnable::run, callback)
        val dialog = prepared.receive() ?: return null
        if (!dialogs.show(dialog)) return null
        val chosen = results.receive() ?: return null
        if (isMine(chosen)) return chosen
        // Another watch nearby
        manager.disassociate(chosen.id)
        return null
    }

    override fun close() = context.unregisterReceiver(receiver)

    private companion object {
        /** [BluetoothDevice.ACTION_KEY_MISSING], which is new in 16. */
        const val KEY_MISSING = "android.bluetooth.device.action.KEY_MISSING"
    }
}

private fun Int.toBondState() = when (this) {
    BluetoothDevice.BOND_BONDED -> BondState.BONDED
    BluetoothDevice.BOND_BONDING -> BondState.BONDING
    else -> BondState.NONE
}

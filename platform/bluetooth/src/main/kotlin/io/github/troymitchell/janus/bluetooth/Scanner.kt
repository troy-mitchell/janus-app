// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.os.ParcelUuid
import io.github.troymitchell.janus.model.LinkException
import io.github.troymitchell.janus.model.Problem
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withTimeoutOrNull

/** The system's scanner, set to look for the companion service. */
internal interface Scanner {
    /** Asked with a [callback] that has a scan already, the system fails with "already started". */
    fun start(settings: ScanSettings, callback: ScanCallback)

    /** Not an error if there is no such scan. */
    fun stop(callback: ScanCallback)
}

@SuppressLint("MissingPermission")
internal class AndroidScanner(private val adapter: BluetoothAdapter?) : Scanner {
    private val service = ScanFilter.Builder().setServiceUuid(ParcelUuid(CompanionService.SERVICE)).build()

    override fun start(settings: ScanSettings, callback: ScanCallback) {
        val scanner = adapter?.bluetoothLeScanner ?: throw LinkException(Problem.NOT_REACHED, "Bluetooth is off")
        scanner.startScan(listOf(service), settings, callback)
    }

    override fun stop(callback: ScanCallback) {
        try {
            adapter?.bluetoothLeScanner?.stopScan(callback)
        } catch (_: SecurityException) {
            // The permission is gone, and the scan with it
        } catch (_: IllegalStateException) {
            // Bluetooth is off, and the scan with it
        }
    }
}

/**
 * What advertises the companion service, for as long as it is collected. Fails with a [LinkException].
 *
 * The system refuses an app that has begun five scans in half a minute, and does not tell it. So this
 * asks again until something proves that the scan runs: a result, or the answer that it was started
 * already. To count the scans here instead would fail after a restart of the process.
 */
internal fun Scanner.results(settings: ScanSettings): Flow<ScanResult> = callbackFlow {
    // It runs, or it has failed. Either way there is nothing left to ask
    val answered = CompletableDeferred<Unit>()
    val callback = object : ScanCallback() {
        override fun onScanResult(type: Int, result: ScanResult) {
            answered.complete(Unit)
            trySend(result)
        }

        override fun onBatchScanResults(results: List<ScanResult>) =
            results.forEach { onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, it) }

        override fun onScanFailed(error: Int) {
            if (error != SCAN_FAILED_ALREADY_STARTED) {
                close(LinkException(Problem.NOT_REACHED, "scan failed, error $error"))
            }
            answered.complete(Unit)
        }
    }
    // One coroutine starts and stops: nothing can ask again behind the back of the end
    try {
        do {
            start(settings, callback)
        } while (withTimeoutOrNull(AGAIN) { answered.await() } == null)
        awaitClose()
    } finally {
        stop(callback)
    }
}.buffer(Channel.UNLIMITED)

/** Five times this is the half minute in which the system counts. */
internal val AGAIN = 6.seconds

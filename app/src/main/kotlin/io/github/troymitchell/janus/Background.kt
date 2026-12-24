// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.WatchCenter
import io.github.troymitchell.janus.model.WatchSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Starts [WatchService] when there is something for it to do. The service ends by itself. */
internal class Background(private val context: Context, private val graph: Graph) {
    fun attend(scope: CoroutineScope) {
        scope.launch { serviceWanted(graph.center).collect { if (it) start() } }
    }

    /**
     * Nothing happens if there is nothing to do or it runs already. In the background Android may
     * refuse: then this is called again when the user opens the app.
     */
    fun start() {
        if (!serviceWanted(graph.center.watch.value, graph.center.radio.value)) return
        try {
            ContextCompat.startForegroundService(context, Intent(context, WatchService::class.java))
        } catch (_: ForegroundServiceStartNotAllowedException) {
            Log.i(TAG, "not allowed to start in the background now")
        }
    }
}

/**
 * Without the permission Android stops the app if it starts a service for a connected device. With
 * Bluetooth off the service goes on: nobody else would notice that it is on again.
 */
internal fun serviceWanted(watch: WatchSnapshot?, radio: RadioState) =
    watch != null && watch.link != LinkState.Off && (radio == RadioState.READY || radio == RadioState.OFF)

internal fun serviceWanted(center: WatchCenter): Flow<Boolean> =
    combine(center.watch, center.radio, ::serviceWanted).distinctUntilChanged()

// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The phone was started, or the app was updated. For a moment Android allows to start the service. */
internal class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.janus
        val pending = goAsync()
        app.scope.launch {
            try {
                // Android waits ten seconds for a receiver
                withTimeoutOrNull(8.seconds) { app.graph.awaitReady() }
                app.background.start()
            } finally {
                pending.finish()
            }
        }
    }
}

/** The buttons in the notifications. */
internal class ButtonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val center = context.janus.graph.center
        when (intent.action) {
            disconnect(context) -> center.keepConnected(false)
            stopRinging(context) -> center.stopRinging()
        }
    }

    companion object {
        // With the id of the app: a debug build beside the release has actions of its own
        fun disconnect(context: Context) = "${context.packageName}.DISCONNECT"

        fun stopRinging(context: Context) = "${context.packageName}.STOP_RINGING"
    }
}

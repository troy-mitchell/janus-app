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
            DISCONNECT -> center.keepConnected(false)
            STOP_RINGING -> center.stopRinging()
        }
    }

    companion object {
        const val DISCONNECT = "io.github.troymitchell.janus.DISCONNECT"
        const val STOP_RINGING = "io.github.troymitchell.janus.STOP_RINGING"
    }
}

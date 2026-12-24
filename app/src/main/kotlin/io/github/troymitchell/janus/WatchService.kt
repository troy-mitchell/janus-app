// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Keeps the process alive while a connection is wanted, and tells the user so. The connection itself
 * is not here: it lives in the graph, and nothing changes for it when Android ends this service.
 */
internal class WatchService : LifecycleService() {
    private val center get() = janus.graph.center
    private val wanted get() = serviceWanted(center.watch.value, center.radio.value)
    private val status get() = Status.of(center.watch.value, center.radio.value)
    private var newest = 0

    override fun onCreate() {
        super.onCreate()
        // At once: Android gives a few seconds from the start to here
        if (!enterForeground()) return stopSelf()
        lifecycleScope.launch {
            combine(center.watch, center.radio, Status::of).distinctUntilChanged().collect { show() }
        }
        lifecycleScope.launch {
            janus.graph.awaitReady()
            // Not stopSelf(): a start that is on its way would end with this one
            serviceWanted(center).collect { if (!it) stopSelfResult(newest) }
        }
    }

    /**
     * Android starts a service again that it had ended for want of memory, and may not allow it to
     * come to the foreground then. The user may also have taken the permission back meanwhile.
     */
    private fun enterForeground(): Boolean = try {
        ServiceCompat.startForeground(
            this,
            Notifications.STATUS,
            statusNotification(this, status),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        true
    } catch (_: ForegroundServiceStartNotAllowedException) {
        Log.i(TAG, "not allowed to go on in the background now")
        false
    } catch (_: SecurityException) {
        Log.i(TAG, "not allowed to use nearby devices any more")
        false
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        newest = startId
        lifecycleScope.launch {
            janus.graph.awaitReady()
            if (!wanted) stopSelfResult(startId)
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // The language may be another one
        createChannels(this)
        show()
    }

    private fun show() = post(this, Notifications.STATUS, statusNotification(this, status))
}

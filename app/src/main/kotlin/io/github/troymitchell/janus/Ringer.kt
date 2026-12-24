// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import androidx.core.app.NotificationManagerCompat
import io.github.troymitchell.janus.model.WatchCenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What is heard and felt. */
internal interface Alarm {
    fun start()

    fun stop()
}

/**
 * The phone rings because its owner looks for it, as loud as an alarm. It never changes a volume and
 * never breaks "do not disturb": whoever set these had a reason, and the watch is told.
 */
internal class Ringer(private val context: Context, private val alarm: Alarm) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    /** Whether anybody could hear it. */
    fun mayRing(): Boolean = audio.getStreamVolume(AudioManager.STREAM_ALARM) > 0 &&
        letsAlarmsThrough(notifications.currentInterruptionFilter) { notifications.consolidatedNotificationPolicy }

    /** While the app is [visible], a whole screen of it has the way to stop, and no notification covers it. */
    fun attend(center: WatchCenter, visible: Flow<Boolean>, scope: CoroutineScope) {
        val rings = center.ringUntil.map { it != null }
        scope.launch {
            rings.changes().collect { if (it) alarm.start() else alarm.stop() }
        }
        scope.launch {
            rings.combine(visible) { rings, visible -> rings && !visible }.changes().collect {
                if (it) {
                    post(context, Notifications.RING, ringNotification(context, center.watch.value?.identity?.name))
                } else {
                    NotificationManagerCompat.from(context).cancel(Notifications.RING)
                }
            }
        }
    }

    /** Nothing before the first true. */
    private fun Flow<Boolean>.changes() = distinctUntilChanged().dropWhile { !it }
}

/** What "do not disturb" is set to. [policy] only counts while it lets some things through. */
internal fun letsAlarmsThrough(filter: Int, policy: () -> NotificationManager.Policy) = when (filter) {
    NotificationManager.INTERRUPTION_FILTER_NONE -> false

    NotificationManager.INTERRUPTION_FILTER_PRIORITY ->
        policy().priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS != 0

    else -> true
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.WatchSnapshot
import io.github.troymitchell.janus.screens.R as Marks
import java.text.NumberFormat

internal object Notifications {
    const val STATUS = 1
    const val RING = 2
    const val STATUS_CHANNEL = "connection"
    const val RING_CHANNEL = "ring"
}

/** What the status notification says. Nothing about health: it shows on a locked phone. */
internal data class Status(val watch: String?, @param:StringRes val text: Int, val battery: Int? = null) {
    companion object {
        fun of(watch: WatchSnapshot?, radio: RadioState): Status {
            val text = when {
                radio != RadioState.READY -> R.string.status_bluetooth_off

                else -> when (watch?.link) {
                    is LinkState.Connected -> R.string.status_connected
                    LinkState.Connecting -> R.string.status_connecting
                    is LinkState.Blocked -> R.string.status_blocked
                    is LinkState.Searching, LinkState.Off, null -> R.string.status_searching
                }
            }
            val battery = watch?.battery?.percent?.takeIf { text == R.string.status_connected }
            return Status(watch?.identity?.name, text, battery)
        }
    }
}

internal fun createChannels(context: Context) {
    fun channel(id: String, importance: Int, @StringRes name: Int, @StringRes about: Int) =
        NotificationChannelCompat.Builder(id, importance)
            .setName(context.getString(name))
            .setDescription(context.getString(about))
            .setShowBadge(false)
            // The ringing makes its own sound, as an alarm. The status never makes any
            .setSound(null, null)
            .setVibrationEnabled(false)
            .build()
    NotificationManagerCompat.from(context).createNotificationChannelsCompat(
        listOf(
            channel(
                Notifications.STATUS_CHANNEL,
                NotificationManagerCompat.IMPORTANCE_LOW,
                R.string.status_channel,
                R.string.status_channel_about,
            ),
            // High: it comes up over whatever is open
            channel(
                Notifications.RING_CHANNEL,
                NotificationManagerCompat.IMPORTANCE_HIGH,
                R.string.phone_ring_channel,
                R.string.phone_ring_channel_about,
            ),
        ),
    )
}

internal fun statusNotification(context: Context, status: Status): Notification {
    val said = context.getString(status.text)
    val locale = context.resources.configuration.locales[0]
    val text = status.battery?.let {
        context.getString(R.string.status_battery, said, NumberFormat.getPercentInstance(locale).format(it / 100.0))
    } ?: said
    return NotificationCompat.Builder(context, Notifications.STATUS_CHANNEL)
        .setSmallIcon(Marks.drawable.janus_mark)
        .setContentTitle(status.watch ?: context.getString(R.string.app_name))
        .setContentText(text)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setContentIntent(openApp(context))
        .addAction(
            0,
            context.getString(R.string.status_disconnect),
            button(context, ButtonReceiver.disconnect(context)),
        )
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setShowWhen(false)
        .build()
}

/** To swipe it away also says that the phone is found. */
internal fun ringNotification(context: Context, watch: String?): Notification {
    val stop = button(context, ButtonReceiver.stopRinging(context))
    return NotificationCompat.Builder(context, Notifications.RING_CHANNEL)
        .setSmallIcon(Marks.drawable.janus_mark)
        .setContentTitle(context.getString(R.string.phone_ring_title))
        .setContentText(context.getString(R.string.phone_ring_text, watch ?: context.getString(R.string.app_name)))
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setPriority(NotificationCompat.PRIORITY_MAX)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setContentIntent(openApp(context))
        .addAction(0, context.getString(R.string.phone_ring_stop), stop)
        .setDeleteIntent(stop)
        .setShowWhen(false)
        .build()
}

/** Not at all if the user does not want notifications. Everything else works without them. */
@SuppressLint("InlinedApi") // Before Android 13 ContextCompat looks at the switch in the settings instead
internal fun post(context: Context, id: Int, notification: Notification) {
    val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
    if (allowed == PackageManager.PERMISSION_GRANTED) NotificationManagerCompat.from(context).notify(id, notification)
}

private fun openApp(context: Context) = PendingIntent.getActivity(
    context,
    0,
    // As the launcher does it: the app comes back as it was left
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setClass(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE,
)

private fun button(context: Context, action: String) = PendingIntent.getBroadcast(
    context,
    0,
    Intent(action).setClass(context, ButtonReceiver::class.java),
    PendingIntent.FLAG_IMMUTABLE,
)

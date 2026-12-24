// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.media.AudioManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.troymitchell.janus.fakes.PlayWatchCenter
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = PlayApplication::class)
class RingerTest {
    private class Heard : Alarm {
        val calls = mutableListOf<String>()

        override fun start() {
            calls += "start"
        }

        override fun stop() {
            calls += "stop"
        }
    }

    private val heard = Heard()
    private val ringer = Ringer(app, heard)
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val audio = app.getSystemService(AudioManager::class.java)
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val shown get() = shadowOf(notifications).getNotification(Notifications.RING)

    @After
    fun end() = scope.cancel()

    private fun ring() {
        ringer.attend(app.play, flowOf(false), scope)
        app.play.ringUntil.value = Instant.now().plusSeconds(30)
    }

    @Test
    fun `it rings, shows a way to stop it, and is quiet after that`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.show("connected")
        ring()
        assertEquals(listOf("start"), heard.calls)
        assertEquals(Notification.CATEGORY_ALARM, shown.category)
        val text = shown.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertEquals("Janus is looking for this phone.", text)
        val channel = notifications.getNotificationChannel(shown.channelId)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        shown.actions.single().actionIntent.send()
        idle()
        assertNull(app.play.ringUntil.value)
        assertEquals(listOf("start", "stop"), heard.calls)
        assertNull(shown)
    }

    @Test
    fun `swiped away is found`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ring()
        shown.deleteIntent.send()
        idle()
        assertEquals(listOf("start", "stop"), heard.calls)
    }

    @Test
    fun `the open app has a screen for it, and no notification over that`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val visible = MutableStateFlow(true)
        // Not that of the application, whose own ringer listens to it as well
        val play = PlayWatchCenter()
        ringer.attend(play, visible, scope)
        play.ringUntil.value = Instant.now().plusSeconds(30)
        assertEquals(listOf("start"), heard.calls)
        assertNull(shown)
        visible.value = false
        assertEquals(Notification.CATEGORY_ALARM, shown.category)
        visible.value = true
        assertNull(shown)
        assertEquals("it goes on all the while", listOf("start"), heard.calls)
    }

    @Test
    fun `it rings without the permission to notify`() {
        ring()
        assertEquals(listOf("start"), heard.calls)
        assertNull(shown)
    }

    @Test
    fun `a watch that asks again does not start a second tone`() {
        ring()
        app.play.ringUntil.value = Instant.now().plusSeconds(60)
        assertEquals(listOf("start"), heard.calls)
    }

    @Test
    fun `nothing is touched before the first ring`() {
        ringer.attend(app.play, flowOf(false), scope)
        assertEquals(emptyList<String>(), heard.calls)
    }

    @Test
    fun `an alarm that is turned down stays down`() {
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 3, 0)
        assertTrue(ringer.mayRing())
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
        assertFalse(ringer.mayRing())
    }

    @Test
    fun `do not disturb is respected, unless it lets alarms through`() {
        fun through(filter: Int, categories: Int = 0) =
            letsAlarmsThrough(filter) { NotificationManager.Policy(categories, 0, 0) }
        assertTrue(through(NotificationManager.INTERRUPTION_FILTER_ALL))
        assertTrue(through(NotificationManager.INTERRUPTION_FILTER_ALARMS))
        assertFalse(through(NotificationManager.INTERRUPTION_FILTER_NONE))
        assertFalse(through(NotificationManager.INTERRUPTION_FILTER_PRIORITY))
        val alarms = NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS
        assertTrue(through(NotificationManager.INTERRUPTION_FILTER_PRIORITY, alarms))
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 3, 0)
        notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
        assertFalse(ringer.mayRing())
    }
}

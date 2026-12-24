// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.troymitchell.janus.fakes.PlayWatchCenter
import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.RadioState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = PlayApplication::class)
class ServiceTest {
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val shown get() = shadowOf(notifications).getNotification(Notifications.STATUS)
    private val Notification.title get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private val Notification.text get() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    @Before
    fun allow() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    /** The service that was asked for, or null. */
    private fun started(): Intent? = shadowOf(app).nextStartedService

    private fun run(): ServiceController<WatchService> =
        Robolectric.buildService(WatchService::class.java, Intent()).create().startCommand(0, 1).also { idle() }

    private val ServiceController<WatchService>.stopped get() = shadowOf(get()).isStoppedBySelf

    @Test
    fun `it starts with a watch, not without one`() {
        assertNull(started())
        app.show("searching")
        assertEquals(WatchService::class.java.name, started()?.component?.className)
        assertNull("once is enough", started())
    }

    @Test
    fun `it does not start for a watch that the user has disconnected`() {
        app.show("off")
        assertNull(started())
        app.play.keepConnected(true)
        assertNotNull(started())
    }

    @Test
    fun `without the permission a start would end the app, so there is none`() {
        app.play.radio.value = RadioState.NOT_ALLOWED
        app.play.watch.value = PlayWatchCenter().watch.value
        assertNull(started())
        app.play.radio.value = RadioState.READY
        assertNotNull(started())
    }

    @Test
    fun `it is a service for a connected device and says how the watch is`() {
        app.show("connected")
        val service = run().get()
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE, service.foregroundServiceType)
        assertEquals("Janus", shadowOf(service).lastForegroundNotification.title)
        assertEquals("Connected, battery 76%", shadowOf(service).lastForegroundNotification.text)
        app.play.watch.value = app.play.watch.value?.copy(link = LinkState.Connecting)
        idle()
        assertEquals("Connecting", shown.text)
        app.play.radio.value = RadioState.OFF
        idle()
        assertEquals("Bluetooth is off", shown.text)
    }

    @Test
    @Config(qualifiers = "zh-rCN")
    fun `it speaks Chinese`() {
        app.show("connected")
        assertEquals("已连接，电量 76%", shadowOf(run().get()).lastForegroundNotification.text)
    }

    @Test
    fun `another language changes what is shown`() {
        app.show("connected")
        val service = run()
        RuntimeEnvironment.setQualifiers("+zh-rCN")
        service.get().onConfigurationChanged(app.resources.configuration)
        assertEquals("已连接，电量 76%", shown.text)
        assertEquals("连接", notifications.getNotificationChannel(Notifications.STATUS_CHANNEL).name)
    }

    @Test
    fun `the button disconnects, and the service ends`() {
        app.show("connected")
        app.ready.complete(Unit)
        val service = run()
        assertFalse(service.stopped)
        shadowOf(service.get()).lastForegroundNotification.actions.single().actionIntent.send()
        idle()
        assertEquals(LinkState.Off, app.play.watch.value?.link)
        assertTrue(service.stopped)
    }

    @Test
    fun `started again by the system it waits for the store before it gives up`() {
        val service = run()
        assertFalse("nothing was read yet", service.stopped)
        app.ready.complete(Unit)
        idle()
        assertTrue(service.stopped)
    }

    @Test
    fun `it starts with the phone and after an update, once the store was read`() {
        app.show("searching")
        assertNotNull("the process has begun", started())
        for (action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) {
            app.sendBroadcast(Intent(action).setPackage(app.packageName))
            idle()
            assertNull("$action, nothing was read yet", started())
        }
        app.ready.complete(Unit)
        assertNotNull(started())
        assertNotNull(started())
    }

    @Test
    fun `a stranger's intent does not start it`() {
        app.show("connected")
        app.ready.complete(Unit)
        assertNotNull(started())
        app.sendBroadcast(Intent("somebody.else").setClass(app, StartReceiver::class.java))
        idle()
        assertNull(started())
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.troymitchell.janus.fakes.PlayScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith

/** The app on a device or an emulator, with a play watch. It needs no radio and no permission. */
@RunWith(AndroidJUnit4::class)
class DemoTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun demo(state: String) = Intent(context, MainActivity::class.java)
        .putExtra("demo", true)
        .putExtra("state", state)

    private fun allowed(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    @Test
    fun everySceneStartsAndStays() {
        for (state in PlayScene.named.keys) {
            ActivityScenario.launch<MainActivity>(demo(state)).use { activity ->
                instrumentation.waitForIdleSync()
                assertEquals(state, Lifecycle.State.RESUMED, activity.state)
            }
        }
    }

    @Test
    fun aTurnedPhoneKeepsTheSameWatch() {
        ActivityScenario.launch<MainActivity>(demo("connected")).use { activity ->
            var before: Graph? = null
            activity.onActivity { before = it.shown }
            activity.recreate()
            activity.onActivity { assertTrue(before === it.shown) }
        }
    }

    @Test
    fun noDialogAppearsByItself() {
        assumeFalse("already allowed on this device", allowed(Manifest.permission.BLUETOOTH_SCAN))
        ActivityScenario.launch<MainActivity>(demo("connected")).use {
            val dialog = UiDevice.getInstance(instrumentation).wait(Until.hasObject(By.pkg(DIALOGS)), 2_000)
            assertFalse(dialog == true)
        }
    }

    @Test
    fun theServiceIsForAConnectedDevice() {
        val service = context.packageManager.getServiceInfo(ComponentName(context, WatchService::class.java), 0)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE, service.foregroundServiceType)
        assertFalse(service.exported)
    }

    @Test
    fun itAsksTheRealDoNotDisturb() {
        // Robolectric has no such policy. Here it matters that Android answers without a permission
        val notifications = context.getSystemService(NotificationManager::class.java)
        assertNotNull(notifications.consolidatedNotificationPolicy)
        val audible = context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) > 0
        val filter = notifications.currentInterruptionFilter
        if (filter == NotificationManager.INTERRUPTION_FILTER_ALL) assertEquals(audible, context.janus.ringer.mayRing())
    }

    private companion object {
        const val DIALOGS = "com.google.android.permissioncontroller"
    }
}

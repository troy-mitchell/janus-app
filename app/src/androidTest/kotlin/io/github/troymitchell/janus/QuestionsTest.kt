// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.lifecycle.lifecycleScope
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.troymitchell.janus.bluetooth.AndroidRadio
import io.github.troymitchell.janus.screens.BluetoothAccess.Answer
import java.util.regex.Pattern
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The questions as Android really asks them. One long test: what it shows depends on every answer
 * before. It needs a fresh installation, as `connectedDebugAndroidTest` makes one.
 */
@RunWith(AndroidJUnit4::class)
class QuestionsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val allowed
        get() = AndroidRadio.PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Ask, press [button] unless it is null, and return the answer. */
    private fun <T> ActivityScenario<MainActivity>.ask(
        button: Pattern?,
        question: suspend BluetoothQuestions.() -> T,
    ): T {
        val answer = CompletableDeferred<T>()
        onActivity { it.lifecycleScope.launch { answer.complete(it.questions.question()) } }
        if (button != null) {
            val found = device.wait(Until.findObject(By.res(button)), WAIT)
            assertNotNull("no dialog with $button", found)
            found.click()
        }
        return runBlocking { withTimeout(WAIT) { answer.await() } }
    }

    @Test
    fun theUserIsAskedAndEveryAnswerIsUnderstood() {
        assumeFalse("already allowed on this device", allowed)
        val intent = Intent(context, MainActivity::class.java).putExtra("demo", true).putExtra("state", "no-watch")
        ActivityScenario.launch<MainActivity>(intent).use { activity ->
            assertEquals(Answer.DENIED, activity.ask(NO) { allow() })
            assertEquals(Answer.DENIED, activity.ask(NO) { allow() })
            // For good, which Android does not say
            assertEquals(Answer.NOT_ASKED, activity.ask(null) { allow() })

            val pages = listOf<BluetoothQuestions.() -> Unit>(
                { openSettings() },
                { openNotifications() },
                { openLanguage?.invoke() ?: openSettings() },
            )
            for (page in pages) {
                activity.ask(null) { page() }
                assertTrue(device.wait(Until.hasObject(By.pkg("com.android.settings")), WAIT))
                device.pressBack()
                assertTrue(device.wait(Until.hasObject(By.pkg(context.packageName)), WAIT))
            }

            for (permission in AndroidRadio.PERMISSIONS) {
                device.executeShellCommand(
                    "pm clear-permission-flags ${context.packageName} $permission user-set user-fixed",
                )
            }
            assertEquals(Answer.ALLOWED, activity.ask(YES) { allow() })
            assertTrue(allowed)
            assertEquals(Answer.ALLOWED, activity.ask(null) { allow() })

            val adapter = context.getSystemService(BluetoothManager::class.java).adapter
            device.executeShellCommand("cmd bluetooth_manager disable")
            device.executeShellCommand("cmd bluetooth_manager wait-for-state:STATE_OFF")
            try {
                assertFalse(activity.ask(CANCEL) { turnOn() })
                assertTrue(activity.ask(OK) { turnOn() })
                assertTrue(adapter.isEnabled)
            } finally {
                device.executeShellCommand("cmd bluetooth_manager enable")
            }
        }
    }

    private companion object {
        /** No measure of the app: on two busy cores an emulator took more than ten seconds for an answer. */
        const val WAIT = 60_000L
        val YES: Pattern = Pattern.compile(".*:id/permission_allow_button")

        /** From the second time on the button is another one. */
        val NO: Pattern = Pattern.compile(".*:id/permission_deny(_and_dont_ask_again)?_button")
        val OK: Pattern = Pattern.compile("android:id/button1")
        val CANCEL: Pattern = Pattern.compile("android:id/button2")
    }
}

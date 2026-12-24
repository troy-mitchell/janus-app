// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.screens.BluetoothAccess.Answer
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the app asks this phone and hears from it. */
@RunWith(AndroidJUnit4::class)
@Config(application = PlayApplication::class)
class PhoneTest {
    @Test
    fun `it notices another time and another zone, while it listens`() = runTest {
        var heard = 0
        val listening = launch(Dispatchers.Unconfined) { AndroidPhoneClock(app).changes.collect { heard++ } }
        app.sendBroadcast(Intent(Intent.ACTION_TIME_CHANGED))
        idle()
        app.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED))
        idle()
        assertEquals(2, heard)
        listening.cancelAndJoin()
        app.sendBroadcast(Intent(Intent.ACTION_TIME_CHANGED))
        idle()
        assertEquals(2, heard)
    }

    @Test
    fun `it is visible while an activity is, also while the phone is turned`() {
        var times = 0
        val visibility = Visibility { times++ }
        app.registerActivityLifecycleCallbacks(visibility)
        assertFalse(visibility.visible.value)
        val seen = mutableListOf<Boolean>()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { visibility.visible.collect(seen::add) }
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            assertTrue(visibility.visible.value)
            activity.recreate()
        }
        assertEquals(listOf(false, true, false), seen)
        assertEquals(2, times)
        scope.cancel()
    }

    @Test
    fun `an answer that came at once was no answer`() {
        fun answer(allowed: Boolean = false, explained: Boolean = false, after: Int) =
            BluetoothQuestions.answer(allowed, explained, after.milliseconds)
        assertEquals(Answer.ALLOWED, answer(allowed = true, after = 100))
        assertEquals("said no for good", Answer.NOT_ASKED, answer(after = 100))
        assertEquals("put aside without an answer", Answer.DENIED, answer(after = 4_000))
        assertEquals("the first no", Answer.DENIED, answer(explained = true, after = 4_000))
    }

    @Test
    fun `the system's pages for the app are those of this app`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.questions.openNotifications()
                val notifications = shadowOf(activity).nextStartedActivity
                assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, notifications.action)
                assertEquals(app.packageName, notifications.getStringExtra(Settings.EXTRA_APP_PACKAGE))
                activity.questions.openLanguage!!()
                val language = shadowOf(activity).nextStartedActivity
                assertEquals(Settings.ACTION_APP_LOCALE_SETTINGS, language.action)
                assertEquals("package:${app.packageName}", language.dataString)
            }
        }
    }

    @Test
    fun `a phone without such a page shows that of the whole app`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val whole = ComponentName("com.android.settings", "Whole")
                shadowOf(app.packageManager).apply {
                    addActivityIfNotPresent(whole)
                    addIntentFilterForActivity(
                        whole,
                        IntentFilter(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            addCategory(Intent.CATEGORY_DEFAULT)
                            addDataScheme("package")
                        },
                    )
                }
                shadowOf(app).checkActivities(true)
                activity.questions.openNotifications()
                activity.questions.openLanguage!!()
                repeat(2) {
                    val action = shadowOf(activity).nextStartedActivity.action
                    assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, action)
                }
            }
        }
    }

    @Test
    @Config(application = JanusApplication::class)
    fun `the real graph fits together`() = runTest(timeout = 20.seconds) {
        val graph = ApplicationProvider.getApplicationContext<JanusApplication>().graph
        graph.awaitReady()
        assertNull(graph.center.watch.value)
        assertEquals(RadioState.MISSING, graph.center.radio.value)
    }
}

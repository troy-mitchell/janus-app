// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.provider.Settings
import androidx.lifecycle.lifecycleScope
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.troymitchell.janus.bluetooth.AndroidRadio
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.screens.BluetoothAccess.Answer
import java.time.Duration
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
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
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers

/** What the app asks this phone and hears from it. */
@OptIn(ExperimentalCoroutinesApi::class)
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

    /** What Android does with the resources of a process when the languages are others. */
    @Suppress("DEPRECATION")
    private fun Resources.speak(vararg tags: String) = updateConfiguration(
        Configuration(configuration).apply { setLocales(LocaleList.forLanguageTags(tags.joinToString(","))) },
        displayMetrics,
    )

    @Test
    fun `the phone's language is the first one of the system, not the one that this app has for itself`() {
        val release = Build.VERSION.SDK_INT
        val before = Locale.getDefault()
        try {
            for (played in listOf(release, Build.VERSION_CODES.S_V2)) {
                ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", played)
                val language = AndroidPhoneLanguage(app)
                Resources.getSystem().speak("zh-Hant-TW", "de-DE")
                app.resources.speak("fr-FR")
                Locale.setDefault(Locale.FRANCE)
                assertEquals("Android $played", "zh-Hant-TW", language.tag())
                Resources.getSystem().speak("he-IL")
                assertEquals("Android $played", "he-IL", language.tag())
            }
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", release)
            Locale.setDefault(before)
        }
    }

    @Test
    fun `it notices that the phone speaks another language, while it listens`() = runTest {
        var heard = 0
        val listening = launch(Dispatchers.Unconfined) { AndroidPhoneLanguage(app).changes.collect { heard++ } }
        app.sendBroadcast(Intent(Intent.ACTION_LOCALE_CHANGED))
        idle()
        assertEquals(1, heard)
        app.sendBroadcast(Intent(Intent.ACTION_TIME_CHANGED))
        idle()
        assertEquals("that is the clock's", 1, heard)
        listening.cancelAndJoin()
        app.sendBroadcast(Intent(Intent.ACTION_LOCALE_CHANGED))
        idle()
        assertEquals(1, heard)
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
        fun answer(allowed: Boolean = false, explained: Boolean = false, refused: Boolean = false, after: Int) =
            BluetoothQuestions.answer(allowed, explained, refused, after.milliseconds)
        assertEquals(Answer.ALLOWED, answer(allowed = true, after = 100))
        assertEquals("said no for good in the settings", Answer.NOT_ASKED, answer(after = 100))
        assertEquals("said no for good, on a slow phone", Answer.NOT_ASKED, answer(refused = true, after = 4_000))
        assertEquals("put aside without an answer", Answer.DENIED, answer(after = 4_000))
        assertEquals("the first no", Answer.DENIED, answer(explained = true, after = 4_000))
        assertEquals("the second no", Answer.DENIED, answer(explained = true, refused = true, after = 4_000))
    }

    /**
     * One answer, in an activity of its own. Android gives it after four seconds, whether it has shown the question
     * or not, by the function that is deprecated for everybody else.
     */
    @Suppress("DEPRECATION")
    private fun asked(allows: Boolean = false, explainsNow: Boolean = false): Answer {
        lateinit var answer: Deferred<Answer>
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                answer = activity.lifecycleScope.async { activity.questions.allow() }
                idle()
                val question = shadowOf(activity).lastRequestedPermission
                ShadowSystemClock.advanceBy(Duration.ofSeconds(4))
                val asked = question.requestedPermissions
                if (allows) shadowOf(app).grantPermissions(*asked)
                for (permission in asked) {
                    shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(permission, explainsNow)
                }
                val result = if (allows) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
                activity.onRequestPermissionsResult(question.requestCode, asked, IntArray(asked.size) { result })
                idle()
            }
            return answer.getCompleted()
        }
    }

    @Test
    fun `a no for good is known on a slow phone, and until the user allows it`() {
        assertEquals("put aside", Answer.DENIED, asked())
        assertEquals("the first no", Answer.DENIED, asked(explainsNow = true))
        assertEquals("the second no", Answer.DENIED, asked())
        assertEquals("for good", Answer.NOT_ASKED, asked())
        assertEquals("still for good", Answer.NOT_ASKED, asked())
        assertEquals("the settings let it ask again", Answer.ALLOWED, asked(allows = true))
        shadowOf(app).denyPermissions(*AndroidRadio.PERMISSIONS.toTypedArray())
        assertEquals("taken back, and put aside", Answer.DENIED, asked())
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

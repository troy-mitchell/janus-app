// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.watch

import io.github.troymitchell.janus.model.Language
import io.github.troymitchell.janus.model.Outcome
import io.github.troymitchell.janus.model.SettingsChange
import io.github.troymitchell.janus.model.SyncState
import io.github.troymitchell.janus.protocol.SettingsService
import io.github.troymitchell.janus.protocol.Status
import janus.companion.v1.DisplaySettings
import janus.companion.v1.LocaleSettings
import janus.companion.v1.Settings
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Whose language the watch speaks. It has English and Chinese. */
@OptIn(ExperimentalCoroutinesApi::class)
class LanguageTest {
    /** How often the watch was asked to change a setting, whatever it answered. */
    private val World.asked get() = watch.asked.count { it == "SetSettings" }
    private val World.spoken get() = watch.settings.value.locale?.language
    private val World.automatic get() = watch.settings.value.locale?.automatic

    /** The user does it on the watch. */
    private fun World.onWatch(language: String? = null, automatic: Boolean? = null) =
        watch.changeSettings(Settings(locale = LocaleSettings(language = language, automatic = automatic)))

    /** Somebody else sets the language as this phone does, not as a user would. */
    private fun World.fromElsewhere(language: String) = onWatch(language, automatic = true)

    private fun World.assertSpeaks(language: String, automatic: Boolean = true, what: String = "") {
        assertEquals(what, language to automatic, spoken to this.automatic)
        assertEquals(what, language to automatic, snapshot.settings?.run { this.language to automaticLanguage })
    }

    @Test
    fun `which language is meant`() {
        val both = listOf("en", "zh")
        val more = both + listOf("zh-hant", "de", "he", "sr", "sr-latn")
        fun check(expected: String?, tag: String, codes: List<String>) =
            assertEquals("$tag of $codes", expected, languageFor(tag, codes.map { Language(it, it) }))
        for (tag in listOf("zh", "zh-CN", "zh-SG", "zh-Hans-CN", "zh-Hans-HK")) check("zh", tag, more)
        for (tag in listOf("zh-TW", "zh-HK", "zh-MO", "zh-Hant-TW", "zh-Hant")) {
            check("zh-hant", tag, more)
            check("zh", tag, both)
        }
        check("zh-hans", "zh-CN", listOf("en", "zh-hans", "zh-hant"))
        // Neither of them is the one that is meant
        check("en", "zh-CN", listOf("en", "zh-hant"))
        check("sr-latn", "sr-Latn-RS", more)
        check("sr", "sr-RS", more)
        // The region says something of the script in Chinese alone
        check("de", "de-HK", more + "de-hant")
        check("he", "he-IL", more)
        // Android puts its regional preferences behind the tag, and these four letters are no script
        check("sr", "sr-RS-u-mu-celsius-nu-latn", more)
        for (tag in listOf("en-US", "fr-FR", "zha", "und", "")) check("en", tag, more)
        check(null, "zh-CN", emptyList())
    }

    @Test
    fun `once they are paired the watch speaks the phone's language`() = runTest {
        val world = World(this)
        world.language.change("zh-Hans-CN")
        assertEquals("en", world.spoken)
        world.paired()
        world.assertSpeaks("zh")
        assertEquals(1, world.asked)
        // The next session has nothing to add
        world.watch.lose()
        world.pass(10.seconds)
        assertEquals(2, world.watch.connections)
        world.assertSpeaks("zh")
        assertEquals(1, world.asked)
    }

    @Test
    fun `a watch that speaks it already is not asked`() = runTest {
        val world = World(this).paired()
        assertEquals(Outcome.Done, world.center.sync())
        world.watch.changeSettings(Settings(display = DisplaySettings(brightness = 12)))
        world.pass(50.hours)
        world.assertSpeaks("en")
        assertEquals(0, world.asked)
    }

    @Test
    fun `it follows when the phone's language is changed, and English stands for those it does not have`() = runTest {
        for (visible in listOf(true, false)) {
            val world = World(this).paired()
            world.visible.value = visible
            world.pass(5.minutes)
            val steps = listOf("zh-CN" to "zh", "fr-FR" to "en", "zh-TW" to "zh", "en-US" to "en")
            steps.forEachIndexed { index, (tag, code) ->
                world.language.change(tag)
                runCurrent()
                world.assertSpeaks(code, what = "$tag, visible: $visible")
                assertEquals(index + 1, world.asked)
            }
            // English already, or only the second of the phone's languages
            for (tag in listOf("de-DE", "de-DE")) world.language.change(tag)
            runCurrent()
            assertEquals(steps.size, world.asked)
            world.center.forget()
        }
    }

    @Test
    fun `a change while the watch is away is made up for`() = runTest {
        val world = World(this).paired()
        world.radio.take(world.watch)
        runCurrent()
        world.language.change("zh-CN")
        world.pass(5.minutes)
        assertEquals("en", world.spoken)
        world.radio.bring(world.watch)
        world.pass(10.minutes)
        world.assertConnected()
        world.assertSpeaks("zh")
    }

    @Test
    fun `a sync by hand finds a change that nobody told of`() = runTest {
        val world = World(this).paired()
        world.language.change("zh-CN", told = false)
        world.pass(5.hours)
        world.assertSpeaks("en")
        assertEquals(Outcome.Done, world.center.sync())
        world.assertSpeaks("zh")
        assertEquals(1, world.asked)
    }

    @Test
    fun `a language that the user has chosen stays, whatever the phone speaks`() = runTest {
        for (here in listOf(true, false)) {
            val world = World(this).paired()
            if (here) {
                val change = SettingsChange(language = "zh", automaticLanguage = false)
                assertEquals(Outcome.Done, world.center.change(change))
            } else {
                world.onWatch("zh")
            }
            runCurrent()
            val asked = world.asked
            fun assertStays(what: String) {
                world.assertSpeaks("zh", automatic = false, what = "$what, chosen here: $here")
                assertEquals("$what, chosen here: $here", asked, world.asked)
            }
            assertStays("at once")
            world.language.change("fr-FR")
            runCurrent()
            assertStays("the phone's changes")
            assertEquals(Outcome.Done, world.center.sync())
            assertStays("by hand")
            world.watch.lose()
            world.pass(1.minutes)
            world.assertConnected()
            assertStays("the next session")
            world.center.forget()
        }
    }

    @Test
    fun `the setting goes on, here or on the watch, and the phone's language comes at once and once`() = runTest {
        for (here in listOf(true, false)) {
            for (visible in listOf(true, false)) {
                val world = World(this).paired()
                world.visible.value = visible
                world.onWatch("zh")
                world.pass(5.minutes)
                world.assertSpeaks("zh", automatic = false)

                if (here) {
                    world.center.change(SettingsChange(automaticLanguage = true))
                } else {
                    world.onWatch(automatic = true)
                }
                runCurrent()
                val changes = if (here) 2 else 1
                world.assertSpeaks("en", what = "here: $here, visible: $visible")
                assertEquals("here: $here, visible: $visible", changes, world.asked)
                // The answer, the event and other changes after it say the same again
                world.watch.changeSettings(Settings(display = DisplaySettings(brightness = 12)))
                world.pass(50.hours)
                assertEquals("here: $here, visible: $visible", changes, world.asked)
                world.center.forget()
            }
        }
    }

    // The watch is at one change for a while and refuses another one as long

    private val brighter = SettingsChange(brightness = 70)
    private val english = SettingsChange(language = "en", automaticLanguage = false)

    @Test
    fun `the phone's language changes during a change of the user, and both are done`() = runTest {
        val world = World(this).paired()
        world.watch.script.changing = 2.seconds
        val change = backgroundScope.async { world.center.change(brighter) }
        world.pass(1.seconds)
        world.language.change("zh-CN")
        world.pass(10.seconds)
        assertEquals(Outcome.Done, change.getCompleted())
        assertEquals(70, world.snapshot.settings?.brightness)
        world.assertSpeaks("zh")
        assertEquals(2, world.asked)
    }

    @Test
    fun `the user changes something while the phone's language is on its way, and both are done`() = runTest {
        val world = World(this).paired()
        world.watch.script.changing = 2.seconds
        world.language.change("zh-CN")
        world.pass(1.seconds)
        val change = backgroundScope.async { world.center.change(brighter) }
        world.pass(10.seconds)
        assertEquals(Outcome.Done, change.getCompleted())
        assertEquals(70, world.snapshot.settings?.brightness)
        world.assertSpeaks("zh")
        assertEquals(2, world.asked)
    }

    @Test
    fun `the user chooses a language while the phone's waits, and the phone's is not sent`() = runTest {
        // The choice is what the phone's waits for, or comes after it behind something else
        for (before in listOf(listOf(english), listOf(brighter), listOf(brighter, english))) {
            val world = World(this).paired()
            world.watch.script.changing = 2.seconds
            val changes = before.map { backgroundScope.async { world.center.change(it) } }.toMutableList()
            world.pass(1.seconds)
            world.language.change("zh-CN")
            val sync = backgroundScope.async { world.center.sync() }
            runCurrent()
            if (english !in before) changes += backgroundScope.async { world.center.change(english) }
            world.pass(20.seconds)
            assertEquals("$before", changes.map { Outcome.Done }, changes.map { it.getCompleted() })
            assertEquals("$before", Outcome.Done, sync.getCompleted())
            assertEquals("$before", changes.size, world.asked)
            world.assertSpeaks("en", automatic = false, what = "$before")
            world.center.forget()
        }
    }

    @Test
    fun `the user's choice goes before a second language of the phone, whoever was first`() = runTest {
        val world = World(this).paired()
        world.watch.script.changing = 2.seconds
        world.language.change("zh-CN")
        runCurrent()
        // Behind the first one, before the user
        val sync = backgroundScope.async { world.center.sync() }
        runCurrent()
        world.language.change("en-US")
        val chinese = SettingsChange(language = "zh", automaticLanguage = false)
        val change = backgroundScope.async { world.center.change(chinese) }
        world.pass(20.seconds)
        assertEquals(listOf(Outcome.Done, Outcome.Done), listOf(change.getCompleted(), sync.getCompleted()))
        world.assertSpeaks("zh", automatic = false)
        assertEquals(2, world.asked)
    }

    // What must not become a loop

    @Test
    fun `a watch that always refuses is asked once, and everything else goes on`() = runTest {
        for (status in listOf(Status.DENIED, Status.INVALID, Status.FAILED)) {
            val world = World(this)
            world.watch.script.refusals[SettingsService.SET] = status
            world.language.change("zh-CN")
            world.watch.setClock(world.clock.now())
            world.watch.walk(7)
            world.paired()
            assertEquals("$status", 1, world.asked)
            assertEquals(SyncState.Idle, world.snapshot.sync)
            assertEquals(world.counted(), world.copied())
            // It says other things, and the user tries what there is
            world.watch.changeSettings(Settings(display = DisplaySettings(brightness = 12)))
            world.pass(5.hours)
            assertEquals(Outcome.Done, world.center.sync())
            assertEquals("$status", 1, world.asked)
            // Another language is another question, and so is the same one after it
            world.language.change("fr-FR")
            runCurrent()
            assertEquals("English already", 1, world.asked)
            world.language.change("zh-CN")
            world.pass(5.hours)
            assertEquals("$status", 2, world.asked)
            world.assertConnected()
            world.assertSpeaks("en")
            world.watch.script.refusals.clear()
            world.center.forget()
        }
    }

    @Test
    fun `a user who chooses at the same moment wins, and may go back to the phone's`() = runTest {
        val world = World(this).paired()
        world.onWatch("zh")
        world.onWatch("en")
        // Asked before the phone has heard of it
        world.language.change("zh-CN")
        runCurrent()
        assertEquals("refused", 1, world.asked)
        world.assertSpeaks("en", automatic = false)
        world.pass(5.hours)
        assertEquals(1, world.asked)
        world.onWatch(automatic = true)
        runCurrent()
        world.assertSpeaks("zh")
        assertEquals(2, world.asked)
    }

    /** The watch turns back to English each time. It gives up before a loop would run for ever, unseen by the test. */
    private fun TestScope.stubborn(world: World) = backgroundScope.launch {
        world.watch.settings.filter { it.locale?.language == "zh" }.take(100).collect { world.fromElsewhere("en") }
    }

    @Test
    fun `a watch that shows another language again right after is left alone`() = runTest {
        val world = World(this).paired()
        stubborn(world)
        world.language.change("zh-CN")
        world.pass(5.hours)
        assertEquals(1, world.asked)
        assertEquals(Outcome.Done, world.center.sync())
        world.watch.changeSettings(Settings(display = DisplaySettings(brightness = 12)))
        world.pass(5.hours)
        assertEquals(1, world.asked)
        world.assertSpeaks("en")
        // The setting goes on anew
        world.onWatch(automatic = false)
        runCurrent()
        world.onWatch(automatic = true)
        world.pass(5.hours)
        assertEquals(2, world.asked)
        // Another tag, though it means the same language of this watch
        world.language.change("zh-TW")
        world.pass(5.hours)
        assertEquals(3, world.asked)
    }

    @Test
    fun `two who set the language do not take turns`() = runTest {
        val world = World(this).paired()
        world.language.change("zh-CN")
        runCurrent()
        repeat(20) {
            world.fromElsewhere(if (it % 2 == 0) "en" else "zh")
            world.pass(1.minutes)
        }
        world.fromElsewhere("en")
        world.pass(1.minutes)
        assertEquals(1, world.asked)
        world.assertSpeaks("en")
    }

    // Watches that have less

    @Test
    fun `a watch without the setting has its language for itself`() = runTest {
        val world = World(this)
        world.language.change("zh-CN")
        world.watch.settings.value = world.watch.settings.value.copy(locale = LocaleSettings("en", hour12 = false))
        world.paired()
        assertNull(world.snapshot.settings?.automaticLanguage)
        world.language.change("zh-TW")
        runCurrent()
        assertEquals(Outcome.Done, world.center.sync())
        assertEquals(0, world.asked)
        assertEquals("en", world.spoken)
        // Its user may still have another one
        assertEquals(Outcome.Done, world.center.change(SettingsChange(language = "zh")))
        assertEquals("zh", world.snapshot.settings?.language)
        assertNull(world.automatic)
    }

    @Test
    fun `a watch that does not say which languages it has is left alone`() = runTest {
        val world = World(this)
        world.watch.languages = emptyList()
        world.onWatch("zh")
        world.paired()
        world.language.change("fr-FR")
        runCurrent()
        assertEquals(Outcome.Done, world.center.sync())
        assertEquals("not even for English", 0, world.asked)
        world.assertSpeaks("zh")
    }

    // The end

    @Test
    fun `without its phone the watch speaks its own language again, or the one its user has chosen`() = runTest {
        val world = World(this)
        world.language.change("zh-CN")
        world.paired()
        world.center.forget()
        assertEquals("the phone's goes with it", "en" to true, world.spoken to world.automatic)
        world.paired()
        world.assertSpeaks("zh")
        world.onWatch("zh")
        world.center.forget()
        assertEquals("the user's stays", "zh" to true, world.spoken to world.automatic)
        // And the next phone begins with its own
        world.language.change("en-US")
        world.paired()
        world.assertSpeaks("en")
    }
}

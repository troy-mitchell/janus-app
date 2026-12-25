// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import android.content.Context
import android.os.Looper
import android.view.View
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import io.github.troymitchell.janus.glass.material.GlassQuality
import io.github.troymitchell.janus.glass.theme.JanusTheme
import io.github.troymitchell.janus.model.Ability
import io.github.troymitchell.janus.model.FoundWatch
import io.github.troymitchell.janus.model.HeartRate
import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.Outcome
import io.github.troymitchell.janus.model.PairingStep
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.SettingsChange
import io.github.troymitchell.janus.model.WatchId
import io.github.troymitchell.janus.model.WatchSettings
import java.time.Duration
import kotlin.math.abs
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The whole interface over a played watch, used as a person uses it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h914dp-420dpi")
class ScreensTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var access = PlayAccess()
    private val back = DirectNavigationEventInput()
    private lateinit var view: View

    private var now = Now

    private fun start(
        center: PlayCenter,
        history: PlayHistory = PlayHistory(),
        dark: Boolean = false,
    ) = rule.setContent {
        val dispatcher = LocalNavigationEventDispatcherOwner.current!!.navigationEventDispatcher
        DisposableEffect(dispatcher) {
            dispatcher.addInput(back)
            onDispose { dispatcher.removeInput(back) }
        }
        view = LocalView.current
        JanusTheme(dark, GlassQuality.LENS, motion = true) { JanusContent(center, history, access) { now } }
    }

    private fun tap(text: String) {
        val button = hasText(text) and hasClickAction()
        // What floats has nothing to scroll
        if (rule.onAllNodes(
                button and hasAnyAncestor(hasScrollAction()),
            ).fetchSemanticsNodes().isNotEmpty()
        ) {
            rule.reach(button)
        }
        rule.onNode(button).performClick()
        rule.waitForIdle()
    }

    private fun goBack() {
        rule.runOnUiThread { back.backCompleted() }
        rule.waitForIdle()
    }

    @Test
    fun `from the first start to the day`() {
        val center = PlayCenter(radio = RadioState.NOT_ALLOWED)
        center.steps = flow {
            center.watch.value = Connected
            emit(PairingStep.Paired(Identity))
        }
        access.then = { center.radio.value = RadioState.READY }
        start(center)
        rule.onNodeWithText("Find my watch").assertHeightIsAtLeast(56.dp)
        center.found.value = listOf(FoundWatch(WatchId("1"), "Ada's watch", -48, false))
        tap("Find my watch")
        assertEquals(listOf("allow"), access.asked)
        tap("Ada's watch")
        assertEquals(listOf("pair 1"), center.asked)
        rule.onNodeWithText("Ready").assertExists()
        // The model waits in the time of the main looper, which stands still in a test
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        rule.waitForIdle()
        rule.onNodeWithContentDescription("6,240 steps, of 8,000 steps").assertIsDisplayed()
    }

    @Test
    fun `the search for the watch is over when the watch says so`() {
        val center = PlayCenter(Connected)
        start(center)
        tap("Watch")
        tap("Find")
        rule.onNodeWithText("It buzzes now").assertExists()
        rule.onNodeWithText("Find").assertDoesNotExist()
        // Somebody has found it and touched it, on the watch
        center.watch.value = Connected
        rule.waitForIdle()
        rule.onNodeWithText("It buzzes now").assertDoesNotExist()
        tap("Find")
        tap("Stop")
        rule.onNodeWithText("Find").assertExists()
        assertEquals(listOf("locate true", "locate true", "locate false"), center.asked)
    }

    @Test
    fun `an open page goes with the time`() {
        start(PlayCenter(Connected))
        tap("Watch")
        rule.onNodeWithContentDescription("10:09", substring = true).assertExists()
        now = Now.plusMinutes(1)
        rule.mainClock.advanceTimeBy(60_000)
        rule.onNodeWithContentDescription("10:10", substring = true).assertExists()
    }

    @Test
    fun `back leads from each page to the watch, and from there to today`() {
        start(PlayCenter(Connected))
        tap("Watch")
        val pages = mapOf(
            "Settings" to "Brightness",
            "About this watch" to "Serial number",
            "Privacy" to "What is kept",
            "Licences" to "Instrument Sans",
        )
        pages.forEach { (row, there) ->
            tap(row)
            rule.onNodeWithText(there).assertExists()
            rule.onNodeWithText("Unpair").assertDoesNotExist()
            goBack()
            rule.onNodeWithText(there).assertDoesNotExist()
            rule.onNodeWithText("Unpair").assertExists()
        }
        goBack()
        rule.onNodeWithText("Through the day").assertExists()
    }

    @Test
    fun `each work has its licence in full, one step below the list`() {
        start(PlayCenter(Connected))
        tap("Watch")
        tap("Licences")
        val works = Licences(context.assets).works
        assertEquals(listOf("Janus", "Instrument Sans"), works.filterNot(Work::library).map(Work::name))
        for (work in works) {
            tap(work.name)
            val last = Licences(context.assets).text(work.texts.last()).last()
            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(last))
            rule.onNodeWithText(last).assertIsDisplayed()
            goBack()
            rule.onNodeWithText("Libraries").assertExists()
        }
        goBack()
        rule.onNodeWithText("Unpair").assertExists()
    }

    @Test
    fun `what is the watch's and what is the app's stand apart, and to unpair comes last`() {
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).versionName = "1.2.3"
        start(PlayCenter(Connected))
        tap("Watch")
        val page = hasAnyAncestor(hasScrollAction())
        fun top(node: SemanticsMatcher) = rule.onNode(node and page).fetchSemanticsNode().positionInRoot.y
        val rows = listOf(
            isHeading() and hasText("Watch"),
            hasText("Settings"),
            hasText("About this watch"),
            isHeading() and hasText("This app"),
            hasText("Stay connected"),
            hasText("Notifications"),
            hasText("Language"),
            hasText("Version") and hasText("1.2.3"),
            hasText("Privacy"),
            hasText("Licences"),
            hasText("Unpair"),
        )
        val tops = rows.map(::top)
        assertEquals(tops.sorted(), tops)
        rows.filterIndexed { index, _ -> index != 0 && index != 3 }.forEach {
            rule.onNode(it and page).assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun `what the system keeps for the app is one tap away`() {
        start(PlayCenter(Connected))
        tap("Watch")
        tap("Notifications")
        tap("Language")
        assertEquals(listOf("notifications", "language"), access.asked)
    }

    @Test
    fun `without a language for each app there is no row for it`() {
        access = PlayAccess(languages = false)
        start(PlayCenter(Connected))
        tap("Watch")
        rule.onNodeWithText("Notifications").assertExists()
        rule.onNodeWithText("Language").assertDoesNotExist()
    }

    @Test
    fun `a watch is unpaired only after a second question`() {
        val center = PlayCenter(Connected)
        start(center)
        tap("Watch")
        tap("Unpair")
        rule.onNodeWithText("Unpair Ada's watch?").assertExists()
        assertEquals(emptyList<String>(), center.asked)
        tap("Keep it")
        assertEquals(emptyList<String>(), center.asked)
        tap("Unpair")
        tap("Unpair")
        assertEquals(listOf("forget"), center.asked)
        rule.onNodeWithText("Find my watch").assertExists()
    }

    @Test
    fun `a setting shows the old value until the watch has confirmed`() {
        val center = PlayCenter(Connected).apply { answer = null }
        start(center)
        tap("Watch")
        tap("Settings")
        val row = rule.onNodeWithText("Raise to wake")
        row.assertIsOn().performClick()
        assertEquals(listOf("change ${SettingsChange(raiseToWake = false)}"), center.asked)
        rule.waitForIdle()
        row.assertIsOn().assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Waiting for the watch"),
        )
        rule.runOnIdle {
            center.watch.value = Connected.copy(settings = Settings.copy(raiseToWake = false))
            center.release(Outcome.Done)
        }
        rule.waitForIdle()
        row.assertIsOff().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    @Test
    fun `who sets the clock is asked of the watch and shown when it has answered`() {
        val center = PlayCenter(Connected).apply { answer = null }
        start(center)
        tap("Watch")
        tap("Settings")
        val row = rule.onNode(hasText("Set time automatically") and hasText("Takes the time from this phone"))
        row.assertIsOn().assertHeightIsAtLeast(48.dp)
        tap("Set time automatically")
        assertEquals(listOf("change ${SettingsChange(automaticTime = false)}"), center.asked)
        row.assertIsOn().assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Waiting for the watch"),
        )
        rule.runOnIdle {
            center.watch.value = Connected.copy(settings = Settings.copy(automaticTime = false))
            center.release(Outcome.Done)
        }
        rule.waitForIdle()
        row.assertIsOff().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        // Its user turns it on again on the watch
        rule.runOnIdle { center.watch.value = Connected }
        rule.waitForIdle()
        row.assertIsOn()
        assertEquals(1, center.asked.size)
        // The two beside each other
        val clock = rule.onNodeWithText("24-hour clock").assertIsOn().fetchSemanticsNode().boundsInRoot
        assertEquals(row.fetchSemanticsNode().boundsInRoot.bottom, clock.top, 1f)
    }

    @Test
    fun `a watch that always takes the time has no switch for it, and one with nothing else has its group`() {
        val center = PlayCenter(Connected.copy(settings = Settings.copy(automaticTime = null)))
        start(center)
        tap("Watch")
        tap("Settings")
        rule.onNodeWithText("24-hour clock").assertExists()
        rule.onNodeWithText("Set time automatically").assertDoesNotExist()
        rule.runOnIdle { center.watch.value = Connected.copy(settings = WatchSettings(automaticTime = true)) }
        rule.waitForIdle()
        rule.onNodeWithText("Time and language").assertExists()
        rule.onNodeWithText("Set time automatically").assertIsOn()
    }

    /** The choices of the open sheet. What lies behind it has some of the same words. */
    private fun choice(text: String) = rule.onNode(isSelectable() and hasText(text))

    private fun assertChosen(vararg texts: String) {
        rule.onAllNodes(isSelectable() and isSelected()).assertCountEquals(texts.size)
        texts.forEach { choice(it).assertIsSelected() }
    }

    private fun choose(text: String) {
        choice(text).performClick()
        rule.waitForIdle()
        rule.onAllNodes(isSelectable()).assertCountEquals(0)
    }

    @Test
    fun `the watch's language is one choice, the phone's or one of its own`() {
        val center = PlayCenter(Connected).apply { answer = null }
        fun confirm(settings: WatchSettings) {
            rule.runOnIdle {
                center.watch.value = Connected.copy(settings = settings)
                center.release(Outcome.Done)
            }
            rule.waitForIdle()
        }
        val waits = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Waiting for the watch")
        val rests = SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription)
        start(center)
        tap("Watch")
        tap("Settings")
        val row = rule.onNode(hasText("Language") and hasText("English"))
        row.assert(hasText("Same as phone")).assert(rests).assertHeightIsAtLeast(48.dp)
        tap("Language")
        choice("Same as phone").assert(hasText("English if the watch doesn't have it"))
        assertChosen("Same as phone")
        // What is chosen already
        choose("Same as phone")
        assertEquals(emptyList<String>(), center.asked)

        // The language that the watch speaks now, but as the user's own choice
        tap("Language")
        choose("English")
        assertEquals(listOf("change ${SettingsChange(language = "en", automaticLanguage = false)}"), center.asked)
        row.assert(waits)
        confirm(Settings.copy(automaticLanguage = false))
        row.assert(rests).assert(!hasText("Same as phone"))
        tap("Language")
        assertChosen("English")
        choose("English")
        assertEquals(1, center.asked.size)

        tap("Language")
        choose("Same as phone")
        assertEquals("change ${SettingsChange(automaticLanguage = true)}", center.asked.last())
        row.assert(waits).assert(hasText("Same as phone"))
        confirm(Settings)
        // The phone sees to it that the watch then speaks its language
        rule.runOnIdle { center.watch.value = Connected.copy(settings = Settings.copy(language = "zh")) }
        rule.waitForIdle()
        rule.onNode(hasText("Language") and hasText("简体中文") and hasText("Same as phone")).assert(rests)
        tap("Language")
        assertChosen("Same as phone")
        assertEquals(2, center.asked.size)
    }

    @Test
    fun `a watch that knows nothing of the phone's language has its own to choose from`() {
        val center = PlayCenter(Connected.copy(settings = Settings.copy(automaticLanguage = null)))
        start(center)
        tap("Watch")
        tap("Settings")
        rule.onNodeWithText("Same as phone").assertDoesNotExist()
        tap("Language")
        rule.onNodeWithText("Same as phone").assertDoesNotExist()
        assertChosen("English")
        choose("简体中文")
        assertEquals(listOf("change ${SettingsChange(language = "zh")}"), center.asked)
    }

    @Test
    fun `only the settings the watch has are there`() {
        start(PlayCenter(Connected.copy(settings = WatchSettings(brightness = 60))))
        tap("Watch")
        tap("Settings")
        rule.onNodeWithText("Brightness").assertExists()
        listOf(
            "Raise to wake",
            "Turns off after",
            "Set time automatically",
            "24-hour clock",
            "Language",
            "Daily goal",
            "Name",
            "Time and language",
        ).forEach { rule.onNodeWithText(it).assertDoesNotExist() }
    }

    @Test
    fun `when the watch goes the open settings can be read, not changed`() {
        val center = PlayCenter(Connected)
        start(center)
        tap("Watch")
        tap("Settings")
        rule.runOnIdle { center.watch.value = Connected.copy(link = LinkState.Searching(Now.toInstant())) }
        rule.waitForIdle()
        rule.onNodeWithText("Raise to wake").assertIsNotEnabled()
        rule.onNodeWithText("Daily goal").assertIsNotEnabled()
        rule.onNodeWithContentDescription(
            "Brightness",
        ).assert(SemanticsMatcher.keyNotDefined(SemanticsActions.SetProgress))
    }

    @Test
    fun `after a restart the settings wait for the watch, and open when it is there`() {
        // What the app remembers of a watch: neither its settings nor what it can do
        val remembered = Connected.copy(
            link = LinkState.Searching(Now.toInstant()),
            abilities = emptySet(),
            settings = null,
        )
        val center = PlayCenter(remembered)
        start(center)
        tap("Watch")
        rule.reach(hasText("Settings")).assertIsNotEnabled().assertHeightIsAtLeast(48.dp)
            .assert(hasText("Available once the watch is connected")).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Unpair").assertExists()
        rule.runOnIdle { center.watch.value = Connected }
        rule.waitForIdle()
        rule.onNodeWithText("Available once the watch is connected").assertDoesNotExist()
        rule.onNodeWithText("Settings").assertIsEnabled()
        tap("Settings")
        rule.onNodeWithText("Brightness").assertExists()
    }

    @Test
    fun `a watch that has said it has no settings has no row for them`() {
        start(PlayCenter(Connected.copy(abilities = setOf(Ability.LOCATE), settings = null)))
        tap("Watch")
        rule.onNodeWithText("About this watch").assertExists()
        rule.onNodeWithText("Settings").assertDoesNotExist()
    }

    @Test
    fun `a heart rate is there once a watch has sent one`() {
        val center = PlayCenter(Connected)
        start(center)
        rule.onNodeWithText("Distance").assertExists()
        rule.onNodeWithText("Heart rate").assertDoesNotExist()
        rule.runOnIdle {
            val heart = HeartRate(72, Now.minusMinutes(4).toInstant())
            center.watch.value = Connected.copy(today = Connected.today?.copy(heart = heart))
        }
        rule.waitForIdle()
        rule.onNodeWithText("Heart rate").assertExists()
    }

    @Test
    fun `a goal is sent when it is set`() {
        val center = PlayCenter(Connected)
        start(center)
        tap("Watch")
        tap("Settings")
        tap("Daily goal")
        rule.onNodeWithContentDescription("More").performClick()
        assertEquals(emptyList<String>(), center.asked)
        tap("Set")
        assertEquals(listOf("change ${SettingsChange(stepGoal = 8500)}"), center.asked)
    }

    @Test
    fun `what the user can do about each state is one tap away`() {
        val center = PlayCenter(Connected.copy(link = LinkState.Off))
        start(center)
        rule.onNodeWithText("Disconnected by you").assertIsDisplayed()
        rule.onNodeWithContentDescription("Connect").performClick()
        assertEquals("keep true", center.asked.last())

        rule.runOnIdle { center.radio.value = RadioState.OFF }
        rule.waitForIdle()
        tap("Turn on Bluetooth")
        assertEquals("turn on", access.asked.last())

        rule.runOnIdle { center.radio.value = RadioState.NOT_ALLOWED }
        rule.waitForIdle()
        access.allows = BluetoothAccess.Answer.NOT_ASKED
        tap("Allow")
        assertEquals(
            "a question Android does not show leads to the settings",
            listOf("allow", "settings"),
            access.asked.takeLast(2),
        )

        rule.runOnIdle {
            center.radio.value = RadioState.READY
            center.watch.value = Connected.copy(link = LinkState.Blocked(Problem.KEY_REFUSED))
        }
        rule.waitForIdle()
        center.steps = flow { awaitCancellation() }
        tap("Pair")
        assertEquals("pair play", center.asked.last())
    }

    @Test
    fun `while the numbers are compared it says where, and where else when nothing shows up`() {
        val center = PlayCenter()
        center.found.value = listOf(FoundWatch(WatchId("1"), "Ada's watch", -48, false))
        center.steps = flow {
            emit(PairingStep.Comparing)
            awaitCancellation()
        }
        start(center)
        tap("Find my watch")
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Ada's watch").performClick()
        rule.mainClock.advanceTimeBy(2_000)
        rule.onNodeWithText("Confirm in the pop-up here and on the watch.").assertIsDisplayed()
        rule.mainClock.advanceTimeBy(8_000)
        rule.onNodeWithText("No pop-up here? Look in the notifications.").assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed()
    }

    @Test
    fun `the figure glides when there is more for the thumb`() {
        val center = PlayCenter()
        val steps = MutableStateFlow<PairingStep>(PairingStep.Connecting)
        center.found.value = listOf(FoundWatch(WatchId("1"), "Ada's watch", -48, false))
        center.steps = steps
        start(center)
        tap("Find my watch")
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Ada's watch").performClick()
        rule.mainClock.advanceTimeBy(2_000)
        fun top(text: String) = rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        val before = top("Reaching Ada's watch")
        rule.runOnIdle { steps.value = PairingStep.Comparing }
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
        assertEquals("no jump", before, top("Same number on both?"), 12f)
        rule.mainClock.advanceTimeBy(2_000)
        assertTrue("room for the line", top("Same number on both?") < before - 12f)
    }

    @Test
    fun `every problem has its words, and a way on if there is one`() {
        val center = PlayCenter(Connected)
        start(center)
        Problem.entries.forEach { problem ->
            rule.runOnIdle { center.watch.value = Connected.copy(link = LinkState.Blocked(problem)) }
            rule.waitForIdle()
            rule.onNodeWithText(context.getString(problem.words.title)).assertIsDisplayed()
            rule.onNodeWithText(context.getString(problem.words.text)).assertIsDisplayed()
            val ways =
                rule.onAllNodesWithText("Pair").fetchSemanticsNodes().size +
                    rule.onAllNodesWithText("Try again").fetchSemanticsNodes().size
            assertEquals("$problem", if (problem.canRetry) 1 else 0, ways)
        }
    }

    @Test
    fun `what failed is told where the state is, and goes away`() {
        val center = PlayCenter(Connected).apply { answer = Outcome.Failed(Problem.NOT_REACHED) }
        start(center)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Sync").performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithContentDescription("The watch did not answer").assertIsDisplayed()
        rule.mainClock.advanceTimeBy(6_000)
        rule.onNodeWithContentDescription("The watch did not answer").assertDoesNotExist()
        rule.onNodeWithContentDescription("Connected, battery 82%").assertIsDisplayed()
    }

    @Test
    fun `one pull on the day is one sync, and the day goes back to its place`() {
        val center = PlayCenter(Connected).apply { answer = null }
        start(center)
        val day = rule.onNodeWithContentDescription("6,240 steps, of 8,000 steps")
        fun top() = day.fetchSemanticsNode().boundsInRoot.top
        fun pull(by: Dp) {
            day.performTouchInput {
                down(this.center)
                repeat(10) { moveBy(Offset(0f, by.toPx() / 10)) }
                advanceEventTime(500)
                up()
            }
            rule.waitForIdle()
        }
        val rest = top()
        pull(200.dp)
        rule.onNodeWithContentDescription("Syncing", substring = true).assertIsDisplayed()
        assertEquals(rest, top(), 0f)
        pull(200.dp)
        rule.runOnIdle { center.release(Outcome.Done) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Connected, battery 82%").assertIsDisplayed()
        pull(20.dp)
        pull((-20).dp)
        assertEquals(listOf("sync"), center.asked)
        pull(200.dp)
        assertEquals("a new pull is a new sync", listOf("sync", "sync"), center.asked)
    }

    @Test
    fun `a watch that cannot be found does not offer it`() {
        start(PlayCenter(Connected.copy(abilities = setOf(Ability.SETTINGS))))
        tap("Watch")
        rule.onNodeWithContentDescription("Find").assertDoesNotExist()
    }

    @Test
    fun `the days speak for themselves and one is chosen by a tap`() {
        start(PlayCenter(Connected))
        tap("Activity")
        val yesterday = PlayHistory().stepsOf(Day.minusDays(1))
        rule.onNodeWithContentDescription(
            "Yesterday, %,d steps".format(yesterday),
        ).performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
        rule.waitForIdle()
        rule.onNode(hasText("Yesterday") and hasText("%,d".format(yesterday))).assertIsDisplayed()
    }

    @Test
    fun `whatever is pressed first stops the ringing`() {
        val center = PlayCenter(Connected).apply { ringUntil.value = Now.plusSeconds(30).toInstant() }
        rule.mainClock.autoAdvance = false
        start(center)
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Found it").assertIsEnabled().performClick()
        assertNull(center.ringUntil.value)
        rule.runOnIdle { center.ringUntil.value = Now.plusSeconds(30).toInstant() }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.runOnUiThread { back.backCompleted() }
        assertNull(center.ringUntil.value)
    }

    @Test
    fun `at rest no place asks for a frame`() {
        start(PlayCenter(Connected))
        listOf("Today", "Activity", "Watch").forEach { place ->
            rule.mainClock.autoAdvance = true
            tap(place)
            rule.mainClock.autoAdvance = false
            rule.mainClock.advanceTimeBy(3_000)
            rule.onRoot().captureToImage()
            repeat(50) {
                rule.mainClock.advanceTimeBy(100)
                assertFalse("$place after ${it * 100} ms", rule.runOnUiThread { view.isDirty })
            }
        }
    }

    /** The largest step of a color, of 256, between neighbors in [row] of the picture. A shadow alone has none. */
    private fun PixelMap.step(columns: IntRange, row: Int): Float = columns.maxOf { x ->
        val (one, next) = this[x, row] to this[x + 1, row]
        maxOf(abs(one.red - next.red), abs(one.green - next.green), abs(one.blue - next.blue)) * 255
    }

    private fun place(name: String) =
        rule.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    @Test
    fun `the shadow of the capsule is whole all the time it comes`() {
        start(PlayCenter(Connected), dark = true)
        listOf("Activity", "Watch").forEach { from ->
            rule.mainClock.autoAdvance = true
            place(from).performClick()
            rule.waitForIdle()
            rule.mainClock.autoAdvance = false
            place("Today").performClick()
            repeat(5) { rule.mainClock.advanceTimeByFrame() }
            repeat(10) {
                rule.mainClock.advanceTimeByFrame()
                rule.mainClock.advanceTimeByFrame()
                val capsule = rule.onNodeWithContentDescription("Connected, battery 82%").fetchSemanticsNode()
                val corner = capsule.boundsInRoot.bottomRight.round()
                // The glass is round: at the corner of its box, and right of it, there is only shadow
                val step = rule.onRoot().captureToImage().toPixelMap().step(corner.x - 6..corner.x + 90, corner.y - 4)
                assertTrue("a step of $step at $corner, coming from $from", step <= 5f)
            }
        }
    }

    /** Where the bar is narrower than the window, there is nothing beside it but its shadow. */
    @Test
    @Config(qualifiers = "w800dp-h914dp-420dpi")
    fun `the shadow of the bar is whole while a sheet takes its place`() {
        start(PlayCenter(Connected))
        place("Watch").performClick()
        rule.waitForIdle()
        rule.reach(hasText("Unpair"))
        // The place begins 4 dp inside the bar
        val box = place("Today").fetchSemanticsNode().boundsInRoot.inflate(with(rule.density) { 4.dp.toPx() })
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Unpair").performClick()
        repeat(4) { rule.mainClock.advanceTimeByFrame() }
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        val (left, top) = box.topLeft.round()
        val rows = top..top + with(rule.density) { 24.dp.roundToPx() }
        val step = rows.maxOf { pixels.step(left - 130..left, it) }
        val dark = rows.maxOf { (pixels[left - 130, it].green - pixels[left - 6, it].green) * 255 }
        assertTrue("a step of $step", step <= 3f)
        assertTrue("there is a shadow", dark > 5f)
    }
}

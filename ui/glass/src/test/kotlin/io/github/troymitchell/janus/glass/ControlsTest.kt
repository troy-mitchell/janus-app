// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.control.BarAction
import io.github.troymitchell.janus.glass.control.Dial
import io.github.troymitchell.janus.glass.control.GlassBar
import io.github.troymitchell.janus.glass.control.GlassButton
import io.github.troymitchell.janus.glass.control.LinkRow
import io.github.troymitchell.janus.glass.control.Place
import io.github.troymitchell.janus.glass.control.RoundButton
import io.github.troymitchell.janus.glass.control.Segments
import io.github.troymitchell.janus.glass.control.Slider
import io.github.troymitchell.janus.glass.control.SwitchRow
import io.github.troymitchell.janus.glass.control.Symbols
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class ControlsTest : Bench() {
    private val places =
        listOf(Place("Today", Symbols.Today), Place("Activity", Symbols.Activity), Place("Watch", Symbols.Watch))

    @Test
    fun `places are tabs that say which one is chosen`() {
        var chosen by mutableIntStateOf(0)
        show { GlassBar(places, chosen, { chosen = it }) }
        rule.onNodeWithText("Today").assertRole(Role.Tab).assertIsSelected()
        rule.onNodeWithText(
            "Watch",
        ).assertIsNotSelected().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(2, chosen)
        rule.onNodeWithText("Watch").assertIsSelected()
    }

    @Test
    fun `a finger slides along the bar and chooses where it is lifted`() {
        var chosen by mutableIntStateOf(0)
        val passed = mutableListOf<Int>()
        show {
            GlassBar(places, chosen, {
                chosen = it
                passed += it
            })
        }
        rule.onNodeWithText("Today").performTouchInput {
            down(center)
            moveBy(center.copy(x = width.toFloat(), y = 0f))
        }
        rule.waitForIdle()
        assertEquals("nothing before the finger is lifted", emptyList<Int>(), passed)
        rule.onNodeWithText("Today").performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(listOf(1), passed)
    }

    @Test
    fun `a finger that leaves the bar upwards changes nothing`() {
        var chosen by mutableIntStateOf(0)
        show { GlassBar(places, chosen, { chosen = it }) }
        rule.onNodeWithText("Today").performTouchInput {
            down(center)
            moveBy(center.copy(x = width * 2f, y = 0f))
            moveBy(center.copy(x = 0f, y = -height * 3f))
            up()
        }
        rule.waitForIdle()
        assertEquals(0, chosen)
    }

    @Test
    fun `right to left the first place is on the right`() {
        var chosen by mutableIntStateOf(1)
        show(rtl = true) { GlassBar(places, chosen, { chosen = it }) }
        val left = rule.onNodeWithText("Watch").fetchSemanticsNode().boundsInRoot.left
        val right = rule.onNodeWithText("Today").fetchSemanticsNode().boundsInRoot.left
        assertTrue(left < right)
        rule.onNodeWithText("Today").performTouchInput { click() }
        assertEquals(0, chosen)
    }

    @Test
    fun `no name in the bar is cut, however large the text and small the phone`() {
        var font by mutableFloatStateOf(1f)
        var width by mutableStateOf(411.dp)
        var pixels by mutableFloatStateOf(1f)
        show {
            CompositionLocalProvider(LocalDensity provides Density(pixels, font)) {
                GlassBar(places, 0, {}, Modifier.width(width), action = BarAction("Connect", Symbols.Sync) {})
            }
        }
        for (dp in listOf(320.dp, 371.dp)) {
            for (scale in listOf(1f, 1.3f, 1.5f, 2f)) {
                for (density in listOf(1.5f, 2f, 2.625f)) {
                    rule.runOnIdle {
                        width = dp
                        font = scale
                        pixels = density
                    }
                    rule.waitForIdle()
                    (places.map { it.name } + "Connect").forEach { name ->
                        val laid = mutableListOf<TextLayoutResult>()
                        val asked = rule.onNodeWithText(
                            name,
                            useUnmergedTree = true,
                        ).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action
                        assertEquals(true, rule.runOnIdle { asked?.invoke(laid) })
                        assertFalse("$name at $scale on $dp with $density", laid.single().isLineEllipsized(0))
                    }
                }
            }
        }
    }

    @Test
    fun `the action says what is under way and is as large as a thumb`() {
        var asked = 0
        var busy by mutableStateOf<String?>(null)
        show { GlassBar(places, 0, {}, action = BarAction("Sync", Symbols.Sync, busy) { asked++ }) }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(1000)
        rule.onNodeWithContentDescription("Sync").assertRole(Role.Button).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, asked)
        busy = "Syncing"
        rule.mainClock.advanceTimeBy(1000)
        rule.onNodeWithContentDescription("Sync").assertState("Syncing")
    }

    @Test
    fun `below a place the bar is the way back`() {
        var back = 0
        show { GlassBar(places, 2, {}, back = { back++ }) }
        rule.onNodeWithContentDescription("Back").assertRole(Role.Button).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, back)
        rule.onNodeWithText("Today").assertDoesNotExist()
    }

    @Test
    fun `a switch waits for the watch and says so`() {
        var wish by mutableStateOf<Boolean?>(null)
        var on by mutableStateOf(false)
        show { SwitchRow("24-hour clock", on, { wish = it }, wish = wish) }
        val row = rule.onNodeWithText("24-hour clock")
        row.assertRole(Role.Switch).assertIsOff().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(true, wish)
        row.assertIsOff().assertState("Waiting for the watch")
        // A second tap takes the wish back
        row.performClick()
        assertEquals(false, wish)
        on = true
        wish = null
        row.assertIsOn()
    }

    @Test
    fun `a slider reports once, when the finger is lifted`() {
        val sent = mutableListOf<Int>()
        val seen = mutableListOf<Int?>()
        show { Slider(50, 0..100, 5, "Brightness", { "$it percent" }, { sent += it }, onMove = { seen += it }) }
        val slider = rule.onNodeWithContentDescription("Brightness")
        slider.assertPosition(50, 0..100).assertState("50 percent").assertHeightIsAtLeast(48.dp)
        slider.performTouchInput {
            down(center)
            repeat(10) { moveBy(center.copy(x = width * .025f, y = 0f)) }
        }
        assertEquals(emptyList<Int>(), sent)
        assertTrue("the number under the finger is told: $seen", seen.last()!! > 60)
        slider.performTouchInput { up() }
        assertEquals(1, sent.size)
        assertTrue(sent.single() % 5 == 0 && sent.single() in 65..80)
    }

    @Test
    fun `a tap on a slider changes nothing`() {
        val sent = mutableListOf<Int>()
        show { Slider(50, 0..100, 5, "Brightness", { "$it" }, { sent += it }) }
        rule.onNodeWithContentDescription("Brightness").performTouchInput { click(centerRight) }
        assertEquals(emptyList<Int>(), sent)
    }

    @Test
    fun `a slider listens to the keyboard and to TalkBack`() {
        val sent = mutableListOf<Int>()
        show { Slider(50, 0..100, 5, "Brightness", { "$it" }, { sent += it }) }
        val slider = rule.onNodeWithContentDescription("Brightness")
        slider.requestFocus()
        slider.performKeyInput { pressKey(Key.DirectionRight) }
        slider.performKeyInput { pressKey(Key.DirectionLeft) }
        slider.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(83f)) }
        assertEquals(listOf(55, 45, 85), sent)
    }

    @Test
    fun `right to left the left arrow makes it more`() {
        val sent = mutableListOf<Int>()
        show(rtl = true) { Slider(50, 0..100, 5, "Brightness", { "$it" }, { sent += it }) }
        val slider = rule.onNodeWithContentDescription("Brightness")
        slider.requestFocus()
        slider.performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(listOf(55), sent)
    }

    @Test
    fun `the dial goes one step per tap and stops at the end of its range`() {
        var goal by mutableIntStateOf(9_000)
        show { Dial(goal, 1_000..10_000, 500, "Goal", { "$it" }, { goal = it }, unit = "steps") }
        rule.onNodeWithContentDescription("Goal").assertPosition(9_000, 1_000..10_000).assertState("9000 steps")
        repeat(2) { rule.onNodeWithContentDescription("More").performClick() }
        assertEquals(10_000, goal)
        rule.onNodeWithContentDescription("More").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Less").performClick()
        assertEquals(9_500, goal)
    }

    @Test
    fun `the dial is pushed along and rests on a step`() {
        var goal by mutableIntStateOf(8_000)
        show { Dial(goal, 1_000..40_000, 500, "Goal", { "$it" }, { goal = it }) }
        rule.onNodeWithContentDescription("Goal").performTouchInput {
            down(center)
            repeat(12) { moveBy(center.copy(x = -10.dp.toPx(), y = 0f)) }
            advanceEventTime(400)
            up()
        }
        rule.waitForIdle()
        assertTrue("$goal", goal in 11_500..14_000 && goal % 500 == 0)
    }

    @Test
    fun `segments are tabs`() {
        var chosen by mutableIntStateOf(0)
        show { Segments(listOf("Week", "Month"), chosen, { chosen = it }, Modifier.width(300.dp)) }
        rule.onNodeWithText("Week").assertRole(Role.Tab).assertIsSelected()
        rule.onNodeWithText("Month").performClick()
        assertEquals(1, chosen)
    }

    @Test
    fun `targets stay large, and grow with the text`() {
        show(font = 2f) {
            Column {
                GlassButton("Pair", {})
                RoundButton(Symbols.Plus, "More", {})
                LinkRow("Language", {}, value = "English")
            }
        }
        rule.onNodeWithText("Pair").assertRole(Role.Button).assertHeightIsAtLeast(56.dp)
        rule.onNodeWithContentDescription("More").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        rule.onNodeWithText("Language").assertHeightIsAtLeast(56.dp)
    }
}

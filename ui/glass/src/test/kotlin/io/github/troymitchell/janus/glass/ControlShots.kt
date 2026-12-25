// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.control.BarAction
import io.github.troymitchell.janus.glass.control.ButtonKind
import io.github.troymitchell.janus.glass.control.Card
import io.github.troymitchell.janus.glass.control.ChoiceRow
import io.github.troymitchell.janus.glass.control.ConfirmSheet
import io.github.troymitchell.janus.glass.control.Dial
import io.github.troymitchell.janus.glass.control.EmptyState
import io.github.troymitchell.janus.glass.control.FactRow
import io.github.troymitchell.janus.glass.control.Field
import io.github.troymitchell.janus.glass.control.GlassBar
import io.github.troymitchell.janus.glass.control.GlassSheet
import io.github.troymitchell.janus.glass.control.Group
import io.github.troymitchell.janus.glass.control.LinkRow
import io.github.troymitchell.janus.glass.control.LocalSheetHost
import io.github.troymitchell.janus.glass.control.Place
import io.github.troymitchell.janus.glass.control.RoundButton
import io.github.troymitchell.janus.glass.control.Segments
import io.github.troymitchell.janus.glass.control.SheetHost
import io.github.troymitchell.janus.glass.control.SheetLayer
import io.github.troymitchell.janus.glass.control.Slider
import io.github.troymitchell.janus.glass.control.SolidButton
import io.github.troymitchell.janus.glass.control.Status
import io.github.troymitchell.janus.glass.control.StatusCapsule
import io.github.troymitchell.janus.glass.control.SwitchRow
import io.github.troymitchell.janus.glass.control.Symbols
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.control.rememberPull
import io.github.troymitchell.janus.glass.figure.Bar
import io.github.troymitchell.janus.glass.figure.BarChart
import io.github.troymitchell.janus.glass.figure.Level
import io.github.troymitchell.janus.glass.figure.LivingBackground
import io.github.troymitchell.janus.glass.figure.ProgressRing
import io.github.troymitchell.janus.glass.material.GlassQuality
import io.github.troymitchell.janus.glass.material.LocalGlassSource
import io.github.troymitchell.janus.glass.material.glassSource
import io.github.troymitchell.janus.glass.material.rememberGlassSource
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.JanusTheme
import io.github.troymitchell.janus.glass.theme.Space
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private val Places =
    listOf(Place("Today", Symbols.Today), Place("Activity", Symbols.Activity), Place("Watch", Symbols.Watch))

/** Each control in all its states, light beside dark. docs/design.md shows them. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w800dp-h600dp-xhdpi")
class ControlShots {
    @get:Rule
    val rule = createComposeRule()

    /** The background of the day, and [content] on it, twice. */
    private fun both(
        name: String,
        height: Int,
        act: () -> Unit = {},
        content: @Composable BoxScope.() -> Unit,
    ) {
        RuntimeEnvironment.setQualifiers("+h${height}dp")
        rule.setContent {
            Row(Modifier.fillMaxSize()) {
                listOf(false, true).forEach { dark ->
                    JanusTheme(dark, GlassQuality.LENS, motion = true) {
                        val source = rememberGlassSource(null)
                        val sheets = remember { SheetHost() }
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            Box(Modifier.fillMaxSize().glassSource(source)) { LivingBackground(10f, .5f) }
                            CompositionLocalProvider(
                                LocalGlassSource provides source,
                                LocalSheetHost provides sheets,
                            ) { content() }
                            SheetLayer(sheets, source)
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        act()
        rule.mainClock.advanceTimeBy(600)
        rule.onRoot().picture(name)
    }

    @Composable
    private fun BoxScope.Rows(content: @Composable ColumnScope.() -> Unit) = Column(
        Modifier.align(Alignment.Center).fillMaxWidth().padding(Space.margin),
        verticalArrangement = Arrangement.spacedBy(Space.card),
        content = content,
    )

    /** A state and its name. */
    @Composable
    private fun State(name: String, content: @Composable RowScope.() -> Unit) = Column {
        Text(name, Modifier.padding(bottom = Space.hair), Janus.type.label, Janus.colors.quiet)
        Row(
            Modifier.fillMaxWidth(),
            Arrangement.spacedBy(Space.card),
            Alignment.CenterVertically,
            content = content,
        )
    }

    /** Fingers that stay down, one on each side. */
    private fun hold(text: String, index: Int, touch: TouchInjectionScope.(Int) -> Unit = { down(it, center) }) {
        val all = rule.onAllNodesWithText(text)
        val each = all.fetchSemanticsNodes().size / 2
        listOf(0, 1).forEach { side -> all[side * each + index].performTouchInput { touch(side) } }
    }

    @Test
    fun round() = both("control-round", 110) {
        Rows {
            State("At rest, and not to be used") {
                RoundButton(Symbols.Back, "Earlier", {})
                RoundButton(Symbols.Chevron, "Later", {}, enabled = false)
            }
        }
    }

    @Test
    fun bar() = both("control-bar", 660, { hold("Activity", 1) }) {
        Rows {
            State("With what there is to do") { GlassBar(Places, 0, {}, action = BarAction("Sync", Symbols.Sync) {}) }
            State("Under a finger") { GlassBar(Places, 0, {}, action = BarAction("Sync", Symbols.Sync) {}) }
            State("It is under way") {
                GlassBar(Places, 0, {}, action = BarAction("Sync", Symbols.Sync, busy = "Syncing") {})
            }
            State("It cannot be done now") {
                GlassBar(Places, 2, {}, action = BarAction("Find", Symbols.Find, enabled = false) {})
            }
            State("There is nothing to do") { GlassBar(Places, 1, {}) }
            State("On a page below") { GlassBar(Places, 2, {}, back = {}) }
        }
    }

    @Test
    fun capsule() = both("control-capsule", 610) {
        Rows {
            State("Connected") { Capsule(Status("Connected", "", Symbols.Watch, 82, batteryText = "82%")) }
            State("Charging") { Capsule(Status("Connected", "", Symbols.Watch, 82, true, batteryText = "82%")) }
            State("Low battery") { Capsule(Status("Connected", "", Symbols.Watch, 9, batteryText = "9%")) }
            State("Something is under way") { Capsule(Status("Syncing", "", Symbols.Sync, busy = true)) }
            State("It needs the user") { Capsule(Status("Bluetooth is off", "", Symbols.Warning, alert = true)) }
            State("Pulled far enough") {
                Capsule(Status("Connected", "", Symbols.Watch, 82, batteryText = "82%"), pulled = true)
            }
        }
    }

    @Composable
    private fun Capsule(status: Status, pulled: Boolean = false) {
        val pull = rememberPull()
        if (pulled) LaunchedEffect(pull) { pull.moveTo(240f, 216f) }
        // The drop takes no room of its own
        StatusCapsule(status, {}, Modifier.padding(bottom = if (pulled) 70.dp else 0.dp), pull = pull)
    }

    @Test
    fun switch() = both("control-switch", 430) {
        Rows {
            Group {
                SwitchRow("On", true, {})
                SwitchRow("Off", false, {})
                SwitchRow("Turned on", false, {}, wish = true, note = "The watch has not confirmed yet")
                SwitchRow("Turned off", true, {}, wish = false, note = "The watch has not confirmed yet")
                SwitchRow("On, and not to be used", true, {}, enabled = false)
                SwitchRow("Off, and not to be used", false, {}, enabled = false)
            }
        }
    }

    @Test
    fun rows() = both("control-rows", 520) {
        Rows {
            Group(title = "A group") {
                LinkRow("Leads to a page", {})
                LinkRow("Has a value", {}, value = "15 seconds", note = "And a second line")
                LinkRow("The watch is asked", {}, value = "30 seconds", waiting = true)
                LinkRow("Not to be used", {}, note = "Not connected", enabled = false)
                FactRow("Only says something", "0.0.1")
            }
            Group {
                ChoiceRow("Chosen", true, {})
                ChoiceRow("Not chosen", false, {})
            }
        }
    }

    @Test
    fun slider() = both(
        "control-slider",
        420,
        {
            val all = rule.onAllNodesWithContentDescription("held")
            listOf(0, 1).forEach { side ->
                all[side].performTouchInput {
                    down(side, center)
                    moveBy(side, Offset(30.dp.toPx(), 0f))
                }
            }
        },
    ) {
        Rows {
            Card {
                State("At rest") { Slider(60, 5..100, 5, "rest", { "$it" }, {}) }
                State("Under a finger") { Slider(60, 5..100, 5, "held", { "$it" }, {}) }
                State("The watch has not confirmed yet") { Slider(60, 5..100, 5, "asked", { "$it" }, {}, wish = 30) }
                State("Not to be used") { Slider(60, 5..100, 5, "off", { "$it" }, {}, enabled = false) }
            }
        }
    }

    @Test
    fun segments() = both("control-segments", 200, { hold("Month", 1) }) {
        Rows {
            State("At rest") { Segments(listOf("Week", "Month"), 0, {}, Modifier.weight(1f)) }
            State("Under a finger") { Segments(listOf("Week", "Month"), 0, {}, Modifier.weight(1f)) }
        }
    }

    @Test
    fun dial() = both("control-dial", 400) {
        GlassSheet(true, "Daily goal", {}) {
            Column(Modifier.padding(horizontal = Space.margin), Arrangement.spacedBy(Space.margin)) {
                Dial(8000, 1000..50000, 500, "Daily goal", { "%,d".format(it) }, {}, unit = "steps", major = 2000)
                SolidButton("Done", {}, Modifier.fillMaxWidth(), kind = ButtonKind.MAIN)
            }
        }
    }

    @Test
    fun field() = both("control-field", 120) {
        Rows { State("A line of text") { Field(rememberTextFieldState("Ada's watch"), "Name", { true }, {}) } }
    }

    @Test
    fun sheet() = both("control-sheet", 420) {
        ConfirmSheet(
            true,
            "Unpair the watch?",
            "The watch and the phone forget each other. Your history stays here.",
            "Unpair",
            "Keep",
            {},
            {},
        )
    }

    @Test
    fun empty() = both("control-empty", 300) {
        EmptyState(
            Symbols.Activity,
            "Nothing yet",
            "Your steps come here when the watch is connected.",
            Modifier.align(Alignment.Center),
        )
    }

    @Test
    fun ring() = both("figure-ring", 180) {
        Row(
            Modifier.align(Alignment.Center).padding(horizontal = Space.small),
            Arrangement.spacedBy(Space.small),
        ) {
            listOf("No goal" to null, "Begun" to .1f, "On the way" to .78f, "Past it" to 1.2f).forEach { (name, done) ->
                ProgressRing(done, Modifier.size(90.dp), 9.dp) { Text(name, style = Janus.type.label) }
            }
        }
    }

    @Test
    fun chart() = both("figure-chart", 300) {
        Rows {
            Card {
                val days = listOf(6240, 8412, 0, 12034, 9120, null, null)
                BarChart(
                    days.mapIndexed { index, steps -> Bar(steps, "MTWTFSS"[index].toString(), "") },
                    3,
                    {},
                    "Steps",
                    level = Level(8000, "Goal 8,000"),
                )
            }
        }
    }
}

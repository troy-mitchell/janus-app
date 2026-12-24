// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.control.BarAction
import io.github.troymitchell.janus.glass.control.ButtonKind
import io.github.troymitchell.janus.glass.control.Card
import io.github.troymitchell.janus.glass.control.GlassBar
import io.github.troymitchell.janus.glass.control.GlassButton
import io.github.troymitchell.janus.glass.control.Group
import io.github.troymitchell.janus.glass.control.LinkRow
import io.github.troymitchell.janus.glass.control.Place
import io.github.troymitchell.janus.glass.control.Slider
import io.github.troymitchell.janus.glass.control.SolidButton
import io.github.troymitchell.janus.glass.control.Status
import io.github.troymitchell.janus.glass.control.StatusCapsule
import io.github.troymitchell.janus.glass.control.SwitchRow
import io.github.troymitchell.janus.glass.control.Symbols
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.figure.Bar
import io.github.troymitchell.janus.glass.figure.BarChart
import io.github.troymitchell.janus.glass.figure.Level
import io.github.troymitchell.janus.glass.figure.ProgressRing
import io.github.troymitchell.janus.glass.figure.RollingNumber
import io.github.troymitchell.janus.glass.material.GlassQuality
import io.github.troymitchell.janus.glass.material.GlassSource
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import org.junit.Test

private val Three =
    listOf(Place("Today", Symbols.Today), Place("Activity", Symbols.Activity), Place("Watch", Symbols.Watch))
private val Week = listOf(6240, 8412, 5130, 12034, 9120, 0, 3310).mapIndexed { index, steps ->
    Bar(steps, "MTWTFSS"[index].toString(), "$steps")
}

class ComponentShots : Shots() {
    @Composable
    private fun BoxScope.Content() = Column(
        Modifier.padding(horizontal = Space.margin, vertical = 80.dp),
        verticalArrangement = Arrangement.spacedBy(Space.card),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            ProgressRing(.78f, Modifier.size(200.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    RollingNumber("6,240", Janus.type.hero.copy(fontSize = Janus.type.hero.fontSize * .7f))
                    Text("of 8,000", style = Janus.type.label, color = Janus.colors.quiet)
                }
            }
        }
        Card { BarChart(Week, 3, {}, "Steps", level = Level(8000, "Goal 8,000"), height = 110.dp) }
        Group(title = "Screen") {
            SwitchRow("Raise to wake", true, {}, note = "The screen turns on when you lift your wrist")
            SwitchRow("24-hour clock", false, {}, wish = true)
            LinkRow("Turns off after", {}, value = "15 seconds")
            Slider(60, 5..100, 5, "Brightness", { "$it %" }, {}, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
    }

    @Composable
    private fun BoxScope.Floating(source: GlassSource) {
        StatusCapsule(Status("Connected", "", Symbols.Watch, 82, batteryText = "82%"), {
        }, Modifier.align(Alignment.TopCenter).padding(top = 20.dp), source = source)
        Column(
            Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassButton("Pair a watch", {}, kind = ButtonKind.MAIN, source = source)
                GlassButton("Not now", {}, source = source)
            }
            GlassBar(Three, 0, {}, action = BarAction("Sync", Symbols.Sync) {}, source = source)
        }
    }

    private fun all(name: String, look: Look) = shot(name, look, behind = { Content() }) { Floating(it) }

    @Test fun light() = all("components-light", Look())

    @Test fun dark() = all("components-dark", Look(dark = true))

    @Test fun frost() = all("components-frost", Look(quality = GlassQuality.FROST))

    @Test fun frostDark() = all("components-frost-dark", Look(quality = GlassQuality.FROST, dark = true))

    @Test fun solid() = all("components-solid", Look(quality = GlassQuality.SOLID))

    @Test fun solidDark() = all("components-solid-dark", Look(quality = GlassQuality.SOLID, dark = true))

    @Test fun large() = all("components-large", Look(font = 2f))

    @Test fun rtl() = all("components-rtl", Look(rtl = true))

    private fun held(name: String, look: Look) = shot(
        name,
        look,
        behind = { Content() },
        act = {
            rule.onRoot().performTouchInput { down(Offset(width * .42f, height - 56.dp.toPx())) }
            rule.mainClock.advanceTimeBy(600)
        },
    ) { Floating(it) }

    @Test fun held() = held("bar-held-light", Look())

    @Test fun heldDark() = held("bar-held-dark", Look(dark = true))

    /** At rest, under a finger, and when it cannot be used. */
    private fun buttons(name: String, look: Look) = shot(
        name,
        look,
        size = "h460dp",
        behind = { },
        act = {
            listOf("Main", "Plain", "Grave").forEachIndexed { row, kind ->
                rule.onAllNodesWithText(kind).assertCountEquals(6)
                rule.onAllNodesWithText(kind)[1].performTouchInput { down(row, center) }
                rule.onAllNodesWithText(kind)[4].performTouchInput { down(row + 3, center) }
            }
            rule.mainClock.advanceTimeBy(600)
        },
    ) { source ->
        Column(
            Modifier.align(Alignment.Center).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val kinds = listOf("Main" to ButtonKind.MAIN, "Plain" to ButtonKind.PLAIN, "Grave" to ButtonKind.GRAVE)
            kinds.forEach { (text, kind) ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(true, true, false).forEach {
                        GlassButton(text, {}, Modifier.weight(1f), kind = kind, enabled = it, source = source)
                    }
                }
            }
            kinds.forEach { (text, kind) ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(true, true, false).forEach {
                        SolidButton(text, {}, Modifier.weight(1f), kind = kind, enabled = it)
                    }
                }
            }
        }
    }

    @Test fun buttons() = buttons("buttons-light", Look())

    @Test fun buttonsDark() = buttons("buttons-dark", Look(dark = true))

    @Test fun buttonsFrost() = buttons("buttons-frost", Look(quality = GlassQuality.FROST))
}

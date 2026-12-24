// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
import io.github.troymitchell.janus.glass.control.ButtonKind
import io.github.troymitchell.janus.glass.control.GlassButton
import io.github.troymitchell.janus.glass.control.SolidButton
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.figure.BeginSky
import io.github.troymitchell.janus.glass.figure.LivingBackground
import io.github.troymitchell.janus.glass.figure.LocalSkyWords
import io.github.troymitchell.janus.glass.figure.SkyWords
import io.github.troymitchell.janus.glass.figure.inSky
import io.github.troymitchell.janus.glass.material.GlassQuality
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import org.junit.Test

/** The background over a day, and below it with the goal reached. And the one before there is a watch. */
class SkyShots : Shots() {
    private val words = SkyWords()

    private fun sky(name: String, look: Look) = shot(name, look, "w800dp-h500dp-160dpi", front = {
        Column {
            listOf(0f, 1f).forEach { warmth ->
                Row(Modifier.weight(1f)) {
                    listOf(1f, 6f, 8f, 11f, 14f, 17f, 20f, 23f).forEach { hour ->
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            LivingBackground(hour, warmth)
                            Text("${hour.toInt()} h", Modifier.align(Alignment.Center).fillMaxWidth(), Janus.type.label)
                        }
                    }
                }
            }
        }
    })

    @Test fun light() = sky("sky-light", Look())

    @Test fun dark() = sky("sky-dark", Look(dark = true))

    /**
     * The sky of the first steps with what stands on it: words, and the button that leads on, at rest,
     * under a finger and when it cannot be used, of glass and solid.
     */
    private fun begin(name: String, look: Look, size: String? = null) = shot(
        name,
        look,
        size,
        behind = { BeginSky(shown = true, words) },
        act = {
            rule.onAllNodesWithText("Begin").assertCountEquals(6)
            rule.onAllNodesWithText("Begin")[1].performTouchInput { down(0, center) }
            rule.onAllNodesWithText("Begin")[4].performTouchInput { down(1, center) }
            rule.mainClock.advanceTimeBy(600)
        },
    ) { source ->
        Column(
            Modifier.align(Alignment.Center).padding(horizontal = Space.margin),
            verticalArrangement = Arrangement.spacedBy(Space.card),
        ) {
            CompositionLocalProvider(LocalSkyWords provides words) {
                Text("Words on the sky", Modifier.inSky(), style = Janus.type.title)
                Text("And what is said more quietly.", Modifier.inSky(), color = Janus.colors.quiet)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.card)) {
                listOf(true, true, false).forEach {
                    GlassButton(
                        "Begin",
                        {},
                        Modifier.weight(1f),
                        kind = ButtonKind.BEGIN,
                        enabled = it,
                        source = source,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.card)) {
                listOf(true, true, false).forEach {
                    SolidButton("Begin", {}, Modifier.weight(1f), kind = ButtonKind.BEGIN, enabled = it)
                }
            }
        }
    }

    @Test fun beginLight() = begin("begin-light", Look())

    @Test fun beginDark() = begin("begin-dark", Look(dark = true))

    @Test fun beginFrost() = begin("begin-frost-dark", Look(dark = true, quality = GlassQuality.FROST))

    @Test fun beginWide() = begin("begin-wide-dark", Look(dark = true), "w914dp-h411dp-land")
}

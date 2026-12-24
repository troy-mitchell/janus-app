// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.control.BarAction
import io.github.troymitchell.janus.glass.control.GlassBar
import io.github.troymitchell.janus.glass.control.Place
import io.github.troymitchell.janus.glass.control.Status
import io.github.troymitchell.janus.glass.control.StatusCapsule
import io.github.troymitchell.janus.glass.control.Symbols
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.figure.BeginSky
import io.github.troymitchell.janus.glass.figure.LivingBackground
import io.github.troymitchell.janus.glass.figure.LocalSkyWords
import io.github.troymitchell.janus.glass.figure.ProgressRing
import io.github.troymitchell.janus.glass.figure.SkyWords
import io.github.troymitchell.janus.glass.figure.inSky
import io.github.troymitchell.janus.glass.material.GlassGroup
import io.github.troymitchell.janus.glass.material.GlassStyle
import io.github.troymitchell.janus.glass.material.glass
import io.github.troymitchell.janus.glass.material.glassPiece
import io.github.troymitchell.janus.glass.material.glassSource
import io.github.troymitchell.janus.glass.material.rememberGlassGroup
import io.github.troymitchell.janus.glass.material.rememberGlassSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Glass costs nothing while nothing changes. */
class RestTest : Bench() {
    /** What the window does when a frame is due: records again what is invalid, and only that. */
    private fun frame() {
        rule.onRoot().captureToImage()
    }

    @Test
    fun `glass is drawn when what lies behind it changes, and only then`() {
        lateinit var group: GlassGroup
        var color by mutableStateOf(Color.Red)
        show {
            val source = rememberGlassSource(null)
            group = rememberGlassGroup()
            Box(Modifier.fillMaxSize().glassSource(source).drawBehind { drawRect(color) })
            Box(Modifier.align(Alignment.Center).glass(group, GlassStyle.Bar, source)) {
                Box(Modifier.size(200.dp, 64.dp).glassPiece(group, 32.dp))
            }
        }
        frame()
        val first = group.draws
        assertTrue("it was drawn", first > 0)
        repeat(5) {
            rule.mainClock.advanceTimeBy(1_000)
            frame()
        }
        assertEquals("nothing changed", first, group.draws)
        rule.runOnIdle { color = Color.Blue }
        repeat(5) { frame() }
        // Its layers take the new content by themselves, so one more recording is the most there can be
        assertTrue("${group.draws - first} for one change", group.draws - first <= 1)
    }

    @Test
    fun `at rest nothing asks for a frame`() {
        lateinit var view: View
        var share by mutableStateOf(.4f)
        show {
            view = LocalView.current
            val source = rememberGlassSource(null)
            Box(Modifier.fillMaxSize().glassSource(source)) {
                LivingBackground(10f, .5f)
                ProgressRing(share, Modifier.align(Alignment.Center).size(240.dp)) {}
            }
            StatusCapsule(Status("Connected", "Connected", Symbols.Watch, 82, batteryText = "82%"), {}, source = source)
            GlassBar(listOf(Place("Today", Symbols.Today), Place("Watch", Symbols.Watch)), 0, {
            }, Modifier.align(Alignment.BottomCenter), BarAction("Sync", Symbols.Sync) {}, source = source)
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(3_000)
        frame()
        rule.mainClock.autoAdvance = false
        repeat(100) {
            rule.mainClock.advanceTimeBy(100)
            assertFalse("after ${it * 100} ms", rule.runOnUiThread { view.isDirty })
        }
        rule.runOnIdle { share = .8f }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(100)
        assertTrue("the test sees when something moves", rule.runOnUiThread { view.isDirty })
    }

    @Test
    fun `the sky of the first steps stands still, also after a word on it has moved`() {
        lateinit var view: View
        var down by mutableStateOf(300)
        show {
            view = LocalView.current
            val words = remember { SkyWords() }
            BeginSky(shown = true, words)
            CompositionLocalProvider(LocalSkyWords provides words) {
                Text("Word", Modifier.offset { IntOffset(100, down) }.inSky())
            }
        }
        rule.waitForIdle()
        frame()
        rule.mainClock.autoAdvance = false
        fun rests() = repeat(30) {
            rule.mainClock.advanceTimeBy(100)
            assertFalse("after ${it * 100} ms", rule.runOnUiThread { view.isDirty })
        }
        rests()
        rule.runOnIdle { down = 500 }
        rule.mainClock.advanceTimeBy(100)
        frame()
        rests()
    }
}

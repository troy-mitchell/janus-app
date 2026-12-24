// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import io.github.troymitchell.janus.glass.control.ConfirmSheet
import io.github.troymitchell.janus.glass.control.GlassSheet
import io.github.troymitchell.janus.glass.control.LocalSheetHost
import io.github.troymitchell.janus.glass.control.Pull
import io.github.troymitchell.janus.glass.control.SheetHost
import io.github.troymitchell.janus.glass.control.SheetLayer
import io.github.troymitchell.janus.glass.control.Status
import io.github.troymitchell.janus.glass.control.StatusCapsule
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.control.pulls
import io.github.troymitchell.janus.glass.control.rememberPull
import io.github.troymitchell.janus.glass.material.rememberGlassSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetTest : Bench() {
    private var open by mutableStateOf(true)
    private var done = 0
    private val host = SheetHost()

    private fun sheet(content: @Composable () -> Unit) = show {
        CompositionLocalProvider(LocalSheetHost provides host) {
            content()
            SheetLayer(host, rememberGlassSource(null))
        }
    }

    private fun confirm() = sheet {
        ConfirmSheet(open, "Unpair?", "They forget each other.", "Unpair", "Keep it", {
            done++
            open = false
        }, { open = false })
    }

    private fun assertGone() {
        rule.waitForIdle()
        assertFalse(open)
        assertFalse(host.open)
        assertEquals(0f, host.covered, 0f)
        rule.onNodeWithText("Unpair?").assertDoesNotExist()
    }

    @Test
    fun `a sheet tells TalkBack its name and makes room below`() {
        confirm()
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Unpair?")).assertIsDisplayed()
        assertEquals(1f, host.covered, .001f)
    }

    @Test
    fun `only its own button does what cannot be undone`() {
        confirm()
        rule.onNodeWithText("Keep it").performClick()
        assertGone()
        assertEquals(0, done)
        open = true
        rule.onNodeWithText("Unpair").performClick()
        assertGone()
        assertEquals(1, done)
    }

    @Test
    fun `beside it is the way out, also for TalkBack`() {
        confirm()
        rule.onNodeWithContentDescription("Close").performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
        assertGone()
        assertEquals(0, done)
    }

    @Test
    fun `back closes the sheet and nothing else`() {
        val back = DirectNavigationEventInput()
        sheet {
            val dispatcher = LocalNavigationEventDispatcherOwner.current!!.navigationEventDispatcher
            DisposableEffect(dispatcher) {
                dispatcher.addInput(back)
                onDispose { dispatcher.removeInput(back) }
            }
            GlassSheet(open, "Unpair?", { open = false }) { Text("Text") }
        }
        rule.waitForIdle()
        rule.runOnUiThread { back.backCompleted() }
        assertGone()
    }

    @Test
    fun `it is pulled away, and comes back from a short pull`() {
        confirm()
        fun pull(by: Float) = rule.onNodeWithText("Unpair?").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, by / 10)) }
            advanceEventTime(500)
            up()
        }
        pull(60f)
        rule.waitForIdle()
        assertTrue(open)
        assertEquals(1f, host.covered, .001f)
        pull(600f)
        assertGone()
    }

    private lateinit var pull: Pull
    private var syncs by mutableStateOf(true)
    private var there by mutableStateOf(true)

    /** A list to pull. [onSync] may take the sync away, as a watch does that has started one. */
    private fun list(onSync: () -> Unit = {}) = show {
        pull = rememberPull()
        if (there) {
            Column(
                Modifier.testTag("list").pulls(pull, syncs) {
                    done++
                    onSync()
                }.fillMaxSize().verticalScroll(rememberScrollState()),
            ) { Box(Modifier.height(2000.dp)) }
        }
        StatusCapsule(Status("Connected", "Connected"), {}, pull = pull)
    }

    private fun drag(vararg by: Float, letGo: Boolean = true) = rule.onNodeWithTag("list").performTouchInput {
        down(center)
        by.forEach { way -> repeat(10) { moveBy(Offset(0f, way.dp.toPx() / 10)) } }
        if (letGo) {
            advanceEventTime(500)
            up()
        }
    }

    private fun assertAtRest() {
        rule.waitForIdle()
        assertEquals(0f, pull.distance, 0f)
        assertFalse(pull.ripe)
    }

    @Test
    fun `pulling far enough syncs once, and less does nothing`() {
        list()
        drag(80f)
        assertAtRest()
        assertEquals(0, done)
        drag(200f)
        assertAtRest()
        assertEquals(1, done)
    }

    @Test
    fun `a pull that is taken back does not sync`() {
        list()
        drag(200f, -160f)
        assertAtRest()
        assertEquals(0, done)
    }

    @Test
    fun `one pull is one sync, also when the sync makes the next one unavailable`() {
        list { syncs = false }
        drag(200f)
        assertAtRest()
        assertEquals(1, done)
        drag(200f)
        assertAtRest()
        rule.runOnIdle { syncs = true }
        drag(20f)
        drag(-20f)
        assertAtRest()
        assertEquals("only the first pull was one", 1, done)
        drag(200f)
        assertAtRest()
        assertEquals("the next one is again", 2, done)
    }

    @Test
    fun `what is out goes back when the watch goes away under the finger`() {
        list()
        drag(200f, letGo = false)
        rule.runOnIdle { syncs = false }
        rule.onNodeWithTag("list").performTouchInput { up() }
        assertAtRest()
        assertEquals(0, done)
    }

    @Test
    fun `leaving the page leaves nothing out`() {
        list()
        drag(200f, letGo = false)
        rule.runOnIdle { there = false }
        assertAtRest()
        rule.onRoot().performTouchInput { up() }
        rule.runOnIdle { there = true }
        drag(200f, letGo = false)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("list").performTouchInput { up() }
        rule.mainClock.advanceTimeBy(64)
        assertTrue("on its way", pull.distance > 0f)
        rule.runOnUiThread { there = false }
        rule.mainClock.advanceTimeByFrame()
        assertAtRest()
    }

    @Test
    fun `a finger that comes back stops the way back`() {
        list()
        rule.mainClock.autoAdvance = false
        drag(80f)
        rule.mainClock.advanceTimeBy(64)
        val out = pull.distance
        assertTrue("on its way", out > 0f)
        drag(60f, letGo = false)
        val held = pull.distance
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals("it stays under the finger", held, pull.distance, 0f)
        rule.onNodeWithTag("list").performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        assertAtRest()
        assertEquals(0, done)
    }
}

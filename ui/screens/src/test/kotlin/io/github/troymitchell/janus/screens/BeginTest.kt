// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import io.github.troymitchell.janus.glass.figure.LocalSkyWords
import io.github.troymitchell.janus.glass.figure.SkyWords
import io.github.troymitchell.janus.glass.material.GlassQuality
import io.github.troymitchell.janus.glass.theme.JanusTheme
import io.github.troymitchell.janus.model.FoundWatch
import io.github.troymitchell.janus.model.PairingStep
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.WatchId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The pages before there is a watch, which stand in a sky of their own. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h914dp-420dpi")
class BeginTest {
    @get:Rule
    val rule = createComposeRule()

    private val watches = listOf(
        FoundWatch(WatchId("1"), "Ada's watch", -48, false),
        FoundWatch(WatchId("2"), "HK10 Pro Max+", -66, false),
        FoundWatch(WatchId("3"), "Janus 4F2A", -79, true),
    )

    private val pages: Map<String, @Composable () -> Unit> = buildMap {
        RadioState.entries.forEach { radio ->
            put("welcome, $radio", { WelcomeScreen(PairingView.Welcome(), radio, {}, {}) })
        }
        put("welcome, refused", {
            WelcomeScreen(PairingView.Welcome(refused = true, blocked = true), RadioState.NOT_ALLOWED, {}, {})
        })
        put("find, nothing", { FindScreen(emptyList(), RadioState.READY, {}, {}, {}) })
        put("find", { FindScreen(watches, RadioState.READY, {}, {}, {}) })
        put("find, off", { FindScreen(emptyList(), RadioState.OFF, {}, {}, {}) })
        listOf(
            PairingStep.Connecting,
            PairingStep.Comparing,
            PairingStep.SettingUp,
            PairingStep.Paired(Identity),
            PairingStep.Failed(Problem.PAIRING_REFUSED),
        ).forEach { step ->
            put("$step", {
                PairingScreen(PairingView.Running(WatchId("1"), "Ada's watch", step), {}, {}, known = false)
            })
        }
    }

    /** On glass a word needs no clear sky: the glass sees to its contrast. */
    private val onGlass = listOf(
        R.string.welcome_find,
        R.string.welcome_turn_on,
        R.string.welcome_settings,
        R.string.pair_cancel,
        R.string.pair_again,
        R.string.pair_other,
    )

    private fun everyWord(font: Float) {
        val app = RuntimeEnvironment.getApplication()
        val buttons = onGlass.map(app::getString)
        var page by mutableStateOf(pages.keys.first())
        val words = SkyWords()
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
                JanusTheme(dark = true, GlassQuality.LENS, motion = false) {
                    CompositionLocalProvider(LocalSkyWords provides words) { pages.getValue(page)() }
                }
            }
        }
        pages.keys.forEach { name ->
            page = name
            // Some of them wait for something, and never come to rest
            rule.mainClock.advanceTimeBy(3_000)
            val texts = SemanticsMatcher("has a text") { SemanticsProperties.Text in it.config }
            val inSky = rule.onAllNodes(texts, useUnmergedTree = true).fetchSemanticsNodes().filter { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().none { it.text in buttons }
            }.filterNot { it.boundsInRoot.isEmpty }
            assertTrue("$name has words", inSky.isNotEmpty())
            inSky.forEach {
                assertTrue("$name: ${it.config[SemanticsProperties.Text]}", words.cover(it.boundsInRoot))
            }
        }
    }

    @Test
    fun `behind the words of every page there are no stars`() = everyWord(1f)

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `behind large words on a small phone there are none either`() = everyWord(2f)

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `where there is little room the sun fades behind the name of another watch`() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            JanusTheme(dark = false, GlassQuality.LENS, motion = false) {
                FindScreen(watches, RadioState.READY, {}, {}, {})
            }
        }
        rule.mainClock.advanceTimeBy(3_000)
        val name = rule.onNodeWithText("paired before", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        // How blue the light is: the sun is much more so than ink and ground
        val blue = (name.left.toInt()..name.right.toInt()).maxOf { x ->
            (name.top.toInt()..name.bottom.toInt()).maxOf { y -> pixels[x, y].blue - pixels[x, y].red }
        }
        assertTrue("$blue", blue < .15f)
    }

    @Test
    fun `at rest the first page asks for no frame`() {
        lateinit var view: View
        rule.setContent {
            view = LocalView.current
            JanusTheme(dark = true, GlassQuality.LENS, motion = true) {
                JanusContent(PlayCenter(), PlayHistory(), PlayAccess()) { Now }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(3_000)
        rule.onRoot().captureToImage()
        repeat(50) {
            rule.mainClock.advanceTimeBy(100)
            assertFalse("after ${it * 100} ms", rule.runOnUiThread { view.isDirty })
        }
    }
}

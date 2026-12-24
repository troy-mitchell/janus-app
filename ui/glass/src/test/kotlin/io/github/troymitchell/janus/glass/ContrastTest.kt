// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import io.github.troymitchell.janus.glass.control.BEGIN_TINT
import io.github.troymitchell.janus.glass.control.GRAVE_TINT
import io.github.troymitchell.janus.glass.control.MAIN_TINT
import io.github.troymitchell.janus.glass.control.OFF
import io.github.troymitchell.janus.glass.control.OFF_SYMBOL
import io.github.troymitchell.janus.glass.material.DarkTone
import io.github.troymitchell.janus.glass.material.GlassTone
import io.github.troymitchell.janus.glass.material.LightTone
import io.github.troymitchell.janus.glass.theme.DarkColors
import io.github.troymitchell.janus.glass.theme.JanusColors
import io.github.troymitchell.janus.glass.theme.LightColors
import io.github.troymitchell.janus.glass.theme.PRESSED
import kotlin.math.pow
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG 2.2: 4.5:1 for text, 3:1 for what else has to be told apart. */
class ContrastTest {
    private val both = listOf(LightColors to LightTone, DarkColors to DarkTone)

    /** Colors of everything that could lie under glass, 17 steps of each channel. */
    private val contents = sequence {
        for (r in 0..16) for (g in 0..16) for (b in 0..16) yield(Color(r / 16f, g / 16f, b / 16f))
    }

    private fun distance(a: Color, b: Color): Float {
        val (one, other) = listOf(a, b).map { it.convert(ColorSpaces.Oklab) }
        return sqrt((one.red - other.red).pow(2) + (one.green - other.green).pow(2) + (one.blue - other.blue).pow(2))
    }

    private fun contrast(text: Color, ground: Color): Float {
        val a = text.compositeOver(ground).luminance()
        val b = ground.luminance()
        return (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
    }

    @Test
    fun `text on glass is readable over any content`() = both.forEach { (colors, tone) ->
        contents.forEach { content ->
            val glass = tone.over(content)
            assertTrue("ink over $content", contrast(colors.ink, glass) >= 4.5f)
            assertTrue("quiet ink over $content", contrast(colors.quietOnGlass, glass) >= 4.5f)
        }
    }

    @Test
    fun `glass that cannot decide point by point is readable as well`() = both.forEach { (colors, tone) ->
        contents.forEach { content ->
            val glass = tone.veil.copy(alpha = tone.constant).compositeOver(content)
            assertTrue("quiet ink over $content", contrast(colors.quietOnGlass, glass) >= 4.5f)
        }
    }

    @Test
    fun `glass stays clear where text can be read anyway`() {
        fun GlassTone.least(content: Color) = assertEquals(least, amount(content), .001f)
        LightTone.least(LightColors.ground)
        DarkTone.least(DarkColors.ground)
        assertTrue(LightTone.amount(Color.Black) > .7f)
        assertTrue(DarkTone.amount(Color.White) > .7f)
    }

    @Test
    fun `text is readable on all solid grounds`() = both.forEach { (colors, _) ->
        listOf(colors.ground, colors.surface, colors.solidGlass).forEach { ground ->
            assertTrue(contrast(colors.ink, ground) >= 4.5f)
            assertTrue("quiet on $ground", contrast(colors.quiet, ground) >= 4.5f)
        }
        // On the well of a round button or of the segments
        assertTrue(contrast(colors.quiet, colors.well.compositeOver(colors.ground)) >= 4.5f)
        assertTrue(contrast(colors.onMotion, colors.motion) >= 4.5f)
        assertTrue(contrast(colors.onGrave, colors.grave) >= 4.5f)
        assertTrue(contrast(colors.begin.onAccent, colors.begin.accent) >= 4.5f)
    }

    /** That no star is behind a word is in BeginSkyTest and, for the words of each page, in BeginTest of ui:screens. */
    @Test
    fun `words in the sky of the first steps are readable at any height`() = both.forEach { (colors, _) ->
        val (warm, cool) = colors.begin.glow
        for (height in 0..200) {
            val sky = at(colors.begin.sky, height / 200f)
            // Where a glow is strongest. No place has more than both
            val grounds = listOf(sky, warm.compositeOver(sky), cool.compositeOver(warm.compositeOver(sky)))
            grounds.forEach { ground ->
                assertTrue("ink at $height", contrast(colors.ink, ground) >= 4.5f)
                assertTrue(
                    "quiet at $height: ${contrast(colors.quiet, ground)}",
                    contrast(colors.quiet, ground) >= 4.5f,
                )
            }
        }
    }

    @Test
    fun `the mark can be told from the sun it stands on`() = both.forEach { (colors, _) ->
        // The words beside it say the same, so that it may be less towards the warm side
        assertTrue(contrast(colors.begin.onSun, at(colors.begin.sun, .5f)) >= 3f)
    }

    /** The color of a gradient, mixed as a brush does it: channel by channel. */
    private fun at(stops: List<Pair<Float, Color>>, share: Float): Color {
        val after = stops.indexOfFirst { it.first >= share }
        if (after <= 0) return if (after == 0) stops.first().second else stops.last().second
        val (from, a) = stops[after - 1]
        val (to, b) = stops[after]
        val part = (share - from) / (to - from)
        fun mix(one: Float, other: Float) = one + (other - one) * part
        return Color(mix(a.red, b.red), mix(a.green, b.green), mix(a.blue, b.blue))
    }

    @Test
    fun `text on a colored glass button is readable`() = both.forEach { (colors, tone) ->
        contents.forEach { content ->
            fun button(color: Color, alpha: Float) = color.copy(alpha = alpha).compositeOver(tone.over(content))
            assertTrue("main over $content", contrast(colors.onMotion, button(colors.motion, MAIN_TINT)) >= 4.5f)
            assertTrue("grave over $content", contrast(colors.onGrave, button(colors.grave, GRAVE_TINT)) >= 4.5f)
            val begin = button(colors.begin.accent, BEGIN_TINT)
            assertTrue("begin over $content", contrast(colors.begin.onAccent, begin) >= 4.5f)
        }
    }

    @Test
    fun `colors that mean something can be told from their ground`() = both.forEach { (colors, _) ->
        fun JanusColors.marks() = listOf(motion, heart, power, warning)
        colors.marks().forEach { assertTrue("$it", contrast(it, colors.surface) >= 3f) }
        // What takes something away, what needs the user and what is a reading: far apart in OKLab,
        // where .02 is a difference one just sees
        val apart = listOf(colors.warning, colors.heart).map { distance(colors.grave, it) }
        assertTrue("$apart", apart.all { it > .1f })
    }

    @Test
    fun `a pressed button is readable in every form of the material`() = both.forEach { (colors, tone) ->
        val press = colors.ink.copy(alpha = PRESSED)
        val labels = listOf(
            Triple("main", colors.onMotion, colors.motion.copy(alpha = MAIN_TINT)),
            Triple("grave", colors.onGrave, colors.grave.copy(alpha = GRAVE_TINT)),
            Triple("begin", colors.begin.onAccent, colors.begin.accent.copy(alpha = BEGIN_TINT)),
            Triple("plain", colors.ink, Color.Transparent),
        )
        labels.forEach { (name, text, tint) ->
            contents.forEach { content ->
                // The light under the finger is part of the content: it lies below veil and tint
                val glass =
                    listOf(
                        tone.over(content),
                        tone.veil.copy(alpha = tone.constant).compositeOver(content),
                        colors.solidGlass,
                    )
                glass.forEach {
                    assertTrue(
                        "$name over $content",
                        contrast(text, press.compositeOver(press.compositeOver(tint.compositeOver(it)))) >= 4.5f,
                    )
                }
            }
            val solid = if (tint == Color.Transparent) colors.well else tint.copy(alpha = 1f)
            listOf(colors.ground, colors.surface).forEach {
                assertTrue(
                    "$name on solid ground",
                    contrast(text, press.compositeOver(solid.compositeOver(it))) >= 4.5f,
                )
            }
        }
    }

    @Test
    fun `what cannot be used now can still be read`() = both.forEach { (colors, tone) ->
        fun Color.off() = copy(alpha = alpha * OFF)
        listOf(colors.motion, colors.grave, colors.begin.accent, colors.well).forEach { fill ->
            listOf(colors.ground, colors.surface).forEach {
                assertTrue(
                    "$fill",
                    contrast(colors.quiet, fill.off().compositeOver(it)) >= 4.5f,
                )
            }
        }
        val tints = listOf(
            colors.motion.copy(alpha = MAIN_TINT),
            colors.grave.copy(alpha = GRAVE_TINT),
            colors.begin.accent.copy(alpha = BEGIN_TINT),
        )
        tints.forEach { tint ->
            contents.forEach {
                assertTrue(
                    "$tint over $it",
                    contrast(colors.quietOnGlass, tint.off().compositeOver(tone.over(it))) >= 3f,
                )
            }
            // What really lies behind the buttons: ground, cards and the text on them
            listOf(colors.ground, colors.surface).forEach {
                assertTrue(
                    "$tint",
                    contrast(colors.quietOnGlass, tint.off().compositeOver(tone.over(it))) >= 4.5f,
                )
            }
        }
        val symbol = colors.ink.copy(alpha = OFF_SYMBOL)
        listOf(colors.ground, colors.surface).forEach {
            assertTrue(contrast(symbol, colors.well.off().compositeOver(it)) >= 3f)
        }
    }
}

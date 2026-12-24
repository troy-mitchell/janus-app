// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.troymitchell.janus.glass.figure.BeginSky
import io.github.troymitchell.janus.glass.figure.LocalSkyWords
import io.github.troymitchell.janus.glass.figure.MilkyWay
import io.github.troymitchell.janus.glass.figure.SkyWords
import io.github.troymitchell.janus.glass.figure.Stars
import io.github.troymitchell.janus.glass.figure.inSky
import io.github.troymitchell.janus.glass.material.GlassQuality
import io.github.troymitchell.janus.glass.theme.JanusTheme
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BeginSkyTest : Bench() {
    private val phone = Size(1080f, 2400f)
    private val river = MilkyWay(makeStars(15_000))

    private fun List<Stars>.places() = flatMap { group ->
        group.points.toList().chunked(2) { (x, y) -> Offset(x, y) }
    }

    @Test
    fun `the files have the stars that the maker finds`() = listOf(
        Triple("stars_night", R.raw.stars_night, 15_000),
        Triple("stars_dawn", R.raw.stars_dawn, 9_000),
    ).forEach { (name, file, tries) ->
        val made = MilkyWay.write(makeStars(tries))
        val there = ApplicationProvider.getApplicationContext<Context>().resources.openRawResource(file).readBytes()
        if (!made.contentEquals(there)) {
            val new = File("build/stars/$name.bin").apply { parentFile!!.mkdirs() }
            new.writeBytes(made)
            fail("$name is not what StarMaker makes. If that is right, put $new into src/main/res/raw")
        }
    }

    @Test
    fun `a star comes back from a file as it was`() {
        val stars = makeStars(15_000)
        val back = MilkyWay.read(MilkyWay.write(stars).inputStream()).on(phone, 1f)
        val were = MilkyWay(stars).on(phone, 1f)
        assertEquals(were.map { it.look }, back.map { it.look })
        were.zip(back).forEach { (one, other) -> assertArrayEquals(one.points, other.points, .1f) }
    }

    @Test
    fun `thousands of stars are a handful of strokes`() {
        val stars = river.on(phone, 2.625f)
        assertTrue("${stars.places().size} stars", stars.places().size in 2_000..8_000)
        assertTrue("${stars.size} strokes", stars.size <= 15)
    }

    @Test
    fun `the band crosses a screen of any shape`() {
        listOf(Size(411f, 914f), Size(360f, 640f), Size(914f, 411f), Size(1280f, 800f)).forEach { size ->
            val places = river.on(size, 1f).places()
            for (part in 0..3) {
                val here = places.count { it.x / size.width in part / 4f..(part + 1) / 4f && it.y in 0f..size.height }
                assertTrue("$here stars in part $part of $size", here > places.size / 20)
            }
        }
    }

    @Test
    fun `no star touches a word, and all others stay`() {
        val words = listOf(Rect(60f, 700f, 700f, 900f), Rect(400f, 1000f, 1000f, 1100f))
        val all = river.on(phone, 2.625f).places()
        val free = river.on(phone, 2.625f, words).places()
        // The largest star reaches 3 px from its middle
        assertTrue(free.none { place -> words.any { place in it.inflate(3f) } })
        assertTrue("there were some", all.count { place -> words.any { place in it } } > 100)
        fun List<Offset>.elsewhere() = filter { place -> words.none { place in it.inflate(8f) } }
        assertEquals(all.elsewhere(), free.elsewhere())
    }

    /** The brightest point of an area of 110 by 70 dp. */
    private fun brightest(left: Int, top: Int): Float {
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        return (0 until 288).maxOf { x -> (0 until 183).maxOf { y -> pixels[left + x, top + y].luminance() } }
    }

    @Test
    fun `the stars make room where a word comes and are back when it has gone`() {
        var top by mutableStateOf(800)
        show {
            JanusTheme(dark = true, GlassQuality.LENS, motion = true) {
                val words = remember { SkyWords() }
                BeginSky(shown = true, words)
                CompositionLocalProvider(LocalSkyWords provides words) {
                    Box(Modifier.offset { IntOffset(100, top) }.size(110.dp, 70.dp).inSky())
                }
            }
        }
        rule.waitForIdle()
        assertTrue("${brightest(100, 800)}", brightest(100, 800) < .03f)
        rule.runOnIdle { top = 1_800 }
        rule.waitForIdle()
        assertTrue("${brightest(100, 800)}", brightest(100, 800) > .5f)
    }

    @Test
    fun `it gives way to what is behind it without a jump`() {
        var shown by mutableStateOf(true)
        show {
            Box(Modifier.fillMaxSize().background(Color.Black))
            BeginSky(shown, remember { SkyWords() })
        }
        rule.waitForIdle()
        fun light() = rule.onRoot().captureToImage().toPixelMap()[5, 2_300].red
        val before = light()
        assertTrue("the morning is bright", before > .9f)
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { shown = false }
        val steps = List(120) {
            rule.mainClock.advanceTimeByFrame()
            light()
        }
        assertTrue("$steps", (listOf(before) + steps).zipWithNext().all { (one, next) -> abs(one - next) < .12f })
        assertEquals("nothing is left of it", 0f, steps.last(), 0f)
    }
}

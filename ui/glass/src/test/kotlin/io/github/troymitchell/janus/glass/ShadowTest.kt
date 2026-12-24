// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.control.Lens
import io.github.troymitchell.janus.glass.control.Slider
import io.github.troymitchell.janus.glass.material.GlassQuality
import io.github.troymitchell.janus.glass.material.GlassStyle
import io.github.troymitchell.janus.glass.material.glass
import io.github.troymitchell.janus.glass.material.glassSource
import io.github.troymitchell.janus.glass.material.rememberGlassSource
import io.github.troymitchell.janus.glass.material.shadowLayer
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A shadow gets weaker with the distance and has no edge, also while the glass above it fades. */
class ShadowTest : Bench() {
    private val white = Color.White

    @Composable
    private fun BoxScope.Ground() = Box(Modifier.matchParentSize().background(white))

    /** On the way out from a corner of [box] there is a shadow, and no step between neighbors. */
    private fun assertNoEdge(box: Rect) {
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        val density = rule.density.density
        // This far inside the corner the round glass is still some way off
        val x = (box.right - 2 * density).toInt()
        val y = (box.bottom - 2 * density).toInt()
        val lines = listOf(
            List((70 * density).toInt()) { pixels[x + it, y].red },
            List((70 * density).toInt()) { pixels[x, y + it].red },
        )
        lines.forEach { line ->
            val step = line.zipWithNext { a, b -> abs(a - b) }.max() * 255
            assertTrue("a step of $step", step <= 4f)
            assertTrue("there is a shadow", line.first() < .98f)
        }
    }

    private fun fades(style: GlassStyle, quality: GlassQuality) {
        var box = Rect.Zero
        show(quality = quality, dark = true) {
            Ground()
            val source = rememberGlassSource(null, white)
            Box(
                Modifier.align(Alignment.Center).onGloballyPositioned { box = it.boundsInRoot() }
                    .shadowLayer(style.reach) {
                        alpha = .9f
                    }.glass(style, 1000.dp, source = source).size(160.dp, 64.dp),
            )
        }
        rule.waitForIdle()
        with(rule.density) {
            assertEquals("it takes no more room than without", Size(160.dp.toPx(), 64.dp.toPx()), box.size)
        }
        assertNoEdge(box)
    }

    @Test
    fun `a bar that fades keeps its shadow`() = fades(GlassStyle.Bar, GlassQuality.LENS)

    @Test
    fun `so does a capsule, without the shader`() = fades(GlassStyle.Button, GlassQuality.FROST)

    @Test
    fun `so does a capsule without transparency`() = fades(GlassStyle.Button, GlassQuality.SOLID)

    @Test
    fun `so does the lens under a finger`() {
        lateinit var box: Rect
        show(dark = true) {
            Ground()
            val source = rememberGlassSource(null, white)
            Box(Modifier.fillMaxSize().glassSource(source))
            Lens(source, { .6f }, { 0f }, {
                Rect(Offset(100.dp.toPx(), 200.dp.toPx()), Size(120.dp.toPx(), 56.dp.toPx()))
            }, Modifier.fillMaxSize(), grow = 0f)
        }
        with(rule.density) { box = Rect(Offset(100.dp.toPx(), 200.dp.toPx()), Size(120.dp.toPx(), 56.dp.toPx())) }
        rule.waitForIdle()
        assertNoEdge(box)
    }

    @Test
    fun `so does the thumb of a slider that cannot be used`() {
        show {
            Ground()
            Box(Modifier.offset(40.dp, 40.dp).width(200.dp)) {
                Slider(0, 0..100, 5, "Brightness", { "$it" }, {}, enabled = false)
            }
        }
        rule.waitForIdle()
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        // At the lowest value the thumb touches the end of the slider
        val beside = with(rule.density) { pixels[40.dp.roundToPx() - 2, 66.dp.roundToPx()].red }
        assertTrue("there is a shadow", beside < .985f)
    }
}

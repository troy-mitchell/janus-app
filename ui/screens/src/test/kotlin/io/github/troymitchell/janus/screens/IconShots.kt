// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.alpha
import io.github.troymitchell.janus.glass.PHONE
import io.github.troymitchell.janus.glass.picture
import io.github.troymitchell.janus.glass.theme.continuousPath
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The icon as launchers cut it, in its own colors and in those of a wallpaper, and as a notification has it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class IconShots {
    @get:Rule
    val rule = createComposeRule()

    /** Of a mask with a side of 1, how far its corners are round. */
    private val masks = listOf(.5f, .28f, .04f)

    private val icon
        get() = RuntimeEnvironment.getApplication().getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable

    private fun shot(name: String, ground: Color, ink: Color, wallpaper: Pair<Color, Color>) {
        rule.setContent {
            Column(
                Modifier.background(ground).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                listOf(96.dp, 48.dp, 24.dp).forEach { size ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        masks.forEach { Cut(icon, size, it) }
                    }
                }
                // A finger drags it and the picture lags behind, or it grows as the app opens
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Cut(icon, 96.dp, masks[1], shift = Offset(1f, 1f))
                    Cut(icon, 96.dp, masks[1], shift = Offset(-1f, -1f))
                    Cut(icon, 96.dp, masks[1], zoom = 1 / 1.5f)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(96.dp, 48.dp, 24.dp).forEach { Cut(icon, it, masks[0], wallpaper = wallpaper) }
                    listOf(48.dp, 24.dp, 16.dp).forEach { size ->
                        // One for each size: it keeps what it has drawn
                        val mark = painterResource(R.drawable.janus_mark)
                        Spacer(
                            Modifier.size(size).drawBehind {
                                with(mark) { draw(this@drawBehind.size, colorFilter = ColorFilter.tint(ink)) }
                            },
                        )
                    }
                }
            }
        }
        rule.onRoot().picture(name)
    }

    @Test
    fun light() = shot("icon-light", Color(0xFFC9D2DA), Color.Black, Color(0xFFD5E4F7) to Color(0xFF2B4A6B))

    @Test
    fun dark() = shot("icon-dark", Color(0xFF16181C), Color.White, Color(0xFF2B4A6B) to Color(0xFFD5E4F7))

    @Test
    fun `each density has its own picture, which fills the canvas`() {
        assertNotNull(icon.monochrome)
        mapOf("mdpi" to 108, "hdpi" to 162, "xhdpi" to 216, "xxhdpi" to 324, "xxxhdpi" to 432).forEach { (name, side) ->
            RuntimeEnvironment.setQualifiers("+$name")
            val picture = (icon.background as BitmapDrawable).bitmap
            // Anything else would have been scaled by the system
            assertEquals(name, side to side, picture.width to picture.height)
            val clear = (0 until side).any { x -> (0 until side).any { y -> picture.getPixel(x, y).alpha < 255 } }
            assertFalse("$name lets something through", clear)
        }
    }
}

/**
 * What a launcher does: the middle two thirds in a shape with [round] corners. [shift] moves the picture
 * as far as the format allows. [zoom] below 1 shows more of it; at two thirds the whole canvas.
 */
@Composable
private fun Cut(
    icon: AdaptiveIconDrawable,
    size: Dp,
    round: Float,
    shift: Offset = Offset.Zero,
    zoom: Float = 1f,
    wallpaper: Pair<Color, Color>? = null,
) = Spacer(
    Modifier.size(size).drawBehind {
        val width = this.size.width
        clipPath(continuousPath(Rect(Offset.Zero, this.size), width * round)) {
            val side = (width * 1.5f * zoom).roundToInt()
            val edge = (width - side) / 2
            if (wallpaper != null) drawRect(wallpaper.first)
            translate(edge * (1 + shift.x), edge * (1 + shift.y)) {
                drawIntoCanvas { canvas ->
                    val layers = if (wallpaper == null) {
                        listOf(icon.background, icon.foreground)
                    } else {
                        listOf(icon.monochrome)
                    }
                    layers.filterNotNull().forEach {
                        it.setBounds(0, 0, side, side)
                        if (wallpaper != null) it.setTint(wallpaper.second.toArgb())
                        it.draw(canvas.nativeCanvas)
                    }
                }
            }
        }
    },
)

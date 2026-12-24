// SPDX-License-Identifier: GPL-3.0-only
package org.troy_y.janus.screens

import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.troy_y.janus.glass.PHONE
import org.troy_y.janus.glass.picture
import org.troy_y.janus.glass.theme.continuousPath

/** The icon as launchers cut it, in its own colors and in those of a wallpaper. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class IconShots {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun icon() {
        rule.setContent {
            val icon = LocalResources.current.getDrawable(R.mipmap.ic_launcher, null) as AdaptiveIconDrawable
            assertNotNull(icon.monochrome)
            val mark = painterResource(R.drawable.janus_mark)
            Row(
                Modifier.background(Color(0xFFB9C4CE)).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Layers(icon, 96.dp, 48.dp, null)
                Layers(icon, 96.dp, 26.dp, null)
                Layers(icon, 40.dp, 20.dp, null)
                Layers(icon, 56.dp, 28.dp, Color(0xFF2B4A6B))
                Spacer(
                    Modifier.size(24.dp).drawBehind {
                        with(mark) { draw(size, colorFilter = ColorFilter.tint(Color.Black)) }
                    },
                )
            }
        }
        rule.onRoot().picture("icon")
    }
}

/** What a launcher does: the middle two thirds, in a shape with corners of [round]. */
@Composable
private fun Layers(icon: AdaptiveIconDrawable, size: Dp, round: Dp, wallpaper: Color?) = Spacer(
    Modifier.size(size).drawBehind {
        clipPath(continuousPath(Rect(Offset.Zero, this.size), round.toPx())) {
            val side = (this.size.width * 1.5f).toInt()
            translate(-this.size.width / 4, -this.size.width / 4) {
                if (wallpaper != null) drawRect(Color(0xFFD5E4F7), size = this.size * 1.5f)
                drawIntoCanvas { canvas ->
                    val layers = if (wallpaper == null) {
                        listOf(icon.background, icon.foreground)
                    } else {
                        listOf(icon.monochrome)
                    }
                    layers.filterNotNull().forEach {
                        it.setBounds(0, 0, side, side)
                        if (wallpaper != null) it.setTint(wallpaper.toArgb())
                        it.draw(canvas.nativeCanvas)
                    }
                }
            }
        }
    },
)

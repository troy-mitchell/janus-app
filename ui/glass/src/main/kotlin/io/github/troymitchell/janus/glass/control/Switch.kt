// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.troymitchell.janus.glass.material.GlassStyle
import io.github.troymitchell.janus.glass.material.glassSource
import io.github.troymitchell.janus.glass.material.rememberGlassSource
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Springs
import io.github.troymitchell.janus.glass.theme.continuousPath

private val Track = Size(56f, 32f)

/**
 * Shows what the watch has confirmed. With a [wish] that is not confirmed yet, the thumb has left
 * its side and waits in the middle, as glass: what is asked for is not solid. The row around it
 * handles the tap and says all this to TalkBack.
 */
@Composable
fun SwitchMark(
    on: Boolean,
    modifier: Modifier = Modifier,
    wish: Boolean? = null,
    ground: Color = Janus.colors.surface,
) {
    val colors = Janus.colors
    val asked = wish != null && wish != on
    val place by animateFloatAsState(
        if (asked) {
            .5f
        } else if (on) {
            1f
        } else {
            0f
        },
        Springs.travel(),
        label = "thumb",
    )
    val fill by animateFloatAsState(if (on) 1f else 0f, Springs.travel(), label = "track")
    val hold by animateFloatAsState(if (asked) 1f else 0f, Springs.travel(), label = "glass")
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    val source = rememberGlassSource(null, ground)
    fun Density.thumb(): Rect {
        val inset = 3.dp.toPx()
        val side = Track.height.dp.toPx() - 2 * inset
        val left = lerp(inset, Track.width.dp.toPx() - inset - side, if (mirrored) 1 - place else place)
        return Rect(Offset(left, inset), Size(side, side))
    }
    Box(modifier.size(Track.width.dp, Track.height.dp)) {
        Box(
            Modifier.matchParentSize().glassSource(source).drawBehind {
                val track = continuousPath(Rect(Offset.Zero, size), size.height / 2)
                drawPath(track, if (colors.dark) colors.ink.copy(alpha = .2f) else colors.ink.copy(alpha = .14f))
                drawPath(track, colors.motion, alpha = fill.coerceIn(0f, 1f))
                knob(thumb(), 1 - hold.coerceIn(0f, 1f))
            },
        )
        Lens(source, { hold }, { 0f }, {
            thumb().let { Rect(it.left - 4.dp.toPx(), it.top, it.right + 4.dp.toPx(), it.bottom) }
        }, Modifier.matchParentSize(), grow = 2f, style = GlassStyle.Bead)
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.material

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The body of a glass: how thick, how frosted, how it lies. Lengths follow the size of the thing. */
@Immutable
data class GlassStyle(
    /** How far the blur reaches. */
    val frost: Dp,
    /** Width of the rounded edge, where light bends. */
    val edge: Dp,
    /** Thickness of the slab below the edge: how far it bends. */
    val depth: Dp,
    /** How far red and blue part, as a share of the bend. */
    val dispersion: Float = .03f,
    val zoom: Float = 1f,
    /** The reach of the shadow. */
    val shadow: Dp,
    /** How much larger it gets on each side under a finger. */
    val swell: Dp = 3.dp,
    /** Pieces closer than half of this flow into one. */
    val merge: Dp = 12.dp,
    /** False for glass that carries no text of its own: it is as clear as it can be. */
    val veiled: Boolean = true,
    /** How much of the veil lies over everything, also where text could do without. */
    val veil: Float = .42f,
) {
    /** How far around it the shadow can be seen. A [shadowLayer] that fades it needs that much room. */
    val reach: Dp get() = shadow * 2

    companion object {
        /** The navigation bar and what floats at its height. */
        val Bar = GlassStyle(frost = 6.dp, edge = 22.dp, depth = 18.dp, shadow = 24.dp)

        /** Buttons and capsules by themselves. */
        val Button = GlassStyle(frost = 5.dp, edge = 18.dp, depth = 15.dp, shadow = 16.dp)

        /** Large, over the whole width, with text on it. */
        val Sheet = GlassStyle(frost = 28.dp, edge = 20.dp, depth = 28.dp, shadow = 36.dp, swell = 0.dp, veil = .8f)

        /** What a finger holds: the thumb of a control, once it is touched. */
        val Lens = GlassStyle(
            frost = 0.dp,
            edge = 16.dp,
            depth = 7.dp,
            dispersion = .05f,
            zoom = 1.14f,
            shadow = 12.dp,
            swell = 0.dp,
            veiled = false,
        )

        /** The same for a small thumb: what passes under it stays a straight line. */
        val Bead = Lens.copy(edge = 9.dp, depth = 1.dp, dispersion = .08f, zoom = 1f, shadow = 9.dp)

        /** A drop: all edge, hardly any middle. */
        val Drop =
            GlassStyle(
                frost = 1.5.dp,
                edge = 40.dp,
                depth = 22.dp,
                dispersion = .04f,
                shadow = 22.dp,
                swell = 5.dp,
                merge = 36.dp,
            )

        /** A figure made of glass, with nothing to read on it. */
        val Gem =
            GlassStyle(
                frost = 0.dp,
                edge = 34.dp,
                depth = 30.dp,
                dispersion = .06f,
                shadow = 22.dp,
                merge = 30.dp,
                veiled = false,
            )
    }
}

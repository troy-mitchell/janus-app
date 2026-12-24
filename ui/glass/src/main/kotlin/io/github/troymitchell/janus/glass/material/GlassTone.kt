// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.material

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import kotlin.math.max

/**
 * How the glass keeps text readable, whatever is behind it.
 *
 * Nothing is measured and nothing adapts a moment too late: every point is mixed with [veil] until
 * its brightness is on the right side of [bound]. Over content that is fine already, the glass stays
 * clear.
 *
 * With dark ink the veil is white, and `y`, the weighted sum of the encoded channels, has to reach
 * the bound. The mix has exactly `(1 - a) y + a`. The luminance of WCAG is the same sum of the
 * decoded channels; decoding is convex, so the luminance is at least that of a grey with this y.
 *
 * With light ink the veil is dark, and the sum of the squared channels must not pass the bound.
 * Squares are convex, so the mix has at most `(1 - a) y + a y(veil)`, and above black, squaring gives
 * more than decoding does.
 */
@Immutable
internal data class GlassTone(val veil: Color, val least: Float, val bound: Float, val darkInk: Boolean) {
    fun over(content: Color): Color = lerpEncoded(content, veil, amount(content))

    fun amount(content: Color): Float {
        val need = if (darkInk) {
            val y = luma(content.red, content.green, content.blue)
            (bound - y) / max(1 - y, .001f)
        } else {
            val y = luma(content.red * content.red, content.green * content.green, content.blue * content.blue)
            val target = luma(veil.red * veil.red, veil.green * veil.green, veil.blue * veil.blue)
            (y - bound) / max(y - target, .001f)
        }
        return max(least, need).coerceIn(0f, 1f)
    }

    /**
     * One amount for everything, as a color matrix has it: what the worst content needs. For
     * Android 12, which can blur but not decide point by point.
     */
    val constant: Float
        get() = amount(if (darkInk) Color.Black else Color.White)

    private fun luma(r: Float, g: Float, b: Float) = .2126f * r + .7152f * g + .0722f * b

    private fun lerpEncoded(from: Color, to: Color, amount: Float) = Color(
        from.red + (to.red - from.red) * amount,
        from.green + (to.green - from.green) * amount,
        from.blue + (to.blue - from.blue) * amount,
    )
}

/** Dark ink on light glass: 0.72 is the luminance 0.48, on which ink at 74 % still has 4.5:1. */
internal val LightTone = GlassTone(Color.White, least = .42f, bound = .74f, darkInk = true)

/** Light ink on dark glass. */
internal val DarkTone = GlassTone(Color(0xFF17171C), least = .42f, bound = .10f, darkInk = false)

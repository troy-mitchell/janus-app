// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.figure

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Springs

/** The sky at an hour: [high] stands above the screen, [low] comes in from the side of the sun. */
internal class Sky(val hour: Float, val high: Color, val low: Color, val side: Float)

/** docs/design.md has the same table. */
internal val Day = listOf(
    Sky(0f, Color(0xFF3B4BB0), Color(0xFF6A4FC4), .85f),
    Sky(5f, Color(0xFF5566D0), Color(0xFFE77FA6), 1f),
    Sky(7f, Color(0xFF6F9BF5), Color(0xFFFF9F8A), 1f),
    Sky(10f, Color(0xFF55B2FF), Color(0xFF9CC8FF), .9f),
    Sky(13f, Color(0xFF3FA9FF), Color(0xFF7FE0E6), .5f),
    Sky(17f, Color(0xFF6A9CFF), Color(0xFFFFB199), .1f),
    Sky(19.5f, Color(0xFF6A66E0), Color(0xFFFF7F8E), 0f),
    Sky(22f, Color(0xFF4552C4), Color(0xFF8A55CC), .15f),
    Sky(24f, Color(0xFF3B4BB0), Color(0xFF6A4FC4), .15f),
)

/** The glow of a goal that is near. Rose rather than yellow: over blue, yellow turns to mud. */
private val Warm = Color(0xFFFF8F7A)

private fun skyAt(hour: Float): Sky {
    val after = Day.indexOfFirst { it.hour > hour }.takeIf { it > 0 } ?: Day.lastIndex
    val a = Day[after - 1]
    val b = Day[after]
    val part = ((hour - a.hour) / (b.hour - a.hour)).coerceIn(0f, 1f)
    return Sky(hour, lerp(a.high, b.high, part), lerp(a.low, b.low, part), a.side + (b.side - a.side) * part)
}

/**
 * The time of the day and how near the goal is, as light behind everything. It covers the upper half
 * and is gone where the cards are. It never moves by itself: when the minute changes a color a
 * little, it is drawn once more.
 *
 * [hour] is 0 to 24, [warmth] 0 to 1, [strength] is less where there is much to read.
 */
@Composable
fun LivingBackground(hour: Float, warmth: Float, modifier: Modifier = Modifier, strength: Float = 1f) {
    val sky = skyAt(hour)
    val high by animateColorAsState(sky.high, Springs.arrive(), label = "high")
    val low by animateColorAsState(lerp(sky.low, Warm, warmth.coerceIn(0f, 1f) * .7f), Springs.arrive(), label = "low")
    val ground = Janus.colors.ground
    val most = (if (Janus.colors.dark) .40f else .46f) * strength
    Spacer(
        modifier.fillMaxSize().drawBehind {
            drawRect(ground)
            glow(high, most, Offset(size.width * (.75f - .5f * sky.side), -size.height * .08f), size.height * .6f)
            glow(low, most, Offset(size.width * (-.05f + 1.1f * sky.side), size.height * .06f), size.width * .85f)
        },
    )
}

/** Light falls off fast and ends softly: straight from full to nothing it would show its edge. */
private fun DrawScope.glow(color: Color, strength: Float, center: Offset, radius: Float) {
    val stops = Array(9) { index ->
        val at = index / 8f
        val fall = (1 - at) * (1 - at) * (1 + 2 * at)
        at to color.copy(alpha = strength * fall)
    }
    drawRect(Brush.radialGradient(*stops, center = center, radius = radius))
}

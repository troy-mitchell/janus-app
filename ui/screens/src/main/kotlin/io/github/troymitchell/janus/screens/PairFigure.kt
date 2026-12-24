// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import io.github.troymitchell.janus.glass.control.Symbol
import io.github.troymitchell.janus.glass.control.Symbols
import io.github.troymitchell.janus.glass.material.GlassStyle
import io.github.troymitchell.janus.glass.material.glass
import io.github.troymitchell.janus.glass.material.glassPiece
import io.github.troymitchell.janus.glass.material.glassSource
import io.github.troymitchell.janus.glass.material.rememberGlassGroup
import io.github.troymitchell.janus.glass.material.rememberGlassSource
import io.github.troymitchell.janus.glass.theme.BeginColors
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Springs

/** How far the two have come. */
internal enum class Together { APART, NEAR, TOUCHING, ONE }

/**
 * The phone and the watch as two pieces of glass before a rising sun. The closer they are to each
 * other, the further the pairing is, and the higher the sun; in the end they are one drop, with a
 * mark when it is [done]. [number]: both show six digits, each on a screen that is switched on.
 * [busy]: a ring travels outwards, for the time in which there is nothing to do but wait.
 */
@Composable
internal fun PairFigure(
    state: Together,
    modifier: Modifier = Modifier,
    number: Boolean = false,
    done: Boolean = false,
    busy: Boolean = false,
) {
    val pulse = remember { Animatable(0f) }
    val moves = busy && Janus.motion
    LaunchedEffect(moves) {
        if (moves) pulse.animateTo(1f, infiniteRepeatable(tween(2600, easing = LinearEasing))) else pulse.snapTo(0f)
    }
    val gap by animateDpAsState(
        when (state) {
            Together.APART -> 56.dp
            Together.NEAR -> 26.dp
            Together.TOUCHING -> 8.dp
            Together.ONE -> (-26).dp
        },
        Springs.arrive(),
        label = "gap",
    )
    val low by animateDpAsState(
        when (state) {
            Together.APART -> 46.dp
            Together.NEAR -> 24.dp
            else -> 0.dp
        },
        Springs.arrive(),
        label = "sun",
    )
    // In the end the sun is whole inside the one drop, clear of its edge, where the light bends
    val one by animateFloatAsState(if (state == Together.ONE) 1f else 0f, Springs.arrive(), label = "one")
    val glass = GlassStyle.Gem.copy(
        edge = lerp(GlassStyle.Gem.edge, 16.dp, one),
        depth = lerp(GlassStyle.Gem.depth, 12.dp, one),
    )
    val digits by animateFloatAsState(if (number) 1f else 0f, Springs.travel(), label = "digits")
    val source = rememberGlassSource()
    val group = rememberGlassGroup()
    val colors = Janus.colors
    val screen = colors.solidGlass.copy(alpha = .62f * digits.coerceIn(0f, 1f))
    Box(modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
        Spacer(
            Modifier.fillMaxSize().glassSource(source).drawBehind {
                for (ring in 1..4) {
                    drawCircle(
                        colors.ink,
                        (104 + ring * 26).dp.toPx(),
                        alpha = .10f - ring * .018f,
                        style = Stroke(1.dp.toPx()),
                    )
                }
                val far = pulse.value
                if (far > 0f) {
                    drawCircle(
                        colors.ink,
                        (96 + 112 * far).dp.toPx(),
                        alpha = .20f * (1 - far),
                        style = Stroke(
                            (
                                1.5f +
                                    5 * far
                                ).dp.toPx(),
                        ),
                    )
                }
                sun(colors.begin, center + Offset(0f, low.toPx()), lerp(78.dp, 46.dp, one).toPx())
            },
        )
        Row(
            // Where they overlap, the pair stays in the middle
            Modifier.fillMaxSize().absoluteOffset {
                IntOffset(-gap.coerceAtMost(0.dp).roundToPx() / 2, 0)
            }.glass(group, glass, source),
            horizontalArrangement = Arrangement.Absolute.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(112.dp, 212.dp).glassPiece(group, 34.dp, screen), contentAlignment = Alignment.Center) {
                Digits(digits)
            }
            Spacer(Modifier.width(gap.coerceAtLeast(0.dp)))
            Box(
                Modifier.absoluteOffset {
                    IntOffset(gap.coerceAtMost(0.dp).roundToPx(), 0)
                }.size(104.dp, 124.dp).glassPiece(group, 36.dp, screen),
                contentAlignment = Alignment.Center,
            ) { Digits(digits) }
        }
        val check by animateFloatAsState(if (done) 1f else 0f, Springs.travel(), label = "check")
        Symbol(
            Symbols.Check,
            null,
            Modifier.graphicsLayer {
                alpha = check.coerceIn(0f, 1f)
                scaleX = .6f + .4f * check
                scaleY = scaleX
            },
            size = 48.dp,
            color = colors.begin.onSun,
        )
    }
}

/** The sun the two meet in, lit as the ring of the launcher icon is: from warm to cool, from past to future. */
internal fun DrawScope.sun(colors: BeginColors, center: Offset, radius: Float, alpha: Float = 1f) {
    val way = Offset(radius * .74f, -radius * .68f)
    drawCircle(
        Brush.linearGradient(*colors.sun.toTypedArray(), start = center - way, end = center + way),
        radius,
        center,
        alpha,
    )
}

/** Six dots, three and three: the shape of the number, not a number that would be wrong. */
@Composable
private fun Digits(shown: Float) {
    val ink = Janus.colors.ink
    Spacer(
        Modifier.size(66.dp, 8.dp).graphicsLayer { alpha = shown }.drawBehind {
            val dot = size.height / 2
            for (index in 0..5) {
                val x = dot + index * (size.width - 2 * dot - 8.dp.toPx()) / 5 + if (index > 2) 8.dp.toPx() else 0f
                drawCircle(ink, dot * .8f, Offset(x, dot))
            }
        },
    )
}

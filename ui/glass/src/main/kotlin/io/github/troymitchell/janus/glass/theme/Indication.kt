// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** How much ink a finger brings. */
internal const val PRESSED = .06f

/**
 * How things on solid ground answer: a breath of ink while pressed, and a ring for the focus of a
 * keyboard, which must be seen without color.
 */
internal data class InkIndication(private val ink: Color, private val focus: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = InkNode(interactionSource, ink, focus)
}

private class InkNode(
    private val interactions: InteractionSource,
    private val ink: Color,
    private val focusColor: Color,
) : Modifier.Node(),
    DrawModifierNode {
    private val pressed = Animatable(0f)
    private val focused = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            var presses = 0
            var hovers = 0
            var focuses = 0
            interactions.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> presses++
                    is PressInteraction.Release, is PressInteraction.Cancel -> presses--
                    is HoverInteraction.Enter -> hovers++
                    is HoverInteraction.Exit -> hovers--
                    is FocusInteraction.Focus -> focuses++
                    is FocusInteraction.Unfocus -> focuses--
                }
                launch {
                    pressed.animateTo(
                        if (presses > 0) {
                            1f
                        } else if (hovers > 0) {
                            .5f
                        } else {
                            0f
                        },
                        Springs.answer(),
                    )
                }
                launch { focused.animateTo(if (focuses > 0) 1f else 0f, Springs.answer()) }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        if (pressed.value > 0f) drawRect(ink, alpha = PRESSED * pressed.value.coerceIn(0f, 1f))
        drawContent()
        if (focused.value > 0f) {
            val inset = 3.dp.toPx()
            val ring = continuousPath(Rect(inset, inset, size.width - inset, size.height - inset), Radius.inner.toPx())
            drawPath(ring, focusColor, alpha = focused.value.coerceIn(0f, 1f), style = Stroke(2.5.dp.toPx()))
        }
    }
}

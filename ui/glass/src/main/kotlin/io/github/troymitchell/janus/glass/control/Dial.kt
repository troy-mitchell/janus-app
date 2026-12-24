// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.R
import io.github.troymitchell.janus.glass.figure.RollingNumber
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.glass.theme.Springs
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** From one line of the ruler to the next. */
private val Pitch = 12.dp

/**
 * A number on a ruler that is pushed along under a mark, with a tick for each step, and a button on
 * both sides for one step at a time. For numbers one knows roughly and wants to set exactly.
 * The lines at multiples of [major] are longer.
 */
@Composable
fun Dial(
    value: Int,
    range: IntRange,
    step: Int,
    name: String,
    format: (Int) -> String,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    unit: String? = null,
    major: Int = 5 *
        step,
) {
    val scope = rememberCoroutineScope()
    val haptics = Janus.haptics
    val colors = Janus.colors
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    // In steps from the start of the range
    val place = remember { Animatable((value - range.first) / step.toFloat()) }
    val last = (range.last - range.first) / step
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    LaunchedEffect(value) {
        if (!place.isRunning) place.animateTo((value - range.first) / step.toFloat(), Springs.travel())
    }

    fun set(to: Int) {
        if (to == current || to !in range) return
        haptics.fineTick()
        change(to)
    }
    fun at(index: Float) = range.first + index.roundToInt().coerceIn(0, last) * step
    fun by(steps: Int) {
        val to = (current + steps * step).coerceIn(range)
        set(to)
        scope.launch { place.animateTo((to - range.first) / step.toFloat(), Springs.travel()) }
    }

    val pitch = with(LocalDensity.current) { Pitch.toPx() }
    val interactions = remember { MutableInteractionSource() }
    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.medium),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.margin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(Symbols.Minus, stringResource(R.string.glass_less), { by(-1) }, enabled = value > range.first)
            Column(
                Modifier.weight(1f).semantics(mergeDescendants = true) {
                    hideFromAccessibility()
                }.padding(horizontal = Space.small),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                RollingNumber(
                    format(value),
                    Janus.type.hero.copy(
                        fontSize = Janus.type.hero.fontSize * .74f,
                        lineHeight = Janus.type.hero.lineHeight * .74f,
                    ),
                )
                if (unit != null) Text(unit, style = Janus.type.label, color = colors.quietOnGlass)
            }
            RoundButton(Symbols.Plus, stringResource(R.string.glass_more), { by(1) }, enabled = value < range.last)
        }
        Box(
            Modifier.fillMaxWidth().height(Space.mainTarget)
                .semantics {
                    contentDescription = name
                    stateDescription = format(current) + if (unit == null) "" else " $unit"
                    progressBarRangeInfo =
                        ProgressBarRangeInfo(current.toFloat(), range.first.toFloat()..range.last.toFloat(), last - 1)
                    setProgress { target ->
                        at((target - range.first) / step).let {
                            if (it != current) {
                                by((it - current) / step)
                            }
                            it != current
                        }
                    }
                }
                .onKeyEvent { event ->
                    val by = when (event.key) {
                        Key.DirectionRight -> if (mirrored) -1 else 1
                        Key.DirectionLeft -> if (mirrored) 1 else -1
                        else -> return@onKeyEvent false
                    }
                    if (event.type == KeyEventType.KeyDown) by(by)
                    true
                }
                .indication(interactions, LocalIndication.current)
                .focusable(interactionSource = interactions)
                .draggable(
                    rememberDraggableState { delta ->
                        scope.launch {
                            place.snapTo(
                                (place.value + (if (mirrored) delta else -delta) / pitch).coerceIn(
                                    -.4f,
                                    last + .4f,
                                ),
                            )
                            set(at(place.value))
                        }
                    },
                    Orientation.Horizontal,
                    onDragStopped = { speed ->
                        val carried = (if (mirrored) speed else -speed) / pitch * .05f
                        val to = (place.value + carried).roundToInt().coerceIn(0, last)
                        place.animateTo(to.toFloat(), Springs.travel()) { set(at(this.value)) }
                    },
                )
                .drawBehind {
                    val middle = size.width / 2
                    val shown = place.value
                    val first = floor(shown - middle / pitch).toInt()
                    val end = floor(shown + middle / pitch).toInt() + 1
                    for (index in maxOf(0, first)..minOf(last, end)) {
                        val x = middle + (index - shown) * pitch * if (mirrored) -1 else 1
                        val strong = (range.first + index * step) % major == 0
                        val tall = (if (strong) 22 else 12).dp.toPx()
                        // The ruler is round: its lines fade towards the sides
                        val side = (abs(x - middle) / middle).coerceIn(0f, 1f)
                        val alpha = (if (strong) .62f else .3f) * (1 - side * side)
                        drawLine(
                            colors.ink,
                            Offset(x, size.height / 2 - tall / 2),
                            Offset(x, size.height / 2 + tall / 2),
                            2.dp.toPx(),
                            StrokeCap.Round,
                            alpha = alpha,
                        )
                    }
                    val tall = 38.dp.toPx()
                    drawLine(
                        colors.motion,
                        Offset(middle, size.height / 2 - tall / 2),
                        Offset(
                            middle,
                            size.height / 2 + tall / 2,
                        ),
                        3.5.dp.toPx(),
                        StrokeCap.Round,
                    )
                },
        )
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.material.GlassStyle
import io.github.troymitchell.janus.glass.material.glassSource
import io.github.troymitchell.janus.glass.material.rememberGlassSource
import io.github.troymitchell.janus.glass.material.shadowLayer
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.glass.theme.Springs
import io.github.troymitchell.janus.glass.theme.continuousPath
import kotlin.math.roundToInt

/**
 * A value between [range], in steps of [step]. The thumb follows the finger at once; [onChange] is
 * called when it is lifted. While there is a [wish] the thumb stays glass, and if the watch says no,
 * it goes back to [value]. [onMove] tells the number under the finger, for a label.
 *
 * It moves by as much as the finger does, wherever that was put down: a thumb that jumps to the
 * finger changes the value of somebody who only wanted to scroll.
 */
@Composable
fun Slider(
    value: Int,
    range: IntRange,
    step: Int,
    name: String,
    spoken: (Int) -> String,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    wish: Int? = null,
    enabled: Boolean = true,
    onMove: (Int?) -> Unit = {},
    ground: Color = Janus.colors.surface,
) {
    val colors = Janus.colors
    val haptics = Janus.haptics
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    val source = rememberGlassSource(null, ground)
    val span = (range.last - range.first).toFloat()
    var finger by remember { mutableStateOf<Float?>(null) }
    val settled = wish ?: value
    val shown by animateFloatAsState(
        finger ?: ((settled - range.first) / span),
        if (finger != null) snap() else Springs.travel(),
        label = "value",
    )
    val hold by animateFloatAsState(if (finger != null || wish != null) 1f else 0f, Springs.answer(), label = "glass")
    val send by rememberUpdatedState(onChange)
    val move by rememberUpdatedState(onMove)
    val from by rememberUpdatedState((settled - range.first) / span)
    fun stepped(share: Float) = (range.first + (share * span / step).roundToInt() * step).coerceIn(range)

    fun Density.thumb(size: Size): Rect {
        val width = 34.dp.toPx()
        val height = 24.dp.toPx()
        val left = (size.width - width) * if (mirrored) 1 - shown else shown
        return Rect(Offset(left, (size.height - height) / 2), Size(width, height))
    }
    var size by remember { mutableStateOf(Size.Zero) }
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier.fillMaxWidth().height(Space.target).onSize { size = it }
            .semantics {
                contentDescription = name
                stateDescription = spoken(settled)
                if (!enabled) disabled()
                progressBarRangeInfo =
                    ProgressBarRangeInfo(
                        settled.toFloat(),
                        range.first.toFloat()..range.last.toFloat(),
                        (span / step).toInt() - 1,
                    )
                if (enabled) {
                    setProgress { target ->
                        stepped((target - range.first) / span).let {
                            if (it != settled) {
                                send(it)
                            }
                            it != settled
                        }
                    }
                }
            }
            .shadowLayer(KnobReach) { alpha = if (enabled) 1f else .45f }
            .onKeyEvent { event ->
                if (!enabled) return@onKeyEvent false
                val by = when (event.key) {
                    Key.DirectionRight -> if (mirrored) -step else step
                    Key.DirectionLeft -> if (mirrored) step else -step
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) send((settled + by).coerceIn(range))
                true
            }
            .indication(interactions, LocalIndication.current)
            .focusable(enabled, interactions)
            .pointerInput(range, step, mirrored, enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val room = this.size.width - 34.dp.toPx()
                    val start = from
                    var share = start
                    var last = stepped(start)
                    fun follow(by: Float) {
                        share = (share + (if (mirrored) -by else by) / room).coerceIn(0f, 1f)
                        finger = share
                        val now = stepped(share)
                        if (now != last) {
                            last = now
                            haptics.fineTick()
                            move(now)
                        }
                    }
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume()
                        follow(over)
                    }
                    if (drag != null) {
                        val lifted = horizontalDrag(drag.id) { change ->
                            follow(change.positionChange().x)
                            change.consume()
                        }
                        if (lifted && last != stepped(start)) send(last)
                    }
                    finger = null
                    move(null)
                }
            },
    ) {
        Box(
            Modifier.matchParentSize().glassSource(source).drawBehind {
                val thumb = thumb(this.size)
                val height = 8.dp.toPx()
                val track = Rect(Offset(0f, (this.size.height - height) / 2), Size(this.size.width, height))
                val path = continuousPath(track, height / 2)
                drawPath(path, if (colors.dark) colors.ink.copy(alpha = .2f) else colors.ink.copy(alpha = .14f))
                clipPath(path) {
                    val to = thumb.center.x
                    if (mirrored) {
                        drawRect(
                            colors.ink,
                            Offset(to, track.top),
                            Size(track.width - to, height),
                        )
                    } else {
                        drawRect(colors.ink, track.topLeft, Size(to, height))
                    }
                }
                knob(thumb, 1 - hold.coerceIn(0f, 1f))
            },
        )
        Lens(source, { hold }, { 0f }, { thumb(size) }, Modifier.matchParentSize(), grow = 5f, style = GlassStyle.Bead)
    }
}

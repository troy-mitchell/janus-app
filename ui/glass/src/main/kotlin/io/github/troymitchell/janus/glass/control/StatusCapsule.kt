// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.troymitchell.janus.glass.material.GlassSource
import io.github.troymitchell.janus.glass.material.GlassStyle
import io.github.troymitchell.janus.glass.material.LocalGlassSource
import io.github.troymitchell.janus.glass.material.feels
import io.github.troymitchell.janus.glass.material.glass
import io.github.troymitchell.janus.glass.material.glassPiece
import io.github.troymitchell.janus.glass.material.rememberGlassGroup
import io.github.troymitchell.janus.glass.material.rememberGlassTouch
import io.github.troymitchell.janus.glass.theme.Capsule
import io.github.troymitchell.janus.glass.theme.Haptics
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.glass.theme.Springs
import io.github.troymitchell.janus.glass.theme.continuousPath
import kotlin.math.roundToInt

/** What a capsule says. [battery] is 0 to 100. [busy]: the symbol turns. */
@Immutable
data class Status(
    val text: String,
    val spoken: String,
    val symbol: ImageVector? = null,
    val battery: Int? = null,
    val charging: Boolean = false,
    val batteryText: String? = null,
    val alert: Boolean = false,
    val busy: Boolean = false,
)

/** How far down the content was pulled. It outlives the page that is pulled. */
@Stable
class Pull internal constructor() {
    internal var distance by mutableFloatStateOf(0f)
        private set

    /** Let go now, and it syncs. */
    internal var ripe by mutableStateOf(false)
        private set

    /** Counts who moves it. The last one does: a finger that comes back stops the way back. */
    private var turn = 0

    internal fun moveTo(to: Float, enough: Float) {
        turn++
        distance = to
        ripe = to >= enough
    }

    /** All the way, also when this is cancelled: what stays out would sync at the next touch. */
    internal suspend fun goBack() {
        val own = ++turn
        ripe = false
        try {
            animate(distance, 0f, animationSpec = Springs.travel()) { now, _ -> if (turn == own) distance = now }
        } finally {
            if (turn == own) distance = 0f
        }
    }

    internal fun clear() = moveTo(0f, Float.POSITIVE_INFINITY)
}

@Composable
fun rememberPull(): Pull = remember { Pull() }

/** So far the finger has to go. */
private val Enough = 108.dp

/**
 * Pull down to sync, on a list that can scroll. A drop of glass comes out of the [StatusCapsule]
 * with the same [pull]; far enough, a tick says so, and when the finger lets go, the drop goes back in
 * and the capsule tells the rest.
 *
 * Not [enabled], a pull does nothing, but what is out still goes back. The gesture itself always stays
 * in the tree: the way back runs in it and would end with it.
 */
@Composable
fun Modifier.pulls(pull: Pull, enabled: Boolean, onSync: () -> Unit): Modifier {
    val haptics = Janus.haptics
    val sync by rememberUpdatedState(onSync)
    val syncs by rememberUpdatedState(enabled)
    val enough = with(LocalDensity.current) { Enough.toPx() }
    val link = remember(pull, haptics, enough) { PullScroll(pull, haptics, enough, { syncs }) { sync() } }
    DisposableEffect(pull) { onDispose { pull.clear() } }
    return nestedScroll(link).graphicsLayer {
        translationY = give(pull.distance, enough) * .42f
    }
}

/** The further, the harder. */
private fun give(distance: Float, enough: Float) = distance / (1 + distance / (enough * 3.2f))

private class PullScroll(
    private val pull: Pull,
    private val haptics: Haptics,
    private val enough: Float,
    private val syncs: () -> Boolean,
    private val sync: () -> Unit,
) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y >= 0 || pull.distance <= 0f) return Offset.Zero
        return Offset(0f, move(available.y))
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0 || !syncs()) return Offset.Zero
        return Offset(0f, move(available.y))
    }

    private fun move(by: Float): Float {
        val before = pull.distance
        val wasRipe = pull.ripe
        pull.moveTo((before + by).coerceAtLeast(0f), enough)
        if (pull.ripe && !wasRipe) haptics.tick()
        return pull.distance - before
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (pull.distance <= 0f) return Velocity.Zero
        if (pull.ripe && syncs()) sync()
        pull.goBack()
        return available
    }
}

/** How the watch is, in a word. It grows and shrinks with what there is to say. */
@Composable
fun StatusCapsule(
    status: Status,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pull: Pull? = null,
    source: GlassSource? = LocalGlassSource.current,
) {
    val group = rememberGlassGroup()
    val touch = rememberGlassTouch()
    Box(modifier.glass(group, GlassStyle.Button, source), contentAlignment = Alignment.TopCenter) {
        if (pull != null) {
            PullDrop(pull, Modifier.matchParentSize()) { Spacer(Modifier.fillMaxSize().glassPiece(group, 1000.dp)) }
        }
        Box(
            Modifier.glassPiece(group, 1000.dp, touch = touch).feels(touch).clip(Capsule)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) {
                    contentDescription = status.spoken
                    liveRegion = LiveRegionMode.Polite
                },
        ) {
            AnimatedContent(
                status,
                transitionSpec = {
                    fadeIn(Springs.travel()) togetherWith fadeOut(Springs.answer()) using
                        SizeTransform(clip = false) { _, _ -> Springs.travel() }
                },
                contentAlignment = Alignment.Center,
                // A new percentage is not a new thing to say
                contentKey = { it.text to it.symbol },
                label = "status",
            ) { now -> StatusLine(now) }
        }
        if (pull != null) {
            PullDrop(pull, Modifier.matchParentSize()) {
                Box(Modifier.fillMaxSize().wrapContentSize(unbounded = true)) {
                    Symbol(
                        Symbols.Sync,
                        null,
                        Modifier.graphicsLayer {
                            val share = (pull.distance / Enough.toPx()).coerceIn(0f, 1.2f)
                            alpha = ((share - .45f) * 3).coerceIn(0f, 1f)
                            rotationZ = share * 200 - 200
                        },
                        22.dp,
                        if (pull.ripe) Janus.colors.ink else Janus.colors.quietOnGlass,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusLine(status: Status) = Row(
    Modifier.defaultMinSize(minHeight = Space.target).padding(horizontal = 18.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(Space.small),
    verticalAlignment = Alignment.CenterVertically,
) {
    val colors = Janus.colors
    if (status.symbol != null) {
        Symbol(
            status.symbol,
            null,
            Modifier.turning(status.busy),
            18.dp,
            if (status.alert) colors.warning else colors.ink,
        )
    }
    Text(
        status.text,
        Modifier.weight(1f, fill = false),
        Janus.type.action.copy(
            fontSize = Janus.type.action.fontSize * .88f,
        ),
    )
    if (status.battery != null) {
        BatteryMark(status.battery, status.charging, Modifier.padding(start = Space.hair))
        if (status.batteryText != null) {
            Text(
                status.batteryText,
                style = Janus.type.action.copy(fontSize = Janus.type.action.fontSize * .88f),
                color = colors.quietOnGlass,
            )
        }
    }
}

/** Takes no room of its own: it hangs below the capsule. */
@Composable
private fun PullDrop(pull: Pull, modifier: Modifier, content: @Composable () -> Unit) = Box(
    modifier.layout { measurable, constraints ->
        val enough = Enough.toPx()
        val distance = pull.distance
        val share = (distance / enough).coerceIn(0f, 1f)
        val size = if (distance < 1f) 0 else lerp(14.dp.toPx(), 46.dp.toPx(), share).roundToInt()
        val drop = measurable.measure(Constraints.fixed(size, size))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val y = constraints.maxHeight / 2f + give(distance, enough) * .82f
            drop.place((constraints.maxWidth - size) / 2, (y - size / 2f).roundToInt())
        }
    },
) { content() }

/** A battery with its level. The number beside it says it in words. */
@Composable
fun BatteryMark(percent: Int, charging: Boolean, modifier: Modifier = Modifier) {
    val colors = Janus.colors
    val low = percent <= 15 && !charging
    Spacer(
        modifier.size(27.dp.withText(), 13.dp.withText()).drawBehind {
            fun Density.unit(value: Float) = value * size.height / 13
            val body = Rect(Offset(unit(.6f), unit(.6f)), Size(unit(23f), unit(11.8f)))
            val ink = colors.ink
            drawPath(continuousPath(body, unit(4f)), ink, alpha = .42f, style = Stroke(unit(1.2f)))
            drawPath(
                continuousPath(Rect(Offset(unit(25f), unit(4.3f)), Size(unit(1.7f), unit(4.4f))), unit(.85f)),
                ink,
                alpha = .42f,
            )
            val inside = body.deflate(unit(2f))
            clipPath(continuousPath(inside, unit(2.4f))) {
                drawRect(
                    if (low) {
                        colors.warning
                    } else if (charging) {
                        colors.motion
                    } else {
                        ink
                    },
                    inside.topLeft,
                    Size(inside.width * (percent / 100f).coerceIn(.06f, 1f), inside.height),
                )
            }
            if (charging) {
                val bolt = Path().apply {
                    moveTo(unit(13.4f), unit(.2f))
                    lineTo(unit(8.6f), unit(7.1f))
                    lineTo(unit(11.7f), unit(7.1f))
                    lineTo(unit(10.4f), unit(12.8f))
                    lineTo(unit(15.4f), unit(5.7f))
                    lineTo(unit(12.3f), unit(5.7f))
                    close()
                }
                drawPath(bolt, colors.solidGlass, style = Stroke(unit(2.2f)))
                drawPath(bolt, ink)
            }
        },
    )
}

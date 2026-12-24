// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.troymitchell.janus.glass.R
import io.github.troymitchell.janus.glass.material.GlassGroup
import io.github.troymitchell.janus.glass.material.GlassSource
import io.github.troymitchell.janus.glass.material.GlassStyle
import io.github.troymitchell.janus.glass.material.LocalGlassSource
import io.github.troymitchell.janus.glass.material.feels
import io.github.troymitchell.janus.glass.material.glass
import io.github.troymitchell.janus.glass.material.glassPiece
import io.github.troymitchell.janus.glass.material.glassSource
import io.github.troymitchell.janus.glass.material.rememberGlassGroup
import io.github.troymitchell.janus.glass.material.rememberGlassSource
import io.github.troymitchell.janus.glass.material.rememberGlassTouch
import io.github.troymitchell.janus.glass.theme.Capsule
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.glass.theme.Springs
import io.github.troymitchell.janus.glass.theme.continuousPath
import kotlin.math.max
import kotlin.math.roundToInt

@Immutable
data class Place(val name: String, val symbol: ImageVector)

/** The one thing to do on a place. [busy] with the words for it: it is under way. */
@Immutable
data class BarAction(
    val name: String,
    val symbol: ImageVector,
    val busy: String? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * All that the thumb needs, always at the same spot: the places, and beside them, as a drop of the
 * same glass, what there is to do. Without an [action] the drop flows back into the bar. On a page
 * below a place, [back] is given and the bar draws together into the button that leads back.
 */
@Composable
fun GlassBar(
    places: List<Place>,
    chosen: Int,
    onChoose: (Int) -> Unit,
    modifier: Modifier = Modifier,
    action: BarAction? = null,
    back: (() -> Unit)? = null,
    source: GlassSource? = LocalGlassSource.current,
) {
    val group = rememberGlassGroup()
    val own = rememberGlassSource(source)
    val lens = remember { LensState(chosen) }
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    val out by animateFloatAsState(if (action != null && back == null) 1f else 0f, Springs.travel(), label = "action")
    val fold by animateFloatAsState(if (back != null) 1f else 0f, Springs.travel(), label = "fold")
    val current by rememberUpdatedState(chosen)
    LaunchedEffect(chosen) { if (lens.hold.targetValue == 0f) lens.settle(chosen) }

    val height = Space.bar + 20.dp * (LocalDensity.current.fontScale - 1).coerceIn(0f, 1f)
    var width by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    // A bar with its action leaves the least room, and the names keep their size when it goes
    // The drop that flows back is still as wide as what it was
    var named by remember { mutableStateOf(action?.name) }
    if (action != null) named = action.name
    val wide = dropWidth(named, height)
    val drop by animateDpAsState(wide, Springs.travel(), label = "drop")
    val style =
        placeStyle(
            places.map { it.name },
            ((width - wide - Gap) / places.size - 20.dp).coerceAtLeast(1.dp),
            named,
            wide - DropInset,
        )
    Box(
        modifier.widthIn(max = Space.readable).fillMaxWidth().height(height).onSize {
            width = with(density) { it.width.toDp() }
        },
    ) {
        Box(Modifier.fillMaxSize().glassSource(own).glass(group, GlassStyle.Bar, source)) {
            val touch = rememberGlassTouch()
            BarLayout(out, fold, drop) {
                Box(Modifier.glassPiece(group, 1000.dp, touch = touch)) {
                    if (fold < 1f) {
                        Places(
                            places,
                            chosen,
                            onChoose,
                            lens,
                            back == null,
                            style,
                            Modifier
                                .graphicsLayer { alpha = (1 - fold * 2).coerceIn(0f, 1f) }
                                .feels(touch)
                                .then(
                                    if (back != null) {
                                        Modifier
                                    } else {
                                        val haptics = Janus.haptics
                                        Modifier.picksWithLens(lens, places.size, {
                                            current
                                        }, mirrored, haptics::tick, onChoose)
                                    },
                                ),
                        )
                    }
                    if (back != null) {
                        Box(
                            Modifier.fillMaxSize()
                                .graphicsLayer { alpha = (fold * 2 - 1).coerceIn(0f, 1f) }
                                .feels(touch).clip(Capsule).clickable(role = Role.Button, onClick = back),
                            contentAlignment = Alignment.Center,
                        ) { Symbol(Symbols.Back, stringResource(R.string.glass_back)) }
                    }
                }
                Action(action, out, style, Modifier.glassPieceIf(out > 0f, group))
            }
        }
        if (fold < 1f) BarLens(own, lens, places.size, (drop + Gap) * out, mirrored)
    }
}

@Composable
private fun Modifier.glassPieceIf(there: Boolean, group: GlassGroup): Modifier {
    val touch = rememberGlassTouch()
    return if (there) glassPiece(group, 1000.dp, touch = touch).feels(touch) else this
}

/** The gap between the bar and its drop. */
private val Gap = 12.dp

/** A drop that goes into the bar gets smaller, or the two outlines would swell where they meet. */
private const val ABSORBED = .6f

@Composable
private fun BarLayout(
    out: Float,
    fold: Float,
    drop: Dp,
    content: @Composable () -> Unit,
) = Layout(content, Modifier.fillMaxSize()) { measurables, constraints ->
    val height = constraints.maxHeight
    val slot = drop.roundToPx() + Gap.roundToPx()
    val open = constraints.maxWidth - slot * out
    val bar = measurables[0].measure(
        Constraints.fixed(lerp(open, height.toFloat(), fold).roundToInt().coerceAtLeast(height), height),
    )
    val grown = lerp(ABSORBED, 1f, out.coerceIn(0f, 1f))
    val size = (height * grown).roundToInt()
    val action = measurables[1].measure(Constraints.fixed((drop.toPx() * grown).roundToInt(), size))
    layout(constraints.maxWidth, height) {
        bar.placeRelative(0, 0)
        val absorbed = bar.width - height / 2f - action.width + size / 2f
        val apart = bar.width + Gap.toPx()
        action.placeRelative(lerp(absorbed, apart, out).roundToInt(), (height - size) / 2)
    }
}

/** What the round ends of the drop take from the room for its name. */
private val DropInset = 24.dp

/** The drop is round, and gets longer for a name that would touch its edge. */
@Composable
private fun dropWidth(name: String?, height: Dp): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = Janus.type.place
    val wide =
        remember(name, density, style) {
            with(density) {
                measurer.measure(
                    name.orEmpty(),
                    style,
                    maxLines = 1,
                    softWrap = false,
                    density = density,
                ).size.width.toDp()
            }
        }
    return (wide + DropInset).coerceIn(height, height * 1.5f)
}

/** From the edge of the bar to the bed of the chosen place. */
private val Inset = 4.dp

@Composable
private fun Places(
    places: List<Place>,
    chosen: Int,
    onChoose: (Int) -> Unit,
    lens: LensState,
    enabled: Boolean,
    style: TextStyle,
    modifier: Modifier,
) {
    val bed = Janus.colors.ink.copy(alpha = if (Janus.colors.dark) .14f else .08f)
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        modifier.fillMaxSize().selectableGroup().drawBehind {
            val box = lensRest(size, places.size, lens.place.value, mirrored, Inset.toPx())
            drawPath(continuousPath(box, box.height / 2), bed, alpha = 1 - .8f * lens.hold.value.coerceIn(0f, 1f))
        },
    ) {
        // While the lens is held, what it is over looks chosen already
        val under by remember(chosen, places.size) {
            derivedStateOf {
                if (lens.hold.value > .5f) lens.place.value.roundToInt().coerceIn(0, places.lastIndex) else chosen
            }
        }
        places.forEachIndexed { index, place ->
            val here = index == chosen
            Column(
                Modifier.weight(1f).fillMaxHeight().padding(Inset).clip(Capsule)
                    .selectable(here, enabled = enabled, role = Role.Tab, onClick = { onChoose(index) })
                    .padding(horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
            ) {
                val ink = if (index == under) Janus.colors.ink else Janus.colors.quietOnGlass
                Symbol(place.symbol, null, color = ink)
                Text(place.name, style = style, color = ink, align = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

/**
 * As large as the user wants, up to what the longest name has room for. All names have the same
 * size, and none is ever cut: letters do not get narrower in exact proportion to their size, so the
 * result is measured again until it fits.
 */
@Composable
private fun placeStyle(names: List<String>, room: Dp, action: String?, drop: Dp): TextStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = Janus.type.place
    return remember(names, room, action, drop, density) {
        val all = names.map { it to room } + listOfNotNull(action?.let { it to drop })
        fun sized(fit: Float) = style.copy(fontSize = style.fontSize * fit, lineHeight = style.lineHeight * fit)

        // One pixel stays free: the column rounds its width as well
        fun fits(fit: Float) = all.all { (name, room) ->
            measurer.measure(name, sized(fit), maxLines = 1, softWrap = false, density = density).size.width <
                with(density) { room.toPx() }.toInt()
        }
        // Not below nine tenths of the size for a user who has not changed it
        val least = .9f / density.fontScale.coerceAtLeast(1f)
        var fit = 1f
        while (fit > least && !fits(fit)) fit = max(fit - .02f, least)
        sized(fit)
    }
}

private fun lensRest(size: Size, count: Int, place: Float, mirrored: Boolean, inset: Float): Rect {
    val width = size.width / count
    val left = (if (mirrored) count - 1 - place else place) * width
    return Rect(Offset(left, 0f), Size(width, size.height)).deflate(inset)
}

@Composable
private fun BarLens(source: GlassSource, lens: LensState, count: Int, taken: Dp, mirrored: Boolean) {
    var size by remember { mutableStateOf(Size.Zero) }
    Lens(
        source,
        { lens.hold.value },
        { lens.place.velocity * 2 },
        {
            val bar = Size(size.width - taken.toPx(), size.height)
            val box = lensRest(bar, count, lens.place.value, mirrored, Inset.toPx())
            if (mirrored) box.translate(size.width - bar.width, 0f) else box
        },
        Modifier.fillMaxSize().onSize { size = it },
        grow = 11f,
    )
}

@Composable
private fun Action(action: BarAction?, out: Float, style: TextStyle, modifier: Modifier) {
    // While the drop flows back it still shows what it was
    var shown by remember { mutableStateOf(action) }
    if (action != null) shown = action
    val now = shown
    Box(modifier) {
        if (now == null || out <= 0f) return@Box
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = (out * 2 - 1).coerceIn(0f, 1f) }
                .clip(Capsule)
                .clickable(enabled = action != null && now.enabled, role = Role.Button, onClick = now.onClick)
                .semantics(mergeDescendants = true) {
                    contentDescription = now.name
                    now.busy?.let { stateDescription = it }
                },
            contentAlignment = Alignment.Center,
        ) {
            val ink = if (now.enabled) Janus.colors.ink else Janus.colors.quietOnGlass
            AnimatedContent(
                now.symbol to now.name,
                transitionSpec = {
                    fadeIn(Springs.travel()) + scaleIn(Springs.travel(), .7f) togetherWith
                        fadeOut(Springs.travel()) + scaleOut(Springs.travel(), .7f)
                },
                contentAlignment = Alignment.Center,
                label = "what the action is",
            ) { (symbol, name) ->
                Column(
                    Modifier.padding(horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Symbol(symbol, null, Modifier.turning(now.busy != null && symbol === Symbols.Sync), color = ink)
                    Text(name, style = style, color = ink, align = TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}

/** Turn while something is under way, and come to rest upright. */
@Composable
internal fun Modifier.turning(on: Boolean): Modifier {
    val angle = remember { Animatable(0f) }
    val allowed = Janus.motion
    LaunchedEffect(on, allowed) {
        if (on && allowed) {
            angle.animateTo(angle.value + 360, infiniteRepeatable(tween(1100, easing = LinearEasing)))
        } else if (angle.value % 180 != 0f) {
            // The symbol looks the same upside down
            angle.animateTo((angle.value / 180).toInt() * 180f + 180, Springs.arrive())
        }
    }
    return graphicsLayer { rotationZ = angle.value }
}

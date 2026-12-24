// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.control.ButtonKind
import io.github.troymitchell.janus.glass.control.GlassButton
import io.github.troymitchell.janus.glass.control.Symbol
import io.github.troymitchell.janus.glass.control.Symbols
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.figure.inSky
import io.github.troymitchell.janus.glass.material.GlassGroup
import io.github.troymitchell.janus.glass.material.GlassSource
import io.github.troymitchell.janus.glass.material.GlassStyle
import io.github.troymitchell.janus.glass.material.feels
import io.github.troymitchell.janus.glass.material.glass
import io.github.troymitchell.janus.glass.material.glassPiece
import io.github.troymitchell.janus.glass.material.glassSource
import io.github.troymitchell.janus.glass.material.rememberGlassGroup
import io.github.troymitchell.janus.glass.material.rememberGlassSource
import io.github.troymitchell.janus.glass.material.rememberGlassTouch
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.glass.theme.Springs
import io.github.troymitchell.janus.model.FoundWatch
import io.github.troymitchell.janus.model.PairingStep
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.WatchId
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/**
 * A figure above, words below it, and what the thumb needs at the very end. Scrolls only when it has
 * to. When there is more or less for the thumb than before, the figure glides to its new place.
 */
@Composable
private fun Stage(
    name: String,
    figure: @Composable () -> Unit,
    words: @Composable ColumnScope.() -> Unit,
    buttons: @Composable ColumnScope.() -> Unit,
) = Box(
    Modifier.fillMaxSize().semantics {
        paneTitle = name
    }.padding(top = statusTop() + Space.small, bottom = floatingBottom()),
    contentAlignment = Alignment.TopCenter,
) {
    // Zero until it was measured for the first time; then there is nothing to glide from
    var needed by remember { mutableIntStateOf(0) }
    val taken = remember { Animatable(0f) }
    val spring = Springs.travel<Float>()
    LaunchedEffect(needed) {
        if (taken.value == 0f) taken.snapTo(needed.toFloat()) else taken.animateTo(needed.toFloat(), spring)
    }
    Layout({
        Column(
            Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            figure()
            Column(
                Modifier.fillMaxWidth().padding(vertical = Space.margin),
                verticalArrangement = Arrangement.spacedBy(Space.card),
                content = words,
            )
        }
        Column(
            Modifier.fillMaxWidth().onSizeChanged { needed = it.height },
            verticalArrangement = Arrangement.spacedBy(Space.card),
            content = buttons,
        )
    }, Modifier.widthIn(max = Space.readable).fillMaxSize().padding(horizontal = 24.dp)) { (above, below), room ->
        val thumb = below.measure(room.copy(minHeight = 0))
        val rest = room.maxHeight - if (taken.value == 0f) thumb.height else taken.value.roundToInt()
        val sight = above.measure(Constraints.fixed(room.maxWidth, rest.coerceAtLeast(0)))
        layout(room.maxWidth, room.maxHeight) {
            sight.place(0, 0)
            thumb.place(0, room.maxHeight - thumb.height)
        }
    }
}

@Composable
internal fun WelcomeScreen(view: PairingView.Welcome, radio: RadioState, onBegin: () -> Unit, onSettings: () -> Unit) {
    val title = stringResource(R.string.welcome_title)
    Stage(
        title,
        figure = { PairFigure(Together.TOUCHING) },
        words = {
            Text(title, Modifier.semantics { heading() }.inSky(), Janus.type.title)
            Text(stringResource(R.string.welcome_text), Modifier.inSky(), color = Janus.colors.quiet)
        },
        buttons = {
            // Why the system is about to ask, or what is missing: right above the button that leads there
            val reason = when {
                radio == RadioState.MISSING -> R.string.welcome_missing
                view.refused -> R.string.welcome_refused
                radio == RadioState.NOT_ALLOWED -> R.string.welcome_permission
                radio == RadioState.OFF -> R.string.welcome_off
                else -> null
            }
            if (reason != null) {
                Text(
                    stringResource(reason),
                    Modifier.fillMaxWidth().padding(bottom = Space.hair).semantics {
                        liveRegion = LiveRegionMode.Polite
                    }.inSky(),
                    Janus.type.label,
                    Janus.colors.quiet,
                )
            }
            when {
                radio == RadioState.MISSING -> Unit

                view.blocked && radio == RadioState.NOT_ALLOWED ->
                    GlassButton(
                        stringResource(R.string.welcome_settings),
                        onSettings,
                        Modifier.fillMaxWidth(),
                        kind = ButtonKind.BEGIN,
                    )

                else -> GlassButton(
                    stringResource(if (radio == RadioState.OFF) R.string.welcome_turn_on else R.string.welcome_find),
                    onBegin,
                    Modifier.fillMaxWidth(),
                    kind = ButtonKind.BEGIN,
                )
            }
        },
    )
}

/** Where a drop floats, as a share of the room, and how large it is. The nearest watch first. */
private class Berth(val x: Float, val y: Float, val size: Dp)

private val Berths =
    listOf(
        Berth(.5f, 1f, 132.dp),
        Berth(.2f, .5f, 108.dp),
        Berth(.8f, .42f, 96.dp),
        Berth(.44f, .06f, 88.dp),
        Berth(.86f, 0f, 80.dp),
    )

/** Received strength in dBm from which a watch is as good as in the hand. */
private const val NEAR = -58

@Composable
internal fun FindScreen(
    found: List<FoundWatch>,
    radio: RadioState,
    onChoose: (FoundWatch) -> Unit,
    onTurnOn: () -> Unit,
    onBack: () -> Unit,
) {
    val source = rememberGlassSource()
    val sight = remember { Sight() }
    val title = stringResource(if (found.isEmpty()) R.string.find_title else R.string.find_title_found)
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(found.isEmpty()) {
        long = false
        if (found.isEmpty()) {
            delay(12.seconds)
            long = true
        }
    }
    Box(Modifier.fillMaxSize().semantics { paneTitle = title }) {
        Ripples(searching = radio == RadioState.READY, sight, Modifier.fillMaxSize().glassSource(source))
        Column(
            Modifier.fillMaxSize().padding(top = statusTop() + Space.small, bottom = floatingBottom()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(
                    max = Space.readable,
                ).fillMaxWidth().padding(horizontal = 24.dp).padding(top = Space.card).onGloballyPositioned {
                    sight.titled = it.boundsInRoot().bottom
                },
                verticalArrangement = Arrangement.spacedBy(Space.small),
            ) {
                Text(
                    title,
                    Modifier.semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    }.inSky(),
                    Janus.type.title,
                )
                val text = when {
                    radio != RadioState.READY -> R.string.welcome_off
                    found.isEmpty() && long -> R.string.find_long
                    else -> R.string.find_text
                }
                Text(stringResource(text), Modifier.inSky(), color = Janus.colors.quiet)
            }
            Drops(
                found.take(Berths.size),
                sight,
                onChoose,
                Modifier.weight(1f).widthIn(max = Space.readable).fillMaxWidth().padding(vertical = Space.medium),
                source,
            )
            Column(
                Modifier.widthIn(max = Space.readable).fillMaxWidth().padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(Space.card),
            ) {
                if (radio == RadioState.OFF) {
                    GlassButton(
                        stringResource(R.string.welcome_turn_on),
                        onTurnOn,
                        Modifier.fillMaxWidth(),
                        kind = ButtonKind.BEGIN,
                        source = source,
                    )
                }
                GlassButton(
                    stringResource(R.string.pair_cancel),
                    onBack,
                    Modifier.align(Alignment.CenterHorizontally),
                    source = source,
                )
            }
        }
    }
}

/** What the picture behind the drops has to know of them, in the pixels of the screen. */
@Stable
private class Sight {
    /** The middle of the nearest drop. */
    var nearest by mutableStateOf<Offset?>(null)

    /** Where the names stand: no line runs through them. */
    val words = mutableStateMapOf<WatchId, Rect>()

    /** Where the words above the drops end. On a small phone and with large text the lines reach them. */
    var titled by mutableFloatStateOf(0f)
}

/**
 * Circles around this phone, at the lower edge. While it listens, one of them travels outwards. The
 * sun that the pairing goes on with rises behind the watch that is nearest.
 */
@Composable
private fun Ripples(searching: Boolean, sight: Sight, modifier: Modifier) {
    val ink = Janus.colors.ink
    val begin = Janus.colors.begin
    val pulse = remember { Animatable(0f) }
    val moves = searching && Janus.motion
    LaunchedEffect(moves) {
        if (moves) pulse.animateTo(1f, infiniteRepeatable(tween(3600, easing = LinearEasing))) else pulse.snapTo(0f)
    }
    val risen by animateFloatAsState(if (sight.nearest != null) 1f else 0f, Springs.arrive(), label = "sun")
    val at by animateOffsetAsState(
        sight.nearest ?: Offset.Zero,
        if (risen > 0f) Springs.travel() else snap(),
        label = "where the sun is",
    )
    Spacer(
        modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawBehind {
            val phone = Offset(size.width / 2, size.height - 40.dp.toPx())
            val step = 74.dp.toPx()
            for (ring in 1..9) {
                drawCircle(
                    ink,
                    ring * step,
                    phone,
                    alpha = (.13f - ring * .011f).coerceAtLeast(.02f),
                    style = Stroke(1.2.dp.toPx()),
                )
            }
            val far = pulse.value
            if (far > 0f) {
                drawCircle(
                    ink,
                    far * 9 * step,
                    phone,
                    alpha = .22f * (1 - far) * (1 - far),
                    style = Stroke(
                        (
                            2 +
                                10 * far
                            ).dp.toPx(),
                    ),
                )
            }
            sight.words.values.forEach { words ->
                val hole = words.inflate(10.dp.toPx())
                scale(1f, hole.height / hole.width, hole.center) {
                    drawCircle(
                        Brush.radialGradient(
                            .55f to Color.Black,
                            1f to Color.Transparent,
                            center = hole.center,
                            radius = hole.width / 2,
                        ),
                        hole.width / 2,
                        hole.center,
                        blendMode = BlendMode.DstOut,
                    )
                }
            }
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Black, Color.Transparent),
                    sight.titled,
                    sight.titled + 24.dp.toPx(),
                ),
                blendMode = BlendMode.DstOut,
            )
            if (risen > 0f) {
                val middle = at + Offset(34.dp.toPx(), (-30 + 40 * (1 - risen)).dp.toPx())
                val sun = Rect(middle, 52.dp.toPx())
                clearOf(sight.words.values.filter { it.overlaps(sun) }, sun) {
                    sun(begin, middle, sun.width / 2, risen.coerceIn(0f, 1f))
                }
            }
        },
    )
}

/**
 * On a small phone the sun may reach the name of another watch. Its light fades there: the name would
 * lose its contrast.
 */
private fun DrawScope.clearOf(words: List<Rect>, area: Rect, draw: DrawScope.() -> Unit) {
    if (words.isEmpty()) return draw()
    drawIntoCanvas { it.saveLayer(area, Paint()) }
    draw()
    words.forEach { place ->
        // The ellipse is nothing up to the corners of the words, and from there to its edge it fades
        val radius = place.width / 2 * sqrt(2f) * 1.4f
        scale(1f, place.height / place.width, place.center) {
            drawCircle(
                Brush.radialGradient(
                    1 / 1.4f to Color.Black,
                    1f to Color.Transparent,
                    center = place.center,
                    radius = radius,
                ),
                radius,
                place.center,
                blendMode = BlendMode.DstOut,
            )
        }
    }
    drawIntoCanvas { it.restore() }
}

@Composable
private fun Drops(
    found: List<FoundWatch>,
    sight: Sight,
    onChoose: (FoundWatch) -> Unit,
    modifier: Modifier,
    source: GlassSource,
) {
    val group = rememberGlassGroup()
    if (found.isEmpty()) SideEffect { sight.nearest = null }
    Layout(
        {
            found.forEachIndexed { index, watch ->
                key(watch.id) { Drop(watch, Berths[index].size, index == 0, sight, group) { onChoose(watch) } }
            }
        },
        modifier.glass(group, GlassStyle.Drop, source),
    ) { measurables, constraints ->
        val placed = measurables.map { it.measure(Constraints(maxWidth = (constraints.maxWidth * .46f).roundToInt())) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placed.forEachIndexed { index, drop ->
                val berth = Berths[index]
                val x = (constraints.maxWidth * berth.x - drop.width / 2f).coerceIn(
                    12.dp.toPx(),
                    (
                        constraints.maxWidth -
                            drop.width -
                            12.dp.toPx()
                        ).coerceAtLeast(12.dp.toPx()),
                )
                val y = (constraints.maxHeight - drop.height) * berth.y
                drop.placeRelative(x.roundToInt(), y.roundToInt())
            }
        }
    }
}

/** A drop rises to its place when the watch is heard for the first time. */
@Composable
private fun Drop(watch: FoundWatch, size: Dp, nearest: Boolean, sight: Sight, group: GlassGroup, onChoose: () -> Unit) {
    DisposableEffect(watch.id) { onDispose { sight.words -= watch.id } }
    val grown by animateDpAsState(size, Springs.travel(), label = "size")
    val touch = rememberGlassTouch()
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, Springs.travel()) }
    val near = watch.signal >= NEAR
    Column(
        Modifier.feels(
            touch,
        ).clickable(null, null, role = Role.Button, onClick = onChoose).semantics(mergeDescendants = true) {
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.small),
    ) {
        Layout(
            {
                Box(Modifier.glassPiece(group, 1000.dp, touch = touch), contentAlignment = Alignment.Center) {
                    Symbol(
                        Symbols.Watch,
                        null,
                        Modifier.graphicsLayer { alpha = rise.value.coerceIn(0f, 1f) },
                        size = 34.dp,
                    )
                }
            },
            if (nearest) {
                Modifier.onGloballyPositioned { sight.nearest = it.boundsInRoot().center }
            } else {
                Modifier
            },
        ) { measurables, _ ->
            // It comes from below, where the phone is, and gets its size on the way
            val full = grown.roundToPx()
            val now = (full * rise.value.coerceAtLeast(0f)).roundToInt()
            val drop = measurables.first().measure(Constraints.fixed(now, now))
            layout(full, full) {
                drop.place(
                    (full - now) / 2,
                    (full - now) / 2 + ((1 - rise.value) * 160.dp.toPx()).roundToInt(),
                )
            }
        }
        Column(
            Modifier.onGloballyPositioned { sight.words[watch.id] = it.boundsInRoot() }.inSky().graphicsLayer {
                alpha = rise.value.coerceIn(0f, 1f)
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(watch.name, style = Janus.type.action, align = TextAlign.Center, maxLines = 2)
            val note = if (watch.paired) {
                R.string.find_known
            } else if (near) {
                R.string.find_near
            } else {
                R.string.find_far
            }
            Text(stringResource(note), style = Janus.type.label, color = Janus.colors.quiet, align = TextAlign.Center)
        }
    }
}

/**
 * The answer is not given here but in a dialog of the system and on the watch. The dialog covers
 * the middle of the screen, and this line below it can still be read. Android may also put the
 * dialog among the notifications, without a sound; then nothing happens here, and it says so.
 */
@Composable
private fun WhereToLook() {
    var long by remember { mutableStateOf(false) }
    val shown = remember { Animatable(0f) }
    val spring = Springs.travel<Float>()
    LaunchedEffect(Unit) {
        shown.animateTo(1f, spring)
        delay(8.seconds)
        long = true
    }
    AnimatedContent(long, Modifier.graphicsLayer { alpha = shown.value.coerceIn(0f, 1f) }, transitionSpec = {
        fadeIn(Springs.travel()) togetherWith
            fadeOut(Springs.answer())
    }, label = "where") {
        Text(
            stringResource(if (it) R.string.pair_compare_long else R.string.pair_compare_where),
            Modifier.fillMaxWidth().padding(bottom = Space.small).semantics {
                liveRegion = LiveRegionMode.Polite
            }.inSky(),
            align = TextAlign.Center,
        )
    }
}

@Composable
internal fun PairingScreen(view: PairingView.Running, onAgain: () -> Unit, onOther: () -> Unit, known: Boolean) {
    val step = view.step
    val words = when (step) {
        PairingStep.Connecting -> stringResource(R.string.pair_connecting, view.name) to
            stringResource(R.string.pair_connecting_text)

        PairingStep.Comparing -> stringResource(R.string.pair_compare) to null

        PairingStep.SettingUp -> stringResource(R.string.pair_setting_up) to
            stringResource(R.string.pair_setting_up_text)

        is PairingStep.Paired -> stringResource(R.string.pair_done) to step.watch.name

        is PairingStep.Failed -> stringResource(step.problem.words.title) to stringResource(step.problem.words.text)
    }
    val done = step is PairingStep.Paired
    val haptics = Janus.haptics
    LaunchedEffect(done) { if (done) haptics.done() }
    Stage(
        words.first,
        figure = {
            PairFigure(
                when (step) {
                    PairingStep.Connecting -> Together.NEAR
                    PairingStep.Comparing -> Together.TOUCHING
                    PairingStep.SettingUp, is PairingStep.Paired -> Together.ONE
                    is PairingStep.Failed -> Together.APART
                },
                number = step == PairingStep.Comparing,
                done = done,
                busy = step == PairingStep.Connecting || step == PairingStep.SettingUp,
            )
        },
        words = {
            AnimatedContent(words, transitionSpec = {
                fadeIn(Springs.travel()) togetherWith fadeOut(Springs.answer())
            }, label = "words") { (title, text) ->
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 132.dp).semantics(mergeDescendants = true) {
                        liveRegion = LiveRegionMode.Assertive
                    },
                    verticalArrangement = Arrangement.spacedBy(Space.card),
                ) {
                    Text(title, Modifier.semantics { heading() }.inSky(), Janus.type.title)
                    if (text != null) Text(text, Modifier.inSky(), color = Janus.colors.quiet)
                }
            }
        },
        buttons = {
            if (step == PairingStep.Comparing) WhereToLook()
            val failed = (step as? PairingStep.Failed)?.problem
            if (failed != null && failed.canRetry) {
                GlassButton(
                    stringResource(R.string.pair_again),
                    onAgain,
                    Modifier.fillMaxWidth(),
                    kind = ButtonKind.BEGIN,
                )
            }
            if (!done) {
                val other = failed != null && !known && failed != Problem.APP_TOO_OLD
                GlassButton(
                    stringResource(if (other) R.string.pair_other else R.string.pair_cancel),
                    onOther,
                    if (failed != null) Modifier.fillMaxWidth() else Modifier.align(Alignment.CenterHorizontally),
                )
            } else {
                Spacer(Modifier.size(Space.mainTarget))
            }
        },
    )
}

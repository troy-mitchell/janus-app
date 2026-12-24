// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.troymitchell.janus.glass.R
import io.github.troymitchell.janus.glass.material.GlassSource
import io.github.troymitchell.janus.glass.material.GlassStyle
import io.github.troymitchell.janus.glass.material.LocalGlassSource
import io.github.troymitchell.janus.glass.material.glass
import io.github.troymitchell.janus.glass.theme.ContinuousShape
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Radius
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.glass.theme.Springs
import io.github.troymitchell.janus.glass.theme.continuousPath
import kotlinx.coroutines.launch

/**
 * Where sheets are shown: above everything, over the glass that floats. [covered] is how far one is
 * open, for the bar below it, which makes room: glass never lies on glass.
 */
@Stable
class SheetHost {
    internal val sheets = mutableStateListOf<@Composable BoxScope.() -> Unit>()
    var covered by mutableFloatStateOf(0f)
        internal set
    val open: Boolean get() = sheets.isNotEmpty()
}

val LocalSheetHost = staticCompositionLocalOf<SheetHost> { error("No SheetHost") }

/** Put this once, last in the window. [source] is all that is below. */
@Composable
fun SheetLayer(host: SheetHost, source: GlassSource, modifier: Modifier = Modifier) = Box(modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalGlassSource provides source) {
        host.sheets.forEach { sheet -> key(sheet) { sheet() } }
    }
}

/**
 * A sheet that comes up to the thumb. It goes away by a pull, a tap beside it, or the back gesture,
 * which it follows. All of that calls [onClose]; [open] decides. Charts do not belong here, they need
 * solid ground.
 */
@Composable
fun GlassSheet(open: Boolean, title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val host = LocalSheetHost.current
    var there by remember { mutableStateOf(false) }
    if (open) there = true
    if (!there) return
    val isOpen by rememberUpdatedState(open)
    val name by rememberUpdatedState(title)
    val close by rememberUpdatedState(onClose)
    val body by rememberUpdatedState(content)
    val sheet: @Composable BoxScope.() -> Unit =
        remember { { SheetBody(host, isOpen, name, { close() }, { there = false }, { body() }) } }
    DisposableEffect(sheet) {
        host.sheets += sheet
        onDispose { host.sheets -= sheet }
    }
}

@Composable
private fun BoxScope.SheetBody(
    host: SheetHost,
    open: Boolean,
    title: String,
    onClose: () -> Unit,
    onGone: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val up = remember { Animatable(0f) }
    var height by remember { mutableFloatStateOf(1f) }
    val gone by rememberUpdatedState(onGone)
    LaunchedEffect(open) {
        up.animateTo(if (open) 1f else 0f, Springs.travel())
        if (!open) gone()
    }
    DisposableEffect(up) { onDispose { host.covered = 0f } }
    LaunchedEffect(up) { snapshotFlow { up.value }.collect { host.covered = it.coerceIn(0f, 1f) } }

    val back = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(back, isBackEnabled = open, onBackCompleted = onClose)
    val gesture = back.transitionState
    val following = if (gesture is NavigationEventTransitionState.InProgress) gesture.latestEvent.progress else 0f

    fun pull(by: Float) {
        scope.launch { up.snapTo((up.value - by / height).coerceIn(0f, 1.03f)) }
    }
    fun release(speed: Float) {
        if (speed > 1200 || (up.value < .7f && speed > -300)) {
            onClose()
        } else {
            scope.launch {
                up.animateTo(
                    1f,
                    Springs.travel(),
                    -speed / height,
                )
            }
        }
    }

    val dim = if (Janus.colors.dark) .45f else .22f
    val closeName = stringResource(R.string.glass_close)
    Box(
        Modifier.matchParentSize().drawBehind { drawRect(Color.Black, alpha = dim * up.value.coerceIn(0f, 1f)) }
            .pointerInput(Unit) { detectTapGestures { onClose() } }
            .clearAndSetSemantics {
                contentDescription = closeName
                onClick {
                    onClose()
                    true
                }
            },
    )

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val scroll = rememberScrollState()
    val link = remember(scroll) { SheetScroll(scroll, ::pull, ::release) { up.value < 1f } }
    val shape = ContinuousShape(Radius.sheet)
    Box(
        Modifier.align(Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(start = 8.dp, end = 8.dp, top = 48.dp, bottom = 8.dp)
            .widthIn(max = Space.readable)
            .graphicsLayer {
                translationY = (1 - up.value) * (size.height + 32.dp.toPx())
                val shrink = 1 - .08f * following
                scaleX = shrink
                scaleY = shrink
                transformOrigin = TransformOrigin(.5f, 1f)
            }
            .onSize { height = it.height.coerceAtLeast(1f) }
            .glass(GlassStyle.Sheet, Radius.sheet)
            .semantics {
                paneTitle = title
                isTraversalGroup = true
                dismiss {
                    onClose()
                    true
                }
            }
            .focusRequester(focus).focusProperties { onExit = { cancelFocusChange() } }.focusTarget()
            .pointerInput(Unit) { detectTapGestures { } }
            .draggable(rememberDraggableState(::pull), Orientation.Vertical, onDragStopped = { release(it) })
            .nestedScroll(link),
    ) {
        Column(Modifier.fillMaxWidth().clip(shape).verticalScroll(scroll).padding(bottom = Space.margin)) {
            val ink = Janus.colors.ink
            Box(
                Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).size(36.dp, 5.dp)
                    .drawBehind { drawPath(continuousPath(Rect(Offset.Zero, size), size.height), ink, alpha = .28f) },
            )
            Text(
                title,
                Modifier.padding(start = 24.dp, end = 24.dp, top = Space.card, bottom = Space.medium).semantics {
                    heading()
                },
                Janus.type.headline,
            )
            content()
        }
    }
}

/** At its top, the content of a sheet hands a downward scroll to the sheet. */
private class SheetScroll(
    private val content: ScrollState,
    private val pull: (Float) -> Unit,
    private val release: (Float) -> Unit,
    private val pulled: () -> Boolean,
) :
    NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y >= 0 || !pulled()) return Offset.Zero
        pull(available.y)
        return Offset(0f, available.y)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0 || content.value > 0) return Offset.Zero
        pull(available.y)
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (!pulled()) return Velocity.Zero
        release(available.y)
        return available
    }
}

/** Ask before something that cannot be undone. The way out is the larger target and comes last, at the thumb. */
@Composable
fun ConfirmSheet(
    open: Boolean,
    title: String,
    text: String,
    confirm: String,
    keep: String,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
) = GlassSheet(open, title, onClose) {
    Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(Space.card)) {
        Text(text, Modifier.padding(bottom = Space.card), color = Janus.colors.quietOnGlass)
        SolidButton(confirm, onConfirm, Modifier.fillMaxWidth(), kind = ButtonKind.GRAVE)
        SolidButton(keep, onClose, Modifier.fillMaxWidth())
    }
}

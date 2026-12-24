// SPDX-License-Identifier: GPL-3.0-only
package org.troy_y.janus.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import java.time.ZonedDateTime
import org.troy_y.janus.glass.control.ButtonKind
import org.troy_y.janus.glass.control.GlassButton
import org.troy_y.janus.glass.control.Symbol
import org.troy_y.janus.glass.control.Symbols
import org.troy_y.janus.glass.control.Text
import org.troy_y.janus.glass.figure.LivingBackground
import org.troy_y.janus.glass.material.GlassStyle
import org.troy_y.janus.glass.material.glass
import org.troy_y.janus.glass.material.glassSource
import org.troy_y.janus.glass.material.rememberGlassSource
import org.troy_y.janus.glass.theme.Janus
import org.troy_y.janus.glass.theme.Space

/** The watch has the phone ring. One large button, for a hand that reaches under a cushion. */
@Composable
internal fun RingScreen(watch: String, time: ZonedDateTime, onFound: () -> Unit) {
    val source = rememberGlassSource(null)
    val title = stringResource(R.string.ring_title)
    val wave = remember { Animatable(0f) }
    val moves = Janus.motion
    LaunchedEffect(moves) { if (moves) wave.animateTo(1f, infiniteRepeatable(tween(1600, easing = LinearEasing))) }
    val ink = Janus.colors.ink
    // Whatever one does first makes it silent
    NavigationBackHandler(
        rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = true,
        onBackCompleted = onFound,
    )
    Box(Modifier.fillMaxSize().semantics { paneTitle = title }.pointerInput(Unit) { detectTapGestures { } }) {
        Box(Modifier.fillMaxSize().glassSource(source)) {
            LivingBackground(time.hour + time.minute / 60f, 1f)
            Spacer(
                Modifier.align(Alignment.Center).padding(bottom = 180.dp).size(1.dp).drawBehind {
                    for (ring in 0..3) {
                        val far = (wave.value + ring) / 4
                        drawCircle(
                            ink,
                            (56 + 170 * far).dp.toPx(),
                            alpha = .24f * (1 - far),
                            style = Stroke(2.dp.toPx()),
                        )
                    }
                },
            )
        }
        Box(
            Modifier.align(
                Alignment.Center,
            ).padding(bottom = 180.dp).size(116.dp).glass(GlassStyle.Drop, 1000.dp, source = source),
            contentAlignment = Alignment.Center,
        ) { Symbol(Symbols.Phone, null, size = 44.dp) }
        Column(
            Modifier.align(
                Alignment.BottomCenter,
            ).widthIn(
                max = Space.readable,
            ).fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = floatingBottom()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.small),
        ) {
            Text(title, Modifier.semantics { heading() }, Janus.type.title, align = TextAlign.Center)
            Text(
                stringResource(R.string.ring_text, watch),
                Modifier.padding(bottom = Space.large),
                color = Janus.colors.quiet,
                align = TextAlign.Center,
            )
            GlassButton(
                stringResource(R.string.ring_stop),
                onFound,
                Modifier.fillMaxWidth(),
                kind = ButtonKind.MAIN,
                source = source,
            )
        }
    }
}

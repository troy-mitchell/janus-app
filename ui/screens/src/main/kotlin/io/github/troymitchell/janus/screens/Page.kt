// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space

/** What floats keeps this distance from the lower edge, more if the system's own bar is there. */
@Composable
internal fun floatingBottom(): Dp =
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().coerceAtLeast(Space.card) + Space.small

@Composable
internal fun statusTop(): Dp = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()

/**
 * One scrolling column, as wide as one can read. It ends above the floating bar, and what scrolls
 * up fades before it reaches the clock of the phone.
 */
@Composable
internal fun Page(
    name: String,
    modifier: Modifier = Modifier,
    title: String? = name,
    scrollModifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val top = statusTop()
    val barHeight = Space.bar + 20.dp * (LocalDensity.current.fontScale - 1).coerceIn(0f, 1f)
    Box(
        modifier.fillMaxSize().semantics { paneTitle = name }.fadesBelow(top)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            scrollModifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(PaddingValues(top = top + Space.small, bottom = floatingBottom() + barHeight + Space.margin)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = Space.readable).fillMaxWidth().padding(horizontal = Space.margin),
                verticalArrangement = Arrangement.spacedBy(Space.card),
            ) {
                if (title != null) {
                    Text(
                        title,
                        Modifier.padding(top = Space.card, bottom = Space.hair).semantics { heading() },
                        Janus.type.title,
                    )
                }
                content()
            }
        }
    }
}

/** Content dissolves under the status bar instead of running through the clock. */
private fun Modifier.fadesBelow(
    top: Dp,
): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val end = (top + 10.dp).toPx()
    drawRect(
        Brush.verticalGradient(.45f to Color.Transparent, 1f to Color.Black, endY = end),
        blendMode = BlendMode.DstIn,
        size = size.copy(height = end),
    )
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space

/** Why there is nothing here, and what to do about it. */
@Composable
fun EmptyState(
    symbol: ImageVector,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) = Column(
    modifier.widthIn(max = 320.dp).padding(Space.margin),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Space.small),
) {
    Symbol(symbol, null, Modifier.padding(bottom = Space.small), size = 44.dp, color = Janus.colors.quiet)
    Text(title, Modifier.semantics { heading() }, Janus.type.headline, align = TextAlign.Center)
    Text(text, color = Janus.colors.quiet, align = TextAlign.Center)
    if (action != null) Box(Modifier.padding(top = Space.medium)) { action() }
}

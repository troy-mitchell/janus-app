// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.theme.Janus

@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = Janus.type.body,
    color: Color = Janus.colors.ink,
    align: TextAlign = TextAlign.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    autoSize: TextAutoSize? = null,
) = BasicText(
    text,
    modifier,
    style.copy(color = color, textAlign = align),
    overflow = TextOverflow.Ellipsis,
    maxLines = maxLines,
    autoSize = autoSize,
)

/** The same with parts that look different, such as a small unit after a number. */
@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    style: TextStyle = Janus.type.body,
    color: Color = Janus.colors.ink,
) =
    BasicText(text, modifier, style.copy(color = color))

/** [description] null: the text beside it says the same. */
@Composable
fun Symbol(
    symbol: ImageVector,
    description: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    color: Color = Janus.colors.ink,
) =
    Image(symbol, description, modifier.size(size.withText()), colorFilter = ColorFilter.tint(color))

/** Symbols grow with the text beside them, but not as far: at 200 % they are half as large again. */
@Composable
fun Dp.withText(): Dp = this * (1 + (LocalDensity.current.fontScale - 1).coerceIn(-.15f, 1f) / 2)

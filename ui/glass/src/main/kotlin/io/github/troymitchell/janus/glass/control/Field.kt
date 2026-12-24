// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.theme.ContinuousShape
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Space

/** One line of text. What does not pass [fits] cannot be typed. */
@Composable
fun Field(
    text: TextFieldState,
    name: String,
    fits: (CharSequence) -> Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) = BasicTextField(
    text, modifier.fillMaxWidth().semantics { contentDescription = name },
    inputTransformation = InputTransformation { if (!fits(asCharSequence())) revertAllChanges() },
    textStyle = Janus.type.headline.copy(color = Janus.colors.ink),
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
    onKeyboardAction = { onDone() },
    lineLimits = TextFieldLineLimits.SingleLine,
    cursorBrush = SolidColor(Janus.colors.motion),
    decorator = { field ->
        Box(
            Modifier.clip(
                ContinuousShape(18.dp),
            ).background(
                Janus.colors.well,
            ).heightIn(min = Space.mainTarget).padding(horizontal = 18.dp, vertical = Space.card),
            contentAlignment = Alignment.CenterStart,
        ) { field() }
    },
)

// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.toSize

internal fun Modifier.onSize(report: (Size) -> Unit): Modifier = onSizeChanged { report(it.toSize()) }

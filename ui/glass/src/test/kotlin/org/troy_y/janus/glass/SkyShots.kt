// SPDX-License-Identifier: GPL-3.0-only
package org.troy_y.janus.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.junit.Test
import org.troy_y.janus.glass.control.Text
import org.troy_y.janus.glass.figure.LivingBackground
import org.troy_y.janus.glass.theme.Janus

/** The background over a day, and below it with the goal reached. */
class SkyShots : Shots() {
    private fun sky(name: String, look: Look) = shot(name, look, "w800dp-h500dp-160dpi", front = {
        Column {
            listOf(0f, 1f).forEach { warmth ->
                Row(Modifier.weight(1f)) {
                    listOf(1f, 6f, 8f, 11f, 14f, 17f, 20f, 23f).forEach { hour ->
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            LivingBackground(hour, warmth)
                            Text("${hour.toInt()} h", Modifier.align(Alignment.Center).fillMaxWidth(), Janus.type.label)
                        }
                    }
                }
            }
        }
    })

    @Test fun light() = sky("sky-light", Look())

    @Test fun dark() = sky("sky-dark", Look(dark = true))
}

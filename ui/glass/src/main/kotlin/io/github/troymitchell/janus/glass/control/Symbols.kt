// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.control

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** One family: a grid of 24, lines of 1.8 with round ends, nothing filled that can be a line. */
object Symbols {
    val Today = line("Today", "M12 3.6a8.4 8.4 0 1 1-7.9 5.6")
    val Activity = line("Activity", "M6 13.6v4.6M12 6v12.2M18 9.8v8.4", width = 2.6f)
    val Watch = line(
        "Watch",
        "M10 6.2h4a3.4 3.4 0 0 1 3.4 3.4v4.8a3.4 3.4 0 0 1-3.4 3.4h-4a3.4 3.4 0 0 1-3.4-3.4V9.6A3.4 3.4 0 0 1 10 6.2z" +
            "M8.9 6.2l.6-2.9h5l.6 2.9M8.9 17.8l.6 2.9h5l.6-2.9M20 10.8v2.4",
    )
    val Sync = line("Sync", "M4.3 10.8A7.9 7.9 0 0 1 18.4 7.3M19 3.6v4h-4M19.7 13.2A7.9 7.9 0 0 1 5.6 16.7M5 20.4v-4h4")
    val Find = line(
        "Find",
        "M8.5 8.6a4.9 4.9 0 0 0 0 6.8M15.5 8.6a4.9 4.9 0 0 1 0 6.8M5.6 5.7a9 9 0 0 0 0 12.6M18.4 5.7a9 9 0 0 1 0 12.6",
        fill = "M12 10.4a1.6 1.6 0 1 0 0 3.2 1.6 1.6 0 0 0 0-3.2z",
    )
    val Stop =
        line(
            "Stop",
            "",
            fill = "M9 6.5h6A2.5 2.5 0 0 1 17.5 9v6a2.5 2.5 0 0 1-2.5 2.5H9A2.5 2.5 0 0 1 6.5 15" +
                "V9A2.5 2.5 0 0 1 9 6.5z",
        )
    val Heart =
        line(
            "Heart",
            "M12 19.6C8.2 16.9 4 13.4 4 9.4A4.3 4.3 0 0 1 8.3 5c1.6 0 2.9.8 3.7 2.1" +
                "C12.8 5.8 14.1 5 15.7 5A4.3 4.3 0 0 1 20 9.4c0 4-4.2 7.5-8 10.2z",
        )
    val Distance =
        line(
            "Distance",
            "M8 18.5h7.7a3.2 3.2 0 0 0 0-6.5H8.3a3.2 3.2 0 0 1 0-6.5H16",
            fill = "M5.6 16.6a1.9 1.9 0 1 0 0 3.8 1.9 1.9 0 0 0 0-3.8zM18.4 3.6" +
                "a1.9 1.9 0 1 0 0 3.8 1.9 1.9 0 0 0 0-3.8z",
        )
    val Energy =
        line(
            "Energy",
            "M12.2 3.5c.7 3.3 5.8 5.3 5.8 10.3a6 6 0 0 1-12 .2" +
                "c0-2.3 1.2-3.8 2.4-5 .3 1.5 1 2.3 1.9 2.7-.1-3 .5-6 1.9-8.2z",
        )
    val Chevron = line("Chevron", "M9.5 5.8l6.2 6.2-6.2 6.2", mirror = true)
    val Back = line("Back", "M14.5 5.8L8.3 12l6.2 6.2", mirror = true)
    val Check = line("Check", "M5.2 12.7l4.4 4.4L18.8 7.6")
    val Plus = line("Plus", "M12 5.5v13M5.5 12h13")
    val Minus = line("Minus", "M5.5 12h13")
    val Warning = line(
        "Warning",
        "M12 4.3a1.9 1.9 0 0 1 1.7 1l6.2 11.1a1.9 1.9 0 0 1-1.7 2.9H5.8" +
            "a1.9 1.9 0 0 1-1.7-2.9L10.3 5.3a1.9 1.9 0 0 1 1.7-1zM12 9.4v4",
        fill = "M12 15.3a1 1 0 1 0 0 2 1 1 0 0 0 0-2z",
    )
    val Bluetooth = line("Bluetooth", "M7 7.7l10 8.6-5 4.2v-17l5 4.2-10 8.6")
    val Phone =
        line(
            "Phone",
            "M9.3 3.5h5.4A2.3 2.3 0 0 1 17 5.8v12.4a2.3 2.3 0 0 1-2.3 2.3H9.3" +
                "A2.3 2.3 0 0 1 7 18.2V5.8a2.3 2.3 0 0 1 2.3-2.3zM11 17.8h2",
        )
    val Off = line("Off", "M12 3.8v7.7M7.3 6.9a7.4 7.4 0 1 0 9.4 0")
    val Update = line("Update", "M12 4v10.5M7.7 10.5L12 14.8l4.3-4.3M5.5 19.3h13")

    private fun line(
        name: String,
        lines: String,
        fill: String = "",
        mirror: Boolean = false,
        width: Float = 1.8f,
    ): ImageVector {
        val ink = SolidColor(Color.Black)
        return ImageVector.Builder("Symbols.$name", 24.dp, 24.dp, 24f, 24f, autoMirror = mirror).apply {
            if (lines.isNotEmpty()) {
                addPath(
                    addPathNodes(lines),
                    stroke = ink,
                    strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
            if (fill.isNotEmpty()) addPath(addPathNodes(fill), fill = ink)
        }.build()
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.figure

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.min
import kotlin.math.roundToInt

/** Stars that look the same and are drawn at once: [points] is x and y in turn. */
internal class Stars(val points: FloatArray, val look: Look) {
    /** How a star looks: its place in [StarSizes], and which of the three colors it has. */
    data class Look(val size: Int, val color: Int)
}

/** Diameter in dp and opacity, from the many faint stars to the few bright ones. */
internal val StarSizes = listOf(.62f to .34f, .85f to .50f, 1.15f to .70f, 1.6f to .88f, 2.3f to 1f)

/**
 * The band of the icon across a whole screen: uneven, with dark lanes. Few stars lie below it, where
 * most pages have their words. The stars are always the same ones. To find a place for thousands of
 * them takes a phone half a second, so they come from a file, which `StarMaker` in the tests has made.
 */
internal class MilkyWay(stars: List<Star>) {
    /**
     * [x] is a share of the width of the screen. [y] is one of its height, but in the band it counts
     * from the middle of the band and in widths, so that the band has the same shape on every screen.
     */
    class Star(val x: Float, val y: Float, val inBand: Boolean, val look: Stars.Look)

    private val alike = stars.groupBy { it.look }

    /** The stars on a screen of [size], without those that touch one of [words]. [dp] is in pixels. */
    fun on(size: Size, dp: Float, words: Collection<Rect> = emptyList()): List<Stars> {
        // On a tall phone the band is in the upper half, behind the figure. On a wide screen it stays there
        val middle = min(.80f * size.width, .45f * size.height)
        val taken = words.map { it.inflate(StarSizes.last().first * dp) }
        return alike.map { (look, stars) ->
            val points = FloatArray(stars.size * 2)
            var end = 0
            for (star in stars) {
                val x = star.x * size.width
                val y = if (star.inBand) middle + star.y * size.width else star.y * size.height
                if (taken.any { Offset(x, y) in it }) continue
                points[end++] = x
                points[end++] = y
            }
            Stars(points.copyOf(end), look)
        }
    }

    companion object {
        /** Bytes of a star in a file: x and y as [place] has them, then how it looks. */
        const val RECORD = 5
        private const val IN_BAND = 0x80

        private val Looks = List(StarSizes.size * 3) { Stars.Look(it / 3, it % 3) }

        /** Places from -2 to 2 in two bytes: a step is less than a tenth of a pixel of a phone. */
        private fun place(bytes: Short) = (bytes.toInt() and 0xFFFF) / 16384f - 2

        fun read(file: InputStream): MilkyWay {
            val bytes = ByteBuffer.wrap(file.use { it.readBytes() })
            return MilkyWay(
                List(bytes.capacity() / RECORD) {
                    val x = place(bytes.getShort())
                    val y = place(bytes.getShort())
                    val look = bytes.get().toInt() and 0xFF
                    Star(x, y, look and IN_BAND != 0, Looks[look and IN_BAND.inv()])
                },
            )
        }

        fun write(stars: List<Star>): ByteArray = ByteBuffer.allocate(stars.size * RECORD).apply {
            stars.forEach { star ->
                listOf(star.x, star.y).forEach { putShort(((it + 2) * 16384).roundToInt().toShort()) }
                put((Looks.indexOf(star.look) or if (star.inBand) IN_BAND else 0).toByte())
            }
        }.array()
    }
}

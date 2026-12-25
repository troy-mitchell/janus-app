// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.core.graphics.scale
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage

/** Width and height of a phone on which two pixels are one dp. */
const val PHONE = "w411dp-h914dp-xhdpi"

/**
 * Another processor may round a color differently, so five steps of 256 are the same color. Then ten
 * pixels have to differ: a letter is more than that.
 */
private val Tolerance = RoborazziOptions.CompareOptions(
    imageComparator = SimpleImageComparator(maxDistance = .02f),
    changeThreshold = .00003f,
)

/**
 * Record or compare the reference picture [name] in `src/test/screenshots`.
 *
 * One of its pixels is one dp. The lowest bit of each channel is left out: there is only the grain
 * that keeps gradients smooth, and it would be most of the file. `-Pjanus.shots.large` stores what
 * was drawn, for a close look; do not commit that.
 */
fun SemanticsNodeInteraction.picture(name: String) = drawn { it / 2 }.compare("src/test/screenshots/$name.png")

/** The same for a picture in a document, [width] pixels wide. Its place is [path], as seen from the module. */
fun SemanticsNodeInteraction.picture(path: String, width: Int) = drawn { width }.compare(path)

/** Record or compare this picture, whose place is [path] as seen from the module. */
fun Bitmap.compare(path: String) = captureRoboImage(path, RoborazziOptions(compareOptions = Tolerance))

/** What is on the screen, as wide as [width] makes of the width it is drawn in. */
private fun SemanticsNodeInteraction.drawn(width: (Int) -> Int): Bitmap {
    val drawn = captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, true)
    if (System.getProperty("janus.shots.large") != null) return drawn
    val wide = width(drawn.width)
    return drawn.scale(wide, drawn.height * wide / drawn.width).copy(Bitmap.Config.ARGB_8888, true).apply {
        val pixels = IntArray(this.width * height)
        getPixels(pixels, 0, this.width, 0, 0, this.width, height)
        for (index in pixels.indices) pixels[index] = pixels[index] and 0xFFFEFEFE.toInt()
        setPixels(pixels, 0, this.width, 0, 0, this.width, height)
    }
}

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
fun SemanticsNodeInteraction.picture(name: String) {
    val drawn = captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, true)
    val picture = if (System.getProperty("janus.shots.large") != null) {
        drawn
    } else {
        drawn.scale(drawn.width / 2, drawn.height / 2).copy(Bitmap.Config.ARGB_8888, true).apply {
            val pixels = IntArray(width * height)
            getPixels(pixels, 0, width, 0, 0, width, height)
            for (index in pixels.indices) pixels[index] = pixels[index] and 0xFFFEFEFE.toInt()
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }
    picture.captureRoboImage("src/test/screenshots/$name.png", RoborazziOptions(compareOptions = Tolerance))
}

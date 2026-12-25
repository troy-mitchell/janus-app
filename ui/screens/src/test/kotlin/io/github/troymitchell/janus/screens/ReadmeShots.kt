// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.core.graphics.createBitmap
import io.github.troymitchell.janus.glass.PHONE
import io.github.troymitchell.janus.glass.compare
import io.github.troymitchell.janus.glass.material.GlassQuality
import io.github.troymitchell.janus.glass.picture
import io.github.troymitchell.janus.glass.theme.JanusTheme
import io.github.troymitchell.janus.glass.theme.continuousPath
import io.github.troymitchell.janus.model.FoundWatch
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.Today
import io.github.troymitchell.janus.model.WatchId
import java.time.ZonedDateTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val IMAGES = "../../docs/images"

/**
 * The pictures of the README, in `docs/images`. They are finer than those of `ScreenShots`, nearly
 * two pixels to each of a page with three beside each other. They show only what a watch of today
 * has: it measures no distance, no energy and no heart rate. The first steps are in light, as the
 * stars of the night would make files of 250 kB.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class ReadmeShots {
    @get:Rule
    val rule = createComposeRule()

    private fun shot(
        name: String,
        center: PlayCenter,
        dark: Boolean = false,
        now: ZonedDateTime = Now,
        act: () -> Unit = {
        },
    ) {
        rule.setContent {
            JanusTheme(dark, GlassQuality.LENS, motion = true) {
                JanusContent(center, PlayHistory(now), PlayAccess()) { now }
            }
        }
        rule.waitForIdle()
        act()
        rule.waitForIdle()
        rule.onRoot().picture("$IMAGES/$name.png", width = 480)
    }

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        rule.waitForIdle()
    }

    private fun connected(now: ZonedDateTime = Now) =
        PlayCenter(Connected.copy(today = Today(now.toLocalDate(), 6240, 8000)))

    @Test fun welcome() = shot("welcome", PlayCenter(radio = RadioState.NOT_ALLOWED))

    @Test fun pairing() {
        val center = PlayCenter()
        center.found.value = listOf(
            FoundWatch(WatchId("1"), "Ada's watch", -48, false),
            FoundWatch(WatchId("2"), "HK10 Pro Max+", -66, false),
            FoundWatch(WatchId("3"), "Grace's watch", -79, false),
        )
        shot("pairing", center) {
            tap("Find my watch")
            // It looks for watches until one is chosen, and does not come to rest
            rule.mainClock.autoAdvance = false
            rule.mainClock.advanceTimeBy(2_200)
        }
    }

    @Test fun today() = shot("today-light", connected())

    @Test fun todayDark() = shot("today-dark", connected(), dark = true)

    /** On a Saturday evening, so that each day of the week has its bar. */
    @Test fun week() {
        val evening = Now.plusDays(3).withHour(20)
        shot("week", connected(evening), now = evening) { tap("Activity") }
    }

    @Test fun settings() = shot("settings", connected(), dark = true) {
        tap("Watch")
        rule.reach(hasText("Settings")).performClick()
    }

    /** As a launcher cuts it: the middle 72 of the 108 dp, three pixels to each. */
    @Test fun icon() {
        RuntimeEnvironment.setQualifiers("+xxhdpi")
        val icon = RuntimeEnvironment.getApplication().getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val side = 72 * 3
        val cut = createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(cut)
        val shape = continuousPath(Rect(Offset.Zero, Size(side.toFloat(), side.toFloat())), side * .28f)
        canvas.drawPath(shape.asAndroidPath(), Paint(Paint.ANTI_ALIAS_FLAG))
        // Only where the shape is
        canvas.saveLayer(null, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) })
        listOf(icon.background, icon.foreground).forEach {
            it.setBounds(-side / 4, -side / 4, side * 5 / 4, side * 5 / 4)
            it.draw(canvas)
        }
        canvas.restore()
        cut.compare("$IMAGES/icon.png")
    }
}

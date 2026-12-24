// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.theme

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext

/** The three springs of the app. Following a finger needs none: it happens in the same frame. */
object Springs {
    /** Answer a tap. */
    fun <T> answer(
        threshold: T? = null,
    ): FiniteAnimationSpec<T> = spring(dampingRatio = .75f, stiffness = 700f, visibilityThreshold = threshold)

    /** Move something to another place. */
    fun <T> travel(
        threshold: T? = null,
    ): FiniteAnimationSpec<T> = spring(dampingRatio = .9f, stiffness = 380f, visibilityThreshold = threshold)

    /** A value arrives. */
    fun <T> arrive(
        threshold: T? = null,
    ): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 120f, visibilityThreshold = threshold)
}

/** What the hand feels. An error is seen, not felt. */
@Stable
class Haptics internal constructor(private val feedback: HapticFeedback) {
    /** A selection has passed a step. */
    fun tick() = feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)

    /** Steps that come close after each other, as on a wheel or a slider. */
    fun fineTick() = feedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)

    /** Something is done. */
    fun done() = feedback.performHapticFeedback(HapticFeedbackType.Confirm)
}

/**
 * Whether the user lets things move. *Remove animations* sets the scale to 0. Compose ends its
 * animations at once then; what would move without an end has to ask here.
 */
@Composable
internal fun motionAllowed(): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun read() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    var allowed by remember(resolver) { mutableStateOf(read()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                allowed = read()
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return allowed
}

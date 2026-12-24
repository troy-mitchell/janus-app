// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.material

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/** The three forms of the material. */
enum class GlassQuality {
    /** Bent light, frost, highlight, merging. Android 13 and newer. */
    LENS,

    /** Frost, tint, a drawn rim. Android 12. */
    FROST,

    /** Nothing shows through. */
    SOLID,
}

val LocalGlassQuality = staticCompositionLocalOf { GlassQuality.SOLID }

/** What the phone can do and the user wants. */
@Composable
internal fun rememberGlassQuality(): GlassQuality {
    val context = LocalContext.current
    var solid by remember(context) { mutableStateOf(wantsSolid(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                solid = wantsSolid(context)
            }
        }
        val saver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                solid = wantsSolid(context)
            }
        }
        context.contentResolver.registerContentObserver(Settings.Global.getUriFor(NO_BLUR), false, observer)
        context.contentResolver.registerContentObserver(Settings.Secure.getUriFor(HIGH_CONTRAST), false, observer)
        context.registerReceiver(saver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        solid = wantsSolid(context)
        onDispose {
            context.contentResolver.unregisterContentObserver(observer)
            context.unregisterReceiver(saver)
        }
    }
    return when {
        solid -> GlassQuality.SOLID
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> GlassQuality.LENS
        else -> GlassQuality.FROST
    }
}

/** The switch behind *Reduce blur effects*, and before it had that name, behind *Allow window-level blurs*. */
private const val NO_BLUR = "disable_window_blurs"
private const val HIGH_CONTRAST = "high_text_contrast_enabled"

private fun wantsSolid(context: Context): Boolean {
    if (context.getSystemService(PowerManager::class.java).isPowerSaveMode) return true
    // Neither name is part of the public API. A phone that does not let us read them says nothing
    fun on(read: () -> Int) = runCatching(read).getOrDefault(0) == 1
    return on { Settings.Global.getInt(context.contentResolver, NO_BLUR, 0) } ||
        on { Settings.Secure.getInt(context.contentResolver, HIGH_CONTRAST, 0) }
}

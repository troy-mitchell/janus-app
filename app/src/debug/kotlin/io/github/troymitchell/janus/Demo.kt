// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.content.Intent
import io.github.troymitchell.janus.fakes.PlayScene
import io.github.troymitchell.janus.fakes.PlayWatchCenter
import io.github.troymitchell.janus.model.ActivityHistory
import io.github.troymitchell.janus.model.WatchCenter
import java.time.Instant
import java.time.ZoneId

/**
 * The app with a play watch, for `am start ... --ez demo true --es state syncing`. The states are in
 * [PlayScene.named]. Neither Bluetooth nor the stores are touched.
 */
internal fun demo(intent: Intent): Graph? {
    if (!intent.getBooleanExtra("demo", false)) return null
    val name = intent.getStringExtra("state") ?: PlayScene.DEFAULT
    val play = PlayWatchCenter(name, Instant.now(), ZoneId.systemDefault())
    return object : Graph {
        override val center: WatchCenter = play
        override val history: ActivityHistory = play
    }
}

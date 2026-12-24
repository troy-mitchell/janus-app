// SPDX-License-Identifier: GPL-3.0-only
package org.troy_y.janus

import android.content.Intent
import java.time.Instant
import java.time.ZoneId
import org.troy_y.janus.fakes.PlayScene
import org.troy_y.janus.fakes.PlayWatchCenter
import org.troy_y.janus.model.ActivityHistory
import org.troy_y.janus.model.WatchCenter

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

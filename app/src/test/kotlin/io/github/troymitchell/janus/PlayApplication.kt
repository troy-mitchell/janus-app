// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import io.github.troymitchell.janus.fakes.PlayWatchCenter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import org.robolectric.Shadows.shadowOf

/** The process with a play watch, "not read yet" until [ready]. */
internal class PlayApplication : JanusApplication() {
    override val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val play = PlayWatchCenter("no-watch")
    val ready = CompletableDeferred<Unit>()

    override fun build(visible: StateFlow<Boolean>) = object : Graph {
        override val center = play
        override val history = play

        override suspend fun awaitReady() = ready.await()
    }

    /** The known watch of a scene appears. */
    fun show(scene: String) {
        val from = PlayWatchCenter(scene)
        play.radio.value = from.radio.value
        play.watch.value = from.watch.value
    }
}

internal val app get() = ApplicationProvider.getApplicationContext<PlayApplication>()

/** Run what waits for the main thread. */
internal fun idle() = shadowOf(Looper.getMainLooper()).idle()

// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.app.Application
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow

/** The process: it owns the graph, and all work that no screen owns. */
internal open class JanusApplication : Application() {
    /** Ends with the process. */
    open val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** For the activity that is open to show. */
    val dialogs = ActivityDialogs()

    lateinit var graph: Graph
        private set

    lateinit var ringer: Ringer
        private set

    lateinit var background: Background
        private set

    override fun onCreate() {
        super.onCreate()
        val visibility = Visibility {
            graph.onReturn()
            background.start()
        }
        registerActivityLifecycleCallbacks(visibility)
        createChannels(this)
        ringer = Ringer(this, AndroidAlarm(this))
        graph = build(visibility.visible)
        background = Background(this, graph)
        ringer.attend(graph.center, visibility.visible, scope)
        background.attend(scope)
    }

    /** Tests build another one. */
    protected open fun build(visible: StateFlow<Boolean>): Graph =
        LiveGraph(this, scope, visible, ringer::mayRing, dialogs)
}

internal val Context.janus get() = applicationContext as JanusApplication

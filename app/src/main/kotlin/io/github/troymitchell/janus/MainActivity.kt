// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import io.github.troymitchell.janus.screens.JanusApp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal class MainActivity : ComponentActivity() {
    /** The play watch of the demo mode shall live as long as the screens that show it. */
    internal class Held : ViewModel() {
        var graph: Graph? = null
    }

    private val held by viewModels<Held>()

    /** What this activity shows: the watch of this app, or a played one. */
    val shown: Graph get() = held.graph ?: (demo(intent) ?: janus.graph).also { held.graph = it }

    lateinit var questions: BluetoothQuestions
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val graph = shown
        questions = BluetoothQuestions(this, graph::onReturn)
        janus.dialogs.attach(this)
        lifecycleScope.launch {
            graph.awaitReady()
            // Asked once the first watch is paired: then it is plain what it is for
            graph.center.watch.map { it != null }.distinctUntilChanged().drop(1).filter { it }
                .collect { questions.allowNotifications() }
        }
        setContent {
            // Null only means "no watch" once the store was read
            val ready by produceState(false) {
                graph.awaitReady()
                value = true
            }
            if (ready) JanusApp(graph.center, graph.history, questions)
        }
    }
}

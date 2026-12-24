// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import io.github.troymitchell.janus.model.FoundWatch
import io.github.troymitchell.janus.model.PairingStep
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.WatchCenter
import io.github.troymitchell.janus.model.WatchId
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where one is on the way to a watch. */
internal sealed interface PairingView {
    /** [refused]: the user said no to the permission, or Android [blocked] the question. */
    data class Welcome(val refused: Boolean = false, val blocked: Boolean = false) : PairingView

    data object Find : PairingView

    data class Running(val id: WatchId, val name: String, val step: PairingStep) : PairingView
}

/**
 * From the first start to a paired watch, and again when the watch has forgotten the phone. It lives
 * longer than a screen: turning the phone must not give up a pairing.
 */
internal class PairingModel(private val center: WatchCenter, private val scope: CoroutineScope) {
    private val state = MutableStateFlow<PairingView?>(null)
    private var job: Job? = null

    /** Null: nothing to do here, there is a watch. */
    val view: StateFlow<PairingView?> = state.asStateFlow()
    val radio: StateFlow<RadioState> get() = center.radio
    val nearby: Flow<List<FoundWatch>> = center.nearby()

    init {
        scope.launch {
            center.watch.collect { watch ->
                // A pairing under way makes the watch known before it is done
                if (watch == null && state.value == null) state.value = PairingView.Welcome()
                if (watch != null && (state.value is PairingView.Welcome || state.value == PairingView.Find)) {
                    state.value = null
                }
            }
        }
    }

    /**
     * The one button of the welcome: whatever is missing is asked for on the way. [access] belongs to
     * an activity, so it is not kept.
     */
    fun begin(access: BluetoothAccess) = step {
        if (radio.value == RadioState.NOT_ALLOWED) {
            when (access.allow()) {
                BluetoothAccess.Answer.ALLOWED -> Unit

                BluetoothAccess.Answer.DENIED -> return@step show(PairingView.Welcome(refused = true))

                BluetoothAccess.Answer.NOT_ASKED -> return@step show(
                    PairingView.Welcome(refused = true, blocked = true),
                )
            }
        }
        if (radio.value == RadioState.OFF && !access.turnOn()) return@step show(PairingView.Welcome())
        show(PairingView.Find)
    }

    fun pair(id: WatchId, name: String) = step {
        show(PairingView.Running(id, name, PairingStep.Connecting))
        try {
            center.pair(id).collect { show(PairingView.Running(id, name, it)) }
        } catch (gone: CancellationException) {
            throw gone
        } catch (@Suppress("TooGenericExceptionCaught") unexpected: Exception) {
            show(PairingView.Running(id, name, PairingStep.Failed(Problem.FAILED)))
        }
        if ((state.value as? PairingView.Running)?.step is PairingStep.Paired) {
            delay(READY)
            show(null)
        }
    }

    fun again() {
        val now = state.value as? PairingView.Running ?: return
        pair(now.id, now.name)
    }

    /** One step back: from a pairing to the search, from there to the start. */
    fun back() {
        job?.cancel()
        state.value = when (state.value) {
            is PairingView.Running -> if (center.watch.value == null) PairingView.Find else null
            else -> if (center.watch.value == null) PairingView.Welcome() else null
        }
    }

    private fun show(view: PairingView?) {
        state.value = view
    }

    private fun step(work: suspend () -> Unit) {
        job?.cancel()
        job = scope.launch { work() }
    }

    private companion object {
        /** Long enough to see that it is done. */
        val READY = 1400.milliseconds
    }
}

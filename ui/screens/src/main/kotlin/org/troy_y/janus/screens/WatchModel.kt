// SPDX-License-Identifier: GPL-3.0-only
package org.troy_y.janus.screens

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.troy_y.janus.model.Outcome
import org.troy_y.janus.model.Problem
import org.troy_y.janus.model.SettingsChange
import org.troy_y.janus.model.WatchCenter

/** What the user wants of the known watch, and what of it is still open. */
internal class WatchModel(private val center: WatchCenter, private val scope: CoroutineScope) {
    private val wished = MutableStateFlow(SettingsChange())
    private val finds = MutableStateFlow(false)
    private val refusals = Channel<Problem>(1, BufferOverflow.DROP_OLDEST)
    private var finding: Job? = null

    /** Asked for and not confirmed: only what is not null. */
    val wishes: StateFlow<SettingsChange> = wished.asStateFlow()

    /** The watch draws attention to itself. */
    val locating: StateFlow<Boolean> = finds.asStateFlow()

    /** Something the user asked for did not happen. */
    val failures: Flow<Problem> = refusals.receiveAsFlow()

    fun connect(on: Boolean) = center.keepConnected(on)

    fun sync() = ask { center.sync() }

    fun change(change: SettingsChange) {
        wished.update { it + change }
        scope.launch {
            val outcome = center.change(change)
            // A later wish for the same setting stays open: its own answer is still to come
            wished.update { it - change }
            if (outcome is Outcome.Failed) refusals.trySend(outcome.problem)
        }
    }

    fun locate(on: Boolean) {
        finding?.cancel()
        finding = scope.launch {
            val outcome = center.locate(on)
            finds.value = on && outcome == Outcome.Done
            if (outcome is Outcome.Failed) refusals.trySend(outcome.problem)
            if (!finds.value) return@launch
            // The watch stops by itself and does not tell
            delay(LOCATES)
            finds.value = false
        }
    }

    fun forget() = ask { center.forget() }

    private fun ask(what: suspend () -> Outcome) {
        scope.launch {
            val outcome = what()
            if (outcome is Outcome.Failed) refusals.trySend(outcome.problem)
        }
    }

    private companion object {
        /** The protocol's longest. */
        val LOCATES = 30.seconds
    }
}

private operator fun SettingsChange.plus(other: SettingsChange) = SettingsChange(
    other.name ?: name,
    other.brightness ?: brightness,
    other.raiseToWake ?: raiseToWake,
    other.screenTimeout ?: screenTimeout,
    other.language ?: language,
    other.hour12 ?: hour12,
    other.stepGoal ?: stepGoal,
)

/** Without what [other] has with the same value. */
private operator fun SettingsChange.minus(other: SettingsChange) = SettingsChange(
    name.takeIf { it != other.name },
    brightness.takeIf { it != other.brightness },
    raiseToWake.takeIf {
        it !=
            other.raiseToWake
    },
    screenTimeout.takeIf { it != other.screenTimeout },
    language.takeIf {
        it !=
            other.language
    },
    hour12.takeIf { it != other.hour12 },
    stepGoal.takeIf { it != other.stepGoal },
)

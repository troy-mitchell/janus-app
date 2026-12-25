// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import io.github.troymitchell.janus.model.Outcome
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.SettingsChange
import io.github.troymitchell.janus.model.WatchCenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the user wants of the known watch, and what of it is still open. */
internal class WatchModel(private val center: WatchCenter, private val scope: CoroutineScope) {
    private val wished = MutableStateFlow(SettingsChange())
    private val refusals = Channel<Problem>(1, BufferOverflow.DROP_OLDEST)

    /** Asked for and not confirmed: only what is not null. */
    val wishes: StateFlow<SettingsChange> = wished.asStateFlow()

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

    fun locate(on: Boolean) = ask { center.locate(on) }

    fun forget() = ask { center.forget() }

    private fun ask(what: suspend () -> Outcome) {
        scope.launch {
            val outcome = what()
            if (outcome is Outcome.Failed) refusals.trySend(outcome.problem)
        }
    }
}

private operator fun SettingsChange.plus(other: SettingsChange) = SettingsChange(
    other.name ?: name,
    other.brightness ?: brightness,
    other.raiseToWake ?: raiseToWake,
    other.screenTimeout ?: screenTimeout,
    // Back to the phone's language: the one chosen before is not wished any more
    other.language ?: language.takeIf { other.automaticLanguage != true },
    other.automaticLanguage ?: automaticLanguage,
    other.hour12 ?: hour12,
    other.automaticTime ?: automaticTime,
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
    automaticLanguage.takeIf { it != other.automaticLanguage },
    hour12.takeIf { it != other.hour12 },
    automaticTime.takeIf { it != other.automaticTime },
    stepGoal.takeIf { it != other.stepGoal },
)

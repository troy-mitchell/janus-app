// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import io.github.troymitchell.janus.model.Ability
import io.github.troymitchell.janus.model.ActivityHistory
import io.github.troymitchell.janus.model.Battery
import io.github.troymitchell.janus.model.Charge
import io.github.troymitchell.janus.model.DaySteps
import io.github.troymitchell.janus.model.FoundWatch
import io.github.troymitchell.janus.model.HourSteps
import io.github.troymitchell.janus.model.Language
import io.github.troymitchell.janus.model.LinkState
import io.github.troymitchell.janus.model.Outcome
import io.github.troymitchell.janus.model.PairingStep
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.SettingsChange
import io.github.troymitchell.janus.model.SyncState
import io.github.troymitchell.janus.model.Today
import io.github.troymitchell.janus.model.WatchCenter
import io.github.troymitchell.janus.model.WatchId
import io.github.troymitchell.janus.model.WatchIdentity
import io.github.troymitchell.janus.model.WatchSettings
import io.github.troymitchell.janus.model.WatchSnapshot
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

internal val Zone: ZoneId = ZoneId.of("Europe/Berlin")
internal val Now: ZonedDateTime = ZonedDateTime.of(2026, 12, 23, 10, 9, 0, 0, Zone)
internal val Day: LocalDate = Now.toLocalDate()

internal val Identity = WatchIdentity(WatchId("play"), "Ada's watch", "HK10 Pro Max+", "0.0.1-1a2b3c4", "PLAY-0001")
internal val Settings = WatchSettings(
    "Ada's watch",
    60,
    raiseToWake = true,
    screenTimeout = 15,
    language = "en",
    automaticLanguage = true,
    hour12 = false,
    automaticTime = true,
    stepGoal = 8000,
    languages = listOf(Language("en", "English"), Language("zh", "简体中文")),
)

internal val Connected = WatchSnapshot(
    Identity,
    LinkState.Connected(Now.minusHours(1).toInstant()),
    Ability.entries.toSet(),
    Battery(82, Charge.NOT_CHARGING, false),
    Today(Day, 6240, 8000, 4210),
    Settings,
    syncedAt = Now.minusMinutes(12).toInstant(),
    heardAt = Now.minusMinutes(1).toInstant(),
)

/** A center a test drives by hand. What is asked of it is written down, and answered with [answer]. */
internal class PlayCenter(watch: WatchSnapshot? = null, radio: RadioState = RadioState.READY) : WatchCenter {
    override val radio = MutableStateFlow(radio)
    override val watch = MutableStateFlow(watch)
    override val ringUntil = MutableStateFlow<Instant?>(null)
    val found = MutableStateFlow(emptyList<FoundWatch>())
    val asked = mutableListOf<String>()

    /** Null: answers wait for [release]. */
    var answer: Outcome? = Outcome.Done
    private var gate = CompletableDeferred<Outcome>()
    var steps: Flow<PairingStep> = flow { }

    /** Answers instead of [answer] what was asked, or the change that was wished. For the gallery. */
    var live: (suspend (Any) -> Outcome)? = null

    fun release(outcome: Outcome) {
        gate.complete(outcome)
        gate = CompletableDeferred()
    }

    private suspend fun ask(what: String, thing: Any = what): Outcome {
        asked += what
        return live?.invoke(thing) ?: answer ?: gate.await()
    }

    override fun nearby(): Flow<List<FoundWatch>> = found

    override fun pair(id: WatchId): Flow<PairingStep> {
        asked += "pair ${id.value}"
        return steps
    }

    override suspend fun forget(): Outcome = ask("forget").also { watch.value = null }

    override fun keepConnected(on: Boolean) {
        asked += "keep $on"
    }

    /** The watch says so meanwhile, as a real one does. */
    override suspend fun sync(): Outcome {
        watch.update { it?.copy(sync = SyncState.Running) }
        return ask("sync").also { watch.update { it?.copy(sync = SyncState.Idle) } }
    }

    override suspend fun locate(on: Boolean): Outcome = ask("locate $on").also { outcome ->
        if (outcome == Outcome.Done) watch.update { it?.copy(locating = on) }
    }

    override suspend fun change(change: SettingsChange): Outcome = ask("change $change", change)

    override fun stopRinging() {
        ringUntil.value = null
    }
}

/** Two months of days that look like somebody's, always the same. */
internal class PlayHistory(
    private val today: ZonedDateTime = Now,
    private val first: LocalDate? = today.toLocalDate().minusDays(50),
) : ActivityHistory {
    fun stepsOf(day: LocalDate): Int = when {
        first == null || day < first || day > today.toLocalDate() -> 0

        day == today.toLocalDate() -> 6240

        else -> {
            val seed = (day.toEpochDay() * 7919 % 1000).toInt()
            val base = if (day.dayOfWeek.value >= 6) 9200 else 6400
            base + (seed - 500) * 7
        }
    }

    override fun days(first: LocalDate, last: LocalDate): Flow<List<DaySteps>> =
        flowOf(
            generateSequence(first) {
                it.plusDays(1)
            }.takeWhile { it <= last }.map { DaySteps(it, stepsOf(it)) }.toList(),
        )

    override fun hours(day: LocalDate): Flow<List<HourSteps>> {
        val shape = listOf(0, 0, 0, 0, 0, 0, 2, 9, 14, 5, 3, 4, 12, 8, 3, 3, 4, 7, 16, 10, 5, 3, 1, 0)
        val until = if (day == today.toLocalDate()) today.hour else 23
        // Before six in the morning nobody has walked in this shape
        val sum = shape.take(until + 1).sum().coerceAtLeast(1)
        return flowOf(stepsOf(day)).map { steps ->
            List(24) {
                HourSteps(
                    it,
                    if (it > until) 0 else steps * shape[it] / sum,
                )
            }
        }
    }

    override fun firstDay(): Flow<LocalDate?> = flowOf(first)
}

internal class PlayAccess(
    var allows: BluetoothAccess.Answer = BluetoothAccess.Answer.ALLOWED,
    var turnsOn: Boolean = true,
    /** The system has a language for each app. */
    languages: Boolean = true,
    var then: () -> Unit = {
    },
) : BluetoothAccess {
    val asked = mutableListOf<String>()

    override suspend fun allow(): BluetoothAccess.Answer {
        asked += "allow"
        then()
        return allows
    }

    override suspend fun turnOn(): Boolean {
        asked += "turn on"
        return turnsOn
    }

    override fun openSettings() {
        asked += "settings"
    }

    override fun openNotifications() {
        asked += "notifications"
    }

    override val openLanguage: (() -> Unit)? = if (languages) ({ asked += "language" }) else null
}

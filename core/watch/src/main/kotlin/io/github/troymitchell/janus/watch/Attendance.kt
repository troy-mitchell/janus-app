// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.watch

import io.github.troymitchell.janus.model.Ability
import io.github.troymitchell.janus.model.Attention
import io.github.troymitchell.janus.model.HistoryStore
import io.github.troymitchell.janus.model.LinkException
import io.github.troymitchell.janus.model.Outcome
import io.github.troymitchell.janus.model.PhoneClock
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.SettingsChange
import io.github.troymitchell.janus.model.SyncState
import io.github.troymitchell.janus.model.WatchEvent
import io.github.troymitchell.janus.model.WatchSession
import io.github.troymitchell.janus.model.WatchSettings
import io.github.troymitchell.janus.model.WatchSnapshot
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.time.toKotlinDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What is done with a watch while it is connected: the first exchange, listening, the time, the
 * history. One object per session. It writes what it hears to [snapshot].
 */
internal class Attendance(
    val session: WatchSession,
    private val snapshot: MutableStateFlow<WatchSnapshot?>,
    private val history: HistoryStore,
    private val clock: PhoneClock,
    private val visible: StateFlow<Boolean>,
    private val onRing: (Duration) -> Unit,
) {
    private lateinit var scope: CoroutineScope

    /** One copy of the history at a time. */
    private val copying = Mutex()

    private val timeWanted = Channel<Unit>(Channel.CONFLATED)
    private val historyWanted = Channel<Unit>(Channel.CONFLATED)

    /** When the watch needs the time again, by the phone's clock. */
    @Volatile
    private var timeDueAt = Instant.EPOCH

    /**
     * Whether the watch takes its time from this phone, by its last word in this session. Null: not
     * heard yet, or this watch has no switch for it.
     */
    @Volatile
    private var automaticTime: Boolean? = null

    /** The watch did not take the time when it was asked last. */
    @Volatile
    private var timeRefused = false

    @Volatile
    private var copiedAt = Instant.EPOCH

    // The answer to a change and an event come to different coroutines. This tells which is newer
    private val settingsLock = Any()
    private var settingsHeard = 0

    /**
     * Stay with the watch until the session ends, which is a [LinkException] in any case. [onReady]
     * is called after the first exchange, when a screen has everything but the history.
     */
    suspend fun attend(onReady: () -> Unit): Nothing = coroutineScope {
        scope = this
        launch {
            session.events.collect(::heard)
            throw LinkException(Problem.NOT_REACHED, "the session is over")
        }
        snapshot.update { it?.copy(sync = SyncState.Running) }
        // Below. The first event about steps is no reason for another copy
        copiedAt = clock.now()
        // What a user looks at comes before what takes long
        tolerant { setTime() }
        tolerant { session.battery() }
        tolerant { session.today() }
        tolerant { session.settings() }
        onReady()
        launch { keepTime() }
        val first = visible.value
        tolerant { session.listen(attention(first)) }
        launch { visible.dropWhile { it == first }.collectLatest(::listen) }
        copyHistory()
        for (wish in historyWanted) copyHistory(quietly = true)
        error("the wishes never end")
    }

    /** All of it again, because the user asked. */
    suspend fun sync(): Outcome {
        // In the session's scope: a screen that closes does not stop it
        val work = scope.async {
            snapshot.update { it?.copy(sync = SyncState.Running) }
            tolerant { setTime() }
            tolerant { session.battery() }
            tolerant { session.today() }
            tolerant { session.settings() }
            copyHistory()
        }
        return try {
            work.await()
        } catch (_: CancellationException) {
            // The caller is gone, or the session is
            currentCoroutineContext().ensureActive()
            Outcome.Failed(Problem.NOT_REACHED)
        }
    }

    /** Throws a [LinkException]. */
    suspend fun change(change: SettingsChange) {
        val before = synchronized(settingsLock) { settingsHeard }
        val settings = session.change(change)
        synchronized(settingsLock) {
            // The same comes as an event, which may already have been followed by a later one
            if (settingsHeard == before) show(settings)
        }
    }

    private fun heard(event: WatchEvent) {
        val now = clock.now()
        // The waiting in keepTime() stands still while the phone sleeps
        var timeMissing = now >= timeDueAt
        when (event) {
            is WatchEvent.BatteryChanged -> snapshot.update { it?.copy(battery = event.battery) }

            is WatchEvent.TodayChanged -> {
                snapshot.update { it?.copy(today = event.today) }
                renewHistory()
            }

            is WatchEvent.SettingsChanged -> {
                synchronized(settingsLock) {
                    settingsHeard++
                    show(event.settings)
                }
                if (wentOn(event.settings.automaticTime)) timeMissing = true
            }

            is WatchEvent.LocateChanged -> snapshot.update { it?.copy(locating = !event.left.isZero) }

            is WatchEvent.RingPhone -> onRing(event.duration)
        }
        snapshot.update { it?.copy(heardAt = now) }
        if (timeMissing) timeWanted.trySend(Unit)
    }

    /**
     * Keep what the watch says of its switch for the time, and tell whether it has just gone on. For
     * [heard] alone, which gets the answer to a change and the event about it one after the other: the
     * second one is no news.
     */
    private fun wentOn(automatic: Boolean?): Boolean {
        val before = automaticTime
        automaticTime = automatic
        // A refusal after Hello says that it was off, before the settings were read
        return automatic == true && (before == false || (before == null && timeRefused))
    }

    private fun show(settings: WatchSettings) = snapshot.update {
        it?.copy(
            settings = settings,
            identity = it.identity.copy(name = settings.name ?: it.identity.name),
        )
    }

    /** Not while the watch says that its user does. */
    private suspend fun setTime() {
        val now = clock.now()
        val zone = clock.zone()
        // Also when it is not sent or refused: a watch that does not want it is not asked at every event
        timeDueAt = timeDue(now, zone)
        if (automaticTime == false) return
        try {
            session.setTime(now, zone)
            timeRefused = false
        } catch (e: LinkException) {
            timeRefused = e.problem == Problem.REFUSED_BY_WATCH
            throw e
        }
    }

    private suspend fun keepTime() = coroutineScope {
        launch { clock.changes.collect { timeWanted.trySend(Unit) } }
        while (true) {
            withTimeoutOrNull(Duration.between(clock.now(), timeDueAt).toKotlinDuration()) { timeWanted.receive() }
            tolerant { setTime() }
        }
    }

    private suspend fun listen(visible: Boolean) {
        tolerant { session.listen(attention(visible)) }
        if (visible) renewHistory()
    }

    private fun attention(visible: Boolean) = if (visible) Attention.WATCHING else Attention.RESTING

    /** Copy what has come since, if the copy is older than it may get while steps are counted. */
    private fun renewHistory() {
        val age = Duration.ofMinutes(if (visible.value) 1 else 15)
        if (Duration.between(copiedAt, clock.now()) >= age) historyWanted.trySend(Unit)
    }

    private suspend fun copyHistory(quietly: Boolean = false): Outcome {
        if (Ability.HISTORY !in session.abilities) {
            snapshot.update { it?.copy(sync = SyncState.Idle, syncedAt = clock.now()) }
            return Outcome.Done
        }
        val outcome = copying.withLock {
            if (!quietly) snapshot.update { it?.copy(sync = SyncState.Running) }
            copiedAt = clock.now()
            val watch = session.identity.id
            try {
                session.history(history.cursor(watch)).collect { page ->
                    history.put(watch, page.buckets, page.cursor)
                    snapshot.update { it?.copy(heardAt = clock.now()) }
                }
                Outcome.Done
            } catch (e: LinkException) {
                Outcome.Failed(e.problem)
            }
        }
        snapshot.update {
            when (outcome) {
                is Outcome.Done -> it?.copy(sync = SyncState.Idle, syncedAt = clock.now())
                is Outcome.Failed -> it?.copy(sync = SyncState.Failed(outcome.problem))
            }
        }
        return outcome
    }
}

/**
 * When a watch that got the time at [now] needs it again: after a day, as its clock drifts, and when
 * [zone] changes to or from summer time. A watch that has no rules for the zone, or older ones, goes
 * on with the offset it was given, and the system does not report that change as one of the zone.
 */
internal fun timeDue(now: Instant, zone: ZoneId): Instant =
    minOf(now + Duration.ofDays(1), zone.rules.nextTransition(now)?.instant ?: Instant.MAX)

/**
 * Do one of several things. That one is refused does not matter to the others, and that the session
 * has ended is found out by who listens to it.
 */
private suspend fun tolerant(action: suspend () -> Unit) {
    try {
        action()
    } catch (_: LinkException) {
        // As above
    }
}

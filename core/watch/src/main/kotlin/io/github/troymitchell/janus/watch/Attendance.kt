// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.watch

import io.github.troymitchell.janus.model.Ability
import io.github.troymitchell.janus.model.Attention
import io.github.troymitchell.janus.model.HistoryStore
import io.github.troymitchell.janus.model.LinkException
import io.github.troymitchell.janus.model.Outcome
import io.github.troymitchell.janus.model.PhoneClock
import io.github.troymitchell.janus.model.PhoneLanguage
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What is done with a watch while it is connected: the first exchange, listening, the time, the
 * language, the history. One object per session. It writes what it hears to [snapshot].
 */
internal class Attendance(
    val session: WatchSession,
    private val snapshot: MutableStateFlow<WatchSnapshot?>,
    private val history: HistoryStore,
    private val clock: PhoneClock,
    private val phoneLanguage: PhoneLanguage,
    private val visible: StateFlow<Boolean>,
    private val onRing: (Duration) -> Unit,
) {
    private lateinit var scope: CoroutineScope

    /** One copy of the history at a time. */
    private val copying = Mutex()

    private val timeWanted = Channel<Unit>(Channel.CONFLATED)
    private val languageWanted = Channel<Unit>(Channel.CONFLATED)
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

    /** One change of the settings at a time, in the order of the wishes: a watch may answer BUSY to a second one. */
    private val changing = Mutex()

    /** Changes that the user has asked for and that are not over. The phone's own lets all of them go first. */
    private val usersChanges = MutableStateFlow(0)

    /** As [automaticTime], for the language. */
    private var automaticLanguage: Boolean? = null

    /** How often that has gone on in this session, its first word included. */
    @Volatile
    private var timesOn = 0

    /** The phone's language that the watch's was last compared with, and [timesOn] then. */
    private var comparedWith: Pair<String, Int>? = null

    /** The watch was asked for [comparedWith]. It is not asked twice, whatever it says or shows then. */
    private var languageAsked = false

    @Volatile
    private var copiedAt = Instant.EPOCH

    // The answer to a request and an event come to different coroutines. This tells which is newer
    private val settingsLock = Any()
    private var settingsHeard = 0

    /** The watch's last word on its settings in this session. */
    @Volatile
    private var settings: WatchSettings? = null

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
        tolerant { learn { session.settings() } }
        onReady()
        launch { keepTime() }
        launch { keepLanguage() }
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
            tolerant { learn { session.settings() } }
            tolerant { setLanguage() }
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

    /**
     * What the user wants changed. Throws a [LinkException]. It is done also if the caller is gone meanwhile: a
     * screen that closes takes nothing back, and the watch would still be at it when the next change comes. The
     * answer, its timeout or the end of the session is the end of it.
     */
    suspend fun change(change: SettingsChange) = withContext(NonCancellable) {
        usersChanges.update { it + 1 }
        try {
            changing.withLock { send(change) }
        } finally {
            usersChanges.update { it - 1 }
        }
    }

    /**
     * Only with [changing], so that who has it next finds the answer in [settings]. If an event came meanwhile the
     * answer is still on its way there. A language of the phone that is too late then is refused by the watch.
     */
    private suspend fun send(change: SettingsChange) = learn { session.change(change) }

    /** Show the settings that [ask] brings, so that they are there when this returns. */
    private suspend fun learn(ask: suspend () -> WatchSettings) {
        val before = synchronized(settingsLock) { settingsHeard }
        val settings = ask()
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
                if (languageWentOn(event.settings.automaticLanguage)) {
                    timesOn++
                    languageWanted.trySend(Unit)
                }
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

    /** As [wentOn], for the language. The first word of a session counts as well: nothing was compared yet. */
    private fun languageWentOn(automatic: Boolean?): Boolean {
        val before = automaticLanguage
        automaticLanguage = automatic
        return automatic == true && before != true
    }

    private fun show(settings: WatchSettings) {
        this.settings = settings
        snapshot.update {
            it?.copy(
                settings = settings,
                identity = it.identity.copy(name = settings.name ?: it.identity.name),
            )
        }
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

    /**
     * Have the watch speak the phone's language, if it goes by the phone and speaks another one. Once for each
     * language of the phone: a watch that refuses, or that somebody else has changed since, is left alone. What
     * the user is changing comes first, as it may be the language.
     */
    private suspend fun setLanguage() {
        while (true) {
            usersChanges.first { it == 0 }
            changing.withLock {
                // The user may have asked for something while this waited for the lock
                if (usersChanges.value == 0) return compareLanguages()
            }
        }
    }

    /** Only with [changing]: the next comparison has to know what the last one did. */
    private suspend fun compareLanguages() {
        val now = phoneLanguage.tag() to timesOn
        val watch = settings?.takeIf { it.automaticLanguage == true } ?: return
        val wanted = languageFor(now.first, watch.languages) ?: return
        if (now != comparedWith) languageAsked = false
        comparedWith = now
        if (wanted == watch.language || languageAsked) return
        languageAsked = true
        // Nothing else beside it: this is what makes it the phone's word and not the user's
        send(SettingsChange(language = wanted))
    }

    private suspend fun keepLanguage() = coroutineScope {
        launch { phoneLanguage.changes.collect { languageWanted.trySend(Unit) } }
        for (wish in languageWanted) tolerant { setLanguage() }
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

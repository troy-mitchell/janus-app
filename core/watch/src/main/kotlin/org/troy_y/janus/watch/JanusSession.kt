// SPDX-License-Identifier: GPL-3.0-only
package org.troy_y.janus.watch

import janus.companion.v1.LocateRequest
import janus.companion.v1.ReadHistoryRequest
import janus.companion.v1.SetTimeRequest
import janus.companion.v1.SubscribeRequest
import janus.companion.v1.Subscription
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.troy_y.janus.model.Ability
import org.troy_y.janus.model.Attention
import org.troy_y.janus.model.Battery
import org.troy_y.janus.model.HistoryCursor
import org.troy_y.janus.model.HistoryPage
import org.troy_y.janus.model.Language
import org.troy_y.janus.model.LinkException
import org.troy_y.janus.model.Problem
import org.troy_y.janus.model.SettingsChange
import org.troy_y.janus.model.Today
import org.troy_y.janus.model.WatchEvent
import org.troy_y.janus.model.WatchId
import org.troy_y.janus.model.WatchIdentity
import org.troy_y.janus.model.WatchSession
import org.troy_y.janus.model.WatchSettings
import org.troy_y.janus.protocol.ActivityService
import org.troy_y.janus.protocol.CloseReason
import org.troy_y.janus.protocol.CoreService
import org.troy_y.janus.protocol.DeviceService
import org.troy_y.janus.protocol.IncomingEvent
import org.troy_y.janus.protocol.Method
import org.troy_y.janus.protocol.NoAnswerException
import org.troy_y.janus.protocol.PhoneSession
import org.troy_y.janus.protocol.SessionEnd
import org.troy_y.janus.protocol.SessionException
import org.troy_y.janus.protocol.SettingsService
import org.troy_y.janus.protocol.TimeService

/** What the watch says, in one line for whoever listens. */
internal class Hearing {
    /** As many as a slow consumer may be behind. After that the watch gets no credit and waits. */
    val told = Channel<WatchEvent>(capacity = 64)

    /** Only the answer to Get has them. They do not change during a session. */
    @Volatile
    var languages = emptyList<Language>()

    /** An event of the protocol. One that makes no sense is dropped: the next one may. */
    suspend fun hear(event: IncomingEvent) {
        val heard = event.read(DeviceService.BATTERY_CHANGED)?.let { WatchEvent.BatteryChanged(it.toModel()) }
            ?: event.read(ActivityService.TODAY_CHANGED)?.toModel()?.let(WatchEvent::TodayChanged)
            ?: event.read(SettingsService.CHANGED)?.let { WatchEvent.SettingsChanged(it.toModel(languages)) }
            ?: event.read(DeviceService.LOCATE_CHANGED)?.let {
                WatchEvent.LocateChanged(Duration.ofSeconds(it.remaining_s.toUInt().toLong()))
            }
            ?: return
        told.send(heard)
    }
}

/** The Janus Companion Protocol in the words of the model. */
internal class JanusSession(
    id: WatchId,
    private val session: PhoneSession,
    private val hearing: Hearing,
    private val scope: CoroutineScope,
) : WatchSession {
    override val identity = WatchIdentity(
        id = id,
        name = session.device.name,
        model = session.device.model,
        firmware = session.device.firmware,
        serial = session.device.serial?.ifEmpty { null },
    )

    override val abilities = buildSet {
        if (session.serves(DeviceService.ID, DeviceService.LOCATES)) add(Ability.LOCATE)
        if (session.serves(SettingsService.ID)) add(Ability.SETTINGS)
        if (session.serves(ActivityService.ID)) add(Ability.HISTORY)
    }

    private val told = hearing.told
    override val events: Flow<WatchEvent> = told.receiveAsFlow()

    init {
        scope.launch {
            val end = session.ended.await()
            val onPurpose = end == SessionEnd.Closed(CloseReason.DONE, byPeer = false)
            told.close(if (onPurpose) null else end.toLinkException())
        }
    }

    override suspend fun setTime(now: Instant, zone: ZoneId): Duration {
        val offset = zone.rules.getOffset(now).totalSeconds / 60
        val request = SetTimeRequest(now.toEpochMilli(), zone.id, offset)
        return Duration.ofMillis(ask(TimeService.SET, request).correction_ms)
    }

    override suspend fun battery(): Battery =
        ask(DeviceService.GET_BATTERY, Unit) { told.send(WatchEvent.BatteryChanged(it.toModel())) }
            .toModel()

    override suspend fun today(): Today =
        ask(ActivityService.GET_TODAY, Unit) { today ->
            today.toModel()?.let { told.send(WatchEvent.TodayChanged(it)) }
        }.toModel() ?: throw LinkException(Problem.FAILED, "the watch's day is no date")

    override suspend fun settings(): WatchSettings =
        ask(SettingsService.GET, Unit) {
            hearing.languages = it.languages.map { known -> Language(known.code, known.name) }
            told.send(WatchEvent.SettingsChanged(it.settings.toModel(hearing.languages)))
        }.settings.toModel(hearing.languages)

    override suspend fun change(change: SettingsChange): WatchSettings =
        ask(SettingsService.SET, change.toSchema()) {
            told.send(WatchEvent.SettingsChanged(it.toModel(hearing.languages)))
        }.toModel(hearing.languages)

    override fun history(cursor: HistoryCursor?): Flow<HistoryPage> = flow {
        var id = cursor?.historyId
        var from = cursor?.next?.epochSecond ?: 0
        var again = 0
        while (true) {
            val page = ask(ActivityService.READ_HISTORY, ReadHistoryRequest(from = from.toInt()))
            val pageId = page.history_id.toUInt().toLong()
            val lost = id != null && id != pageId
            id = pageId
            if (lost && from != 0L) {
                // Another history than the one the position belongs to: all of it from its start
                if (++again > 2) throw LinkException(Problem.FAILED, "the history keeps changing")
                from = 0
                continue
            }
            val next = page.next.toUInt().toLong()
            emit(HistoryPage(page.buckets.map { it.toModel() }, HistoryCursor(pageId, Instant.ofEpochSecond(next))))
            when {
                // The watch's clock was set back. What it has counted since lies before the position,
                // and the store drops what lies after it
                next < from -> if (++again > 2) throw LinkException(Problem.FAILED, "the history keeps changing")

                !page.more -> return@flow

                next == from -> throw LinkException(Problem.FAILED, "the history does not go on")
            }
            from = next
        }
    }

    override suspend fun locate(duration: Duration) {
        val seconds = duration.toSeconds().toInt().coerceIn(0, DeviceService.LOCATE_MAX)
        ask(DeviceService.LOCATE, LocateRequest(seconds))
    }

    override suspend fun listen(attention: Attention) {
        val gaps = when (attention) {
            Attention.WATCHING -> mapOf(
                DeviceService.ID to 1.seconds,
                ActivityService.ID to 1.seconds,
                // Somebody may be holding both and trying
                SettingsService.ID to 0.seconds,
            )

            Attention.RESTING -> mapOf(
                DeviceService.ID to 15.minutes,
                ActivityService.ID to 15.minutes,
                SettingsService.ID to 1.minutes,
            )
        }
        val wanted = gaps.filterKeys { session.serves(it) }
            .map { (service, gap) -> Subscription(service, gap.inWholeMilliseconds.toInt()) }
        ask(CoreService.SUBSCRIBE, SubscribeRequest(wanted))
    }

    override suspend fun forget() {
        ask(CoreService.FORGET, Unit)
        // The watch closes. If it does not, this side does
        withTimeoutOrNull(2.seconds) { session.ended.join() }
        close()
    }

    override suspend fun close() = session.close()

    private suspend fun <Q : Any, A : Any> ask(
        method: Method<Q, A>,
        request: Q,
        onAnswer: suspend (A) -> Unit = {},
    ): A = try {
        session.ask(method, request, onAnswer)
    } catch (e: SessionException) {
        // Nothing gets lost on the way. A watch that does not answer is stuck, and only a new session
        // helps
        if (e is NoAnswerException) scope.launch { session.close(CloseReason.OVERLOAD) }
        throw e.toLinkException()
    }
}

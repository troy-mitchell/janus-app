// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.fakes

import io.github.troymitchell.janus.model.PacketPipe
import io.github.troymitchell.janus.model.WatchId
import io.github.troymitchell.janus.protocol.ActivityService
import io.github.troymitchell.janus.protocol.CloseReason
import io.github.troymitchell.janus.protocol.Connection
import io.github.troymitchell.janus.protocol.CoreService
import io.github.troymitchell.janus.protocol.DeviceService
import io.github.troymitchell.janus.protocol.Event
import io.github.troymitchell.janus.protocol.Method
import io.github.troymitchell.janus.protocol.PhoneService
import io.github.troymitchell.janus.protocol.RefusedException
import io.github.troymitchell.janus.protocol.ServiceTable
import io.github.troymitchell.janus.protocol.SettingsService
import io.github.troymitchell.janus.protocol.Status
import io.github.troymitchell.janus.protocol.TimeService
import io.github.troymitchell.janus.protocol.Transport
import janus.companion.v1.Battery
import janus.companion.v1.Bucket
import janus.companion.v1.ChargeState
import janus.companion.v1.DeviceInfo
import janus.companion.v1.DeviceSettings
import janus.companion.v1.DisplaySettings
import janus.companion.v1.GetSettingsResponse
import janus.companion.v1.GoalSettings
import janus.companion.v1.HelloRequest
import janus.companion.v1.HelloResponse
import janus.companion.v1.Language
import janus.companion.v1.Limits
import janus.companion.v1.LocaleSettings
import janus.companion.v1.Locating
import janus.companion.v1.ReadHistoryRequest
import janus.companion.v1.ReadHistoryResponse
import janus.companion.v1.RingRequest
import janus.companion.v1.ServiceInfo
import janus.companion.v1.SetTimeRequest
import janus.companion.v1.SetTimeResponse
import janus.companion.v1.Settings
import janus.companion.v1.SubscribeRequest
import janus.companion.v1.SubscribeResponse
import janus.companion.v1.Time
import janus.companion.v1.TimeSettings
import janus.companion.v1.Today
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TreeMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * A watch in memory that speaks the real protocol. Its state is changed from outside as a wearer and
 * the world would, and [script] says what goes wrong. Everything it does runs in [scope], and time is
 * [now], so that a test with virtual time controls all of it.
 *
 * Not safe for use from several threads at once: a test has one.
 */
class FakeWatch(
    private val scope: CoroutineScope,
    private val now: () -> Instant,
    val id: WatchId = WatchId("fake"),
) {
    /** What it says it is. */
    var device = DeviceInfo(
        model = "Fake Watch",
        firmware = "0.0.1-fake",
        serial = "F-0001",
        name = "Janus",
    )

    val battery = MutableStateFlow(
        Battery(percent = 80, state = ChargeState.CHARGE_STATE_NOT_CHARGING, external_power = false),
    )

    val settings = MutableStateFlow(
        Settings(
            display = DisplaySettings(
                brightness = 40,
                raise_to_wake = true,
                timeout_s = 10,
            ),
            locale = LocaleSettings(language = DEFAULT_LANGUAGE, hour12 = false, automatic = true),
            device = DeviceSettings(name = "Janus"),
            goals = GoalSettings(steps = 8000),
            time = TimeSettings(automatic = true),
        ),
    )

    var languages = listOf(Language("en", "English"), Language("zh", "简体中文"))

    /** Which services it lists and answers. */
    var services = setOf(DeviceService.ID, TimeService.ID, ActivityService.ID, SettingsService.ID)

    /** What goes wrong. */
    val script = Script()

    /** The watch's clock less the true time, until a phone sets it. */
    var clockError = java.time.Duration.ZERO
        private set
    var zone: ZoneId = ZoneOffset.UTC
        private set

    /** Somebody has set the clock since the start. Before that there is no history to read. */
    var clockSet = false
        private set

    /** It has the key of the phone. A language that came from a phone goes with it. */
    var knowsPhone = false
        set(value) {
            field = value
            if (value) return
            val spoken = DEFAULT_LANGUAGE.takeIf { settings.value.locale?.automatic == true }
            take(Settings(locale = LocaleSettings(language = spoken)))
        }

    /** Changes when the watch loses its history. */
    var historyId = 7
        private set

    private val buckets = TreeMap<Long, Bucket>()
    val today = MutableStateFlow(emptyToday())

    /** For how many seconds it was asked to draw attention, 0 once that is over. */
    val locating = MutableStateFlow(0)
    private var locatingEnds: Job? = null

    private fun locate(seconds: Int) {
        locatingEnds?.cancel()
        locating.value = seconds
        locatingEnds = scope.launch {
            delay(seconds.seconds)
            locating.value = 0
        }
    }

    /** Somebody has found the watch and touches it. */
    fun find() = locate(0)

    /** Every request that was answered, also with a refusal, by the method's name, in order. */
    val asked = mutableListOf<String>()

    private var session: Session? = null
    val connected get() = session != null

    /** How many times a phone has connected. */
    var connections = 0
        private set

    /** Accidents and refusals. All of them hold until they are changed. */
    class Script {
        /** The highest major version it speaks. It speaks no other. */
        var major = 1

        /** It takes packets and says nothing, not even credit. */
        var silent = false

        /** Methods it does not agree to do. */
        val refusals = mutableMapOf<Method<*, *>, Status>()

        /** Methods it never answers. */
        val unanswered = mutableSetOf<Method<*, *>>()

        /** The next connection is lost after this many packets, both ways counted. */
        var loseAfter: Int? = null

        /** How long it is at a change of the settings that a phone asks for, before it has it and answers. */
        var changing = Duration.ZERO

        /** Most buckets in a page. */
        var page = 100

        /** It has the rules of the zones it is told, and not only the offset of the moment. */
        var knowsZones = true

        /** In which order the end of a phone that is forgotten arrives there. */
        var farewell = Farewell.ANSWER_FIRST

        var limits = Limits(max_message = 2048, window = 8, max_requests = 4)

        /** The longest packet, both ways. */
        var packetSize = 244
    }

    enum class Farewell {
        /** The answer, CLOSE, the end of the connection: as it should be. */
        ANSWER_FIRST,

        /** CLOSE, and no answer after it. */
        CLOSE_FIRST,

        /** The connection ends before anything was said. */
        NOTHING,
    }

    fun time(): Instant = now() + clockError

    /** The wearer sets the clock by hand. */
    fun setClock(time: Instant, zone: ZoneId = this.zone) {
        clockError = java.time.Duration.between(now(), time)
        this.zone = zone
        clockSet = true
    }

    /** An empty battery: the watch starts in the year 2000 and waits for somebody to set the clock. */
    fun loseTime() {
        setClock(Instant.parse("2000-01-01T00:00:00Z"), ZoneOffset.UTC)
        clockSet = false
    }

    /** The wearer walks. Goes into today and into the quarter of an hour that is counting. */
    fun walk(steps: Int) {
        put(time(), steps)
        val day = dayNumber()
        val before = today.value.takeIf { it.day == day } ?: emptyToday()
        today.value = before.copy(steps = (before.steps ?: 0) + steps)
    }

    /** Steps of an earlier time, for the history only. */
    fun walked(at: Instant, steps: Int) = put(at, steps)

    private fun put(at: Instant, steps: Int) {
        val start = at.epochSecond / BUCKET * BUCKET
        val before = buckets[start]?.steps ?: 0
        val offset = zone.rules.getOffset(at).totalSeconds / 60
        buckets[start] = Bucket(start.toInt(), before + steps, offset)
    }

    /** What the watch has in its history, the oldest first. */
    val history: List<Bucket> get() = buckets.values.toList()

    fun loseHistory() {
        buckets.clear()
        historyId++
    }

    private fun emptyToday() =
        Today(day = dayNumber(), steps = 0, step_goal = settings.value.goals?.steps)

    private fun dayNumber(): Int {
        val day = time().atZone(zone).toLocalDate()
        return day.year * 10_000 + day.monthValue * 100 + day.dayOfMonth
    }

    /**
     * The watch's user, or its small web page: change settings on the watch itself. A language is the user's
     * choice then, unless [change] says that it is not.
     */
    fun changeSettings(change: Settings) {
        val locale = change.locale
        val chosen = locale?.language != null && locale.automatic == null
        take(if (chosen) change.copy(locale = locale.copy(automatic = false)) else change)
    }

    private fun take(change: Settings) {
        val changed = settings.value.with(change)
        settings.value = if (knowsPhone) changed else changed.with(FOR_THE_NEXT_PHONE)
        today.value = today.value.copy(step_goal = settings.value.goals?.steps)
    }

    /** Have the phone ring. Throws what the phone answers if that is not OK. */
    suspend fun ring(seconds: Int) {
        checkNotNull(session) { "not connected" }.connection.ask(PhoneService.RING, RingRequest(seconds))
    }

    /** The watch's user removes the phone. */
    suspend fun forgetPhone() {
        knowsPhone = false
        session?.connection?.close(CloseReason.FORGOTTEN)
    }

    /** End the session as the watch would for [reason]. */
    suspend fun close(reason: CloseReason) {
        session?.connection?.close(reason)
    }

    /** Out of range, or the battery is empty. */
    fun lose() {
        session?.link?.lose()
    }

    /** A phone has connected and the link is encrypted. Returns the phone's end. */
    fun connect(): PacketPipe {
        check(session == null) { "one phone at a time" }
        connections++
        val link = FakeLink(script.packetSize)
        val new = Session(link)
        session = new
        new.start()
        script.loseAfter?.let {
            script.loseAfter = null
            link.loseAfter(it)
        }
        return link.phone
    }

    private inner class Session(val link: FakeLink) {
        private val job = SupervisorJob(scope.coroutineContext.job)
        private val subscriptions = CoroutineScope(scope.coroutineContext + job)
        private var hello = false
        private var changing = false
        val connection =
            Connection(WatchTransport(link.watch), scope, script.limits, ServiceTable { serve() })

        fun start() {
            scope.launch {
                connection.ended.await()
                job.cancel()
                if (session === this@Session) session = null
            }
            subscriptions.launch {
                delay(HELLO_TIMEOUT)
                if (!hello) connection.close(CloseReason.NO_HELLO)
            }
        }

        private fun <Q : Any, A : Any> ServiceTable.answer(
            method: Method<Q, A>,
            name: String,
            answer: suspend (Q) -> A,
        ) {
            if (method.service != CoreService.ID && method.service !in services) return
            on(method) {
                if (method in script.unanswered) awaitCancellation()
                asked += name
                script.refusals[method]?.let { status -> throw RefusedException(status, "scripted") }
                answer(it)
            }
        }

        private fun ServiceTable.serve() {
            answer(CoreService.HELLO, "Hello", ::hello)
            answer(CoreService.SUBSCRIBE, "Subscribe", ::subscribe)
            answer(CoreService.PING, "Ping") { it }
            answer(CoreService.FORGET, "Forget") {
                when (script.farewell) {
                    // After the answer, which goes out first
                    Farewell.ANSWER_FIRST -> subscriptions.launch { forgetPhone() }

                    Farewell.CLOSE_FIRST -> forgetPhone()

                    Farewell.NOTHING -> {
                        knowsPhone = false
                        link.lose()
                    }
                }
            }
            answer(DeviceService.GET_BATTERY, "GetBattery") { battery.value }
            answer(DeviceService.LOCATE, "Locate") { locate(it.duration_s) }
            answer(TimeService.SET, "SetTime", ::setTime)
            answer(TimeService.GET, "GetTime") {
                val offset = zone.rules.getOffset(time()).totalSeconds / 60
                Time(time().toEpochMilli(), zone.id, offset)
            }
            answer(ActivityService.GET_TODAY, "GetToday") { today.value }
            answer(ActivityService.READ_HISTORY, "ReadHistory", ::readHistory)
            answer(SettingsService.GET, "GetSettings") {
                GetSettingsResponse(settings.value, languages)
            }
            answer(SettingsService.SET, "SetSettings", ::set)
        }

        private fun hello(request: HelloRequest): HelloResponse {
            hello = true
            return HelloResponse(
                major = script.major,
                limits = script.limits,
                device = device,
                services = services.sorted().map { ServiceInfo(it, 1, if (it == DeviceService.ID) 1 else 0) },
            ).also { check(request.major == 1) }
        }

        /** State flows do what the protocol asks for: the current value first, then only the last one. */
        private fun subscribe(request: SubscribeRequest): SubscribeResponse {
            subscriptions.coroutineContext.cancelChildren()
            val accepted = request.subscriptions.filter { it.service in services }
            for (subscription in accepted) {
                val longest = subscription.min_interval_ms.milliseconds
                fun <T : Any> tell(event: Event<T>, state: Flow<T>, gap: Duration = longest) = subscriptions.launch {
                    state.collect {
                        connection.tell(event, it)
                        delay(gap)
                    }
                }
                when (subscription.service) {
                    DeviceService.ID -> {
                        tell(DeviceService.BATTERY_CHANGED, battery)
                        tell(DeviceService.LOCATE_CHANGED, locating.map { Locating(it) }, Duration.ZERO)
                    }

                    ActivityService.ID -> tell(ActivityService.TODAY_CHANGED, today)

                    SettingsService.ID -> tell(SettingsService.CHANGED, settings, Duration.ZERO)
                }
            }
            return SubscribeResponse(accepted)
        }

        private fun setTime(request: SetTimeRequest): SetTimeResponse {
            val byHand = settings.value.time?.automatic == false
            if (byHand) throw RefusedException(Status.DENIED, "its user sets the clock")
            val time = Instant.ofEpochMilli(request.unix_ms)
            val correction = java.time.Duration.between(time(), time)
            val named = try {
                ZoneId.of(request.zone).takeIf { script.knowsZones }
            } catch (_: DateTimeException) {
                null
            }
            clockSet = true
            clockError = java.time.Duration.between(now(), time)
            zone = named ?: ZoneOffset.ofTotalSeconds(request.utc_offset_min * 60)
            // What would lie in the future is gone
            buckets.tailMap(time.epochSecond, false).clear()
            return SetTimeResponse(correction.toMillis(), zone_known = named != null)
        }

        private suspend fun set(request: Settings): Settings {
            if (changing) throw RefusedException(Status.BUSY, "at another change")
            changing = true
            try {
                delay(script.changing)
                return setNow(request)
            } finally {
                changing = false
            }
        }

        private fun setNow(request: Settings): Settings {
            val language = request.locale?.language
            if (language != null && languages.none { it.code == language }) {
                throw RefusedException(Status.INVALID, "language")
            }
            // Alone it is the phone's
            val phones = language != null && request.locale?.automatic == null
            if (phones && settings.value.locale?.automatic == false) {
                throw RefusedException(Status.DENIED, "its user has chosen a language")
            }
            take(request)
            return settings.value
        }

        private fun readHistory(request: ReadHistoryRequest): ReadHistoryResponse {
            if (!clockSet) throw RefusedException(Status.NOT_READY, "no time")
            val counting = time().epochSecond / BUCKET * BUCKET
            val limit = minOf(request.limit.takeIf { it > 0 } ?: script.page, script.page)
            val rest = buckets.tailMap(request.from.toUInt().toLong(), true).values.filter { it.steps > 0 }
            val page = rest.take(limit)
            val more = rest.size > page.size
            val next = if (more) page.last().start + BUCKET else counting
            return ReadHistoryResponse(
                history_id = historyId,
                bucket_s = BUCKET.toInt(),
                buckets = page,
                covered_until = next.toInt(),
                next = next.toInt(),
                more = more,
            )
        }
    }

    /** The watch's end, which can fall silent. */
    private inner class WatchTransport(private val pipe: PacketPipe) : Transport {
        override val packetSize get() = pipe.packetSize
        override val incoming = pipe.incoming.filterNot { script.silent }

        override suspend fun send(packet: ByteArray) {
            if (!script.silent) pipe.send(packet)
        }

        override fun close() = pipe.close()
    }

    private companion object {
        const val BUCKET = 900L
        val HELLO_TIMEOUT = 20.seconds
        const val DEFAULT_LANGUAGE = "en"

        /** It begins with both switches on. */
        val FOR_THE_NEXT_PHONE =
            Settings(locale = LocaleSettings(automatic = true), time = TimeSettings(automatic = true))
    }
}

/** These settings with the values present in [change] in their place. */
private fun Settings.with(change: Settings) = Settings(
    display = display?.copy(
        brightness = change.display?.brightness ?: display?.brightness,
        raise_to_wake = change.display?.raise_to_wake ?: display?.raise_to_wake,
        timeout_s = change.display?.timeout_s ?: display?.timeout_s,
    ),
    locale = locale?.copy(
        language = change.locale?.language ?: locale?.language,
        hour12 = change.locale?.hour12 ?: locale?.hour12,
        // A watch without this setting does not get it from a change
        automatic = locale?.automatic?.let { change.locale?.automatic ?: it },
    ),
    device = device?.copy(name = change.device?.name ?: device?.name),
    goals = goals?.copy(steps = change.goals?.steps ?: goals?.steps),
    time = time?.copy(automatic = change.time?.automatic ?: time?.automatic),
)

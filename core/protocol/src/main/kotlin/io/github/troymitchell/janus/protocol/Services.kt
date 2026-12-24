// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.protocol

import com.squareup.wire.ProtoAdapter
import janus.companion.v1.Battery
import janus.companion.v1.GetSettingsResponse
import janus.companion.v1.HelloRequest
import janus.companion.v1.HelloResponse
import janus.companion.v1.Limits
import janus.companion.v1.LocateRequest
import janus.companion.v1.Locating
import janus.companion.v1.Ping
import janus.companion.v1.ReadHistoryRequest
import janus.companion.v1.ReadHistoryResponse
import janus.companion.v1.RingRequest
import janus.companion.v1.SetTimeRequest
import janus.companion.v1.SetTimeResponse
import janus.companion.v1.Settings
import janus.companion.v1.SubscribeRequest
import janus.companion.v1.SubscribeResponse
import janus.companion.v1.Time
import janus.companion.v1.Today
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/*
 * The services of version 1: spec/protocol.md, "Services". Numbers and schemas, and the limits a
 * receiver holds a request to. What a service means is in core:watch.
 */

const val PROTOCOL_MAJOR = 1
const val PROTOCOL_MINOR = 0

/**
 * A method: whom to ask, with what, for what. [accepts] is the receiver's check of the limits that
 * the schema only has in words.
 */
class Method<Q : Any, A : Any> internal constructor(
    val service: Int,
    val number: Int,
    internal val request: ProtoAdapter<Q>,
    internal val response: ProtoAdapter<A>,
    /** 0 for what a user waits for, 1 for long transfers. */
    internal val channel: Int = 0,
    internal val timeout: Duration = 10.seconds,
    internal val accepts: (Q) -> Boolean = { true },
)

/** An event: something the other side says without being asked again. */
class Event<T : Any> internal constructor(
    val service: Int,
    val number: Int,
    internal val payload: ProtoAdapter<T>,
)

object CoreService {
    const val ID = 0x0000
    val HELLO = Method(ID, 1, HelloRequest.ADAPTER, HelloResponse.ADAPTER) {
        it.services.size <= 16 && it.limits.areValid()
    }
    val SUBSCRIBE = Method(ID, 2, SubscribeRequest.ADAPTER, SubscribeResponse.ADAPTER) {
        it.subscriptions.size <= 16
    }
    val PING = Method(ID, 3, Ping.ADAPTER, Ping.ADAPTER) { it.data_.size <= 64 }
    val FORGET = Method(ID, 4, ProtoAdapter.EMPTY, ProtoAdapter.EMPTY)
}

object DeviceService {
    const val ID = 0x0001

    /** Feature bit: the watch can draw attention. */
    const val LOCATES = 1

    /** The longest [LOCATE] in seconds. */
    const val LOCATE_MAX = 30

    val GET_BATTERY = Method(ID, 1, ProtoAdapter.EMPTY, Battery.ADAPTER)
    val LOCATE = Method(ID, 2, LocateRequest.ADAPTER, ProtoAdapter.EMPTY) {
        it.duration_s in 0..LOCATE_MAX
    }
    val BATTERY_CHANGED = Event(ID, 0x8001, Battery.ADAPTER)

    /** The only word on how a [LOCATE] has ended. It comes at once, whatever time was asked for. */
    val LOCATE_CHANGED = Event(ID, 0x8002, Locating.ADAPTER)
}

object TimeService {
    const val ID = 0x0002
    private const val YEAR_2000 = 946_684_800_000L
    private const val YEAR_2100 = 4_102_444_800_000L

    val SET = Method(ID, 1, SetTimeRequest.ADAPTER, SetTimeResponse.ADAPTER) {
        it.unix_ms in YEAR_2000..<YEAR_2100 && it.utc_offset_min in -840..840 && it.zone.fits(31)
    }
    val GET = Method(ID, 2, ProtoAdapter.EMPTY, Time.ADAPTER)
}

object ActivityService {
    const val ID = 0x0003
    val GET_TODAY = Method(ID, 1, ProtoAdapter.EMPTY, Today.ADAPTER)
    val READ_HISTORY =
        Method(ID, 2, ReadHistoryRequest.ADAPTER, ReadHistoryResponse.ADAPTER, channel = 1)
    val TODAY_CHANGED = Event(ID, 0x8001, Today.ADAPTER)
}

object SettingsService {
    const val ID = 0x0004
    val GET = Method(ID, 1, ProtoAdapter.EMPTY, GetSettingsResponse.ADAPTER)
    val SET = Method(ID, 2, Settings.ADAPTER, Settings.ADAPTER) { settings ->
        val name = settings.device?.name
        settings.display?.brightness.isNullOr { it in 1..100 } &&
            settings.goals?.steps.isNullOr { it in 100..100_000 } &&
            settings.locale?.language.isNullOr { it.fits(7) } &&
            name.isNullOr { it.isNotEmpty() && it.fits(31) && it.none(Char::isISOControl) }
    }
    val CHANGED = Event(ID, 0x8001, Settings.ADAPTER)
}

object PhoneService {
    const val ID = 0x0005

    /** The longest [RING] in seconds. */
    const val RING_MAX = 60

    val RING = Method(ID, 1, RingRequest.ADAPTER, ProtoAdapter.EMPTY) {
        it.duration_s in 0..RING_MAX
    }
}

private fun String.fits(bytes: Int) = encodeToByteArray().size <= bytes

private inline fun <T : Any> T?.isNullOr(check: (T) -> Boolean) = this == null || check(this)

/** What this side answers requests for. */
class ServiceTable(build: ServiceTable.() -> Unit = {}) {
    internal class Served<Q : Any, A : Any>(
        val method: Method<Q, A>,
        val answer: suspend (Q) -> A,
    )

    internal val methods = mutableMapOf<Pair<Int, Int>, Served<*, *>>()

    init {
        build()
    }

    /**
     * Answer a method. [answer] throws a [RefusedException] to say no. It starts in the order of the
     * requests, and up to its first suspension nothing else of the session is read.
     */
    fun <Q : Any, A : Any> on(method: Method<Q, A>, answer: suspend (Q) -> A) {
        methods[method.service to method.number] = Served(method, answer)
    }
}

/** What the specification says of the numbers in Hello. */
@OptIn(ExperimentalContracts::class)
internal fun Limits?.areValid(): Boolean {
    contract { returns(true) implies (this@areValid != null) }
    // Compared as unsigned: the schema has uint32
    return this != null && window in 1..MAX_WINDOW && max_requests != 0 &&
        max_message.toUInt() >= FIRST_MAX_MESSAGE.toUInt()
}

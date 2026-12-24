// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.protocol

import janus.companion.v1.Battery
import janus.companion.v1.HelloRequest
import janus.companion.v1.HelloResponse
import janus.companion.v1.Limits
import janus.companion.v1.LocateRequest
import janus.companion.v1.Ping
import janus.companion.v1.RingRequest
import java.io.IOException
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.ByteString.Companion.toByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionTest {
    private val limits = Limits(max_message = 2048, window = 8, max_requests = 2)

    /** A connection as the watch has it, with Hello served. */
    private fun TestScope.serving(
        end: Transport,
        limits: Limits = this@ConnectionTest.limits,
        build: ServiceTable.() -> Unit = {},
    ) =
        Connection(
            end,
            backgroundScope,
            limits,
            ServiceTable {
                on(CoreService.HELLO) { HelloResponse(major = 1, limits = limits) }
                build()
            },
        )

    private val hello = CoreService.HELLO.request.encode(
        HelloRequest(major = 1, limits = Limits(max_message = 4096, window = 16, max_requests = 4)),
    )

    private fun request(method: Method<*, *>, id: Int, payload: ByteArray = Message.NOTHING) =
        Message(Kind.REQUEST, method.service, method.number, id, payload)

    private suspend fun HandPeer.sayHello() {
        send(request(CoreService.HELLO, 1, hello))
        assertEquals(Status.OK, messages.receive().status)
        sender.maxMessage = limits.max_message
        sender.window = limits.window
        receiver.maxMessage = 4096
        receiver.window = 16
    }

    @Test
    fun `nothing but Hello is answered before Hello, and it only once`() = runTest {
        val link = TestLink()
        serving(link.watch) { on(DeviceService.GET_BATTERY) { Battery(percent = 5) } }
        val phone = HandPeer(link.phone, backgroundScope)
        phone.send(request(DeviceService.GET_BATTERY, 7))
        assertEquals(Status.NOT_READY, phone.messages.receive().status)
        phone.sayHello()
        phone.send(request(DeviceService.GET_BATTERY, 8))
        val answer = phone.messages.receive()
        assertEquals(8, answer.id)
        assertEquals(5, Battery.ADAPTER.decode(answer.payload).percent)
        phone.send(request(CoreService.HELLO, 9, hello))
        assertEquals(Status.INVALID, phone.messages.receive().status)
    }

    @Test
    fun `Hello with impossible limits is invalid`() = runTest {
        val link = TestLink()
        serving(link.watch)
        val phone = HandPeer(link.phone, backgroundScope)
        listOf(
            null,
            Limits(max_message = 1023, window = 4, max_requests = 1),
            Limits(max_message = 1024, window = 0, max_requests = 1),
            Limits(max_message = 1024, window = 128, max_requests = 1),
            Limits(max_message = 1024, window = 4, max_requests = 0),
        ).forEach {
            val bytes = HelloRequest.ADAPTER.encode(HelloRequest(major = 1, limits = it))
            phone.send(request(CoreService.HELLO, 1, bytes))
            assertEquals("$it", Status.INVALID, phone.messages.receive().status)
        }
    }

    @Test
    fun `messages are limited to 1024 bytes before Hello and to what was announced after`() = runTest {
        val link = TestLink()
        serving(link.watch) { on(CoreService.PING) { it } }
        val phone = HandPeer(link.phone, backgroundScope)
        phone.sayHello()
        // A ping above its own limit, but within the message's: it is read and refused
        phone.send(request(CoreService.PING, 2, ByteArray(2040)))
        assertEquals(Status.INVALID, phone.messages.receive().status)
        phone.sender.maxMessage = 5000
        phone.send(request(CoreService.PING, 3, ByteArray(2041)))
        assertEquals(CloseReason.TOO_LONG, phone.closed.receive())
        assertTrue(link.watch.closed)

        val other = TestLink()
        serving(other.watch)
        val early = HandPeer(other.phone, backgroundScope)
        early.sender.maxMessage = 5000
        early.send(request(CoreService.PING, 3, ByteArray(1017)))
        assertEquals(CloseReason.TOO_LONG, early.closed.receive())
    }

    @Test
    fun `an unknown service, method, kind and event do no harm`() = runTest {
        val link = TestLink()
        serving(link.watch) { on(CoreService.PING) { it } }
        val phone = HandPeer(link.phone, backgroundScope)
        phone.sayHello()
        phone.send(Message(Kind.REQUEST, 0x6666, 1, 2))
        assertEquals(Status.UNKNOWN, phone.messages.receive().status)
        phone.send(Message(Kind.REQUEST, 0, 99, 3))
        assertEquals(Status.UNKNOWN, phone.messages.receive().status)
        phone.send(Message(Kind.EVENT, 0x6666, 0x8001, 0))
        phone.sendRaw(byteArrayOf(3, 0, 0, 0, 3, 0, 4, 0))
        phone.sendRaw(byteArrayOf(-1, 0, 0, 0, 3, 0, 4, 0))
        phone.send(request(CoreService.PING, 5))
        assertEquals(5, phone.messages.receive().id)
    }

    @Test
    fun `a message shorter than its header closes the session`() = runTest {
        val link = TestLink()
        val watch = serving(link.watch)
        val phone = HandPeer(link.phone, backgroundScope)
        phone.sendRaw(ByteArray(7))
        assertEquals(CloseReason.PROTOCOL, phone.closed.receive())
        assertEquals(SessionEnd.Closed(CloseReason.PROTOCOL, byPeer = false), watch.ended.await())
    }

    @Test
    fun `more requests than announced are busy, and those before are answered`() = runTest {
        val link = TestLink()
        val go = CompletableDeferred<Unit>()
        serving(link.watch) {
            on(DeviceService.GET_BATTERY) {
                go.await()
                Battery(percent = 1)
            }
        }
        val phone = HandPeer(link.phone, backgroundScope)
        phone.sayHello()
        for (id in 2..4) phone.send(request(DeviceService.GET_BATTERY, id))
        phone.messages.receive().let { assertEquals(4 to Status.BUSY, it.id to it.status) }
        go.complete(Unit)
        assertEquals(setOf(2, 3), setOf(phone.messages.receive().id, phone.messages.receive().id))
        phone.send(request(DeviceService.GET_BATTERY, 5))
        assertEquals(Status.OK, phone.messages.receive().status)
    }

    @Test
    fun `a request numbered 0 or like one that waits is invalid, and that one is still answered`() = runTest {
        val link = TestLink()
        val go = CompletableDeferred<Unit>()
        serving(link.watch) {
            on(DeviceService.GET_BATTERY) {
                go.await()
                Battery(percent = 1)
            }
            on(CoreService.PING) { it }
        }
        val phone = HandPeer(link.phone, backgroundScope)
        phone.sayHello()
        phone.send(request(CoreService.PING, 0))
        phone.messages.receive().let { assertEquals(0 to Status.INVALID, it.id to it.status) }
        phone.send(request(DeviceService.GET_BATTERY, 7))
        phone.send(request(CoreService.PING, 7))
        phone.messages.receive().let {
            assertEquals(CoreService.PING.number to Status.INVALID, it.method to it.status)
        }
        go.complete(Unit)
        phone.messages.receive().let {
            assertEquals(DeviceService.GET_BATTERY.number to Status.OK, it.method to it.status)
        }
        // Answered, and the number is free again
        phone.send(request(CoreService.PING, 7))
        assertEquals(Status.OK, phone.messages.receive().status)
    }

    @Test
    fun `requests take effect in the order in which they came`() = runTest {
        val link = TestLink()
        val order = mutableListOf<Int>()
        serving(link.watch) { on(DeviceService.LOCATE) { order += it.duration_s } }
        val phone = HandPeer(link.phone, backgroundScope)
        phone.sayHello()
        for (i in 1..30) phone.send(request(DeviceService.LOCATE, i, LocateRequest.ADAPTER.encode(LocateRequest(i))))
        runCurrent()
        assertEquals((1..30).toList(), order)
    }

    @Test
    fun `a refusal has its status and a text for the log`() = runTest {
        val link = TestLink()
        serving(link.watch) {
            on(DeviceService.LOCATE) { throw RefusedException(Status.DENIED, "x".repeat(100)) }
        }
        val phone = phone(link)
        val refused = failure { phone.ask(DeviceService.LOCATE, LocateRequest(5)) } as RefusedException
        assertEquals(Status.DENIED, refused.status)
        assertEquals("x".repeat(63), refused.detail)
        assertEquals(
            Status.INVALID,
            (failure { phone.ask(DeviceService.LOCATE, LocateRequest(31)) } as RefusedException).status,
        )
    }

    /** The phone's connection by hand, after Hello, without the checks of [PhoneSession]. */
    private suspend fun TestScope.phone(link: TestLink, onEvent: suspend (IncomingEvent) -> Unit = {}): Connection {
        val mine = Limits(max_message = 1024, window = 4, max_requests = 1)
        val connection = Connection(
            link.phone,
            backgroundScope,
            mine,
            ServiceTable { on(PhoneService.RING) { } },
            onEvent,
        )
        connection.ask(CoreService.HELLO, HelloRequest(major = 1, limits = mine)) { connection.agree(it.limits) }
        return connection
    }

    @Test
    fun `an answer above the asking side's limit becomes TOO_LONG`() = runTest {
        val link = TestLink()
        serving(link.watch) { on(CoreService.PING) { Ping(ByteArray(1100).toByteString()) } }
        val refused = failure { phone(link).ask(CoreService.PING, Ping()) } as RefusedException
        assertEquals(Status.TOO_LONG, refused.status)
    }

    @Test
    fun `no answer within ten seconds, and one that comes later is ignored`() = runTest {
        val link = TestLink()
        serving(link.watch) {
            on(CoreService.PING) {
                delay(11.seconds)
                it
            }
            on(DeviceService.GET_BATTERY) { Battery(percent = 9) }
        }
        val phone = phone(link)
        val start = currentTime
        assertTrue(failure { phone.ask(CoreService.PING, Ping()) } is NoAnswerException)
        assertEquals(10_000, currentTime - start)
        delay(5.seconds)
        assertEquals(9, phone.ask(DeviceService.GET_BATTERY, Unit).percent)
    }

    @Test
    fun `answers in another order find their requests, and strangers are ignored`() = runTest {
        val link = TestLink()
        val watch = HandPeer(link.watch, backgroundScope)
        val opening = async { phone(link) }
        watch.answerHello()
        val phone = opening.await()
        val battery = async { phone.ask(DeviceService.GET_BATTERY, Unit) }
        val ping = async { phone.ask(CoreService.PING, Ping(byteArrayOf(1).toByteString())) }
        val first = watch.messages.receive()
        val second = watch.messages.receive()
        // Nobody asked this, and this one's number belongs to another method
        watch.send(Message(Kind.RESPONSE, 1, 1, 999, Battery.ADAPTER.encode(Battery(1))))
        watch.send(Message(Kind.RESPONSE, 4, 1, first.id))
        watch.send(second.answer(second.payload))
        watch.send(first.answer(Battery.ADAPTER.encode(Battery(percent = 44))))
        assertEquals(1, ping.await().data_.size)
        assertEquals(44, battery.await().percent)
    }

    @Test
    fun `an unknown status is a failure and a payload that does not decode is a bad answer`() = runTest {
        val link = TestLink()
        val watch = HandPeer(link.watch, backgroundScope)
        val opening = async { phone(link) }
        watch.answerHello()
        val phone = opening.await()
        val first = async { failure { phone.ask(DeviceService.GET_BATTERY, Unit) } }
        val bytes = watch.messages.receive().answer().encode().also { it[1] = 77 }
        watch.sendRaw(bytes)
        assertEquals(Status.FAILED, (first.await() as RefusedException).status)
        val second = async { failure { phone.ask(DeviceService.GET_BATTERY, Unit) } }
        watch.send(watch.messages.receive().answer(byteArrayOf(8)))
        assertTrue(second.await() is BadAnswerException)
    }

    @Test
    fun `request numbers wrap past 0 and past those that still wait`() = runTest {
        val link = TestLink()
        val watch = HandPeer(link.watch, backgroundScope)
        val opening = async { phone(link) }
        watch.answerHello()
        val phone = opening.await()
        val waiting = launch { failure { phone.ask(DeviceService.GET_BATTERY, Unit) } }
        val taken = watch.messages.receive().id
        assertEquals(2, taken)
        // All others once around. The one that waits is not given again
        val seen = mutableSetOf<Int>()
        val answering = launch {
            repeat(0xffff) {
                val message = watch.messages.receive()
                assertTrue(message.id != 0 && message.id != taken)
                seen += message.id
                watch.send(message.answer(Ping.ADAPTER.encode(Ping())))
            }
        }
        repeat(0xffff) { phone.ask(CoreService.PING, Ping()) }
        answering.join()
        assertEquals(0xfffe, seen.size)
        waiting.cancel()
    }

    @Test
    fun `events arrive in order with the answers, and one that is not understood is skipped`() = runTest {
        val link = TestLink()
        val heard = mutableListOf<String>()
        lateinit var watch: Connection
        watch = serving(link.watch) {
            on(DeviceService.GET_BATTERY) {
                for (i in 1..3) watch.tell(DeviceService.BATTERY_CHANGED, Battery(percent = i))
                Battery(percent = 4)
            }
        }
        val phone = phone(link) { event ->
            assertNull(event.read(ActivityService.TODAY_CHANGED))
            event.read(DeviceService.BATTERY_CHANGED)?.let { heard += "event ${it.percent}" }
        }
        phone.ask(DeviceService.GET_BATTERY, Unit) { heard += "answer ${it.percent}" }
        watch.tell(DeviceService.BATTERY_CHANGED, Battery(percent = 5))
        runCurrent()
        assertEquals(listOf("event 1", "event 2", "event 3", "answer 4", "event 5"), heard)
    }

    @Test
    fun `a slow consumer of events stops the sender at its window`() = runTest {
        val link = TestLink()
        val watch = HandPeer(link.watch, backgroundScope)
        val go = CompletableDeferred<Unit>()
        val opening = async { phone(link) { go.await() } }
        watch.answerHello()
        opening.await()
        val before = watch.credits
        val event = Message(Kind.EVENT, 1, 0x8001, 0, Battery.ADAPTER.encode(Battery(percent = 1)))
        repeat(20) { watch.sender.queue(0, event.encode()) }
        val flying = generateSequence { watch.sender.next(64) }.toList()
        assertTrue(flying.size <= 4)
        flying.forEach { watch.sendPacket(it) }
        runCurrent()
        assertEquals(before, watch.credits)
        go.complete(Unit)
        runCurrent()
        assertTrue(watch.credits > before)
    }

    @Test
    fun `a window smaller than the first one gets its credit at once`() = runTest {
        // Whatever Hello took of the first window counts in the new one as well
        for (window in 1..4) {
            for (size in listOf(20, 24, 30, 64)) {
                val link = TestLink(size)
                serving(link.watch, limits.copy(window = window)) { on(CoreService.PING) { it } }
                val phone = HandPeer(link.phone, backgroundScope)
                phone.send(request(CoreService.HELLO, 1, hello))
                assertEquals(Status.OK, phone.messages.receive().status)
                phone.sender.window = window
                phone.receiver.maxMessage = 4096
                phone.receiver.window = 16
                // As a phone does: its last CREDIT may still have named the first window
                phone.sendPacket(checkNotNull(phone.receiver.credit(now = true)))
                for (id in 2..9) {
                    phone.send(request(CoreService.PING, id))
                    runCurrent()
                    assertEquals("window $window, packets of $size", id, phone.messages.tryReceive().getOrNull()?.id)
                }
            }
        }
    }

    @Test
    fun `a request after credit is used up waits for credit`() = runTest {
        val link = TestLink(20)
        val watch = HandPeer(link.watch, backgroundScope)
        watch.crediting = false
        val phone = Connection(link.phone, backgroundScope, limits)
        launch { failure { phone.ask(CoreService.PING, Ping(ByteArray(56).toByteString())) } }
        runCurrent()
        // With its length it fills 4 packets of 20, and the window is 4
        assertEquals(66, watch.messages.receive().encode().size)
        launch { failure { phone.ask(CoreService.PING, Ping()) } }
        runCurrent()
        assertTrue(watch.messages.isEmpty)
        watch.sendPacket(byteArrayOf(0x40, 3, 4))
        assertEquals(2, watch.messages.receive().id)
        phone.close()
    }

    @Test
    fun `closing says why, sends what was said before, and fails who waits`() = runTest {
        val link = TestLink()
        val watch = HandPeer(link.watch, backgroundScope)
        val phone = Connection(link.phone, backgroundScope, limits)
        val asking = async { failure { phone.ask(CoreService.PING, Ping()) } }
        runCurrent()
        phone.close(CloseReason.RESTART)
        assertEquals(CoreService.PING.number, watch.messages.receive().method)
        assertEquals(CloseReason.RESTART, watch.closed.receive())
        val end = SessionEnd.Closed(CloseReason.RESTART, byPeer = false)
        assertEquals(end, (asking.await() as SessionEndedException).end)
        assertEquals(end, phone.ended.await())
        assertTrue(link.phone.closed)
        assertEquals(end, (failure { phone.ask(CoreService.PING, Ping()) } as SessionEndedException).end)
        phone.tell(DeviceService.BATTERY_CHANGED, Battery())
        phone.close()
    }

    @Test
    fun `a radio that is stuck does not keep a session that closes`() = runTest {
        val link = TestLink()
        val phone = Connection(link.phone, backgroundScope, limits)
        link.phone.stuck = true
        phone.close()
        assertEquals(2_000, currentTime)
        assertTrue(link.phone.closed)
    }

    @Test
    fun `the other side's CLOSE ends the session without an answer`() = runTest {
        val link = TestLink()
        val watch = HandPeer(link.watch, backgroundScope)
        val phone = Connection(link.phone, backgroundScope, limits)
        watch.sendPacket(closePacket(CloseReason.FORGOTTEN))
        assertEquals(SessionEnd.Closed(CloseReason.FORGOTTEN, byPeer = true), phone.ended.await())
        assertNull(watch.closed.receiveCatching().getOrNull())
    }

    @Test
    fun `a lost connection ends the session with its cause`() = runTest {
        val link = TestLink()
        val phone = Connection(link.phone, backgroundScope, limits)
        val asking = async { failure { phone.ask(CoreService.PING, Ping()) } }
        runCurrent()
        val cause = IOException("out of range")
        link.lose(cause)
        val end = phone.ended.await() as SessionEnd.Lost
        assertEquals("out of range", end.cause?.message)
        assertTrue(asking.await() is SessionEndedException)
    }

    @Test
    fun `a session ends with its owner`() = runTest {
        val link = TestLink()
        val owner = CoroutineScope(coroutineContext + Job())
        val phone = Connection(link.phone, owner, limits)
        runCurrent()
        assertFalse(link.phone.closed)
        owner.cancel()
        assertTrue(phone.ended.await() is SessionEnd.Lost)
        assertTrue(link.phone.closed)
    }

    @Test
    fun `random bytes from the other side end a session and never break it`() = runTest {
        val random = Random(4)
        repeat(3000) {
            val link = TestLink(512)
            val phone = Connection(link.phone, backgroundScope, limits, ServiceTable { on(PhoneService.RING) { } }) {
                it.read(ActivityService.TODAY_CHANGED)
            }
            backgroundScope.launch {
                failure {
                    phone.ask(CoreService.HELLO, HelloRequest(major = 1, limits = limits)) { phone.agree(it.limits) }
                }
            }
            // Mostly well formed at the lower layer, so that the upper ones see something
            val sender = PacketSender()
            backgroundScope.launch {
                whileOpen {
                    while (true) {
                        if (random.nextInt(8) == 0) {
                            link.watch.send(random.nextBytes(random.nextInt(30)))
                        } else {
                            val head = byteArrayOf(random.nextInt(4).toByte(), random.nextInt(9).toByte()) +
                                byteArrayOf(random.nextInt(6).toByte(), 0, random.nextInt(4).toByte(), 0) +
                                byteArrayOf(random.nextInt(3).toByte(), 0)
                            sender.window = Int.MAX_VALUE
                            sender.queue(random.nextInt(2), head + random.nextBytes(random.nextInt(40)))
                            link.watch.send(checkNotNull(sender.next(512)))
                        }
                        delay(1)
                    }
                }
            }
            val end = phone.ended.await() as SessionEnd.Closed
            val expected = setOf(CloseReason.PROTOCOL, CloseReason.SEQUENCE, CloseReason.TOO_LONG)
            assertTrue("$end", end.byPeer || end.reason in expected)
        }
    }

    @Test
    fun `both sides talk at once over the smallest packets`() = runTest {
        val link = TestLink(20)
        val watch = serving(link.watch) { on(CoreService.PING) { it } }
        val phone = phone(link)
        val random = Random(5)
        val pings = List(200) { Ping(random.nextBytes(random.nextInt(65)).toByteString()) }
        val rings = async { List(100) { watch.ask(PhoneService.RING, RingRequest(it % 60)) } }
        assertEquals(pings, pings.map { async { phone.ask(CoreService.PING, it) }.also { delay(1) } }.awaitAll())
        rings.await()
    }
}

internal suspend fun failure(block: suspend () -> Unit): Throwable =
    try {
        block()
        AssertionError("nothing thrown")
    } catch (e: SessionException) {
        e
    }

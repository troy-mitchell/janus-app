// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.protocol

import janus.companion.v1.DeviceInfo
import janus.companion.v1.HelloResponse
import janus.companion.v1.Limits
import janus.companion.v1.LocateRequest
import janus.companion.v1.Ping
import janus.companion.v1.Platform
import janus.companion.v1.ServiceInfo
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.ByteString.Companion.toByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PhoneSessionTest {
    private suspend fun open(link: TestLink, scope: CoroutineScope) = PhoneSession.open(
        link.phone,
        scope,
        PHONE.copy(platform = Platform.PLATFORM_ANDROID),
        listOf(ServiceInfo(PhoneService.ID, 1)),
        ServiceTable(),
    ) { }

    private suspend fun TestScope.opened(
        limits: Limits = HandPeer.LIMITS,
        services: List<Int> = listOf(1, 2, 3, 4),
    ): Pair<PhoneSession, HandPeer> {
        val link = TestLink()
        val watch = HandPeer(link.watch, backgroundScope)
        val session = async { open(link, backgroundScope) }
        val hello = watch.answerHello(limits = limits, services = services)
        assertEquals(1, hello.major)
        assertEquals(PhoneService.ID, hello.services.single().id)
        return session.await() to watch
    }

    @Test
    fun `a service that is not listed is not asked`() = runTest {
        val (session, watch) = opened(services = listOf(DeviceService.ID))
        assertTrue(session.serves(CoreService.ID))
        assertTrue(session.serves(DeviceService.ID, DeviceService.LOCATES))
        assertFalse(session.serves(DeviceService.ID, 2))
        assertFalse(session.serves(ActivityService.ID))
        val refused = failure { session.ask(ActivityService.GET_TODAY, Unit) } as RefusedException
        assertEquals(Status.UNKNOWN, refused.status)
        runCurrent()
        assertTrue(watch.messages.isEmpty)
    }

    @Test
    fun `nothing is asked before the whole answer to Hello is there`() = runTest {
        val link = TestLink(size = 20)
        val watch = HandPeer(link.watch, backgroundScope)
        backgroundScope.launch { open(link, backgroundScope).ask(CoreService.PING, Ping()) }
        val hello = watch.messages.receive()
        assertEquals(CoreService.HELLO.number, hello.method)
        val answer = HelloResponse(major = 1, limits = HandPeer.LIMITS, services = List(4) { ServiceInfo(it + 1, 1) })
        watch.sender.queue(0, hello.answer(HelloResponse.ADAPTER.encode(answer)).encode())
        val packets = generateSequence { watch.sender.next(20) }.toList()
        assertTrue("${packets.size}", packets.size in 2..4)
        for (packet in packets) {
            delay(1.seconds)
            assertTrue(watch.messages.isEmpty)
            watch.sendPacket(packet)
        }
        assertEquals(CoreService.PING.number, watch.messages.receive().method)
    }

    @Test
    fun `no more requests wait than the watch allows`() = runTest {
        val (session, watch) = opened()
        repeat(3) { backgroundScope.launch { session.ask(CoreService.PING, Ping()) } }
        val first = watch.messages.receive()
        watch.messages.receive()
        runCurrent()
        assertTrue(watch.messages.isEmpty)
        watch.send(first.answer())
        assertEquals(CoreService.PING.number, watch.messages.receive().method)
    }

    @Test
    fun `another major version closes with VERSION and tells which`() = runTest {
        for (major in listOf(0, 2)) {
            val link = TestLink()
            val watch = HandPeer(link.watch, backgroundScope)
            val opening = async { failure { open(link, backgroundScope) } }
            watch.answerHello(major = major)
            assertEquals(major, (opening.await() as VersionException).theirs)
            assertEquals(CloseReason.VERSION, watch.closed.receive())
            assertTrue(link.phone.closed)
        }
    }

    @Test
    fun `a watch that closes for the version did not say its own`() = runTest {
        val link = TestLink()
        val opening = async { failure { open(link, backgroundScope) } }
        runCurrent()
        link.watch.send(closePacket(CloseReason.VERSION))
        assertNull((opening.await() as VersionException).theirs)
    }

    @Test
    fun `impossible limits close the session`() = runTest {
        for (limits in listOf(null, Limits(1000, 8, 1), Limits(1024, 0, 1), Limits(1024, 128, 1), Limits(1024, 8, 0))) {
            val link = TestLink()
            val watch = HandPeer(link.watch, backgroundScope)
            val opening = async { failure { open(link, backgroundScope) } }
            val request = watch.messages.receive()
            val response = HelloResponse(major = 1, limits = limits)
            watch.send(request.answer(HelloResponse.ADAPTER.encode(response)))
            assertTrue(opening.await() is SessionEndedException)
            assertEquals(CloseReason.PROTOCOL, watch.closed.receive())
        }
    }

    @Test
    fun `a credit that crosses the answer to Hello does not hold the watch to the first window`() = runTest {
        val link = TestLink(20)
        val watch = HandPeer(link.watch, backgroundScope)
        val opening = async { open(link, backgroundScope) }
        // The whole answer is on its way before any credit for its first packets comes back
        val hello = watch.messages.receive()
        val answer = HelloResponse(
            major = 1,
            limits = HandPeer.LIMITS,
            // Long enough for a credit before its last packet
            device = DeviceInfo(model = "A watch with a name", firmware = "0.0.1-1a2b3c4", name = "Mine"),
        )
        watch.sender.window = 127
        watch.send(hello.answer(HelloResponse.ADAPTER.encode(answer)))
        watch.receiver.window = HandPeer.LIMITS.window
        val session = opening.await()
        // Far more packets than 4, far fewer than half of the phone's window
        val asking = async { session.ask(CoreService.PING, Ping()) }
        val ping = watch.messages.receive()
        watch.send(ping.answer(Ping.ADAPTER.encode(Ping(ByteArray(200).toByteString()))))
        assertEquals(200, asking.await().data_.size)
    }

    @Test
    fun `a watch without a word fails and lets the connection go`() = runTest {
        val link = TestLink()
        HandPeer(link.watch, backgroundScope)
        assertTrue(failure { open(link, backgroundScope) } is NoAnswerException)
        assertTrue(link.phone.closed)
    }

    @Test
    fun `giving up while Hello waits closes the connection`() = runTest {
        val link = TestLink()
        val watch = HandPeer(link.watch, backgroundScope)
        val opening = launch { open(link, backgroundScope) }
        runCurrent()
        opening.cancel()
        opening.join()
        assertEquals(CloseReason.DONE, watch.closed.receive())
        assertTrue(link.phone.closed)
    }

    @Test
    fun `a limit above 2 to the 31 means any length`() = runTest {
        val (session, watch) = opened(limits = Limits(-1, 8, -1))
        backgroundScope.launch { session.ask(DeviceService.LOCATE, LocateRequest(1)) }
        assertEquals(DeviceService.LOCATE.number, watch.messages.receive().method)
    }
}

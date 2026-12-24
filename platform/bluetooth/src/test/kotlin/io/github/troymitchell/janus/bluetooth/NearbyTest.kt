// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyTest {
    private val nearby = Nearby()

    private fun see(address: String, signal: Int, at: Long, name: String? = address) =
        nearby.see(Sighting(address, name, signal, paired = false), at)

    @Test
    fun `the nearest comes first, and a single strong or weak word changes nothing`() {
        see("a", -50, 0)
        see("b", -56, 0)
        assertEquals(listOf("a", "b"), nearby.list(0).map { it.id.value })
        see("b", -40, 100)
        assertEquals(listOf("a", "b"), nearby.list(100).map { it.id.value })
        // It is really nearer now
        repeat(10) { see("b", -40, 200L + it) }
        assertEquals(listOf("b", "a"), nearby.list(300).map { it.id.value })
        assertTrue(nearby.list(300).first().signal in -43..-40)
    }

    @Test
    fun `a watch that is not heard any more goes, and comes back with a fresh signal`() {
        see("a", -50, 0)
        assertEquals(1, nearby.list(Nearby.GONE_MS).size)
        assertEquals(0, nearby.list(Nearby.GONE_MS + 1).size)
        see("a", -90, 20_000)
        assertEquals(-90, nearby.list(20_000).single().signal)
    }

    @Test
    fun `a name stays when an advertisement comes without`() {
        see("a", -50, 0, name = null)
        assertEquals("", nearby.list(0).single().name)
        see("a", -50, 1, name = "Janus")
        see("a", -50, 2, name = null)
        assertEquals("Janus", nearby.list(2).single().name)
    }

    @Test
    fun `info is read as far as it is known`() {
        assertEquals(WatchInfo(1, 0, knowsAPhone = false), WatchInfo.parse(byteArrayOf(1, 0, 0, 0)))
        assertEquals(WatchInfo(255, 2, knowsAPhone = true), WatchInfo.parse(byteArrayOf(-1, 2, -1, 0, 9, 9)))
        assertFalse(WatchInfo.parse(byteArrayOf(1, 0, 2, 0))!!.knowsAPhone)
        assertNull(WatchInfo.parse(byteArrayOf(1, 0, 0)))
    }
}

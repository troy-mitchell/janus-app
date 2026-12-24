// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.protocol

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextTest {
    @Test
    fun `a text is cut between characters`() {
        assertEquals("abc", "abc".cutTo(3))
        assertEquals("ab", "abc".cutTo(2))
        assertEquals("手", "手表".cutTo(5))
        assertEquals("手表", "手表".cutTo(6))
        assertEquals("a", "a⌚\uFE0F".cutTo(3))
        assertEquals("", "\uD83D\uDE00".cutTo(3))
        assertEquals("\uD83D\uDE00", "\uD83D\uDE00x".cutTo(4))
        assertEquals("", "".cutTo(0))
    }

    @Test
    fun `what is left never exceeds the limit`() {
        val random = Random(6)
        repeat(20_000) {
            val text = String(CharArray(random.nextInt(20)) { random.nextInt(0x10000).toChar() })
            val limit = random.nextInt(40)
            val cut = text.cutTo(limit)
            assertTrue(text.startsWith(cut))
            assertTrue(cut.encodeToByteArray().size <= limit)
        }
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LicencesTest {
    private val assets = ApplicationProvider.getApplicationContext<Context>().assets
    private val licences = Licences(assets)

    private fun words(text: String) = text.split(Regex("""\s+""")).filter { word -> word.any { it != '-' } }

    @Test
    fun `no word of a licence is lost`() {
        val files = assets.list("licences").orEmpty().filter { it.endsWith(".txt") }
        assertEquals(licences.works.flatMap(Work::texts).map { "$it.txt" }.toSet(), files.toSet())
        for (file in files) {
            val original = assets.open("licences/$file").use { it.readBytes().decodeToString() }
            val shown = licences.text(file.removeSuffix(".txt"))
            assertEquals(file, words(original), words(shown.joinToString("\n")))
            assertTrue(file, shown.none(String::isBlank))
        }
    }

    @Test
    fun `lines join to paragraphs, and what stands on a line of its own stays there`() {
        val text = """
            |-----------------
            |PREAMBLE
            |The goals of the license are to stimulate worldwide development
            |of projects.
            |
            |
            |  a) A second one, which is indented and also goes on after the
            |  edge of the page.
            |
            |one line to give the name of the program and an idea of what it does
            |Copyright (C) somebody
            |
            |    * This condition goes on to the edge of the page as well, and
            |the next is on a line of its own, whatever its length may be
            |    * for all that.
        """.trimMargin()
        assertEquals(
            listOf(
                "PREAMBLE\nThe goals of the license are to stimulate worldwide development of projects.",
                "a) A second one, which is indented and also goes on after the edge of the page.",
                "one line to give the name of the program and an idea of what it does\nCopyright (C) somebody",
                "* This condition goes on to the edge of the page as well, and the next is on a line of its own, " +
                    "whatever its length may be\n* for all that.",
            ),
            paragraphs(text),
        )
    }

    @Test
    fun `what others made says who made it`() {
        for (work in licences.works.filter(Work::library)) {
            assertTrue(work.name, work.notices.any { "Copyright" in it })
        }
    }
}

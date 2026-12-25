// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import android.content.res.AssetManager
import org.json.JSONArray
import org.json.JSONObject

/** One work in the app and what its licence asks to be passed on with it. */
internal data class Work(
    val name: String,
    /** The names of its licences, to read in one line. */
    val licence: String,
    /** Who made it, in the words the authors use. Empty where the text itself begins with them. */
    val notices: List<String>,
    /** The files of `assets/licences` with the full texts, without their ending. */
    val texts: List<String>,
    /** Whether others made it as a library. The rest are the app itself and its typeface. */
    val library: Boolean,
)

/**
 * What `assets/licences` has: the list of the works, and the texts as their authors published them. The build
 * compares the list with the libraries in a release (`checkLicences` in `app/build.gradle.kts`).
 *
 * Reads as it is asked, on the caller's thread: the longest text is 35 KB, and a page has nothing to show before.
 */
internal class Licences(private val assets: AssetManager) {
    val works: List<Work> by lazy {
        JSONArray(read("list.json")).objects().map {
            Work(
                it.getString("name"),
                it.getString("licence"),
                it.optJSONArray("notices").strings(),
                it.getJSONArray("texts").strings(),
                it.has("libraries"),
            )
        }
    }

    fun text(name: String): List<String> = paragraphs(read("$name.txt"))

    private fun read(file: String) = assets.open("licences/$file").use { it.readBytes().decodeToString() }

    private fun JSONArray.objects(): List<JSONObject> = List(length(), ::getJSONObject)

    private fun JSONArray?.strings(): List<String> = this?.let { List(length(), ::getString) }.orEmpty()
}

/**
 * [text], which is broken into lines for a terminal, in paragraphs that a screen breaks where it needs to, at any
 * size of the letters. Every word stays. Only lines drawn with dashes go.
 */
internal fun paragraphs(text: String): List<String> {
    val blocks = text.lines().map(String::trimEnd).fold(mutableListOf(mutableListOf<String>())) { blocks, line ->
        when {
            line.isBlank() -> if (blocks.last().isNotEmpty()) blocks += mutableListOf<String>()
            line.trim().any { it != '-' } -> blocks.last() += line
        }
        blocks
    }
    return blocks.filter { it.isNotEmpty() }.map { lines ->
        lines.zipWithNext().fold(StringBuilder(lines.first().trim())) { all, (before, line) ->
            val own = before.trim().length < SHORT || Beginnings.any(line.trim()::startsWith)
            all.append(if (own) '\n' else ' ').append(line.trim())
        }.toString()
    }
}

/** A line shorter than this ended because its author wanted it to, and not at the edge of the page. */
private const val SHORT = 45

/** What begins with these is on a line of its own, however long the one before is. */
private val Beginnings = listOf("Copyright (", "* ")

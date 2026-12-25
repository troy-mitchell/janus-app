// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.watch

import io.github.troymitchell.janus.model.Language
import java.util.Locale

/**
 * Which of the watch's [languages] a phone with the language [tag] (BCP 47) means, as its code: the one with
 * the same script, else the language alone, else English, which every watch has. Null: the watch has not said
 * which ones it has.
 */
internal fun languageFor(tag: String, languages: List<Language>): String? {
    if (languages.isEmpty()) return null
    val codes = languages.map { it.code }
    val locale = Locale.forLanguageTag(tag)
    // Not from the locale: Android calls Hebrew "iw" there, and has old names for two others
    val language = tag.substringBefore('-').lowercase()
    val script = locale.script.ifEmpty { if (language == "zh") chineseScript(locale.country) else null }
    return listOfNotNull(script?.let { "$language-${it.lowercase()}" }, language).firstOrNull { it in codes } ?: "en"
}

/** What a tag without a script leaves to its region. */
private fun chineseScript(region: String) = if (region in setOf("TW", "HK", "MO")) "Hant" else "Hans"

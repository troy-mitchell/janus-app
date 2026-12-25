// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.control.FactRow
import io.github.troymitchell.janus.glass.control.Group
import io.github.troymitchell.janus.glass.control.LinkRow
import io.github.troymitchell.janus.glass.control.Text
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.Radius
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.glass.theme.continuousPath
import io.github.troymitchell.janus.model.WatchSnapshot
import java.time.LocalDate

/** What the watch says of itself. */
@Composable
internal fun AboutScreen(
    watch: WatchSnapshot,
    today: LocalDate,
    formats: Formats,
) = Page(stringResource(R.string.watch_about)) {
    Group(Modifier.padding(top = Space.small), title = watch.identity.name) {
        FactRow(stringResource(R.string.about_model), watch.identity.model)
        FactRow(stringResource(R.string.about_firmware), watch.identity.firmware)
        watch.identity.serial?.let { FactRow(stringResource(R.string.about_serial), it) }
        FactRow(
            stringResource(R.string.about_synced),
            watch.syncedAt?.let { formats.moment(it, today) } ?: stringResource(R.string.about_never),
        )
    }
}

/** What the app keeps, where, and how it goes. */
@Composable
internal fun PrivacyScreen() = Page(stringResource(R.string.this_app_privacy)) {
    Group(Modifier.padding(top = Space.small)) {
        Passage(R.string.privacy_here, R.string.privacy_here_text)
        Passage(R.string.privacy_kept, R.string.privacy_kept_text)
        Passage(R.string.privacy_gone, R.string.privacy_gone_text)
    }
}

/** The app, and what of others is in it. Each leads to its [LicenceScreen]. */
@Composable
internal fun LicencesScreen(works: List<Work>, onWork: (Work) -> Unit) = Page(
    stringResource(R.string.this_app_licences),
) {
    val (libraries, own) = works.partition(Work::library)
    Group(Modifier.padding(top = Space.small)) {
        own.forEach { LinkRow(it.name, { onWork(it) }, note = it.about()) }
    }
    Group(Modifier.padding(top = Space.medium), title = stringResource(R.string.licence_libraries)) {
        libraries.forEach { LinkRow(it.name, { onWork(it) }, note = it.licence) }
    }
}

/** What is not a library is said in a sentence, in the language of the user. */
@Composable
private fun Work.about(): String = when (name) {
    "Janus" -> stringResource(R.string.licence_janus_text)
    "Instrument Sans" -> stringResource(R.string.licence_font_text)
    else -> licence
}

/**
 * Everything that must go along with [work], word for word: who made it, and each licence in full. The texts
 * are in English, which is the only form that counts.
 */
@Composable
internal fun LicenceScreen(work: Work, licences: Licences) {
    val texts = remember(work, licences) { work.texts.map(licences::text) }
    val words = stringResource(R.string.licence_words)
    LongPage(work.name) {
        item { Text(work.about(), Modifier.padding(bottom = Space.card), color = Janus.colors.quiet) }
        if (work.notices.isNotEmpty()) passages(work.notices)
        item {
            Text(
                words,
                Modifier.padding(start = Space.margin, top = Space.card, end = Space.margin, bottom = Space.small)
                    .semantics { heading() },
                Janus.type.label,
                Janus.colors.quiet,
            )
        }
        texts.forEachIndexed { index, text ->
            if (index > 0) item { Spacer(Modifier.height(Space.card)) }
            passages(text)
        }
    }
}

/** [texts] on one card, which is only made as far as one sees it: a licence has more than a hundred paragraphs. */
private fun LazyListScope.passages(texts: List<String>) = itemsIndexed(texts) { index, text ->
    val first = index == 0
    val last = index == texts.lastIndex
    Text(
        // For TalkBack, which else reads them in the language of the phone
        AnnotatedString(text, SpanStyle(localeList = LocaleList("en"))),
        Modifier.fillMaxWidth().cardSlice(Janus.colors.surface, first, last).padding(
            start = Space.margin,
            top = if (first) Space.margin else 0.dp,
            end = Space.margin,
            bottom = if (last) Space.margin else Space.medium,
        ),
    )
}

/** A part of one card that goes on above it, unless it is the [first], and below, unless it is the [last]. */
private fun Modifier.cardSlice(color: Color, first: Boolean, last: Boolean) = clipToBounds().drawBehind {
    val beyond = 2 * Radius.card.toPx()
    val card = Rect(0f, if (first) 0f else -beyond, size.width, size.height + if (last) 0f else beyond)
    drawPath(continuousPath(card, Radius.card.toPx()), color)
}

@Composable
private fun Passage(@StringRes title: Int, @StringRes text: Int) = Column(
    Modifier.fillMaxWidth().padding(Space.margin),
    verticalArrangement = Arrangement.spacedBy(Space.hair),
) {
    Text(stringResource(title), Modifier.semantics { heading() }, Janus.type.headline)
    Text(stringResource(text), color = Janus.colors.quiet)
}

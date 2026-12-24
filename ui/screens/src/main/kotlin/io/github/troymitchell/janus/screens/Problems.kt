// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.annotation.StringRes
import io.github.troymitchell.janus.model.Problem

/** What happened and what to do about it. The compiler asks for a text when a problem is added. */
internal data class Words(@param:StringRes val title: Int, @param:StringRes val text: Int)

internal val Problem.words: Words
    get() = when (this) {
        Problem.KEY_REFUSED -> Words(R.string.problem_key_title, R.string.problem_key_text)
        Problem.APP_TOO_OLD -> Words(R.string.problem_app_old_title, R.string.problem_app_old_text)
        Problem.WATCH_TOO_OLD -> Words(R.string.problem_watch_old_title, R.string.problem_watch_old_text)
        Problem.PAIRING_REFUSED -> Words(R.string.problem_refused_title, R.string.problem_refused_text)
        Problem.NOT_REACHED -> Words(R.string.problem_not_reached_title, R.string.problem_not_reached_text)
        Problem.NOT_CONNECTED -> Words(R.string.problem_not_connected_title, R.string.problem_not_connected_text)
        Problem.REFUSED_BY_WATCH -> Words(R.string.problem_watch_no_title, R.string.problem_watch_no_text)
        Problem.FAILED -> Words(R.string.problem_failed_title, R.string.problem_failed_text)
    }

/** Trying the same again can help. Otherwise something has to change first. */
internal val Problem.canRetry: Boolean
    get() = this != Problem.APP_TOO_OLD && this != Problem.WATCH_TOO_OLD

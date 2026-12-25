// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.model

import kotlinx.coroutines.flow.Flow

/** What the phone speaks, for a watch that shall speak the same: [WatchSettings.automaticLanguage]. */
interface PhoneLanguage {
    /** The first of the phone's languages as a BCP 47 tag, such as `zh-Hant-TW`. Not one that is this app's alone. */
    fun tag(): String

    /** Says that the user has changed the phone's languages. The first one may still be the same. */
    val changes: Flow<Unit>
}

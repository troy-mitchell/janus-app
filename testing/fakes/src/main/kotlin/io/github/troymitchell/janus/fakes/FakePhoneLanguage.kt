// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.fakes

import io.github.troymitchell.janus.model.PhoneLanguage
import kotlinx.coroutines.flow.MutableSharedFlow

/** What a phone speaks, until its user has it speak another language. */
class FakePhoneLanguage(private var tag: String = "en-GB") : PhoneLanguage {
    override val changes = MutableSharedFlow<Unit>()

    override fun tag() = tag

    /** The same [tag] again: another one of the phone's languages has changed. Not [told]: nobody hears of it. */
    suspend fun change(tag: String, told: Boolean = true) {
        this.tag = tag
        if (told) changes.emit(Unit)
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.os.Build
import io.github.troymitchell.janus.model.PhoneLanguage
import kotlinx.coroutines.flow.Flow

/**
 * The system's languages. From Android 13 on this app can have another one of its own, and then all that a
 * process usually asks, such as `Locale.getDefault()`, has that one.
 */
internal class AndroidPhoneLanguage(private val context: Context) : PhoneLanguage {
    override fun tag(): String {
        val locales = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).systemLocales
        } else {
            Resources.getSystem().configuration.locales
        }
        return locales[0].toLanguageTag()
    }

    override val changes: Flow<Unit> = context.told(Intent.ACTION_LOCALE_CHANGED)
}

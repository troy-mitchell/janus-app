// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.res.Configuration
import android.os.LocaleList

/**
 * Changes the language of the whole phone, for tools/e2e. Android has no command for it. The shell of adb may do
 * it, and an app may not. So this never runs in the app: the shell takes it out of a debug build's package and
 * runs it as a program, `Phone.speak` in tools/e2e/run.py.
 *
 * It does what the system's own page for languages does, and needs no restart.
 */
internal object SystemLanguage {
    // The last one is for apps that change their own language and leave the others in the store. This is the phone's
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi", "AppBundleLocaleChanges")
    @JvmStatic
    fun main(tags: Array<String>) {
        val wanted = Configuration().apply { setLocales(LocaleList.forLanguageTags(tags.single())) }
        val system = ActivityManager::class.java.getMethod("getService").invoke(null)
        Class.forName("android.app.IActivityManager")
            .getMethod("updatePersistentConfiguration", Configuration::class.java).invoke(system, wanted)
    }
}

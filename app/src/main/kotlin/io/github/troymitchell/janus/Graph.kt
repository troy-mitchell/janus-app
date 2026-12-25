// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import io.github.troymitchell.janus.bluetooth.AndroidRadio
import io.github.troymitchell.janus.bluetooth.SystemDialogs
import io.github.troymitchell.janus.model.ActivityHistory
import io.github.troymitchell.janus.model.WatchCenter
import io.github.troymitchell.janus.storage.Storage
import io.github.troymitchell.janus.watch.JanusDriver
import io.github.troymitchell.janus.watch.LiveWatchCenter
import io.github.troymitchell.janus.watch.PhoneIdentity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/** What the screens and the service work with. */
internal interface Graph {
    val center: WatchCenter
    val history: ActivityHistory

    /** Wait until [center] knows whether there is a watch. Before that, null means nothing. */
    suspend fun awaitReady() {}

    /** The user is back, perhaps from the settings. */
    fun onReturn() {}
}

/** The objects of this app, built by hand. One per process, with [scope] as the owner of all work. */
internal class LiveGraph(
    context: Context,
    scope: CoroutineScope,
    visible: StateFlow<Boolean>,
    mayRing: () -> Boolean,
    dialogs: SystemDialogs,
) : Graph {
    private val storage = Storage(context)
    private val radio = AndroidRadio(context, scope, JanusDriver.MAJOR, dialogs)
    override val history = storage.history
    override val center = LiveWatchCenter(
        scope = scope,
        bluetooth = radio,
        driver = JanusDriver(scope, identity(context), mayRing),
        history = storage.history,
        known = storage.known,
        clock = AndroidPhoneClock(context),
        language = AndroidPhoneLanguage(context),
        visible = visible,
        log = { Log.i(TAG, it) },
    )

    override suspend fun awaitReady() = center.awaitReady()

    /** A permission can change while the app is away, and nobody tells. */
    override fun onReturn() = radio.refresh()
}

/** The watch shows the name, to say which phone it is connected to. */
private fun identity(context: Context) = PhoneIdentity(
    name = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL,
    app = context.getString(R.string.app_name),
    appVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
)

internal const val TAG = "Janus"

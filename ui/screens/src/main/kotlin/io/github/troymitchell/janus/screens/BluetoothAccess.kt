// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

/**
 * What only an activity can ask the user for, and the pages the system has for this app. The app
 * implements it; whether a question helped is in `WatchCenter.radio`. A question returns when the
 * system's dialog is gone, a page at once.
 */
interface BluetoothAccess {
    /** Ask for the permission to use nearby devices. */
    suspend fun allow(): Answer

    /** Ask to turn Bluetooth on. Needs the permission. Returns whether it is on. */
    suspend fun turnOn(): Boolean

    /** This app's page in the system's settings, where a permission refused for good can be given. */
    fun openSettings()

    /** The system's page for what this app may notify of. */
    fun openNotifications()

    /** The system's page for the language of this app. Null before Android 13, which has none. */
    val openLanguage: (() -> Unit)?

    enum class Answer {
        ALLOWED,

        /** The user said no, and may be asked again. */
        DENIED,

        /** Android did not even show the question. Only [openSettings] helps. */
        NOT_ASKED,
    }
}

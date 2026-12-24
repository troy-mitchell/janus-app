// SPDX-License-Identifier: GPL-3.0-only
package org.troy_y.janus.screens

/**
 * What only an activity can ask the user for. The app implements it; whether it helped is in
 * `WatchCenter.radio`. Each function shows something of the system's and returns when that is gone.
 */
interface BluetoothAccess {
    /** Ask for the permission to use nearby devices. */
    suspend fun allow(): Answer

    /** Ask to turn Bluetooth on. Needs the permission. Returns whether it is on. */
    suspend fun turnOn(): Boolean

    /** This app's page in the system's settings, where a permission refused for good can be given. */
    fun openSettings()

    enum class Answer {
        ALLOWED,

        /** The user said no, and may be asked again. */
        DENIED,

        /** Android did not even show the question. Only [openSettings] helps. */
        NOT_ASKED,
    }
}

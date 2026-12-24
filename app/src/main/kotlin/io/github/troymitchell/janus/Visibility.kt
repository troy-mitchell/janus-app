// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the user can see the app. [onReturn] is called each time that the user comes back to it. */
internal class Visibility(private val onReturn: () -> Unit) : Application.ActivityLifecycleCallbacks {
    private var started = 0
    private val state = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = state.asStateFlow()

    override fun onActivityStarted(activity: Activity) {
        started++
        state.value = true
    }

    override fun onActivityStopped(activity: Activity) {
        started--
        // A turned phone stops the activity as well, and starts the next one at once
        if (!activity.isChangingConfigurations) state.value = started > 0
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    /** Not at the start: the settings may be open in the other half of the screen. */
    override fun onActivityResumed(activity: Activity) = onReturn()

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}

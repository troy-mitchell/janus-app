// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus

import android.content.Context
import android.content.Intent
import io.github.troymitchell.janus.model.PhoneClock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

internal class AndroidPhoneClock(context: Context) : PhoneClock {
    override fun now(): Instant = Instant.now()

    override fun zone(): ZoneId = ZoneId.systemDefault()

    override val changes: Flow<Unit> = context.told(Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
}

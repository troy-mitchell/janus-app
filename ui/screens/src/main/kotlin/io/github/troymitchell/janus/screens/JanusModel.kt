// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.troymitchell.janus.model.ActivityHistory
import io.github.troymitchell.janus.model.HourSteps
import io.github.troymitchell.janus.model.WatchCenter
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Owns the state holders for as long as the activity is there, also while it is made anew. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class JanusModel(val center: WatchCenter, history: ActivityHistory, day: LocalDate) : ViewModel() {
    /** The day on the phone. The interface moves it on at midnight. */
    val today = MutableStateFlow(day)

    val pairing = PairingModel(center, viewModelScope)
    val watch = WatchModel(center, viewModelScope)
    val activity = ActivityModel(history, today, { WeekFields.of(Locale.getDefault()).firstDayOfWeek }, viewModelScope)

    /** The hours of the day the watch shows. */
    val hours: StateFlow<List<HourSteps>> = center.watch.map { it?.today?.day }.distinctUntilChanged()
        .flatMapLatest { history.hours(it ?: today.value) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

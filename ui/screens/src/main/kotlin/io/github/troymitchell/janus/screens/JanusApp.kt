// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import io.github.troymitchell.janus.glass.control.GlassBar
import io.github.troymitchell.janus.glass.control.LocalSheetHost
import io.github.troymitchell.janus.glass.control.Place
import io.github.troymitchell.janus.glass.control.Pull
import io.github.troymitchell.janus.glass.control.SheetHost
import io.github.troymitchell.janus.glass.control.SheetLayer
import io.github.troymitchell.janus.glass.control.Status
import io.github.troymitchell.janus.glass.control.StatusCapsule
import io.github.troymitchell.janus.glass.control.Symbols
import io.github.troymitchell.janus.glass.control.rememberPull
import io.github.troymitchell.janus.glass.figure.BeginSky
import io.github.troymitchell.janus.glass.figure.LivingBackground
import io.github.troymitchell.janus.glass.figure.LocalSkyWords
import io.github.troymitchell.janus.glass.figure.SkyWords
import io.github.troymitchell.janus.glass.material.GlassSource
import io.github.troymitchell.janus.glass.material.GlassStyle
import io.github.troymitchell.janus.glass.material.LocalGlassSource
import io.github.troymitchell.janus.glass.material.glassSource
import io.github.troymitchell.janus.glass.material.rememberGlassSource
import io.github.troymitchell.janus.glass.material.shadowLayer
import io.github.troymitchell.janus.glass.theme.JanusTheme
import io.github.troymitchell.janus.glass.theme.Space
import io.github.troymitchell.janus.glass.theme.Springs
import io.github.troymitchell.janus.model.ActivityHistory
import io.github.troymitchell.janus.model.Problem
import io.github.troymitchell.janus.model.RadioState
import io.github.troymitchell.janus.model.WatchCenter
import io.github.troymitchell.janus.model.WatchSnapshot
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The whole interface. It fills the window, edge to edge, and brings its own theme.
 *
 * [center] must know already whether there is a watch: no watch at the first look is the first
 * start, and shows the welcome. [now] is the clock of the phone, for tests to stop.
 */
@Composable
fun JanusApp(
    center: WatchCenter,
    history: ActivityHistory,
    access: BluetoothAccess,
    modifier: Modifier = Modifier,
    now: () -> ZonedDateTime = ZonedDateTime::now,
) = JanusTheme { JanusContent(center, history, access, modifier, now) }

/** The interface inside a theme that a test has chosen. */
@Composable
internal fun JanusContent(
    center: WatchCenter,
    history: ActivityHistory,
    access: BluetoothAccess,
    modifier: Modifier = Modifier,
    now: () -> ZonedDateTime,
) {
    val time by minutes(now)
    val model = viewModel { JanusModel(center, history, time.toLocalDate()) }
    LaunchedEffect(time.toLocalDate()) { model.today.value = time.toLocalDate() }

    val pairing by model.pairing.view.collectAsStateWithLifecycle()
    val watch by center.watch.collectAsStateWithLifecycle()
    val radio by center.radio.collectAsStateWithLifecycle()
    val ringUntil by center.ringUntil.collectAsStateWithLifecycle()
    var place by rememberSaveable { mutableStateOf(Route.TODAY) }
    var detail by rememberSaveable { mutableStateOf<Route?>(null) }
    val home = pairing == null && watch != null
    LaunchedEffect(home) {
        if (home) return@LaunchedEffect
        place = Route.TODAY
        detail = null
    }

    val sheets = remember { SheetHost() }
    val pull = rememberPull()
    val sky = rememberGlassSource(null)
    val page = rememberGlassSource(null)
    val words = remember { SkyWords() }
    val formats = rememberFormats(time.zone)
    val ringing = ringUntil?.isAfter(time.toInstant()) == true

    val scope = rememberCoroutineScope()
    val actions = remember(model, access) {
        Actions(
            sync = model.watch::sync,
            connect = model.watch::connect,
            pairAgain = { center.watch.value?.identity?.let { model.pairing.pair(it.id, it.name) } },
            allow = { scope.launch { if (access.allow() == BluetoothAccess.Answer.NOT_ASKED) access.openSettings() } },
            turnOn = { scope.launch { access.turnOn() } },
            locate = model.watch::locate,
            activity = { place = Route.ACTIVITY },
        )
    }

    CompositionLocalProvider(LocalSheetHost provides sheets) {
        Box(modifier.fillMaxSize()) {
            // While a sheet is open, TalkBack should not find what is behind it
            val behind = if (sheets.open || ringing) Modifier.clearAndSetSemantics {} else Modifier
            Box(behind.fillMaxSize().glassSource(page)) {
                val share =
                    watch?.today?.let { day ->
                        day.stepGoal?.takeIf { it > 0 }?.let { (day.steps ?: 0) / it.toFloat() }
                    }
                        ?: 0f
                Box(Modifier.glassSource(sky)) {
                    LivingBackground(
                        time.hour + time.minute / 60f,
                        if (home) (share - .5f) * 2 else 0f,
                        strength = if (home && place != Route.TODAY) .7f else 1f,
                    )
                    BeginSky(shown = !home, words)
                }
                CompositionLocalProvider(LocalGlassSource provides sky, LocalSkyWords provides words) {
                    Pages(model, routes(pairing, place, detail), access, time, formats, pull, actions, {
                        detail = it
                    }) {
                        when {
                            pairing != null -> model.pairing.back()
                            detail != null -> detail = detail?.above
                            else -> place = Route.TODAY
                        }
                    }
                }
            }
            val shown = watch
            if (home && shown != null) {
                Floating(model, shown, radio, place, detail, formats, pull, page, actions, behind, sheets, {
                    place = it
                }) { detail = detail?.above }
            }
            SheetLayer(sheets, page)
            if (ringing) RingScreen(watch?.identity?.name.orEmpty(), time, center::stopRinging)
        }
    }
}

/** The time, once a minute while somebody looks. */
@Composable
private fun minutes(now: () -> ZonedDateTime) = LocalLifecycleOwner.current.lifecycle.let { lifecycle ->
    produceState(now(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = now()
                delay(
                    Duration.between(
                        value,
                        value.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1),
                    ).toMillis().coerceAtLeast(1),
                )
            }
        }
    }
}

@Composable
private fun Pages(
    model: JanusModel,
    routes: List<Route>,
    access: BluetoothAccess,
    time: ZonedDateTime,
    formats: Formats,
    pull: Pull,
    actions: Actions,
    onDetail: (Route) -> Unit,
    onBack: () -> Unit,
) {
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun route(key: Any) = Route.valueOf(key.toString())
    // The display keeps an open page as it was first made. A page sees only what it reads as state
    val timeNow by rememberUpdatedState(time)
    val formatsNow by rememberUpdatedState(formats)
    val assets = LocalContext.current.assets
    val licences = remember(assets) { Licences(assets) }
    // By its name, which is still there after the system has ended the process
    var work by rememberSaveable { mutableStateOf("") }
    NavDisplay(
        backStack = routes,
        modifier = Modifier.fillMaxSize(),
        onBack = onBack,
        transitionSpec = { move(route(initialState.key), route(targetState.key), back = false, mirrored) },
        popTransitionSpec = { move(route(initialState.key), route(targetState.key), back = true, mirrored) },
        predictivePopTransitionSpec = { move(route(initialState.key), route(targetState.key), back = true, mirrored) },
        entryProvider = { route ->
            NavEntry(route, contentKey = route.name) {
                when (route) {
                    Route.LICENCES -> LicencesScreen(licences.works) {
                        work = it.name
                        onDetail(Route.LICENCE)
                    }

                    Route.LICENCE -> licences.works.find { it.name == work }?.let { LicenceScreen(it, licences) }

                    else -> Screen(route, model, access, timeNow, formatsNow, pull, actions, onDetail)
                }
            }
        },
    )
}

@Composable
private fun Screen(
    route: Route,
    model: JanusModel,
    access: BluetoothAccess,
    time: ZonedDateTime,
    formats: Formats,
    pull: Pull,
    actions: Actions,
    onDetail: (Route) -> Unit,
) {
    val radio by model.center.radio.collectAsStateWithLifecycle()
    val pairing by model.pairing.view.collectAsStateWithLifecycle()
    val today = time.toLocalDate()
    when (route) {
        Route.WELCOME -> WelcomeScreen(pairing as? PairingView.Welcome ?: PairingView.Welcome(), radio, {
            model.pairing.begin(access)
        }, access::openSettings)

        Route.FIND -> {
            val found by model.pairing.nearby.collectAsStateWithLifecycle(emptyList())
            FindScreen(found, radio, {
                model.pairing.pair(it.id, it.name)
            }, { model.pairing.begin(access) }, model.pairing::back)
        }

        Route.PAIRING -> {
            // A screen that is leaving keeps what it showed
            val running = kept(pairing as? PairingView.Running) ?: return
            val watch by model.center.watch.collectAsStateWithLifecycle()
            PairingScreen(running, model.pairing::again, model.pairing::back, known = watch != null)
        }

        Route.PRIVACY -> PrivacyScreen()

        else -> {
            val now by model.center.watch.collectAsStateWithLifecycle()
            val watch = kept(now) ?: return
            val condition = condition(radio, watch)
            val connected = condition == Condition.Connected || condition == Condition.Syncing
            when (route) {
                Route.TODAY -> {
                    val hours by model.hours.collectAsStateWithLifecycle()
                    TodayScreen(todayView(watch, condition, today), condition, hours, time, formats, pull, actions)
                }

                Route.ACTIVITY -> {
                    val shown by model.activity.view.collectAsStateWithLifecycle()
                    ActivityScreen(
                        shown,
                        watch.settings?.stepGoal ?: watch.today?.stepGoal,
                        time.hour,
                        formats,
                        model.activity::show,
                        model.activity::choose,
                        model.activity::turn,
                    )
                }

                Route.WATCH -> WatchScreen(
                    watch,
                    condition,
                    face(watch, time, formats),
                    today,
                    formats,
                    actions,
                    onDetail,
                    access::openNotifications,
                    access.openLanguage,
                    model.watch::forget,
                )

                Route.SETTINGS -> {
                    val wishes by model.watch.wishes.collectAsStateWithLifecycle()
                    SettingsScreen(watch.settings, wishes, connected, formats, model.watch::change)
                }

                else -> AboutScreen(watch, today, formats)
            }
        }
    }
}

@Composable
private fun <T : Any> kept(value: T?): T? {
    var last by remember { mutableStateOf(value) }
    if (value != null) last = value
    return value ?: last
}

/** What the real one shows now, unless its user has set its clock to another time: the phone does not hear of that. */
@Composable
private fun face(watch: WatchSnapshot, time: ZonedDateTime, formats: Formats): WatchFace {
    val locale = LocalConfiguration.current.locales[0]
    val hour12 = watch.settings?.hour12 ?: !DateFormat.is24HourFormat(LocalContext.current)
    val today = watch.today?.takeIf { it.day == time.toLocalDate() }
    val steps = today?.steps
    val goal = today?.stepGoal
    return WatchFace(
        time = DateTimeFormatter.ofPattern(if (hour12) "h:mm" else "H:mm", locale).format(time),
        date = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEd"), locale).format(time),
        steps = steps?.let(formats::number),
        share = if (steps == null || goal == null || goal <= 0) null else steps / goal.toFloat(),
    )
}

/** The glass above the pages: how the watch is, and what the thumb needs. */
@Composable
private fun BoxScope.Floating(
    model: JanusModel,
    watch: WatchSnapshot,
    radio: RadioState,
    place: Route,
    detail: Route?,
    formats: Formats,
    pull: Pull,
    page: GlassSource,
    actions: Actions,
    modifier: Modifier,
    sheets: SheetHost,
    onPlace: (Route) -> Unit,
    onBack: () -> Unit,
) {
    val condition = condition(radio, watch)
    var failure by remember { mutableStateOf<Problem?>(null) }
    LaunchedEffect(model) { model.watch.failures.collect { failure = it } }
    LaunchedEffect(failure) {
        if (failure == null) return@LaunchedEffect
        delay(5.seconds)
        failure = null
    }
    val sides = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    // What failed is told where one looks for how the watch is, on every place
    val status =
        failure?.let { stringResource(it.words.title) }?.let { Status(it, it, Symbols.Warning, alert = true) }
            ?: status(condition, watch.battery, formats)
    AnimatedVisibility(
        (place == Route.TODAY && detail == null) || failure != null,
        modifier.then(
            sides,
        ).align(Alignment.TopCenter).padding(top = statusTop() + Space.small, start = Space.margin, end = Space.margin),
        enter = slideInVertically(Springs.travel()) { -it },
        exit = slideOutVertically(Springs.travel()) { -it },
    ) {
        // The layer of fadeIn would be as large as the capsule and cut off its shadow
        val shown by transition.animateFloat(
            { if (targetState == EnterExitState.Visible) Springs.travel() else Springs.answer() },
            "status",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        StatusCapsule(
            status,
            {
                if (failure != null) {
                    failure = null
                } else {
                    onPlace(Route.WATCH)
                }
            },
            Modifier.shadowLayer(GlassStyle.Button.reach) {
                alpha = shown.coerceIn(0f, 1f)
            },
            pull = pull.takeIf { place == Route.TODAY },
            source = page,
        )
    }

    GlassBar(
        listOf(
            Place(stringResource(R.string.place_today), Symbols.Today),
            Place(stringResource(R.string.place_activity), Symbols.Activity),
            Place(stringResource(R.string.place_watch), Symbols.Watch),
        ),
        Places.indexOf(place),
        { onPlace(Places[it]) },
        modifier.then(
            sides,
        ).align(Alignment.BottomCenter).padding(start = Space.margin, end = Space.margin, bottom = floatingBottom())
            // A sheet takes its place: glass never lies on glass
            .shadowLayer(GlassStyle.Bar.reach) {
                translationY = sheets.covered * 90.dp.toPx()
                alpha = 1 - sheets.covered
            },
        action = when (place) {
            Route.TODAY -> todayAction(condition, actions)
            Route.WATCH -> watchAction(watch, condition, actions)
            else -> null
        },
        back = onBack.takeIf { detail != null },
        source = page,
    )
}

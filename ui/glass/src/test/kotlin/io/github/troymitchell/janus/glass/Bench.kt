// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.troymitchell.janus.glass.material.GlassQuality
import io.github.troymitchell.janus.glass.material.LocalGlassSource
import io.github.troymitchell.janus.glass.material.rememberGlassSource
import io.github.troymitchell.janus.glass.theme.JanusTheme
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A place to use a component as a finger, a keyboard or TalkBack does. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h914dp-420dpi")
abstract class Bench {
    @get:Rule
    val rule = createComposeRule()

    protected fun show(
        font: Float = 1f,
        rtl: Boolean = false,
        motion: Boolean = true,
        quality: GlassQuality = GlassQuality.LENS,
        dark: Boolean = false,
        content: @Composable BoxScope.() -> Unit,
    ) = rule.setContent {
        CompositionLocalProvider(
            LocalDensity provides Density(LocalDensity.current.density, font),
            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
            JanusTheme(dark, quality, motion) {
                CompositionLocalProvider(LocalGlassSource provides rememberGlassSource(null)) {
                    Box(Modifier.fillMaxSize(), content = content)
                }
            }
        }
    }
}

internal fun SemanticsNodeInteraction.assertRole(role: Role) = assert(
    SemanticsMatcher.expectValue(SemanticsProperties.Role, role),
)

internal fun SemanticsNodeInteraction.assertState(state: String) = assert(
    SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state),
)

internal fun SemanticsNodeInteraction.assertPosition(value: Int, range: IntRange) = assert(
    SemanticsMatcher("is at $value of $range") {
        val info: ProgressBarRangeInfo? = it.config.getOrElseNullable(SemanticsProperties.ProgressBarRangeInfo) { null }
        info != null && info.current == value.toFloat() && info.range == range.first.toFloat()..range.last.toFloat()
    },
)

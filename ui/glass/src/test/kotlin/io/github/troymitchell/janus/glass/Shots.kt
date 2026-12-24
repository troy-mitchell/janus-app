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
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.troymitchell.janus.glass.figure.LivingBackground
import io.github.troymitchell.janus.glass.material.GlassQuality
import io.github.troymitchell.janus.glass.material.GlassSource
import io.github.troymitchell.janus.glass.material.glassSource
import io.github.troymitchell.janus.glass.material.rememberGlassSource
import io.github.troymitchell.janus.glass.theme.JanusTheme
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What is different between two pictures of the same thing. */
data class Look(
    val dark: Boolean = false,
    val quality: GlassQuality = GlassQuality.LENS,
    val font: Float = 1f,
    val rtl: Boolean = false,
    val language: String = "en",
)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
abstract class Shots {
    @get:Rule
    val rule = createComposeRule()

    /** [behind] is what the glass lies on, [front] the glass. */
    protected fun shot(
        name: String,
        look: Look = Look(),
        size: String? = null,
        behind: @Composable BoxScope.() -> Unit = {},
        act: () -> Unit = {},
        front: @Composable BoxScope.(GlassSource) -> Unit,
    ) {
        if (size != null) RuntimeEnvironment.setQualifiers("+$size")
        if (look.language != "en") RuntimeEnvironment.setQualifiers("+${look.language}")
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, look.font),
                LocalLayoutDirection provides if (look.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                JanusTheme(look.dark, look.quality, motion = true) {
                    val source = rememberGlassSource(null)
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().glassSource(source)) {
                            LivingBackground(10f, .5f)
                            behind()
                        }
                        front(source)
                    }
                }
            }
        }
        act()
        rule.waitForIdle()
        rule.onRoot().picture("$name")
    }
}

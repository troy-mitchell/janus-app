// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.screens

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue

/** The floating bar and what is left free around it. */
private val Covered = 130.dp

/** Scroll [what] into view, and out from under the bar, where a finger would hit the bar. */
internal fun ComposeContentTestRule.reach(what: SemanticsMatcher): SemanticsNodeInteraction {
    val node = onNode(what).performScrollTo()
    val free = onRoot().fetchSemanticsNode().boundsInRoot.bottom - with(density) { Covered.toPx() }
    val below = node.fetchSemanticsNode().boundsInRoot.bottom - free
    if (below > 0) {
        onNode(hasScrollAction() and hasAnyDescendant(what)).performSemanticsAction(SemanticsActions.ScrollBy) {
            assertTrue("it scrolls", it(0f, below))
        }
        waitForIdle()
    }
    return node
}

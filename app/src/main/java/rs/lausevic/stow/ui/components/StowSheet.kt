// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import rs.lausevic.stow.ui.theme.StowShapes

/**
 * Donji list: jedina implementacija u aplikaciji.
 *
 * - Dodir na zatamnjenje zatvara list; dodir na prazan deo SAMOG lista ne prolazi do
 *   zatamnjenja (ranije je zatvarao list usred unosa).
 * - "Nazad" prvo zatvara list, tek onda ekran.
 *
 * @param imeAware list prati tastaturu (listovi sa poljem za unos)
 * @param scrollable sadržaj se skroluje kad je viši od ekrana
 */
@Composable
fun StowSheet(
    onDismiss: () -> Unit,
    imeAware: Boolean = false,
    scrollable: Boolean = false,
    spacing: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val insets = if (imeAware) WindowInsets.ime.union(WindowInsets.navigationBars) else WindowInsets.navigationBars
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x85101211))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(insets)
                .clip(StowShapes.sheet)
                .background(MaterialTheme.colorScheme.surface)
                // Dodir koji niko u listu nije uzeo ostaje ovde.
                .pointerInput(Unit) { detectTapGestures { } }
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

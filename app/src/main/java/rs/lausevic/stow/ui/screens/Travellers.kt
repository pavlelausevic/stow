// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import rs.lausevic.stow.AppContainer
import rs.lausevic.stow.data.db.TravellerEntity
import rs.lausevic.stow.domain.TravellerNames

/** Putnici za prikaz, sa imenima na jeziku aplikacije. */
@Composable
internal fun rememberTravellers(container: AppContainer): List<TravellerEntity> {
    val stored by remember(container) { container.catalog.observeTravellers() }
        .collectAsState(initial = emptyList())
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(stored, context, configuration) { stored.map { TravellerNames.localized(it, context) } }
}

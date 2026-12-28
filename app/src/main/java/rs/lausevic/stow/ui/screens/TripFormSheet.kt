// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import rs.lausevic.stow.R
import rs.lausevic.stow.data.db.TripEntity
import rs.lausevic.stow.data.repo.TripRepository
import rs.lausevic.stow.domain.MonthGrid
import rs.lausevic.stow.ui.components.ButtonStyle
import rs.lausevic.stow.ui.components.StowButton
import rs.lausevic.stow.ui.components.StowSheet
import rs.lausevic.stow.ui.components.StowTextField
import rs.lausevic.stow.ui.components.TripDatesPicker
import rs.lausevic.stow.domain.TripFields
import rs.lausevic.stow.ui.theme.StowTheme
import java.time.LocalDate

/** Šta forma vraća: naziv, odredište i datumi (epoch dani, ili bez datuma). */
data class TripForm(
    val name: String,
    val destination: String?,
    val startDate: Long?,
    val endDate: Long?,
) : java.io.Serializable

/**
 * Naziv, odredište i datumi putovanja. Ista forma za izmenu i za kopiju; datumi kroz
 * isti kalendar kao u čarobnjaku. Izmenjen unos se ne gubi dodirom van lista.
 *
 * @param copy kopija počinje danas, sa istim brojem noći; izmena zadržava datume
 */
@Composable
internal fun TripFormSheet(
    trip: TripEntity,
    copy: Boolean,
    onSave: (TripForm) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = StowTheme.state
    val today = remember { LocalDate.now() }
    val initialNights = TripRepository.nightsBetween(trip.startDate, trip.endDate)?.toString().orEmpty()
    val initialStart = if (copy) today.toEpochDay() else trip.startDate ?: today.toEpochDay()

    var name by rememberSaveable { mutableStateOf(trip.name) }
    var destination by rememberSaveable { mutableStateOf(trip.destination.orEmpty()) }
    var nightsText by rememberSaveable { mutableStateOf(initialNights) }
    var startDay by rememberSaveable { mutableStateOf(initialStart) }

    val canSave = TripFields.canSave(name, destination, nightsText)
    val dirty = name != trip.name || destination != trip.destination.orEmpty() ||
        nightsText != initialNights || startDay != initialStart

    fun save() {
        if (!canSave) return
        val dates = MonthGrid.dates(LocalDate.ofEpochDay(startDay), TripFields.nights(nightsText))
        onSave(
            TripForm(
                name = TripFields.name(name, destination),
                destination = TripFields.destination(destination),
                startDate = dates?.first,
                endDate = dates?.second,
            ),
        )
    }

    StowSheet(
        onDismiss = onDismiss,
        imeAware = true,
        scrollable = true,
        dirty = dirty,
        onSave = if (canSave) ::save else null,
    ) {
        Text(
            stringResource(if (copy) R.string.trip_copy_title else R.string.trip_edit_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            stringResource(if (copy) R.string.trip_copy_note else R.string.trip_edit_note),
            style = MaterialTheme.typography.bodySmall,
            color = c.ink2,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        StowTextField(
            label = stringResource(R.string.wizard_destination),
            value = destination,
            onValueChange = { destination = it },
        )
        StowTextField(
            label = stringResource(R.string.wizard_name),
            value = name,
            onValueChange = { name = it },
        )
        TripDatesPicker(
            nightsText = nightsText,
            onNightsText = { nightsText = it },
            start = LocalDate.ofEpochDay(startDay),
            onStart = { startDay = it.toEpochDay() },
            today = today,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StowButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                style = ButtonStyle.GHOST,
                modifier = Modifier.weight(1f),
            )
            StowButton(
                text = stringResource(if (copy) R.string.trip_copy_create else R.string.action_save),
                onClick = ::save,
                enabled = canSave,
                style = ButtonStyle.INK,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

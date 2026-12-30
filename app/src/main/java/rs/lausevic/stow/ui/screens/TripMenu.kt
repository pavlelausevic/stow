// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import rs.lausevic.stow.AppContainer
import rs.lausevic.stow.R
import rs.lausevic.stow.data.db.TripEntity
import rs.lausevic.stow.data.model.GroupBy
import rs.lausevic.stow.domain.TripEdit
import rs.lausevic.stow.ui.components.ButtonStyle
import rs.lausevic.stow.ui.components.Choice
import rs.lausevic.stow.ui.components.ChoiceDialog

private enum class Step { OPTIONS, EDIT, COPY, BUSY }

/**
 * Meni jednog putovanja i sve što iz njega sledi (izmena, kopija, arhiva, kanta). Isti je
 * iza tri tačke na putovanju i iza dugog pritiska u spisku. [onClose] se zove kad je posao
 * gotov; do tada meni mora ostati na ekranu.
 */
@Composable
internal fun TripMenu(
    container: AppContainer,
    trip: TripEntity,
    onOpenTrip: (Long) -> Unit,
    onTrashed: (Long) -> Unit,
    onClose: () -> Unit,
    grouping: GroupBy? = null,
    onGrouping: (GroupBy) -> Unit = {},
    onArchived: (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(Step.OPTIONS) }
    // Preživi okretanje ekrana: list izmene je već zatvoren, pitanje o preračunu čeka.
    var pendingEdit by rememberSaveable { mutableStateOf<Triple<TripForm, Int, Int>?>(null) }

    fun finishEdit(form: TripForm, recalculate: TripEdit.Recalculation) {
        pendingEdit = null
        scope.launch {
            container.trips.editTrip(
                trip.id, form.name, form.destination, form.startDate, form.endDate, recalculate,
            )
            onClose()
        }
    }

    when (step) {
        Step.OPTIONS -> TripOptionsSheet(
            grouping = grouping,
            onGrouping = onGrouping,
            actions = listOf(
                TripAction(stringResource(R.string.trip_edit)) { step = Step.EDIT },
                TripAction(stringResource(R.string.trip_copy)) { step = Step.COPY },
                TripAction(
                    stringResource(if (trip.isArchived) R.string.trip_unarchive else R.string.trip_archive),
                ) {
                    val archive = !trip.isArchived
                    step = Step.BUSY
                    scope.launch {
                        container.trips.setArchived(trip.id, archive)
                        onArchived(archive)
                        onClose()
                    }
                },
                TripAction(stringResource(R.string.trip_trash)) {
                    step = Step.BUSY
                    scope.launch {
                        container.trips.moveToTrash(trip.id)
                        onTrashed(trip.id)
                        onClose()
                    }
                },
            ),
            onDismiss = onClose,
        )

        Step.EDIT -> TripFormSheet(
            trip = trip,
            copy = false,
            onSave = { form ->
                step = Step.BUSY
                scope.launch {
                    val changes = container.trips.recalculationFor(trip.id, form.startDate, form.endDate)
                    if (changes.isEmpty()) {
                        finishEdit(form, TripEdit.Recalculation.NONE)
                    } else {
                        pendingEdit = Triple(form, changes.count { !it.manual }, changes.count { it.manual })
                    }
                }
            },
            onDismiss = onClose,
        )

        Step.COPY -> TripFormSheet(
            trip = trip,
            copy = true,
            onSave = { form ->
                step = Step.BUSY
                scope.launch {
                    val id = container.trips.createFromTrip(
                        trip.id, form.name, form.destination, form.startDate, form.endDate,
                    )
                    onClose()
                    onOpenTrip(id)
                }
            },
            onDismiss = onClose,
        )

        Step.BUSY -> Unit
    }

    pendingEdit?.let { (form, automatic, manual) ->
        val body = buildList {
            if (automatic > 0) add(pluralStringResource(R.plurals.recalc_body, automatic, automatic))
            if (manual > 0) add(pluralStringResource(R.plurals.recalc_manual_body, manual, manual))
        }.joinToString(" ")
        ChoiceDialog(
            title = stringResource(R.string.recalc_title),
            body = body,
            choices = buildList {
                if (automatic > 0) {
                    val label = if (manual > 0) R.string.recalc_yes_keep_manual else R.string.recalc_yes
                    add(Choice(stringResource(label), ButtonStyle.INK) { finishEdit(form, TripEdit.Recalculation.AUTOMATIC) })
                }
                if (manual > 0) {
                    val label = if (automatic > 0) R.string.recalc_all else R.string.recalc_replace_manual
                    add(Choice(stringResource(label), ButtonStyle.GHOST) { finishEdit(form, TripEdit.Recalculation.ALL) })
                }
                add(Choice(stringResource(R.string.recalc_no), ButtonStyle.GHOST) { finishEdit(form, TripEdit.Recalculation.NONE) })
            },
            // Izmena je već potvrđena; ostaje samo izbor za količine, pa dodir van ne odlučuje.
            onDismiss = {},
        )
    }
}

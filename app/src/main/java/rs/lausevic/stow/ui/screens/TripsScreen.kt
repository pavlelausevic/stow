// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import rs.lausevic.stow.data.db.TRASH_DAYS
import rs.lausevic.stow.ui.components.Choice
import rs.lausevic.stow.ui.components.ChoiceDialog
import rs.lausevic.stow.ui.components.StowSheet
import rs.lausevic.stow.ui.theme.StowShapes
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.combine
import rs.lausevic.stow.AppContainer
import rs.lausevic.stow.R
import rs.lausevic.stow.data.db.TripEntity
import rs.lausevic.stow.data.db.TripProgressByTrip
import rs.lausevic.stow.data.model.Accommodation
import rs.lausevic.stow.data.repo.TripRepository
import rs.lausevic.stow.ui.components.BottomDestination
import rs.lausevic.stow.ui.components.ButtonStyle
import rs.lausevic.stow.ui.components.EmptyState
import rs.lausevic.stow.ui.components.IconAction
import rs.lausevic.stow.ui.components.MicroLabel
import rs.lausevic.stow.ui.components.Pill
import rs.lausevic.stow.ui.components.PillTone
import rs.lausevic.stow.domain.DateFormats
import rs.lausevic.stow.domain.TripBadge
import rs.lausevic.stow.ui.components.appLocale
import rs.lausevic.stow.ui.components.ProgressStrip
import rs.lausevic.stow.ui.components.StowBottomBar
import rs.lausevic.stow.ui.components.StowButton
import rs.lausevic.stow.ui.components.StowCard
import rs.lausevic.stow.ui.components.StowIcons
import rs.lausevic.stow.ui.components.StowScreen
import rs.lausevic.stow.ui.components.StowTopBar
import rs.lausevic.stow.ui.theme.StowTheme
import java.time.LocalDate
import java.util.Locale

private data class TripRow(val trip: TripEntity, val progress: TripProgressByTrip?, val leftBehind: Int)

@Composable
fun TripsScreen(
    container: AppContainer,
    destinations: List<BottomDestination>,
    route: String,
    onSelectTab: (BottomDestination) -> Unit,
    onOpenTrip: (Long) -> Unit,
    onNewTrip: () -> Unit,
    trashedTripId: Long? = null,
    onTrashedShown: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    fun rows(trips: kotlinx.coroutines.flow.Flow<List<TripEntity>>) = combine(
        trips,
        container.trips.observeAllProgress(),
        container.trips.observeLeftBehindCounts(),
    ) { list, progress, leftBehind ->
        val byTrip = progress.associateBy { it.tripId }
        list.map { TripRow(it, byTrip[it.id], leftBehind[it.id] ?: 0) }
    }
    val rows by remember(container) { rows(container.trips.observeActive()) }.collectAsState(initial = emptyList())
    val archived by remember(container) { rows(container.trips.observeArchived()) }.collectAsState(initial = emptyList())
    val trash by remember(container) { container.trips.observeTrash() }.collectAsState(initial = emptyList())
    // Arhiva i kanta su podrazumevano skupljene: na početnom ekranu je ono što se pakuje.
    var archiveOpen by rememberSaveable { mutableStateOf(false) }
    var trashOpen by rememberSaveable { mutableStateOf(false) }
    var trashSheet by remember { mutableStateOf<TripEntity?>(null) }
    var undoTrip by remember { mutableStateOf<Long?>(null) }

    // Poruka o kanti se preuzme i odmah obriše; tajmer visi o traci, ne o poruci, inače
    // ga brisanje poruke prekine i traka ostane zauvek.
    LaunchedEffect(trashedTripId) {
        if (trashedTripId != null) {
            undoTrip = trashedTripId
            onTrashedShown()
        }
    }
    LaunchedEffect(undoTrip) {
        if (undoTrip != null) {
            delay(5000)
            undoTrip = null
        }
    }

    val activeCount by remember { container.trips.observeActiveCount() }.collectAsState(initial = 0)
    val archivedCount by remember { container.trips.observeArchivedCount() }.collectAsState(initial = 0)
    val itemCount by remember { container.catalog.observeItemCount() }.collectAsState(initial = 0)
    val taskCount by remember { container.catalog.observeTaskCount() }.collectAsState(initial = 0)

    StowScreen(
        topBar = {
            StowTopBar(
                title = stringResource(R.string.trips_title),
                subtitle = stringResource(
                    R.string.trips_subtitle,
                    pluralStringResource(R.plurals.trips_active_count, activeCount, activeCount),
                    pluralStringResource(R.plurals.trips_archived_count, archivedCount, archivedCount),
                ),
                actions = {
                    IconAction(
                        icon = StowIcons.Add,
                        description = stringResource(R.string.trips_empty_action),
                        onClick = onNewTrip,
                    )
                },
            )
        },
        bottomBar = { StowBottomBar(destinations, route, onSelectTab) },
    ) {
        Box(Modifier.fillMaxSize()) {
            if (rows.isEmpty() && archived.isEmpty() && trash.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        title = stringResource(R.string.trips_empty_title),
                        body = stringResource(R.string.trips_empty_body, itemCount, taskCount),
                        action = {
                            StowButton(
                                text = stringResource(R.string.trips_empty_action),
                                onClick = onNewTrip,
                                style = ButtonStyle.ACCENT,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        secondary = stringResource(R.string.trips_empty_secondary),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp),
                ) {
                    items(rows, key = { it.trip.id }) { row ->
                        TripTagCard(row, onClick = { onOpenTrip(row.trip.id) })
                    }
                    if (archived.isNotEmpty()) {
                        item(key = "archive") {
                            FoldHeader(stringResource(R.string.trips_archive_header), archived.size, archiveOpen) {
                                archiveOpen = !archiveOpen
                            }
                        }
                        if (archiveOpen) {
                            items(archived, key = { "a" + it.trip.id }) { row ->
                                TripTagCard(row, onClick = { onOpenTrip(row.trip.id) })
                            }
                        }
                    }
                    if (trash.isNotEmpty()) {
                        item(key = "trash") {
                            FoldHeader(stringResource(R.string.trips_trash_header), trash.size, trashOpen) {
                                trashOpen = !trashOpen
                            }
                        }
                        if (trashOpen) {
                            items(trash, key = { "t" + it.id }) { trip ->
                                TrashRow(trip, onClick = { trashSheet = trip })
                            }
                        }
                    }
                }
            }

            undoTrip?.let { id ->
                UndoBar(
                    text = stringResource(R.string.trips_trashed),
                    action = stringResource(R.string.action_undo),
                    onAction = {
                        undoTrip = null
                        scope.launch { container.trips.restoreFromTrash(id) }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }

    trashSheet?.let { trip ->
        TrashSheet(
            trip = trip,
            onRestore = {
                trashSheet = null
                scope.launch { container.trips.restoreFromTrash(trip.id) }
            },
            onDeleteForever = {
                trashSheet = null
                scope.launch { container.trips.deleteForever(trip.id) }
            },
            onDismiss = { trashSheet = null },
        )
    }
}

/** Zaglavlje skupljene grupe (Arhiva, Kanta): dodir otvara i zatvara, broj stoji uz naziv. */
@Composable
private fun FoldHeader(title: String, count: Int, open: Boolean, onToggle: () -> Unit) {
    val c = StowTheme.state
    Row(
        Modifier
            .fillMaxWidth()
            .clip(StowShapes.pill)
            .clickable(onClick = onToggle)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = c.ink2)
        MicroLabel(count.toString(), color = c.muted)
        Box(
            Modifier
                .weight(1f)
                .height(2.dp)
                .clip(StowShapes.pill)
                .background(c.line),
        )
        Icon(
            imageVector = StowIcons.Chevron,
            contentDescription = null,
            tint = c.ink2,
            modifier = Modifier
                .size(18.dp)
                .rotate(if (open) 90f else 0f),
        )
    }
}

@Composable
private fun TrashRow(trip: TripEntity, onClick: () -> Unit) {
    val c = StowTheme.state
    val daysLeft = trashDaysLeft(trip.deletedAt ?: 0L, System.currentTimeMillis())
    StowCard(onClick = onClick, modifier = Modifier.alpha(0.7f)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(
                trip.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MicroLabel(
                pluralStringResource(R.plurals.trash_days_left, daysLeft, daysLeft),
                Modifier.padding(top = 2.dp),
                color = c.muted,
            )
        }
    }
}

/** Koliko punih dana putovanje još stoji u kanti; nikad manje od jednog. */
internal fun trashDaysLeft(deletedAt: Long, now: Long): Int {
    val elapsed = java.util.concurrent.TimeUnit.MILLISECONDS.toDays(now - deletedAt).toInt()
    return (TRASH_DAYS - elapsed).coerceAtLeast(1)
}

@Composable
private fun TrashSheet(
    trip: TripEntity,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    StowSheet(onDismiss = onDismiss, spacing = 12.dp) {
        Text(
            trip.name,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            stringResource(R.string.trash_sheet_body),
            style = MaterialTheme.typography.bodyMedium,
            color = StowTheme.state.ink2,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        StowButton(
            text = stringResource(R.string.trash_restore),
            onClick = onRestore,
            style = ButtonStyle.INK,
            modifier = Modifier.fillMaxWidth(),
        )
        StowButton(
            text = stringResource(R.string.trash_delete_forever),
            onClick = { confirming = true },
            style = ButtonStyle.GHOST,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (confirming) {
        ChoiceDialog(
            title = stringResource(R.string.trash_delete_confirm_title, trip.name),
            body = stringResource(R.string.trash_delete_confirm_body),
            choices = listOf(
                Choice(stringResource(R.string.trash_delete_forever), ButtonStyle.INK) {
                    confirming = false
                    onDeleteForever()
                },
                Choice(stringResource(R.string.action_cancel), ButtonStyle.GHOST) { confirming = false },
            ),
            onDismiss = { confirming = false },
        )
    }
}

/** Poruka sa jednom radnjom ("Poništi"), iznad donje navigacije; nestaje sama. */
@Composable
private fun UndoBar(text: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val c = StowTheme.state
    Row(
        modifier
            .fillMaxWidth()
            .padding(16.dp)
            .clip(StowShapes.card)
            .background(c.ink)
            .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.onInk, modifier = Modifier.weight(1f))
        Text(
            action,
            style = MaterialTheme.typography.labelLarge,
            color = c.onInk,
            modifier = Modifier
                .clip(StowShapes.pill)
                .clickable(onClick = onAction)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}

/**
 * Kartica putovanja je privezak za prtljag: perforirani patrljak sa kodom odredišta i
 * tipom smeštaja, pa naziv, pa traka napretka.
 */
@Composable
private fun TripTagCard(row: TripRow, onClick: () -> Unit) {
    val c = StowTheme.state
    val trip = row.trip
    val current = !trip.isArchived && trip.completedAt == null

    StowCard(
        onClick = onClick,
        borderColor = if (current) c.accent else null,
        modifier = if (trip.isArchived) Modifier.alpha(0.62f) else Modifier,
    ) {
        Row(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .width(66.dp)
                    .fillMaxHeight()
                    .background(if (current) c.accentSoft else c.surface2)
                    .padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = destinationCode(trip),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (current) c.accent else c.ink2,
                )
                MicroLabel(accommodationCode(trip.accommodation), color = c.muted)
            }

            Column(
                Modifier
                    .weight(1f)
                    .padding(14.dp),
            ) {
                Text(
                    text = trip.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                MicroLabel(dateRange(trip), Modifier.padding(top = 2.dp))

                val progress = row.progress
                if (trip.completedAt != null) {
                    Row(
                        Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        val notReturned = row.leftBehind
                        if (notReturned > 0) {
                            Pill(
                                stringResource(R.string.trips_left_behind_count, notReturned),
                                tone = PillTone.ALERT,
                            )
                        }
                        Pill(
                            stringResource(
                                if (TripBadge.of(trip.isArchived, trip.completedAt) == TripBadge.ARCHIVED) {
                                    R.string.trips_archived
                                } else {
                                    R.string.trips_closed
                                },
                            ),
                        )
                    }
                } else if (progress != null && progress.total > 0) {
                    Box(Modifier.padding(top = 9.dp)) {
                        ProgressStrip(
                            done = progress.packed,
                            trackable = progress.trackable,
                            blocked = progress.toBuy,
                        )
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        MicroLabel(
                            stringResource(R.string.trips_progress, progress.packed, progress.trackable),
                            color = c.ink2,
                        )
                        if (progress.toBuy > 0) {
                            MicroLabel(
                                stringResource(R.string.trips_to_buy_count, progress.toBuy),
                                color = c.alert,
                            )
                        }
                    }
                } else {
                    MicroLabel(
                        stringResource(R.string.trips_created_recently),
                        Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

/** Tri slova odredišta, kao kod aerodroma. Bez odredišta — prva tri slova naziva. */
private fun destinationCode(trip: TripEntity): String {
    val source = trip.destination?.takeIf { it.isNotBlank() } ?: trip.name
    return source.filter { it.isLetter() }.take(3).uppercase(Locale.ROOT).ifEmpty { "STW" }
}

private fun accommodationCode(accommodation: Accommodation): String = when (accommodation) {
    Accommodation.HOTEL -> "HTL"
    Accommodation.APARTMENT -> "APT"
    Accommodation.CAMPING -> "CMP"
    Accommodation.FAMILY -> "FAM"
}


@Composable
private fun dateRange(trip: TripEntity): String {
    val start = trip.startDate?.let { LocalDate.ofEpochDay(it) }
    val end = trip.endDate?.let { LocalDate.ofEpochDay(it) }
    val dayMonth = DateFormats.dayMonth(appLocale())
    return when {
        start != null && end != null -> {
            val nights = TripRepository.nightsBetween(trip.startDate, trip.endDate) ?: 0
            "${start.format(dayMonth)} – ${end.format(dayMonth)} · " +
                pluralStringResource(R.plurals.nights_count, nights, nights)
        }
        start != null -> start.format(dayMonth)
        else -> stringResource(R.string.wizard_no_dates)
    }
}

// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import rs.lausevic.stow.AppContainer
import rs.lausevic.stow.R
import rs.lausevic.stow.data.model.Accommodation
import rs.lausevic.stow.data.model.ItemKind
import rs.lausevic.stow.data.model.PackStatus
import rs.lausevic.stow.data.repo.TripComposer
import rs.lausevic.stow.domain.MonthGrid
import rs.lausevic.stow.domain.TripFields
import rs.lausevic.stow.ui.components.ButtonStyle
import rs.lausevic.stow.ui.components.MicroLabel
import rs.lausevic.stow.ui.components.ProgressStrip
import rs.lausevic.stow.ui.components.SegmentedControl
import rs.lausevic.stow.ui.components.StateBox
import rs.lausevic.stow.ui.components.StowButton
import rs.lausevic.stow.ui.components.StowScreen
import rs.lausevic.stow.ui.components.StowTextField
import rs.lausevic.stow.ui.components.StowTopBar
import rs.lausevic.stow.ui.components.TripDatesPicker
import rs.lausevic.stow.ui.components.UnsavedChangesDialog
import rs.lausevic.stow.ui.theme.StowShapes
import rs.lausevic.stow.ui.theme.StowTheme
import java.time.LocalDate

private const val STEPS = 3
private const val DEFAULT_NIGHTS = "7"
private val DEFAULT_ACCOMMODATION = Accommodation.APARTMENT

/**
 * Čarobnjak. Šta će biti na listi vidi se PRE pravljenja, po grupama podrazumevanog
 * sadržaja, i to iz iste funkcije koja pravi listu.
 *
 * Napuštanje sa izmenjenim unosom (Nazad na prvom koraku, strelica u zaglavlju) nikad
 * ne odbacuje tiho: pita Sačuvaj / Odbaci / Nastavi. Nazad na kasnijem koraku vraća
 * korak, kao i dugme Nazad.
 */
@Composable
fun WizardScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onCreated: (Long) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var destination by rememberSaveable { mutableStateOf("") }
    var accommodation by rememberSaveable { mutableStateOf(DEFAULT_ACCOMMODATION) }
    var nightsText by rememberSaveable { mutableStateOf(DEFAULT_NIGHTS) }
    var startDay by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    var activityIds by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    var empty by rememberSaveable { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }

    val activities by remember { container.defaults.observeActivities() }.collectAsState(initial = emptyList())
    val entries by remember { container.defaults.observeEntries() }.collectAsState(initial = emptyList())
    val catalog by remember { container.catalog.observeAll() }.collectAsState(initial = emptyList())

    val nights = TripFields.nights(nightsText)
    val start = LocalDate.ofEpochDay(startDay)
    val canSave = TripFields.canSave(name, destination, nightsText)
    val dirty = TripFields.hasName(name, destination) || accommodation != DEFAULT_ACCOMMODATION || nightsText != DEFAULT_NIGHTS ||
        startDay != today.toEpochDay() || activityIds.isNotEmpty() || empty

    fun create() {
        if (working || !canSave) return
        working = true
        val dates = MonthGrid.dates(start, nights)
        scope.launch {
            val id = container.composer.compose(
                TripComposer.Request(
                    name = TripFields.name(name, destination),
                    destination = TripFields.destination(destination),
                    startDate = dates?.first,
                    endDate = dates?.second,
                    accommodation = accommodation,
                    activityIds = activityIds,
                    empty = empty,
                ),
            )
            onCreated(id)
        }
    }

    fun requestLeave() = if (dirty) leaving = true else onBack()
    fun back() = if (step > 0) step-- else requestLeave()

    BackHandler(onBack = ::back)
    if (leaving) {
        UnsavedChangesDialog(
            title = stringResource(R.string.wizard_leave_title),
            onSave = if (canSave) ({ leaving = false; create() }) else null,
            onDiscard = { leaving = false; onBack() },
            onKeepEditing = { leaving = false },
        )
    }

    StowScreen(
        topBar = {
            StowTopBar(
                title = stringResource(R.string.wizard_title),
                subtitle = stringResource(R.string.wizard_step, step + 1, STEPS),
                onBack = ::requestLeave,
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            ProgressStrip(done = step + 1, trackable = STEPS, segments = STEPS)

            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 16.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (step) {
                    0 -> {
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
                        Column(Modifier.padding(top = 6.dp)) {
                            MicroLabel(stringResource(R.string.wizard_accommodation))
                            Box(Modifier.padding(top = 7.dp)) {
                                SegmentedControl(
                                    options = Accommodation.entries,
                                    selected = accommodation,
                                    label = { accommodationLabel(it) },
                                    onSelect = { accommodation = it },
                                )
                            }
                        }
                    }

                    1 -> TripDatesPicker(
                        nightsText = nightsText,
                        onNightsText = { nightsText = it },
                        start = start,
                        onStart = { startDay = it.toEpochDay() },
                        today = today,
                    )

                    else -> {
                        EmptyListToggle(empty) { empty = !empty }
                        if (!empty) {
                            MicroLabel(stringResource(R.string.wizard_activities))
                            ActivityChips(
                                options = activities.map { it.id to it.name },
                                selected = activityIds.toSet(),
                                onToggle = { id ->
                                    activityIds = if (id in activityIds) activityIds - id else activityIds + id
                                },
                            )
                        }
                        GroupPreview(
                            preview = if (empty) {
                                emptyList()
                            } else {
                                TripComposer.preview(
                                    TripComposer.answers(accommodation, nights, activityIds, activities),
                                    entries,
                                    catalog,
                                )
                            },
                            activities = activities,
                        )
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StowButton(
                    text = stringResource(R.string.wizard_back),
                    onClick = ::back,
                    style = ButtonStyle.GHOST,
                    modifier = Modifier.weight(1f),
                )
                StowButton(
                    text = when {
                        step < STEPS - 1 -> stringResource(R.string.wizard_next)
                        empty -> stringResource(R.string.wizard_create_empty)
                        else -> stringResource(R.string.wizard_compose)
                    },
                    onClick = { if (step < STEPS - 1) step++ else create() },
                    style = ButtonStyle.ACCENT,
                    enabled = when (step) {
                        0 -> TripFields.hasName(name, destination)
                        1 -> TripFields.nightsValid(nightsText)
                        else -> canSave && !working
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Prekidač "prazna lista": putovanje bez podrazumevanog sadržaja, sve se dodaje ručno. */
@Composable
private fun EmptyListToggle(on: Boolean, onToggle: () -> Unit) {
    val c = StowTheme.state
    Row(
        Modifier
            .fillMaxWidth()
            .clip(StowShapes.card)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, c.line, StowShapes.card)
            .clickable(onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.wizard_empty_list), style = MaterialTheme.typography.titleSmall)
            MicroLabel(stringResource(R.string.wizard_empty_list_note), Modifier.padding(top = 2.dp))
        }
        StateBox(status = if (on) PackStatus.PACKED else PackStatus.TO_PACK, kind = ItemKind.ITEM)
    }
}

/**
 * Čipovi aktivnosti poravnati na obe margine: svaki red se raširi do pune širine, pa
 * desna ivica nije nazubljena.
 */
@Composable
private fun ActivityChips(
    options: List<Pair<Long, String>>,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
) {
    val c = StowTheme.state
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (id, label) ->
            val on = id in selected
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = if (on) c.accent else c.ink2,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .clip(StowShapes.pill)
                    .background(if (on) c.accentSoft else MaterialTheme.colorScheme.surface)
                    .border(1.dp, if (on) c.accent else c.line2, StowShapes.pill)
                    .clickable { onToggle(id) }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
            )
        }
    }
}

/** Šta ide na listu, po grupama: ista funkcija koja i pravi listu. */
@Composable
private fun GroupPreview(
    preview: List<TripComposer.GroupPreview>,
    activities: List<rs.lausevic.stow.data.db.ActivityEntity>,
) {
    val c = StowTheme.state
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(StowShapes.card)
            .background(c.accentSoft)
            .border(1.dp, c.accent, StowShapes.card)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MicroLabel(stringResource(R.string.wizard_rules_preview), color = c.accent)
        if (preview.isEmpty()) {
            Text(
                stringResource(R.string.wizard_empty_preview),
                style = MaterialTheme.typography.bodySmall,
                color = c.ink2,
            )
        }
        preview.forEach { row ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = groupName(row.group, activities),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.ink,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = pluralStringResource(R.plurals.items_count, row.count, row.count),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.ink2,
                )
            }
        }
        Text(
            stringResource(R.string.wizard_preview_note),
            style = MaterialTheme.typography.bodySmall,
            color = c.muted,
        )
    }
}

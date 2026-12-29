// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import rs.lausevic.stow.AppContainer
import rs.lausevic.stow.R
import rs.lausevic.stow.data.Settings
import rs.lausevic.stow.data.db.TripItemEntity
import rs.lausevic.stow.data.model.GroupBy
import rs.lausevic.stow.data.model.ItemFilter
import rs.lausevic.stow.data.model.PackStatus
import rs.lausevic.stow.data.model.SectionPhase
import rs.lausevic.stow.data.model.TripMode
import rs.lausevic.stow.data.repo.TripRepository
import rs.lausevic.stow.domain.ReturnList
import rs.lausevic.stow.domain.TextMatching
import rs.lausevic.stow.domain.TripBack
import rs.lausevic.stow.domain.TripEdit
import rs.lausevic.stow.ui.components.ButtonStyle
import rs.lausevic.stow.ui.components.Choice
import rs.lausevic.stow.ui.components.ChoiceDialog
import androidx.compose.ui.res.pluralStringResource
import rs.lausevic.stow.ui.components.EmptyState
import rs.lausevic.stow.ui.components.FilterRow
import rs.lausevic.stow.ui.components.IconAction
import rs.lausevic.stow.ui.components.MicroLabel
import rs.lausevic.stow.ui.components.StowButton
import rs.lausevic.stow.ui.components.StowIcons
import rs.lausevic.stow.ui.components.StowScreen
import rs.lausevic.stow.ui.components.StowTopBar
import rs.lausevic.stow.ui.theme.StowShapes
import rs.lausevic.stow.ui.theme.StowTheme

@Composable
fun TripDetailScreen(
    container: AppContainer,
    tripId: Long,
    settings: Settings,
    onBack: () -> Unit,
    onFinish: () -> Unit,
    onTrashed: (Long) -> Unit,
    onOpenTrip: (Long) -> Unit,
) {
    val scope = rememberCoroutineScope()
    // Flow se pravi jednom po putovanju, ne pri svakoj rekompoziciji (svaki novi Flow je
    // nov upit nad bazom).
    val trip by remember(tripId) { container.trips.observeById(tripId) }.collectAsState(initial = null)
    val sections by remember(tripId) { container.trips.observeSections(tripId) }
        .collectAsState(initial = emptyList())
    val items by remember(tripId) { container.trips.observeItems(tripId) }
        .collectAsState(initial = emptyList())
    val travellers by remember { container.catalog.observeTravellers() }
        .collectAsState(initial = emptyList())
    val progress by remember(tripId) { container.trips.observeProgress(tripId) }
        .collectAsState(initial = null)

    var filter by rememberSaveable { mutableStateOf(ItemFilter.ALL) }
    var explaining by remember { mutableStateOf<TripItemEntity?>(null) }
    var counting by rememberSaveable { mutableStateOf<Long?>(null) }
    var exporting by rememberSaveable { mutableStateOf(false) }
    var options by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var copying by rememberSaveable { mutableStateOf(false) }
    // Preživi okretanje ekrana: list izmene je već zatvoren, pitanje o preračunu čeka.
    var pendingEdit by rememberSaveable { mutableStateOf<Triple<TripForm, Int, Int>?>(null) }
    val activities by remember { container.defaults.observeActivities() }.collectAsState(initial = emptyList())
    var searching by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var assigning by remember { mutableStateOf<TripItemEntity?>(null) }
    var reordering by rememberSaveable { mutableStateOf(false) }
    // "Nazad" prvo zatvara pretragu ili preuređivanje; tek onda napušta ekran.
    BackHandler(enabled = searching || reordering) {
        TripBack.close(TripBack.State(searching, reordering, query))?.let {
            searching = it.searching
            reordering = it.reordering
            query = it.query
        }
    }
    // Pogled se seje iz podešavanja, pa se dalje menja za ovo putovanje — podešavanje je
    // podrazumevana vrednost, ne zaključana.
    var grouping by remember(settings.defaultGrouping) { mutableStateOf(settings.defaultGrouping) }
    var message by remember { mutableStateOf<String?>(null) }

    val current = trip ?: return
    val returning = current.mode == TripMode.RETURNING
    // Pravilo količine se razrešava prema dužini putovanja — isto kao pri pravljenju.
    val nights = TripRepository.nightsBetween(current.startDate, current.endDate)

    // Povratak nema ni pretragu ni preuređivanje: upit koji ostane iz pakovanja bi
    // krio stavke i kvario imenilac, a polje za njega se u povratku ne vidi.
    LaunchedEffect(returning) {
        if (returning) {
            query = ""
            searching = false
            reordering = false
        }
    }

    val returnList = remember(items, sections) {
        val bySection = sections.associateBy { it.id }
        ReturnList.build(items) { bySection[it.tripSectionId]?.phase ?: SectionPhase.PACKING }
    }

    val visible = remember(items, returnList, filter, returning, query) {
        // Pretraga ide preko normalizovanog naziva, pa „punjac" nađe „punjač" — ista
        // normalizacija koju koristi i poklapanje sličnih u katalogu.
        val needle = TextMatching.normalize(query)
        fun matches(item: TripItemEntity) =
            needle.isEmpty() || TextMatching.normalize(item.title).contains(needle)

        if (returning) {
            ReturnList.Result(returnList.included.filter(::matches), returnList.notTaken.filter(::matches))
        } else {
            items.filter { item ->
                matches(item) && when (filter) {
                    ItemFilter.ALL -> true
                    ItemFilter.TO_BUY -> item.packStatus == PackStatus.TO_BUY
                    ItemFilter.TO_PACK -> item.packStatus == PackStatus.TO_PACK
                    ItemFilter.PACKED -> item.packStatus == PackStatus.PACKED
                }
            }.let { ReturnList.Result(it, emptyList()) }
        }
    }

    StowScreen(
        topBar = {
            if (returning) {
                ReturnModeBar(
                    title = current.name,
                    subtitle = stringResource(
                        R.string.trip_returned_progress,
                        returnList.included.count { it.isReturned },
                        returnList.included.size,
                    ),
                    onBack = onBack,
                    onExport = { exporting = true },
                    onToggleMode = {
                        scope.launch { container.trips.setMode(tripId, TripMode.PACKING) }
                    },
                    onMore = { options = true },
                )
            } else {
                StowTopBar(
                    title = current.name,
                    subtitle = stringResource(R.string.trip_mode_packing) + " · " +
                        stringResource(
                            R.string.trips_progress,
                            progress?.packed ?: 0,
                            progress?.trackable ?: 0,
                        ),
                    onBack = onBack,
                    actions = {
                        IconAction(
                            icon = StowIcons.Share,
                            description = stringResource(R.string.trip_export_pdf),
                            onClick = { exporting = true },
                        )
                        IconAction(
                            icon = StowIcons.SwapMode,
                            description = stringResource(R.string.trip_mode_toggle),
                            onClick = {
                                // Preuređivanje ne sme da preživi promenu režima —
                                // povratna lista ga nema, pa bi se vratilo neočekivano.
                                reordering = false
                                scope.launch { container.trips.setMode(tripId, TripMode.RETURNING) }
                            },
                        )
                    },
                )
            }
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            if (!returning) {
                if (reordering) {
                    // Traka režima stoji tu gde su inače filteri, a ne u zaglavlju:
                    // zaglavlje sa četiri ikone pojede naziv putovanja.
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MicroLabel(
                            stringResource(R.string.trip_reorder_hint),
                            Modifier.weight(1f),
                        )
                        StowButton(
                            text = stringResource(R.string.trip_reorder_done),
                            onClick = { reordering = false },
                            style = ButtonStyle.INK,
                        )
                    }
                } else {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            FilterRow(
                                options = ItemFilter.entries,
                                selected = filter,
                                label = { filterLabel(it) },
                                onSelect = { filter = it },
                            )
                        }
                        IconAction(
                            icon = StowIcons.Search,
                            description = stringResource(R.string.action_search),
                            onClick = {
                                searching = !searching
                                // Zatvaranje polja briše upit: skriveni filter koji i
                                // dalje krati listu je najgori mogući ishod.
                                if (!searching) query = ""
                            },
                            bordered = false,
                        )
                        IconAction(
                            icon = StowIcons.More,
                            description = stringResource(R.string.trip_view_options),
                            onClick = { options = true },
                            bordered = false,
                        )
                    }
                    if (searching) {
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            TripSearchField(query) { query = it }
                        }
                    }
                }
            }

            // `weight`, ne `fillMaxSize`: lista koja uzme svu visinu izgura donju traku
            // sa dugmadima van ekrana. Poruka lebdi unutar ovog okvira, pa staje **iznad**
            // dugmadi umesto preko njih.
            Box(Modifier.weight(1f)) {
                if (visible.included.isEmpty() && visible.notTaken.isEmpty()) {
                    // Prazna pretraga nije prazno putovanje: „nema ništa na listi" bi bilo
                    // netačno u trenutku kad lista ima trideset stavki a upit nijednu.
                    val filtered = query.isNotBlank() || filter != ItemFilter.ALL
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            title = stringResource(
                                if (returning && !filtered) R.string.return_empty_title
                                else if (filtered) R.string.trip_filter_empty_title
                                else R.string.trip_empty_title,
                            ),
                            body = stringResource(
                                if (returning && !filtered) R.string.return_empty_body
                                else if (query.isNotBlank()) R.string.trip_search_empty_body
                                else if (filtered) R.string.trip_filter_empty_body
                                else R.string.trip_empty_body,
                            ),
                            mark = if (returning) "↩" else "▤",
                        )
                    }
                } else {
                    TripItemList(
                        sections = sections,
                        included = visible.included,
                        notTaken = visible.notTaken,
                        returning = returning,
                        // Povratna lista je snimak: grupiše se po sekciji i ne preuređuje se.
                        grouping = if (returning) GroupBy.SECTION else grouping,
                        reordering = reordering && !returning,
                        travellers = travellers,
                        onToggle = { item ->
                            scope.launch { container.trips.toggle(item, returning) }
                        },
                        onExplain = { explaining = it },
                        onMarkToBuy = { item ->
                            scope.launch {
                                val next = if (item.packStatus == PackStatus.TO_BUY) {
                                    PackStatus.TO_PACK
                                } else {
                                    PackStatus.TO_BUY
                                }
                                container.trips.setStatus(item.id, next)
                            }
                        },
                        onAssign = { assigning = it },
                        onQuantity = { counting = it.id },
                        onReorder = { sectionId, orderedIds ->
                            scope.launch { container.trips.reorderItems(sectionId, orderedIds) }
                        },
                    )
                }

                message?.let { text ->
                    // Poruka se skloni sama. Tap je prečica, ne obaveza — nešto što se
                    // mora otpustiti da bi nestalo je posao, a ovo je samo potvrda.
                    LaunchedEffect(text) {
                        delay(3000)
                        message = null
                    }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        Column(
                            Modifier
                                .padding(16.dp)
                                .clip(StowShapes.card)
                                .background(StowTheme.state.ink)
                                .clickable { message = null }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                        ) {
                            Text(
                                text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StowTheme.state.onInk,
                            )
                        }
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (settings.sortCheckedToBottom && !returning) {
                    StowButton(
                        text = stringResource(R.string.trip_tidy),
                        onClick = { scope.launch { container.trips.tidy(tripId) } },
                        style = ButtonStyle.GHOST,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!returning && !reordering && grouping == GroupBy.SECTION) {
                    StowButton(
                        text = stringResource(R.string.trip_reorder),
                        onClick = {
                            // Preuređuje se cela sekcija: sa filterom ili upitom bi redni
                            // brojevi dobile samo vidljive stavke i pomešale se sa skrivenim.
                            filter = ItemFilter.ALL
                            query = ""
                            searching = false
                            reordering = true
                        },
                        style = ButtonStyle.GHOST,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!returning && !reordering) {
                    StowButton(
                        text = stringResource(R.string.trip_add_item),
                        onClick = { adding = true },
                        style = ButtonStyle.INK,
                        modifier = Modifier.weight(1f),
                    )
                }
                // Zatvoreno putovanje se ne zatvara ponovo: brojači zaboravljanja bi se
                // uvećali još jednom.
                if (returning && current.completedAt == null) {
                    StowButton(
                        text = stringResource(R.string.trip_finish),
                        onClick = onFinish,
                        style = ButtonStyle.INK,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    explaining?.let { item ->
        WhyIsThisHereSheet(item = item, activities = activities, onDismiss = { explaining = null })
    }


    items.firstOrNull { it.id == counting }?.let { item ->
        var suggested by remember(item.id, nights) { mutableStateOf<Int?>(null) }
        LaunchedEffect(item.id, nights) { suggested = container.trips.suggestedQuantity(item.id) }
        QuantitySheet(
            item = item,
            suggested = suggested,
            onStep = { delta -> scope.launch { container.trips.stepQuantity(item.id, delta) } },
            onReset = { scope.launch { container.trips.resetQuantity(item.id) } },
            onDismiss = { counting = null },
        )
    }

    if (adding) {
        TripAddSheet(
            container = container,
            tripId = tripId,
            sections = sections,
            nights = nights,
            onAdded = { message = it },
            onDismiss = { adding = false },
        )
    }
    val archivedText = stringResource(R.string.trip_archived_done)
    val unarchivedText = stringResource(R.string.trip_unarchived_done)
    if (options) {
        TripOptionsSheet(
            grouping = if (returning) null else grouping,
            onGrouping = { grouping = it },
            actions = buildList {
                add(TripAction(stringResource(R.string.trip_edit)) { options = false; editing = true })
                add(TripAction(stringResource(R.string.trip_copy)) { options = false; copying = true })
                if (current.isArchived) {
                    add(
                        TripAction(stringResource(R.string.trip_unarchive)) {
                            options = false
                            scope.launch { container.trips.setArchived(tripId, false) }
                            message = unarchivedText
                        },
                    )
                } else {
                    add(
                        TripAction(stringResource(R.string.trip_archive)) {
                            options = false
                            scope.launch { container.trips.setArchived(tripId, true) }
                            message = archivedText
                        },
                    )
                }
                add(
                    TripAction(stringResource(R.string.trip_trash)) {
                        options = false
                        scope.launch {
                            container.trips.moveToTrash(tripId)
                            onTrashed(tripId)
                        }
                    },
                )
            },
            onDismiss = { options = false },
        )
    }

    if (editing) {
        TripFormSheet(
            trip = current,
            copy = false,
            onSave = { form ->
                editing = false
                scope.launch {
                    val changes = container.trips.recalculationFor(tripId, form.startDate, form.endDate)
                    if (changes.isEmpty()) {
                        container.trips.editTrip(
                            tripId, form.name, form.destination, form.startDate, form.endDate,
                            TripEdit.Recalculation.NONE,
                        )
                    } else {
                        pendingEdit = Triple(form, changes.count { !it.manual }, changes.count { it.manual })
                    }
                }
            },
            onDismiss = { editing = false },
        )
    }

    pendingEdit?.let { (form, automatic, manual) ->
        fun finish(recalculate: TripEdit.Recalculation) {
            pendingEdit = null
            scope.launch {
                container.trips.editTrip(
                    tripId, form.name, form.destination, form.startDate, form.endDate, recalculate,
                )
            }
        }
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
                    add(Choice(stringResource(label), ButtonStyle.INK) { finish(TripEdit.Recalculation.AUTOMATIC) })
                }
                if (manual > 0) {
                    val label = if (automatic > 0) R.string.recalc_all else R.string.recalc_replace_manual
                    add(Choice(stringResource(label), ButtonStyle.GHOST) { finish(TripEdit.Recalculation.ALL) })
                }
                add(Choice(stringResource(R.string.recalc_no), ButtonStyle.GHOST) { finish(TripEdit.Recalculation.NONE) })
            },
            // Izmena je već potvrđena; ostaje samo izbor za količine, pa dodir van ne odlučuje.
            onDismiss = {},
        )
    }

    if (copying) {
        TripFormSheet(
            trip = current,
            copy = true,
            onSave = { form ->
                copying = false
                scope.launch {
                    val id = container.trips.createFromTrip(
                        tripId, form.name, form.destination, form.startDate, form.endDate,
                    )
                    onOpenTrip(id)
                }
            },
            onDismiss = { copying = false },
        )
    }

    assigning?.let { item ->
        AssignTravellerSheet(
            travellers = travellers,
            selectedId = item.assigneeId,
            onPick = { travellerId ->
                scope.launch { container.trips.assignItem(item.id, travellerId) }
                assigning = null
            },
            onDismiss = { assigning = null },
        )
    }

    if (exporting) {
        ExportSheet(
            container = container,
            trip = current,
            travellers = travellers,
            returning = returning,
            onDismiss = { exporting = false },
            onMessage = { message = it },
        )
    }

}

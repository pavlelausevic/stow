// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.screens

import rs.lausevic.stow.ui.components.groupInset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import rs.lausevic.stow.AppContainer
import rs.lausevic.stow.R
import rs.lausevic.stow.data.db.ActivityEntity
import rs.lausevic.stow.data.db.CatalogItemEntity
import rs.lausevic.stow.data.db.DefaultEntryEntity
import rs.lausevic.stow.data.model.Accommodation
import rs.lausevic.stow.data.model.ItemKind
import rs.lausevic.stow.data.model.PackStatus
import rs.lausevic.stow.domain.DefaultContent
import rs.lausevic.stow.domain.DefaultGroup
import rs.lausevic.stow.domain.TextMatching
import rs.lausevic.stow.ui.components.ButtonStyle
import rs.lausevic.stow.ui.components.Choice
import rs.lausevic.stow.ui.components.ChoiceDialog
import rs.lausevic.stow.ui.components.EmptyState
import rs.lausevic.stow.ui.components.IconAction
import rs.lausevic.stow.ui.components.ItemGroup
import rs.lausevic.stow.ui.components.MicroLabel
import rs.lausevic.stow.ui.components.RowDivider
import rs.lausevic.stow.ui.components.SectionHeader
import rs.lausevic.stow.ui.components.StateBox
import rs.lausevic.stow.ui.components.StowButton
import rs.lausevic.stow.ui.components.StowIcons
import rs.lausevic.stow.ui.components.StowScreen
import rs.lausevic.stow.ui.components.StowSheet
import rs.lausevic.stow.ui.components.StowTextField
import rs.lausevic.stow.ui.components.StowTopBar
import rs.lausevic.stow.ui.theme.StowTheme

/** Stavke jedne grupe, redom; samo aktivne stavke kataloga (arhivirana ne ide na putovanje). */
private fun membersOf(
    group: DefaultGroup,
    entries: List<DefaultEntryEntity>,
    catalog: Map<Long, CatalogItemEntity>,
): List<CatalogItemEntity> =
    entries
        .filter { DefaultGroup.of(it.groupKey, it.activityId) == group }
        .sortedBy { it.sortOrder }
        .mapNotNull { catalog[it.catalogItemId]?.takeUnless(CatalogItemEntity::isArchived) }

/**
 * Podrazumevani sadržaj: šta čarobnjak stavlja na novo putovanje. Grupe su uvek,
 * smeštaj, dužina i aktivnosti; dodir otvara grupu.
 */
@Composable
fun DefaultsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenGroup: (DefaultGroup) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val activities by remember { container.defaults.observeActivities() }.collectAsState(initial = emptyList())
    val entries by remember { container.defaults.observeEntries() }.collectAsState(initial = emptyList())
    val catalog by remember { container.catalog.observeAll() }.collectAsState(initial = emptyList())
    val byId = remember(catalog) { catalog.associateBy { it.id } }
    var naming by rememberSaveable { mutableStateOf(false) }

    @Composable
    fun GroupRow(group: DefaultGroup, note: String? = null) {
        val count = membersOf(group, entries, byId).size
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onOpenGroup(group) }
                .groupInset()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    groupName(group, activities),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (note != null) MicroLabel(note, Modifier.padding(top = 2.dp))
            }
            MicroLabel(pluralStringResource(R.plurals.items_count, count, count), color = StowTheme.state.ink2)
            Icon(StowIcons.Chevron, null, tint = StowTheme.state.ink2, modifier = Modifier.size(18.dp))
        }
    }

    StowScreen(
        topBar = {
            StowTopBar(
                title = stringResource(R.string.settings_defaults),
                subtitle = stringResource(R.string.defaults_subtitle),
                onBack = onBack,
            )
        },
    ) {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item {
                ItemGroup { GroupRow(DefaultGroup.Always, stringResource(R.string.defaults_always_note)) }
            }
            item { SectionHeader(stringResource(R.string.defaults_group_stay)) }
            item {
                ItemGroup {
                    Accommodation.entries.forEachIndexed { index, accommodation ->
                        if (index > 0) RowDivider()
                        GroupRow(DefaultGroup.Stay(accommodation))
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.defaults_group_length)) }
            item {
                ItemGroup {
                    DefaultContent.NIGHT_STEPS.forEachIndexed { index, min ->
                        if (index > 0) RowDivider()
                        GroupRow(DefaultGroup.Nights(min))
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.defaults_group_activities), counter = activities.size.toString()) }
            item {
                ItemGroup {
                    activities.forEachIndexed { index, activity ->
                        if (index > 0) RowDivider()
                        GroupRow(DefaultGroup.Activity(activity.id))
                    }
                }
            }
            item {
                StowButton(
                    text = stringResource(R.string.defaults_add_activity),
                    onClick = { naming = true },
                    style = ButtonStyle.GHOST,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                )
            }
        }
    }

    if (naming) {
        NameSheet(
            title = stringResource(R.string.defaults_add_activity),
            initial = "",
            onSave = { name ->
                naming = false
                scope.launch {
                    val id = container.defaults.addActivity(name)
                    onOpenGroup(DefaultGroup.Activity(id))
                }
            },
            onDismiss = { naming = false },
        )
    }
}

/** Jedna grupa: njene stavke, pa "Izaberi stavke" iz celog kataloga. Aktivnost se i preimenuje. */
@Composable
fun DefaultGroupScreen(
    container: AppContainer,
    group: DefaultGroup,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val activities by remember { container.defaults.observeActivities() }.collectAsState(initial = null)
    val entries by remember { container.defaults.observeEntries() }.collectAsState(initial = emptyList())
    val catalog by remember { container.catalog.observeAll() }.collectAsState(initial = emptyList())
    val byId = remember(catalog) { catalog.associateBy { it.id } }
    val members = membersOf(group, entries, byId)
    var picking by rememberSaveable { mutableStateOf(false) }
    var activityMenu by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val savedText = stringResource(R.string.defaults_saved)

    val activity: ActivityEntity? = (group as? DefaultGroup.Activity)?.let { g ->
        activities?.firstOrNull { it.id == g.activityId }
    }
    // Obrisana aktivnost (ili ona koje još nema posle uvoza) nema šta da prikaže.
    if (group is DefaultGroup.Activity && activities != null && activity == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    StowScreen(
        topBar = {
            StowTopBar(
                title = groupName(group, activities.orEmpty()),
                subtitle = pluralStringResource(R.plurals.items_count, members.size, members.size),
                onBack = onBack,
                actions = if (activity != null) {
                    {
                        IconAction(
                            icon = StowIcons.More,
                            description = stringResource(R.string.defaults_rename),
                            onClick = { activityMenu = true },
                        )
                    }
                } else {
                    null
                },
            )
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                if (members.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            title = stringResource(R.string.defaults_items_empty_title),
                            body = stringResource(R.string.defaults_items_empty_body),
                        )
                    }
                } else {
                    LazyColumn(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                    ) {
                        item {
                            ItemGroup {
                                members.forEachIndexed { index, item ->
                                    if (index > 0) RowDivider()
                                    CatalogLine(item, Modifier.groupInset())
                                }
                            }
                        }
                    }
                }
                message?.let { text ->
                    LaunchedEffect(text) {
                        delay(2500)
                        message = null
                    }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        Text(
                            text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = StowTheme.state.onInk,
                            modifier = Modifier
                                .padding(16.dp)
                                .clip(rs.lausevic.stow.ui.theme.StowShapes.card)
                                .background(StowTheme.state.ink)
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                        )
                    }
                }
            }
            StowButton(
                text = stringResource(R.string.defaults_pick),
                onClick = { picking = true },
                style = ButtonStyle.INK,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            )
        }
    }

    if (picking) {
        CatalogPickerSheet(
            catalog = catalog.filterNot { it.isArchived },
            initial = members.map { it.id }.toSet(),
            onSave = { chosen ->
                picking = false
                // Redosled: postojeće ostaju gde su, nove idu na kraj, azbučnim redom.
                // Arhivirana stavka se ne bira i ne prikazuje, ali ostaje u grupi: vraća se
                // sa vraćanjem iz arhive.
                val archivedMembers = entries
                    .filter { DefaultGroup.of(it.groupKey, it.activityId) == group }
                    .map { it.catalogItemId }
                    .filter { byId[it]?.isArchived == true }
                val ordered = members.map { it.id }.filter { it in chosen } +
                    catalog.filter { it.id in chosen && it.id !in members.map { m -> m.id } }
                        .sortedBy { it.name.lowercase() }.map { it.id } +
                    archivedMembers
                scope.launch {
                    container.defaults.setGroupItems(group, ordered)
                    message = savedText
                }
            },
            onDismiss = { picking = false },
        )
    }

    if (activityMenu && activity != null) {
        StowSheet(onDismiss = { activityMenu = false }) {
            Text(
                activity.name,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            StowButton(
                text = stringResource(R.string.defaults_rename),
                onClick = { activityMenu = false; renaming = true },
                style = ButtonStyle.INK,
                modifier = Modifier.fillMaxWidth(),
            )
            // Seed aktivnost bi sledeći seed vratio, pa se samo preimenuje.
            if (activity.seedKey == null) {
                StowButton(
                    text = stringResource(R.string.defaults_delete_activity),
                    onClick = { activityMenu = false; deleting = true },
                    style = ButtonStyle.GHOST,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (renaming && activity != null) {
        NameSheet(
            title = stringResource(R.string.defaults_rename),
            initial = activity.name,
            onSave = { name ->
                renaming = false
                scope.launch { container.defaults.renameActivity(activity, name) }
            },
            onDismiss = { renaming = false },
        )
    }

    if (deleting && activity != null) {
        ChoiceDialog(
            title = stringResource(R.string.defaults_delete_activity_confirm, activity.name),
            choices = listOf(
                Choice(stringResource(R.string.defaults_delete_activity), ButtonStyle.INK) {
                    deleting = false
                    scope.launch { container.defaults.deleteActivity(activity) }
                },
                Choice(stringResource(R.string.action_cancel), ButtonStyle.GHOST) { deleting = false },
            ),
            onDismiss = { deleting = false },
        )
    }
}

@Composable
private fun CatalogLine(item: CatalogItemEntity, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            item.defaultSection?.let { MicroLabel(it, Modifier.padding(top = 2.dp)) }
        }
    }
}

/**
 * Izbor stavki grupe iz CELOG kataloga, i onih koje je korisnik sam dodao. Kvačice se
 * menjaju u listu, a primenjuju na Sačuvaj; zatvaranje sa izmenom pita.
 */
@Composable
private fun CatalogPickerSheet(
    catalog: List<CatalogItemEntity>,
    initial: Set<Long>,
    onSave: (Set<Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    var chosen by remember { mutableStateOf(initial) }
    var query by rememberSaveable { mutableStateOf("") }
    val needle = TextMatching.normalize(query)
    // Azbučno i stabilno: štikliranje ne pomera red pod prstom.
    val visible = remember(catalog, needle) {
        catalog
            .filter { needle.isEmpty() || it.normalizedName.contains(needle) }
            .sortedBy { it.name.lowercase() }
    }
    StowSheet(
        onDismiss = onDismiss,
        imeAware = true,
        dirty = chosen != initial,
        onSave = { onSave(chosen) },
    ) {
        Text(
            stringResource(R.string.defaults_pick),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        StowTextField(
            label = stringResource(R.string.defaults_search),
            value = query,
            onValueChange = { query = it },
        )
        LazyColumn(Modifier.fillMaxWidth().height(380.dp)) {
            items(visible, key = { it.id }) { item ->
                val on = item.id in chosen
                CatalogLine(
                    item,
                    Modifier.clickable { chosen = if (on) chosen - item.id else chosen + item.id },
                ) {
                    StateBox(status = if (on) PackStatus.PACKED else PackStatus.TO_PACK, kind = ItemKind.ITEM)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StowButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                style = ButtonStyle.GHOST,
                modifier = Modifier.weight(1f),
            )
            StowButton(
                text = stringResource(R.string.action_save),
                onClick = { onSave(chosen) },
                style = ButtonStyle.INK,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Unos jednog naziva (nova aktivnost, preimenovanje). */
@Composable
private fun NameSheet(title: String, initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val canSave = name.isNotBlank()
    StowSheet(
        onDismiss = onDismiss,
        imeAware = true,
        dirty = name != initial,
        onSave = if (canSave) ({ onSave(name) }) else null,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        StowTextField(
            label = stringResource(R.string.defaults_activity_name),
            value = name,
            onValueChange = { name = it },
            autoFocus = initial.isEmpty(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StowButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                style = ButtonStyle.GHOST,
                modifier = Modifier.weight(1f),
            )
            StowButton(
                text = stringResource(R.string.action_save),
                onClick = { onSave(name) },
                enabled = canSave,
                style = ButtonStyle.INK,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

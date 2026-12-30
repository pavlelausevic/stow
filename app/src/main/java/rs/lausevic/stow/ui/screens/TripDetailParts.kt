// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.screens

import rs.lausevic.stow.data.model.Labels
import rs.lausevic.stow.data.model.Bag
import rs.lausevic.stow.ui.components.groupInset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import rs.lausevic.stow.ui.components.StowSheet
import rs.lausevic.stow.ui.components.StowTextField
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import rs.lausevic.stow.data.db.TravellerEntity
import rs.lausevic.stow.data.model.GroupBy
import rs.lausevic.stow.domain.TripEdit
import rs.lausevic.stow.ui.components.ButtonStyle
import rs.lausevic.stow.ui.components.ItemGroup
import rs.lausevic.stow.ui.components.RowDivider
import rs.lausevic.stow.ui.components.SegmentedControl
import rs.lausevic.stow.ui.components.TravellerChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import rs.lausevic.stow.R
import rs.lausevic.stow.data.db.TripItemEntity
import rs.lausevic.stow.ui.components.IconAction
import rs.lausevic.stow.ui.components.MicroLabel
import rs.lausevic.stow.ui.components.StowButton
import rs.lausevic.stow.ui.components.StowIcons
import rs.lausevic.stow.ui.theme.StowShapes
import rs.lausevic.stow.ui.theme.StowTheme

/** Ploča režima povratka: inverzija vrednosti, pa dijagonalna traka koja se meko završava. */
@Composable
internal fun ReturnModeBar(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onToggleMode: () -> Unit,
    onMore: () -> Unit,
) {
    val c = StowTheme.state
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .clip(StowShapes.panel)
                .background(c.ink)
                .padding(start = 6.dp, end = 10.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAction(
                icon = StowIcons.Back,
                description = stringResource(R.string.action_back),
                onClick = onBack,
                bordered = false,
                tint = c.onInk,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = c.onInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                MicroLabel(subtitle, Modifier.padding(top = 3.dp), color = c.onInk.copy(alpha = 0.75f))
            }
            IconAction(
                icon = StowIcons.Share,
                description = stringResource(R.string.trip_export_pdf),
                onClick = onExport,
                bordered = false,
                tint = c.onInk,
            )
            IconAction(
                icon = StowIcons.SwapMode,
                description = stringResource(R.string.trip_mode_toggle),
                onClick = onToggleMode,
                bordered = false,
                tint = c.onInk,
            )
            IconAction(
                icon = StowIcons.More,
                description = stringResource(R.string.trip_menu_trip),
                onClick = onMore,
                bordered = false,
                tint = c.onInk,
            )
        }
        HazardStripe()
    }
}

/**
 * Dijagonalna traka ispod ploče režima. Signal koji preživljava sive tonove i daltonizam,
 * a krajevi su joj zaobljeni kao i sve ostalo.
 */
@Composable
private fun HazardStripe() {
    val c = StowTheme.state
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .height(9.dp)
            .clip(StowShapes.panel)
            .background(c.paper),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(28) {
            Box(
                Modifier
                    .weight(1f)
                    .height(9.dp)
                    .clip(StowShapes.pill)
                    .background(c.ink),
            )
        }
    }
}


@Composable
internal fun WhyIsThisHereSheet(
    item: TripItemEntity,
    activities: List<rs.lausevic.stow.data.db.ActivityEntity>,
    onDismiss: () -> Unit,
) {
    val c = StowTheme.state
    StowSheet(onDismiss = onDismiss, spacing = 11.dp) {
        Text(stringResource(R.string.why_title), style = MaterialTheme.typography.headlineSmall)
        if (item.ruleId != null) {
            Text(
                text = stringResource(R.string.why_body, item.title),
                style = MaterialTheme.typography.bodyMedium,
                color = c.ink2,
            )
        }
        Text(
            text = ruleSentence(item.ruleId, activities),
            style = MaterialTheme.typography.bodyMedium,
            color = c.ink,
            modifier = Modifier
                .fillMaxWidth()
                .clip(StowShapes.field)
                .background(c.accentSoft)
                .padding(12.dp),
        )
        if (item.ruleId != null) {
            Text(
                text = stringResource(R.string.why_change),
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
            )
        }
        StowButton(
            text = stringResource(R.string.action_ok),
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Ručna količina jedne stavke. Svaki dodir se odmah upisuje; "Vrati na predloženo" radi
 * samo dok je broj ručni.
 */
@Composable
internal fun QuantitySheet(
    item: TripItemEntity,
    suggested: Int?,
    onStep: (Int) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = StowTheme.state
    StowSheet(onDismiss = onDismiss, spacing = 14.dp) {
        Text(
            item.title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StowButton(
                text = "−",
                onClick = { onStep(-1) },
                style = ButtonStyle.GHOST,
                modifier = Modifier.weight(1f),
            )
            Text(
                (item.quantityCount ?: TripEdit.NO_NUMBER).toString(),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            StowButton(
                text = "+",
                onClick = { onStep(1) },
                style = ButtonStyle.GHOST,
                modifier = Modifier.weight(1f),
            )
        }
        val note = listOfNotNull(
            if (item.quantityManual) stringResource(R.string.quantity_manual) else null,
            suggested?.let { stringResource(R.string.quantity_suggested, it) },
        )
        // Red i dugme stoje uvek (dugme sivo dok broj nije ručni): list je vezan za dno, pa bi
        // njihovo pojavljivanje posle prvog dodira pomerilo "+" ispod prsta.
        MicroLabel(
            note.joinToString(" · ").ifEmpty { " " },
            Modifier.align(Alignment.CenterHorizontally),
            color = c.muted,
        )
        StowButton(
            text = stringResource(R.string.quantity_reset),
            onClick = onReset,
            style = ButtonStyle.GHOST,
            enabled = item.quantityManual,
            modifier = Modifier.fillMaxWidth(),
        )
        StowButton(
            text = stringResource(R.string.action_ok),
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Radnja nad putovanjem u listu opcija. */
internal data class TripAction(val label: String, val onClick: () -> Unit)

/**
 * Opcije putovanja: kako se lista grupiše (samo pri pakovanju) i radnje nad samim
 * putovanjem (izmena, kopija, arhiva, kanta). Stoji do filtera, a ne kao još jedna
 * ikona u zaglavlju.
 */
@Composable
internal fun TripOptionsSheet(
    grouping: GroupBy?,
    onGrouping: (GroupBy) -> Unit,
    actions: List<TripAction>,
    onDismiss: () -> Unit,
) {
    val c = StowTheme.state
    StowSheet(onDismiss = onDismiss, spacing = 14.dp) {
        Text(
            stringResource(R.string.trip_menu_trip),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )

        if (grouping != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MicroLabel(stringResource(R.string.trip_grouping))
                SegmentedControl(
                    options = GroupBy.entries,
                    selected = grouping,
                    label = {
                        when (it) {
                            GroupBy.SECTION -> stringResource(R.string.group_by_section)
                            GroupBy.BAG -> stringResource(R.string.group_by_bag)
                            GroupBy.TRAVELLER -> stringResource(R.string.group_by_traveller)
                        }
                    },
                    onSelect = onGrouping,
                )
            }
            // Redni broj stavke je po sekciji, pa dugmeta „Preuredi" u donjoj traci nema
            // dok se gleda po torbi ili putniku. Rečenica stoji ovde da nestanak ne
            // izgleda kao kvar.
            if (grouping != GroupBy.SECTION) {
                MicroLabel(stringResource(R.string.trip_reorder_only_sections), color = c.muted)
            }
        }

        ActionRows(actions)
    }
}

/** Meni radnji nad jednom stvari (putovanje, stavka): naslov i redovi. */
@Composable
internal fun ActionSheet(title: String, actions: List<TripAction>, onDismiss: () -> Unit) {
    StowSheet(onDismiss = onDismiss, spacing = 14.dp) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        ActionRows(actions)
    }
}

@Composable
private fun ActionRows(actions: List<TripAction>) {
    val c = StowTheme.state
    ItemGroup {
        actions.forEachIndexed { index, action ->
            if (index > 0) RowDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = action.onClick)
                    .groupInset()
                    .padding(vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(action.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Icon(StowIcons.Chevron, null, tint = c.ink2, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Torba jedne stavke; isti izgled kao dodela putnika. */
@Composable
internal fun BagSheet(selected: Bag, onPick: (Bag) -> Unit, onDismiss: () -> Unit) {
    val c = StowTheme.state
    StowSheet(onDismiss = onDismiss, spacing = 12.dp) {
        Text(stringResource(R.string.item_change_bag), style = MaterialTheme.typography.headlineSmall)
        ItemGroup {
            Bag.entries.forEachIndexed { index, bag ->
                if (index > 0) RowDivider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPick(bag) }
                        .groupInset()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(Labels.bag(bag)),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected == bag) {
                        Icon(StowIcons.Check, null, tint = c.ink, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

/**
 * Dodela putnika jednoj stavci. „Zajedničko" je prva stavka, ne izostavljena — ono je
 * rukom izabrano stanje; nova stavka dobija „Ja".
 */
@Composable
internal fun AssignTravellerSheet(
    travellers: List<TravellerEntity>,
    selectedId: Long?,
    onPick: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    StowSheet(onDismiss = onDismiss, spacing = 12.dp) {
        Text(
            stringResource(R.string.trip_assign),
            style = MaterialTheme.typography.headlineSmall,
        )
        ItemGroup {
            AssignRow(
                name = null,
                selected = selectedId == null,
                onClick = { onPick(null) },
            )
            travellers.forEach { traveller ->
                RowDivider()
                AssignRow(
                    name = traveller.name,
                    selected = selectedId == traveller.id,
                    onClick = { onPick(traveller.id) },
                )
            }
        }
    }
}

@Composable
private fun AssignRow(name: String?, selected: Boolean, onClick: () -> Unit) {
    val c = StowTheme.state
    val label = name ?: stringResource(R.string.traveller_shared)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .groupInset()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TravellerChip(name)
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        if (selected) {
            Icon(
                imageVector = StowIcons.Check,
                contentDescription = null,
                tint = c.ink,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * Polje za pretragu unutar putovanja.
 *
 * Otvara se na ikonu i odmah traži fokus — polje koje se pojavi pa čeka još jedan dodir
 * je dva dodira za jednu nameru. Filtriranje radi ekran; ovo je samo unos.
 */
@Composable
internal fun TripSearchField(value: String, onValueChange: (String) -> Unit) {
    StowTextField(
        label = stringResource(R.string.trip_search_hint),
        value = value,
        onValueChange = onValueChange,
        autoFocus = true,
    )
}

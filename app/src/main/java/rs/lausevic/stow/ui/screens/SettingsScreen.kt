// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.screens

import rs.lausevic.stow.ui.components.groupInset
import android.content.ActivityNotFoundException
import android.os.Build
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import rs.lausevic.stow.ui.components.TravellerChip
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rs.lausevic.stow.AppContainer
import rs.lausevic.stow.BuildConfig
import rs.lausevic.stow.R
import rs.lausevic.stow.data.LanguageChoice
import rs.lausevic.stow.data.Settings
import rs.lausevic.stow.data.model.GroupBy
import rs.lausevic.stow.data.repo.TransferRepository
import rs.lausevic.stow.ui.components.BottomDestination
import rs.lausevic.stow.ui.components.ItemGroup
import rs.lausevic.stow.ui.components.MicroLabel
import rs.lausevic.stow.ui.components.Pill
import rs.lausevic.stow.ui.components.RowDivider
import rs.lausevic.stow.ui.components.SectionHeader
import rs.lausevic.stow.ui.components.SegmentedControl
import rs.lausevic.stow.ui.components.StateBox
import rs.lausevic.stow.ui.components.StowBottomBar
import rs.lausevic.stow.ui.components.StowIcons
import rs.lausevic.stow.ui.components.StowScreen
import rs.lausevic.stow.ui.components.StowTopBar
import rs.lausevic.stow.data.model.ItemKind
import rs.lausevic.stow.data.model.PackStatus
import rs.lausevic.stow.ui.theme.StowTheme
import rs.lausevic.stow.ui.theme.ThemeChoice

/** Adresa repoa stoji na jednom mestu — koristi je i README i ovaj ekran. */
const val SOURCE_URL = "https://github.com/pavlelausevic/stow"

@Composable
fun SettingsScreen(
    container: AppContainer,
    settings: Settings,
    destinations: List<BottomDestination>,
    route: String,
    onSelectTab: (BottomDestination) -> Unit,
    onOpenLicences: () -> Unit,
    onOpenDefaults: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }

    // Tekstovi se razrešavaju PRI KOMPOZICIJI, ne u trenutku poziva: `context.getString`
    // iz povratnog poziva ne prati promenu konfiguracije, pa bi posle promene jezika
    // vratio poruku na starom.
    val exportedText = stringResource(R.string.export_data_done)
    val exportFailedText = stringResource(R.string.export_failed, "")
    val importFailedText = stringResource(R.string.import_failed, "")
    val badFormatText = stringResource(R.string.import_bad_format)
    val noBrowserText = stringResource(R.string.settings_no_browser)
    val importedFormat = stringResource(R.string.import_done)
    val badVersionFormat = stringResource(R.string.import_bad_version, 0)
    val travellersLockedText = stringResource(R.string.settings_travellers_locked)
    val travellers by remember { container.catalog.observeTravellers() }.collectAsState(initial = emptyList())

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val text = container.transfer.export()
                withContext(Dispatchers.IO) {
                    // "wt": samo "w" kod nekih provajdera ne skraćuje postojeći fajl.
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
                        ?: error(uri.toString())
                }
            }.onSuccess { message = exportedText }
                .onFailure { message = exportFailedText + " " + it.message.orEmpty() }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("empty")
                }
                // Kopija sa telefona na drugom jeziku donosi i nazive na tom jeziku; ono što
                // korisnik nije menjao odmah se vraća na jezik aplikacije.
                container.transfer.import(text).also { container.seed.relocalise() }
            }.onSuccess { result ->
                message = importedFormat.format(result.added, result.updated)
            }.onFailure { error ->
                message = when (error) {
                    is TransferRepository.TooNew ->
                        badVersionFormat.replaceFirst("0", error.schema.toString())
                    is TransferRepository.BadFormat -> badFormatText
                    else -> importFailedText + " " + error.message.orEmpty()
                }
            }
        }
    }

    StowScreen(
        topBar = {
            StowTopBar(
                title = stringResource(R.string.settings_title),
                subtitle = stringResource(
                    R.string.settings_version,
                    BuildConfig.VERSION_NAME,
                    BuildConfig.VERSION_CODE,
                ),
            )
        },
        bottomBar = { StowBottomBar(destinations, route, onSelectTab) },
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // Ono što se menja često stoji gore: šta ide na putovanje, pa ko putuje.
            item { SectionHeader(stringResource(R.string.settings_group_lists)) }
            item {
                ItemGroup {
                    SettingRow(
                        title = stringResource(R.string.settings_defaults),
                        note = stringResource(R.string.settings_defaults_note),
                        onClick = onOpenDefaults,
                    ) { Icon(StowIcons.Chevron, null, tint = StowTheme.state.ink2, modifier = Modifier.size(20.dp)) }
                }
            }

            item { SectionHeader(stringResource(R.string.settings_group_travellers)) }
            item {
                ItemGroup {
                    travellers.forEachIndexed { index, traveller ->
                        if (index > 0) RowDivider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .groupInset()
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(11.dp),
                        ) {
                            TravellerChip(traveller.name)
                            Text(traveller.name, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                    RowDivider()
                    // Zaključano: na dodir kaže zašto, umesto da ćuti.
                    SettingRow(
                        title = stringResource(R.string.settings_add_traveller),
                        muted = true,
                        onClick = { message = travellersLockedText },
                    ) { Pill(stringResource(R.string.settings_soon)) }
                }
            }

            item { SectionHeader(stringResource(R.string.settings_group_display)) }
            item {
                ItemGroup {
                    Column(Modifier.groupInset().padding(vertical = 10.dp)) {
                        MicroLabel(stringResource(R.string.settings_language))
                        Column(Modifier.padding(top = 7.dp)) {
                            SegmentedControl(
                                options = LanguageChoice.entries,
                                selected = settings.language,
                                label = {
                                    when (it) {
                                        LanguageChoice.SYSTEM -> stringResource(R.string.settings_language_system)
                                        LanguageChoice.SERBIAN -> stringResource(R.string.settings_language_serbian)
                                        LanguageChoice.ENGLISH -> stringResource(R.string.settings_language_english)
                                    }
                                },
                                onSelect = { scope.launch { container.settings.setLanguage(it) } },
                            )
                        }
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            MicroLabel(
                                stringResource(R.string.settings_language_note_old),
                                Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                    RowDivider()
                    SettingRow(stringResource(R.string.settings_theme)) {
                        Pill(
                            when (settings.theme) {
                                ThemeChoice.SYSTEM -> stringResource(R.string.settings_theme_system)
                                ThemeChoice.LIGHT -> stringResource(R.string.settings_theme_light)
                                ThemeChoice.DARK -> stringResource(R.string.settings_theme_dark)
                            },
                        )
                    }
                    RowDivider()
                    Column(Modifier.groupInset().padding(vertical = 10.dp)) {
                        SegmentedControl(
                            options = ThemeChoice.entries,
                            selected = settings.theme,
                            label = {
                                when (it) {
                                    ThemeChoice.SYSTEM -> stringResource(R.string.settings_theme_system)
                                    ThemeChoice.LIGHT -> stringResource(R.string.settings_theme_light)
                                    ThemeChoice.DARK -> stringResource(R.string.settings_theme_dark)
                                }
                            },
                            onSelect = { scope.launch { container.settings.setTheme(it) } },
                        )
                    }
                    RowDivider()
                    Column(Modifier.groupInset().padding(vertical = 10.dp)) {
                        MicroLabel(stringResource(R.string.settings_default_grouping))
                        Column(Modifier.padding(top = 7.dp)) {
                            SegmentedControl(
                                options = GroupBy.entries,
                                selected = settings.defaultGrouping,
                                label = {
                                    when (it) {
                                        GroupBy.SECTION -> stringResource(R.string.group_by_section)
                                        GroupBy.BAG -> stringResource(R.string.group_by_bag)
                                        GroupBy.TRAVELLER -> stringResource(R.string.group_by_traveller)
                                    }
                                },
                                onSelect = { scope.launch { container.settings.setGrouping(it) } },
                            )
                        }
                    }
                    RowDivider()
                    SettingRow(
                        title = stringResource(R.string.settings_sort_checked),
                        note = stringResource(R.string.settings_sort_checked_note),
                        onClick = {
                            scope.launch {
                                container.settings.setSortCheckedToBottom(!settings.sortCheckedToBottom)
                            }
                        },
                    ) {
                        StateBox(
                            status = if (settings.sortCheckedToBottom) PackStatus.PACKED else PackStatus.TO_PACK,
                            kind = ItemKind.ITEM,
                        )
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.settings_group_data)) }
            item {
                ItemGroup {
                    SettingRow(
                        title = stringResource(R.string.settings_export),
                        note = stringResource(R.string.settings_export_note),
                        onClick = { exportLauncher.launch("stow-backup.json") },
                    ) { Icon(StowIcons.Share, null, tint = StowTheme.state.ink2, modifier = Modifier.size(20.dp)) }
                    RowDivider()
                    SettingRow(
                        title = stringResource(R.string.settings_import),
                        note = stringResource(R.string.settings_import_note),
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    ) { Icon(StowIcons.Import, null, tint = StowTheme.state.ink2, modifier = Modifier.size(20.dp)) }
                }
            }

            item { SectionHeader(stringResource(R.string.settings_group_about)) }
            item {
                ItemGroup {
                    SettingRow(
                        title = stringResource(R.string.settings_source),
                        note = stringResource(R.string.settings_source_note),
                        onClick = {
                            // ACTION_VIEW predaje link browseru. Aplikacija nema INTERNET
                            // dozvolu i nikad je ne dobija — link otvara neko drugi.
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE_URL)))
                            } catch (e: ActivityNotFoundException) {
                                message = noBrowserText
                            }
                        },
                    ) { Icon(StowIcons.Chevron, null, tint = StowTheme.state.ink2, modifier = Modifier.size(20.dp)) }
                    RowDivider()
                    SettingRow(
                        title = stringResource(R.string.settings_licences),
                        note = stringResource(R.string.settings_licences_note),
                        onClick = onOpenLicences,
                    ) { Icon(StowIcons.Chevron, null, tint = StowTheme.state.ink2, modifier = Modifier.size(20.dp)) }
                }
            }

            item { Column(Modifier.padding(bottom = 88.dp)) {} }
        }
        // Poruka lebdi pri dnu ekrana, ne na kraju liste: dodir na red pri vrhu inače
        // ne bi video odgovor.
        message?.let { text ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = StowTheme.state.onInk,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .clip(rs.lausevic.stow.ui.theme.StowShapes.card)
                        .background(StowTheme.state.ink)
                        .clickable { message = null }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                )
            }
        }
    }

    LaunchedEffect(message) {
        if (message != null) {
            kotlinx.coroutines.delay(4000)
            message = null
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    note: String? = null,
    onClick: (() -> Unit)? = null,
    muted: Boolean = false,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .groupInset()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = if (muted) StowTheme.state.muted else MaterialTheme.colorScheme.onSurface,
            )
            if (note != null) MicroLabel(note, Modifier.padding(top = 2.dp))
        }
        trailing()
    }
}

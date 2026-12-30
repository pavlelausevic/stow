// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.components

import androidx.compose.material3.ripple
import androidx.compose.foundation.indication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import rs.lausevic.stow.R
import rs.lausevic.stow.domain.MonthGrid
import rs.lausevic.stow.domain.TripFields
import rs.lausevic.stow.ui.theme.StowShapes
import rs.lausevic.stow.ui.theme.StowTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Polje za unos u zaobljenom okviru. Isto polje u čarobnjaku i u izmeni putovanja. */
@Composable
fun StowTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    /** Tastatura se sama otvara samo za nov unos, nikad pri izmeni. */
    autoFocus: Boolean = false,
) {
    val c = StowTheme.state
    val focus = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
    val keyboard = LocalSoftwareKeyboardController.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    // Dodir bilo gde na okviru (i na natpisu) je dodir na polje, ne samo na red za tekst.
    FieldBox(
        label = label,
        modifier = modifier.fillMaxWidth(),
        focused = focused,
        onClick = {
            focus.requestFocus()
            keyboard?.show()
        },
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            interactionSource = interaction,
            textStyle = LocalTextStyle.current.merge(
                MaterialTheme.typography.titleSmall.copy(color = MaterialTheme.colorScheme.onSurface),
            ),
            singleLine = true,
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
            ),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
    }
}

/**
 * Broj noći, pa ispod kalendar tekućeg meseca (strelice levo i desno). Dodir na dan je
 * polazak; obojen je ceo boravak, od polaska do povratka. Prazno polje = bez datuma.
 */
@Composable
fun TripDatesPicker(
    nightsText: String,
    onNightsText: (String) -> Unit,
    start: LocalDate?,
    onStart: (LocalDate) -> Unit,
    today: LocalDate = LocalDate.now(),
) {
    val c = StowTheme.state
    val nights = TripFields.nights(nightsText)
    val dayLong = dayFormatter()
    val locale = appLocale()
    val monthTitle = DateTimeFormatter.ofPattern("LLLL yyyy", locale)
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(start ?: today).toString()) }
    val month = YearMonth.parse(monthText)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StowTextField(
            label = stringResource(R.string.wizard_nights),
            value = nightsText,
            onValueChange = { text -> onNightsText(text.filter { it.isDigit() }.take(3)) },
            numeric = true,
        )
        val dates = MonthGrid.dates(start, nights)
        Text(
            text = when {
                nightsText.isNotEmpty() && nights == null -> stringResource(R.string.error_nights_range)
                dates == null -> stringResource(R.string.wizard_no_dates_hint)
                else -> stringResource(
                    R.string.wizard_dates_summary,
                    LocalDate.ofEpochDay(dates.first).format(dayLong),
                    LocalDate.ofEpochDay(dates.second).format(dayLong),
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (nightsText.isNotEmpty() && nights == null) c.alert else c.ink2,
        )

        Column(
            Modifier
                .fillMaxWidth()
                .clip(StowShapes.card)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, c.line, StowShapes.card)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconAction(
                    icon = StowIcons.Back,
                    description = stringResource(R.string.calendar_previous),
                    onClick = { monthText = month.minusMonths(1).toString() },
                    bordered = false,
                )
                Text(
                    text = month.format(monthTitle).replaceFirstChar { it.titlecase(locale) },
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconAction(
                    icon = StowIcons.Chevron,
                    description = stringResource(R.string.calendar_next),
                    onClick = { monthText = month.plusMonths(1).toString() },
                    bordered = false,
                )
            }
            Row(Modifier.fillMaxWidth()) {
                DayOfWeek.entries.forEach { day ->
                    Text(
                        text = day.getDisplayName(TextStyle.SHORT, locale)
                            .replaceFirstChar { it.titlecase(locale) },
                        style = MaterialTheme.typography.labelSmall,
                        color = c.muted,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            MonthGrid.weeks(month).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        Box(Modifier.weight(1f).aspectRatio(1f)) {
                            if (day != null) {
                                DayCell(
                                    day = day,
                                    label = day.format(dayLong),
                                    mark = MonthGrid.mark(day, start, nights),
                                    isToday = day == today,
                                    onClick = { onStart(day) },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (nights != null) {
            Text(
                text = pluralStringResource(R.plurals.calendar_marked_days, nights + 1, nights + 1),
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
            )
        }
    }
}

@Composable
private fun DayCell(day: LocalDate, label: String, mark: MonthGrid.Mark, isToday: Boolean, onClick: () -> Unit) {
    val c = StowTheme.state
    // Traka boravka ide od ivice do ivice ćelije, pa se susedni dani spajaju u jedan
    // zaobljen niz; polazak i povratak su pune pilule na njegovim krajevima.
    val band = mark == MonthGrid.Mark.BETWEEN ||
        mark == MonthGrid.Mark.START || mark == MonthGrid.Mark.END
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .padding(vertical = 3.dp)
            .semantics { contentDescription = label }
            // Dodir hvata celo polje, a isticanje crta pilula dana (dole): na polju bi bilo
            // pravougaonik, a isečak polja bi iskidao traku boravka.
            .clickable(interactionSource = press, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (band) {
            Row(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(if (mark == MonthGrid.Mark.START) Color.Transparent else c.accentSoft),
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(if (mark == MonthGrid.Mark.END) Color.Transparent else c.accentSoft),
                )
            }
        }
        val edge = mark == MonthGrid.Mark.START || mark == MonthGrid.Mark.END
        Box(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 2.dp)
                .clip(StowShapes.pill)
                .background(if (edge) c.accent else Color.Transparent)
                .indication(press, ripple())
                .then(if (isToday && !edge) Modifier.border(1.dp, c.line2, StowShapes.pill) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = day.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = when {
                    edge -> MaterialTheme.colorScheme.onPrimary
                    mark == MonthGrid.Mark.BETWEEN -> c.accent
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

/** Dan sa danom u nedelji ("pon 5. jan"), na jeziku aplikacije. */
@Composable
fun dayFormatter(): DateTimeFormatter =
    DateTimeFormatter.ofPattern(stringResource(R.string.date_pattern_day), appLocale())

/** Jezik aplikacije, tako da Compose ponovo iscrta datume kad se jezik promeni. */
@Composable
fun appLocale(): Locale = LocalConfiguration.current.locales[0]

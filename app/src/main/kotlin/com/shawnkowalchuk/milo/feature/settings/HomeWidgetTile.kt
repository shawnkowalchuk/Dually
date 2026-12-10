package com.shawnkowalchuk.milo.feature.settings

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.shawnkowalchuk.milo.R
import com.shawnkowalchuk.milo.core.allowance.MAX_CENTS_PER_KM
import com.shawnkowalchuk.milo.core.allowance.MIN_CENTS_PER_KM
import com.shawnkowalchuk.milo.core.allowance.RateYearStart
import com.shawnkowalchuk.milo.core.allowance.centsIn
import com.shawnkowalchuk.milo.core.allowance.formatRate
import com.shawnkowalchuk.milo.core.designsystem.component.DateDialog
import com.shawnkowalchuk.milo.core.designsystem.component.QuietExpander
import com.shawnkowalchuk.milo.core.designsystem.component.RowStatus
import com.shawnkowalchuk.milo.core.designsystem.component.StatusRow
import com.shawnkowalchuk.milo.core.designsystem.component.SwitchRow
import com.shawnkowalchuk.milo.core.designsystem.component.TextEntry
import com.shawnkowalchuk.milo.core.designsystem.component.Tile
import com.shawnkowalchuk.milo.core.designsystem.component.TileButton
import com.shawnkowalchuk.milo.core.designsystem.component.TilePadding
import com.shawnkowalchuk.milo.core.designsystem.component.TitledSwitchRow
import com.shawnkowalchuk.milo.core.designsystem.component.ValueButton
import com.shawnkowalchuk.milo.core.designsystem.text.unitShortRes
import com.shawnkowalchuk.milo.core.designsystem.theme.MiloTheme
import com.shawnkowalchuk.milo.core.util.DistanceUnit
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The year the rate year's calendar opens on: any year without a 29 February. */
private const val PICKER_YEAR = 2027

/** A rate is at most "5.00"; this leaves room for a money sign and spaces around it. */
private const val MAX_TYPED_LENGTH = 9

/** The widget's tile: see [HomeWidgetTileContent]. Nothing is drawn until the settings are read. */
@Composable
internal fun HomeWidgetTile(viewModel: HomeWidgetViewModel) {
    val state by viewModel.state.collectAsState()
    state?.let {
        HomeWidgetTileContent(
            it,
            viewModel::onEnabled,
            viewModel::onSaveRate,
            viewModel::onAddToHomeScreen,
        )
    }
}

/**
 * The home-screen widget: its switch, drawn like the reminder's (a title, a line that
 * says what it is, and the switch), the rate its dollars are priced at (always, because Home's
 * month tile and the Android Auto screen are priced at it too), and while the widget is on, a
 * button that asks the home screen to add it, or the sentence that says how. What the dollars
 * are, and that they are for reference only, is behind the line at the end of the tile. Made of
 * the screen's existing parts.
 *
 * @param onSaveRate stores what was typed as the rate, and answers false if it is not one.
 */
@Composable
internal fun HomeWidgetTileContent(
    shown: HomeWidgetCardState,
    onEnabled: (Boolean) -> Unit,
    onSaveRate: (String) -> Boolean,
    onAddToHomeScreen: () -> Unit,
) {
    // Always open since 2026-10-16 (Shawn: "can we make the home widget not expandable allways
    // open"): its switch is the one thing on it, and a folded switch hides its own state.
    Tile(
        modifier = Modifier.fillMaxWidth(),
        padding = TilePadding.EVEN,
        gap = MiloTheme.spacing.rowGap,
    ) {
        TitledSwitchRow(
            title = stringResource(R.string.settings_widget_title),
            line = stringResource(R.string.settings_widget_line),
            checked = shown.enabled,
            onCheckedChange = onEnabled,
        )
        if (shown.couldNotSave) {
            StatusRow(
                label = stringResource(R.string.settings_could_not_save),
                status = RowStatus.PROBLEM,
            )
        }
        if (shown.enabled) {
            if (shown.canAskToAdd) {
                TileButton(
                    text = stringResource(R.string.settings_widget_add),
                    onClick = onAddToHomeScreen,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Note(stringResource(R.string.settings_widget_how))
        }
        SettingsAbout(label = stringResource(R.string.settings_about_widget)) {
            Note(
                stringResource(
                    when (shown.unit) {
                        DistanceUnit.KILOMETRES -> R.string.settings_widget_detail
                        DistanceUnit.MILES -> R.string.settings_widget_detail_miles
                    },
                ),
            )
        }
    }
}

/**
 * The rate's rows, which stand in the tile "Report for the accountant" since 2026-10-16 (Shawn:
 * "the rate add it under the report for accountant menu"): Home's month tile, the widget and the
 * Android Auto screen price the Business distance at it, for reference; the report stays in
 * distance, as the note under it says. Its state is still the widget's ViewModel's, which
 * stores it. Nothing is drawn until the settings are read.
 *
 * Since 2026-12-09 (a driver in the UK, and Shawn's answers of that day): the rate is typed per
 * kilometre or per mile, whichever is shown; a switch adds a second rate after a distance in a
 * year; and the year starts on a day that can be set, 1 January out of the box.
 */
@Composable
internal fun RateRows(viewModel: HomeWidgetViewModel) {
    val state by viewModel.state.collectAsState()
    val shown = state ?: return
    val locale = LocalConfiguration.current.locales[0]
    val rate = shown.rate
    val unitShort = stringResource(unitShortRes(rate.unit))
    // TODO(debt): the first rate's stored name still says "widget" (`home_widget_cents_per_km`);
    //  renaming it would lose it (FINDINGS_LOG, 2026-10-09).
    ValueEntry(
        label = stringResource(R.string.settings_widget_rate),
        value = stringResource(
            R.string.settings_widget_rate_value,
            formatRate(rate.cents, locale),
            unitShort,
        ),
        field = stringResource(rateFieldRes(shown.unit)),
        refused = rateRefused(locale),
        placeholder = stringResource(R.string.settings_widget_rate_example),
        save = stringResource(R.string.settings_widget_rate_save),
        onSave = viewModel::onSaveRate,
    )
    // A rate stored in the other unit is shown in its own, with what it comes to in this one:
    // a rate typed now is a rate of the unit shown.
    if (rate.unit != shown.unit) {
        Note(
            stringResource(
                when (shown.unit) {
                    DistanceUnit.MILES -> R.string.settings_widget_rate_per_mile
                    DistanceUnit.KILOMETRES -> R.string.settings_rate_per_km
                },
                formatRate(rate.cents, locale),
                formatRate(centsIn(rate.cents, rate.unit, shown.unit), locale),
            ),
        )
    }
    SwitchRow(
        label = stringResource(R.string.settings_rate_second_switch),
        checked = rate.second != null,
        onCheckedChange = viewModel::onSecondRate,
    )
    rate.second?.let { second ->
        ValueEntry(
            label = stringResource(R.string.settings_rate_second),
            value = stringResource(
                R.string.settings_widget_rate_value,
                formatRate(second.cents, locale),
                unitShort,
            ),
            field = stringResource(rateFieldRes(shown.unit)),
            refused = rateRefused(locale),
            placeholder = stringResource(R.string.settings_widget_rate_example),
            save = stringResource(R.string.settings_widget_rate_save),
            onSave = viewModel::onSaveSecondRate,
        )
        ValueEntry(
            label = stringResource(R.string.settings_rate_after),
            value =
                stringResource(
                    R.string.settings_rate_after_value,
                    String.format(locale, "%,d", second.after),
                    unitShort,
                ),
            field = stringResource(R.string.settings_rate_after_field, unitShort),
            refused = stringResource(R.string.settings_rate_after_refused),
            placeholder = stringResource(R.string.settings_rate_after_example),
            save = stringResource(R.string.settings_rate_after_save),
            onSave = viewModel::onSaveRateAfter,
            decimal = false,
        )
    }
    YearStartButton(rate.yearStart, locale, viewModel::onYearStart)
    Note(stringResource(R.string.settings_widget_rate_also))
}

private fun rateFieldRes(unit: DistanceUnit): Int = when (unit) {
    DistanceUnit.KILOMETRES -> R.string.settings_widget_rate_field
    DistanceUnit.MILES -> R.string.settings_rate_field_mile
}

@Composable
private fun rateRefused(locale: Locale): String = stringResource(
    R.string.settings_widget_rate_refused,
    formatRate(MIN_CENTS_PER_KM, locale),
    formatRate(MAX_CENTS_PER_KM, locale),
)

/**
 * The day the rate's year starts on: a value button, "Year starts on" over "January 1", that
 * opens the calendar. The year picked in it does not matter; February 29 is kept as the 28th.
 */
@Composable
private fun YearStartButton(
    start: RateYearStart,
    locale: Locale,
    onPicked: (month: Int, day: Int) -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    // Only the month and the day are kept, so the calendar opens on a fixed year rather than
    // reading the phone's clock here (only MilO's own clock reads it).
    val shownDay = LocalDate.of(PICKER_YEAR, start.month, start.day)
    ValueButton(
        value = shownDay.format(
            DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMMd"), locale),
        ),
        onClick = { picking = true },
        modifier = Modifier.fillMaxWidth(),
        label = stringResource(R.string.settings_rate_year_start),
    )
    if (picking) {
        DateDialog(
            date = shownDay,
            latest = shownDay.plusYears(YEARS_AHEAD),
            confirmLabel = stringResource(R.string.action_ok),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = {
                picking = false
                onPicked(it.monthValue, it.dayOfMonth)
            },
            onDismiss = { picking = false },
        )
    }
}

private const val YEARS_AHEAD = 1L

/**
 * A figure of the rate (Shawn's choice of 2026-10-07: "Settings, starts at 0.70"): a value
 * button with its name over its value, "Rate" over "$0.70/km", as the edit screen draws a date.
 * A press on it opens the field and its two buttons in its place, as the odometer's "Adjust"
 * does; the save button stores what was typed, or says under the field what is wanted.
 */
@Composable
private fun ValueEntry(
    label: String,
    value: String,
    field: String,
    refused: String,
    placeholder: String,
    save: String,
    onSave: (String) -> Boolean,
    decimal: Boolean = true,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    var wasRefused by rememberSaveable { mutableStateOf(false) }
    if (!editing) {
        ValueButton(
            value = value,
            onClick = { editing = true },
            modifier = Modifier.fillMaxWidth(),
            label = label,
        )
    } else {
        TextEntry(
            label = field,
            initialText = typed,
            onTextChange = {
                typed = it
                wasRefused = false
            },
            maxLength = MAX_TYPED_LENGTH,
            decimalNumber = decimal,
            lastField = true,
            error = refused.takeIf { wasRefused },
            placeholder = placeholder,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(MiloTheme.spacing.small)) {
            TileButton(
                text = stringResource(R.string.action_cancel),
                onClick = {
                    editing = false
                    typed = ""
                    wasRefused = false
                },
                modifier = Modifier.weight(1f),
            )
            TileButton(
                text = save,
                onClick = {
                    if (onSave(typed)) {
                        editing = false
                        typed = ""
                    } else {
                        wasRefused = true
                    }
                },
                modifier = Modifier.weight(1f),
                accent = true,
            )
        }
    }
}

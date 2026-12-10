package com.shawnkowalchuk.milo.data.settings

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.shawnkowalchuk.milo.core.allowance.AllowanceRate
import com.shawnkowalchuk.milo.core.allowance.DEFAULT_CENTS_PER_KM
import com.shawnkowalchuk.milo.core.allowance.MAX_CENTS_PER_KM
import com.shawnkowalchuk.milo.core.allowance.MAX_RATE_AFTER
import com.shawnkowalchuk.milo.core.allowance.MIN_CENTS_PER_KM
import com.shawnkowalchuk.milo.core.allowance.RateYearStart
import com.shawnkowalchuk.milo.core.allowance.SecondRate
import com.shawnkowalchuk.milo.core.allowance.inUnit
import com.shawnkowalchuk.milo.core.allowance.isValidYearStart
import com.shawnkowalchuk.milo.core.util.DistanceUnit

// The switch of the home-screen widget (Shawn's decision of 2026-10-07: the switch is for "the
// whole widget"). On out of the box: he asked for the widget, and with the switch on it is only
// offered in the phone's list of widgets; nothing is on his home screen until he puts it there.
//
// And the rate its money is priced at (Shawn's choice of the same day: "Settings, starts at
// 0.70"), in cents a kilometre or, since 2026-12-09, a mile, with a second rate and the day its
// year starts. Not stored until one is set, so 70¢ a kilometre is read until then.

private val HOME_WIDGET_ENABLED = booleanPreferencesKey("home_widget_enabled")
private val HOME_WIDGET_CENTS_PER_KM = intPreferencesKey("home_widget_cents_per_km")
private val RATE_UNIT = stringPreferencesKey("allowance_rate_unit")
private val SECOND_RATE_CENTS = intPreferencesKey("allowance_second_cents")
private val SECOND_RATE_AFTER = intPreferencesKey("allowance_second_after")

/** The rate year's start, stored as one number: 406 is 6 April. */
private val RATE_YEAR_START = intPreferencesKey("allowance_year_start")
private const val MONTH_FACTOR = 100

/** Whether MilO's widget can be put on the home screen. On unless switched off in Settings. */
internal fun Preferences.readHomeWidgetEnabled(): Boolean = this[HOME_WIDGET_ENABLED] ?: true

/** Stores the widget's switch. The caller then offers or withdraws the widget itself. */
suspend fun SettingsStore.setHomeWidgetEnabled(enabled: Boolean) {
    dataStore.edit { it[HOME_WIDGET_ENABLED] = enabled }
}

/**
 * The rate the Business distance is priced at: the one set in Settings, or 70¢ a kilometre until
 * one is. Its first figure is stored under the key it always had; the unit and the second rate
 * since 2026-12-09. A stored value Dually could not have written is read as not set, never used:
 * a first figure out of range as 70¢, a unit it does not know as kilometres, and a second rate
 * missing one of its two figures as none.
 */
internal fun Preferences.readAllowanceRate(): AllowanceRate {
    val cents =
        this[HOME_WIDGET_CENTS_PER_KM]?.takeIf { it in MIN_CENTS_PER_KM..MAX_CENTS_PER_KM }
            ?: DEFAULT_CENTS_PER_KM
    val unit = DistanceUnit.entries.firstOrNull { it.name == this[RATE_UNIT] }
        ?: DistanceUnit.KILOMETRES
    val secondCents = this[SECOND_RATE_CENTS]?.takeIf { it in MIN_CENTS_PER_KM..MAX_CENTS_PER_KM }
    val after = this[SECOND_RATE_AFTER]?.takeIf { it in 1..MAX_RATE_AFTER }
    val second = if (secondCents != null && after != null) SecondRate(secondCents, after) else null
    return AllowanceRate(cents, unit, second, readRateYearStart())
}

/** Stores the rate. The widget, Home and the car screens follow the settings by themselves. */
suspend fun SettingsStore.setAllowanceRate(rate: AllowanceRate) {
    dataStore.edit {
        it[HOME_WIDGET_CENTS_PER_KM] = rate.cents
        it[RATE_UNIT] = rate.unit.name
        val second = rate.second
        it[RATE_YEAR_START] = rate.yearStart.month * MONTH_FACTOR + rate.yearStart.day
        if (second == null) {
            it.remove(SECOND_RATE_CENTS)
            it.remove(SECOND_RATE_AFTER)
        } else {
            it[SECOND_RATE_CENTS] = second.cents
            it[SECOND_RATE_AFTER] = second.after
        }
    }
}

/** The day the rate year starts on: 1 January until one is set, or if the one stored is not a day. */
private fun Preferences.readRateYearStart(): RateYearStart {
    val stored = this[RATE_YEAR_START] ?: return RateYearStart()
    val month = stored / MONTH_FACTOR
    val day = stored % MONTH_FACTOR
    return if (isValidYearStart(month, day)) RateYearStart(month, day) else RateYearStart()
}

/**
 * Changes the stored rate by [change], after putting it in the unit distances are shown in: a
 * rate typed in Settings is a rate of the unit shown, and all of a rate's figures are in one
 * unit. For both phones' Settings.
 */
suspend fun SettingsStore.changeAllowanceRate(change: (AllowanceRate) -> AllowanceRate) {
    val now = current()
    setAllowanceRate(change(now.allowanceRate.inUnit(now.distanceUnit)))
}

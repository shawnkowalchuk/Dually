package com.shawnkowalchuk.milo.platform.widget

import com.shawnkowalchuk.milo.core.allowance.AllowanceRate
import com.shawnkowalchuk.milo.core.allowance.formatRate
import com.shawnkowalchuk.milo.core.allowance.formatWholeMoney
import com.shawnkowalchuk.milo.core.allowance.yearBeginning
import com.shawnkowalchuk.milo.core.util.AppLook
import com.shawnkowalchuk.milo.core.util.DistanceUnit
import com.shawnkowalchuk.milo.core.util.TimeSpan
import com.shawnkowalchuk.milo.core.util.daysSpan
import com.shawnkowalchuk.milo.core.util.formatShortMonthName
import com.shawnkowalchuk.milo.core.util.localDateOf
import com.shawnkowalchuk.milo.core.util.monthSpan
import com.shawnkowalchuk.milo.data.trip.Trip
import com.shawnkowalchuk.milo.data.trip.businessCents
import com.shawnkowalchuk.milo.data.trip.pricingFromMs
import com.shawnkowalchuk.milo.data.trip.rateYearSpan
import com.shawnkowalchuk.milo.platform.car.CarScreenContent
import com.shawnkowalchuk.milo.platform.car.carScreenContent
import com.shawnkowalchuk.milo.platform.trip.TripActivity
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

// What the home-screen widget shows (Shawn's request of 2026-10-07), decided from the trip
// controller's state and this year's trips. Plain values and pure functions, tested without a
// phone. The trip's line and the button are the Android Auto screen's own (`carScreenContent`):
// the widget is one more small screen of the same trip, and the two cannot say it differently.

/**
 * The business kilometres of this month and this year, priced at the rate set in Settings, as
 * the widget prints them: "Oct $412", "2026 $3,980", "$0.70". For reference only; the report
 * for the accountant shows no dollars.
 *
 * **At the rate set in Settings, in its own unit** (`businessCents`): a rate a kilometre or a
 * mile, with a second rate after a distance in the rate's year (since 2026-12-09). The unit
 * distances are shown in does not move them by a cent. The money is the phone's country's.
 *
 * @param yearLabel the rate year's name: "2026", or "2026–27" for a year that does not start on
 * 1 January.
 * @param rate the first rate, written to the cent, for the widget to name: "£0.55".
 * @param rateUnit the unit [rate] is a rate of.
 */
data class WidgetDollars(
    val monthLabel: String,
    val month: String,
    val yearLabel: String,
    val year: String,
    val rate: String,
    val rateUnit: DistanceUnit = DistanceUnit.KILOMETRES,
)

/**
 * Everything the widget shows that can change.
 *
 * @param screen the Android Auto screen's content: the status line, the trip's kilometres and
 * the one button. The car's Business row is not shown on the widget, which has its dollars.
 * @param tripStartedAtMs when the open trip started, for the running clock; null with no trip.
 * @param dollars null while this year's trips or the rate have not been read, or could not be.
 * @param look the look chosen in Settings (since 2026-11-12): the widget follows the app.
 */
data class HomeWidgetContent(
    val screen: CarScreenContent,
    val tripStartedAtMs: Long?,
    val dollars: WidgetDollars?,
    val look: AppLook = AppLook.DARK,
)

/**
 * The widget's content for one moment.
 *
 * @param yearTrips the trips that started from [pricingFromMs] of now on, in any state, or null
 * if not known. Only the counted Business ones are priced.
 * @param rate the rate set in Settings, or null if the settings could not be read.
 * @param unit the unit chosen in Settings. The trip's distance is shown in it; the dollars do
 * not depend on it.
 */
fun homeWidgetContent(
    activity: TripActivity,
    yearTrips: List<Trip>?,
    rate: AllowanceRate?,
    nowMs: Long,
    zone: ZoneId,
    locale: Locale,
    unit: DistanceUnit,
    look: AppLook = AppLook.DARK,
): HomeWidgetContent = HomeWidgetContent(
    look = look,
    screen =
        carScreenContent(
            activity,
            business = null,
            setupNeedsAttention = false,
            nowMs,
            locale,
            unit,
        ),
    tripStartedAtMs = activity.trip?.startedAtMs,
    dollars =
        if (yearTrips != null && rate != null) {
            widgetDollars(yearTrips, rate, nowMs, zone, locale)
        } else {
            null
        },
)

/**
 * The trips the widget reads: from [pricingFromMs] of now, which holds every rate year's start
 * whatever day it is, to the end of this calendar year.
 */
fun yearSpanOf(nowMs: Long, zone: ZoneId): TimeSpan {
    val year = localDateOf(nowMs, zone).year
    return TimeSpan(
        pricingFromMs(nowMs, zone),
        daysSpan(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31), zone).untilMs,
    )
}

/** The rate year's name: "2026", or "2026–27" for one that starts after 1 January. */
fun rateYearLabel(firstDay: LocalDate): String =
    if (firstDay.monthValue == 1 && firstDay.dayOfMonth == 1) {
        firstDay.year.toString()
    } else {
        String.format(Locale.ROOT, "%d–%02d", firstDay.year, (firstDay.year + 1) % YEARS_IN_CENTURY)
    }

private const val YEARS_IN_CENTURY = 100

private fun widgetDollars(
    trips: List<Trip>,
    rate: AllowanceRate,
    nowMs: Long,
    zone: ZoneId,
    locale: Locale,
): WidgetDollars {
    val month = YearMonth.from(localDateOf(nowMs, zone))
    val monthSpan = monthSpan(month, zone)
    val yearSpan = rateYearSpan(nowMs, rate.yearStart, zone)

    fun priced(span: TimeSpan): String = formatWholeMoney(
        businessCents(trips, rate, span.fromMs, span.untilMs, zone),
        locale,
    )
    return WidgetDollars(
        monthLabel = formatShortMonthName(month, locale),
        month = priced(monthSpan),
        yearLabel = rateYearLabel(rate.yearStart.yearBeginning(localDateOf(nowMs, zone))),
        year = priced(yearSpan),
        rate = formatRate(rate.cents, locale),
        rateUnit = rate.unit,
    )
}

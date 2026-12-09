package com.shawnkowalchuk.milo.data.trip

import com.shawnkowalchuk.milo.core.allowance.AllowanceRate
import com.shawnkowalchuk.milo.core.allowance.RateYearStart
import com.shawnkowalchuk.milo.core.allowance.RatedDistance
import com.shawnkowalchuk.milo.core.allowance.yearBeginning
import com.shawnkowalchuk.milo.core.schedule.TripCategory
import com.shawnkowalchuk.milo.core.time.LocalDate
import com.shawnkowalchuk.milo.core.time.ZoneId
import com.shawnkowalchuk.milo.core.time.addDays
import com.shawnkowalchuk.milo.core.time.addYears
import com.shawnkowalchuk.milo.core.time.compareDates
import com.shawnkowalchuk.milo.core.time.dateOf
import com.shawnkowalchuk.milo.core.time.yearNumber
import com.shawnkowalchuk.milo.core.util.DistanceUnit
import com.shawnkowalchuk.milo.core.util.TimeSpan
import com.shawnkowalchuk.milo.core.util.daySpan
import com.shawnkowalchuk.milo.core.util.daysSpan
import com.shawnkowalchuk.milo.core.util.localDateOf
import com.shawnkowalchuk.milo.core.util.tenthsOf

// What the Business trips of a span are worth at the rate set in Settings (AllowanceRate.kt),
// for the widget, Home's month, the Trips screen's month and the car screens. With a second
// rate, what a month is worth depends on the Business distance driven before it in the same rate
// year, so whoever prices a span reads its trips from before that year began ([pricingFromMs]).

/** The first moment of the rate year that holds [atMs]. */
fun rateYearFromMs(atMs: Long, start: RateYearStart, zone: ZoneId): Long =
    daySpan(start.yearBeginning(localDateOf(atMs, zone)), zone).fromMs

/**
 * Where to read trips from to price anything from [fromMs] on, whatever day the rate year
 * starts on: 1 January of the year before, which is never later than the start of the rate year
 * that holds [fromMs]. A screen reads from here without waiting for the settings.
 */
fun pricingFromMs(fromMs: Long, zone: ZoneId): Long =
    daySpan(dateOf(localDateOf(fromMs, zone).yearNumber() - 1, 1, 1), zone).fromMs

/** The rate year that holds [nowMs], from its first day to its last: the widget's "this year". */
fun rateYearSpan(nowMs: Long, start: RateYearStart, zone: ZoneId): TimeSpan {
    val first = start.yearBeginning(localDateOf(nowMs, zone))
    return daysSpan(first, first.addYears(1).addDays(-1), zone)
}

/**
 * What the Business trips that started from [fromMs] up to, not including, [untilMs] are worth,
 * in minor units (cents, pence), rounded once. Each trip is counted at its distance rounded to a
 * tenth of a kilometre, as every total in Dually is. The Business trips driven before [fromMs]
 * in the same rate year are counted towards a second rate's distance and not priced.
 *
 * @param trips every trip from [rateYearFromMs] of [fromMs] up to [untilMs] (reading from
 * [pricingFromMs] is enough); any others are left out. Open, deleted, discarded, Personal and
 * unsorted trips are not priced.
 */
fun businessCents(
    trips: List<Trip>,
    rate: AllowanceRate,
    fromMs: Long,
    untilMs: Long,
    zone: ZoneId,
): Long {
    val start = rate.yearStart
    val yearFromMs = rateYearFromMs(fromMs, start, zone)
    val business =
        trips
            .filter {
                it.isCounted &&
                    it.category == TripCategory.BUSINESS &&
                    it.startedAtMs >= yearFromMs &&
                    it.startedAtMs < untilMs
            }.sortedBy { it.startedAtMs }
    val sum = RatedDistance(rate)
    var year: LocalDate? = null
    for (trip in business) {
        val tripYear = start.yearBeginning(localDateOf(trip.startedAtMs, zone))
        if (year != null && compareDates(year, tripYear) != 0) sum.newYear()
        year = tripYear
        sum.add(
            tenthsOf(trip.distanceMetres, DistanceUnit.KILOMETRES),
            counted = trip.startedAtMs >= fromMs,
        )
    }
    return sum.cents()
}

package com.shawnkowalchuk.milo.core.allowance

import com.shawnkowalchuk.milo.core.time.LocalDate
import com.shawnkowalchuk.milo.core.time.compareDates
import com.shawnkowalchuk.milo.core.time.dateOf
import com.shawnkowalchuk.milo.core.time.yearNumber
import com.shawnkowalchuk.milo.core.util.DistanceUnit

// The rate the Business distance is priced at, for reference only (the widget, Home's month,
// the Trips screen's month and the car screens). Since 2026-12-09, at a driver's request from
// the UK ("£0.55 per mile for the first 10,000 miles per year then £0.45 per mile thereafter")
// and Shawn's answers of that day: the rate is per kilometre or per mile, a second rate can take
// over after a distance in a year, and that year starts on a day the driver sets, 1 January
// unless changed (the UK's tax year starts on 6 April). Pure, tested without a phone.

/** Millimetres in a kilometre, and in a tenth of one, for the exact sums below. */
private const val MM_PER_KM = 1_000_000L
private const val MM_PER_TENTH_KM = 100_000L

/** Millimetres in a mile: 1,609.344 m exactly. */
private const val MM_PER_MILE = 1_609_344L

/** The longest distance a second rate can wait for: anything more is taken for a typo. */
const val MAX_RATE_AFTER = 1_000_000

/**
 * A rate that takes over from the first one in a year, once [after] of the rate's unit have
 * been driven for business since the year began: the UK's 45p after 10,000 miles.
 *
 * @param cents the minor units (cents, pence) a kilometre or a mile, as the first rate.
 * @param after whole kilometres or miles, in the first rate's unit.
 */
data class SecondRate(val cents: Int, val after: Int) {
    init {
        require(cents in MIN_CENTS_PER_KM..MAX_CENTS_PER_KM) { "Not a rate: $cents" }
        require(after in 1..MAX_RATE_AFTER) { "Not a distance for a second rate: $after" }
    }
}

/**
 * What the Business distance is priced at.
 *
 * @param cents the minor units of the phone's currency for each [unit]: 70 is $0.70.
 * @param unit whether [cents] is a kilometre's or a mile's. It is the unit the rate was typed
 * in, which need not be the unit distances are shown in.
 * @param second the rate after a distance in the year, or null for one rate all year.
 * @param yearStart the day its year starts on, every year: when the second rate's distance
 * starts again from nothing, and the widget's "this year".
 */
data class AllowanceRate(
    val cents: Int = DEFAULT_CENTS_PER_KM,
    val unit: DistanceUnit = DistanceUnit.KILOMETRES,
    val second: SecondRate? = null,
    val yearStart: RateYearStart = RateYearStart(),
) {
    init {
        require(cents in MIN_CENTS_PER_KM..MAX_CENTS_PER_KM) { "Not a rate: $cents" }
    }
}

/** The day a rate year starts on, every year: 1 January out of the box. */
data class RateYearStart(val month: Int = 1, val day: Int = 1) {
    init {
        require(isValidYearStart(month, day)) { "Not a day every year has: $month/$day" }
    }
}

/** The day each month can start a rate year on at the latest. February 29 is left out. */
private val LAST_DAYS = intArrayOf(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)

/** Whether [month] and [day] are a day that every year has. */
fun isValidYearStart(month: Int, day: Int): Boolean =
    month in 1..12 && day in 1..LAST_DAYS[month - 1]

/** The day the rate year that holds [date] began on. */
fun RateYearStart.yearBeginning(date: LocalDate): LocalDate {
    val thisYears = dateOf(date.yearNumber(), month, day)
    return if (compareDates(date, thisYears) >= 0) {
        thisYears
    } else {
        dateOf(date.yearNumber() - 1, month, day)
    }
}

/** The millimetres in one of [unit]. */
private fun mmPer(unit: DistanceUnit): Long = when (unit) {
    DistanceUnit.KILOMETRES -> MM_PER_KM
    DistanceUnit.MILES -> MM_PER_MILE
}

/**
 * [mm] of Business distance driven since the rate year began, priced, in minor units times the
 * millimetres in the rate's unit: exact, so that sums of it are rounded once.
 */
private fun AllowanceRate.scaledPriceOf(mm: Long): Long {
    val second = second ?: return mm * cents
    val switchAt = second.after * mmPer(unit)
    return minOf(mm, switchAt) * cents + maxOf(0L, mm - switchAt) * second.cents
}

/**
 * Sums a rate year's Business trips, in the order they were driven, into what they are worth.
 * Each trip is given as tenths of a kilometre, as every total in Dually is rounded.
 */
class RatedDistance(private val rate: AllowanceRate) {
    private var drivenMm = 0L
    private var scaled = 0L

    /** Adds [tenthsKm] of Business distance; [counted] says whether its worth is wanted. */
    fun add(tenthsKm: Long, counted: Boolean) {
        require(tenthsKm >= 0) { "A distance cannot be negative: $tenthsKm tenths of a km" }
        val before = rate.scaledPriceOf(drivenMm)
        drivenMm += tenthsKm * MM_PER_TENTH_KM
        if (counted) scaled += rate.scaledPriceOf(drivenMm) - before
    }

    /** A new rate year: the distance driven starts again from nothing. */
    fun newYear() {
        drivenMm = 0L
    }

    /** The worth of what was counted, in minor units, rounded once, half upwards. */
    fun cents(): Long {
        val per = mmPer(rate.unit)
        return (scaled + per / 2) / per
    }
}

/** [cents] a [from] as cents a [to], half a cent upwards: 70¢ a km is 113¢ a mile. */
fun centsIn(cents: Int, from: DistanceUnit, to: DistanceUnit): Int {
    if (from == to) return cents
    val converted = (cents.toLong() * mmPer(to) + mmPer(from) / 2) / mmPer(from)
    return converted.toInt().coerceIn(MIN_CENTS_PER_KM, MAX_CENTS_PER_KM)
}

/** [distance] whole [from] as whole [to], to the nearest: 10,000 miles is 16,093 km. */
fun distanceIn(distance: Int, from: DistanceUnit, to: DistanceUnit): Int {
    if (from == to) return distance
    val converted = (distance.toLong() * mmPer(from) + mmPer(to) / 2) / mmPer(to)
    return converted.toInt().coerceIn(1, MAX_RATE_AFTER)
}

/**
 * This rate in [unit]: every figure of it converted, rounded, for a rate that is changed in the
 * unit now shown in Settings. All of a rate's figures are in one unit.
 */
fun AllowanceRate.inUnit(unit: DistanceUnit): AllowanceRate = if (unit == this.unit) {
    this
} else {
    copy(
        cents = centsIn(cents, this.unit, unit),
        unit = unit,
        second = second?.let {
            SecondRate(centsIn(it.cents, this.unit, unit), distanceIn(it.after, this.unit, unit))
        },
    )
}

/** The second rate a switch turns on: the first rate's, after 10,000 of the rate's unit. */
const val DEFAULT_RATE_AFTER = 10_000

/** A whole distance as typed ("10000", "10,000"), or null if it is not one in range. */
fun parseRateAfter(typed: String): Int? {
    val digits = typed.trim().replace(",", "").replace(" ", "").replace(".", "")
    if (digits.isEmpty() || digits.length > 7 || !digits.all { it in '0'..'9' }) return null
    return digits.toInt().takeIf { it in 1..MAX_RATE_AFTER }
}

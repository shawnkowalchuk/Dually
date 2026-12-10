package com.shawnkowalchuk.milo.ios

import com.shawnkowalchuk.milo.core.allowance.formatRate
import com.shawnkowalchuk.milo.core.allowance.formatWholeMoney
import com.shawnkowalchuk.milo.core.allowance.yearBeginning
import com.shawnkowalchuk.milo.core.text.Locale
import com.shawnkowalchuk.milo.core.time.ZoneId
import com.shawnkowalchuk.milo.core.time.yearNumber
import com.shawnkowalchuk.milo.core.util.DistanceUnit
import com.shawnkowalchuk.milo.core.util.TimeSpan
import com.shawnkowalchuk.milo.core.util.formatShortMonthName
import com.shawnkowalchuk.milo.core.util.localDateOf
import com.shawnkowalchuk.milo.core.util.monthOf
import com.shawnkowalchuk.milo.core.util.monthSpan
import com.shawnkowalchuk.milo.data.settings.SettingsStore
import com.shawnkowalchuk.milo.data.trip.TripRepository
import com.shawnkowalchuk.milo.data.trip.businessCents
import com.shawnkowalchuk.milo.data.trip.pricingFromMs
import com.shawnkowalchuk.milo.data.trip.rateYearSpan
import kotlinx.coroutines.flow.first

private const val YEARS_IN_CENTURY = 100

/**
 * The home-screen widget's figures on the iPhone (phase 4i), as Android's widget works them out
 * (HomeWidgetContent in the app): this month's and this rate year's Business distance priced at
 * the rate in the settings file (`businessCents`), in the money of the phone's country. Swift
 * keeps them where the widget reads them.
 */
class IosWidget internal constructor(
    private val trips: TripRepository,
    private val settings: SettingsStore,
    private val zone: () -> ZoneId,
    private val locale: () -> Locale,
) {
    /** "Nov $12 · 2026 $340 at $0.70/km", Android's line, or null when the widget is off. */
    suspend fun dollars(nowMs: Long): String? {
        val now = settings.current()
        if (!now.homeWidgetEnabled) return null
        val zoneNow = zone()
        val localeNow = locale()
        val rate = now.allowanceRate
        val yearSpan = rateYearSpan(nowMs, rate.yearStart, zoneNow)
        val read = trips.observeTripsStartedBetween(
            pricingFromMs(nowMs, zoneNow),
            yearSpan.untilMs,
        ).first()
        val month = monthOf(nowMs, zoneNow)
        val monthSpan = monthSpan(month, zoneNow)
        fun priced(span: TimeSpan) = formatWholeMoney(
            businessCents(read, rate, span.fromMs, span.untilMs, zoneNow),
            localeNow,
        )
        val first = rate.yearStart.yearBeginning(localDateOf(nowMs, zoneNow))
        val year = first.yearNumber()
        val yearLabel =
            if (rate.yearStart.month == 1 && rate.yearStart.day == 1) {
                "$year"
            } else {
                "$year–${((year + 1) % YEARS_IN_CENTURY).toString().padStart(2, '0')}"
            }
        val unit = if (rate.unit == DistanceUnit.MILES) "mi" else "km"
        return "${formatShortMonthName(month, localeNow)} ${priced(monthSpan)} · " +
            "$yearLabel ${priced(yearSpan)} at ${formatRate(rate.cents, localeNow)}/$unit"
    }
}

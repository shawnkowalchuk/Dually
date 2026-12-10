package com.shawnkowalchuk.milo.platform.car

import com.shawnkowalchuk.milo.R
import com.shawnkowalchuk.milo.core.allowance.AllowanceRate
import com.shawnkowalchuk.milo.core.allowance.formatWholeMoney
import com.shawnkowalchuk.milo.core.schedule.CategoryChoice
import com.shawnkowalchuk.milo.core.schedule.OwnCategory
import com.shawnkowalchuk.milo.core.schedule.TripCategory
import com.shawnkowalchuk.milo.core.schedule.WorkSchedule
import com.shawnkowalchuk.milo.core.schedule.categoryWhileRecorded
import com.shawnkowalchuk.milo.core.schedule.nextChoice
import com.shawnkowalchuk.milo.core.util.DistanceUnit
import com.shawnkowalchuk.milo.core.util.daySpan
import com.shawnkowalchuk.milo.core.util.formatDistance
import com.shawnkowalchuk.milo.core.util.formatMonthName
import com.shawnkowalchuk.milo.core.util.formatTenths
import com.shawnkowalchuk.milo.core.util.monthSpan
import com.shawnkowalchuk.milo.core.util.wholeHoursAndMinutes
import com.shawnkowalchuk.milo.data.settings.RunningTripCategory
import com.shawnkowalchuk.milo.data.trip.Trip
import com.shawnkowalchuk.milo.data.trip.businessCents
import com.shawnkowalchuk.milo.data.trip.categoryTotals
import com.shawnkowalchuk.milo.data.trip.todayTrips
import com.shawnkowalchuk.milo.platform.system.PreflightProblem
import com.shawnkowalchuk.milo.platform.trip.CurrentTrip
import com.shawnkowalchuk.milo.platform.trip.ParkedTruckWatch
import com.shawnkowalchuk.milo.platform.trip.StartFailure
import com.shawnkowalchuk.milo.platform.trip.TripActivity
import com.shawnkowalchuk.milo.platform.trip.TripTrigger
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

// What the Android Auto screen shows, decided from the trip controller's state, the month's
// trips and the rate. Plain values and pure functions, so every state is tested
// without a car. Only the choice of words is made here: the words themselves are in strings.xml.
//
// Every figure is already rounded to what the screen prints (kilometres to one decimal, time to
// whole minutes). Two contents are therefore equal exactly when the screen would look the same,
// which is how the screen knows that there is nothing to redraw.

/**
 * The status line: the "This trip" row's words while no trip is open, and the start of them
 * while one is. The home-screen widget prints it too. Each constant is one sentence in
 * strings.xml.
 *
 * @param startRefused true for the lines that say the last attempt to start a trip was refused.
 */
enum class CarStatus(val textRes: Int, val startRefused: Boolean = false) {
    /** A trip is being recorded, and nothing says the truck is not connected. */
    RECORDING(R.string.car_status_recording),

    /**
     * A trip is being recorded while the trip rules believe the truck's Bluetooth is not
     * connected: a trip started by hand that the truck has not joined, or one that Android Auto
     * alone is holding open.
     */
    RECORDING_WITHOUT_TRUCK(R.string.car_status_recording_without_truck),

    /** The grace period: the truck has gone and the trip ends unless it comes back. */
    WAITING_FOR_TRUCK(R.string.car_status_waiting_for_truck),

    /**
     * No trip: the truck stood still, so its trip was ended, and it is still connected. MilO is
     * watching its position, and the next trip starts when it moves.
     */
    PARKED_WAITING(R.string.car_status_parked_waiting),

    /** The same, for so long that MilO has stopped watching: the button starts a trip. */
    PARKED_NOT_WATCHED(R.string.car_status_parked_not_watched),

    /** No trip, and nothing known that explains it (ended by hand, or not yet read). */
    NOT_RECORDING(R.string.car_status_not_recording),

    /** No trip, and the trip rules believe the truck's Bluetooth is not connected. */
    TRUCK_NOT_CONNECTED(R.string.car_status_truck_not_connected),

    /** No trip, and the setup checklist says a trip may not start by itself. */
    SETUP_INCOMPLETE(R.string.car_status_setup_incomplete),

    REFUSED_LOCATION_PERMISSION(R.string.car_status_refused_location_permission, true),
    REFUSED_BACKGROUND_LOCATION(R.string.car_status_refused_background_location, true),
    REFUSED_LOCATION_OFF(R.string.car_status_refused_location_off, true),
    REFUSED_BATTERY_RESTRICTED(R.string.car_status_refused_battery_restricted, true),
    REFUSED_BLUETOOTH_PERMISSION(R.string.car_status_refused_bluetooth_permission, true),

    /** The preflight passed and Android still refused the foreground service. */
    REFUSED_BY_ANDROID(R.string.car_status_refused_by_android, true),
}

/**
 * The screen's one button. It is the same manual override as the phone's Start trip / End trip
 * button and sends the same triggers, so a trip started here is the same kind of manual trip.
 * The labels are the phone's own strings, so the two surfaces cannot word it differently.
 *
 * @param source what the event log calls a press. The trip controller writes it into the
 * trigger's line, which is how every press on the car screen ends up in the log.
 */
enum class CarAction(val labelRes: Int, val trigger: TripTrigger, val source: String) {
    START_TRIP(R.string.home_start_trip, TripTrigger.MANUAL_START, "Android Auto Start button"),
    END_TRIP(R.string.home_end_trip, TripTrigger.MANUAL_END, "Android Auto End button"),
}

/**
 * The trip in progress as the "This trip" row prints it.
 *
 * @param kilometres the trip's distance, the number only, with one decimal, from
 * [formatDistance]. It is in the unit of the content it is part of ([CarScreenContent.unit]),
 * kilometres or miles: the name is from when kilometres were the only unit.
 * @param hours and [minutes] the time since the trip started, in whole minutes.
 */
data class TripFigures(val kilometres: String, val hours: Long, val minutes: Long)

/**
 * The "Business" row as it is printed (since 2026-10-09, Shawn: "it should have all the stuff
 * on the home screen less todays trips"): what Home's tiles show of today and of the month, with
 * the month's dollars. Until then the row was "Today" and counted every finished trip, Business
 * and Personal together.
 *
 * **The odometer is added to it by the screen** ([CarScreenContent.odometer], since 2026-11-12,
 * Shawn: "vehicle mileage would be nice so that i could see if it was out easier"). On
 * 2026-10-09 it made the line too long for the smallest car display (800 by 480): the line
 * wrapped and the car put scroll arrows beside the rows. So while the odometer is shown the
 * dollars are left out and the month is named short (his choice: "Drop the dollars").
 *
 * @param today and [month] today's and the month's Business distance, the numbers only, with
 * one decimal: the sum of the trips' own figures, each rounded to a tenth first, like every
 * total on the phone and on the report.
 * @param monthName the month's name in the phone's language: "October".
 * @param shortMonthName the same, short, for the line with the odometer: "Oct.".
 * @param dollars the month's Business kilometres priced at the rate set in Settings, as the
 * widget and Home price them ("$289"), or null while the rate cannot be read.
 * @param unit the unit the two distances are in. Figures made in another unit than the
 * content's are not shown ([carScreenContent]).
 */
data class BusinessFigures(
    val today: String,
    val monthName: String,
    val shortMonthName: String,
    val month: String,
    val dollars: String?,
    val unit: DistanceUnit,
)

/**
 * What the "Business" row is made from.
 *
 * @param date today, and [zone] the phone's time zone: a trip belongs to the day and the month
 * it started in, as on the Trips screen.
 * @param trips every trip that started from [pricingFromMs] of the month of [date] to the
 * month's end, whatever its status: the month's, and those its money depends on with a second
 * rate.
 * @param rate the rate set in Settings, or null if the settings could not be read.
 */
class BusinessInput(
    val date: LocalDate,
    val zone: ZoneId,
    val trips: List<Trip>,
    val rate: AllowanceRate?,
)

/**
 * The "Business" row's figures. Nothing is counted by a rule of the car's own: today's trips
 * are picked and added up as Home's Today tile does (`todayTrips`, `categoryTotals`), the month
 * as Home's month tile and the report do, and the money as the widget does (`businessCents`).
 */
fun businessFigures(input: BusinessInput, locale: Locale, unit: DistanceUnit): BusinessFigures {
    val day = daySpan(input.date, input.zone)
    val month = monthSpan(YearMonth.from(input.date), input.zone)
    val monthTrips =
        input.trips.filter { it.startedAtMs >= month.fromMs && it.startedAtMs < month.untilMs }
    val startedToday =
        monthTrips.filter { it.startedAtMs >= day.fromMs && it.startedAtMs < day.untilMs }
    return BusinessFigures(
        today = formatTenths(todayTrips(startedToday).totals(unit).business.tenths, locale),
        monthName = formatMonthName(YearMonth.from(input.date), locale),
        shortMonthName = input.date.month.getDisplayName(TextStyle.SHORT, locale),
        month = formatTenths(categoryTotals(monthTrips, unit).business.tenths, locale),
        dollars =
            input.rate?.let {
                formatWholeMoney(
                    businessCents(input.trips, it, month.fromMs, month.untilMs, input.zone),
                    locale,
                )
            },
        unit = unit,
    )
}

/**
 * Everything the screen shows that can change. The two row titles and the header are not
 * here: they never change, which is what lets the car treat every redraw as a refresh.
 *
 * @param trip null when no trip is open.
 * @param business null while the month's trips have not been read, or could not be.
 * @param unit the unit the figures are in, and are to be written with (since 2026-10-07).
 * It is part of the content, so a change of the unit in Settings is a change that is drawn at
 * once, not one that waits like a trip's running figures.
 * @param category what the trip being recorded will be saved as (since 2026-11-12): Shawn's
 * choice for it, or else what the work hours make of its start, as Home's pill says it. Null
 * with no trip, or while the schedule has not been read.
 * @param switchTo the second button while a trip is recorded: the other category, for the
 * trip it was drawn for. Null when [category] is.
 * @param odometer the vehicle's odometer now, in whole units of [unit], or null before its
 * first reading or while it has not been worked out.
 */
data class CarScreenContent(
    val status: CarStatus,
    val trip: TripFigures?,
    val business: BusinessFigures?,
    val action: CarAction,
    val unit: DistanceUnit,
    val category: TripCategory? = null,
    val switchTo: CategorySwitch? = null,
    val odometer: CarOdometer? = null,
    /** One's own category the trip will be saved in, by name (2026-12-09), or null. */
    val categoryName: String? = null,
)

/**
 * The second button (since 2026-11-12, Shawn: "i couldnt see if it was a business or personal
 * trip and or switch it on the screen"): "Make Personal" on a Business trip, "Make Business" on
 * a Personal one. A press stores the choice for the trip being recorded exactly as Home's pill
 * does (`setRunningTripCategory`), so the trip is saved as that when it ends, set by hand.
 */
data class CategorySwitch(val tripId: Long, val to: TripCategory, val name: String? = null)

/**
 * The odometer as the car prints it: the whole number in the phone's language ("102,684") and
 * the unit it was worked out in. A figure in another unit than the content's is not shown.
 */
data class CarOdometer(val value: String, val unit: DistanceUnit)

/**
 * What the trip being recorded will be saved as, as Home works it out (`categoryWhileRecorded`):
 * the choice stored for this trip, or else the work hours by its start.
 */
fun carTripCategory(
    activity: TripActivity,
    running: RunningTripCategory?,
    schedule: WorkSchedule?,
    zone: ZoneId,
): TripCategory? {
    val trip = activity.trip ?: return null
    val chosen = running?.takeIf { it.tripId == trip.tripId }?.category
    return categoryWhileRecorded(trip.startedAtMs, chosen, schedule, zone)
}

/**
 * The screen's content for one moment.
 *
 * @param business the "Business" row's figures ([businessFigures]), or null if they are not
 * known. The home-screen widget, which shows the same status, trip and button, passes none.
 * @param setupNeedsAttention the home screen's rule (`needsAttention`): a required row of the
 * setup checklist is not in order.
 * @param locale decides the decimal separator of the distance figures.
 * @param unit the unit chosen in Settings: the figures are worked out and written in it.
 * @param category what the trip will be saved as ([carTripCategory]); the widget passes none.
 * @param odometer the odometer now; the widget passes none.
 */
fun carScreenContent(
    activity: TripActivity,
    business: BusinessFigures?,
    setupNeedsAttention: Boolean,
    nowMs: Long,
    locale: Locale,
    unit: DistanceUnit,
    category: TripCategory? = null,
    odometer: CarOdometer? = null,
    categoryName: String? = null,
    own: List<OwnCategory> = emptyList(),
): CarScreenContent {
    val trip = activity.trip
    val shownCategory = category.takeIf { trip != null }
    val shownName = categoryName.takeIf { shownCategory != null }
    return CarScreenContent(
        status = carStatus(activity, setupNeedsAttention),
        trip = trip?.let { tripFigures(it, nowMs, locale, unit) },
        // Right after the unit was changed in Settings the figures in hand are still in the
        // other one. They are not shown under this one's name: the row says "Not available".
        business = business?.takeIf { it.unit == unit },
        // One button, because exactly one of the two makes sense at any moment. End is offered
        // for as long as a trip is open, the grace period included, as on the phone.
        action = if (trip == null) CarAction.START_TRIP else CarAction.END_TRIP,
        unit = unit,
        category = shownCategory,
        switchTo =
            if (trip != null && shownCategory != null) {
                // The next in the cycle, one's own categories included (2026-12-09).
                nextChoice(CategoryChoice(shownCategory, shownName), own).let {
                    CategorySwitch(trip.tripId, it.kind, it.name)
                }
            } else {
                null
            },
        odometer = odometer?.takeIf { it.unit == unit },
        categoryName = shownName,
    )
}

/**
 * Whether [next] differs from this content only in the running figures of a trip that is open
 * in both: its distance and time, and the odometer it moves. Such a change waits for the gap
 * between refreshes; any other change (the status, the buttons, a trip starting or ending, the
 * Business row's figures) is drawn at once.
 */
fun CarScreenContent?.differsOnlyInTripFigures(next: CarScreenContent): Boolean =
    this != null && trip != null && next.trip != null &&
        (trip != next.trip || odometer != next.odometer) &&
        copy(trip = next.trip, odometer = next.odometer) == next

/**
 * One line, so the most telling thing wins. An open trip comes first: while one is recording,
 * what stood in the way earlier no longer matters. With no trip, a truck that MilO is waiting
 * beside comes next: that is no failure, and the next trip starts by itself. Then a refused
 * start, which is the most exact explanation, then a setup that is not in order, then the truck.
 */
private fun carStatus(activity: TripActivity, setupNeedsAttention: Boolean): CarStatus {
    val trip = activity.trip
    val failure = activity.startFailure
    return when {
        trip != null && trip.waitingForTruck -> CarStatus.WAITING_FOR_TRUCK
        trip != null && activity.truckConnected == false -> CarStatus.RECORDING_WITHOUT_TRUCK
        trip != null -> CarStatus.RECORDING
        activity.parked == ParkedTruckWatch.WAITING_TO_MOVE -> CarStatus.PARKED_WAITING
        failure != null -> refusalStatus(failure)
        setupNeedsAttention -> CarStatus.SETUP_INCOMPLETE
        activity.parked == ParkedTruckWatch.NO_LONGER_WATCHED -> CarStatus.PARKED_NOT_WATCHED
        activity.truckConnected == false -> CarStatus.TRUCK_NOT_CONNECTED
        else -> CarStatus.NOT_RECORDING
    }
}

/**
 * The row has room for one reason, so the first thing the preflight found is named. The phone's
 * home screen lists them all.
 */
private fun refusalStatus(failure: StartFailure): CarStatus =
    when (failure.problems.firstOrNull()) {
        PreflightProblem.LOCATION_PERMISSION_MISSING -> CarStatus.REFUSED_LOCATION_PERMISSION
        PreflightProblem.BACKGROUND_LOCATION_MISSING -> CarStatus.REFUSED_BACKGROUND_LOCATION
        PreflightProblem.LOCATION_SWITCHED_OFF -> CarStatus.REFUSED_LOCATION_OFF
        PreflightProblem.BACKGROUND_RESTRICTED -> CarStatus.REFUSED_BATTERY_RESTRICTED
        PreflightProblem.BLUETOOTH_PERMISSION_MISSING -> CarStatus.REFUSED_BLUETOOTH_PERMISSION
        null -> CarStatus.REFUSED_BY_ANDROID
    }

private fun tripFigures(
    trip: CurrentTrip,
    nowMs: Long,
    locale: Locale,
    unit: DistanceUnit,
): TripFigures {
    // Whole minutes, rounded down, and never negative: the phone's clock can be set back while
    // a trip is open.
    val sinceStart = wholeHoursAndMinutes(nowMs - trip.startedAtMs)
    return TripFigures(
        kilometres = formatDistance(trip.distanceMetres, unit, locale),
        hours = sinceStart.hours,
        minutes = sinceStart.minutes,
    )
}

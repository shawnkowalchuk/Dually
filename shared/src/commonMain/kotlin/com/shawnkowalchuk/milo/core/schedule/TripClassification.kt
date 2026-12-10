package com.shawnkowalchuk.milo.core.schedule

import com.shawnkowalchuk.milo.core.time.DayOfWeek
import com.shawnkowalchuk.milo.core.time.LocalTime
import com.shawnkowalchuk.milo.core.time.ZoneId
import com.shawnkowalchuk.milo.core.time.compareTimes
import com.shawnkowalchuk.milo.core.time.timeOf

// Business or Personal, from when a trip started. Pure functions: the same rule sorts a trip
// when it is finalised and catches up the trips recorded before there was a schedule.
//
// Nothing here is asked while a trip is being recorded. A trip starts and runs by the trip
// rules alone (ADR-002); the schedule only decides what the finished trip is saved as.

/**
 * What the work schedule makes of one trip.
 *
 * @param ranPastSchedule true for a Business trip that was still running when its day's hours
 * ended. It was recorded to its end all the same. Never true for a Personal trip.
 */
data class TripClassification(val category: TripCategory, val ranPastSchedule: Boolean)

/**
 * Sorts a trip by its **start**, read as a day and a time of day in [zone], the phone's time
 * zone: Business if that day is tracked and the time is at or after the day's start and before
 * its end, otherwise Personal. A trip that starts on the stroke of the start time is Business;
 * one that starts on the stroke of the end time is Personal.
 *
 * Only the start decides. A truck that connects at 07:55 for a drive at 08:05 is one trip that
 * started at 07:55, and is Personal until Shawn marks it otherwise. What started the trip, the
 * truck or a Start button, makes no difference.
 *
 * A Business trip has run past the schedule if it ended after the end time **of the day it
 * started on**. That moment is worked out as a point in time, not as a time of day, so a trip
 * that runs past midnight is judged against the day it began, and a day on which the clocks
 * change is as long as it really was.
 *
 * @param startedAtMs and [endedAtMs] are wall-clock milliseconds since 1970, as stored.
 * @param endedAtMs null for a trip without a stored end, which is never flagged.
 */
fun classifyTrip(
    startedAtMs: Long,
    endedAtMs: Long?,
    schedule: WorkSchedule,
    zone: ZoneId,
): TripClassification {
    val hoursEndMs =
        workHoursEndMs(startedAtMs, schedule, zone)
            ?: return TripClassification(TripCategory.PERSONAL, ranPastSchedule = false)
    return TripClassification(
        category = TripCategory.BUSINESS,
        ranPastSchedule = endedAtMs != null && endedAtMs > hoursEndMs,
    )
}

/**
 * When the work hours end for a trip that started at [startedAtMs], as a point in time, if the
 * hours make that trip Business ([classifyTrip]); null for a trip they make Personal. Past this
 * moment a Business trip has run past the schedule.
 */
expect fun workHoursEndMs(startedAtMs: Long, schedule: WorkSchedule, zone: ZoneId): Long?

/**
 * Whether a finished trip is asked about with the work-hours notification (since 2026-11-03;
 * Shawn: "im leaving work early by 5 minutes that trip should be flagged and i should get some
 * prompt if i want to change to personal"): saved as Business by the hours, run past them, and
 * not chosen by hand, on Home, on Trips or from the notification during the drive.
 */
fun asksAboutPastHours(
    category: TripCategory?,
    ranPastSchedule: Boolean,
    setByHand: Boolean,
): Boolean = category == TripCategory.BUSINESS && ranPastSchedule && !setByHand

/**
 * The two settings a trip is put away by when it is finalised.
 *
 * @param ignoreOutsideSchedule false saves a trip that started outside the schedule as
 * Personal; true has it discarded instead ("Ignore them" on the Settings screen).
 */
data class FilingRules(val schedule: WorkSchedule, val ignoreOutsideSchedule: Boolean)

/**
 * How a trip is put away at the moment it is finalised.
 *
 * @param classification what the schedule made of it, or null if there was no schedule to go by
 * (the settings could not be read). The trip then stays unsorted, and the catch-up at a later
 * process start sorts it.
 * @param ignored true if the trip is to be stored as discarded for one reason only: it turned
 * out Personal while trips outside the schedule are set to be ignored. Its fixes, its distance
 * and its times are stored as for any trip, so it can be found among the discarded trips and
 * counted after all.
 * @param byHand true when Shawn chose the category while the trip was recorded (since
 * 2026-10-16): it is then stored as set by hand, so that nothing sorts it again.
 */
data class TripFiling(
    val classification: TripClassification?,
    val ignored: Boolean,
    val byHand: Boolean = false,
)

/**
 * Decides how a trip that has just ended is put away. This is the only place the "ignore"
 * setting is applied, and it is applied to a trip that was recorded in full: the schedule never
 * stops a trip from starting or from being recorded.
 *
 * @param kept false if the trip rules have already discarded the trip (too short, or a start
 * that was never confirmed). Such a trip is sorted too, so that it has its category if it is
 * counted after all, but it is never marked as ignored: it is discarded for another reason.
 * @param rules null if the settings could not be read.
 * @param chosen the category Shawn chose on Home while the trip was recorded, or null (since
 * 2026-10-16, his choice "Your tap always wins"). It is what the trip is saved as, set by hand,
 * whatever the hours say, and it is never ignored: he decided about this trip himself. A
 * Business trip he chose runs past the schedule only if the hours make it Business too.
 */
fun fileTrip(
    startedAtMs: Long,
    endedAtMs: Long,
    kept: Boolean,
    rules: FilingRules?,
    zone: ZoneId,
    chosen: TripCategory? = null,
): TripFiling {
    if (chosen != null) {
        val byHours = rules?.let { classifyTrip(startedAtMs, endedAtMs, it.schedule, zone) }
        val ranPast =
            chosen == TripCategory.BUSINESS &&
                byHours?.category == TripCategory.BUSINESS &&
                byHours.ranPastSchedule
        return TripFiling(TripClassification(chosen, ranPast), ignored = false, byHand = true)
    }
    if (rules == null) return TripFiling(classification = null, ignored = false)
    val classification = classifyTrip(startedAtMs, endedAtMs, rules.schedule, zone)
    val personal = classification.category == TripCategory.PERSONAL
    return TripFiling(classification, ignored = kept && personal && rules.ignoreOutsideSchedule)
}

/**
 * What Home says the trip being recorded is (since 2026-10-16): what Shawn chose for it, or
 * else what the hours would make of it now, by its start. Null with neither (no schedule read).
 */
fun categoryWhileRecorded(
    startedAtMs: Long,
    chosen: TripCategory?,
    schedule: WorkSchedule?,
    zone: ZoneId,
): TripCategory? =
    chosen ?: schedule?.let { classifyTrip(startedAtMs, endedAtMs = null, it, zone).category }

/**
 * 23:59, the latest end a day's hours can have. Since 2026-12-09 hours that end then run to
 * midnight: a trip that starts in the day's last minute is Business too, and with the next day
 * tracked from 00:00 the hours run on into it, so that a driver who works nights, or all day
 * every day, has no gap at midnight (a driver's request from the UK, "business mileage 24/7").
 */
val LAST_MINUTE: LocalTime = timeOf(23, 59)

/** Whether these hours run to midnight ([LAST_MINUTE]). */
fun DayHours.runsToMidnight(): Boolean = compareTimes(end, LAST_MINUTE) == 0

/** Whether a trip that starts at [time] on this day is inside its hours. */
fun DayHours.covers(time: LocalTime): Boolean = tracked &&
    compareTimes(time, start) >= 0 &&
    (compareTimes(time, end) < 0 || runsToMidnight())

/**
 * Where the hours that hold a moment of [day] end: [daysLater] days on, at [end], or at the
 * first moment of that day when [end] is null.
 */
data class HoursEnd(val daysLater: Int, val end: LocalTime?)

private const val DAYS_IN_WEEK = 7

/**
 * Where the hours of [day] end, following them past midnight into each next day that is
 * tracked from 00:00 ([runsToMidnight]). A week of hours from 00:00 to 23:59 ends a week on.
 */
fun WorkSchedule.hoursEndFrom(day: DayOfWeek): HoursEnd {
    var hours = on(day)
    var current = day
    var later = 0
    val midnight = timeOf(0, 0)
    while (hours.runsToMidnight() && later < DAYS_IN_WEEK) {
        current = DayOfWeek.entries[(current.ordinal + 1) % DAYS_IN_WEEK]
        later++
        val next = on(current)
        if (!next.tracked || compareTimes(next.start, midnight) != 0) return HoursEnd(later, null)
        hours = next
    }
    return HoursEnd(later, hours.end)
}

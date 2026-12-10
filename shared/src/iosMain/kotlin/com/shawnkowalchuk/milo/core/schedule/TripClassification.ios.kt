package com.shawnkowalchuk.milo.core.schedule

import com.shawnkowalchuk.milo.core.time.ZoneId
import com.shawnkowalchuk.milo.core.time.epochMsOf
import com.shawnkowalchuk.milo.core.time.localDateTimeOf
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

actual fun workHoursEndMs(startedAtMs: Long, schedule: WorkSchedule, zone: ZoneId): Long? {
    val start = localDateTimeOf(startedAtMs, zone)
    val hours = schedule.on(start.dayOfWeek)
    if (!hours.covers(start.time)) return null
    val end = schedule.hoursEndFrom(start.dayOfWeek)
    val endDay = start.date.plus(end.daysLater, DateTimeUnit.DAY)
    // As on Android: an end time the clocks jump over moves on by the jump; an end time that
    // happens twice is the first.
    return epochMsOf(LocalDateTime(endDay, end.end ?: LocalTime(0, 0)), zone)
}

package com.shawnkowalchuk.milo.core.schedule

import java.time.Instant
import java.time.ZoneId

actual fun workHoursEndMs(startedAtMs: Long, schedule: WorkSchedule, zone: ZoneId): Long? {
    val start = Instant.ofEpochMilli(startedAtMs).atZone(zone)
    val hours = schedule.on(start.dayOfWeek)
    if (!hours.covers(start.toLocalTime())) return null
    val end = schedule.hoursEndFrom(start.dayOfWeek)
    val endDay = start.toLocalDate().plusDays(end.daysLater.toLong())
    // If the clocks jump over the end time itself, java.time moves it on by the length of the
    // jump; if the end time happens twice, it takes the first.
    val endMoment = end.end?.let { endDay.atTime(it).atZone(zone) } ?: endDay.atStartOfDay(zone)
    return endMoment.toInstant().toEpochMilli()
}

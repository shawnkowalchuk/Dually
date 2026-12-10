package com.shawnkowalchuk.milo.data.trip

import com.shawnkowalchuk.milo.core.allowance.AllowanceRate
import com.shawnkowalchuk.milo.core.allowance.RateYearStart
import com.shawnkowalchuk.milo.core.allowance.SecondRate
import com.shawnkowalchuk.milo.core.schedule.TripCategory
import com.shawnkowalchuk.milo.core.trip.TripStartCause
import com.shawnkowalchuk.milo.core.trip.TripStatus
import com.shawnkowalchuk.milo.core.util.DistanceUnit
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A span's Business money with a second rate: the distance driven earlier in the rate year,
 * before the span, decides which rate the span's distance is at (since 2026-12-09).
 */
class BusinessMoneyTest {
    private val london = ZoneId.of("Europe/London")
    private val uk = AllowanceRate(55, DistanceUnit.MILES, SecondRate(45, 10_000))

    private fun at(dateTime: String): Long =
        LocalDateTime.parse(dateTime).atZone(london).toInstant().toEpochMilli()

    private fun trip(start: String, miles: Double, category: TripCategory = TripCategory.BUSINESS) =
        Trip(
            startedAtMs = at(start),
            endedAtMs = at(start) + 3_600_000,
            status = TripStatus.FINISHED,
            startedBy = TripStartCause.TRUCK,
            truckSeen = true,
            distanceMetres = miles * 1_609.344,
            category = category,
        )

    private val earlier = trip("2026-03-02T09:00", 9_000.0)
    private val march = trip("2026-03-20T09:00", 2_000.0)

    @Test
    fun `distance earlier in the rate year moves the span's distance to the second rate`() {
        // 9,000 miles before, 2,000 in the span: 1,000 at 55p and 1,000 at 45p, £1,000.
        val cents =
            businessCents(
                listOf(earlier, march),
                uk,
                at("2026-03-15T00:00"),
                at("2026-04-01T00:00"),
                london,
            )

        assertEquals(100_000L, cents)
    }

    @Test
    fun `a rate year that starts on 6 April forgets the distance before it`() {
        val april6 = uk.copy(yearStart = RateYearStart(4, 6))
        val april = trip("2026-04-10T09:00", 2_000.0)
        val cents =
            businessCents(
                listOf(earlier, march, april),
                april6,
                at("2026-04-01T00:00"),
                at("2026-05-01T00:00"),
                london,
            )

        // The 11,000 miles of March were in the year before: April's 2,000 are all at 55p.
        assertEquals(110_000L, cents)
    }

    @Test
    fun `Personal trips are not priced and do not count toward the first rate's distance`() {
        val personal = trip("2026-03-03T09:00", 9_000.0, TripCategory.PERSONAL)
        val cents =
            businessCents(
                listOf(personal, march),
                uk,
                at("2026-03-15T00:00"),
                at("2026-04-01T00:00"),
                london,
            )

        assertEquals(110_000L, cents)
    }
}

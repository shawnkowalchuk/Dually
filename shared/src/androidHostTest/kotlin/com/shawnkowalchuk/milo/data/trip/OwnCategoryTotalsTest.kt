package com.shawnkowalchuk.milo.data.trip

import com.shawnkowalchuk.milo.core.schedule.CategoryChoice
import com.shawnkowalchuk.milo.core.schedule.OwnCategory
import com.shawnkowalchuk.milo.core.schedule.TripCategory
import com.shawnkowalchuk.milo.core.trip.TripStartCause
import com.shawnkowalchuk.milo.core.trip.TripStatus
import com.shawnkowalchuk.milo.core.util.DistanceUnit
import org.junit.Assert.assertEquals
import org.junit.Test

/** One's own categories each have a total, and stay in their kind's total too (2026-12-09). */
class OwnCategoryTotalsTest {
    private fun trip(
        km: Double,
        kind: TripCategory,
        name: String? = null,
        status: TripStatus = TripStatus.FINISHED,
    ) = Trip(
        startedAtMs = 0,
        endedAtMs = 1,
        status = status,
        startedBy = TripStartCause.TRUCK,
        truckSeen = true,
        distanceMetres = km * 1_000,
        category = kind,
        categoryName = name,
    )

    private val own =
        listOf(
            OwnCategory("Medical", TripCategory.PERSONAL),
            OwnCategory("Clients", TripCategory.BUSINESS),
        )

    @Test
    fun `each category adds up its counted trips, in the list's order, then others by name`() {
        val trips =
            listOf(
                trip(10.0, TripCategory.BUSINESS, "Clients"),
                trip(5.0, TripCategory.PERSONAL, "Medical"),
                trip(2.5, TripCategory.PERSONAL, "Medical"),
                trip(7.0, TripCategory.PERSONAL, "Moving"),
                trip(3.0, TripCategory.BUSINESS),
                trip(9.0, TripCategory.PERSONAL, "Medical", TripStatus.DELETED),
            )

        val totals = ownCategoryTotals(trips, DistanceUnit.KILOMETRES, own)

        assertEquals(
            listOf(
                OwnCategoryTotal(CategoryChoice(TripCategory.PERSONAL, "Medical"), Tally(2, 75)),
                OwnCategoryTotal(CategoryChoice(TripCategory.BUSINESS, "Clients"), Tally(1, 100)),
                OwnCategoryTotal(CategoryChoice(TripCategory.PERSONAL, "Moving"), Tally(1, 70)),
            ),
            totals,
        )
        // And they are in the Business and Personal totals as well.
        val byKind = categoryTotals(trips, DistanceUnit.KILOMETRES)
        assertEquals(Tally(2, 130), byKind.business)
        assertEquals(Tally(3, 145), byKind.personal)
    }
}

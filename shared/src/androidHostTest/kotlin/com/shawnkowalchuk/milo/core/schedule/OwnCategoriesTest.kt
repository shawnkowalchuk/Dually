package com.shawnkowalchuk.milo.core.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** One's own trip categories and the cycle a tap steps through (2026-12-09). */
class OwnCategoriesTest {
    private val business = CategoryChoice(TripCategory.BUSINESS)
    private val personal = CategoryChoice(TripCategory.PERSONAL)
    private val medical = OwnCategory("Medical", TripCategory.PERSONAL)
    private val clients = OwnCategory("Clients", TripCategory.BUSINESS)
    private val own = listOf(medical, clients)

    @Test
    fun `with none of one's own the tap goes from Business to Personal and back`() {
        assertEquals(personal, nextChoice(business, emptyList()))
        assertEquals(business, nextChoice(personal, emptyList()))
    }

    @Test
    fun `the tap steps through Business, Personal, then one's own in order, then Business`() {
        val medicalChoice = CategoryChoice(TripCategory.PERSONAL, "Medical")
        val clientsChoice = CategoryChoice(TripCategory.BUSINESS, "Clients")

        assertEquals(personal, nextChoice(business, own))
        assertEquals(medicalChoice, nextChoice(personal, own))
        assertEquals(clientsChoice, nextChoice(medicalChoice, own))
        assertEquals(business, nextChoice(clientsChoice, own))
    }

    @Test
    fun `a category not on this phone's list goes on from its kind`() {
        val elsewhere = CategoryChoice(TripCategory.PERSONAL, "Moving")

        assertEquals(CategoryChoice(TripCategory.PERSONAL, "Medical"), nextChoice(elsewhere, own))
        assertEquals(personal, nextChoice(CategoryChoice(TripCategory.BUSINESS, "Gone"), own))
    }

    @Test
    fun `a new name is trimmed and must be new, not blank and not too long`() {
        val reserved = listOf("Business", "Personal")

        assertEquals("Charity runs", newCategoryName("  Charity   runs ", own, reserved))
        assertNull(newCategoryName("   ", own, reserved))
        assertNull(newCategoryName("medical", own, reserved))
        assertNull(newCategoryName("BUSINESS", own, reserved))
        assertNull(newCategoryName("x".repeat(MAX_CATEGORY_NAME_LENGTH + 1), own, reserved))
    }
}

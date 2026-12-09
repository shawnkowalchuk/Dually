package com.shawnkowalchuk.milo.core.allowance

import com.shawnkowalchuk.milo.core.util.DistanceUnit
import java.time.LocalDate.of as dateOf
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Business distance priced at the rate set in Settings, for reference: per kilometre or per
 * mile, with a second rate after a distance in a year (since 2026-12-09).
 */
class BusinessAllowanceTest {
    @Test
    fun `out of the box the rate is 70 cents`() {
        assertEquals(70, DEFAULT_CENTS_PER_KM)
    }

    @Test
    fun `with one rate every kilometre is at the same rate, however many came before`() {
        // 123.4 km at 70 cents: $86.38.
        assertEquals(8_638L, priced(AllowanceRate(), 1_234))
        // 6,000 km, well past the CRA's 5,000: still 70 cents each.
        assertEquals(420_000L, priced(AllowanceRate(), 60_000))
    }

    @Test
    fun `cents are rounded once, at the end`() {
        // 0.1 km at 73 cents is 7.3 cents: 7. Two of them are 14.6: 15.
        assertEquals(7L, priced(AllowanceRate(73), 1))
        assertEquals(15L, priced(AllowanceRate(73), 1, 1))
        assertEquals(0L, priced(AllowanceRate(), 0))
    }

    @Test
    fun `a rate a mile prices the kilometres as miles`() {
        // 160.9 km is 99.98 miles: at 55p a mile, £54.99.
        val uk = AllowanceRate(55, DistanceUnit.MILES)
        assertEquals(5_499L, priced(uk, 1_609))
    }

    @Test
    fun `the UK driver's two rates, 55p for the first 10,000 miles of the year and 45p after`() {
        val uk = AllowanceRate(55, DistanceUnit.MILES, SecondRate(45, 10_000))
        // 9,000 miles before the month, then 2,000 in it: 1,000 at 55p and 1,000 at 45p, £1,000.
        val sum = RatedDistance(uk)
        sum.add(tenthsOfMiles(9_000), counted = false)
        sum.add(tenthsOfMiles(2_000), counted = true)
        assertEquals(100_000L, sum.cents())
    }

    @Test
    fun `a new rate year starts the distance again from nothing`() {
        val uk = AllowanceRate(55, DistanceUnit.MILES, SecondRate(45, 10_000))
        val sum = RatedDistance(uk)
        sum.add(tenthsOfMiles(12_000), counted = false)
        sum.newYear()
        sum.add(tenthsOfMiles(100), counted = true)
        assertEquals(5_499L, sum.cents())
    }

    @Test
    fun `a rate year starts on its day, in the year a date is in or the one before`() {
        val april6 = RateYearStart(4, 6)
        assertEquals(dateOf(2026, 4, 6), april6.yearBeginning(dateOf(2026, 4, 6)))
        assertEquals(dateOf(2025, 4, 6), april6.yearBeginning(dateOf(2026, 4, 5)))
        assertEquals(dateOf(2026, 1, 1), RateYearStart().yearBeginning(dateOf(2026, 12, 31)))
        assertFalse(isValidYearStart(2, 29))
        assertFalse(isValidYearStart(13, 1))
        assertTrue(isValidYearStart(12, 31))
    }

    @Test
    fun `a rate moved to the other unit keeps what it is worth, rounded`() {
        val km = AllowanceRate(70, DistanceUnit.KILOMETRES, SecondRate(60, 16_093))
        val miles = km.inUnit(DistanceUnit.MILES)
        assertEquals(113, miles.cents)
        assertEquals(97, miles.second?.cents)
        assertEquals(10_000, miles.second?.after)
        assertEquals(113, centsIn(70, DistanceUnit.KILOMETRES, DistanceUnit.MILES))
        assertEquals(34, centsIn(55, DistanceUnit.MILES, DistanceUnit.KILOMETRES))
    }

    @Test
    fun `a distance for the second rate is typed whole`() {
        assertEquals(10_000, parseRateAfter("10000"))
        assertEquals(10_000, parseRateAfter(" 10,000 "))
        listOf("", "0", "abc", "1000001", "-5").forEach {
            assertNull("\"$it\"", parseRateAfter(it))
        }
    }

    private fun priced(rate: AllowanceRate, vararg tenthsKm: Long): Long {
        val sum = RatedDistance(rate)
        tenthsKm.forEach { sum.add(it, counted = true) }
        return sum.cents()
    }

    /** Whole miles as tenths of a kilometre, as a trip's distance is counted. */
    private fun tenthsOfMiles(miles: Long): Long = Math.round(miles * 16.09344)

    @Test
    fun `a rate is typed in money a kilometre or a mile`() {
        assertEquals(70, parseCentsPerKm("0.70"))
        assertEquals(70, parseCentsPerKm(".7"))
        assertEquals(70, parseCentsPerKm(" $0.70 "))
        assertEquals(73, parseCentsPerKm("0,73"))
        assertEquals(100, parseCentsPerKm("1"))
        assertEquals(100, parseCentsPerKm("1."))
        assertEquals(1, parseCentsPerKm("0.01"))
        assertEquals(500, parseCentsPerKm("5.00"))
        assertEquals(55, parseCentsPerKm("£0.55"))
    }

    @Test
    fun `what is not a rate in whole cents from a cent to five dollars is refused`() {
        listOf("", " ", "$", ".", "abc", "0.705", "0", "0.00", "5.01", "-0.70", "1.2.3", "70¢")
            .forEach { assertNull("\"$it\"", parseCentsPerKm(it)) }
    }

    @Test
    fun `a rate is written in the money of the phone's country, to the cent`() {
        assertEquals("$0.70", formatRate(70, Locale.CANADA))
        assertEquals("$0.05", formatRate(5, Locale.CANADA))
        assertEquals("$5.00", formatRate(500, Locale.CANADA))
        assertEquals("£0.55", formatRate(55, Locale.UK))
        assertEquals("$0.70", formatRate(70, Locale.ENGLISH))
    }

    @Test
    fun `money is whole and grouped`() {
        assertEquals("$1,235", formatWholeMoney(123_450, Locale.CANADA))
        assertEquals("$0", formatWholeMoney(49, Locale.CANADA))
        assertEquals("£1,235", formatWholeMoney(123_450, Locale.UK))
    }
}

package com.shawnkowalchuk.milo.core.allowance

import com.shawnkowalchuk.milo.core.text.Locale
import com.shawnkowalchuk.milo.core.text.formatText

// What the business kilometres would be worth at a rate per kilometre, for reference only
// (Shawn's request of 2026-10-07, for the home-screen widget). The report for the accountant
// stays in kilometres: accounts works the money out (the kickoff's "No money on the report"
// stands). Pure functions, tested without a phone.
//
// One rate set in Settings, 70¢ a kilometre out of the box: Shawn's choice of the day the widget
// was built ("lets just use .70 for a blended rate", then "Settings, starts at 0.70"). Since
// 2026-12-09 it can be a rate a mile, with a second rate after a distance in a year
// (AllowanceRate.kt), and the money is in the currency of the phone's country: "£0.55".

/** The rate out of the box, in cents a kilometre: Shawn's blended 70¢. */
const val DEFAULT_CENTS_PER_KM = 70

/** The lowest rate that can be set, in cents a kilometre. */
const val MIN_CENTS_PER_KM = 1

/** The highest rate that can be set, in cents a kilometre: anything more is taken for a typo. */
const val MAX_CENTS_PER_KM = 500

private const val CENTS_PER_DOLLAR = 100L

private const val HALF_A_DOLLAR_IN_CENTS = 50L

/** A rate is in whole cents: two digits after the decimal mark. */
private const val CENT_DIGITS = 2

/** Enough digits before the decimal mark for any rate, and far from a number that overflows. */
private const val MAX_WHOLE_DIGITS = 3

/**
 * A rate as typed, in dollars (pounds, euros) a kilometre or a mile ("0.70", ".7", "$0.73",
 * "£0.55"), in cents; null if it is not one, or is outside [MIN_CENTS_PER_KM] to [MAX_CENTS_PER_KM]. A comma counts as the decimal
 * mark too: a rate has no thousands to group. A third decimal is refused, not rounded: a rate is
 * in whole cents, and a rounded one would not be the one typed.
 */
fun parseCentsPerKm(typed: String): Int? {
    val bare = typed.trim().trimStart {
        it !in '0'..'9' && it != '.' && it != ',' && it != '-'
    }.trim()
        .replace(',', '.')
    val whole = bare.substringBefore('.')
    val fraction = bare.substringAfter('.', missingDelimiterValue = "")
    val wellFormed =
        (whole.isNotEmpty() || fraction.isNotEmpty()) &&
            whole.length <= MAX_WHOLE_DIGITS &&
            fraction.length <= CENT_DIGITS &&
            whole.all { it in '0'..'9' } &&
            fraction.all { it in '0'..'9' }
    if (!wellFormed) return null
    val cents =
        whole.ifEmpty { "0" }.toLong() * CENTS_PER_DOLLAR +
            fraction.padEnd(CENT_DIGITS, '0').toLong()
    return cents.takeIf { it in MIN_CENTS_PER_KM..MAX_CENTS_PER_KM }?.toInt()
}

/**
 * The sign of the money of [locale]'s country: "$" in Canada, "£" in the UK, "€" in France. "$"
 * for a language with no country, or a country whose money has no sign of its own.
 */
expect fun currencySymbolOf(locale: Locale): String

/**
 * A rate with two decimals, after the sign of the phone's money, with the decimal mark of
 * [locale]: "$0.70", "£0.55". Rates a kilometre and rates a mile are both written with it.
 */
fun formatRate(cents: Int, locale: Locale): String =
    currencySymbolOf(locale) + formatText(locale, "%.2f", cents / CENTS_PER_DOLLAR.toDouble())

/** Whole money with the thousands grouped as [locale] groups them, rounded: "$1,234", "£1,234". */
fun formatWholeMoney(cents: Long, locale: Locale): String = currencySymbolOf(locale) +
    formatText(locale, "%,d", (cents + HALF_A_DOLLAR_IN_CENTS) / CENTS_PER_DOLLAR)

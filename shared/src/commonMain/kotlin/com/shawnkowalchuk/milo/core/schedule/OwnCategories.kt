package com.shawnkowalchuk.milo.core.schedule

// A driver's own trip categories (since 2026-12-09, Shawn: "can we add a way to add more trip
// options for tagging, and when you click the business or personal it will cycle through
// them"). Each is a kind of Business or of Personal, chosen when it is made: a trip in one is
// that kind everywhere (the report, the money, the totals), and it also has its own total on
// Trips. The work schedule only ever files a trip as plain Business or Personal.

/** The most categories of one's own: a tap cycles through them all, so the list stays short. */
const val MAX_OWN_CATEGORIES = 8

/** The names a category of one's own may not have: plain Business and Personal. */
val PLAIN_CATEGORY_NAMES = listOf("Business", "Personal")

/** The longest name a category may have, in characters. */
const val MAX_CATEGORY_NAME_LENGTH = 30

/** A category of one's own: its [name] as typed and the [kind] its trips are. */
data class OwnCategory(val name: String, val kind: TripCategory)

/**
 * What a trip is, or can be marked as: plain Business or Personal when [name] is null, or one of
 * one's own categories, which is of [kind].
 */
data class CategoryChoice(val kind: TripCategory, val name: String? = null)

/** Plain Business, Plain Personal, then one's own categories in the order they were added. */
fun choicesOf(own: List<OwnCategory>): List<CategoryChoice> =
    TripCategory.entries.map { CategoryChoice(it) } + own.map { CategoryChoice(it.kind, it.name) }

/**
 * The choice after [current] in the cycle (Business, Personal, one's own, Business again). A
 * trip in a category that is not on this phone's list, one removed or added on another phone,
 * goes on from its kind as if it were plain.
 */
fun nextChoice(current: CategoryChoice, own: List<OwnCategory>): CategoryChoice {
    val all = choicesOf(own)
    val at = all.indexOf(current).takeIf { it >= 0 } ?: all.indexOf(CategoryChoice(current.kind))
    return all[(at + 1) % all.size]
}

/**
 * The name [typed] as a new category, or null when it is not one: blank, too long, or the name
 * of plain Business or Personal or of a category already on [own], in any case.
 */
fun newCategoryName(typed: String, own: List<OwnCategory>, reserved: List<String>): String? {
    val name = typed.trim().replace(Regex("\\s+"), " ")
    val taken = reserved + own.map { it.name }
    return name.takeIf {
        it.isNotEmpty() &&
            it.length <= MAX_CATEGORY_NAME_LENGTH &&
            taken.none { other -> other.equals(it, ignoreCase = true) }
    }
}

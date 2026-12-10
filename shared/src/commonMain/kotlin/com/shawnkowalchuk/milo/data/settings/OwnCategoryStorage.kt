package com.shawnkowalchuk.milo.data.settings

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.shawnkowalchuk.milo.core.schedule.MAX_CATEGORY_NAME_LENGTH
import com.shawnkowalchuk.milo.core.schedule.MAX_OWN_CATEGORIES
import com.shawnkowalchuk.milo.core.schedule.OwnCategory
import com.shawnkowalchuk.milo.core.schedule.TripCategory
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

// One's own trip categories (2026-12-09), in the settings file as one JSON list, in the order
// they were added: the order a tap cycles through them.

private val OWN_CATEGORIES = stringPreferencesKey("own_categories")

private val OwnCategoriesJson = Json { ignoreUnknownKeys = true }

@Serializable
private data class StoredCategory(val name: String, val business: Boolean)

/** As stored; none where none is, and what cannot be read, or is not a category, is left out. */
internal fun Preferences.readOwnCategories(): List<OwnCategory> =
    this[OWN_CATEGORIES]?.let(::ownCategoriesOf).orEmpty()

/**
 * The categories in [json], as stored here and in the backup's shared document (2026-12-09),
 * or null if it cannot be read. What is not a category is left out.
 */
fun ownCategoriesOf(json: String): List<OwnCategory>? {
    val read =
        try {
            OwnCategoriesJson.decodeFromString<List<StoredCategory>>(json)
        } catch (unreadable: SerializationException) {
            return null
        } catch (unreadable: IllegalArgumentException) {
            return null
        }
    return read
        .filter { it.name.isNotBlank() && it.name.length <= MAX_CATEGORY_NAME_LENGTH }
        .distinctBy { it.name.lowercase() }
        .take(MAX_OWN_CATEGORIES)
        .map {
            OwnCategory(it.name, if (it.business) TripCategory.BUSINESS else TripCategory.PERSONAL)
        }
}

/** Stores [categories] as one's own, in their order. At most [MAX_OWN_CATEGORIES]. */
suspend fun SettingsStore.setOwnCategories(categories: List<OwnCategory>) {
    require(categories.size <= MAX_OWN_CATEGORIES) { "At most $MAX_OWN_CATEGORIES categories" }
    dataStore.edit { it[OWN_CATEGORIES] = ownCategoriesJson(categories) }
}

/** [categories] as one JSON list, in their order. */
fun ownCategoriesJson(categories: List<OwnCategory>): String = OwnCategoriesJson.encodeToString(
    categories.map { StoredCategory(it.name, it.kind == TripCategory.BUSINESS) },
)

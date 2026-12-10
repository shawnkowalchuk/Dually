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
internal fun Preferences.readOwnCategories(): List<OwnCategory> {
    val stored = this[OWN_CATEGORIES] ?: return emptyList()
    val read =
        try {
            OwnCategoriesJson.decodeFromString<List<StoredCategory>>(stored)
        } catch (unreadable: SerializationException) {
            return emptyList()
        } catch (unreadable: IllegalArgumentException) {
            return emptyList()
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
    val stored = categories.map { StoredCategory(it.name, it.kind == TripCategory.BUSINESS) }
    dataStore.edit { it[OWN_CATEGORIES] = OwnCategoriesJson.encodeToString(stored) }
}

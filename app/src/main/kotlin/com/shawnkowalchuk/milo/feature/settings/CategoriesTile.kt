package com.shawnkowalchuk.milo.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.shawnkowalchuk.milo.R
import com.shawnkowalchuk.milo.core.designsystem.component.ChoiceButton
import com.shawnkowalchuk.milo.core.designsystem.component.RowButton
import com.shawnkowalchuk.milo.core.designsystem.component.TextEntry
import com.shawnkowalchuk.milo.core.designsystem.theme.MiloTheme
import com.shawnkowalchuk.milo.core.schedule.MAX_CATEGORY_NAME_LENGTH
import com.shawnkowalchuk.milo.core.schedule.MAX_OWN_CATEGORIES
import com.shawnkowalchuk.milo.core.schedule.OwnCategory
import com.shawnkowalchuk.milo.core.schedule.TripCategory

/**
 * What the tile of one's own trip categories can ask for (2026-12-09).
 *
 * @param onAdd stores a new category, a Business one if `business`; false, storing nothing, for
 * a name that is not a new one, or when the list is full.
 */
internal class CategoryActions(
    val onAdd: (name: String, business: Boolean) -> Boolean,
    val onRemove: (name: String) -> Unit,
)

/**
 * One's own trip categories, on the Trips page of Settings (2026-12-09, Shawn: "can we add a way
 * to add more trip options for tagging, and when you click the business or personal it will
 * cycle through them"): the list, each with its kind and a Remove button, and a field to add
 * one, Business or Personal. A category's kind cannot be changed: trips on a report already
 * sent cannot change, so it is removed and added again.
 */
@Composable
internal fun CategoriesTile(own: List<OwnCategory>, actions: CategoryActions) {
    SettingsFold(
        title = stringResource(R.string.settings_categories_label),
        summary =
            if (own.isEmpty()) {
                stringResource(R.string.settings_categories_none)
            } else {
                pluralStringResource(R.plurals.settings_categories_summary, own.size, own.size)
            },
        gap = MiloTheme.spacing.controlPadding,
    ) {
        Note(stringResource(R.string.settings_categories_note))
        own.forEach { category -> key(category.name) { CategoryRow(category, actions) } }
        if (own.isNotEmpty()) Note(stringResource(R.string.settings_category_removed_note))
        if (own.size < MAX_OWN_CATEGORIES) {
            NewCategory(actions)
        } else {
            Note(stringResource(R.string.settings_category_full, MAX_OWN_CATEGORIES))
        }
    }
}

@Composable
private fun CategoryRow(category: OwnCategory, actions: CategoryActions) {
    val kind =
        stringResource(
            if (category.kind == TripCategory.BUSINESS) {
                R.string.settings_category_business
            } else {
                R.string.settings_category_personal
            },
        )
    val spoken = stringResource(R.string.settings_category_remove_spoken, category.name)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MiloTheme.spacing.small),
    ) {
        Text(
            text = stringResource(R.string.settings_category_row, category.name, kind),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        RowButton(
            text = stringResource(R.string.settings_category_remove),
            onClick = { actions.onRemove(category.name) },
            // Every such button says "Remove": a screen reader is told which category.
            modifier = Modifier.semantics { contentDescription = spoken },
        )
    }
}

@Composable
private fun NewCategory(actions: CategoryActions) {
    var typed by rememberSaveable { mutableStateOf("") }
    var business by rememberSaveable { mutableStateOf(false) }
    var refused by rememberSaveable { mutableStateOf(false) }
    // A new field after each category added, so that it starts empty.
    var added by rememberSaveable { mutableIntStateOf(0) }
    key(added) {
        TextEntry(
            label = stringResource(R.string.settings_category_name),
            initialText = typed,
            onTextChange = {
                typed = it
                refused = false
            },
            maxLength = MAX_CATEGORY_NAME_LENGTH,
            lastField = true,
            error =
                stringResource(R.string.settings_category_refused, MAX_CATEGORY_NAME_LENGTH)
                    .takeIf { refused },
            placeholder = stringResource(R.string.settings_category_example),
        )
    }
    Note(stringResource(R.string.settings_category_kind))
    Column(
        modifier = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(MiloTheme.spacing.buttonGap),
    ) {
        ChoiceButton(
            text = stringResource(R.string.settings_category_personal),
            selected = !business,
            onSelect = { business = false },
        )
        ChoiceButton(
            text = stringResource(R.string.settings_category_business),
            selected = business,
            onSelect = { business = true },
        )
    }
    RowButton(
        text = stringResource(R.string.settings_category_add),
        onClick = {
            if (actions.onAdd(typed, business)) {
                typed = ""
                added++
            } else {
                refused = true
            }
        },
        modifier = Modifier.fillMaxWidth(),
        accent = true,
    )
}

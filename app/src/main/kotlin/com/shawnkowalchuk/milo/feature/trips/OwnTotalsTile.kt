package com.shawnkowalchuk.milo.feature.trips

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.shawnkowalchuk.milo.R
import com.shawnkowalchuk.milo.core.designsystem.component.Tile
import com.shawnkowalchuk.milo.core.designsystem.component.TileLabel
import com.shawnkowalchuk.milo.core.designsystem.text.distanceRes
import com.shawnkowalchuk.milo.core.schedule.TripCategory
import com.shawnkowalchuk.milo.core.util.DistanceUnit
import com.shawnkowalchuk.milo.core.util.formatTenths
import com.shawnkowalchuk.milo.data.trip.OwnCategoryTotal

/**
 * The month's total for each of one's own trip categories (2026-12-09, Shawn: each gets "own
 * totals, not on report"): "Medical · Personal", then "41.2 km · 3". Only while the month has a
 * trip in one. They are in the Business or Personal figures above as well.
 */
@Composable
internal fun OwnTotalsTile(totals: List<OwnCategoryTotal>, unit: DistanceUnit) {
    val locale = LocalConfiguration.current.locales[0]
    Tile(modifier = Modifier.fillMaxWidth()) {
        TileLabel(
            text = stringResource(R.string.trips_own_totals_label),
            modifier = Modifier.semantics { heading() },
        )
        totals.forEach { total ->
            val kind =
                stringResource(
                    if (total.choice.kind ==
                        TripCategory.BUSINESS
                    ) {
                        R.string.trip_business
                    } else {
                        R.string.trip_personal
                    },
                )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(
                        R.string.trips_own_total_name,
                        total.choice.name.orEmpty(),
                        kind,
                    ),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text =
                        stringResource(
                            R.string.trips_personal_value,
                            stringResource(
                                distanceRes(unit),
                                formatTenths(total.tally.tenths, locale),
                            ),
                            total.tally.count,
                        ),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

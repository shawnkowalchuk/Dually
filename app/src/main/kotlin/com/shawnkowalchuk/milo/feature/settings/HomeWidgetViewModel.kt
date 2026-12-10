package com.shawnkowalchuk.milo.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shawnkowalchuk.milo.core.allowance.AllowanceRate
import com.shawnkowalchuk.milo.core.allowance.DEFAULT_RATE_AFTER
import com.shawnkowalchuk.milo.core.allowance.RateYearStart
import com.shawnkowalchuk.milo.core.allowance.SecondRate
import com.shawnkowalchuk.milo.core.allowance.parseCentsPerKm
import com.shawnkowalchuk.milo.core.allowance.parseRateAfter
import com.shawnkowalchuk.milo.core.util.DistanceUnit
import com.shawnkowalchuk.milo.data.eventlog.EventCategory
import com.shawnkowalchuk.milo.data.eventlog.EventLogRepository
import com.shawnkowalchuk.milo.data.settings.MiloSettings
import com.shawnkowalchuk.milo.data.settings.SettingsStore
import com.shawnkowalchuk.milo.data.settings.changeAllowanceRate
import com.shawnkowalchuk.milo.data.settings.setHomeWidgetEnabled
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** How long the state stays current after the screen stopped watching it (a rotation). */
private const val KEEP_WATCHING_MS = 5_000L

/**
 * What the widget's tile shows.
 *
 * @param enabled whether the widget is offered (the switch).
 * @param canAskToAdd whether the home screen can be asked to add it with one tap.
 * @param rate the rate the money is priced at (since 2026-12-09 per km or per mile, with a
 * second rate and the day its year starts).
 * @param couldNotSave true if the last press could not be stored.
 * @param unit the unit distances are shown in. A rate typed now is a rate of it; a rate stored
 * in the other unit is shown in its own, with what it comes to in this one.
 */
data class HomeWidgetCardState(
    val enabled: Boolean,
    val canAskToAdd: Boolean,
    val rate: AllowanceRate,
    val couldNotSave: Boolean,
    val unit: DistanceUnit,
)

/**
 * The Settings screen's tile for the home-screen widget (2026-10-07): its switch, which is for
 * the whole widget, the rate its dollars are priced at, and a button that asks the home screen
 * to add it. A ViewModel of its own, like the other tiles' that have one: the screen's own is at
 * its size limit.
 *
 * **A press is stored first, then applied** ([applySwitch]): the widget is offered, or every
 * one on the home screen is drawn as switched off and the widget withdrawn.
 *
 * @param homeScreenTakesRequests whether the phone's home screen takes a request to add a
 * widget. Asked of the home screen, not of the widget: the switch shown is the stored one,
 * which is stored before it is applied.
 * @param askToAdd makes that request; the home screen asks Shawn itself.
 * @param clock wall-clock milliseconds, for the event log.
 */
class HomeWidgetViewModel(
    private val settings: SettingsStore,
    private val applySwitch: (Boolean) -> Unit,
    private val homeScreenTakesRequests: () -> Boolean,
    private val askToAdd: () -> Unit,
    private val eventLog: EventLogRepository,
    private val clock: () -> Long,
) : ViewModel() {
    private val couldNotSave = MutableStateFlow(false)

    val state: StateFlow<HomeWidgetCardState?> =
        combine(stored(), couldNotSave) { current, failed ->
            current?.let {
                HomeWidgetCardState(
                    enabled = it.homeWidgetEnabled,
                    canAskToAdd = it.homeWidgetEnabled && homeScreenTakesRequests(),
                    rate = it.allowanceRate,
                    couldNotSave = failed,
                    unit = it.distanceUnit,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_WATCHING_MS), null)

    fun onEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                settings.setHomeWidgetEnabled(enabled)
                couldNotSave.value = false
                applySwitch(enabled)
            } catch (notStored: IOException) {
                couldNotSave.value = true
                val what = "The Settings screen could not store the widget's switch"
                eventLog.add(clock(), EventCategory.ERROR, what, notStored.stackTraceToString())
            }
        }
    }

    /**
     * Stores what was typed as the first rate, in money a kilometre or a mile, whichever unit is
     * shown: the whole rate is then in that unit. Home, the widget and the car screens follow
     * the settings by themselves.
     *
     * @return false, and nothing is stored, if it is not a rate; the tile then says so under the
     * field. True once it is on its way to storage.
     */
    fun onSaveRate(typed: String): Boolean {
        val cents = parseCentsPerKm(typed) ?: return false
        changeRate { it.copy(cents = cents) }
        return true
    }

    /** Turns the second rate on (the first rate's, after 10,000) or off. */
    fun onSecondRate(on: Boolean) = changeRate {
        it.copy(second = if (on) SecondRate(it.cents, DEFAULT_RATE_AFTER) else null)
    }

    /** Stores what was typed as the second rate; false if it is not a rate. */
    fun onSaveSecondRate(typed: String): Boolean {
        val cents = parseCentsPerKm(typed) ?: return false
        changeRate { rate -> rate.copy(second = rate.second?.copy(cents = cents)) }
        return true
    }

    /** Stores what was typed as the distance after which the second rate applies. */
    fun onSaveRateAfter(typed: String): Boolean {
        val after = parseRateAfter(typed) ?: return false
        changeRate { rate -> rate.copy(second = rate.second?.copy(after = after)) }
        return true
    }

    /** Stores the day the rate's year starts on. February 29 is stored as February 28. */
    fun onYearStart(month: Int, day: Int) = changeRate {
        it.copy(yearStart = RateYearStart(month, if (month == 2 && day == 29) 28 else day))
    }

    /** Changes the stored rate, in the unit shown, by [change]. */
    private fun changeRate(change: (AllowanceRate) -> AllowanceRate) {
        viewModelScope.launch {
            try {
                settings.changeAllowanceRate(change)
                couldNotSave.value = false
            } catch (notStored: IOException) {
                couldNotSave.value = true
                val what = "The Settings screen could not store the rate"
                eventLog.add(clock(), EventCategory.ERROR, what, notStored.stackTraceToString())
            }
        }
    }

    fun onAddToHomeScreen() = askToAdd()

    /** The stored settings, or null once the settings file has turned out to be unreadable. */
    private fun stored(): Flow<MiloSettings?> = settings.settings
        .map<MiloSettings, MiloSettings?> { it }
        .catch { unreadable -> if (unreadable is IOException) emit(null) else throw unreadable }
}

package com.shawnkowalchuk.milo.ios

import com.shawnkowalchuk.milo.core.text.Locale
import com.shawnkowalchuk.milo.core.time.compareDates
import com.shawnkowalchuk.milo.core.time.systemZoneId
import com.shawnkowalchuk.milo.core.util.DistanceUnit
import com.shawnkowalchuk.milo.core.util.daySpan
import com.shawnkowalchuk.milo.core.util.formatDistance
import com.shawnkowalchuk.milo.core.util.formatMonthName
import com.shawnkowalchuk.milo.core.util.formatShortDay
import com.shawnkowalchuk.milo.core.util.formatTenths
import com.shawnkowalchuk.milo.core.util.formatTimeOfDay
import com.shawnkowalchuk.milo.core.util.localDateOf
import com.shawnkowalchuk.milo.core.util.monthOf
import com.shawnkowalchuk.milo.core.util.monthSpan
import com.shawnkowalchuk.milo.core.util.usesTwelveHourClock
import com.shawnkowalchuk.milo.data.MiloDatabase
import com.shawnkowalchuk.milo.data.buildMiloDatabase
import com.shawnkowalchuk.milo.data.buildPointsDatabase
import com.shawnkowalchuk.milo.data.eventlog.EventLogRepository
import com.shawnkowalchuk.milo.data.point.PointCleanup
import com.shawnkowalchuk.milo.data.point.RawPointRepository
import com.shawnkowalchuk.milo.data.point.RoomPointsFile
import com.shawnkowalchuk.milo.data.report.SentReportRepository
import com.shawnkowalchuk.milo.data.settings.SettingsStore
import com.shawnkowalchuk.milo.data.settings.ShownUnit
import com.shawnkowalchuk.milo.data.settings.buildSettingsStore
import com.shawnkowalchuk.milo.data.settings.buildShownUnit
import com.shawnkowalchuk.milo.data.settings.otherPhonesSent
import com.shawnkowalchuk.milo.data.transfer.DataExport
import com.shawnkowalchuk.milo.data.transfer.DataImport
import com.shawnkowalchuk.milo.data.trip.TripCorrections
import com.shawnkowalchuk.milo.data.trip.TripRepository
import com.shawnkowalchuk.milo.data.trip.categoryTotals
import com.shawnkowalchuk.milo.feature.tripedit.TripEditing
import com.shawnkowalchuk.milo.platform.address.TripAddresses
import com.shawnkowalchuk.milo.platform.trip.TripLedger
import com.shawnkowalchuk.milo.platform.trip.TripRuleSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import platform.Foundation.NSBundle
import platform.Foundation.NSLocale
import platform.Foundation.currentLocale
import platform.Foundation.localeIdentifier

/**
 * The door the iPhone app's Swift code comes through to the shared code (ADR-014, phase 4a).
 * Swift sees Kotlin's `suspend` functions as `async` ones. What it is handed is text that is
 * ready to show, worked out by the same rules and formats as on Android, so the two phones
 * cannot differ in what a figure says.
 *
 * One is made when the app starts, and it opens the database.
 */
class DuallyCore private constructor(
    private val database: MiloDatabase,
    /** Start, End and the GPS fixes of a trip recorded on the iPhone (phase 4b). */
    val recorder: IosTripRecorder,
    /** The Trips screen's months and changes (phase 4c). */
    val trips: IosTrips,
    private val addresses: TripAddresses,
    private val automations: TruckBelief,
    /** The driving alert (phase 4d, third part). */
    val drivingAlert: IosDrivingAlert,
    /** The Settings screen (phase 4g). */
    val settings: IosSettings,
    /** The report for the accountant (phase 4g). */
    val report: IosReport,
    /** Export all data and Import data (phase 4g). */
    val transfer: IosTransfer,
    /** The home-screen widget's figures (phase 4i). */
    val widget: IosWidget,
    /** The edit screen: a trip's times, addresses and distance by hand, or a missed trip. */
    val tripEdit: IosTripEdit,
    /** The Service screen, Home's service tiles and Settings' odometer (2026-11-14). */
    val service: IosService,
    /** Home's odometer (2026-11-14). */
    val homeOdometer: IosHomeOdometer,
    /** The CarPlay screen (phase 4f). */
    val car: IosCar,
    /** The online backup (phase 4h). */
    val cloud: IosCloud,
    private val shownUnit: ShownUnit,
    private val settingsStore: SettingsStore,
) {
    /**
     * Dually's time at a moment of the clock that counts from the boot (`IosClock.elapsedMs`):
     * what a GPS fix is dated by, so that a fix taken while the phone's date is set ahead is
     * dated when it was taken (ADR-006).
     */
    fun timeAtElapsed(elapsedMs: Long): Long = IosClock.atElapsed(elapsedMs)

    /** The vehicles (ADR-018): the Vehicles tile and the Shortcuts actions' vehicle. */
    val vehicles: IosVehicles by lazy { IosVehicles(settingsStore, ::nowMs) }

    /** Dually's time now (ADR-006): what Swift hands the shared code as "now". */
    fun timeNow(): Long = nowMs()

    /** "km" or "mi", as Settings has it now: every distance the iPhone writes follows it. */
    fun unitWord(): String = unitWord(shownUnit.unit.value)

    /**
     * The Setup screen (phase 4d, second part) for what iOS reports, with the check that each
     * automation has run.
     */
    fun setup(
        location: LocationAccess,
        precise: Boolean,
        alwaysAsked: Boolean,
        vehicle: VehicleLink?,
        startMade: Boolean,
        endMade: Boolean,
        motion: Permission,
        notifications: Permission,
    ): SetupScreen = setupScreen(
        location = location,
        precise = precise,
        alwaysAsked = alwaysAsked,
        vehicle = vehicle,
        connectHeardAtMs = automations.connectHeardAtMs,
        disconnectHeardAtMs = automations.disconnectHeardAtMs,
        startMade = startMade,
        endMade = endMade,
        motion = motion,
        notifications = notifications,
        nowMs = nowMs(),
        zone = systemZoneId(),
        locale = phoneLocale(),
    )

    /**
     * The app has started: picks up a trip left open when it last stopped, then looks up the
     * addresses that are due, as Android does at process start once its trip controller has
     * dealt with what the last process left behind.
     */
    suspend fun appStarted() {
        recorder.now()
        addresses.catchUp("the app started")
    }

    /**
     * Looks up the addresses that are due, as Android does when its Trips screen comes to the
     * front. Returns at once.
     *
     * @param reason what prompted it, in words, for the event log.
     */
    fun lookUpAddresses(reason: String) = addresses.catchUp(reason)

    /**
     * Today's and this month's Business kilometres, in the phone's time zone and language.
     * Kilometres until the iPhone has its Settings (phase 4g), which choose miles as Android's do.
     */
    suspend fun homeFigures(nowMs: Long): HomeFigures {
        val zone = systemZoneId()
        val locale = phoneLocale()
        val unit = shownUnit.unit.value
        val today = daySpan(localDateOf(nowMs, zone), zone)
        val month = monthOf(nowMs, zone)
        val monthSpan = monthSpan(month, zone)
        val trips = database.tripDao()
        val todayTotals =
            categoryTotals(trips.observeStartedBetween(today.fromMs, today.untilMs).first(), unit)
        val monthTotals =
            categoryTotals(
                trips.observeStartedBetween(monthSpan.fromMs, monthSpan.untilMs).first(),
                unit,
            )
        return HomeFigures(
            todayBusiness = formatTenths(todayTotals.business.tenths, locale),
            todayTrips = todayTotals.count,
            monthName = formatMonthName(month, locale),
            monthBusiness = formatTenths(monthTotals.business.tenths, locale),
        )
    }

    /**
     * Home's truck tile (2026-11-15), with when the automation said so: "Your Shortcuts
     * automation said so today at 3:45 PM." Null before any automation has run.
     */
    suspend fun truckTile(nowMs: Long): TruckTileText? {
        val tile = recorder.truckTile() ?: return null
        val zone = systemZoneId()
        val locale = phoneLocale()
        val time = formatTimeOfDay(tile.heardAtMs, zone, locale, !usesTwelveHourClock(locale))
        val day = localDateOf(tile.heardAtMs, zone)
        val date =
            if (compareDates(day, localDateOf(nowMs, zone)) ==
                0
            ) {
                "today"
            } else {
                formatShortDay(day, locale)
            }
        return tile.copy(heard = "Your Shortcuts automation said so $date at $time.")
    }

    /** The monthly reminder and the daily check, planned as notifications (2026-11-15). */
    val reminders: IosReminders by lazy {
        IosReminders(
            settings = settingsStore,
            trips = TripRepository(database.tripDao()),
            sent = SentReportRepository(database.sentReportDao(), settingsStore.otherPhonesSent()),
            zone = ::systemZoneId,
            locale = ::phoneLocale,
        )
    }

    /** What's new and the first start (2026-11-16). */
    val whatsNew: IosWhatsNew by lazy {
        IosWhatsNew(
            settings = settingsStore,
            trips = TripRepository(database.tripDao()),
            eventLog = EventLogRepository(database.eventLogDao()),
            locale = ::phoneLocale,
            clock = ::nowMs,
        )
    }

    /** The connect and trip-start sounds (2026-11-16). */
    val sounds: IosSounds by lazy {
        IosSounds(settingsStore, EventLogRepository(database.eventLogDao()), ::nowMs) {
            party.atTripStart()
        }
    }

    /** The one-year party (2026-11-16). */
    val party: IosParty by lazy {
        IosParty(
            TripRepository(database.tripDao()),
            settingsStore,
            EventLogRepository(database.eventLogDao()),
            ::nowMs,
            ::systemZoneId,
        )
    }

    /** The mascot's greetings (2026-11-16). */
    val mascot: IosMascot by lazy {
        IosMascot(settingsStore, EventLogRepository(database.eventLogDao()), ::nowMs)
    }

    /** The Log screen (2026-11-15): the event log's lines, its chips, and its file to share. */
    val log: IosLog by lazy { IosLog(EventLogRepository(database.eventLogDao())) }

    /** [metres] as Home writes a distance: "12.3", in the phone's language. */
    fun distanceText(metres: Double): String =
        formatDistance(metres, shownUnit.unit.value, phoneLocale())

    companion object {
        /**
         * Opens the databases and the settings file, as Android's AppContainer does; the app
         * calls it once, when it starts.
         *
         * @param placeFinder Apple's geocoder, from Swift, for the addresses of trips.
         * @param cloud Firebase, from Swift, for the online backup. Nothing starts it here.
         */
        fun open(placeFinder: ApplePlaceFinder, cloud: AppleCloud): DuallyCore {
            val database = buildMiloDatabase()
            val points = buildPointsDatabase()
            val settings = buildSettingsStore()
            val eventLog = EventLogRepository(database.eventLogDao())
            // Dually's own clock says in the Log what the phone's clock did (ADR-006).
            IosClock.logTo(eventLog)
            val clock = ::nowMs
            val tripRepository = TripRepository(database.tripDao())
            val ledger =
                TripLedger(
                    tripRepository,
                    RawPointRepository(points.rawPointDao()),
                    settings,
                    zone = ::systemZoneId,
                )
            val truck = StoredTruckBelief()
            val recorder =
                IosTripRecorder(
                    ledger,
                    eventLog,
                    TripRuleSettings(settings, eventLog, clock),
                    truck,
                    clock,
                )
            // The app's scope: what the shared code follows for as long as the app runs.
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val shownUnit = buildShownUnit(settings, { eventLog }, scope, clock).also { it.start() }
            val network = IosNetworkStatus()
            val addresses =
                TripAddresses(
                    trips = tripRepository,
                    eventLog = eventLog,
                    lookup = IosAddressLookup(placeFinder),
                    isOnline = network::isOnline,
                    tripUnderWay = recorder.underWay,
                    tripUnderWayNow = { recorder.underWay.value },
                    clock = clock,
                    // TODO(debt): the iPhone has no crash file yet, so a failed lookup that the
                    //  event log cannot take either (its database unreadable) is lost. See
                    //  docs/FINDINGS_LOG.md (2026-11-13).
                    unlogged = { _, _ -> },
                    scope = scope,
                )
            val trips =
                IosTrips(
                    tripRepository,
                    TripCorrections(tripRepository, eventLog, clock),
                    eventLog,
                    zone = ::systemZoneId,
                    locale = ::phoneLocale,
                    clock = clock,
                    openTripStart = { addresses.openTripStart.value },
                    unit = { shownUnit.unit.value },
                    sentReports = {
                        SentReportRepository(database.sentReportDao(), settings.otherPhonesSent())
                            .currentSent()
                    },
                    own = { settings.current().ownCategories },
                )
            val drivingAlert =
                IosDrivingAlert(
                    recorder = recorder,
                    trips = tripRepository,
                    settings = settings,
                    eventLog = eventLog,
                    memory = StoredMotionMemory(),
                    zone = ::systemZoneId,
                    clock = clock,
                )
            val transfer =
                IosTransfer(
                    export =
                        DataExport(
                            main = database.mainTransferDao(),
                            points = points.pointsTransferDao(),
                            settings = settings,
                            appVersion = appVersion(),
                            clock = clock,
                            zone = ::systemZoneId,
                        ),
                    import = DataImport(database.mainTransferDao(), points.pointsTransferDao()),
                    settings = settings,
                    eventLog = eventLog,
                    zone = ::systemZoneId,
                    clock = clock,
                )
            val backup =
                IosCloud(
                    apple = cloud,
                    files = IosCloudFiles(),
                    mainRows = database.mainTransferDao(),
                    trips = database.tripDao(),
                    settings = settings,
                    transfer = transfer,
                    eventLog = eventLog,
                    changes =
                        database.invalidationTracker
                            .createFlow("trips", "sent_reports")
                            .map { },
                    scope = scope,
                    appVersion = appVersion(),
                    clock = clock,
                    zone = ::systemZoneId,
                    locale = ::phoneLocale,
                    notify = ::postReplacedNotice,
                )
            return DuallyCore(
                database,
                recorder,
                trips,
                addresses,
                truck,
                drivingAlert,
                IosSettings(settings, ::phoneLocale),
                IosReport(
                    trips = tripRepository,
                    sent = SentReportRepository(
                        database.sentReportDao(),
                        settings.otherPhonesSent(),
                    ),
                    settings = settings,
                    eventLog = eventLog,
                    zone = ::systemZoneId,
                    locale = ::phoneLocale,
                    clock = clock,
                    cleanup =
                        PointCleanup(
                            trips = tripRepository,
                            points = RawPointRepository(points.rawPointDao()),
                            file = RoomPointsFile(points),
                            eventLog = eventLog,
                            clock = clock,
                        ),
                ),
                transfer,
                IosWidget(tripRepository, settings, ::systemZoneId, ::phoneLocale),
                IosTripEdit(
                    editing = TripEditing(tripRepository, settings, eventLog, clock),
                    unit = { shownUnit.unit.value },
                    zone = ::systemZoneId,
                    locale = ::phoneLocale,
                    clock = clock,
                ),
                IosService(
                    settings = settings,
                    trips = tripRepository,
                    recorder = recorder,
                    eventLog = eventLog,
                    clock = clock,
                    zone = ::systemZoneId,
                    locale = ::phoneLocale,
                ),
                IosHomeOdometer(settings, tripRepository, ::systemZoneId, ::phoneLocale),
                IosCar(
                    recorder = recorder,
                    settings = settings,
                    trips = tripRepository,
                    eventLog = eventLog,
                    clock = clock,
                    zone = ::systemZoneId,
                    locale = ::phoneLocale,
                ),
                backup,
                shownUnit,
                settings,
            )
        }
    }
}

/**
 * Home's figures, as text: "22.0" Business kilometres today over [todayTrips] trips, and
 * "1192.1" in [monthName] ("November").
 */
data class HomeFigures(
    val todayBusiness: String,
    val todayTrips: Int,
    val monthName: String,
    val monthBusiness: String,
)

/** The phone's language, as the shared code takes it. */
private fun phoneLocale(): Locale = Locale(NSLocale.currentLocale.localeIdentifier)

/**
 * The time now, as stored times are: milliseconds since 1970, by Dually's own clock (since
 * 2026-11-16, ADR-006), not the phone's, whose date can be set ahead by hand.
 */
private fun nowMs(): Long = IosClock.now()

/** The app's version, "0.1.0", as an export names the app that wrote it. */
private fun appVersion(): String =
    NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String
        ?: "unknown"

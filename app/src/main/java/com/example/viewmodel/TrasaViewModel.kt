package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActiveSectorProgress
import com.example.data.AddressSearchResult
import com.example.data.AdminPinConfig
import com.example.data.AlertType
import com.example.data.AutomotivePoi
import com.example.data.AutomotivePoiType
import com.example.data.CarBodyStyle
import com.example.data.CarMeet
import com.example.data.CarPost
import com.example.data.ChatMessage
import com.example.data.ChatRoom
import com.example.data.CompletedSectorResult
import com.example.data.DestinationPin
import com.example.data.DriveMode
import com.example.data.DriverLocation
import com.example.data.EismoinfoCategory
import com.example.data.EismoinfoClient
import com.example.data.EismoinfoItem
import com.example.data.Friendship
import com.example.data.GarageCar
import com.example.data.KtvisRadarClient
import com.example.data.KtvisSpeedOverride
import com.example.data.NavigationRoute
import com.example.data.OsmRoadDataClient
import com.example.data.OsrmRoutingClient
import com.example.data.PostComment
import com.example.data.PostVisibility
import com.example.data.PresenceStatus
import com.example.data.RoadAlert
import com.example.data.RoadSpeedInfo
import com.example.data.SpeedSector
import com.example.data.TrasaRepository
import com.example.data.UpcomingRoadAlert
import com.example.data.UserProfile
import com.example.data.WazeAlertCategory
import com.example.data.WazeLiveClient
import com.example.telemetry.CarAutoCommand
import com.example.telemetry.GpsSample
import com.example.telemetry.NavigationStateBridge
import com.example.telemetry.RoadSnapper
import com.example.telemetry.SectorSpeedEngine
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class DriverTelemetryState(
    val latitude: Double = 54.6872,
    val longitude: Double = 25.2797,
    val speedKmh: Int = 0,
    val speedMps: Double = 0.0,
    val heading: Double = 0.0,
    val compassHeadingDeg: Double = Double.NaN,
    val lastFixTimestampMs: Long = 0L,
    val hasGpsFix: Boolean = false,
    val sharingActive: Boolean = true,
    val manualSpotName: String = "",
    val focusLat: Double? = null,
    val focusLng: Double? = null,
    val focusNonce: Long = 0L,
    val simTargetSpeedKmh: Int = 95
)

class TrasaViewModel(
    private val repository: TrasaRepository,
    val currentUserId: String,
    initialDisplayName: String
) : ViewModel() {

    private val _telemetry = MutableStateFlow(DriverTelemetryState())
    val telemetry: StateFlow<DriverTelemetryState> = _telemetry.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _streamError = MutableStateFlow<String?>(null)
    val streamError: StateFlow<String?> = _streamError.asStateFlow()

    val activeSector: StateFlow<ActiveSectorProgress?> = SectorSpeedEngine.activeSector
    val completedSector: StateFlow<CompletedSectorResult?> = SectorSpeedEngine.completedResult

    private fun <T> Flow<T>.safeStateIn(initial: T, label: String): StateFlow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Stream error ($label)", root)
            _streamError.value = root.localizedMessage ?: "Nepavyko sinchronizuoti duomenų ($label)"
            emit(initial)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = initial
        )

    val myProfile: StateFlow<UserProfile?> =
        repository.observeMyProfile(currentUserId).safeStateIn(null, "profile")

    val discoverableUsers: StateFlow<List<UserProfile>> =
        repository.observeDiscoverableUsers(currentUserId).safeStateIn(emptyList(), "users")

    val myCars: StateFlow<List<GarageCar>> =
        repository.observeMyCars(currentUserId).safeStateIn(emptyList(), "cars")

    val locations: StateFlow<List<DriverLocation>> =
        repository.observeAllowedLocations(currentUserId).safeStateIn(emptyList(), "locations")

    val friendships: StateFlow<List<Friendship>> =
        repository.observeFriendships(currentUserId).safeStateIn(emptyList(), "friendships")

    val roadAlerts: StateFlow<List<RoadAlert>> =
        repository.observeActiveAlerts(currentUserId).safeStateIn(emptyList(), "roadAlerts")

    val speedSectors: StateFlow<List<SpeedSector>> =
        repository.observeSpeedSectors(currentUserId).safeStateIn(emptyList(), "speedSectors")

    val meets: StateFlow<List<CarMeet>> =
        repository.observeMeets(currentUserId).safeStateIn(emptyList(), "meets")

    val chatRooms: StateFlow<List<ChatRoom>> =
        repository.observeChatRooms(currentUserId).safeStateIn(emptyList(), "chatRooms")

    val posts: StateFlow<List<CarPost>> =
        repository.observeVisiblePosts(currentUserId).safeStateIn(emptyList(), "posts")

    val acceptedFriendUids: StateFlow<List<String>> = friendships
        .combine(myProfile) { list, _ ->
            list.filter { it.accepted }.map { it.otherUid(currentUserId) }.distinct()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    // --- Curved GPS Speed Sector Recording ---
    private val _sectorRecordingPoints = MutableStateFlow<List<Pair<Double, Double>>>(emptyList())
    val sectorRecordingPoints: StateFlow<List<Pair<Double, Double>>> = _sectorRecordingPoints.asStateFlow()

    // --- Admin Panel Access & KTVIS Speed Limit Overrides ---
    val isCurrentUserAdmin: Boolean
        get() = repository.isCurrentUserAdmin()

    val ktvisOverrides: StateFlow<Map<String, KtvisSpeedOverride>> =
        repository.observeKtvisOverrides(currentUserId).safeStateIn(emptyMap(), "ktvisOverrides")

    val adminPinConfig: StateFlow<AdminPinConfig?> = if (isCurrentUserAdmin) {
        repository.observeAdminPinConfig(currentUserId).safeStateIn(null, "adminSettings")
    } else {
        MutableStateFlow(null)
    }

    val adminAllAlerts: StateFlow<List<RoadAlert>> = if (isCurrentUserAdmin) {
        repository.observeAllAlertsForAdmin(currentUserId).safeStateIn(emptyList(), "adminAlerts")
    } else {
        MutableStateFlow(emptyList())
    }

    val adminAllCustomSectors: StateFlow<List<SpeedSector>> = if (isCurrentUserAdmin) {
        repository.observeAllSpeedSectorsForAdmin(currentUserId).safeStateIn(emptyList(), "adminCustomSectors")
    } else {
        MutableStateFlow(emptyList())
    }

    // --- Official KTVIS (Via Lietuva) Radars & Speed Sectors ---
    private val _rawKtvisAlerts = MutableStateFlow<List<RoadAlert>>(emptyList())
    val ktvisAlerts: StateFlow<List<RoadAlert>> = combine(
        _rawKtvisAlerts,
        ktvisOverrides
    ) { radars, overrides ->
        radars.filter { radar ->
            val sanitizedId = TrasaRepository.sanitizeFirestoreId(radar.id)
            val override = overrides[sanitizedId] ?: overrides[radar.id]
            override?.hidden != true
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _ktvisSectors = MutableStateFlow<List<SpeedSector>>(emptyList())
    val ktvisSectors: StateFlow<List<SpeedSector>> = combine(
        _ktvisSectors,
        ktvisOverrides
    ) { sectors, overrides ->
        sectors.mapNotNull { sector ->
            val sanitizedId = TrasaRepository.sanitizeFirestoreId(sector.id)
            val override = overrides[sanitizedId] ?: overrides[sector.id]
            if (override?.hidden == true) {
                null
            } else if (override != null && (override.overrideType == "SECTOR" || override.overrideType.isBlank())) {
                sector.copy(
                    speedLimitKmh = override.speedLimitKmh,
                    originalKtvisLimitKmh = sector.speedLimitKmh,
                    isOverriddenByAdmin = true
                )
            } else {
                sector.copy(
                    originalKtvisLimitKmh = sector.speedLimitKmh,
                    isOverriddenByAdmin = false
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _ktvisEnabled = MutableStateFlow(true)
    val ktvisEnabled: StateFlow<Boolean> = _ktvisEnabled.asStateFlow()

    private val _ktvisLoading = MutableStateFlow(false)
    val ktvisLoading: StateFlow<Boolean> = _ktvisLoading.asStateFlow()

    // --- Live Waze User Alerts ("Waze - Policija", "Waze - Pavojus kelyje", etc.) ---
    private val _wazeAlerts = MutableStateFlow<List<RoadAlert>>(emptyList())
    val wazeAlerts: StateFlow<List<RoadAlert>> = _wazeAlerts.asStateFlow()

    private val _enabledWazeCategories = MutableStateFlow<Set<WazeAlertCategory>>(
        WazeAlertCategory.entries.toSet()
    )
    val enabledWazeCategories: StateFlow<Set<WazeAlertCategory>> = _enabledWazeCategories.asStateFlow()

    private val _wazeLoading = MutableStateFlow(false)
    val wazeLoading: StateFlow<Boolean> = _wazeLoading.asStateFlow()

    val visibleWazeAlerts: StateFlow<List<RoadAlert>> = combine(
        _wazeAlerts,
        _enabledWazeCategories
    ) { alerts, enabled ->
        if (enabled.isEmpty()) emptyList() else alerts.filter { it.wazeCategory in enabled }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allMapAlerts: StateFlow<List<RoadAlert>> = combine(
        roadAlerts,
        ktvisAlerts,
        _ktvisEnabled,
        visibleWazeAlerts
    ) { community, official, enabled, waze ->
        val base = if (enabled) community + official else community
        base + waze
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allMapSectors: StateFlow<List<SpeedSector>> = combine(
        speedSectors,
        ktvisSectors,
        _ktvisEnabled
    ) { community, official, enabled ->
        if (enabled) community + official else community
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    // --- Waze-Style Drive Mode, OSRM Navigation, Alternative Routes & Intermediate Stop ---
    private val _driveMode = MutableStateFlow(DriveMode.IDLE)
    val driveMode: StateFlow<DriveMode> = _driveMode.asStateFlow()

    private val _destinationPin = MutableStateFlow<DestinationPin?>(null)
    val destinationPin: StateFlow<DestinationPin?> = _destinationPin.asStateFlow()

    private val _routeStopPin = MutableStateFlow<DestinationPin?>(null)
    val routeStopPin: StateFlow<DestinationPin?> = _routeStopPin.asStateFlow()

    private val _activeRoute = MutableStateFlow<NavigationRoute?>(null)
    val activeRoute: StateFlow<NavigationRoute?> = _activeRoute.asStateFlow()

    private val _alternativeRoutes = MutableStateFlow<List<NavigationRoute>>(emptyList())
    val alternativeRoutes: StateFlow<List<NavigationRoute>> = _alternativeRoutes.asStateFlow()

    private val _currentStepIndex = MutableStateFlow(0)
    val currentStepIndex: StateFlow<Int> = _currentStepIndex.asStateFlow()

    private val _remainingRouteMeters = MutableStateFlow(0.0)
    val remainingRouteMeters: StateFlow<Double> = _remainingRouteMeters.asStateFlow()

    private val _remainingRouteSeconds = MutableStateFlow(0.0)
    val remainingRouteSeconds: StateFlow<Double> = _remainingRouteSeconds.asStateFlow()

    private val _distanceToNextStepMeters = MutableStateFlow(0.0)
    val distanceToNextStepMeters: StateFlow<Double> = _distanceToNextStepMeters.asStateFlow()

    private val _routeLoading = MutableStateFlow(false)
    val routeLoading: StateFlow<Boolean> = _routeLoading.asStateFlow()

    private val _isRerouting = MutableStateFlow(false)
    val isRerouting: StateFlow<Boolean> = _isRerouting.asStateFlow()

    // --- Top Navigation Address Search (Nominatim Lithuania) ---
    private val _addressQuery = MutableStateFlow("")
    val addressQuery: StateFlow<String> = _addressQuery.asStateFlow()

    private val _addressSuggestions = MutableStateFlow<List<AddressSearchResult>>(emptyList())
    val addressSuggestions: StateFlow<List<AddressSearchResult>> = _addressSuggestions.asStateFlow()

    private val _addressSearching = MutableStateFlow(false)
    val addressSearching: StateFlow<Boolean> = _addressSearching.asStateFlow()

    // --- Waze-Style Upcoming Road Alert HUD ---
    private val _upcomingRoadAlert = MutableStateFlow<UpcomingRoadAlert?>(null)
    val upcomingRoadAlert: StateFlow<UpcomingRoadAlert?> = _upcomingRoadAlert.asStateFlow()

    // --- Official eismoinfo.lt (Via Lietuva) Live Road Data ---
    private val _eismoinfoItems = MutableStateFlow<List<EismoinfoItem>>(emptyList())
    val allEismoinfoItems: StateFlow<List<EismoinfoItem>> = _eismoinfoItems.asStateFlow()

    private val _enabledEismoinfoCategories = MutableStateFlow<Set<EismoinfoCategory>>(
        EismoinfoCategory.entries.filter { it != EismoinfoCategory.DRIVING_CONDITIONS }.toSet()
    )
    val enabledEismoinfoCategories: StateFlow<Set<EismoinfoCategory>> = _enabledEismoinfoCategories.asStateFlow()

    private val _eismoinfoLoading = MutableStateFlow(false)
    val eismoinfoLoading: StateFlow<Boolean> = _eismoinfoLoading.asStateFlow()

    val visibleEismoinfoItems: StateFlow<List<EismoinfoItem>> = combine(
        _eismoinfoItems,
        _enabledEismoinfoCategories
    ) { items, enabled ->
        if (enabled.isEmpty()) emptyList() else items.filter { it.category in enabled }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    // --- Automatic Road Speed Limit (Admin override -> Eismoinfo temp limit -> Heading-aligned OSM/OSRM) ---
    private val _osmAutoRoadSpeed = MutableStateFlow<RoadSpeedInfo?>(null)
    val autoRoadSpeed: StateFlow<RoadSpeedInfo?> = combine(
        _osmAutoRoadSpeed,
        ktvisOverrides,
        _eismoinfoItems,
        _telemetry
    ) { osmSpeed, overrides, eismoItems, telem ->
        resolveAdminRoadSpeedOverride(telem.latitude, telem.longitude, overrides)
            ?: resolveEismoinfoTemporarySpeedLimit(telem.latitude, telem.longitude, eismoItems)
            ?: osmSpeed
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    // --- Automotive POIs (Car Washes, Fuel, Parking/Rest Areas) ---
    private val _automotivePois = MutableStateFlow<List<AutomotivePoi>>(emptyList())
    val automotivePois: StateFlow<List<AutomotivePoi>> = _automotivePois.asStateFlow()

    private val _enabledPoiTypes = MutableStateFlow<Set<AutomotivePoiType>>(
        setOf(
            AutomotivePoiType.CAR_WASH_SELF,
            AutomotivePoiType.CAR_WASH_AUTO,
            AutomotivePoiType.FUEL,
            AutomotivePoiType.PARKING_REST
        )
    )
    val enabledPoiTypes: StateFlow<Set<AutomotivePoiType>> = _enabledPoiTypes.asStateFlow()

    private val _poisLoading = MutableStateFlow(false)
    val poisLoading: StateFlow<Boolean> = _poisLoading.asStateFlow()

    val visibleAutomotivePois: StateFlow<List<AutomotivePoi>> = combine(
        _automotivePois,
        _enabledPoiTypes
    ) { all, enabled ->
        if (enabled.isEmpty()) emptyList() else all.filter { it.type in enabled }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private var lastPublishMs: Long = 0L
    private var lastForegroundGpsMs: Long = 0L
    private var lastSpeedLimitQueryLat: Double = Double.NaN
    private var lastSpeedLimitQueryLng: Double = Double.NaN
    private var lastSpeedLimitQueryMs: Long = 0L
    private var pendingEstimatedLimitKmh: Int? = null
    private var pendingEstimatedCount: Int = 0
    private var lastPoiCenterLat: Double = Double.NaN
    private var lastPoiCenterLng: Double = Double.NaN
    private var lastPoiFetchMs: Long = 0L
    private var poiFetchJob: Job? = null
    private var geocodeJob: Job? = null
    private var addressSearchJob: Job? = null
    private var speedLimitJob: Job? = null
    private var rerouteJob: Job? = null
    private var freeDriveSnapJob: Job? = null
    private var simulationJob: Job? = null

    // Off-route & Free-drive road snap tracking
    private var offRouteStrikeCount: Int = 0
    private var lastRerouteMs: Long = 0L
    private var lastFreeDriveSnapMs: Long = 0L
    private var lastFreeDriveSnapRawLat: Double = Double.NaN
    private var lastFreeDriveSnapRawLng: Double = Double.NaN
    private var lastFreeDriveSnapDeltaLat: Double = 0.0
    private var lastFreeDriveSnapDeltaLng: Double = 0.0
    private var lastFreeDriveSnapValidUntilMs: Long = 0L
    private val trajectoryHistory = mutableListOf<RoadSnapper.TrajectorySample>()

    // Auto-check-in tracking for Car Meets ("Aš spote")
    private var autoCheckedInMeetId: String? = null
    private var lastMeetCheckInSyncMs: Long = 0L

    // Upcoming Road Alert tracking (Waze-style approach & auto-dismiss after passing)
    private var trackedAlertId: String? = null
    private var trackedAlertMinDistMeters: Double = Double.MAX_VALUE
    private var trackedAlertPassedAtMs: Long = 0L
    private val dismissedAlertCooldownUntilMs = mutableMapOf<String, Long>()

    init {
        viewModelScope.launch {
            repository.ensureUserProfile(initialDisplayName)
        }
        refreshKtvisData(showToast = false)
        refreshEismoinfoData(showToast = false)
        refreshWazeData(showToast = false)
        // Immediately load initial speed limit and POIs around default/current position
        val initTelem = _telemetry.value
        refreshAutoSpeedLimitIfNeeded(
            lat = initTelem.latitude,
            lng = initTelem.longitude,
            headingDeg = Double.NaN,
            speedKmh = 0,
            force = true
        )
        forceLoadPoisAround(initTelem.latitude, initTelem.longitude)

        // Periodically refresh live Waze & eismoinfo.lt data
        viewModelScope.launch {
            var tick = 0
            while (isActive) {
                delay(2 * 60 * 1000L)
                tick++
                refreshWazeData(showToast = false)
                if (tick % 2 == 0) {
                    refreshEismoinfoData(showToast = false)
                }
            }
        }

        viewModelScope.launch {
            combine(acceptedFriendUids, myProfile, myCars, meets) { friends, profile, cars, _ ->
                val activeCar = cars.firstOrNull { it.activeCar } ?: cars.firstOrNull()
                NavigationStateBridge.updateSnapshot { snap ->
                    snap.copy(
                        homePin = if (profile?.homeLat != null && profile.homeLng != null) {
                            DestinationPin(
                                lat = profile.homeLat,
                                lng = profile.homeLng,
                                label = profile.homeAddress.ifBlank { "Namai" }
                            )
                        } else null,
                        garagePin = if (profile?.garageLat != null && profile.garageLng != null) {
                            DestinationPin(
                                lat = profile.garageLat,
                                lng = profile.garageLng,
                                label = profile.garageAddress.ifBlank { "Garažas" }
                            )
                        } else null
                    )
                }
                Triple(friends, profile, activeCar)
            }.collect { (friends, profile, car) ->
                if (profile != null) {
                    syncMyLocationToCloud(force = true, friendsOverride = friends, profileOverride = profile, carOverride = car)
                }
            }
        }

        // Listen for commands from Android Auto Navigation-Only interface
        viewModelScope.launch {
            NavigationStateBridge.commands.collect { cmd ->
                when (cmd) {
                    is com.example.telemetry.CarAutoCommand.StartRoute -> {
                        startRouteToPoint(cmd.lat, cmd.lng, cmd.label)
                    }
                    is com.example.telemetry.CarAutoCommand.StopRoute -> {
                        exitDriveMode()
                    }
                }
            }
        }

        // Listen for background GPS samples from TrasaLocationForegroundService ONLY when foreground tracker is inactive
        viewModelScope.launch {
            NavigationStateBridge.backgroundGpsSamples.collect { sample ->
                val now = System.currentTimeMillis()
                val foregroundRecentlyActive = (now - lastForegroundGpsMs) < 2800L
                val lastFix = _telemetry.value.lastFixTimestampMs
                if (!foregroundRecentlyActive && sample.timestampMs - lastFix >= 900L) {
                    onGpsSample(sample, fromBackgroundService = true)
                }
            }
        }
    }

    private fun resolveAdminRoadSpeedOverride(
        lat: Double,
        lng: Double,
        overrides: Map<String, KtvisSpeedOverride> = ktvisOverrides.value
    ): RoadSpeedInfo? {
        var best: KtvisSpeedOverride? = null
        var bestDist = Double.MAX_VALUE
        for (item in overrides.values) {
            if (item.overrideType != "ROAD_LIMIT" || item.hidden) continue
            val radius = item.radiusMeters.toDouble().coerceIn(20.0, 5000.0)
            val dist = SectorSpeedEngine.haversineMeters(lat, lng, item.latitude, item.longitude)
            if (dist <= radius && dist < bestDist) {
                bestDist = dist
                best = item
            }
        }
        return best?.let {
            RoadSpeedInfo(
                limitKmh = it.speedLimitKmh,
                roadName = it.sectorName.ifBlank { "Admin kelio limitas" },
                isEstimated = false,
                sourceLabel = "Admin"
            )
        }
    }

    private fun resolveEismoinfoTemporarySpeedLimit(
        lat: Double,
        lng: Double,
        items: List<EismoinfoItem>
    ): RoadSpeedInfo? {
        var bestItem: EismoinfoItem? = null
        var bestDist = Double.MAX_VALUE
        for (item in items) {
            val tempLimit = item.speedLimitKmh ?: continue
            if (tempLimit !in 20..110) continue
            val dist = if (item.polylinePoints.size >= 2) {
                RoadSnapper.distanceToPolylineMeters(lat, lng, item.polylinePoints)
            } else {
                SectorSpeedEngine.haversineMeters(lat, lng, item.latitude, item.longitude)
            }
            if (dist <= 75.0 && dist < bestDist) {
                bestDist = dist
                bestItem = item
            }
        }
        return bestItem?.let { item ->
            val label = buildString {
                if (item.roadNumber.isNotBlank()) append("Kelias ${item.roadNumber} - ")
                append("Laikinas ribojimas")
            }
            RoadSpeedInfo(
                limitKmh = item.speedLimitKmh!!,
                roadName = label,
                isEstimated = false,
                sourceLabel = "eismoinfo.lt"
            )
        }
    }

    private fun syncBridgeNavigationState() {
        val t = _telemetry.value
        val roadSpeed = autoRoadSpeed.value
        NavigationStateBridge.updateSnapshot { snap ->
            snap.copy(
                activeRoute = _activeRoute.value,
                currentStepIndex = _currentStepIndex.value,
                distanceToNextStepMeters = _distanceToNextStepMeters.value,
                remainingRouteMeters = _remainingRouteMeters.value,
                remainingRouteSeconds = _remainingRouteSeconds.value,
                currentLat = t.latitude,
                currentLng = t.longitude,
                headingDeg = t.heading,
                speedKmh = t.speedKmh,
                speedLimitKmh = roadSpeed?.limitKmh ?: 50,
                roadName = roadSpeed?.roadName.orEmpty()
            )
        }
    }

    fun toggleKtvisLayer() {
        val next = !_ktvisEnabled.value
        _ktvisEnabled.value = next
        if (next && _rawKtvisAlerts.value.isEmpty() && _ktvisSectors.value.isEmpty()) {
            refreshKtvisData(showToast = true)
        } else {
            _snackbarMessage.value = if (next) {
                "KTVIS oficialūs matuokliai įjungti (${ktvisAlerts.value.size} rad. / ${ktvisSectors.value.size} sekt.)"
            } else {
                "KTVIS oficialūs matuokliai paslėpti"
            }
        }
    }

    fun refreshKtvisData(showToast: Boolean = true) {
        if (_ktvisLoading.value) return
        viewModelScope.launch {
            _ktvisLoading.value = true
            val result = KtvisRadarClient.fetchOfficialRadarsAndSectors()
            _ktvisLoading.value = false
            if (result.radars.isNotEmpty() || result.sectors.isNotEmpty()) {
                _rawKtvisAlerts.value = result.radars
                _ktvisSectors.value = result.sectors
                if (showToast) {
                    _snackbarMessage.value =
                        "KTVIS įkelta: ${result.radars.size} matuokliai ir ${result.sectors.size} sektoriai"
                }
            } else if (showToast && result.errorMessage != null) {
                _snackbarMessage.value = result.errorMessage
            }
        }
    }

    fun toggleWazeCategory(category: WazeAlertCategory) {
        var becameEnabled = false
        _enabledWazeCategories.update { current ->
            if (category in current) {
                current - category
            } else {
                becameEnabled = true
                current + category
            }
        }
        if (becameEnabled && _wazeAlerts.value.isEmpty()) {
            refreshWazeData(showToast = true)
        }
    }

    fun refreshWazeData(showToast: Boolean = true, centerLatOverride: Double? = null, centerLngOverride: Double? = null) {
        if (_wazeLoading.value) return
        viewModelScope.launch {
            _wazeLoading.value = true
            val t = _telemetry.value
            val cLat = centerLatOverride ?: t.latitude
            val cLng = centerLngOverride ?: t.longitude
            val fetched = WazeLiveClient.fetchLiveWazeAlerts(
                centerLat = cLat,
                centerLng = cLng,
                forceRefresh = showToast
            )
            _wazeLoading.value = false
            if (fetched.isNotEmpty()) {
                _wazeAlerts.value = fetched
                if (showToast) {
                    val policeCount = fetched.count { it.wazeCategory == WazeAlertCategory.POLICE }
                    _snackbarMessage.value =
                        "Waze gyvai atnaujinta: ${fetched.size} praneš. (Policija: $policeCount)"
                }
            } else if (showToast) {
                _snackbarMessage.value = "Šiuo metu Waze pranešimų šiame regione nerasta"
            }
        }
    }

    fun toggleEismoinfoCategory(category: EismoinfoCategory) {
        var becameEnabled = false
        _enabledEismoinfoCategories.update { current ->
            if (category in current) {
                current - category
            } else {
                becameEnabled = true
                current + category
            }
        }
        if (becameEnabled && _eismoinfoItems.value.isEmpty()) {
            refreshEismoinfoData(showToast = true)
        }
    }

    fun refreshEismoinfoData(showToast: Boolean = true) {
        if (_eismoinfoLoading.value) return
        viewModelScope.launch {
            _eismoinfoLoading.value = true
            val result = EismoinfoClient.fetchAllLiveEismoinfoData()
            _eismoinfoLoading.value = false
            if (result.items.isNotEmpty()) {
                _eismoinfoItems.value = result.items
                if (showToast) {
                    val works = result.items.count { it.category == EismoinfoCategory.ROAD_WORKS }
                    val weather = result.items.count { it.category == EismoinfoCategory.WEATHER_STATIONS }
                    val cams = result.items.count { it.category == EismoinfoCategory.ROAD_CAMERAS }
                    _snackbarMessage.value =
                        "eismoinfo.lt atnaujinta: $works darbai, $weather KOS, $cams kameros"
                }
            } else if (showToast && result.errorMessage != null) {
                _snackbarMessage.value = result.errorMessage
            }
        }
    }

    fun showNotificationBanner(message: String) {
        if (message.isNotBlank()) {
            _snackbarMessage.value = message
        }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun clearStreamError() {
        _streamError.value = null
    }

    fun focusMapOn(lat: Double, lng: Double) {
        _telemetry.update {
            it.copy(focusLat = lat, focusLng = lng, focusNonce = System.currentTimeMillis())
        }
    }

    // --- Drive Mode, Waze-Style Alternative Routes, Intermediate Stop & Turn-by-Turn Navigation ---

    fun startFreeDrive() {
        _destinationPin.value = null
        _routeStopPin.value = null
        _activeRoute.value = null
        _alternativeRoutes.value = emptyList()
        _driveMode.value = DriveMode.FREE_DRIVE
        val t = _telemetry.value
        focusMapOn(t.latitude, t.longitude)
        refreshAutoSpeedLimitIfNeeded(t.latitude, t.longitude, t.heading, t.speedKmh, force = true)
        syncBridgeNavigationState()
        viewModelScope.launch { syncMyLocationToCloud(force = true) }
    }

    fun selectMapDestination(lat: Double, lng: Double) {
        val fallback = String.format(Locale.US, "%.4f, %.4f", lat, lng)
        _destinationPin.value = DestinationPin(
            lat = lat,
            lng = lng,
            label = fallback,
            isLoadingLabel = true
        )
        geocodeJob?.cancel()
        geocodeJob = viewModelScope.launch {
            val resolved = OsrmRoutingClient.reverseGeocodeShort(lat, lng)
            _destinationPin.update { current ->
                if (current != null && current.lat == lat && current.lng == lng) {
                    current.copy(label = resolved, isLoadingLabel = false)
                } else current
            }
        }
    }

    fun clearDestination() {
        geocodeJob?.cancel()
        _destinationPin.value = null
    }

    fun startRouteToDestination() {
        val pin = _destinationPin.value ?: return
        startRouteToPoint(pin.lat, pin.lng, pin.label)
    }

    fun startRouteToPoint(
        lat: Double,
        lng: Double,
        label: String,
        stopPin: DestinationPin? = null
    ) {
        if (_routeLoading.value) return
        val t = _telemetry.value
        viewModelScope.launch {
            _routeLoading.value = true
            val result = OsrmRoutingClient.fetchDrivingRoutes(
                startLat = t.latitude,
                startLng = t.longitude,
                endLat = lat,
                endLng = lng,
                destinationLabel = label,
                stopPin = stopPin
            )
            _routeLoading.value = false
            result.onSuccess { routes ->
                val primary = routes.first()
                _activeRoute.value = primary
                _alternativeRoutes.value = routes.drop(1)
                _routeStopPin.value = stopPin
                _destinationPin.value = null
                _currentStepIndex.value = if (primary.steps.size > 1) 1 else 0
                _remainingRouteMeters.value = primary.totalDistanceMeters
                _remainingRouteSeconds.value = primary.totalDurationSeconds
                _distanceToNextStepMeters.value = primary.steps.firstOrNull()?.distanceMeters ?: primary.totalDistanceMeters
                _driveMode.value = DriveMode.ROUTE_NAVIGATION
                focusMapOn(t.latitude, t.longitude)
                refreshAutoSpeedLimitIfNeeded(t.latitude, t.longitude, t.heading, t.speedKmh, force = true)
                syncBridgeNavigationState()
                syncMyLocationToCloud(force = true)
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Nepavyko apskaičiuoti maršruto"
            }
        }
    }

    fun selectAlternativeRoute(selected: NavigationRoute) {
        val current = _activeRoute.value ?: return
        val currentAlts = _alternativeRoutes.value
        if (selected == current) return
        val updatedAlts = (listOf(current) + currentAlts.filter { it != selected }).distinctBy {
            "${it.totalDistanceMeters.roundToInt()}_${it.totalDurationSeconds.roundToInt()}_${it.summaryRoadLabel}"
        }
        _activeRoute.value = selected
        _alternativeRoutes.value = updatedAlts
        _currentStepIndex.value = if (selected.steps.size > 1) 1 else 0
        _remainingRouteMeters.value = selected.totalDistanceMeters
        _remainingRouteSeconds.value = selected.totalDurationSeconds
        _distanceToNextStepMeters.value = selected.steps.firstOrNull()?.distanceMeters ?: selected.totalDistanceMeters
        _snackbarMessage.value = if (selected.summaryRoadLabel.isNotBlank()) {
            "Pasirinktas maršrutas per ${selected.summaryRoadLabel}"
        } else {
            "Pasirinktas alternatyvus maršrutas"
        }
        syncBridgeNavigationState()
    }

    fun addStopToActiveRoute(stopLat: Double, stopLng: Double, stopLabel: String) {
        val currentRoute = _activeRoute.value
        if (currentRoute != null) {
            val stop = DestinationPin(
                lat = stopLat,
                lng = stopLng,
                label = stopLabel.ifBlank { "Stotelė" },
                isLoadingLabel = false
            )
            startRouteToPoint(
                lat = currentRoute.destinationLat,
                lng = currentRoute.destinationLng,
                label = currentRoute.destinationLabel,
                stopPin = stop
            )
            _snackbarMessage.value = "Pridėta stotelė: ${stop.label}"
        } else {
            startRouteToPoint(stopLat, stopLng, stopLabel)
        }
    }

    fun removeStopFromActiveRoute() {
        val currentRoute = _activeRoute.value ?: return
        _routeStopPin.value = null
        startRouteToPoint(
            lat = currentRoute.destinationLat,
            lng = currentRoute.destinationLng,
            label = currentRoute.destinationLabel,
            stopPin = null
        )
        _snackbarMessage.value = "Tarpinė stotelė pašalinta"
    }

    fun exitDriveMode() {
        rerouteJob?.cancel()
        _isRerouting.value = false
        offRouteStrikeCount = 0
        _driveMode.value = DriveMode.IDLE
        _activeRoute.value = null
        _alternativeRoutes.value = emptyList()
        _routeStopPin.value = null
        _destinationPin.value = null
        _currentStepIndex.value = 0
        _remainingRouteMeters.value = 0.0
        _remainingRouteSeconds.value = 0.0
        _distanceToNextStepMeters.value = 0.0
        syncBridgeNavigationState()
    }

    // --- Top Navigation Address Search (Nominatim Lithuania) ---

    fun onAddressQueryChange(query: String) {
        val cleaned = query.take(80)
        _addressQuery.value = cleaned
        addressSearchJob?.cancel()
        if (cleaned.trim().length < 2) {
            _addressSuggestions.value = emptyList()
            _addressSearching.value = false
            return
        }
        addressSearchJob = viewModelScope.launch {
            _addressSearching.value = true
            delay(280L)
            val t = _telemetry.value
            val results = OsrmRoutingClient.searchAddressLithuania(
                query = cleaned,
                biasLat = t.latitude,
                biasLng = t.longitude
            )
            _addressSuggestions.value = results
            _addressSearching.value = false
        }
    }

    fun clearAddressSearch() {
        addressSearchJob?.cancel()
        _addressQuery.value = ""
        _addressSuggestions.value = emptyList()
        _addressSearching.value = false
    }

    fun selectAddressSuggestion(result: AddressSearchResult) {
        clearAddressSearch()
        _destinationPin.value = DestinationPin(
            lat = result.lat,
            lng = result.lng,
            label = result.shortTitle,
            isLoadingLabel = false
        )
        focusMapOn(result.lat, result.lng)
    }

    // --- Waze-Style Upcoming Road Alert Controls ---

    fun dismissUpcomingRoadAlert() {
        val active = _upcomingRoadAlert.value ?: return
        dismissedAlertCooldownUntilMs[active.alert.id] = System.currentTimeMillis() + 120_000L
        trackedAlertId = null
        trackedAlertMinDistMeters = Double.MAX_VALUE
        trackedAlertPassedAtMs = 0L
        _upcomingRoadAlert.value = null
    }

    private fun triggerOffRouteRecalculation(
        currentLat: Double,
        currentLng: Double,
        currentRoute: NavigationRoute
    ) {
        if (_isRerouting.value) return
        lastRerouteMs = System.currentTimeMillis()
        offRouteStrikeCount = 0
        rerouteJob?.cancel()
        rerouteJob = viewModelScope.launch {
            _isRerouting.value = true
            syncBridgeNavigationState()
            val res = OsrmRoutingClient.fetchDrivingRoutes(
                startLat = currentLat,
                startLng = currentLng,
                endLat = currentRoute.destinationLat,
                endLng = currentRoute.destinationLng,
                destinationLabel = currentRoute.destinationLabel,
                stopPin = _routeStopPin.value
            )
            _isRerouting.value = false
            res.onSuccess { newRoutes ->
                val newRoute = newRoutes.first()
                if (_driveMode.value == DriveMode.ROUTE_NAVIGATION) {
                    _activeRoute.value = newRoute
                    _alternativeRoutes.value = newRoutes.drop(1)
                    _currentStepIndex.value = if (newRoute.steps.size > 1) 1 else 0
                    _remainingRouteMeters.value = newRoute.totalDistanceMeters
                    _remainingRouteSeconds.value = newRoute.totalDurationSeconds
                    _distanceToNextStepMeters.value = newRoute.steps.firstOrNull()?.distanceMeters ?: newRoute.totalDistanceMeters
                }
            }
            syncBridgeNavigationState()
        }
    }

    private fun scheduleFreeDriveRoadSnap(rawLat: Double, rawLng: Double, nowMs: Long) {
        if (nowMs - lastFreeDriveSnapMs < 1400L) return
        lastFreeDriveSnapMs = nowMs
        freeDriveSnapJob?.cancel()
        freeDriveSnapJob = viewModelScope.launch {
            val snapped = OsrmRoutingClient.snapToNearestRoad(rawLat, rawLng, maxSnapMeters = 36.0)
            if (snapped != null) {
                lastFreeDriveSnapRawLat = rawLat
                lastFreeDriveSnapRawLng = rawLng
                lastFreeDriveSnapDeltaLat = snapped.first - rawLat
                lastFreeDriveSnapDeltaLng = snapped.second - rawLng
                lastFreeDriveSnapValidUntilMs = System.currentTimeMillis() + 3500L
            } else {
                lastFreeDriveSnapDeltaLat = 0.0
                lastFreeDriveSnapDeltaLng = 0.0
                lastFreeDriveSnapValidUntilMs = 0L
            }
        }
    }

    private fun evaluateUpcomingRoadAlerts(
        lat: Double,
        lng: Double,
        headingDeg: Double,
        speedKmh: Int,
        nowMs: Long
    ) {
        val alerts = allMapAlerts.value
        if (alerts.isEmpty()) {
            _upcomingRoadAlert.value = null
            trackedAlertId = null
            return
        }

        // Prune expired cooldowns
        val iter = dismissedAlertCooldownUntilMs.entries.iterator()
        while (iter.hasNext()) {
            if (iter.next().value <= nowMs) iter.remove()
        }

        val currentId = trackedAlertId
        if (currentId != null) {
            val currentAlert = alerts.firstOrNull { it.id == currentId }
            if (currentAlert == null) {
                trackedAlertId = null
                trackedAlertMinDistMeters = Double.MAX_VALUE
                trackedAlertPassedAtMs = 0L
                _upcomingRoadAlert.value = null
            } else {
                val dist = SectorSpeedEngine.haversineMeters(lat, lng, currentAlert.latitude, currentAlert.longitude)
                val bearingTo = RoadSnapper.bearingBetweenDeg(lat, lng, currentAlert.latitude, currentAlert.longitude)
                val angleDiff = RoadSnapper.absAngleDiffDeg(headingDeg, bearingTo)

                if (dist < trackedAlertMinDistMeters) {
                    trackedAlertMinDistMeters = dist
                }

                // Detect passing the alert (Waze-style: approached within 70m and now moving past / behind)
                val passedCondition = trackedAlertMinDistMeters <= 70.0 && (
                    dist > trackedAlertMinDistMeters + 25.0 ||
                        (speedKmh >= 10 && angleDiff > 105.0 && dist > 20.0)
                    )
                if (passedCondition && trackedAlertPassedAtMs == 0L) {
                    trackedAlertPassedAtMs = nowMs
                }

                // Auto-dismiss 5s after passing, or once 160m past, or if turned off (>650m away)
                val shouldAutoDismiss = dist > 650.0 ||
                    (trackedAlertPassedAtMs > 0L && (nowMs - trackedAlertPassedAtMs >= 5000L || dist > 160.0))

                if (shouldAutoDismiss) {
                    dismissedAlertCooldownUntilMs[currentAlert.id] = nowMs + 120_000L
                    trackedAlertId = null
                    trackedAlertMinDistMeters = Double.MAX_VALUE
                    trackedAlertPassedAtMs = 0L
                    _upcomingRoadAlert.value = null
                } else {
                    val progress = if (trackedAlertPassedAtMs > 0L) {
                        1f
                    } else {
                        (1f - (dist / 550.0).toFloat()).coerceIn(0.05f, 1f)
                    }
                    _upcomingRoadAlert.value = UpcomingRoadAlert(
                        alert = currentAlert,
                        distanceMeters = dist,
                        progressFraction = progress,
                        passedAtMs = trackedAlertPassedAtMs
                    )
                    return
                }
            }
        }

        // Look for the closest approaching alert ahead of the driver
        val maxRangeMeters = if (speedKmh >= 10) 550.0 else 220.0
        var bestAlert: RoadAlert? = null
        var bestDist = Double.MAX_VALUE

        for (alert in alerts) {
            if (dismissedAlertCooldownUntilMs.containsKey(alert.id)) continue
            val dist = SectorSpeedEngine.haversineMeters(lat, lng, alert.latitude, alert.longitude)
            if (dist > maxRangeMeters) continue
            if (speedKmh >= 10 && dist > 35.0) {
                val bearingTo = RoadSnapper.bearingBetweenDeg(lat, lng, alert.latitude, alert.longitude)
                val angleDiff = RoadSnapper.absAngleDiffDeg(headingDeg, bearingTo)
                if (angleDiff > 75.0) continue
            }
            if (dist < bestDist) {
                bestDist = dist
                bestAlert = alert
            }
        }

        if (bestAlert != null) {
            trackedAlertId = bestAlert.id
            trackedAlertMinDistMeters = bestDist
            trackedAlertPassedAtMs = 0L
            _upcomingRoadAlert.value = UpcomingRoadAlert(
                alert = bestAlert,
                distanceMeters = bestDist,
                progressFraction = (1f - (bestDist / 550.0).toFloat()).coerceIn(0.05f, 1f),
                passedAtMs = 0L
            )
        }
    }

    fun togglePoiTypes(types: Set<AutomotivePoiType>) {
        var becameNonEmpty = false
        _enabledPoiTypes.update { current ->
            val next = if (types.all { it in current }) current - types else current + types
            becameNonEmpty = next.isNotEmpty()
            next
        }
        if (becameNonEmpty) {
            val t = _telemetry.value
            val cLat = if (!lastPoiCenterLat.isNaN()) lastPoiCenterLat else t.latitude
            val cLng = if (!lastPoiCenterLng.isNaN()) lastPoiCenterLng else t.longitude
            forceLoadPoisAround(cLat, cLng)
        }
    }

    private fun forceLoadPoisAround(lat: Double, lng: Double) {
        loadPoisForViewport(
            south = lat - 0.032,
            west = lng - 0.048,
            north = lat + 0.032,
            east = lng + 0.048,
            zoom = 13.5f,
            force = true
        )
    }

    fun loadPoisForViewport(
        south: Double,
        west: Double,
        north: Double,
        east: Double,
        zoom: Float,
        force: Boolean = false
    ) {
        val centerLat = (south + north) / 2.0
        val centerLng = (west + east) / 2.0
        if (_enabledWazeCategories.value.isNotEmpty() && zoom >= 8.5f) {
            refreshWazeData(showToast = false, centerLatOverride = centerLat, centerLngOverride = centerLng)
        }
        if (_enabledPoiTypes.value.isEmpty() || zoom < 9.0f) return
        val now = System.currentTimeMillis()
        if (!force && !lastPoiCenterLat.isNaN() && !lastPoiCenterLng.isNaN()) {
            val moved = SectorSpeedEngine.haversineMeters(lastPoiCenterLat, lastPoiCenterLng, centerLat, centerLng)
            if (moved < 350.0 && now - lastPoiFetchMs < 35_000L && _automotivePois.value.isNotEmpty()) {
                return
            }
        }
        poiFetchJob?.cancel()
        poiFetchJob = viewModelScope.launch {
            if (!force) delay(150L) // fast debounce for pan/zoom
            _poisLoading.value = true
            val res = OsmRoadDataClient.fetchAutomotivePois(south, west, north, east)
            _poisLoading.value = false
            res.onSuccess { fetched ->
                lastPoiCenterLat = centerLat
                lastPoiCenterLng = centerLng
                lastPoiFetchMs = System.currentTimeMillis()
                if (fetched.isNotEmpty()) {
                    _automotivePois.update { existing ->
                        val merged = LinkedHashMap<String, AutomotivePoi>(existing.size + fetched.size)
                        existing.forEach { merged[it.id] = it }
                        fetched.forEach { merged[it.id] = it }
                        if (merged.size > 500) {
                            merged.values.toList().takeLast(500)
                        } else {
                            merged.values.toList()
                        }
                    }
                }
            }
        }
    }

    private fun applyCandidateRoadSpeed(candidate: RoadSpeedInfo, fromNetwork: Boolean = false) {
        val current = _osmAutoRoadSpeed.value
        if (current == null || !candidate.isEstimated || fromNetwork && current.isEstimated) {
            pendingEstimatedLimitKmh = null
            pendingEstimatedCount = 0
            _osmAutoRoadSpeed.value = candidate
            return
        }

        // If transitioning from an explicit maxspeed sign to an estimated fallback, require 2 agreeing samples
        // so brief 1-second GPS drift at intersections or ramps never flickers the sign.
        if (candidate.limitKmh == current.limitKmh) {
            pendingEstimatedLimitKmh = null
            pendingEstimatedCount = 0
            if (candidate.roadName.isNotBlank() && current.roadName.isBlank()) {
                _osmAutoRoadSpeed.value = current.copy(roadName = candidate.roadName)
            }
            return
        }

        if (pendingEstimatedLimitKmh == candidate.limitKmh) {
            pendingEstimatedCount++
        } else {
            pendingEstimatedLimitKmh = candidate.limitKmh
            pendingEstimatedCount = 1
        }
        if (pendingEstimatedCount >= 2) {
            pendingEstimatedLimitKmh = null
            pendingEstimatedCount = 0
            _osmAutoRoadSpeed.value = candidate
        }
    }

    private fun refreshAutoSpeedLimitIfNeeded(
        lat: Double,
        lng: Double,
        headingDeg: Double = Double.NaN,
        speedKmh: Int = 0,
        force: Boolean = false
    ) {
        // 1. Synchronously resolve from 450m rolling spatial cache with driving heading (0 ms latency!)
        val (_, cachedSpeed) = OsmRoadDataClient.snapAndResolveSpeedFromCache(
            lat = lat,
            lng = lng,
            headingDeg = headingDeg,
            speedKmh = speedKmh
        )
        if (cachedSpeed != null) {
            applyCandidateRoadSpeed(cachedSpeed, fromNetwork = false)
        }

        // 2. Never cancel an in-flight Overpass request while driving fast (previously caused infinite cancellation at >72 km/h!)
        val now = System.currentTimeMillis()
        if (!force && speedLimitJob?.isActive == true) {
            return
        }

        if (!force && !lastSpeedLimitQueryLat.isNaN() && !lastSpeedLimitQueryLng.isNaN()) {
            val moved = SectorSpeedEngine.haversineMeters(lastSpeedLimitQueryLat, lastSpeedLimitQueryLng, lat, lng)
            val elapsed = now - lastSpeedLimitQueryMs
            // Fetch proactively before leaving our 450m rolling cache (>175m moved) OR if no cached road matched (>2.8s)
            val needsCacheRefresh = moved >= 175.0 || (cachedSpeed == null && elapsed >= 2800L) || elapsed >= 18_000L
            if (!needsCacheRefresh) return
        }

        lastSpeedLimitQueryLat = lat
        lastSpeedLimitQueryLng = lng
        lastSpeedLimitQueryMs = now
        speedLimitJob = viewModelScope.launch {
            val info = OsmRoadDataClient.fetchRoadSpeedLimit(
                lat = lat,
                lng = lng,
                headingDeg = headingDeg,
                speedKmh = speedKmh
            )
            if (info != null) {
                // Re-resolve against the freshest telemetry position after network return
                val freshTelem = _telemetry.value
                val (_, freshCached) = OsmRoadDataClient.snapAndResolveSpeedFromCache(
                    lat = freshTelem.latitude,
                    lng = freshTelem.longitude,
                    headingDeg = freshTelem.heading,
                    speedKmh = freshTelem.speedKmh
                )
                applyCandidateRoadSpeed(freshCached ?: info, fromNetwork = true)
                syncBridgeNavigationState()
            }
        }
    }

    private fun updateActiveRouteProgress(lat: Double, lng: Double, speedMps: Double) {
        val route = _activeRoute.value ?: return

        // Check if intermediate stop has been reached
        val stop = _routeStopPin.value
        if (stop != null) {
            val distToStop = SectorSpeedEngine.haversineMeters(lat, lng, stop.latitude, stop.longitude)
            if (distToStop <= 45.0) {
                _routeStopPin.value = null
                _snackbarMessage.value = "Pasiekta tarpinė stotelė: ${stop.label}"
            }
        }

        val distToDest = SectorSpeedEngine.haversineMeters(lat, lng, route.destinationLat, route.destinationLng)
        if (distToDest <= 38.0) {
            _snackbarMessage.value = "Atvykote: ${route.destinationLabel}"
            exitDriveMode()
            return
        }

        val steps = route.steps
        var idx = _currentStepIndex.value.coerceIn(0, (steps.lastIndex).coerceAtLeast(0))
        if (steps.isNotEmpty()) {
            // Advance step if driver has passed current maneuver waypoint
            while (idx < steps.lastIndex) {
                val dToStep = SectorSpeedEngine.haversineMeters(lat, lng, steps[idx].locationLat, steps[idx].locationLng)
                if (dToStep <= 35.0) {
                    idx++
                } else {
                    break
                }
            }
            _currentStepIndex.value = idx
            val nextStep = steps[idx]
            val distToNext = SectorSpeedEngine.haversineMeters(lat, lng, nextStep.locationLat, nextStep.locationLng)
            _distanceToNextStepMeters.value = distToNext

            var remDist = distToNext
            for (k in idx until steps.lastIndex) {
                remDist += steps[k].distanceMeters
            }
            val clampedRem = maxOf(remDist, distToDest)
            _remainingRouteMeters.value = clampedRem
            val estSpeedMps = if (speedMps >= 4.0) {
                (speedMps * 0.65 + (route.totalDistanceMeters / route.totalDurationSeconds.coerceAtLeast(1.0)) * 0.35)
            } else {
                (route.totalDistanceMeters / route.totalDurationSeconds.coerceAtLeast(1.0)).coerceIn(8.0, 30.0)
            }
            _remainingRouteSeconds.value = clampedRem / estSpeedMps.coerceAtLeast(5.0)
        } else {
            _remainingRouteMeters.value = distToDest
            _remainingRouteSeconds.value = distToDest / speedMps.coerceAtLeast(10.0)
        }
    }

    fun onGpsSample(sample: GpsSample, fromBackgroundService: Boolean = false) {
        if (!fromBackgroundService) {
            lastForegroundGpsMs = System.currentTimeMillis()
        }
        val prevTelemetry = _telemetry.value
        val nowMs = sample.timestampMs

        // 1. Reject wild GPS jump / multipath outliers so the car dot never teleports
        if (prevTelemetry.hasGpsFix &&
            RoadSnapper.isGpsJumpOutlier(
                prevLat = prevTelemetry.latitude,
                prevLng = prevTelemetry.longitude,
                prevTimestampMs = prevTelemetry.lastFixTimestampMs,
                newLat = sample.latitude,
                newLng = sample.longitude,
                newTimestampMs = nowMs,
                accuracyMeters = sample.accuracyMeters
            )
        ) {
            return
        }

        // 2. Always-on Road Snapping ("prilipdymas prie kelio") + Automatic Off-Route Recalculation
        var resolvedLat = sample.latitude
        var resolvedLng = sample.longitude
        var snappedRoadBearingDeg: Double? = null
        var isBidirectionalRoadSegment = true

        val route = _activeRoute.value
        if (route != null && route.points.size >= 2) {
            val snap = RoadSnapper.snapToPolyline(
                lat = sample.latitude,
                lng = sample.longitude,
                polyline = route.points,
                maxSnapMeters = 45.0
            )
            if (snap != null) {
                resolvedLat = snap.snappedLat
                resolvedLng = snap.snappedLng
                snappedRoadBearingDeg = snap.segmentBearingDeg
                isBidirectionalRoadSegment = false // active route polyline is strictly directed forward!
                offRouteStrikeCount = 0
            } else {
                val distOffRoute = RoadSnapper.distanceToPolylineMeters(
                    sample.latitude,
                    sample.longitude,
                    route.points
                )
                if (distOffRoute > 55.0) {
                    offRouteStrikeCount++
                    if ((offRouteStrikeCount >= 2 || distOffRoute > 85.0) &&
                        !_isRerouting.value &&
                        nowMs - lastRerouteMs >= 6000L
                    ) {
                        triggerOffRouteRecalculation(sample.latitude, sample.longitude, route)
                    }
                } else {
                    offRouteStrikeCount = 0
                }
            }
        } else {
            // Free-drive / Idle mode road snapping (heading-aware so intersections/overpasses don't steal snap!)
            val headingHint = if (sample.speedKmh >= 7) sample.heading else prevTelemetry.heading
            val (cachedSnap, cachedSpeed) = OsmRoadDataClient.snapAndResolveSpeedFromCache(
                lat = sample.latitude,
                lng = sample.longitude,
                headingDeg = headingHint,
                speedKmh = sample.speedKmh,
                maxSnapMeters = 36.0
            )
            if (cachedSpeed != null) {
                applyCandidateRoadSpeed(cachedSpeed, fromNetwork = false)
            }
            if (cachedSnap != null) {
                resolvedLat = cachedSnap.lat
                resolvedLng = cachedSnap.lng
                snappedRoadBearingDeg = cachedSnap.segmentBearingDeg
                isBidirectionalRoadSegment = cachedSnap.isBidirectional
            } else if (nowMs <= lastFreeDriveSnapValidUntilMs && !lastFreeDriveSnapRawLat.isNaN()) {
                val movedSinceAnchor = SectorSpeedEngine.haversineMeters(
                    lastFreeDriveSnapRawLat,
                    lastFreeDriveSnapRawLng,
                    sample.latitude,
                    sample.longitude
                )
                if (movedSinceAnchor <= 48.0) {
                    resolvedLat = (sample.latitude + lastFreeDriveSnapDeltaLat).coerceIn(-85.0, 85.0)
                    resolvedLng = (sample.longitude + lastFreeDriveSnapDeltaLng).coerceIn(-180.0, 180.0)
                }
            }
            scheduleFreeDriveRoadSnap(sample.latitude, sample.longitude, nowMs)
        }

        // 3. Automatic Spot Check-in ("aš spote" kai lokacija yra netoliese)
        val currentMeets = meets.value
        val nearbyMeet = currentMeets.firstOrNull { meet ->
            SectorSpeedEngine.haversineMeters(resolvedLat, resolvedLng, meet.latitude, meet.longitude) <= 180.0
        }
        if (nearbyMeet != null) {
            if (autoCheckedInMeetId != nearbyMeet.id ||
                (currentUserId !in nearbyMeet.checkedInUids && nowMs - lastMeetCheckInSyncMs >= 10_000L)
            ) {
                autoCheckedInMeetId = nearbyMeet.id
                lastMeetCheckInSyncMs = nowMs
                viewModelScope.launch {
                    repository.ensureMeetCheckIn(nearbyMeet, shouldBeCheckedIn = true)
                }
            }
        } else if (autoCheckedInMeetId != null) {
            val prevMeet = currentMeets.firstOrNull { it.id == autoCheckedInMeetId }
            val distFromPrev = if (prevMeet != null) {
                SectorSpeedEngine.haversineMeters(resolvedLat, resolvedLng, prevMeet.latitude, prevMeet.longitude)
            } else {
                999.0
            }
            if (distFromPrev > 240.0) {
                autoCheckedInMeetId = null
                lastMeetCheckInSyncMs = nowMs
                if (prevMeet != null) {
                    viewModelScope.launch {
                        repository.ensureMeetCheckIn(prevMeet, shouldBeCheckedIn = false)
                    }
                }
            }
        }
        val resolvedSpotName = nearbyMeet?.spotName ?: ""

        // 4. Trajectory-Based Direction Prediction (prevents map spinning on GPS/compass inaccuracies)
        val fusedHeading = RoadSnapper.predictDrivingHeadingDeg(
            history = trajectoryHistory,
            currentLat = resolvedLat,
            currentLng = resolvedLng,
            currentTimestampMs = nowMs,
            rawGpsHeadingDeg = sample.heading,
            speedKmh = sample.speedKmh,
            previousHeadingDeg = prevTelemetry.heading,
            roadSegmentBearingDeg = snappedRoadBearingDeg,
            isBidirectionalRoadSegment = isBidirectionalRoadSegment
        )
        val resolvedHeading = fusedHeading

        _telemetry.update { prev ->
            prev.copy(
                latitude = resolvedLat,
                longitude = resolvedLng,
                speedKmh = sample.speedKmh,
                speedMps = sample.speedMps,
                heading = fusedHeading,
                lastFixTimestampMs = nowMs,
                hasGpsFix = true,
                manualSpotName = when {
                    resolvedSpotName.isNotBlank() -> resolvedSpotName
                    autoCheckedInMeetId == null && currentMeets.any { it.spotName == prev.manualSpotName } -> ""
                    else -> prev.manualSpotName
                }
            )
        }

        // If this is the first real GPS fix, immediately load POIs and live Waze alerts around the real coordinates
        if (!prevTelemetry.hasGpsFix || _automotivePois.value.isEmpty()) {
            forceLoadPoisAround(resolvedLat, resolvedLng)
            refreshWazeData(showToast = false, centerLatOverride = resolvedLat, centerLngOverride = resolvedLng)
        }

        // Query heading-aligned road speed limit from OSM / OSRM + rolling 450m cache
        refreshAutoSpeedLimitIfNeeded(
            lat = resolvedLat,
            lng = resolvedLng,
            headingDeg = resolvedHeading,
            speedKmh = sample.speedKmh,
            force = _osmAutoRoadSpeed.value == null
        )

        // Advance active OSRM turn-by-turn route if navigating
        updateActiveRouteProgress(resolvedLat, resolvedLng, sample.speedMps)

        // Sync state to NavigationStateBridge (Android Auto + Foreground Service)
        syncBridgeNavigationState()

        // Evaluate Waze-style upcoming road alerts (auto-shows ahead, auto-dismisses after passing)
        evaluateUpcomingRoadAlerts(
            lat = resolvedLat,
            lng = resolvedLng,
            headingDeg = resolvedHeading,
            speedKmh = sample.speedKmh,
            nowMs = nowMs
        )

        // Append GPS breadcrumb along road curves while recording a Speed Sector
        val currentRecorded = _sectorRecordingPoints.value
        if (currentRecorded.isNotEmpty()) {
            val last = currentRecorded.last()
            val movedMeters = SectorSpeedEngine.haversineMeters(
                last.first,
                last.second,
                resolvedLat,
                resolvedLng
            )
            if (movedMeters in 10.0..2000.0) {
                val updated = currentRecorded + (resolvedLat to resolvedLng)
                _sectorRecordingPoints.value = if (updated.size > 220) {
                    SectorSpeedEngine.downsamplePolyline(updated, maxPoints = 200)
                } else {
                    updated
                }
            }
        }

        SectorSpeedEngine.onRealGpsSample(
            latitude = resolvedLat,
            longitude = resolvedLng,
            currentSpeedKmh = sample.speedKmh,
            sectors = allMapSectors.value,
            headingDeg = resolvedHeading,
            nowMs = nowMs
        )

        val now = System.currentTimeMillis()
        val isActivelyDriving = sample.speedKmh >= 5 || _driveMode.value != DriveMode.IDLE
        val publishIntervalMs = if (isActivelyDriving) 1500L else 5000L
        if (now - lastPublishMs >= publishIntervalMs) {
            viewModelScope.launch { syncMyLocationToCloud(force = false) }
        }
    }

    /**
     * Records device compass azimuth without letting in-car magnetometer noise spin the map camera.
     * Only gently nudges initial orientation before the first driving trajectory is established.
     */
    fun onCompassHeading(azimuthDeg: Double) {
        val cleanAzimuth = ((azimuthDeg % 360.0) + 360.0) % 360.0
        _telemetry.update { prev ->
            val updatedHeading = if (!prev.hasGpsFix && trajectoryHistory.size < 2) {
                val delta = RoadSnapper.shortestAngleDiffDeg(prev.heading, cleanAzimuth)
                if (kotlin.math.abs(delta) > 6.0) {
                    ((prev.heading + delta * 0.12) % 360.0 + 360.0) % 360.0
                } else {
                    prev.heading
                }
            } else {
                prev.heading
            }
            prev.copy(
                compassHeadingDeg = cleanAzimuth,
                heading = updatedHeading
            )
        }
    }

    fun toggleLocationSharing() {
        _telemetry.update { it.copy(sharingActive = !it.sharingActive) }
        val active = _telemetry.value.sharingActive
        _snackbarMessage.value = if (active) {
            "Lokacija matoma tik tavo draugams"
        } else {
            "Nematomas režimas įjungtas - draugai nemato tavo vietos"
        }
        viewModelScope.launch { syncMyLocationToCloud(force = true) }
    }

    fun setManualSpotStatus(spotName: String) {
        _telemetry.update { it.copy(manualSpotName = spotName) }
        _snackbarMessage.value = if (spotName.isNotBlank()) {
            "Būsena pakeista: Spote • $spotName"
        } else {
            "Išvykai iš spoto"
        }
        viewModelScope.launch { syncMyLocationToCloud(force = true) }
    }

    private suspend fun syncMyLocationToCloud(
        force: Boolean,
        friendsOverride: List<String>? = null,
        profileOverride: UserProfile? = null,
        carOverride: GarageCar? = null
    ) {
        val now = System.currentTimeMillis()
        val t = _telemetry.value
        val minInterval = if (t.speedKmh >= 5 || _driveMode.value != DriveMode.IDLE) 1400L else 4500L
        if (!force && now - lastPublishMs < minInterval) return
        lastPublishMs = now

        val profile = profileOverride ?: myProfile.value
        val activeCar = carOverride ?: myCars.value.firstOrNull { it.activeCar } ?: myCars.value.firstOrNull()
        val friends = friendsOverride ?: acceptedFriendUids.value

        val nearbyMeet = meets.value.firstOrNull { meet ->
            SectorSpeedEngine.haversineMeters(t.latitude, t.longitude, meet.latitude, meet.longitude) <= 180.0
        }
        val activeSpot = t.manualSpotName.trim().ifBlank { nearbyMeet?.spotName.orEmpty() }

        val isAtGarage = profile?.garageLat != null && profile.garageLng != null &&
            t.speedKmh < 12 &&
            SectorSpeedEngine.haversineMeters(t.latitude, t.longitude, profile.garageLat, profile.garageLng) <= 140.0

        val isAtHome = profile?.homeLat != null && profile.homeLng != null &&
            t.speedKmh < 12 &&
            SectorSpeedEngine.haversineMeters(t.latitude, t.longitude, profile.homeLat, profile.homeLng) <= 140.0

        val (status, resolvedSpotLabel) = when {
            activeSpot.isNotBlank() -> PresenceStatus.AT_SPOT to activeSpot
            isAtGarage -> PresenceStatus.GARAGE to "Garaže"
            isAtHome -> PresenceStatus.HOME to "Namuose"
            t.speedKmh >= 5 || _driveMode.value != DriveMode.IDLE -> PresenceStatus.DRIVING to ""
            else -> PresenceStatus.GARAGE to ""
        }

        repository.publishLocation(
            profile = profile,
            activeCar = activeCar,
            latitude = t.latitude,
            longitude = t.longitude,
            speedKmh = t.speedKmh,
            heading = t.heading,
            presenceStatus = status,
            spotName = resolvedSpotLabel,
            sharingActive = t.sharingActive,
            acceptedFriendUids = friends
        )
    }

    // --- Road Alerts ---

    fun reportRoadAlert(type: AlertType, note: String, lat: Double, lng: Double) {
        viewModelScope.launch {
            val profile = myProfile.value
            val car = myCars.value.firstOrNull { it.activeCar }?.fullTitle ?: profile?.activeCarName.orEmpty()
            val res = repository.createRoadAlert(
                type = type,
                note = note,
                latitude = lat,
                longitude = lng,
                reporterName = profile?.displayName ?: "Vairuotojas",
                reporterCar = car
            )
            _snackbarMessage.value = if (res.isSuccess) {
                "Pranešta: ${type.labelLt}"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko išsiųsti pranešimo"
            }
        }
    }

    fun voteOnAlert(alert: RoadAlert, confirm: Boolean) {
        viewModelScope.launch {
            val res = repository.voteOnAlert(alert, confirm)
            _snackbarMessage.value = if (res.isSuccess) {
                if (confirm) "Patvirtinta: dar stovi" else "Pažymėta: nebėra"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Balsuoti nepavyko"
            }
        }
    }

    // --- Speed Sectors (Atstuminis greitis — curved GPS breadcrumb path recording) ---

    fun startSectorRecording() {
        val t = _telemetry.value
        _sectorRecordingPoints.value = listOf(t.latitude to t.longitude)
        _snackbarMessage.value = "Sektoriaus pradžia pažymėta dabartinėje GPS vietoje - važiuok ir paspausk „Baigti“"
    }

    fun cancelSectorRecording() {
        _sectorRecordingPoints.value = emptyList()
    }

    fun finishSectorRecording(speedLimitKmh: Int) {
        val recorded = _sectorRecordingPoints.value
        if (recorded.isEmpty()) return
        val t = _telemetry.value
        val currentPoint = t.latitude to t.longitude
        val last = recorded.last()
        val tailDist = SectorSpeedEngine.haversineMeters(last.first, last.second, currentPoint.first, currentPoint.second)
        val combined = if (recorded.size == 1 || tailDist >= 2.0) {
            recorded + currentPoint
        } else {
            recorded
        }
        val finalPoints = SectorSpeedEngine.downsamplePolyline(combined, maxPoints = 200)
        val start = finalPoints.first()
        val end = finalPoints.last()
        val curvedDistMeters = SectorSpeedEngine.polylineDistanceMeters(finalPoints)
            .roundToInt()
            .coerceIn(50, 100_000)

        val distLabel = if (curvedDistMeters >= 1000) {
            String.format(Locale.US, "%.1f km", curvedDistMeters / 1000.0)
        } else {
            "$curvedDistMeters m"
        }
        val encodedRoute = finalPoints.map { KtvisRadarClient.encodeLatLng(it.first, it.second) }

        _sectorRecordingPoints.value = emptyList()

        viewModelScope.launch {
            val res = repository.createSpeedSector(
                name = "Sektorius $speedLimitKmh km/h ($distLabel)",
                startLat = start.first,
                startLng = start.second,
                endLat = end.first,
                endLng = end.second,
                routePoints = encodedRoute,
                distanceMeters = curvedDistMeters,
                speedLimitKmh = speedLimitKmh,
                creatorName = myProfile.value?.displayName ?: "Vairuotojas"
            )
            _snackbarMessage.value = if (res.isSuccess) {
                "Sektorinis matuoklis išsaugotas ($speedLimitKmh km/h • ${finalPoints.size} taškų)"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko sukurti sektoriaus"
            }
        }
    }

    fun startSectorTracking(sector: SpeedSector, simulationMode: Boolean) {
        simulationJob?.cancel()
        val initialSpeed = if (simulationMode) sector.speedLimitKmh else _telemetry.value.speedKmh
        _telemetry.update { it.copy(simTargetSpeedKmh = initialSpeed) }
        SectorSpeedEngine.startManualOrSimulatedSector(sector, initialSpeed, simulationMode)

        if (simulationMode) {
            simulationJob = viewModelScope.launch {
                while (isActive && SectorSpeedEngine.activeSector.value != null) {
                    delay(1000L)
                    val targetSpeed = _telemetry.value.simTargetSpeedKmh
                    val stepSec = maxOf(2.0, sector.distanceMeters / 450.0)
                    val pos = SectorSpeedEngine.advanceSimulationStep(targetSpeed, stepSeconds = stepSec)
                    if (pos != null) {
                        _telemetry.update {
                            it.copy(
                                latitude = pos.first,
                                longitude = pos.second,
                                speedKmh = targetSpeed
                            )
                        }
                    }
                }
            }
        }
    }

    fun updateSimulationSpeed(speedKmh: Int) {
        _telemetry.update { it.copy(simTargetSpeedKmh = speedKmh.coerceIn(30, 220)) }
    }

    fun stopActiveSector() {
        simulationJob?.cancel()
        SectorSpeedEngine.cancelActiveSector()
    }

    fun dismissCompletedSector() {
        SectorSpeedEngine.dismissCompletedResult()
    }

    // --- Garage & Profile ---

    fun updateProfile(
        displayName: String,
        handle: String,
        bio: String,
        avatarBase64: String?,
        homeLat: Double? = null,
        homeLng: Double? = null,
        homeAddress: String = "",
        garageLat: Double? = null,
        garageLng: Double? = null,
        garageAddress: String = ""
    ) {
        viewModelScope.launch {
            val res = repository.updateUserProfile(
                displayName = displayName,
                handle = handle,
                bio = bio,
                avatarBase64 = avatarBase64,
                homeLat = homeLat,
                homeLng = homeLng,
                homeAddress = homeAddress,
                garageLat = garageLat,
                garageLng = garageLng,
                garageAddress = garageAddress
            )
            _snackbarMessage.value = if (res.isSuccess) {
                "Profilis ir namų / garažo lokacijos išsaugotos"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko atnaujinti profilio"
            }
            if (res.isSuccess) {
                syncMyLocationToCloud(force = true)
            }
        }
    }

    fun saveCar(
        existingCarId: String?,
        make: String,
        model: String,
        year: Int,
        powerKw: Int,
        engineDisplacement: String,
        bodyStyle: CarBodyStyle,
        colorHex: String,
        plate: String,
        modItems: List<String>,
        modsSummary: String,
        photoBase64: String?,
        makeActive: Boolean
    ) {
        viewModelScope.launch {
            val res = repository.saveCar(
                existingCarId = existingCarId,
                make = make,
                model = model,
                year = year,
                powerKw = powerKw,
                engineDisplacement = engineDisplacement,
                bodyStyle = bodyStyle,
                colorHex = colorHex,
                plate = plate,
                modItems = modItems,
                modsSummary = modsSummary,
                photoBase64 = photoBase64,
                makeActive = makeActive,
                otherCars = myCars.value
            )
            _snackbarMessage.value = if (res.isSuccess) {
                val engineSuffix = if (engineDisplacement.isNotBlank()) "$engineDisplacement • " else ""
                "Automobilis išsaugotas garaže ($engineSuffix$powerKw kW)"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko išsaugoti automobilio"
            }
        }
    }

    fun setActiveCar(car: GarageCar) {
        viewModelScope.launch {
            val res = repository.setActiveCar(car, myCars.value)
            if (res.isSuccess) {
                _snackbarMessage.value = "Aktyvus automobilis: ${car.fullTitle} (${car.powerKw} kW)"
            }
        }
    }

    fun deleteCar(carId: String) {
        viewModelScope.launch {
            val res = repository.deleteCar(carId)
            _snackbarMessage.value = if (res.isSuccess) "Automobilis pašalintas" else "Nepavyko pašalinti"
        }
    }

    fun observeFriendCars(friendUid: String): Flow<List<GarageCar>> =
        repository.observeFriendCars(currentUserId, friendUid)

    // --- Friendships ---

    fun sendFriendRequest(target: UserProfile) {
        viewModelScope.launch {
            val res = repository.sendFriendRequest(target, myProfile.value?.displayName ?: "Vairuotojas")
            _snackbarMessage.value = if (res.isSuccess) {
                "Kvietimas išsiųstas vairuotojui ${target.displayName}"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko išsiųsti kvietimo"
            }
        }
    }

    fun acceptFriendRequest(friendship: Friendship) {
        viewModelScope.launch {
            val res = repository.acceptFriendRequest(friendship.id)
            _snackbarMessage.value = if (res.isSuccess) {
                "Draugystė patvirtinta - dabar matote vienas kito lokacijas"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko patvirtinti"
            }
        }
    }

    fun removeFriendship(friendshipId: String) {
        viewModelScope.launch {
            val res = repository.removeFriendship(friendshipId)
            if (res.isSuccess) _snackbarMessage.value = "Draugas pašalintas"
        }
    }

    // --- Meets & Spots ---

    fun createMeet(
        title: String,
        spotName: String,
        description: String,
        scheduledTimeLabel: String,
        lat: Double,
        lng: Double
    ) {
        viewModelScope.launch {
            val profile = myProfile.value
            val car = myCars.value.firstOrNull { it.activeCar }?.fullTitle ?: profile?.activeCarName.orEmpty()
            val res = repository.createMeet(
                title = title,
                spotName = spotName,
                description = description,
                scheduledTimeLabel = scheduledTimeLabel,
                latitude = lat,
                longitude = lng,
                hostName = profile?.displayName ?: "Vairuotojas",
                hostCar = car
            )
            _snackbarMessage.value = if (res.isSuccess) {
                "Susitikimas „$title“ sukurtas spote „$spotName“"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko sukurti susitikimo"
            }
        }
    }

    fun toggleMeetRsvp(meet: CarMeet) {
        viewModelScope.launch {
            repository.toggleMeetRsvp(meet)
        }
    }

    fun toggleMeetCheckIn(meet: CarMeet) {
        viewModelScope.launch {
            val res = repository.toggleMeetCheckIn(meet)
            res.onSuccess { checkedIn ->
                setManualSpotStatus(if (checkedIn) meet.spotName else "")
            }
        }
    }

    fun deleteMeet(meet: CarMeet) {
        viewModelScope.launch {
            val res = repository.deleteMeet(meet.id)
            if (res.isSuccess) {
                if (_telemetry.value.manualSpotName == meet.spotName) {
                    setManualSpotStatus("")
                }
                _snackbarMessage.value = "Susitikimas „${meet.title}“ ištrintas"
            } else {
                _snackbarMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Nepavyko ištrinti susitikimo"
            }
        }
    }

    // --- Direct Friend Chat ---

    fun roomIdFor(friendUid: String): String = repository.pairDocId(currentUserId, friendUid)

    fun observeMessages(friendUid: String): Flow<List<ChatMessage>> =
        repository.observeChatMessages(currentUserId, roomIdFor(friendUid))

    fun sendChatMessage(friendUid: String, text: String, photoBase64: String?) {
        viewModelScope.launch {
            val roomId = roomIdFor(friendUid)
            val existingRoom = chatRooms.value.firstOrNull { it.id == roomId }
            val res = repository.sendChatMessage(
                friendUid = friendUid,
                myName = myProfile.value?.displayName ?: "Vairuotojas",
                text = text,
                photoBase64 = photoBase64,
                existingRoom = existingRoom
            )
            if (res.isFailure) {
                _snackbarMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Nepavyko išsiųsti žinutės"
            }
        }
    }

    // --- Social Car Posts ---

    fun createPost(
        photoBase64: String,
        caption: String,
        carId: String,
        carLabel: String,
        visibility: PostVisibility,
        taggedDriverUids: List<String> = emptyList(),
        taggedDriverLabels: List<String> = emptyList(),
        taggedCarLabels: List<String> = emptyList()
    ) {
        viewModelScope.launch {
            val res = repository.createPost(
                photoBase64 = photoBase64,
                caption = caption,
                carId = carId,
                carLabel = carLabel,
                taggedDriverUids = taggedDriverUids,
                taggedDriverLabels = taggedDriverLabels,
                taggedCarLabels = taggedCarLabels,
                visibility = visibility,
                acceptedFriendUids = acceptedFriendUids.value,
                profile = myProfile.value
            )
            _snackbarMessage.value = if (res.isSuccess) {
                if (visibility == PostVisibility.PUBLIC) "Postas paskelbtas viešai!" else "Postas paskelbtas draugams!"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko paskelbti posto"
            }
        }
    }

    fun togglePostLike(post: CarPost) {
        viewModelScope.launch {
            repository.togglePostLike(post)
        }
    }

    fun observePostComments(post: CarPost): Flow<List<PostComment>> =
        repository.observePostComments(currentUserId, post)

    fun addPostComment(post: CarPost, text: String) {
        viewModelScope.launch {
            val res = repository.addPostComment(post, text, myProfile.value)
            if (res.isFailure) {
                _snackbarMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Nepavyko pridėti komentaro"
            }
        }
    }

    fun deletePostComment(post: CarPost, commentId: String) {
        viewModelScope.launch {
            val res = repository.deletePostComment(post, commentId)
            if (res.isFailure) {
                _snackbarMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Nepavyko ištrinti komentaro"
            }
        }
    }

    fun deletePost(postId: String) {
        viewModelScope.launch {
            val res = repository.deletePost(postId)
            _snackbarMessage.value = if (res.isSuccess) "Postas ištrintas" else "Nepavyko ištrinti posto"
        }
    }

    // --- Admin Panel: Salted SHA-256 PIN Auth, KTVIS Speed Overrides & Alert Moderation ---

    fun verifyAdminPin(pin: String): Boolean {
        val cfg = adminPinConfig.value ?: return false
        val clean = pin.filter(Char::isDigit)
        if (clean.length !in 4..6 || cfg.pinSalt.isBlank() || cfg.pinHash.length != 64) return false
        val computed = hashPinWithSalt(cfg.pinSalt, clean)
        return MessageDigest.isEqual(
            computed.toByteArray(Charsets.UTF_8),
            cfg.pinHash.lowercase(Locale.US).toByteArray(Charsets.UTF_8)
        )
    }

    fun setupOrUpdateAdminPin(pin: String, onResult: (Boolean, String?) -> Unit) {
        val clean = pin.filter(Char::isDigit)
        if (clean.length !in 4..6) {
            onResult(false, "PIN kodas turi būti 4–6 skaitmenų.")
            return
        }
        viewModelScope.launch {
            val saltBytes = ByteArray(16)
            SecureRandom().nextBytes(saltBytes)
            val saltHex = saltBytes.joinToString("") { "%02x".format(it) }
            val hashHex = hashPinWithSalt(saltHex, clean)
            val res = repository.saveAdminPinConfig(pinSalt = saltHex, pinHash = hashHex)
            if (res.isSuccess) {
                _snackbarMessage.value = "Administratoriaus PIN kodas išsaugotas"
                onResult(true, null)
            } else {
                onResult(false, res.exceptionOrNull()?.localizedMessage ?: "Nepavyko išsaugoti PIN kodo")
            }
        }
    }

    fun adminSetKtvisSpeedOverride(sector: SpeedSector, newLimitKmh: Int) {
        viewModelScope.launch {
            val clamped = newLimitKmh.coerceIn(20, 150)
            val res = repository.setKtvisSpeedOverride(
                rawSectorId = sector.id,
                sectorName = sector.name,
                speedLimitKmh = clamped
            )
            _snackbarMessage.value = if (res.isSuccess) {
                "KTVIS greitis atnaujintas: ${sector.name.take(28)} → $clamped km/h"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko atnaujinti KTVIS greičio"
            }
        }
    }

    fun adminResetKtvisSpeedOverride(sector: SpeedSector) {
        viewModelScope.launch {
            val res = repository.deleteKtvisSpeedOverride(sector.id)
            _snackbarMessage.value = if (res.isSuccess) {
                "Atstatytas originalus KTVIS greitis (${sector.originalKtvisLimitKmh} km/h)"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko atstatyti greičio"
            }
        }
    }

    fun adminDeleteKtvisSector(sector: SpeedSector) {
        viewModelScope.launch {
            if (SectorSpeedEngine.activeSector.value?.sector?.id == sector.id) {
                SectorSpeedEngine.cancelActiveSector()
            }
            val res = repository.setKtvisSpeedOverride(
                rawSectorId = sector.id,
                sectorName = sector.name,
                speedLimitKmh = sector.speedLimitKmh.coerceIn(20, 150),
                hidden = true
            )
            _snackbarMessage.value = if (res.isSuccess) {
                "KTVIS sektorius pašalintas iš žemėlapio: ${sector.name.take(30)}"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko pašalinti KTVIS sektoriaus"
            }
        }
    }

    fun adminDeleteKtvisRadar(radar: RoadAlert) {
        viewModelScope.launch {
            val res = repository.setKtvisRadarHidden(
                rawRadarId = radar.id,
                radarName = radar.note.ifBlank { "KTVIS stacionarus radaras" },
                hidden = true
            )
            _snackbarMessage.value = if (res.isSuccess) {
                "KTVIS radaras pašalintas iš žemėlapio"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko pašalinti KTVIS radaro"
            }
        }
    }

    fun adminResyncKtvisFromScratch() {
        if (_ktvisLoading.value) return
        viewModelScope.launch {
            _ktvisLoading.value = true
            val clearRes = repository.resetAllHiddenKtvisItems(ktvisOverrides.value.values)
            val result = KtvisRadarClient.fetchOfficialRadarsAndSectors()
            _ktvisLoading.value = false
            if (result.radars.isNotEmpty() || result.sectors.isNotEmpty()) {
                _rawKtvisAlerts.value = result.radars
                _ktvisSectors.value = result.sectors
                val restoredCount = clearRes.getOrDefault(0)
                _snackbarMessage.value =
                    "KTVIS sinchronizuota iš naujo: ${result.radars.size} rad., ${result.sectors.size} sekt. (atstatyta: $restoredCount)"
            } else if (result.errorMessage != null) {
                _snackbarMessage.value = result.errorMessage
            }
        }
    }

    fun adminSaveRoadSpeedLimit(
        existingId: String?,
        roadName: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Int,
        speedLimitKmh: Int
    ) {
        viewModelScope.launch {
            val res = repository.saveAdminRoadSpeedLimit(
                rawRoadId = existingId,
                roadName = roadName,
                latitude = latitude,
                longitude = longitude,
                radiusMeters = radiusMeters,
                speedLimitKmh = speedLimitKmh
            )
            _snackbarMessage.value = if (res.isSuccess) {
                "Kelio greičio limitas išsaugotas: $roadName ($speedLimitKmh km/h)"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko išsaugoti kelio greičio limito"
            }
            if (res.isSuccess) {
                syncBridgeNavigationState()
            }
        }
    }

    fun adminDeleteRoadSpeedLimit(overrideId: String) {
        viewModelScope.launch {
            val res = repository.deleteKtvisSpeedOverride(overrideId)
            _snackbarMessage.value = if (res.isSuccess) {
                "Kelio greičio limitas pašalintas"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko pašalinti kelio greičio limito"
            }
        }
    }

    fun adminUpdateRoadAlert(alertId: String, type: AlertType, note: String, active: Boolean) {
        viewModelScope.launch {
            val res = repository.adminUpdateRoadAlert(alertId, type, note, active)
            _snackbarMessage.value = if (res.isSuccess) {
                "Pranešimas atnaujintas"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko atnaujinti pranešimo"
            }
        }
    }

    fun adminDeleteRoadAlert(alertId: String) {
        viewModelScope.launch {
            val res = repository.adminDeleteRoadAlert(alertId)
            _snackbarMessage.value = if (res.isSuccess) {
                "Pranešimas ištrintas"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko ištrinti pranešimo"
            }
        }
    }

    fun updateCustomSpeedSector(
        sectorId: String,
        name: String,
        speedLimitKmh: Int,
        active: Boolean = true
    ) {
        viewModelScope.launch {
            val clamped = speedLimitKmh.coerceIn(20, 150)
            val res = repository.updateSpeedSector(
                sectorId = sectorId,
                name = name,
                speedLimitKmh = clamped,
                active = active
            )
            _snackbarMessage.value = if (res.isSuccess) {
                "Sektorinis matuoklis atnaujintas ($clamped km/h)"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko atnaujinti sektoriaus"
            }
        }
    }

    fun deleteCustomSpeedSector(sectorId: String) {
        viewModelScope.launch {
            if (SectorSpeedEngine.activeSector.value?.sector?.id == sectorId) {
                SectorSpeedEngine.cancelActiveSector()
            }
            val res = repository.deleteSpeedSector(sectorId)
            _snackbarMessage.value = if (res.isSuccess) {
                "Sektorinis matuoklis pašalintas"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko pašalinti sektoriaus"
            }
        }
    }

    private fun hashPinWithSalt(salt: String, pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    override fun onCleared() {
        super.onCleared()
        simulationJob?.cancel()
        rerouteJob?.cancel()
        freeDriveSnapJob?.cancel()
        addressSearchJob?.cancel()
    }

    companion object {
        private const val TAG = "TrasaVM"
    }
}

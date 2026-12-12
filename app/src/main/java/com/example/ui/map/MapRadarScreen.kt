package com.example.ui.map

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AlertType
import com.example.data.AutomotivePoi
import com.example.data.AutomotivePoiType
import com.example.data.CarMeet
import com.example.data.DriveMode
import com.example.data.DriverLocation
import com.example.data.EismoinfoCategory
import com.example.data.EismoinfoItem
import com.example.data.NavigationRoute
import com.example.data.RoadAlert
import com.example.data.SectorAlertLevel
import com.example.data.SpeedSector
import com.example.telemetry.RoadSnapper
import com.example.telemetry.SectorSpeedEngine
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AmberFlash
import com.example.ui.theme.AsphaltBlack
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.OnAcidLime
import com.example.ui.theme.RadarCrimson
import com.example.ui.theme.SectorSafeGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.TrasaViewModel
import kotlin.math.roundToInt

private val SectorRecordingLimitChoices = listOf(50, 70, 90, 110, 130)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapRadarScreen(
    viewModel: TrasaViewModel,
    hasLocationPermission: Boolean,
    onRequestLocationPermission: () -> Unit,
    onOpenFriendChat: (String, String) -> Unit,
    onOpenDriverProfile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val locations by viewModel.locations.collectAsStateWithLifecycle()
    val alerts by viewModel.allMapAlerts.collectAsStateWithLifecycle()
    val sectors by viewModel.allMapSectors.collectAsStateWithLifecycle()
    val meets by viewModel.meets.collectAsStateWithLifecycle()
    val activeSector by viewModel.activeSector.collectAsStateWithLifecycle()
    val completedSector by viewModel.completedSector.collectAsStateWithLifecycle()
    val recordingRoutePoints by viewModel.sectorRecordingPoints.collectAsStateWithLifecycle()
    val ktvisEnabled by viewModel.ktvisEnabled.collectAsStateWithLifecycle()
    val ktvisLoading by viewModel.ktvisLoading.collectAsStateWithLifecycle()

    val driveMode by viewModel.driveMode.collectAsStateWithLifecycle()
    val destinationPin by viewModel.destinationPin.collectAsStateWithLifecycle()
    val routeStopPin by viewModel.routeStopPin.collectAsStateWithLifecycle()
    val activeRoute by viewModel.activeRoute.collectAsStateWithLifecycle()
    val alternativeRoutes by viewModel.alternativeRoutes.collectAsStateWithLifecycle()
    val currentStepIndex by viewModel.currentStepIndex.collectAsStateWithLifecycle()
    val remainingRouteMeters by viewModel.remainingRouteMeters.collectAsStateWithLifecycle()
    val remainingRouteSeconds by viewModel.remainingRouteSeconds.collectAsStateWithLifecycle()
    val distanceToNextStepMeters by viewModel.distanceToNextStepMeters.collectAsStateWithLifecycle()
    val routeLoading by viewModel.routeLoading.collectAsStateWithLifecycle()
    val isRerouting by viewModel.isRerouting.collectAsStateWithLifecycle()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()

    val addressQuery by viewModel.addressQuery.collectAsStateWithLifecycle()
    val addressSuggestions by viewModel.addressSuggestions.collectAsStateWithLifecycle()
    val addressSearching by viewModel.addressSearching.collectAsStateWithLifecycle()

    val upcomingRoadAlert by viewModel.upcomingRoadAlert.collectAsStateWithLifecycle()

    val autoRoadSpeed by viewModel.autoRoadSpeed.collectAsStateWithLifecycle()
    val visiblePois by viewModel.visibleAutomotivePois.collectAsStateWithLifecycle()
    val enabledPoiTypes by viewModel.enabledPoiTypes.collectAsStateWithLifecycle()
    val poisLoading by viewModel.poisLoading.collectAsStateWithLifecycle()

    val allEismoinfoItems by viewModel.allEismoinfoItems.collectAsStateWithLifecycle()
    val visibleEismoinfoItems by viewModel.visibleEismoinfoItems.collectAsStateWithLifecycle()
    val enabledEismoinfoCategories by viewModel.enabledEismoinfoCategories.collectAsStateWithLifecycle()
    val eismoinfoLoading by viewModel.eismoinfoLoading.collectAsStateWithLifecycle()

    val wazeAlerts by viewModel.wazeAlerts.collectAsStateWithLifecycle()
    val enabledWazeCategories by viewModel.enabledWazeCategories.collectAsStateWithLifecycle()
    val wazeLoading by viewModel.wazeLoading.collectAsStateWithLifecycle()

    val wazeCounts = remember(wazeAlerts) {
        wazeAlerts.mapNotNull { it.wazeCategory }.groupingBy { it }.eachCount()
    }

    val eismoinfoCounts = remember(allEismoinfoItems) {
        allEismoinfoItems.groupingBy { it.category }.eachCount()
    }

    val isDriveMode = driveMode != DriveMode.IDLE

    // Keep screen awake while in Drive Mode ("Važiuoti") and release automatically on exit
    val context = LocalContext.current
    DisposableEffect(isDriveMode, context) {
        val window = (context as? Activity)?.window
        if (isDriveMode) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    BackHandler(enabled = isDriveMode || destinationPin != null || addressQuery.isNotEmpty()) {
        when {
            isDriveMode -> viewModel.exitDriveMode()
            addressQuery.isNotEmpty() -> viewModel.clearAddressSearch()
            else -> viewModel.clearDestination()
        }
    }

    var cameraLat by remember { mutableDoubleStateOf(telemetry.latitude) }
    var cameraLng by remember { mutableDoubleStateOf(telemetry.longitude) }
    var cameraZoom by remember { mutableFloatStateOf(13.8f) }
    var centeredOnInitialFix by remember { mutableStateOf(false) }
    var followMyLocation by remember { mutableStateOf(false) }
    var manualZoomOverrideUntilMs by remember { mutableLongStateOf(0L) }

    fun targetZoomForSpeed(speedKmh: Int): Float = when {
        speedKmh < 12 -> 16.55f
        speedKmh < 40 -> 16.55f - ((speedKmh - 12) / 28f) * 0.45f
        speedKmh < 75 -> 16.10f - ((speedKmh - 40) / 35f) * 0.65f
        speedKmh < 110 -> 15.45f - ((speedKmh - 75) / 35f) * 0.65f
        else -> (14.80f - ((speedKmh - 110).coerceAtMost(70) / 70f) * 0.60f).coerceAtLeast(14.15f)
    }

    fun targetZoomForDriving(
        speedKmh: Int,
        route: NavigationRoute?,
        stepIdx: Int,
        distToTurnMeters: Double
    ): Float {
        val baseSpeedZoom = targetZoomForSpeed(speedKmh)
        if (route == null || route.steps.isEmpty()) return baseSpeedZoom
        val step = route.steps.getOrNull(stepIdx)
        val isTurnOrJunction = step == null || step.maneuverType != "depart"
        if (!isTurnOrJunction || distToTurnMeters.isNaN() || distToTurnMeters > 380.0 || distToTurnMeters <= 0.0) {
            return baseSpeedZoom
        }
        // Progressive Waze-style zoom-in as an intersection, turn, roundabout, or exit approaches
        val turnZoom = when {
            distToTurnMeters <= 75.0 -> 17.35f
            distToTurnMeters <= 200.0 -> {
                val t = ((200.0 - distToTurnMeters) / 125.0).toFloat().coerceIn(0f, 1f)
                16.55f + t * 0.80f
            }
            else -> {
                val t = ((380.0 - distToTurnMeters) / 180.0).toFloat().coerceIn(0f, 1f)
                baseSpeedZoom + t * (16.55f - baseSpeedZoom).coerceAtLeast(0.35f)
            }
        }
        return maxOf(baseSpeedZoom, turnZoom)
    }

    LaunchedEffect(telemetry.hasGpsFix) {
        if (telemetry.hasGpsFix && !centeredOnInitialFix) {
            centeredOnInitialFix = true
            cameraLat = telemetry.latitude
            cameraLng = telemetry.longitude
            cameraZoom = 14.5f
        }
    }

    LaunchedEffect(driveMode) {
        if (driveMode != DriveMode.IDLE) {
            followMyLocation = true
            manualZoomOverrideUntilMs = 0L
            cameraLat = telemetry.latitude
            cameraLng = telemetry.longitude
            cameraZoom = targetZoomForDriving(
                speedKmh = telemetry.speedKmh,
                route = activeRoute,
                stepIdx = currentStepIndex,
                distToTurnMeters = distanceToNextStepMeters
            )
        } else {
            followMyLocation = false
        }
    }

    // Smooth Waze-style speed + turn-proximity adaptive zoom while driving and following user location
    LaunchedEffect(
        isDriveMode,
        followMyLocation,
        telemetry.speedKmh,
        activeRoute,
        currentStepIndex,
        distanceToNextStepMeters
    ) {
        if (isDriveMode && followMyLocation && System.currentTimeMillis() > manualZoomOverrideUntilMs) {
            val desiredZoom = targetZoomForDriving(
                speedKmh = telemetry.speedKmh,
                route = activeRoute,
                stepIdx = currentStepIndex,
                distToTurnMeters = distanceToNextStepMeters
            )
            if (kotlin.math.abs(cameraZoom - desiredZoom) >= 0.06f) {
                cameraZoom = desiredZoom
            }
        }
    }

    LaunchedEffect(telemetry.focusNonce) {
        val fLat = telemetry.focusLat
        val fLng = telemetry.focusLng
        if (fLat != null && fLng != null && telemetry.focusNonce > 0L) {
            cameraLat = fLat
            cameraLng = fLng
            if (driveMode == DriveMode.IDLE) {
                cameraZoom = 15.2f
            }
        }
    }

    var showMeets by remember { mutableStateOf(true) }
    var showFiltersSheet by remember { mutableStateOf(false) }
    var showReportSheet by remember { mutableStateOf(false) }
    var showWazeSearchSheet by remember { mutableStateOf(false) }
    var wazeSearchAddAsStop by remember { mutableStateOf(true) }
    var showWazeAltRoutesSheet by remember { mutableStateOf(false) }

    var sectorLimitInput by remember { mutableIntStateOf(90) }
    val isRecordingSector = recordingRoutePoints.isNotEmpty()

    LaunchedEffect(telemetry.latitude, telemetry.longitude, isRecordingSector) {
        if (isRecordingSector) {
            cameraLat = telemetry.latitude
            cameraLng = telemetry.longitude
        }
    }

    var selectedAlert by remember { mutableStateOf<RoadAlert?>(null) }
    var selectedSector by remember { mutableStateOf<SpeedSector?>(null) }
    var editingCustomSector by remember { mutableStateOf<SpeedSector?>(null) }
    var deletingCustomSector by remember { mutableStateOf<SpeedSector?>(null) }
    var selectedDriver by remember { mutableStateOf<DriverLocation?>(null) }
    var selectedMeet by remember { mutableStateOf<CarMeet?>(null) }
    var selectedPoi by remember { mutableStateOf<AutomotivePoi?>(null) }
    var selectedEismoinfoItem by remember { mutableStateOf<EismoinfoItem?>(null) }
    var meetPendingDelete by remember { mutableStateOf<CarMeet?>(null) }

    val onRoadSectorLimit = remember(telemetry.latitude, telemetry.longitude, sectors) {
        sectors.firstOrNull { sector ->
            val pts = sector.decodedRoutePoints()
            RoadSnapper.distanceToPolylineMeters(telemetry.latitude, telemetry.longitude, pts) <= 45.0
        }?.speedLimitKmh
    }

    // High-accuracy speed limit fusion:
    // Active Sector -> Admin override / Eismoinfo temp restriction / Heading-aligned OSM+OSRM -> Exact on-road sector -> 50 km/h default
    val currentSpeedLimitKmh = activeSector?.sector?.speedLimitKmh
        ?: autoRoadSpeed?.limitKmh
        ?: onRoadSectorLimit
        ?: 50

    val roadNameLabel = activeSector?.sector?.name
        ?: autoRoadSpeed?.roadName?.takeIf { it.isNotBlank() }

    val speedLimitSourceLabel = when {
        activeSector != null -> "Sektorius"
        autoRoadSpeed != null -> autoRoadSpeed?.sourceLabel.orEmpty()
        onRoadSectorLimit != null -> "KTVIS"
        else -> ""
    }

    val isInSpot = telemetry.manualSpotName.isNotBlank()

    val shouldFlashRedBlue =
        activeSector?.alertLevel == SectorAlertLevel.DANGER_RED_BLUE_FLASH ||
            completedSector?.alertLevel == SectorAlertLevel.DANGER_RED_BLUE_FLASH

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        // 1. 60 FPS Single-Canvas Dark-Styled OpenStreetMap with 3D Tilted Waze Drive Mode
        OpenStreetMapView(
            centerLat = cameraLat,
            centerLng = cameraLng,
            zoom = cameraZoom,
            myLat = telemetry.latitude,
            myLng = telemetry.longitude,
            myHeadingDeg = telemetry.heading,
            mySpeedMps = telemetry.speedMps,
            myFixTimestampMs = telemetry.lastFixTimestampMs,
            driveMode = driveMode,
            followMyLocation = followMyLocation,
            currentUserId = viewModel.currentUserId,
            locations = locations,
            alerts = alerts,
            sectors = sectors,
            meets = meets,
            automotivePois = visiblePois,
            eismoinfoItems = visibleEismoinfoItems,
            showMeets = showMeets,
            recordingRoutePoints = recordingRoutePoints,
            activeRoute = activeRoute,
            alternativeRoutes = alternativeRoutes,
            destinationPin = destinationPin,
            stopPin = routeStopPin,
            onCameraChange = { lat, lng, zoom ->
                if (followMyLocation) followMyLocation = false
                cameraLat = lat
                cameraLng = lng
                cameraZoom = zoom
            },
            onViewportBoundsChange = { s, w, n, e, z ->
                viewModel.loadPoisForViewport(s, w, n, e, z)
            },
            onMapLongPress = { lat, lng ->
                if (!isRecordingSector) {
                    viewModel.selectMapDestination(lat, lng)
                }
            },
            onAlertClick = { selectedAlert = it },
            onSectorClick = { selectedSector = it },
            onDriverClick = { selectedDriver = it },
            onMeetClick = { selectedMeet = it },
            onPoiClick = { selectedPoi = it },
            onEismoinfoClick = { selectedEismoinfoItem = it },
            onSelectAlternativeRoute = { alt ->
                viewModel.selectAlternativeRoute(alt)
            }
        )

        // 2. Red / Blue Police Flash Overlay when exceeding sector average > +10 km/h
        RedBlueEmergencyFlashOverlay(active = shouldFlashRedBlue)

        // 3. Top Floating HUD: Waze Turn-by-Turn Navigation Banner OR Browse Mode Filter Controls
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            if (isDriveMode) {
                val route = activeRoute
                if (route != null) {
                    TurnByTurnNavigationBanner(
                        route = route,
                        currentStep = route.steps.getOrNull(currentStepIndex),
                        distanceToNextStepMeters = distanceToNextStepMeters,
                        remainingMeters = remainingRouteMeters,
                        remainingSeconds = remainingRouteSeconds,
                        isRerouting = isRerouting
                    )
                } else {
                    // Compact Free-Drive Mode Top Bar
                    Surface(
                        color = CarbonSurface.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.5.dp, AcidLime.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                            .testTag("free_drive_header_bar")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Filled.Navigation,
                                    contentDescription = null,
                                    tint = AcidLime,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "VAŽIAVIMO REŽIMAS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AcidLime,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = roadNameLabel ?: "Paspausk 🔍 apačioje arba ilgiau palaikyk žemėlapį maršrutui",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (!followMyLocation) {
                                TextButton(
                                    onClick = {
                                        followMyLocation = true
                                        cameraLat = telemetry.latitude
                                        cameraLng = telemetry.longitude
                                        cameraZoom = 16.3f
                                    },
                                    modifier = Modifier.testTag("recenter_drive_button")
                                ) {
                                    Text("Centruoti", color = NitroCyan, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else {
                // Idle / Browse Mode: Top Navigation Address Search Bar
                TopAddressSearchBar(
                    query = addressQuery,
                    suggestions = addressSuggestions,
                    isSearching = addressSearching,
                    myLat = telemetry.latitude,
                    myLng = telemetry.longitude,
                    onQueryChange = { viewModel.onAddressQueryChange(it) },
                    onClear = { viewModel.clearAddressSearch() },
                    onSelectSuggestion = { result ->
                        viewModel.selectAddressSuggestion(result)
                    }
                )

                Spacer(Modifier.height(8.dp))

                // Compact Single-Button "Filtrai" + GPS / Spot + Gyvai Row
                val activeFiltersCount = (if (ktvisEnabled) 1 else 0) +
                    enabledWazeCategories.size +
                    enabledEismoinfoCategories.size +
                    enabledPoiTypes.size +
                    (if (showMeets) 1 else 0)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TopTogglePill(
                            label = if (poisLoading || ktvisLoading || eismoinfoLoading || wazeLoading) "Filtrai..." else "Filtrai ($activeFiltersCount)",
                            icon = Icons.Filled.Tune,
                            active = activeFiltersCount > 0,
                            activeColor = AcidLime,
                            onClick = { showFiltersSheet = true },
                            testTag = "open_map_filters_button"
                        )

                        if (!hasLocationPermission) {
                            FilterChip(
                                selected = true,
                                onClick = onRequestLocationPermission,
                                label = { Text("GPS") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.GpsFixed,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AcidLime,
                                    selectedLabelColor = OnAcidLime,
                                    selectedLeadingIconColor = OnAcidLime
                                ),
                                modifier = Modifier.testTag("enable_gps_chip")
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isInSpot) {
                            TopTogglePill(
                                label = "Spote • ${telemetry.manualSpotName.take(9)}",
                                icon = Icons.Filled.Flag,
                                active = true,
                                activeColor = NitroCyan,
                                onClick = { viewModel.setManualSpotStatus("") },
                                testTag = "active_spot_status_pill"
                            )
                        }

                        TopTogglePill(
                            label = if (telemetry.sharingActive) "Gyvai" else "Nematomas",
                            icon = if (telemetry.sharingActive) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            active = telemetry.sharingActive,
                            activeColor = if (telemetry.sharingActive) SectorSafeGreen else RadarCrimson,
                            inactiveColor = RadarCrimson,
                            onClick = { viewModel.toggleLocationSharing() },
                            testTag = "toggle_ghost_mode_button"
                        )
                    }
                }
            }

            // Active Speed Sector HUD
            activeSector?.let { progress ->
                Spacer(Modifier.height(8.dp))
                ActiveSectorHudCard(
                    progress = progress,
                    simTargetSpeedKmh = telemetry.simTargetSpeedKmh,
                    onSimSpeedChange = { viewModel.updateSimulationSpeed(it) },
                    onCancel = { viewModel.stopActiveSector() }
                )
            }

            // Waze-Style Upcoming Road Alert HUD (auto-shows ahead, auto-dismisses after passing!)
            upcomingRoadAlert?.let { upcoming ->
                Spacer(Modifier.height(8.dp))
                UpcomingRoadAlertHudCard(
                    upcoming = upcoming,
                    onConfirm = { alert ->
                        viewModel.voteOnAlert(alert, confirm = true)
                        viewModel.dismissUpcomingRoadAlert()
                    },
                    onDismissVote = { alert ->
                        viewModel.voteOnAlert(alert, confirm = false)
                        viewModel.dismissUpcomingRoadAlert()
                    },
                    onClose = { viewModel.dismissUpcomingRoadAlert() }
                )
            }

            // Completed Speed Sector Result Summary
            completedSector?.let { result ->
                Spacer(Modifier.height(8.dp))
                CompletedSectorResultCard(
                    result = result,
                    onDismiss = { viewModel.dismissCompletedSector() }
                )
            }
        }

        // 4. Right Side Map Controls (Zoom + / - / Recenter)
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp)
        ) {
            MapIconControl(
                icon = Icons.Filled.Add,
                contentDescription = "Priartinti žemėlapį",
                onClick = {
                    manualZoomOverrideUntilMs = System.currentTimeMillis() + 8000L
                    cameraZoom = (cameraZoom + 1f).coerceAtMost(18.5f)
                },
                testTag = "map_zoom_in"
            )
            MapIconControl(
                icon = Icons.Filled.Remove,
                contentDescription = "Atitolinti žemėlapį",
                onClick = {
                    manualZoomOverrideUntilMs = System.currentTimeMillis() + 8000L
                    cameraZoom = (cameraZoom - 1f).coerceAtLeast(5f)
                },
                testTag = "map_zoom_out"
            )
            MapIconControl(
                icon = Icons.Filled.MyLocation,
                contentDescription = "Centruoti į mano vietą",
                tint = if (followMyLocation) NitroCyan else AcidLime,
                onClick = {
                    if (!hasLocationPermission) {
                        onRequestLocationPermission()
                    } else {
                        manualZoomOverrideUntilMs = 0L
                        cameraLat = telemetry.latitude
                        cameraLng = telemetry.longitude
                        cameraZoom = if (isDriveMode) targetZoomForSpeed(telemetry.speedKmh) else 15.4f
                        if (isDriveMode) followMyLocation = true
                    }
                },
                testTag = "map_recenter"
            )
        }

        val bottomPaddingMod = if (isDriveMode) {
            Modifier.navigationBarsPadding()
        } else {
            Modifier
        }

        // 5. Bottom Area: Recording Panel OR Long-Press Destination Card OR Speedometer + Waze ETA Bar + Važiuoti/Pranešti
        if (isRecordingSector) {
            val livePath = remember(recordingRoutePoints, telemetry.latitude, telemetry.longitude) {
                recordingRoutePoints + (telemetry.latitude to telemetry.longitude)
            }
            val recordedDistMeters = remember(livePath) {
                SectorSpeedEngine.polylineDistanceMeters(livePath).roundToInt()
            }
            Surface(
                color = CarbonSurface.copy(alpha = 0.96f),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .then(bottomPaddingMod)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 16.dp)
                    .border(1.5.dp, AcidLime, RoundedCornerShape(22.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Speed, contentDescription = null, tint = AmberFlash, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Įrašomas sektorius (GPS)",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "${telemetry.speedKmh} km/h • $recordedDistMeters m",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            color = AcidLime,
                            fontSize = 13.sp
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Pradžia pažymėta dabartinėje GPS vietoje. Posūkiai žymimi automatiškai (${recordingRoutePoints.size} tašk.). Pravažiavus pabaigą paspausk „Baigti“.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SectorRecordingLimitChoices.forEach { limit ->
                            FilterChip(
                                selected = sectorLimitInput == limit,
                                onClick = { sectorLimitInput = limit },
                                label = { Text("$limit") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AmberFlash,
                                    selectedLabelColor = AsphaltBlack
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.cancelSectorRecording() },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("cancel_sector_recording_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Atšaukti")
                        }
                        Button(
                            onClick = { viewModel.finishSectorRecording(sectorLimitInput) },
                            colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                            modifier = Modifier
                                .weight(1.3f)
                                .height(48.dp)
                                .testTag("finish_sector_recording_button")
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Baigti", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else if (destinationPin != null) {
            val pin = destinationPin!!
            val straightDist = SectorSpeedEngine.haversineMeters(
                telemetry.latitude,
                telemetry.longitude,
                pin.lat,
                pin.lng
            )
            LongPressDestinationCard(
                pin = pin,
                distanceMeters = straightDist,
                routeLoading = routeLoading,
                onNavigateClick = { viewModel.startRouteToDestination() },
                onDismiss = { viewModel.clearDestination() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .then(bottomPaddingMod)
                    .padding(horizontal = 14.dp, vertical = 18.dp)
            )
        } else if (isDriveMode) {
            // In Drive Mode, stack Speedometer (left) + Pranešti (right) directly ABOVE WazeDriveBottomEtaBar so they never overlap!
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .then(bottomPaddingMod)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SpeedometerWithLimitBadge(
                        currentSpeedKmh = telemetry.speedKmh,
                        speedLimitKmh = currentSpeedLimitKmh,
                        roadName = roadNameLabel,
                        sourceLabel = speedLimitSourceLabel
                    )

                    ExtendedFloatingActionButton(
                        onClick = { showReportSheet = true },
                        containerColor = AcidLime,
                        contentColor = OnAcidLime,
                        icon = { Icon(Icons.Filled.Warning, contentDescription = null) },
                        text = { Text("Pranešti", fontWeight = FontWeight.Bold) },
                        modifier = Modifier.testTag("open_report_sheet_fab")
                    )
                }

                WazeDriveBottomEtaBar(
                    activeRoute = activeRoute,
                    alternativeRoutesCount = alternativeRoutes.size,
                    routeStopPin = routeStopPin,
                    remainingMeters = remainingRouteMeters,
                    remainingSeconds = remainingRouteSeconds,
                    onOpenSearchSheet = {
                        wazeSearchAddAsStop = activeRoute != null
                        showWazeSearchSheet = true
                    },
                    onOpenAlternativeRoutesSheet = {
                        if (activeRoute != null) {
                            showWazeAltRoutesSheet = true
                        } else {
                            wazeSearchAddAsStop = false
                            showWazeSearchSheet = true
                        }
                    },
                    onRemoveStop = { viewModel.removeStopFromActiveRoute() },
                    onExitDriveMode = { viewModel.exitDriveMode() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            // Idle Mode: Bottom-Left Automatic Speedometer + Bottom-Right "Važiuoti" FAB
            SpeedometerWithLimitBadge(
                currentSpeedKmh = telemetry.speedKmh,
                speedLimitKmh = currentSpeedLimitKmh,
                roadName = roadNameLabel,
                sourceLabel = speedLimitSourceLabel,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = 18.dp)
            )

            ExtendedFloatingActionButton(
                onClick = {
                    if (!hasLocationPermission) {
                        onRequestLocationPermission()
                    } else {
                        viewModel.startFreeDrive()
                    }
                },
                containerColor = AcidLime,
                contentColor = OnAcidLime,
                icon = { Icon(Icons.Filled.Navigation, contentDescription = null) },
                text = { Text("Važiuoti", fontWeight = FontWeight.ExtraBold) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 18.dp)
                    .testTag("start_drive_mode_fab")
            )
        }
    }

    // --- Waze Drive Mode Search Sheet (Add Stop / Change Address / Quick Categories) ---
    if (showWazeSearchSheet) {
        ModalBottomSheet(
            onDismissRequest = {
                showWazeSearchSheet = false
                viewModel.clearAddressSearch()
            },
            containerColor = CarbonSurface
        ) {
            WazeDriveSearchSheet(
                hasActiveRoute = activeRoute != null,
                query = addressQuery,
                suggestions = addressSuggestions,
                isSearching = addressSearching,
                myLat = telemetry.latitude,
                myLng = telemetry.longitude,
                homeLat = myProfile?.homeLat,
                homeLng = myProfile?.homeLng,
                homeAddress = myProfile?.homeAddress.orEmpty(),
                garageLat = myProfile?.garageLat,
                garageLng = myProfile?.garageLng,
                garageAddress = myProfile?.garageAddress.orEmpty(),
                nearbyPois = visiblePois,
                addAsStopMode = wazeSearchAddAsStop,
                onToggleAddAsStopMode = { wazeSearchAddAsStop = it },
                onQueryChange = { viewModel.onAddressQueryChange(it) },
                onClearQuery = { viewModel.clearAddressSearch() },
                onSelectTarget = { lat, lng, label, asStop ->
                    showWazeSearchSheet = false
                    viewModel.clearAddressSearch()
                    if (asStop && activeRoute != null) {
                        viewModel.addStopToActiveRoute(lat, lng, label)
                    } else {
                        viewModel.startRouteToPoint(lat, lng, label)
                    }
                },
                onClose = {
                    showWazeSearchSheet = false
                    viewModel.clearAddressSearch()
                }
            )
        }
    }

    // --- Waze Alternative Routes Comparison Sheet ---
    if (showWazeAltRoutesSheet && activeRoute != null) {
        val currentActiveRoute = activeRoute!!
        ModalBottomSheet(
            onDismissRequest = { showWazeAltRoutesSheet = false },
            containerColor = CarbonSurface
        ) {
            WazeAlternativeRoutesSheet(
                activeRoute = currentActiveRoute,
                alternativeRoutes = alternativeRoutes,
                onSelectRoute = { chosen ->
                    viewModel.selectAlternativeRoute(chosen)
                },
                onAddStopClick = {
                    wazeSearchAddAsStop = true
                    showWazeSearchSheet = true
                },
                onClose = { showWazeAltRoutesSheet = false }
            )
        }
    }

    // --- Unified Map Filters Sheet (KTVIS, Waze, eismoinfo.lt, Plovyklos, Degalinės, Aikštelės, Meets) ---
    if (showFiltersSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFiltersSheet = false },
            containerColor = CarbonSurface
        ) {
            MapFiltersSheetContent(
                ktvisEnabled = ktvisEnabled,
                ktvisLoading = ktvisLoading,
                enabledWazeCategories = enabledWazeCategories,
                wazeCounts = wazeCounts,
                wazeLoading = wazeLoading,
                enabledEismoinfoCategories = enabledEismoinfoCategories,
                eismoinfoCounts = eismoinfoCounts,
                eismoinfoLoading = eismoinfoLoading,
                enabledPoiTypes = enabledPoiTypes,
                poisLoading = poisLoading,
                showMeets = showMeets,
                meetsCount = meets.size,
                onToggleKtvis = { viewModel.toggleKtvisLayer() },
                onToggleWazeCategory = { cat -> viewModel.toggleWazeCategory(cat) },
                onRefreshWaze = { viewModel.refreshWazeData(showToast = true, centerLatOverride = cameraLat, centerLngOverride = cameraLng) },
                onToggleEismoinfoCategory = { cat -> viewModel.toggleEismoinfoCategory(cat) },
                onRefreshEismoinfo = { viewModel.refreshEismoinfoData(showToast = true) },
                onTogglePoiType = { type -> viewModel.togglePoiTypes(setOf(type)) },
                onToggleMeets = { showMeets = !showMeets },
                onClose = { showFiltersSheet = false }
            )
        }
    }

    // --- 1-Tap Instant Report Bottom Sheet (accessible during Drive Mode) ---
    if (showReportSheet) {
        ModalBottomSheet(
            onDismissRequest = { showReportSheet = false },
            containerColor = CarbonSurface
        ) {
            val reportLat = if (telemetry.hasGpsFix) telemetry.latitude else cameraLat
            val reportLng = if (telemetry.hasGpsFix) telemetry.longitude else cameraLng

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("Pranešti vienu paspaudimu", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Text(
                    "Paspaudus ant pasirinkto objekto, pranešimas iškart paskelbiamas visiems vairuotojams.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(14.dp))

                val types = AlertType.entries.filter { it != AlertType.TRAFFIC_LIGHT }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    types.chunked(2).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            rowItems.forEach { type ->
                                val accent = alertAccentColor(type)
                                Surface(
                                    color = accent.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .border(1.5.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                                        .clickable {
                                            viewModel.reportRoadAlert(type, "", reportLat, reportLng)
                                            showReportSheet = false
                                        }
                                        .testTag("report_type_${type.name}")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp)
                                    ) {
                                        Icon(alertIcon(type), contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = type.labelLt,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            if (rowItems.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    // 1-tap start for Curved GPS Speed Sector
                    Surface(
                        color = AmberFlash.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.5.dp, AmberFlash, RoundedCornerShape(16.dp))
                            .clickable {
                                showReportSheet = false
                                cameraLat = telemetry.latitude
                                cameraLng = telemetry.longitude
                                viewModel.startSectorRecording()
                            }
                            .testTag("add_speed_sector_option")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Icon(Icons.Filled.Speed, contentDescription = null, tint = AmberFlash, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    "Sektorinis (vidutinio greičio) matuoklis",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = AmberFlash,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Pažymi pradžią dabartinėje GPS vietoje ir žymi trasos posūkius iki „Baigti“",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
        }
    }

    // --- Selected Automotive POI Sheet ---
    selectedPoi?.let { poi ->
        ModalBottomSheet(
            onDismissRequest = { selectedPoi = null },
            containerColor = CarbonSurface
        ) {
            val dist = SectorSpeedEngine.haversineMeters(
                telemetry.latitude,
                telemetry.longitude,
                poi.latitude,
                poi.longitude
            )
            AutomotivePoiSheetContent(
                poi = poi,
                distanceMeters = dist,
                routeLoading = routeLoading,
                onNavigateClick = {
                    val target = poi
                    selectedPoi = null
                    viewModel.startRouteToPoint(target.latitude, target.longitude, target.name)
                }
            )
        }
    }

    // --- Selected eismoinfo.lt (Via Lietuva) Detail Sheet ---
    selectedEismoinfoItem?.let { item ->
        ModalBottomSheet(
            onDismissRequest = { selectedEismoinfoItem = null },
            containerColor = CarbonSurface
        ) {
            val dist = SectorSpeedEngine.haversineMeters(
                telemetry.latitude,
                telemetry.longitude,
                item.latitude,
                item.longitude
            )
            EismoinfoDetailSheetContent(
                item = item,
                distanceMeters = dist,
                routeLoading = routeLoading,
                onNavigateClick = {
                    val target = item
                    selectedEismoinfoItem = null
                    viewModel.startRouteToPoint(target.latitude, target.longitude, target.title)
                }
            )
        }
    }

    // --- Selected Alert Details Sheet ---
    selectedAlert?.let { alert ->
        ModalBottomSheet(
            onDismissRequest = { selectedAlert = null },
            containerColor = CarbonSurface
        ) {
            val accent = alertItemAccentColor(alert)
            val titleLabel = alert.wazeCategory?.labelLt ?: alert.typeEnum().labelLt
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(alertItemIcon(alert), contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(titleLabel, style = MaterialTheme.typography.headlineMedium, color = accent)
                        Text(
                            "Pranešė: ${alert.reporterName}" + if (alert.reporterCar.isNotBlank()) " • ${alert.reporterCar}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
                if (alert.note.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(alert.note, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                }
                Spacer(Modifier.height(16.dp))
                if (alert.isOfficialKtvis) {
                    Surface(
                        color = AmberFlash.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, AmberFlash.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            text = "Oficialus Via Lietuva / KTVIS stacionarus matuoklis (duomenys iš gis.ktvis.lt).",
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberFlash,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else if (alert.isWazeLive) {
                    Surface(
                        color = accent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            text = "Gyvas Waze vartotojų pranešimas • Patvirtinimų skaičius: ${alert.confirmCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = accent,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                viewModel.voteOnAlert(alert, confirm = true)
                                selectedAlert = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SectorSafeGreen, contentColor = AsphaltBlack),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.ThumbUp, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Dar stovi (${alert.confirmCount})")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.voteOnAlert(alert, confirm = false)
                                selectedAlert = null
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.ThumbDown, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Nebėra (${alert.dismissCount})")
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // --- Selected Speed Sector Details Sheet (with KTVIS Direction Badge + Edit/Delete for Creator or Admin) ---
    selectedSector?.let { sector ->
        val canManageCustomSector = !sector.isOfficialKtvis &&
            (sector.creatorUid == viewModel.currentUserId || viewModel.isCurrentUserAdmin)
        ModalBottomSheet(
            onDismissRequest = { selectedSector = null },
            containerColor = CarbonSurface
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Speed, contentDescription = null, tint = AmberFlash, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(sector.name, style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                            Text(
                                "Greičio riba: ${sector.speedLimitKmh} km/h • Atstumas: ${sector.distanceMeters} m",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AmberFlash
                            )
                            if (!sector.isOfficialKtvis && sector.creatorName.isNotBlank()) {
                                Text(
                                    "Sukūrė: ${sector.creatorName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                    if (canManageCustomSector) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val target = sector
                                    selectedSector = null
                                    editingCustomSector = target
                                },
                                modifier = Modifier.testTag("map_edit_custom_sector_button")
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = "Redaguoti sektorių", tint = NitroCyan)
                            }
                            IconButton(
                                onClick = {
                                    val target = sector
                                    selectedSector = null
                                    deletingCustomSector = target
                                },
                                modifier = Modifier.testTag("map_delete_custom_sector_button")
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Pašalinti sektorių", tint = RadarCrimson)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = NitroCyan.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, NitroCyan.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                ) {
                    Text(
                        text = buildString {
                            append("Matavimo kryptis: ${sector.direction.badgeLt}")
                            if (sector.directionNote.isNotBlank()) {
                                append(" (${sector.directionNote})")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = NitroCyan,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Važiuojant realiai tinkama kryptimi, vidutinio greičio matavimas įsijungia automatiškai prie sektoriaus pradžios.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                if (canManageCustomSector) {
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val target = sector
                                selectedSector = null
                                editingCustomSector = target
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Redaguoti", color = NitroCyan)
                        }
                        OutlinedButton(
                            onClick = {
                                val target = sector
                                selectedSector = null
                                deletingCustomSector = target
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = RadarCrimson, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pašalinti", color = RadarCrimson)
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // Edit User-Created Speed Sector Dialog
    editingCustomSector?.let { sector ->
        var nameInput by remember(sector) { mutableStateOf(sector.name) }
        var limitInput by remember(sector) { mutableStateOf(sector.speedLimitKmh.toString()) }

        AlertDialog(
            onDismissRequest = { editingCustomSector = null },
            containerColor = CarbonSurface,
            title = { Text("Redaguoti sektorinį matuoklį", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it.take(80) },
                        label = { Text("Sektoriaus pavadinimas") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Greičio riba (km/h)", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        listOf(50, 70, 80, 90, 100, 110, 130).forEach { preset ->
                            FilterChip(
                                selected = limitInput.toIntOrNull() == preset,
                                onClick = { limitInput = preset.toString() },
                                label = { Text("$preset") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AcidLime,
                                    selectedLabelColor = OnAcidLime
                                )
                            )
                        }
                    }
                    OutlinedTextField(
                        value = limitInput,
                        onValueChange = { limitInput = it.filter(Char::isDigit).take(3) },
                        label = { Text("Leistinas greitis (20–150 km/h)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                val parsed = limitInput.toIntOrNull()
                Button(
                    enabled = nameInput.trim().length >= 2 && parsed != null && parsed in 20..150,
                    onClick = {
                        if (parsed != null) {
                            viewModel.updateCustomSpeedSector(
                                sectorId = sector.id,
                                name = nameInput.trim(),
                                speedLimitKmh = parsed,
                                active = sector.active
                            )
                            editingCustomSector = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime)
                ) {
                    Text("Išsaugoti", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingCustomSector = null }) {
                    Text("Atšaukti", color = TextSecondary)
                }
            }
        )
    }

    // Confirm Delete User-Created Speed Sector Dialog
    deletingCustomSector?.let { sector ->
        AlertDialog(
            onDismissRequest = { deletingCustomSector = null },
            containerColor = CarbonSurface,
            title = { Text("Pašalinti sektorinį matuoklį?", color = TextPrimary) },
            text = {
                Text(
                    "Ar tikrai norite pašalinti vartotojo sukurtą sektorių „${sector.name}“ (${sector.speedLimitKmh} km/h)?",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCustomSpeedSector(sector.id)
                        deletingCustomSector = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RadarCrimson, contentColor = Color.White)
                ) {
                    Text("Pašalinti", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingCustomSector = null }) {
                    Text("Atšaukti", color = TextSecondary)
                }
            }
        )
    }

    // --- Selected Friend Driver Card Sheet (shows only Name and Car Make + Model) ---
    selectedDriver?.let { driver ->
        val cleanCarMakeModel = driver.carName.substringBefore("•").trim()
        ModalBottomSheet(
            onDismissRequest = { selectedDriver = null },
            containerColor = CarbonSurface
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.DirectionsCar,
                        contentDescription = null,
                        tint = parseHexColor(driver.carColorHex, NitroCyan),
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = driver.displayName,
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        if (cleanCarMakeModel.isNotBlank()) {
                            Text(
                                text = cleanCarMakeModel,
                                style = MaterialTheme.typography.titleMedium,
                                color = AcidLime,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val uid = driver.userId
                            selectedDriver = null
                            onOpenDriverProfile(uid)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Profilis")
                    }
                    OutlinedButton(
                        onClick = {
                            val d = driver
                            selectedDriver = null
                            viewModel.startRouteToPoint(d.latitude, d.longitude, d.displayName)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Važiuoti")
                    }
                    Button(
                        onClick = {
                            val uid = driver.userId
                            val name = driver.displayName
                            selectedDriver = null
                            onOpenFriendChat(uid, name)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Žinutė", fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // --- Selected Meet Sheet (with Navigate + Delete option for host) ---
    selectedMeet?.let { meet ->
        val isCheckedIn = viewModel.currentUserId in meet.checkedInUids
        val isGoing = viewModel.currentUserId in meet.attendeeUids
        val isHost = meet.hostUid == viewModel.currentUserId
        ModalBottomSheet(
            onDismissRequest = { selectedMeet = null },
            containerColor = CarbonSurface
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(meet.title, style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                        Text("Spotas: ${meet.spotName} • ${meet.scheduledTimeLabel}", style = MaterialTheme.typography.titleSmall, color = NitroCyan)
                    }
                    if (isHost) {
                        IconButton(
                            onClick = {
                                selectedMeet = null
                                meetPendingDelete = meet
                            },
                            modifier = Modifier.testTag("map_delete_meet_button")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Ištrinti susitikimą", tint = RadarCrimson)
                        }
                    }
                }
                if (meet.description.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(meet.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Dalyvaus: ${meet.attendeeUids.size} • Dabar spote: ${meet.checkedInUids.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = AcidLime
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { viewModel.toggleMeetRsvp(meet) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isGoing) "Dalyvauju ✓" else "Dalyvausiu")
                    }
                    Button(
                        onClick = {
                            viewModel.toggleMeetCheckIn(meet)
                            selectedMeet = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isCheckedIn) RadarCrimson else NitroCyan,
                            contentColor = AsphaltBlack
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isCheckedIn) "Išvykti iš spoto" else "Aš spote!", fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val m = meet
                        selectedMeet = null
                        viewModel.startRouteToPoint(m.latitude, m.longitude, m.spotName)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Važiuoti į spotą", fontWeight = FontWeight.ExtraBold)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // Confirm Delete Meet Dialog
    meetPendingDelete?.let { meet ->
        AlertDialog(
            onDismissRequest = { meetPendingDelete = null },
            containerColor = CarbonSurface,
            title = { Text("Ištrinti susitikimą?", color = TextPrimary) },
            text = {
                Text(
                    "Ar tikrai nori ištrinti „${meet.title}“ spote „${meet.spotName}“?",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteMeet(meet)
                        meetPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RadarCrimson, contentColor = Color.White)
                ) {
                    Text("Ištrinti", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { meetPendingDelete = null }) {
                    Text("Atšaukti", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun TopTogglePill(
    label: String,
    icon: ImageVector,
    active: Boolean,
    activeColor: Color,
    inactiveColor: Color = TextSecondary,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        color = if (active) activeColor.copy(alpha = 0.18f) else CarbonSurface.copy(alpha = 0.92f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .border(
                1.dp,
                if (active) activeColor else ChromeOutline,
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) activeColor else inactiveColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) activeColor else inactiveColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CompactPoiChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        color = if (selected) accent.copy(alpha = 0.20f) else CarbonSurface.copy(alpha = 0.88f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .border(1.dp, if (selected) accent else ChromeOutline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) accent else TextSecondary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) accent else TextSecondary,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun SpeedometerWithLimitBadge(
    currentSpeedKmh: Int,
    speedLimitKmh: Int,
    roadName: String?,
    sourceLabel: String = "",
    modifier: Modifier = Modifier
) {
    val excessKmh = currentSpeedKmh - speedLimitKmh
    val isExceeding = excessKmh > 0
    val borderColor = when {
        excessKmh > 10 -> RadarCrimson
        excessKmh > 0 -> AmberFlash
        else -> AcidLime.copy(alpha = 0.65f)
    }
    val speedColor = when {
        excessKmh > 10 -> RadarCrimson
        excessKmh > 0 -> AmberFlash
        else -> AcidLime
    }

    Box(modifier = modifier) {
        Surface(
            color = CarbonSurface.copy(alpha = 0.94f),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .border(1.5.dp, borderColor, RoundedCornerShape(20.dp))
                .testTag("bottom_left_speedometer")
        ) {
            Column(
                horizontalAlignment = Alignment.Start,
                modifier = Modifier.padding(start = 14.dp, end = 22.dp, top = 10.dp, bottom = 9.dp)
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "$currentSpeedKmh",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 28.sp,
                        color = speedColor
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "km/h",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
                val caption = when {
                    !roadName.isNullOrBlank() -> roadName.take(18)
                    sourceLabel.isNotBlank() -> sourceLabel
                    else -> null
                }
                if (caption != null) {
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = if (sourceLabel == "eismoinfo.lt") AmberFlash else NitroCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Max speed limit indicator restored to the top-right corner of the speedometer card
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 12.dp, y = (-14).dp)
                .size(if (isExceeding) 44.dp else 38.dp)
                .clip(CircleShape)
                .background(if (isExceeding) RadarCrimson.copy(alpha = 0.25f) else Color.Transparent)
                .padding(if (isExceeding) 2.5.dp else 0.dp)
                .testTag("speed_limit_popout_badge")
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(3.5.dp, RadarCrimson, CircleShape)
            ) {
                Text(
                    text = "$speedLimitKmh",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = if (speedLimitKmh >= 100) 11.5.sp else 13.5.sp,
                    color = AsphaltBlack,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MapIconControl(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
    tint: Color = TextPrimary
) {
    Surface(
        color = CarbonSurface.copy(alpha = 0.92f),
        shape = CircleShape,
        modifier = Modifier
            .size(48.dp)
            .border(1.dp, Color(0xFF2B354A), CircleShape)
    ) {
        IconButton(onClick = onClick, modifier = Modifier.testTag(testTag)) {
            Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(22.dp))
        }
    }
}

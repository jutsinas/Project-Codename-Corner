package com.example.ui.map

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AlertType
import com.example.data.CarMeet
import com.example.data.DriverLocation
import com.example.data.RoadAlert
import com.example.data.SectorAlertLevel
import com.example.data.SpeedSector
import com.example.telemetry.SectorSpeedEngine
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AmberFlash
import com.example.ui.theme.AsphaltBlack
import com.example.ui.theme.CarbonElevated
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

private val DefaultRoadSpeedLimits = listOf(50, 70, 90, 110, 130)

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

    var cameraLat by remember { mutableDoubleStateOf(telemetry.latitude) }
    var cameraLng by remember { mutableDoubleStateOf(telemetry.longitude) }
    var cameraZoom by remember { mutableFloatStateOf(13.8f) }
    var centeredOnInitialFix by remember { mutableStateOf(false) }

    LaunchedEffect(telemetry.hasGpsFix) {
        if (telemetry.hasGpsFix && !centeredOnInitialFix) {
            centeredOnInitialFix = true
            cameraLat = telemetry.latitude
            cameraLng = telemetry.longitude
            cameraZoom = 14.5f
        }
    }

    LaunchedEffect(telemetry.focusNonce) {
        val fLat = telemetry.focusLat
        val fLng = telemetry.focusLng
        if (fLat != null && fLng != null && telemetry.focusNonce > 0L) {
            cameraLat = fLat
            cameraLng = fLng
            cameraZoom = 15.2f
        }
    }

    var showMeets by remember { mutableStateOf(true) }
    var manualRoadLimitIndex by remember { mutableIntStateOf(0) }

    var showReportSheet by remember { mutableStateOf(false) }

    // Live GPS Sector Recording: point #1 set at current GPS -> tracks road curves automatically -> Baigti finishes at current GPS!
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
    var selectedDriver by remember { mutableStateOf<DriverLocation?>(null) }
    var selectedMeet by remember { mutableStateOf<CarMeet?>(null) }
    var meetPendingDelete by remember { mutableStateOf<CarMeet?>(null) }

    val nearbySectorLimit = remember(telemetry.latitude, telemetry.longitude, sectors) {
        sectors.firstOrNull { sector ->
            val midLat = (sector.startLat + sector.endLat) / 2.0
            val midLng = (sector.startLng + sector.endLng) / 2.0
            SectorSpeedEngine.haversineMeters(telemetry.latitude, telemetry.longitude, sector.startLat, sector.startLng) <= 350.0 ||
                SectorSpeedEngine.haversineMeters(telemetry.latitude, telemetry.longitude, midLat, midLng) <= 350.0
        }?.speedLimitKmh
    }

    val currentSpeedLimitKmh = activeSector?.sector?.speedLimitKmh
        ?: nearbySectorLimit
        ?: DefaultRoadSpeedLimits[manualRoadLimitIndex]

    val isInSpot = telemetry.manualSpotName.isNotBlank()

    val shouldFlashRedBlue =
        activeSector?.alertLevel == SectorAlertLevel.DANGER_RED_BLUE_FLASH ||
            completedSector?.alertLevel == SectorAlertLevel.DANGER_RED_BLUE_FLASH

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        // 1. Keyless Dark-Styled OpenStreetMap
        OpenStreetMapView(
            centerLat = cameraLat,
            centerLng = cameraLng,
            zoom = cameraZoom,
            myLat = telemetry.latitude,
            myLng = telemetry.longitude,
            currentUserId = viewModel.currentUserId,
            locations = locations,
            alerts = alerts,
            sectors = sectors,
            meets = meets,
            showMeets = showMeets,
            recordingRoutePoints = recordingRoutePoints,
            onCameraChange = { lat, lng, zoom ->
                cameraLat = lat
                cameraLng = lng
                cameraZoom = zoom
            },
            onAlertClick = { selectedAlert = it },
            onSectorClick = { selectedSector = it },
            onDriverClick = { selectedDriver = it },
            onMeetClick = { selectedMeet = it }
        )

        // 2. Red / Blue Police Flash Overlay when exceeding sector average > +10 km/h
        RedBlueEmergencyFlashOverlay(active = shouldFlashRedBlue)

        // 3. Top Floating Motorsport HUD (Meets toggle next to Gyvai, hidden when checked into a Meet/Spot)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!hasLocationPermission) {
                        FilterChip(
                            selected = true,
                            onClick = onRequestLocationPermission,
                            label = { Text("Įjungti GPS") },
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
                    } else {
                        Surface(
                            color = if (ktvisEnabled) AmberFlash.copy(alpha = 0.18f) else CarbonSurface.copy(alpha = 0.90f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .border(
                                    1.dp,
                                    if (ktvisEnabled) AmberFlash else ChromeOutline,
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable { viewModel.toggleKtvisLayer() }
                                .testTag("toggle_ktvis_layer_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Speed,
                                    contentDescription = "KTVIS oficialūs matuokliai",
                                    tint = if (ktvisEnabled) AmberFlash else TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (ktvisLoading) "KTVIS..." else "KTVIS",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (ktvisEnabled) AmberFlash else TextSecondary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isInSpot) {
                        Surface(
                            color = NitroCyan.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .border(1.dp, NitroCyan, RoundedCornerShape(16.dp))
                                .clickable { viewModel.setManualSpotStatus("") }
                                .testTag("active_spot_status_pill")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Flag,
                                    contentDescription = null,
                                    tint = NitroCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "Spote • ${telemetry.manualSpotName.take(12)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NitroCyan,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else {
                        Surface(
                            color = if (showMeets) NitroCyan.copy(alpha = 0.2f) else CarbonSurface.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .border(
                                    1.dp,
                                    if (showMeets) NitroCyan else ChromeOutline,
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable { showMeets = !showMeets }
                                .testTag("toggle_meets_map_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Flag,
                                    contentDescription = "Rodyti arba slėpti Meets žemėlapyje",
                                    tint = if (showMeets) NitroCyan else TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "Meets (${meets.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (showMeets) NitroCyan else TextSecondary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Surface(
                        color = if (telemetry.sharingActive) CarbonSurface.copy(alpha = 0.92f) else RadarCrimson.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .border(
                                1.dp,
                                if (telemetry.sharingActive) SectorSafeGreen else RadarCrimson,
                                RoundedCornerShape(16.dp)
                            )
                            .clickable { viewModel.toggleLocationSharing() }
                            .testTag("toggle_ghost_mode_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Icon(
                                imageVector = if (telemetry.sharingActive) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                contentDescription = "Privatumo režimas",
                                tint = if (telemetry.sharingActive) SectorSafeGreen else RadarCrimson,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (telemetry.sharingActive) "Gyvai" else "Nematomas",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (telemetry.sharingActive) SectorSafeGreen else RadarCrimson
                            )
                        }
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
                onClick = { cameraZoom = (cameraZoom + 1f).coerceAtMost(18.5f) },
                testTag = "map_zoom_in"
            )
            MapIconControl(
                icon = Icons.Filled.Remove,
                contentDescription = "Atitolinti žemėlapį",
                onClick = { cameraZoom = (cameraZoom - 1f).coerceAtLeast(5f) },
                testTag = "map_zoom_out"
            )
            MapIconControl(
                icon = Icons.Filled.MyLocation,
                contentDescription = "Centruoti į mano vietą",
                tint = AcidLime,
                onClick = {
                    if (!hasLocationPermission) {
                        onRequestLocationPermission()
                    } else {
                        cameraLat = telemetry.latitude
                        cameraLng = telemetry.longitude
                        cameraZoom = 15.2f
                    }
                },
                testTag = "map_recenter"
            )
        }

        // 5. Bottom-Left Speedometer with Max Allowed Speed Limit + Top-Right Speeding Pop-Out Badge
        if (!isRecordingSector) {
            SpeedometerWithLimitBadge(
                currentSpeedKmh = telemetry.speedKmh,
                speedLimitKmh = currentSpeedLimitKmh,
                canCycleLimit = activeSector == null && nearbySectorLimit == null,
                onCycleLimit = {
                    manualRoadLimitIndex = (manualRoadLimitIndex + 1) % DefaultRoadSpeedLimits.size
                },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = 18.dp)
            )
        }

        // 6. On-Map GPS Curved Sector Finish / Cancel Controls OR Quick Report FAB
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
                        DefaultRoadSpeedLimits.forEach { limit ->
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
        } else {
            ExtendedFloatingActionButton(
                onClick = { showReportSheet = true },
                containerColor = AcidLime,
                contentColor = OnAcidLime,
                icon = { Icon(Icons.Filled.Warning, contentDescription = null) },
                text = { Text("Pranešti", fontWeight = FontWeight.Bold) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 18.dp)
                    .testTag("open_report_sheet_fab")
            )
        }
    }

    // --- 1-Tap Instant Report Bottom Sheet ---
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

                val types = AlertType.entries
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
                                            // Instant 1-tap report — no second confirm button!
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

                    // Special 1-tap start for Curved GPS Speed Sector -> marks start at current GPS & tracks road turns until Baigti!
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

    // --- Selected Alert Details Sheet ---
    selectedAlert?.let { alert ->
        ModalBottomSheet(
            onDismissRequest = { selectedAlert = null },
            containerColor = CarbonSurface
        ) {
            val accent = alertAccentColor(alert.typeEnum())
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(alertIcon(alert.typeEnum()), contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(alert.typeEnum().labelLt, style = MaterialTheme.typography.headlineMedium, color = accent)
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

    // --- Selected Speed Sector Details Sheet ---
    selectedSector?.let { sector ->
        ModalBottomSheet(
            onDismissRequest = { selectedSector = null },
            containerColor = CarbonSurface
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Speed, contentDescription = null, tint = AmberFlash, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(sector.name, style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                        Text(
                            "Greičio riba: ${sector.speedLimitKmh} km/h • Atstumas: ${sector.distanceMeters} m",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AmberFlash
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Važiuojant realiai, matavimas įsijungia automatiškai prie sektoriaus pradžios. Taip pat gali paleisti rankinį sekimą arba išbandyti įspėjimus.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            viewModel.startSectorTracking(sector, simulationMode = false)
                            selectedSector = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Pradėti (GPS)", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.startSectorTracking(sector, simulationMode = true)
                            selectedSector = null
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("test_sector_simulation_button")
                    ) {
                        Text("Išbandyti sektorių")
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // --- Selected Friend Driver Card Sheet ---
    selectedDriver?.let { driver ->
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
                        Text("${driver.displayName} (${driver.handle})", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                        Text(driver.formattedStatusLt(), style = MaterialTheme.typography.titleSmall, color = NitroCyan)
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (driver.carName.isNotBlank()) {
                    Text(
                        "Automobilis: ${driver.carName}" + if (driver.carPowerKw > 0) " • ${driver.carPowerKw} kW" else "",
                        style = MaterialTheme.typography.bodyLarge,
                        color = AcidLime
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val uid = driver.userId
                            selectedDriver = null
                            onOpenDriverProfile(uid)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Profilis")
                    }
                    Button(
                        onClick = {
                            val uid = driver.userId
                            val name = driver.displayName
                            selectedDriver = null
                            onOpenFriendChat(uid, name)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Rašyti žinutę", fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // --- Selected Meet Sheet (with Delete option for host) ---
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
private fun SpeedometerWithLimitBadge(
    currentSpeedKmh: Int,
    speedLimitKmh: Int,
    canCycleLimit: Boolean,
    onCycleLimit: () -> Unit,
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

    Box(
        modifier = modifier.padding(top = 14.dp, end = 14.dp)
    ) {
        Surface(
            color = CarbonSurface.copy(alpha = 0.94f),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .border(1.5.dp, borderColor, RoundedCornerShape(20.dp))
                .clickable(enabled = canCycleLimit, onClick = onCycleLimit)
                .testTag("bottom_left_speedometer")
        ) {
            Column(
                horizontalAlignment = Alignment.Start,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "$currentSpeedKmh",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 30.sp,
                        color = speedColor
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "km/h",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
                Text(
                    text = "MAX $speedLimitKmh km/h",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isExceeding) borderColor else TextSecondary
                )
            }
        }

        AnimatedVisibility(
            visible = isExceeding,
            enter = scaleIn(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ) + fadeIn(),
            exit = scaleOut() + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 12.dp, y = (-12).dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(3.dp, RadarCrimson, CircleShape)
                    .testTag("speed_limit_popout_badge")
            ) {
                Text(
                    text = "$speedLimitKmh",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 11.sp,
                    color = AsphaltBlack
                )
            }
        }
    }
}

@Composable
private fun MapIconControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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

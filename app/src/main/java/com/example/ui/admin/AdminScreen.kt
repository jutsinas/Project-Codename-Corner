package com.example.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AlertType
import com.example.data.RoadAlert
import com.example.data.SpeedSector
import com.example.ui.map.OpenStreetMapView
import com.example.ui.map.alertAccentColor
import com.example.ui.map.alertIcon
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

private val KtvisSpeedPresets = listOf(50, 70, 80, 90, 100, 110, 130)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPanelScreen(
    viewModel: TrasaViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    if (!viewModel.isCurrentUserAdmin) {
        Scaffold(
            containerColor = AsphaltBlack,
            topBar = {
                TopAppBar(
                    title = { Text("Administratoriaus valdymas", color = TextPrimary) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atgal", tint = TextPrimary)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = CarbonSurface)
                )
            }
        ) { innerPadding ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp)
            ) {
                Text(
                    text = "Prieiga leidžiama tik patvirtintai administratoriaus Google paskyrai.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = RadarCrimson
                )
            }
        }
        return
    }

    val pinConfig by viewModel.adminPinConfig.collectAsStateWithLifecycle()
    val allAlerts by viewModel.adminAllAlerts.collectAsStateWithLifecycle()
    val customSectors by viewModel.adminAllCustomSectors.collectAsStateWithLifecycle()
    val ktvisSectors by viewModel.ktvisSectors.collectAsStateWithLifecycle()
    val ktvisAlerts by viewModel.ktvisAlerts.collectAsStateWithLifecycle()
    val ktvisLoading by viewModel.ktvisLoading.collectAsStateWithLifecycle()
    val ktvisOverridesMap by viewModel.ktvisOverrides.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()

    val roadSpeedOverrides = remember(ktvisOverridesMap) {
        ktvisOverridesMap.values
            .filter { it.overrideType == "ROAD_LIMIT" && !it.hidden }
            .sortedByDescending { it.updatedAtMs }
    }

    var isUnlocked by remember { mutableStateOf(false) }
    var showChangePinDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = AsphaltBlack,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.AdminPanelSettings,
                            contentDescription = null,
                            tint = AcidLime,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("TRASA Admin", color = TextPrimary, fontWeight = FontWeight.ExtraBold)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("admin_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atgal", tint = TextPrimary)
                    }
                },
                actions = {
                    if (isUnlocked) {
                        IconButton(
                            onClick = { showChangePinDialog = true },
                            modifier = Modifier.testTag("admin_change_pin_button")
                        ) {
                            Icon(Icons.Filled.Key, contentDescription = "Keisti PIN kodą", tint = NitroCyan)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CarbonSurface)
            )
        }
    ) { innerPadding ->
        if (!isUnlocked) {
            AdminPinGateContent(
                hasExistingPin = pinConfig != null,
                onVerifyPin = { pin -> viewModel.verifyAdminPin(pin) },
                onSetupPin = { pin, onDone -> viewModel.setupOrUpdateAdminPin(pin, onDone) },
                onUnlocked = { isUnlocked = true },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        } else {
            AdminDashboardContent(
                myLat = telemetry.latitude,
                myLng = telemetry.longitude,
                alerts = allAlerts,
                ktvisAlerts = ktvisAlerts,
                customSectors = customSectors,
                ktvisSectors = ktvisSectors,
                roadSpeedOverrides = roadSpeedOverrides,
                ktvisLoading = ktvisLoading,
                onRefreshKtvis = { viewModel.refreshKtvisData(showToast = true) },
                onResyncKtvisFromScratch = { viewModel.adminResyncKtvisFromScratch() },
                onUpdateAlert = { id, type, note, active ->
                    viewModel.adminUpdateRoadAlert(id, type, note, active)
                },
                onDeleteAlert = { id ->
                    viewModel.adminDeleteRoadAlert(id)
                },
                onUpdateCustomSector = { id, name, speedLimit, active ->
                    viewModel.updateCustomSpeedSector(id, name, speedLimit, active)
                },
                onDeleteCustomSector = { id ->
                    viewModel.deleteCustomSpeedSector(id)
                },
                onSetKtvisLimit = { sector, newLimit ->
                    viewModel.adminSetKtvisSpeedOverride(sector, newLimit)
                },
                onResetKtvisLimit = { sector ->
                    viewModel.adminResetKtvisSpeedOverride(sector)
                },
                onDeleteKtvisSector = { sector ->
                    viewModel.adminDeleteKtvisSector(sector)
                },
                onDeleteKtvisRadar = { radar ->
                    viewModel.adminDeleteKtvisRadar(radar)
                },
                onSaveRoadSpeedLimit = { existingId, roadName, lat, lng, radiusMeters, speedLimitKmh ->
                    viewModel.adminSaveRoadSpeedLimit(
                        existingId = existingId,
                        roadName = roadName,
                        latitude = lat,
                        longitude = lng,
                        radiusMeters = radiusMeters,
                        speedLimitKmh = speedLimitKmh
                    )
                },
                onDeleteRoadSpeedLimit = { overrideId ->
                    viewModel.adminDeleteRoadSpeedLimit(overrideId)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }
    }

    if (showChangePinDialog) {
        var newPin by remember { mutableStateOf("") }
        var confirmPin by remember { mutableStateOf("") }
        var errorMsg by remember { mutableStateOf<String?>(null) }
        var saving by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!saving) showChangePinDialog = false },
            containerColor = CarbonSurface,
            title = { Text("Keisti administratoriaus PIN", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Įveskite naują 4–6 skaitmenų PIN kodą. Jis saugomas tik kaip užšifruota (salted SHA-256) maiša.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = {
                            newPin = it.filter(Char::isDigit).take(6)
                            errorMsg = null
                        },
                        label = { Text("Naujas PIN (4–6 skaitmenys)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = {
                            confirmPin = it.filter(Char::isDigit).take(6)
                            errorMsg = null
                        },
                        label = { Text("Pakartokite PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorMsg != null) {
                        Text(errorMsg!!, color = RadarCrimson, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !saving && newPin.length in 4..6 && newPin == confirmPin,
                    onClick = {
                        saving = true
                        viewModel.setupOrUpdateAdminPin(newPin) { ok, err ->
                            saving = false
                            if (ok) {
                                showChangePinDialog = false
                            } else {
                                errorMsg = err
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime)
                ) {
                    Text("Išsaugoti", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!saving) showChangePinDialog = false }) {
                    Text("Atšaukti", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun AdminPinGateContent(
    hasExistingPin: Boolean,
    onVerifyPin: (String) -> Boolean,
    onSetupPin: (String, (Boolean, String?) -> Unit) -> Unit,
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .padding(20.dp)
            .navigationBarsPadding()
    ) {
        Surface(
            color = CarbonSurface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.5.dp, AcidLime.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(22.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(AcidLime.copy(alpha = 0.16f))
                        .border(1.5.dp, AcidLime, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = AcidLime,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Text(
                    text = if (hasExistingPin) "Įveskite administratoriaus PIN" else "Sukurkite administratoriaus PIN",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (hasExistingPin) {
                        "Papildoma apsauga prie jūsų Google administratoriaus paskyros."
                    } else {
                        "Pirmą kartą jungiantis prie admin skilties susikurkite 4–6 skaitmenų PIN kodą."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = {
                        pinInput = it.filter(Char::isDigit).take(6)
                        errorText = null
                    },
                    label = { Text("PIN kodas (4–6 skaitmenys)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_pin_input")
                )

                if (!hasExistingPin) {
                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = {
                            confirmPinInput = it.filter(Char::isDigit).take(6)
                            errorText = null
                        },
                        label = { Text("Pakartokite PIN kodą") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_pin_confirm_input")
                    )
                }

                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = RadarCrimson,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Button(
                    onClick = {
                        if (hasExistingPin) {
                            if (onVerifyPin(pinInput)) {
                                onUnlocked()
                            } else {
                                errorText = "Neteisingas PIN kodas. Bandykite dar kartą."
                                pinInput = ""
                            }
                        } else {
                            if (pinInput.length !in 4..6) {
                                errorText = "PIN kodas turi būti 4–6 skaitmenų."
                            } else if (pinInput != confirmPinInput) {
                                errorText = "PIN kodai nesutampa."
                            } else {
                                saving = true
                                onSetupPin(pinInput) { ok, err ->
                                    saving = false
                                    if (ok) {
                                        onUnlocked()
                                    } else {
                                        errorText = err ?: "Nepavyko išsaugoti PIN kodo"
                                    }
                                }
                            }
                        }
                    },
                    enabled = !saving && pinInput.length in 4..6 && (hasExistingPin || confirmPinInput.length in 4..6),
                    colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("admin_pin_submit_button")
                ) {
                    Text(
                        text = if (hasExistingPin) "Atrakinti" else "Išsaugoti PIN ir įeiti",
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

private data class RoadLimitDraft(
    val existingId: String? = null,
    val roadName: String = "",
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int = 250,
    val speedLimitKmh: Int = 70
)

@Composable
private fun AdminDashboardContent(
    myLat: Double,
    myLng: Double,
    alerts: List<RoadAlert>,
    ktvisAlerts: List<RoadAlert>,
    customSectors: List<SpeedSector>,
    ktvisSectors: List<SpeedSector>,
    roadSpeedOverrides: List<com.example.data.KtvisSpeedOverride>,
    ktvisLoading: Boolean,
    onRefreshKtvis: () -> Unit,
    onResyncKtvisFromScratch: () -> Unit,
    onUpdateAlert: (String, AlertType, String, Boolean) -> Unit,
    onDeleteAlert: (String) -> Unit,
    onUpdateCustomSector: (String, String, Int, Boolean) -> Unit,
    onDeleteCustomSector: (String) -> Unit,
    onSetKtvisLimit: (SpeedSector, Int) -> Unit,
    onResetKtvisLimit: (SpeedSector) -> Unit,
    onDeleteKtvisSector: (SpeedSector) -> Unit,
    onDeleteKtvisRadar: (RoadAlert) -> Unit,
    onSaveRoadSpeedLimit: (String?, String, Double, Double, Int, Int) -> Unit,
    onDeleteRoadSpeedLimit: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var ktvisSearch by remember { mutableStateOf("") }
    var customSectorSearch by remember { mutableStateOf("") }

    var editingAlert by remember { mutableStateOf<RoadAlert?>(null) }
    var deletingAlert by remember { mutableStateOf<RoadAlert?>(null) }
    var editingKtvisSector by remember { mutableStateOf<SpeedSector?>(null) }
    var editingCustomSector by remember { mutableStateOf<SpeedSector?>(null) }
    var deletingCustomSector by remember { mutableStateOf<SpeedSector?>(null) }
    var selectedOfficialRadarInfo by remember { mutableStateOf<RoadAlert?>(null) }
    var editingRoadLimitDraft by remember { mutableStateOf<RoadLimitDraft?>(null) }

    // Interactive Admin Map Camera State
    var adminMapLat by remember { mutableDoubleStateOf(myLat) }
    var adminMapLng by remember { mutableDoubleStateOf(myLng) }
    var adminMapZoom by remember { mutableFloatStateOf(10.5f) }

    fun openOnAdminMap(lat: Double, lng: Double, zoom: Float = 14.5f) {
        adminMapLat = lat
        adminMapLng = lng
        adminMapZoom = zoom
        selectedTab = 0
    }

    Column(modifier = modifier.navigationBarsPadding()) {
        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            containerColor = CarbonSurface,
            contentColor = AcidLime,
            edgePadding = 12.dp,
            indicator = { tabPositions ->
                if (selectedTab in tabPositions.indices) {
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                        color = AcidLime
                    )
                }
            }
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Žemėlapis", fontWeight = FontWeight.Bold) },
                icon = { Icon(Icons.Filled.Map, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("admin_tab_map")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Pranešimai (${alerts.size})", fontWeight = FontWeight.Bold) },
                icon = { Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("admin_tab_alerts")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Vartotojų sektoriai (${customSectors.size})", fontWeight = FontWeight.Bold) },
                icon = { Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("admin_tab_custom_sectors")
            )
            Tab(
                selected = selectedTab == 3,
                onClick = { selectedTab = 3 },
                text = { Text("KTVIS ir greičiai (${ktvisSectors.size})", fontWeight = FontWeight.Bold) },
                icon = { Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("admin_tab_ktvis")
            )
            Tab(
                selected = selectedTab == 4,
                onClick = { selectedTab = 4 },
                text = { Text("Serveris", fontWeight = FontWeight.Bold) },
                icon = { Icon(Icons.Filled.Dns, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("admin_tab_server")
            )
        }

        when (selectedTab) {
            0 -> {
                val combinedAlerts = remember(alerts, ktvisAlerts) { alerts + ktvisAlerts }
                val combinedSectors = remember(customSectors, ktvisSectors) { customSectors + ktvisSectors }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                ) {
                    OpenStreetMapView(
                        centerLat = adminMapLat,
                        centerLng = adminMapLng,
                        zoom = adminMapZoom,
                        myLat = myLat,
                        myLng = myLng,
                        currentUserId = "",
                        locations = emptyList(),
                        alerts = combinedAlerts,
                        sectors = combinedSectors,
                        meets = emptyList(),
                        showMeets = false,
                        recordingRoutePoints = emptyList(),
                        onCameraChange = { lat, lng, zoom ->
                            adminMapLat = lat
                            adminMapLng = lng
                            adminMapZoom = zoom
                        },
                        onMapLongPress = { lat, lng ->
                            editingRoadLimitDraft = RoadLimitDraft(
                                existingId = null,
                                roadName = "Kelio greičio ruožas",
                                latitude = lat,
                                longitude = lng,
                                radiusMeters = 250,
                                speedLimitKmh = 70
                            )
                        },
                        onAlertClick = { clickedAlert ->
                            if (clickedAlert.isOfficialKtvis) {
                                selectedOfficialRadarInfo = clickedAlert
                            } else {
                                editingAlert = clickedAlert
                            }
                        },
                        onSectorClick = { clickedSector ->
                            if (clickedSector.isOfficialKtvis) {
                                editingKtvisSector = clickedSector
                            } else {
                                editingCustomSector = clickedSector
                            }
                        },
                        onDriverClick = {},
                        onMeetClick = {},
                        modifier = Modifier.fillMaxSize()
                    )

                    // Top Instruction Banner on Admin Map
                    Surface(
                        color = CarbonSurface.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(12.dp)
                            .border(1.dp, AcidLime.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Place, contentDescription = null, tint = AcidLime, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "Paspauskite ant bet kurio KTVIS radaro, sektoriaus ar pranešimo, kad redaguotumėte/pašalintumėte. Ilgai palaikykite bet kurią kelio vietą, kad pakeistumėte kelio greičio limitą.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        editingRoadLimitDraft = RoadLimitDraft(
                                            existingId = null,
                                            roadName = "Kelio greičio ruožas",
                                            latitude = adminMapLat,
                                            longitude = adminMapLng,
                                            radiusMeters = 250,
                                            speedLimitKmh = 70
                                        )
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("admin_map_add_road_limit_button")
                                ) {
                                    Icon(Icons.Filled.Speed, contentDescription = null, tint = AcidLime, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("+ Kelio greičio limitas čia", color = AcidLime, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = onResyncKtvisFromScratch,
                                    enabled = !ktvisLoading,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("admin_map_resync_ktvis_button")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Sinchronizuoti KTVIS", color = NitroCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Right-side Zoom + / - / MyLocation controls on Admin Map
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 12.dp)
                    ) {
                        AdminMapZoomButton(
                            icon = Icons.Filled.Add,
                            contentDescription = "Priartinti",
                            onClick = { adminMapZoom = (adminMapZoom + 1.2f).coerceAtMost(18.5f) }
                        )
                        AdminMapZoomButton(
                            icon = Icons.Filled.Remove,
                            contentDescription = "Atitolinti",
                            onClick = { adminMapZoom = (adminMapZoom - 1.2f).coerceAtLeast(6f) }
                        )
                        AdminMapZoomButton(
                            icon = Icons.Filled.MyLocation,
                            contentDescription = "Mano vieta",
                            tint = AcidLime,
                            onClick = {
                                adminMapLat = myLat
                                adminMapLng = myLng
                                adminMapZoom = 14.2f
                            }
                        )
                    }
                }
            }

            1 -> {
                if (alerts.isEmpty()) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
                        Text("Šiuo metu nėra bendruomenės pranešimų.", color = TextSecondary)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(alerts, key = { it.id }) { alert ->
                            AdminAlertCard(
                                alert = alert,
                                onShowOnMap = { openOnAdminMap(alert.latitude, alert.longitude, 15.2f) },
                                onEdit = { editingAlert = alert },
                                onDelete = { deletingAlert = alert }
                            )
                        }
                    }
                }
            }

            2 -> {
                val filteredCustom = remember(customSectors, customSectorSearch) {
                    val q = customSectorSearch.trim().lowercase()
                    if (q.isEmpty()) customSectors
                    else customSectors.filter {
                        it.name.lowercase().contains(q) ||
                            it.creatorName.lowercase().contains(q) ||
                            "${it.speedLimitKmh}".contains(q)
                    }
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    OutlinedTextField(
                        value = customSectorSearch,
                        onValueChange = { customSectorSearch = it.take(60) },
                        placeholder = { Text("Ieškoti vartotojo sektoriaus...") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = AcidLime) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("admin_custom_sector_search_input")
                    )

                    if (filteredCustom.isEmpty()) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
                            Text("Vartotojų sukurtų sektorinių matuoklių nerasta.", color = TextSecondary)
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredCustom, key = { it.id }) { sector ->
                                AdminCustomSectorCard(
                                    sector = sector,
                                    onShowOnMap = {
                                        val midLat = (sector.startLat + sector.endLat) / 2.0
                                        val midLng = (sector.startLng + sector.endLng) / 2.0
                                        openOnAdminMap(midLat, midLng, 13.8f)
                                    },
                                    onEdit = { editingCustomSector = sector },
                                    onDelete = { deletingCustomSector = sector }
                                )
                            }
                        }
                    }
                }
            }

            3 -> {
                val filtered = remember(ktvisSectors, ktvisSearch) {
                    val q = ktvisSearch.trim().lowercase()
                    if (q.isEmpty()) ktvisSectors
                    else ktvisSectors.filter {
                        it.name.lowercase().contains(q) ||
                            it.directionNote.lowercase().contains(q) ||
                            "${it.speedLimitKmh}".contains(q)
                    }
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    // Action bar for KTVIS resync from scratch + adding road speed limit override
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp)
                    ) {
                        Button(
                            onClick = onResyncKtvisFromScratch,
                            enabled = !ktvisLoading,
                            colors = ButtonDefaults.buttonColors(containerColor = NitroCyan, contentColor = AsphaltBlack),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_resync_ktvis_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (ktvisLoading) "Sinchronizuojama..." else "Sinchronizuoti iš naujo iš KTVIS",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                editingRoadLimitDraft = RoadLimitDraft(
                                    existingId = null,
                                    roadName = "Kelio greičio ruožas",
                                    latitude = adminMapLat,
                                    longitude = adminMapLng,
                                    radiusMeters = 250,
                                    speedLimitKmh = 70
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("admin_add_road_limit_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, tint = AcidLime, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Kelio limitas", color = AcidLime, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        OutlinedTextField(
                            value = ktvisSearch,
                            onValueChange = { ktvisSearch = it.take(60) },
                            placeholder = { Text("Ieškoti KTVIS sektoriaus ar kelio (pvz., A1, Vilnius)...") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = AcidLime) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_ktvis_search_input")
                        )
                        IconButton(
                            onClick = onRefreshKtvis,
                            enabled = !ktvisLoading,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CarbonSurface)
                                .border(1.dp, ChromeOutline, RoundedCornerShape(12.dp))
                                .testTag("admin_refresh_ktvis_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Atnaujinti KTVIS", tint = NitroCyan)
                        }
                    }

                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (roadSpeedOverrides.isNotEmpty()) {
                            item(key = "road_speed_overrides_header") {
                                Text(
                                    text = "KEISTI KELIO GREIČIO LIMITAI (${roadSpeedOverrides.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AcidLime,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                                )
                            }
                            items(roadSpeedOverrides, key = { "road_${it.sectorId}" }) { item ->
                                AdminRoadSpeedOverrideCard(
                                    overrideItem = item,
                                    onShowOnMap = { openOnAdminMap(item.latitude, item.longitude, 15.2f) },
                                    onEdit = {
                                        editingRoadLimitDraft = RoadLimitDraft(
                                            existingId = item.sectorId,
                                            roadName = item.sectorName,
                                            latitude = item.latitude,
                                            longitude = item.longitude,
                                            radiusMeters = item.radiusMeters,
                                            speedLimitKmh = item.speedLimitKmh
                                        )
                                    },
                                    onDelete = { onDeleteRoadSpeedLimit(item.sectorId) }
                                )
                            }
                        }

                        item(key = "ktvis_sectors_header") {
                            Text(
                                text = "OFICIALŪS KTVIS SEKTORIAI (${filtered.size}) • Stacionarūs radarai: ${ktvisAlerts.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = AmberFlash,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                            )
                        }

                        if (filtered.isEmpty()) {
                            item(key = "ktvis_empty") {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                                    Text(
                                        if (ktvisLoading) "Kraunami oficialūs KTVIS sektoriai..." else "KTVIS sektorių nerasta.",
                                        color = TextSecondary
                                    )
                                }
                            }
                        } else {
                            items(filtered, key = { it.id }) { sector ->
                                AdminKtvisSectorCard(
                                    sector = sector,
                                    onShowOnMap = {
                                        val midLat = (sector.startLat + sector.endLat) / 2.0
                                        val midLng = (sector.startLng + sector.endLng) / 2.0
                                        openOnAdminMap(midLat, midLng, 13.5f)
                                    },
                                    onEditSpeed = { editingKtvisSector = sector },
                                    onDeleteSector = { onDeleteKtvisSector(sector) }
                                )
                            }
                        }
                    }
                }
            }

            4 -> {
                SelfHostedServerTabContent()
            }
        }
    }

    // Official KTVIS Stationary Radar Info Dialog (when tapped on Admin Map) with Delete button
    selectedOfficialRadarInfo?.let { radar ->
        AlertDialog(
            onDismissRequest = { selectedOfficialRadarInfo = null },
            containerColor = CarbonSurface,
            title = { Text("Oficialus KTVIS matuoklis", color = AmberFlash) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = radar.note.ifBlank { "Via Lietuva stacionarus greičio matuoklis (gis.ktvis.lt)." },
                        color = TextPrimary
                    )
                    Text(
                        text = "Galite ištrinti šį KTVIS radarą iš žemėlapio. Bet kada galėsite jį atstatyti paspaudę „Sinchronizuoti iš naujo iš KTVIS“.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteKtvisRadar(radar)
                        selectedOfficialRadarInfo = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RadarCrimson, contentColor = Color.White),
                    modifier = Modifier.testTag("admin_delete_ktvis_radar_button")
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ištrinti KTVIS radarą", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedOfficialRadarInfo = null }) {
                    Text("Uždaryti", color = TextSecondary, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // Add or Edit Road Speed Limit Dialog
    editingRoadLimitDraft?.let { draft ->
        var roadNameInput by remember(draft) { mutableStateOf(draft.roadName) }
        var speedLimitInput by remember(draft) { mutableStateOf(draft.speedLimitKmh.toString()) }
        var radiusInput by remember(draft) { mutableStateOf(draft.radiusMeters.toString()) }
        val roadPresets = listOf(30, 40, 50, 70, 80, 90, 100, 110, 130)

        AlertDialog(
            onDismissRequest = { editingRoadLimitDraft = null },
            containerColor = CarbonSurface,
            title = {
                Text(
                    if (draft.existingId == null) "Nustatyti kelio greičio limitą" else "Redaguoti kelio greičio limitą",
                    color = TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Koordinatės: ${"%.5f".format(draft.latitude)}, ${"%.5f".format(draft.longitude)} • Šis greičio limitas bus iškart rodomas visiems vairuotojams važiuojant šiuo kelio ruožu.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = roadNameInput,
                        onValueChange = { roadNameInput = it.take(100) },
                        label = { Text("Kelio / gatvės pavadinimas") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        roadPresets.forEach { preset ->
                            FilterChip(
                                selected = speedLimitInput.toIntOrNull() == preset,
                                onClick = { speedLimitInput = preset.toString() },
                                label = { Text("$preset") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AcidLime,
                                    selectedLabelColor = OnAcidLime
                                )
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = speedLimitInput,
                            onValueChange = { speedLimitInput = it.filter(Char::isDigit).take(3) },
                            label = { Text("Greitis (km/h)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = radiusInput,
                            onValueChange = { radiusInput = it.filter(Char::isDigit).take(4) },
                            label = { Text("Spindulys (m)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                val parsedSpeed = speedLimitInput.toIntOrNull()
                val parsedRadius = radiusInput.toIntOrNull()
                Button(
                    enabled = roadNameInput.trim().isNotEmpty() &&
                        parsedSpeed != null && parsedSpeed in 10..150 &&
                        parsedRadius != null && parsedRadius in 20..5000,
                    onClick = {
                        if (parsedSpeed != null && parsedRadius != null) {
                            onSaveRoadSpeedLimit(
                                draft.existingId,
                                roadNameInput.trim(),
                                draft.latitude,
                                draft.longitude,
                                parsedRadius,
                                parsedSpeed
                            )
                            editingRoadLimitDraft = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime)
                ) {
                    Text("Išsaugoti", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingRoadLimitDraft = null }) {
                    Text("Atšaukti", color = TextSecondary)
                }
            }
        )
    }

    // Edit Community Alert Dialog (with Delete button available directly from Map or List)
    editingAlert?.let { alert ->
        var typeInput by remember(alert) { mutableStateOf(alert.typeEnum()) }
        var noteInput by remember(alert) { mutableStateOf(alert.note) }
        var activeInput by remember(alert) { mutableStateOf(alert.active) }

        AlertDialog(
            onDismissRequest = { editingAlert = null },
            containerColor = CarbonSurface,
            title = { Text("Redaguoti pranešimą", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Pranešė: ${alert.reporterName} • ✓${alert.confirmCount} / ✕${alert.dismissCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Text("Tipas", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        AlertType.entries.forEach { t ->
                            FilterChip(
                                selected = typeInput == t,
                                onClick = { typeInput = t },
                                label = { Text(t.shortLabelLt) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = alertAccentColor(t).copy(alpha = 0.25f),
                                    selectedLabelColor = alertAccentColor(t)
                                )
                            )
                        }
                    }
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it.take(160) },
                        label = { Text("Pastaba") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Aktyvus žemėlapyje", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = activeInput,
                            onCheckedChange = { activeInput = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = AsphaltBlack, checkedTrackColor = AcidLime)
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val target = alert
                            editingAlert = null
                            deletingAlert = target
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null, tint = RadarCrimson, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ištrinti šį pranešimą", color = RadarCrimson)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateAlert(alert.id, typeInput, noteInput, activeInput)
                        editingAlert = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime)
                ) {
                    Text("Išsaugoti", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingAlert = null }) {
                    Text("Atšaukti", color = TextSecondary)
                }
            }
        )
    }

    // Delete Alert Confirm Dialog
    deletingAlert?.let { alert ->
        AlertDialog(
            onDismissRequest = { deletingAlert = null },
            containerColor = CarbonSurface,
            title = { Text("Ištrinti pranešimą?", color = TextPrimary) },
            text = {
                Text(
                    "Ar tikrai norite visam laikui pašalinti „${alert.typeEnum().labelLt}“ (${alert.reporterName})?",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAlert(alert.id)
                        deletingAlert = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RadarCrimson, contentColor = Color.White)
                ) {
                    Text("Ištrinti", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingAlert = null }) {
                    Text("Atšaukti", color = TextSecondary)
                }
            }
        )
    }

    // Edit User-Created Speed Sector Dialog (from Map or List)
    editingCustomSector?.let { sector ->
        var nameInput by remember(sector) { mutableStateOf(sector.name) }
        var limitInput by remember(sector) { mutableStateOf(sector.speedLimitKmh.toString()) }
        var activeInput by remember(sector) { mutableStateOf(sector.active) }

        AlertDialog(
            onDismissRequest = { editingCustomSector = null },
            containerColor = CarbonSurface,
            title = { Text("Redaguoti vartotojo sektorių", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Sukūrė: ${sector.creatorName} • Atstumas: ${sector.distanceMeters} m",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it.take(80) },
                        label = { Text("Sektoriaus pavadinimas") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        KtvisSpeedPresets.forEach { preset ->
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
                        label = { Text("Greičio riba (km/h, 20–150)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Aktyvus žemėlapyje", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = activeInput,
                            onCheckedChange = { activeInput = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = AsphaltBlack, checkedTrackColor = AcidLime)
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val target = sector
                            editingCustomSector = null
                            deletingCustomSector = target
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null, tint = RadarCrimson, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pašalinti šį sektorių", color = RadarCrimson)
                    }
                }
            },
            confirmButton = {
                val parsed = limitInput.toIntOrNull()
                Button(
                    enabled = nameInput.trim().length >= 2 && parsed != null && parsed in 20..150,
                    onClick = {
                        if (parsed != null) {
                            onUpdateCustomSector(sector.id, nameInput.trim(), parsed, activeInput)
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

    // Delete User-Created Speed Sector Confirm Dialog
    deletingCustomSector?.let { sector ->
        AlertDialog(
            onDismissRequest = { deletingCustomSector = null },
            containerColor = CarbonSurface,
            title = { Text("Pašalinti vartotojo sektorių?", color = TextPrimary) },
            text = {
                Text(
                    "Ar tikrai norite visam laikui pašalinti „${sector.name}“ (${sector.creatorName})?",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCustomSector(sector.id)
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

    // Edit Official KTVIS Sector Speed Limit Dialog (with Delete KTVIS sector button)
    editingKtvisSector?.let { sector ->
        var limitInput by remember(sector) { mutableStateOf(sector.speedLimitKmh.toString()) }

        AlertDialog(
            onDismissRequest = { editingKtvisSector = null },
            containerColor = CarbonSurface,
            title = { Text("Valdyti KTVIS sektorių", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(sector.name, style = MaterialTheme.typography.titleSmall, color = AmberFlash, fontWeight = FontWeight.Bold)
                    Text(
                        "Numatytas greitis pagal kelią / openmap.lt: ${sector.originalKtvisLimitKmh} km/h • Pakeitimas iškart įsigalios visiems TRASA vairuotojams.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        KtvisSpeedPresets.forEach { preset ->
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
                        label = { Text("Greičio riba (km/h, 20–150)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (sector.isOverriddenByAdmin) {
                        OutlinedButton(
                            onClick = {
                                onResetKtvisLimit(sector)
                                editingKtvisSector = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Atstatyti originalų (${sector.originalKtvisLimitKmh} km/h)", color = NitroCyan)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            onDeleteKtvisSector(sector)
                            editingKtvisSector = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_delete_ktvis_sector_button")
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null, tint = RadarCrimson, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ištrinti šį KTVIS sektorių", color = RadarCrimson)
                    }
                }
            },
            confirmButton = {
                val parsed = limitInput.toIntOrNull()
                Button(
                    enabled = parsed != null && parsed in 20..150,
                    onClick = {
                        if (parsed != null) {
                            onSetKtvisLimit(sector, parsed)
                            editingKtvisSector = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime)
                ) {
                    Text("Taikyti", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingKtvisSector = null }) {
                    Text("Atšaukti", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun AdminRoadSpeedOverrideCard(
    overrideItem: com.example.data.KtvisSpeedOverride,
    onShowOnMap: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.2.dp, AcidLime.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
            .clickable(onClick = onEdit)
            .testTag("admin_road_limit_card_${overrideItem.sectorId}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = overrideItem.sectorName,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Spindulys: ${overrideItem.radiusMeters} m • ${"%.4f".format(overrideItem.latitude)}, ${"%.4f".format(overrideItem.longitude)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            Surface(
                color = AcidLime.copy(alpha = 0.2f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.border(1.2.dp, AcidLime, RoundedCornerShape(10.dp))
            ) {
                Text(
                    text = "${overrideItem.speedLimitKmh} km/h",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    color = AcidLime,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
            IconButton(onClick = onShowOnMap) {
                Icon(Icons.Filled.Place, contentDescription = "Rodyti žemėlapyje", tint = AcidLime)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Pašalinti", tint = RadarCrimson)
            }
        }
    }
}

@Composable
private fun AdminMapZoomButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color = TextPrimary,
    onClick: () -> Unit
) {
    Surface(
        color = CarbonSurface.copy(alpha = 0.92f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .size(46.dp)
            .border(1.dp, ChromeOutline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun AdminAlertCard(
    alert: RoadAlert,
    onShowOnMap: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val type = alert.typeEnum()
    val accent = alertAccentColor(type)

    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (alert.active) accent.copy(alpha = 0.65f) else ChromeOutline,
                RoundedCornerShape(18.dp)
            )
            .testTag("admin_alert_card_${alert.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f))
            ) {
                Icon(alertIcon(type), contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(type.labelLt, style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                    Surface(
                        color = if (alert.active) SectorSafeGreen.copy(alpha = 0.18f) else RadarCrimson.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (alert.active) "Aktyvus" else "Paslėptas",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (alert.active) SectorSafeGreen else RadarCrimson,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "${alert.reporterName} • ✓${alert.confirmCount} / ✕${alert.dismissCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                if (alert.note.isNotBlank()) {
                    Text(
                        text = alert.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onShowOnMap, modifier = Modifier.testTag("admin_map_alert_${alert.id}")) {
                Icon(Icons.Filled.Place, contentDescription = "Rodyti žemėlapyje", tint = AcidLime)
            }
            IconButton(onClick = onEdit, modifier = Modifier.testTag("admin_edit_alert_${alert.id}")) {
                Icon(Icons.Filled.Edit, contentDescription = "Redaguoti", tint = NitroCyan)
            }
            IconButton(onClick = onDelete, modifier = Modifier.testTag("admin_delete_alert_${alert.id}")) {
                Icon(Icons.Filled.Delete, contentDescription = "Ištrinti", tint = RadarCrimson)
            }
        }
    }
}

@Composable
private fun AdminCustomSectorCard(
    sector: SpeedSector,
    onShowOnMap: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.2.dp,
                if (sector.active) AmberFlash.copy(alpha = 0.7f) else ChromeOutline,
                RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onEdit)
            .testTag("admin_custom_sector_card_${sector.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = sector.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!sector.active) {
                        Surface(
                            color = RadarCrimson.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "Paslėptas",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = RadarCrimson,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Sukūrė: ${sector.creatorName} • ${sector.distanceMeters} m • ${sector.speedLimitKmh} km/h",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            IconButton(onClick = onShowOnMap, modifier = Modifier.testTag("admin_map_custom_sector_${sector.id}")) {
                Icon(Icons.Filled.Place, contentDescription = "Rodyti žemėlapyje", tint = AcidLime)
            }
            IconButton(onClick = onEdit, modifier = Modifier.testTag("admin_edit_custom_sector_${sector.id}")) {
                Icon(Icons.Filled.Edit, contentDescription = "Redaguoti", tint = NitroCyan)
            }
            IconButton(onClick = onDelete, modifier = Modifier.testTag("admin_delete_custom_sector_${sector.id}")) {
                Icon(Icons.Filled.Delete, contentDescription = "Pašalinti", tint = RadarCrimson)
            }
        }
    }
}

@Composable
private fun AdminKtvisSectorCard(
    sector: SpeedSector,
    onShowOnMap: () -> Unit,
    onEditSpeed: () -> Unit,
    onDeleteSector: () -> Unit
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.2.dp,
                if (sector.isOverriddenByAdmin) AcidLime else ChromeOutline,
                RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onEditSpeed)
            .testTag("admin_ktvis_card_${sector.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = sector.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = buildString {
                        append("${sector.distanceMeters} m • ${sector.direction.badgeLt}")
                        if (sector.isOverriddenByAdmin) {
                            append(" • Admin pakeista (buvo ${sector.originalKtvisLimitKmh})")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (sector.isOverriddenByAdmin) AcidLime else TextSecondary
                )
            }
            IconButton(onClick = onShowOnMap, modifier = Modifier.testTag("admin_map_ktvis_${sector.id}")) {
                Icon(Icons.Filled.Place, contentDescription = "Rodyti žemėlapyje", tint = AcidLime)
            }
            IconButton(onClick = onDeleteSector, modifier = Modifier.testTag("admin_delete_ktvis_${sector.id}")) {
                Icon(Icons.Filled.Delete, contentDescription = "Ištrinti KTVIS sektorių", tint = RadarCrimson)
            }
            Surface(
                color = if (sector.isOverriddenByAdmin) AcidLime.copy(alpha = 0.2f) else CarbonElevated,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.border(
                    1.5.dp,
                    if (sector.isOverriddenByAdmin) AcidLime else AmberFlash,
                    RoundedCornerShape(12.dp)
                )
            ) {
                Text(
                    text = "${sector.speedLimitKmh}",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    color = if (sector.isOverriddenByAdmin) AcidLime else AmberFlash,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

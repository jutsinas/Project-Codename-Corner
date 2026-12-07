package com.example.ui.meets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.CarMeet
import com.example.ui.map.OsmLocationPickerMap
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AsphaltBlack
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.OnAcidLime
import com.example.ui.theme.RadarCrimson
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.TrasaViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private enum class MeetLocationMode { CURRENT_GPS, PICK_ON_MAP }

@Composable
fun MeetsScreen(
    viewModel: TrasaViewModel,
    onShowMeetOnMap: (Double, Double) -> Unit,
    onOpenCreateMeet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val meets by viewModel.meets.collectAsStateWithLifecycle()
    var meetPendingDelete by remember { mutableStateOf<CarMeet?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AsphaltBlack)
            .statusBarsPadding()
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .border(1.dp, ChromeOutline, RoundedCornerShape(22.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_meet_banner_1796511547924),
                        contentDescription = "Automobilių susitikimai",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        AsphaltBlack.copy(alpha = 0.15f),
                                        AsphaltBlack.copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(16.dp)
                    ) {
                        Text("SUSITIKIMAI IR SPOTAI", style = MaterialTheme.typography.labelSmall, color = NitroCyan)
                        Text("Car Meets žemėlapyje", style = MaterialTheme.typography.headlineLarge, color = TextPrimary)
                        Text(
                            "Pasižymėk „Aš spote!“, kad draugai matytų, kurioje aikštelėje esi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            if (meets.isEmpty()) {
                item {
                    Surface(
                        color = CarbonSurface,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Icon(Icons.Filled.Flag, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(38.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("Kol kas nėra aktyvių susitikimų", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text(
                                "Sukurk pirmąjį naktinį susitikimą arba populiarų spotą!",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            } else {
                items(meets, key = { it.id }) { meet ->
                    MeetCard(
                        meet = meet,
                        myUid = viewModel.currentUserId,
                        onToggleRsvp = { viewModel.toggleMeetRsvp(meet) },
                        onToggleCheckIn = { viewModel.toggleMeetCheckIn(meet) },
                        onShowOnMap = { onShowMeetOnMap(meet.latitude, meet.longitude) },
                        onDeleteRequest = { meetPendingDelete = meet }
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = onOpenCreateMeet,
            containerColor = NitroCyan,
            contentColor = AsphaltBlack,
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("Naujas Meet / Spotas", fontWeight = FontWeight.Bold) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("create_meet_fab")
        )
    }

    meetPendingDelete?.let { meet ->
        AlertDialog(
            onDismissRequest = { meetPendingDelete = null },
            containerColor = CarbonSurface,
            title = { Text("Ištrinti susitikimą?", color = TextPrimary) },
            text = {
                Text(
                    "Ar tikrai nori pašalinti „${meet.title}“ spote „${meet.spotName}“?",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteMeet(meet)
                        meetPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RadarCrimson, contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_delete_meet_button")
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

/**
 * Dedicated full-screen Create Meet / Spot screen with:
 * - Date & Time pickers (default: today + 1 hour)
 * - Location selector: "Dabartinė vieta" OR "Pasirinkti žemėlapyje" (interactive OpenStreetMap picker)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateMeetScreen(
    viewModel: TrasaViewModel,
    onBack: () -> Unit
) {
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()

    val defaultCalendar = remember {
        Calendar.getInstance().apply {
            add(Calendar.HOUR_OF_DAY, 1)
        }
    }

    val initialUtcDateMillis = remember {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(
                defaultCalendar.get(Calendar.YEAR),
                defaultCalendar.get(Calendar.MONTH),
                defaultCalendar.get(Calendar.DAY_OF_MONTH)
            )
        }
        utcCal.timeInMillis
    }

    var titleInput by remember { mutableStateOf("") }
    var spotNameInput by remember { mutableStateOf("") }
    var descInput by remember { mutableStateOf("") }

    var selectedUtcDateMillis by remember { mutableLongStateOf(initialUtcDateMillis) }
    var selectedHour by remember { mutableIntStateOf(defaultCalendar.get(Calendar.HOUR_OF_DAY)) }
    var selectedMinute by remember { mutableIntStateOf(defaultCalendar.get(Calendar.MINUTE)) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    var locationMode by remember { mutableStateOf(MeetLocationMode.CURRENT_GPS) }
    var pickedLat by remember { mutableDoubleStateOf(telemetry.latitude) }
    var pickedLng by remember { mutableDoubleStateOf(telemetry.longitude) }
    var showMapLocationPicker by remember { mutableStateOf(false) }

    BackHandler {
        if (showMapLocationPicker) {
            showMapLocationPicker = false
        } else {
            onBack()
        }
    }

    // Full-Screen Interactive OpenStreetMap Picker for Meet Location
    if (showMapLocationPicker) {
        MeetMapLocationPickerScreen(
            initialLat = pickedLat,
            initialLng = pickedLng,
            myLat = telemetry.latitude,
            myLng = telemetry.longitude,
            onConfirm = { lat, lng ->
                pickedLat = lat
                pickedLng = lng
                locationMode = MeetLocationMode.PICK_ON_MAP
                showMapLocationPicker = false
            },
            onCancel = { showMapLocationPicker = false }
        )
        return
    }

    val formattedDateLabel = remember(selectedUtcDateMillis) {
        formatLithuanianDate(selectedUtcDateMillis)
    }
    val formattedTimeLabel = remember(selectedHour, selectedMinute) {
        String.format(Locale.US, "%02d:%02d", selectedHour, selectedMinute)
    }
    val combinedScheduleLabel = "$formattedDateLabel $formattedTimeLabel"

    val finalLat = if (locationMode == MeetLocationMode.PICK_ON_MAP) pickedLat else telemetry.latitude
    val finalLng = if (locationMode == MeetLocationMode.PICK_ON_MAP) pickedLng else telemetry.longitude

    Scaffold(
        containerColor = AsphaltBlack,
        topBar = {
            TopAppBar(
                title = { Text("Naujas Meet / Spotas", color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("create_meet_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atgal", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CarbonSurface)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OutlinedTextField(
                value = titleInput,
                onValueChange = { titleInput = it.take(80) },
                label = { Text("Pavadinimas (pvz., Naktinis išvažiavimas)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("meet_title_input")
            )

            OutlinedTextField(
                value = spotNameInput,
                onValueChange = { spotNameInput = it.take(60) },
                label = { Text("Spoto pavadinimas (pvz., Vingio aikštelė)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("meet_spot_input")
            )

            // Location Mode Selector: Current Location OR Pick on Map
            Text("Susitikimo vieta", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val isCurrent = locationMode == MeetLocationMode.CURRENT_GPS
                Surface(
                    color = if (isCurrent) AcidLime.copy(alpha = 0.18f) else CarbonElevated,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .border(
                            width = if (isCurrent) 2.dp else 1.dp,
                            color = if (isCurrent) AcidLime else ChromeOutline,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable { locationMode = MeetLocationMode.CURRENT_GPS }
                        .testTag("meet_location_current_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 14.dp)
                    ) {
                        Icon(
                            Icons.Filled.MyLocation,
                            contentDescription = null,
                            tint = if (isCurrent) AcidLime else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Dabartinė vieta",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isCurrent) AcidLime else TextPrimary,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }

                val isPicked = locationMode == MeetLocationMode.PICK_ON_MAP
                Surface(
                    color = if (isPicked) NitroCyan.copy(alpha = 0.18f) else CarbonElevated,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .border(
                            width = if (isPicked) 2.dp else 1.dp,
                            color = if (isPicked) NitroCyan else ChromeOutline,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable {
                            if (locationMode == MeetLocationMode.CURRENT_GPS) {
                                pickedLat = telemetry.latitude
                                pickedLng = telemetry.longitude
                            }
                            showMapLocationPicker = true
                        }
                        .testTag("meet_location_map_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 14.dp)
                    ) {
                        Icon(
                            Icons.Filled.Map,
                            contentDescription = null,
                            tint = if (isPicked) NitroCyan else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Žemėlapyje",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isPicked) NitroCyan else TextPrimary,
                            fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }

            Surface(
                color = CarbonSurface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ChromeOutline, RoundedCornerShape(14.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Filled.LocationOn,
                            contentDescription = null,
                            tint = if (locationMode == MeetLocationMode.PICK_ON_MAP) NitroCyan else AcidLime,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (locationMode == MeetLocationMode.PICK_ON_MAP) {
                                String.format(Locale.US, "Pasirinktas taškas: %.4f, %.4f", finalLat, finalLng)
                            } else {
                                String.format(Locale.US, "Dabartinė GPS vieta: %.4f, %.4f", finalLat, finalLng)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    if (locationMode == MeetLocationMode.PICK_ON_MAP) {
                        TextButton(onClick = { showMapLocationPicker = true }) {
                            Text("Keisti", color = NitroCyan)
                        }
                    }
                }
            }

            // Selectable Date & Time Cards (default: today + 1 hour)
            Text("Susitikimo data ir laikas", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = CarbonElevated,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1.25f)
                        .border(1.dp, NitroCyan.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .clickable { showDatePicker = true }
                        .testTag("meet_date_picker_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Icon(Icons.Filled.CalendarMonth, contentDescription = "Pasirinkti datą", tint = NitroCyan, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Data", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Text(formattedDateLabel, style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Surface(
                    color = CarbonElevated,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, AcidLime.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .clickable { showTimePicker = true }
                        .testTag("meet_time_picker_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Icon(Icons.Filled.AccessTime, contentDescription = "Pasirinkti laiką", tint = AcidLime, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Laikas", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Text(formattedTimeLabel, style = MaterialTheme.typography.titleSmall, color = AcidLime, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            OutlinedTextField(
                value = descInput,
                onValueChange = { descInput = it.take(240) },
                label = { Text("Aprašymas (nebūtina)") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("meet_description_input")
            )

            Spacer(Modifier.height(6.dp))

            Button(
                onClick = {
                    viewModel.createMeet(
                        title = titleInput,
                        spotName = spotNameInput,
                        description = descInput,
                        scheduledTimeLabel = combinedScheduleLabel,
                        lat = finalLat,
                        lng = finalLng
                    )
                    onBack()
                },
                enabled = titleInput.trim().length >= 2 && spotNameInput.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("save_meet_button")
            ) {
                Text("Paskelbti žemėlapyje", fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = selectedUtcDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            colors = DatePickerDefaults.colors(containerColor = CarbonSurface),
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { selectedUtcDateMillis = it }
                        showDatePicker = false
                    }
                ) {
                    Text("Patvirtinti", color = AcidLime, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Atšaukti", color = TextSecondary)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = selectedHour,
            initialMinute = selectedMinute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            containerColor = CarbonSurface,
            title = { Text("Pasirink laiką", color = TextPrimary) },
            text = {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TimePicker(
                        state = timePickerState,
                        colors = TimePickerDefaults.colors(
                            selectorColor = AcidLime,
                            clockDialSelectedContentColor = OnAcidLime,
                            timeSelectorSelectedContainerColor = AcidLime.copy(alpha = 0.22f),
                            timeSelectorSelectedContentColor = AcidLime
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        selectedHour = timePickerState.hour
                        selectedMinute = timePickerState.minute
                        showTimePicker = false
                    }
                ) {
                    Text("Patvirtinti", color = AcidLime, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text("Atšaukti", color = TextSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MeetMapLocationPickerScreen(
    initialLat: Double,
    initialLng: Double,
    myLat: Double,
    myLng: Double,
    onConfirm: (Double, Double) -> Unit,
    onCancel: () -> Unit
) {
    var camLat by remember { mutableDoubleStateOf(initialLat) }
    var camLng by remember { mutableDoubleStateOf(initialLng) }
    var camZoom by remember { mutableFloatStateOf(14.6f) }

    Scaffold(
        containerColor = AsphaltBlack,
        topBar = {
            TopAppBar(
                title = { Text("Pasirink spoto vietą žemėlapyje", color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atgal", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CarbonSurface)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            OsmLocationPickerMap(
                centerLat = camLat,
                centerLng = camLng,
                zoom = camZoom,
                myLat = myLat,
                myLng = myLng,
                onCameraChange = { lat, lng, zoom ->
                    camLat = lat
                    camLng = lng
                    camZoom = zoom
                },
                modifier = Modifier.fillMaxSize()
            )

            // Right side map controls
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
            ) {
                Surface(color = CarbonSurface.copy(alpha = 0.92f), shape = CircleShape, modifier = Modifier.size(48.dp)) {
                    IconButton(onClick = { camZoom = (camZoom + 1f).coerceAtMost(18.5f) }) {
                        Icon(Icons.Filled.Add, contentDescription = "Priartinti", tint = TextPrimary)
                    }
                }
                Surface(color = CarbonSurface.copy(alpha = 0.92f), shape = CircleShape, modifier = Modifier.size(48.dp)) {
                    IconButton(onClick = { camZoom = (camZoom - 1f).coerceAtLeast(5f) }) {
                        Icon(Icons.Filled.Remove, contentDescription = "Atitolinti", tint = TextPrimary)
                    }
                }
                Surface(color = CarbonSurface.copy(alpha = 0.92f), shape = CircleShape, modifier = Modifier.size(48.dp)) {
                    IconButton(onClick = {
                        camLat = myLat
                        camLng = myLng
                        camZoom = 15.2f
                    }) {
                        Icon(Icons.Filled.MyLocation, contentDescription = "Mano vieta", tint = AcidLime)
                    }
                }
            }

            // Bottom confirm bar
            Surface(
                color = CarbonSurface.copy(alpha = 0.96f),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .border(1.5.dp, NitroCyan, RoundedCornerShape(22.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Slink žemėlapį, kad žymeklis būtų ties susitikimo vieta",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = String.format(Locale.US, "Koordinatės: %.5f, %.5f", camLat, camLng),
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = NitroCyan
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text("Atšaukti")
                        }
                        Button(
                            onClick = { onConfirm(camLat, camLng) },
                            colors = ButtonDefaults.buttonColors(containerColor = NitroCyan, contentColor = AsphaltBlack),
                            modifier = Modifier
                                .weight(1.3f)
                                .height(48.dp)
                                .testTag("confirm_meet_map_location_button")
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Patvirtinti vietą", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun formatLithuanianDate(utcMillis: Long): String {
    val pickedUtc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        timeInMillis = utcMillis
    }
    val py = pickedUtc.get(Calendar.YEAR)
    val pm = pickedUtc.get(Calendar.MONTH)
    val pd = pickedUtc.get(Calendar.DAY_OF_MONTH)

    val today = Calendar.getInstance()
    val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }

    return when {
        py == today.get(Calendar.YEAR) && pm == today.get(Calendar.MONTH) && pd == today.get(Calendar.DAY_OF_MONTH) -> "Šiandien"
        py == tomorrow.get(Calendar.YEAR) && pm == tomorrow.get(Calendar.MONTH) && pd == tomorrow.get(Calendar.DAY_OF_MONTH) -> "Rytoj"
        else -> {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            fmt.format(Date(utcMillis))
        }
    }
}

@Composable
private fun MeetCard(
    meet: CarMeet,
    myUid: String,
    onToggleRsvp: () -> Unit,
    onToggleCheckIn: () -> Unit,
    onShowOnMap: () -> Unit,
    onDeleteRequest: () -> Unit
) {
    val isGoing = myUid in meet.attendeeUids
    val isCheckedIn = myUid in meet.checkedInUids
    val isHost = meet.hostUid == myUid

    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (isCheckedIn) NitroCyan else ChromeOutline, RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = NitroCyan.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "SPOTE • ${meet.spotName.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = NitroCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(meet.scheduledTimeLabel, style = MaterialTheme.typography.labelMedium, color = AcidLime)
                    if (isHost) {
                        IconButton(
                            onClick = onDeleteRequest,
                            modifier = Modifier.testTag("delete_meet_${meet.id}")
                        ) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Ištrinti susitikimą",
                                tint = RadarCrimson,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(meet.title, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            Text(
                "Organizuoja: ${meet.hostName}" + if (meet.hostCar.isNotBlank()) " • ${meet.hostCar}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            if (meet.description.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(meet.description, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.People, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Dalyvaus: ${meet.attendeeUids.size}", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                }
                Text(
                    "Dabar spote: ${meet.checkedInUids.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = NitroCyan,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onToggleRsvp,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isGoing) "Dalyvauju ✓" else "Dalyvausiu", style = MaterialTheme.typography.labelMedium)
                }
                Button(
                    onClick = onToggleCheckIn,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isCheckedIn) RadarCrimson else NitroCyan,
                        contentColor = AsphaltBlack
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        if (isCheckedIn) "Išvykti" else "Aš spote!",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedButton(
                    onClick = onShowOnMap,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Filled.LocationOn, contentDescription = "Rodyti žemėlapyje", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
